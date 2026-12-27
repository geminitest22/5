package com.example.ocr

import android.graphics.Bitmap
import android.os.SystemClock
import com.example.bot.BotConfig
import com.example.bot.JumpPromptDetection
import com.example.bot.PortalDetection
import com.example.bot.PortalSource
import com.example.core.NormalizedBox
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.hypot

/**
 * Throttled background Google ML Kit Text Recognition (OCR) processor.
 *
 * Scans frames at 3–5 Hz (configurable via [NpcOcrConfig.ocrIntervalMs]) without blocking
 * the MediaProjection capture thread, ignores outer UI margins via ROI filtering, and
 * fuzzy-matches recognized text lines against active user-defined NPC names.
 */
class MlKitNpcOcrProcessor {

    private val recognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    private val isBusy = AtomicBoolean(false)
    @Volatile private var lastRunElapsedMs: Long = 0L

    fun canAcceptFrame(
        targets: List<NpcTargetEntry>,
        config: NpcOcrConfig,
        bypassThrottle: Boolean = false,
        autoRespawnEnabled: Boolean = false,
        portalDetectionEnabled: Boolean = false,
        collectBoxesEnabled: Boolean = false,
        reconnectRecoveryEnabled: Boolean = false,
        questQuotaEnabled: Boolean = false,
        intervalOverrideMs: Int? = null,
    ): Boolean {
        if (targets.none { it.enabled } &&
            !autoRespawnEnabled &&
            !portalDetectionEnabled &&
            !collectBoxesEnabled &&
            !reconnectRecoveryEnabled &&
            !questQuotaEnabled
        ) return false
        if (isBusy.get()) return false
        val nowElapsed = SystemClock.elapsedRealtime()
        val intervalMs = (intervalOverrideMs ?: config.ocrIntervalMs).coerceIn(100, 1000).toLong()
        return bypassThrottle || (nowElapsed - lastRunElapsedMs >= intervalMs)
    }

    fun tryProcessFrame(
        sourceBitmap: Bitmap,
        sourceWidth: Int,
        sourceHeight: Int,
        targets: List<NpcTargetEntry>,
        config: NpcOcrConfig,
        bypassThrottle: Boolean = false,
        ownsBitmap: Boolean = false,
        botConfig: BotConfig? = null,
        intervalOverrideMs: Int? = null,
        onResult: (NpcOcrSnapshot) -> Unit,
    ): Boolean {
        val activeTargets = targets.filter { it.enabled }
        val checkRespawn = botConfig?.autoRespawnEnabled == true || botConfig?.reconnectRecoveryEnabled == true
        val checkPortals = botConfig?.portalDetectionEnabled == true || botConfig?.reconnectRecoveryEnabled == true
        val checkBoxes = botConfig?.collectBoxesEnabled == true
        val checkQuests = botConfig?.questQuotaEnabled == true || botConfig?.botEnabled == true
        if (activeTargets.isEmpty() && !checkRespawn && !checkPortals && !checkBoxes && !checkQuests) {
            if (ownsBitmap && !sourceBitmap.isRecycled) {
                sourceBitmap.recycle()
            }
            onResult(
                NpcOcrSnapshot(
                    timestampMs = System.currentTimeMillis(),
                    sourceWidth = sourceWidth,
                    sourceHeight = sourceHeight,
                )
            )
            return false
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        val intervalMs = (intervalOverrideMs ?: config.ocrIntervalMs).coerceIn(100, 1000).toLong()
        if (!bypassThrottle && nowElapsed - lastRunElapsedMs < intervalMs) {
            if (ownsBitmap && !sourceBitmap.isRecycled) {
                sourceBitmap.recycle()
            }
            return false
        }
        if (!isBusy.compareAndSet(false, true)) {
            if (ownsBitmap && !sourceBitmap.isRecycled) {
                sourceBitmap.recycle()
            }
            return false
        }
        lastRunElapsedMs = nowElapsed

        val frameToScan = if (ownsBitmap && sourceBitmap.config == Bitmap.Config.ARGB_8888) {
            sourceBitmap
        } else {
            try {
                val safeConfig = sourceBitmap.config ?: Bitmap.Config.ARGB_8888
                sourceBitmap.copy(safeConfig, false).also {
                    if (ownsBitmap && !sourceBitmap.isRecycled) {
                        sourceBitmap.recycle()
                    }
                }
            } catch (_: Exception) {
                if (ownsBitmap && !sourceBitmap.isRecycled) {
                    sourceBitmap.recycle()
                }
                isBusy.set(false)
                return false
            }
        }

        val bmpW = frameToScan.width.toFloat().coerceAtLeast(1f)
        val bmpH = frameToScan.height.toFloat().coerceAtLeast(1f)
        val startNs = System.nanoTime()
        val inputImage = InputImage.fromBitmap(frameToScan, 0)

        recognizer.process(inputImage)
            .addOnSuccessListener { visionText ->
                val matches = ArrayList<NpcOcrDetection>()
                val portalCues = ArrayList<PortalDetection>()
                val parsedRewards = ArrayList<ParsedRewardEvent>(4)
                val samples = ArrayList<String>(6)
                var respawnPrompt: RespawnPromptDetection? = null
                var jumpPrompt: JumpPromptDetection? = null
                var currentMapName: String? = null
                var killRewardTimestampMs = 0L
                var boxRewardTimestampMs = 0L
                var nothingToCollectTimestampMs = 0L
                var scanned = 0
                val nowMs = System.currentTimeMillis()

                for (block in visionText.textBlocks) {
                    for (line in block.lines) {
                        scanned++
                        val rect = line.boundingBox ?: continue
                        val left = (rect.left / bmpW).coerceIn(0f, 1f)
                        val top = (rect.top / bmpH).coerceIn(0f, 1f)
                        val right = (rect.right / bmpW).coerceIn(0f, 1f)
                        val bottom = (rect.bottom / bmpH).coerceIn(0f, 1f)
                        val cx = (left + right) * 0.5f
                        val cy = (top + bottom) * 0.5f

                        // Check full-screen central modal area for destroyed/respawn/reconnect buttons first
                        if (checkRespawn && respawnPrompt == null &&
                            SpaceAcesScreenCueMatcher.isRespawnPromptLine(line.text, cx, cy)
                        ) {
                            respawnPrompt = RespawnPromptDetection(
                                matchedText = line.text.trim().take(28),
                                centerX = cx,
                                centerY = cy,
                                detectedAtMs = nowMs,
                                isDisconnectModal = SpaceAcesScreenCueMatcher.isDisconnectPromptLine(line.text, cx, cy),
                            )
                        }

                        // Parse numeric rewards for Earnings & Quest Quota tracking
                        SpaceAcesScreenCueMatcher.parseRewardEvent(line.text, cx, cy, nowMs)?.let { ev ->
                            if (parsedRewards.size < 8) {
                                parsedRewards += ev
                            }
                        }

                        // Detect Space Aces top-left kill reward feed ("You have received 440 XP / 400 credits")
                        if (killRewardTimestampMs == 0L &&
                            SpaceAcesScreenCueMatcher.isKillRewardLine(line.text, cx, cy)
                        ) {
                            killRewardTimestampMs = nowMs
                        }

                        // Detect Space Aces top-left box reward feed & "Nothing to collect in sight"
                        if ((checkBoxes || checkQuests) && boxRewardTimestampMs == 0L &&
                            SpaceAcesScreenCueMatcher.isBoxRewardLine(line.text, cx, cy)
                        ) {
                            boxRewardTimestampMs = nowMs
                        }
                        if (checkBoxes && nothingToCollectTimestampMs == 0L &&
                            SpaceAcesScreenCueMatcher.isNothingToCollectLine(line.text, cx, cy)
                        ) {
                            nothingToCollectTimestampMs = nowMs
                        }

                        // Detect current map code under top-right radar (e.g. "M-1 : 36 / 73" -> "M-1")
                        if (checkPortals && currentMapName == null) {
                            currentMapName = SpaceAcesScreenCueMatcher.extractCurrentMapName(line.text, cx, cy)
                        }

                        // Detect Jump/Portal action prompt when inside a gate
                        if (checkPortals && jumpPrompt == null) {
                            SpaceAcesScreenCueMatcher.extractJumpPrompt(line.text, cx, cy)?.let { (lbl, dest) ->
                                jumpPrompt = JumpPromptDetection(
                                    label = lbl,
                                    centerX = cx,
                                    centerY = cy,
                                    destinationMap = dest,
                                    detectedAtMs = nowMs,
                                )
                            }
                        }

                        // Detect playfield portal/gate destination text labels
                        if (checkPortals && portalCues.size < 4) {
                            SpaceAcesScreenCueMatcher.matchPortalDestinationLabel(line.text, cx, cy)?.let { dest ->
                                portalCues += PortalDetection(
                                    id = "ocr-${portalCues.size}",
                                    centerX = cx,
                                    centerY = cy,
                                    radiusNorm = ((right - left).coerceAtLeast(0.05f) * 0.6f).coerceIn(0.03f, 0.14f),
                                    confidence = 0.78f,
                                    source = PortalSource.OCR_CUE,
                                    destinationLabel = dest,
                                    detectedAtMs = nowMs,
                                )
                            }
                        }

                        if (activeTargets.isEmpty()) continue

                        // Ignore Space Aces HUD/minimap/joystick/fire buttons while scanning near screen edges
                        val insidePlayfield = if (botConfig != null) {
                            NpcNameMatcher.isInsideSpaceAcesPlayfield(
                                centerXNorm = cx,
                                centerYNorm = cy,
                                marginHorizontal = config.roiMarginHorizontal,
                                marginVertical = config.roiMarginVertical,
                                minimapLeft = botConfig.minimapLeft,
                                minimapTop = botConfig.minimapTop,
                                minimapRight = botConfig.minimapRight,
                                minimapBottom = botConfig.minimapBottom,
                                fireButtonX = botConfig.fireButtonX,
                                fireButtonY = botConfig.fireButtonY,
                            )
                        } else {
                            NpcNameMatcher.isInsideRoi(
                                centerXNorm = cx,
                                centerYNorm = cy,
                                marginHorizontal = config.roiMarginHorizontal,
                                marginVertical = config.roiMarginVertical,
                            )
                        }
                        if (!insidePlayfield) {
                            continue
                        }

                        val cleanedSample = line.text.trim().replace(Regex("\\s+"), " ").take(24)
                        if (cleanedSample.isNotEmpty() && samples.size < 6 && !samples.contains(cleanedSample)) {
                            samples += cleanedSample
                        }

                        val match = NpcNameMatcher.matchText(
                            recognizedRaw = line.text,
                            targets = activeTargets,
                            maxEditDistance = config.maxEditDistance,
                        ) ?: continue

                        matches += NpcOcrDetection(
                            matchedTargetName = match.target.name,
                            recognizedText = line.text,
                            box = NormalizedBox(left, top, right, bottom),
                            centerX = cx,
                            centerY = cy,
                            editDistance = match.editDistance,
                            confidenceScore = match.score,
                            detectedAtMs = nowMs,
                            priority = match.target.priority,
                            fleeFrom = match.target.fleeFrom,
                        )
                    }
                }

                // Surface fleeFrom bosses first so safety flee triggers immediately; otherwise pick highest priority (P1 before P2),
                // best match quality, and closest NPC to center of the playfield.
                val sorted = matches.sortedWith(
                    compareByDescending<NpcOcrDetection> { it.fleeFrom }
                        .thenBy { it.priority }
                        .thenBy { it.editDistance }
                        .thenByDescending { it.confidenceScore }
                        .thenBy { hypot((it.centerX - 0.5f).toDouble(), (it.centerY - 0.5f).toDouble()) }
                ).mapIndexed { index, det ->
                    det.copy(isPrimaryTarget = index == 0)
                }

                val procMs = (System.nanoTime() - startNs) / 1_000_000f
                onResult(
                    NpcOcrSnapshot(
                        detections = sorted,
                        primaryTarget = sorted.firstOrNull(),
                        respawnPrompt = respawnPrompt,
                        killRewardTimestampMs = killRewardTimestampMs,
                        boxRewardTimestampMs = boxRewardTimestampMs,
                        nothingToCollectTimestampMs = nothingToCollectTimestampMs,
                        parsedRewards = parsedRewards,
                        currentMapName = currentMapName,
                        portalCues = portalCues,
                        jumpPrompt = jumpPrompt,
                        totalBlocksScanned = scanned,
                        lastOcrMs = procMs,
                        timestampMs = nowMs,
                        sourceWidth = sourceWidth,
                        sourceHeight = sourceHeight,
                        sampleTexts = samples,
                    )
                )
            }
            .addOnFailureListener { error ->
                val procMs = (System.nanoTime() - startNs) / 1_000_000f
                onResult(
                    NpcOcrSnapshot(
                        lastOcrMs = procMs,
                        timestampMs = System.currentTimeMillis(),
                        sourceWidth = sourceWidth,
                        sourceHeight = sourceHeight,
                        lastError = error.localizedMessage ?: "ML Kit OCR failed.",
                    )
                )
            }
            .addOnCompleteListener {
                if (!frameToScan.isRecycled) {
                    frameToScan.recycle()
                }
                isBusy.set(false)
            }

        return true
    }

    fun close() {
        try {
            recognizer.close()
        } catch (_: Exception) {
        }
    }
}
