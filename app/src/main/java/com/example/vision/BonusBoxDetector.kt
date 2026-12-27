package com.example.vision

import com.example.bot.BonusBoxHit
import com.example.bot.BonusBoxKind
import com.example.bot.BotConfig
import com.example.bot.LearnedBoxPrototype
import com.example.bot.LearnedBoxRegistry
import com.example.bot.PortalDetection
import com.example.bot.PortalSource
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin Space Aces collectible crate detector calibrated directly from real Space Aces
 * in-game sprites:
 *
 * 1. [BonusBoxKind.BLUE_BONUS] (Bonus Kutusu):
 *    Diagonal glowing electric-cyan capsule with bright sky-blue/white casing.
 *    Measured signature: cyan ratio `(G - R)/(B - R) = 0.54..0.68` (median ~0.61), HSV hue ~204°,
 *    with zero adjacent crimson-red ribbon pixels.
 * 2. [BonusBoxKind.GIFT_BOX] (Hediye Kutusu / Paketi):
 *    Cobalt/royal-blue isometric cube with ice-silver highlight band and a **crimson-red vertical
 *    ribbon & bow** wrapped across the top and front.
 *    Measured signature: cobalt body `(G - R)/(B - R) = 0.10..0.48` (median ~0.38), HSV hue ~221°,
 *    plus crimson ribbon/bow pixels HSV hue ~356° (`B >= G - 8`), sharply distinct from Mars
 *    rust/nebula/asteroid pixels (HSV hue 10°..17° where `G > B`).
 *    Also keeps legacy magenta/pink event-crate detection as a fallback.
 * 3. [BonusBoxKind.GOLD_CARGO] (Kargo Kutusu)
 * 4. [BonusBoxKind.PALLADIUM] (Palladium madeni / kutusu)
 * 5. User-taught [LearnedBoxPrototype] positive profiles and negative noise suppressions
 *    via [LearnedBoxRegistry].
 *
 * Strictly excludes HUD controls, minimap, central player ship/nameplate, stars, asteroids,
 * Mars rust surfaces, and smooth planet/nebula backgrounds to prevent phantom clicks.
 */
object BonusBoxDetector {

    private enum class RawFamily {
        BLUE_CRATE,      // Unified cobalt gift cube + cyan bonus capsule (bridged across red ribbon)
        MAGENTA_GIFT,    // Seasonal pink/magenta festive crate fallback
        GOLD_CARGO,      // Warm amber/gold cargo crate
        PALLADIUM,       // Built-in Palladium ore glint in B-4 resource mode
        LEARNED,         // User-taught positive prototype match
    }

    private data class Run(
        val y: Int,
        val xStart: Int,
        val xEnd: Int,
        val pixelCount: Int,
        val strengthSum: Float,
        val sumR: Long,
        val sumG: Long,
        val sumB: Long,
        val cyanCount: Int,
        val cobaltCount: Int,
        val inlineRibbonCount: Int,
        val matchedFromLearned: Boolean,
        val family: RawFamily,
        val fixedKind: BonusBoxKind?,
    )

    private data class Cluster(
        var minX: Int,
        var maxX: Int,
        var minY: Int,
        var maxY: Int,
        var pixelCount: Int,
        var strengthSum: Float,
        var sumR: Long,
        var sumG: Long,
        var sumB: Long,
        var cyanCount: Int,
        var cobaltCount: Int,
        var inlineRibbonCount: Int,
        var learnedHits: Int,
        val family: RawFamily,
        val fixedKind: BonusBoxKind?,
    )

    private data class ScoredCandidate(
        val hit: BonusBoxHit,
        val score: Float,
    )

    /**
     * Returns the single highest-priority Space Aces collectible crate on screen, or `null` if none
     * passes all visual, ribbon, portal-avoidance, and negative-suppression checks.
     */
    fun detect(
        pixels: IntArray,
        width: Int,
        height: Int,
        botConfig: BotConfig,
        knownPortals: List<PortalDetection> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
        learnedPrototypes: List<LearnedBoxPrototype> = LearnedBoxRegistry.getAll(),
    ): BonusBoxHit? = detectAll(
        pixels = pixels,
        width = width,
        height = height,
        botConfig = botConfig,
        knownPortals = knownPortals,
        nowMs = nowMs,
        learnedPrototypes = learnedPrototypes,
    ).firstOrNull()

    /**
     * Returns all verified collectible crates sorted by descending tactical priority score.
     * Each `BLUE_CRATE` cluster is always classified as [BonusBoxKind.GIFT_BOX] vs
     * [BonusBoxKind.BLUE_BONUS] **before** checking [BotConfig.collectGiftEnabled] /
     * [BotConfig.collectBonusEnabled], so disabling one crate type never causes the other
     * type's pixels to be misclassified as a fallback.
     */
    fun detectAll(
        pixels: IntArray,
        width: Int,
        height: Int,
        botConfig: BotConfig,
        knownPortals: List<PortalDetection> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
        learnedPrototypes: List<LearnedBoxPrototype> = LearnedBoxRegistry.getAll(),
        ignoreHudExclusions: Boolean = false,
    ): List<BonusBoxHit> {
        if (width < 48 || height < 48 || pixels.size < width * height) return emptyList()

        val allowBonus = botConfig.collectBonusEnabled
        val allowGift = botConfig.collectGiftEnabled
        val allowPalladiumLearned = botConfig.collectPalladiumEnabled || botConfig.palladiumModeEnabled
        val allowPalladiumHeuristic = botConfig.palladiumModeEnabled
        if (!allowBonus && !allowGift && !allowPalladiumLearned) return emptyList()

        val positiveProtos = learnedPrototypes.filter { proto ->
            !proto.isNegativeSuppression && isKindAllowed(proto.kind, botConfig)
        }
        val negativeProtos = learnedPrototypes.filter { it.isNegativeSuppression }

        // Always scan the unified blue family whenever either Bonus or Gift is enabled so
        // Gift Boxes are properly identified and excluded even when only Bonus is enabled.
        val scanBlueFamily = allowBonus || allowGift

        val minX = if (ignoreHudExclusions) 1 else (width * 0.04f).toInt().coerceAtLeast(1)
        val maxX = if (ignoreHudExclusions) width - 2 else (width * 0.96f).toInt().coerceAtMost(width - 2)
        val minY = if (ignoreHudExclusions) 1 else (height * 0.06f).toInt().coerceAtLeast(1)
        val maxY = if (ignoreHudExclusions) height - 2 else (height * 0.91f).toInt().coerceAtMost(height - 2)

        val padX = (width * 0.012f).toInt().coerceAtLeast(2)
        val padY = (height * 0.018f).toInt().coerceAtLeast(2)
        val mmLeft = (width * botConfig.minimapLeft).toInt() - padX
        val mmRight = (width * botConfig.minimapRight).toInt() + padX
        val mmTop = (height * botConfig.minimapTop).toInt() - padY
        val mmBottom = (height * botConfig.minimapBottom).toInt() + padY

        val fireCx = botConfig.fireButtonX * width
        val fireCy = botConfig.fireButtonY * height
        val fireExR2 = max(width * 0.085f, height * 0.15f).let { it * it }

        val collectCx = botConfig.collectButtonX * width
        val collectCy = botConfig.collectButtonY * height
        val collectExR2 = max(width * 0.055f, height * 0.10f).let { it * it }

        val joyCx = botConfig.joystickX * width
        val joyCy = botConfig.joystickY * height
        val joyExR2 = max(width * 0.105f, height * 0.18f).let { it * it }

        fun isExcludedZone(x: Int, y: Int): Boolean {
            if (ignoreHudExclusions) return false
            if (x in mmLeft..mmRight && y in mmTop..mmBottom) return true
            val nx = x.toFloat() / width
            val ny = y.toFloat() / height

            // Top-left stats bar, XP/darkonit banner, and floating bot bar
            if (nx <= 0.48f && ny <= 0.22f) return true
            // Left joystick control circle
            if (nx <= 0.25f && ny >= 0.34f) return true
            val jdx = x - joyCx
            val jdy = y - joyCy
            if (jdx * jdx + jdy * jdy <= joyExR2) return true

            // Right-hand control cluster (fire, utility 2x2 wheel, collect crate, ammo slots)
            if (nx >= 0.54f && ny >= 0.46f) return true
            // Upper-right `^` ship menu button next to minimap
            if (nx in 0.61f..0.77f && ny in 0.19f..0.41f) return true
            // Bottom-right telemetry text strip
            if (nx >= 0.64f && ny >= 0.88f) return true

            val fdx = x - fireCx
            val fdy = y - fireCy
            if (fdx * fdx + fdy * fdy <= fireExR2) return true
            val cdx = x - collectCx
            val cdy = y - collectCy
            if (cdx * cdx + cdy * cdy <= collectExR2) return true

            // Central player ship sprite, `"nightlife"` label, & HP/shield bar
            if (nx in 0.445f..0.555f && ny in 0.422f..0.538f) return true
            return false
        }

        val maxGapPx = (width * 0.008f).toInt().coerceIn(2, 5)
        // Wide enough to bridge the vertical crimson-red ribbon running down the center of a Gift Box
        // without accidentally merging two separate neighboring crates.
        val ribbonBridgePx = max(maxGapPx, (width * 0.024f).toInt().coerceIn(4, 14))
        val minSizePx = (width * 0.0075f).toInt().coerceAtLeast(3)
        val maxWidthPx = if (ignoreHudExclusions) {
            (width * 0.28f).toInt().coerceAtLeast(minSizePx + 12)
        } else {
            (width * 0.068f).toInt().coerceAtLeast(minSizePx + 8)
        }
        val maxHeightPx = if (ignoreHudExclusions) {
            (height * 0.28f).toInt().coerceAtLeast(minSizePx + 12)
        } else {
            (height * 0.115f).toInt().coerceAtLeast(minSizePx + 8)
        }

        val runs = ArrayList<Run>(48)

        for (y in minY..maxY) {
            val rowOffset = y * width
            var activeFamily: RawFamily? = null
            var activeFixedKind: BonusBoxKind? = null
            var activeLearned = false
            var runStart = 0
            var lastHitX = 0
            var hitCount = 0
            var strengthSum = 0f
            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            var cyanCount = 0
            var cobaltCount = 0
            var inlineRibbonCount = 0
            var pendingRibbonCount = 0
            var lastNonBlueGap = 0
            var bridgingThroughRibbon = false

            fun flushRun() {
                val fam = activeFamily ?: return
                val spanW = lastHitX - runStart + 1
                if (hitCount >= 2 && spanW <= maxWidthPx) {
                    runs += Run(
                        y = y,
                        xStart = runStart,
                        xEnd = lastHitX,
                        pixelCount = hitCount,
                        strengthSum = strengthSum,
                        sumR = sumR,
                        sumG = sumG,
                        sumB = sumB,
                        cyanCount = cyanCount,
                        cobaltCount = cobaltCount,
                        inlineRibbonCount = inlineRibbonCount,
                        matchedFromLearned = activeLearned,
                        family = fam,
                        fixedKind = activeFixedKind,
                    )
                }
                activeFamily = null
                activeFixedKind = null
                activeLearned = false
                cyanCount = 0
                cobaltCount = 0
                inlineRibbonCount = 0
                pendingRibbonCount = 0
                lastNonBlueGap = 0
                bridgingThroughRibbon = false
            }

            for (x in minX..maxX) {
                if (isExcludedZone(x, y)) {
                    if (activeFamily != null && (x - lastHitX) > maxGapPx) flushRun()
                    continue
                }
                val px = pixels[rowOffset + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF

                val isCyan = scanBlueFamily && isCyanCapsulePixel(r, g, b)
                val isCobalt = scanBlueFamily && !isCyan && isCobaltGiftPixel(r, g, b)
                val isBlueCrate = isCyan || isCobalt
                val isRibbonRed = scanBlueFamily && !isBlueCrate && isCrimsonRibbonPixel(r, g, b)

                val isMagentaGift = allowGift && !isBlueCrate && isMagentaGiftBoxPixel(r, g, b)
                val isGoldCargo = (allowBonus || allowGift) && !isBlueCrate && !isMagentaGift &&
                    isGoldCargoPixel(r, g, b)
                val isPalladiumGlint = allowPalladiumHeuristic &&
                    !isBlueCrate && !isMagentaGift && !isGoldCargo &&
                    isPalladiumGlintPixel(r, g, b)

                var pixelFamily: RawFamily? = when {
                    isBlueCrate -> RawFamily.BLUE_CRATE
                    isMagentaGift -> RawFamily.MAGENTA_GIFT
                    isGoldCargo -> RawFamily.GOLD_CARGO
                    isPalladiumGlint -> RawFamily.PALLADIUM
                    else -> null
                }
                var pixelFixedKind: BonusBoxKind? = when (pixelFamily) {
                    RawFamily.BLUE_CRATE -> null
                    RawFamily.MAGENTA_GIFT -> BonusBoxKind.GIFT_BOX
                    RawFamily.GOLD_CARGO -> BonusBoxKind.GOLD_CARGO
                    RawFamily.PALLADIUM -> BonusBoxKind.PALLADIUM
                    RawFamily.LEARNED -> null
                    null -> null
                }
                var fromLearned = false
                var pixelStr = when {
                    isCyan -> (((b - r) + (g - r).coerceAtLeast(0)) / 320f).coerceIn(0.28f, 1f)
                    isCobalt -> ((b - r) / 160f).coerceIn(0.26f, 0.96f)
                    pixelFamily == RawFamily.MAGENTA_GIFT -> (((r - g) + (b - g)) / 320f).coerceIn(0.22f, 1f)
                    pixelFamily == RawFamily.GOLD_CARGO || pixelFamily == RawFamily.PALLADIUM ->
                        (((r - b) + (g - b)).coerceAtLeast(28) / 360f).coerceIn(0.20f, 1f)
                    else -> 0f
                }

                // Check user-taught Bonus / Hediye / Palladium prototypes if built-in did not match
                if (pixelFamily == null && !isRibbonRed && positiveProtos.isNotEmpty()) {
                    val learnedMatch = matchLearnedPixel(r, g, b, positiveProtos)
                    if (learnedMatch != null) {
                        pixelFamily = RawFamily.LEARNED
                        pixelFixedKind = learnedMatch.first
                        pixelStr = learnedMatch.second
                        fromLearned = true
                    }
                }

                if (pixelFamily != null) {
                    val sameRun = activeFamily == pixelFamily &&
                        (pixelFamily != RawFamily.LEARNED || activeFixedKind == pixelFixedKind)
                    if (activeFamily == null) {
                        activeFamily = pixelFamily
                        activeFixedKind = pixelFixedKind
                        activeLearned = fromLearned
                        runStart = x
                        lastHitX = x
                        hitCount = 1
                        strengthSum = pixelStr
                        sumR = r.toLong()
                        sumG = g.toLong()
                        sumB = b.toLong()
                        cyanCount = if (isCyan) 1 else 0
                        cobaltCount = if (isCobalt) 1 else 0
                        inlineRibbonCount = 0
                        pendingRibbonCount = 0
                        lastNonBlueGap = 0
                        bridgingThroughRibbon = false
                    } else if (sameRun) {
                        if (bridgingThroughRibbon) {
                            inlineRibbonCount += pendingRibbonCount
                            pendingRibbonCount = 0
                            bridgingThroughRibbon = false
                        }
                        lastNonBlueGap = 0
                        lastHitX = x
                        hitCount++
                        strengthSum += pixelStr
                        if (fromLearned) activeLearned = true
                        sumR += r
                        sumG += g
                        sumB += b
                        if (isCyan) cyanCount++
                        if (isCobalt) cobaltCount++
                    } else {
                        flushRun()
                        activeFamily = pixelFamily
                        activeFixedKind = pixelFixedKind
                        activeLearned = fromLearned
                        runStart = x
                        lastHitX = x
                        hitCount = 1
                        strengthSum = pixelStr
                        sumR = r.toLong()
                        sumG = g.toLong()
                        sumB = b.toLong()
                        cyanCount = if (isCyan) 1 else 0
                        cobaltCount = if (isCobalt) 1 else 0
                        inlineRibbonCount = 0
                        pendingRibbonCount = 0
                        lastNonBlueGap = 0
                        bridgingThroughRibbon = false
                    }
                } else if (activeFamily == RawFamily.BLUE_CRATE) {
                    val gap = x - lastHitX
                    if (isRibbonRed && gap <= ribbonBridgePx) {
                        // Track crimson ribbon pixels separating the left & right cobalt cube faces
                        pendingRibbonCount++
                        bridgingThroughRibbon = true
                        lastNonBlueGap = 0
                    } else if (bridgingThroughRibbon && lastNonBlueGap < 2 && gap <= ribbonBridgePx) {
                        lastNonBlueGap++
                    } else if (gap > (if (bridgingThroughRibbon) ribbonBridgePx else maxGapPx)) {
                        flushRun()
                    }
                } else if (activeFamily != null && (x - lastHitX) > maxGapPx) {
                    flushRun()
                }
            }
            flushRun()
        }

        if (runs.isEmpty()) return emptyList()

        val clusters = ArrayList<Cluster>(24)
        val verticalBridge = (height * 0.014f).toInt().coerceIn(2, 6)
        for (run in runs) {
            val match = clusters.firstOrNull { c ->
                c.family == run.family &&
                    (c.family != RawFamily.LEARNED || c.fixedKind == run.fixedKind) &&
                    run.y - c.maxY <= verticalBridge &&
                    run.xStart <= c.maxX + maxGapPx &&
                    run.xEnd >= c.minX - maxGapPx
            }
            if (match != null) {
                match.minX = min(match.minX, run.xStart)
                match.maxX = max(match.maxX, run.xEnd)
                match.maxY = max(match.maxY, run.y)
                match.pixelCount += run.pixelCount
                match.strengthSum += run.strengthSum
                match.sumR += run.sumR
                match.sumG += run.sumG
                match.sumB += run.sumB
                match.cyanCount += run.cyanCount
                match.cobaltCount += run.cobaltCount
                match.inlineRibbonCount += run.inlineRibbonCount
                if (run.matchedFromLearned) match.learnedHits += run.pixelCount
            } else {
                clusters += Cluster(
                    minX = run.xStart,
                    maxX = run.xEnd,
                    minY = run.y,
                    maxY = run.y,
                    pixelCount = run.pixelCount,
                    strengthSum = run.strengthSum,
                    sumR = run.sumR,
                    sumG = run.sumG,
                    sumB = run.sumB,
                    cyanCount = run.cyanCount,
                    cobaltCount = run.cobaltCount,
                    inlineRibbonCount = run.inlineRibbonCount,
                    learnedHits = if (run.matchedFromLearned) run.pixelCount else 0,
                    family = run.family,
                    fixedKind = run.fixedKind,
                )
            }
        }

        val mergedClusters = mergeRibbonSplitGiftClusters(
            clusters = clusters,
            pixels = pixels,
            width = width,
            height = height,
            maxGapRatio = if (ignoreHudExclusions) 0.065f else 0.030f,
        )

        val minPixels = if (width >= 420) 12 else 7
        val minRibbonPx = if (width >= 420) 5 else 3
        val playfieldPortals = knownPortals.filter { it.source == PortalSource.VISION_RING }

        val candidates = ArrayList<ScoredCandidate>(8)
        for (c in mergedClusters) {
            val cw = (c.maxX - c.minX + 1).toFloat()
            val ch = (c.maxY - c.minY + 1).toFloat()
            val aspect = cw / ch.coerceAtLeast(1f)
            val cx = ((c.minX + c.maxX) * 0.5f) / width
            val cy = ((c.minY + c.maxY) * 0.5f) / height

            if (cw < minSizePx || cw > maxWidthPx || ch < minSizePx || ch > maxHeightPx) continue
            if (aspect !in 0.45f..2.20f) continue
            if (c.pixelCount < minPixels) continue
            if (!hasLocalBoxContrast(pixels, width, height, c)) continue

            var resolvedKind: BonusBoxKind
            var confidenceBonus = 0f
            var ribbonRatioForFill = 0f
            var totalCrimsonHits = 0

            if (c.family == RawFamily.BLUE_CRATE) {
                val ribbonStats = countCrimsonRibbonAround(pixels, width, height, c)
                totalCrimsonHits = ribbonStats.bboxHits
                val coreRibbonHits = max(ribbonStats.coreHits, c.inlineRibbonCount)
                val cyanFraction = c.cyanCount.toFloat() / c.pixelCount.coerceAtLeast(1)
                val cobaltFraction = c.cobaltCount.toFloat() / c.pixelCount.coerceAtLeast(1)
                val ribbonRatio = ribbonStats.bboxHits.toFloat() / c.pixelCount.coerceAtLeast(1)
                val coreRibbonRatio = coreRibbonHits.toFloat() / c.pixelCount.coerceAtLeast(1)

                val isRealGiftCube = cobaltFraction >= 0.38f &&
                    cyanFraction <= 0.34f &&
                    coreRibbonHits >= minRibbonPx &&
                    ribbonRatio >= 0.16f

                val isRealBonusCapsule = cyanFraction >= 0.36f &&
                    coreRibbonRatio < 0.12f &&
                    ribbonStats.coreHits <= max(3, (c.pixelCount * 0.14f).toInt())

                resolvedKind = when {
                    isRealGiftCube -> {
                        confidenceBonus = 0.09f
                        ribbonRatioForFill = coreRibbonHits.toFloat()
                        BonusBoxKind.GIFT_BOX
                    }
                    isRealBonusCapsule -> {
                        confidenceBonus = 0.05f
                        BonusBoxKind.BLUE_BONUS
                    }
                    else -> continue // Ambiguous blue region (UI tint, portal edge, or muted blue rock)
                }

                // Enforce user's toggle AFTER classification so disabling Gift never falls back to Bonus.
                if (!isKindAllowed(resolvedKind, botConfig)) continue
            } else {
                val kind = c.fixedKind ?: continue
                if (!isKindAllowed(kind, botConfig)) continue
                resolvedKind = kind
            }

            val fill = (c.pixelCount.toFloat() + ribbonRatioForFill) / (cw * ch).coerceAtLeast(1f)
            if (fill < 0.22f) continue

            val nearPortal = resolvedKind == BonusBoxKind.BLUE_BONUS && playfieldPortals.any { p ->
                hypot((cx - p.centerX).toDouble(), (cy - p.centerY).toDouble()) <= (p.radiusNorm + 0.045f)
            }
            if (nearPortal) continue

            if (negativeProtos.isNotEmpty() && isSuppressedByNegative(c, resolvedKind, negativeProtos, positiveProtos)) {
                continue
            }

            val dist = hypot((cx - 0.50f).toDouble(), (cy - 0.51f).toDouble()).toFloat()
            val proximity = (1f - dist).coerceIn(0f, 1f)
            val avgStr = c.strengthSum / c.pixelCount.coerceAtLeast(1)
            val learnedBoost = if (c.learnedHits > 0) 0.14f else 0f
            val ribbonBoost = if (resolvedKind == BonusBoxKind.GIFT_BOX && totalCrimsonHits >= minRibbonPx) 0.05f else 0f
            val kindBias = when (resolvedKind) {
                BonusBoxKind.BLUE_BONUS, BonusBoxKind.GIFT_BOX -> 0.08f
                BonusBoxKind.PALLADIUM -> 0.05f
                BonusBoxKind.GOLD_CARGO -> 0f
            }
            val score = proximity * 0.56f + avgStr * 0.26f + kindBias + learnedBoost + ribbonBoost

            val learnedConfBonus = if (c.learnedHits > 0) 0.05f else 0f
            val conf = (0.58f + avgStr * 0.30f + confidenceBonus + learnedConfBonus).coerceIn(0.55f, 0.98f)

            candidates += ScoredCandidate(
                hit = BonusBoxHit(
                    centerX = cx.coerceIn(0f, 1f),
                    centerY = cy.coerceIn(0f, 1f),
                    widthNorm = (cw / width).coerceIn(0f, 1f),
                    heightNorm = (ch / height).coerceIn(0f, 1f),
                    confidence = conf,
                    kind = resolvedKind,
                    detectedAtMs = nowMs,
                ),
                score = score,
            )
        }

        candidates.sortByDescending { it.score }
        return candidates.map { it.hit }
    }

    private data class RibbonStats(
        val coreHits: Int,
        val bboxHits: Int,
    )

    private fun mergeRibbonSplitGiftClusters(
        clusters: List<Cluster>,
        pixels: IntArray,
        width: Int,
        height: Int,
        maxGapRatio: Float,
    ): List<Cluster> {
        if (clusters.size < 2) return clusters
        val result = clusters.toMutableList()
        val maxGapPx = (width * maxGapRatio).toInt().coerceIn(4, 34)
        var changed = true
        while (changed) {
            changed = false
            outer@ for (i in result.indices) {
                val a = result[i]
                if (a.family != RawFamily.BLUE_CRATE) continue
                for (j in i + 1 until result.size) {
                    val b = result[j]
                    if (b.family != RawFamily.BLUE_CRATE) continue
                    val overlapY = min(a.maxY, b.maxY) - max(a.minY, b.minY) + 1
                    val minH = min(a.maxY - a.minY + 1, b.maxY - b.minY + 1).coerceAtLeast(1)
                    if (overlapY < minH * 0.45f) continue

                    val (left, right) = if (a.minX <= b.minX) a to b else b to a
                    val hGap = right.minX - left.maxX - 1
                    if (hGap < -2 || hGap > maxGapPx) continue

                    // Verify crimson ribbon pixels actually bridge the horizontal gap between the two faces
                    val gx0 = (left.maxX - 1).coerceAtLeast(0)
                    val gx1 = (right.minX + 1).coerceAtMost(width - 1)
                    val gy0 = max(left.minY, right.minY).coerceAtLeast(0)
                    val gy1 = min(left.maxY, right.maxY).coerceAtMost(height - 1)
                    var ribbonFound = 0
                    var rowsChecked = 0
                    for (y in gy0..gy1) {
                        rowsChecked++
                        val rowOff = y * width
                        for (x in gx0..gx1) {
                            val px = pixels[rowOff + x]
                            val r = (px ushr 16) and 0xFF
                            val g = (px ushr 8) and 0xFF
                            val bl = px and 0xFF
                            if (isCrimsonRibbonPixel(r, g, bl)) {
                                ribbonFound++
                            }
                        }
                    }
                    if (ribbonFound >= max(3, rowsChecked / 3)) {
                        a.minX = min(a.minX, b.minX)
                        a.maxX = max(a.maxX, b.maxX)
                        a.minY = min(a.minY, b.minY)
                        a.maxY = max(a.maxY, b.maxY)
                        a.pixelCount += b.pixelCount
                        a.strengthSum += b.strengthSum
                        a.sumR += b.sumR
                        a.sumG += b.sumG
                        a.sumB += b.sumB
                        a.cyanCount += b.cyanCount
                        a.cobaltCount += b.cobaltCount
                        a.inlineRibbonCount += b.inlineRibbonCount + ribbonFound
                        a.learnedHits += b.learnedHits
                        result.removeAt(j)
                        changed = true
                        break@outer
                    }
                }
            }
        }
        return result
    }

    private fun countCrimsonRibbonAround(
        pixels: IntArray,
        width: Int,
        height: Int,
        c: Cluster,
    ): RibbonStats {
        val cw = (c.maxX - c.minX + 1).coerceAtLeast(1)
        val ch = (c.maxY - c.minY + 1).coerceAtLeast(1)
        val padX = (cw * 0.08f).toInt().coerceIn(1, 5)
        val bowPadY = (ch * 0.26f).toInt().coerceIn(2, 12)
        val botPadY = (ch * 0.08f).toInt().coerceIn(1, 4)

        val x0 = (c.minX - padX).coerceAtLeast(0)
        val x1 = (c.maxX + padX).coerceAtMost(width - 1)
        val y0 = (c.minY - bowPadY).coerceAtLeast(0)
        val y1 = (c.maxY + botPadY).coerceAtMost(height - 1)

        var coreHits = 0
        var bboxHits = 0
        for (y in y0..y1) {
            val rowOff = y * width
            val inCoreY = y in c.minY..c.maxY
            for (x in x0..x1) {
                val px = pixels[rowOff + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                if (isCrimsonRibbonPixel(r, g, b)) {
                    bboxHits++
                    if (inCoreY && x in c.minX..c.maxX) {
                        coreHits++
                    }
                }
            }
        }
        return RibbonStats(coreHits = coreHits, bboxHits = bboxHits)
    }

    /**
     * Electric cyan / sky-blue Space Aces Bonus Kutusu capsule body & glow.
     * Calibrated from uploaded screenshot: `(G - R)/(B - R) = 0.54..0.68`, HSV hue ~204°,
     * and `B >= G + 12` (strictly separates from emerald/teal green tones).
     */
    internal fun isCyanCapsulePixel(r: Int, g: Int, b: Int): Boolean {
        val diffBR = b - r
        if (diffBR < 44 || b < 120 || g < 88 || r > 155 || b < g + 12) return false
        return (g - r) * 100 >= diffBR * 48
    }

    /**
     * Royal-blue / cobalt Space Aces Hediye Kutusu cube body.
     * Calibrated from uploaded screenshot: `(G - R)/(B - R) = 0.10..0.48`, HSV hue ~221°.
     */
    internal fun isCobaltGiftPixel(r: Int, g: Int, b: Int): Boolean {
        val diffBR = b - r
        if (diffBR < 34 || b < 98 || g < 44 || r > 145 || b <= g) return false
        return (g - r) * 100 < diffBR * 48
    }

    /**
     * Deep crimson-red vertical ribbon & bow on the Space Aces Hediye Kutusu.
     * Calibrated from uploaded screenshot: mean `(100..103, 26..28, 30..32)`, HSV hue ~356°,
     * `B >= G - 8`. Strictly rejects Mars rust/nebula/asteroids (HSV hue 10°..17°, `G > B`).
     */
    internal fun isCrimsonRibbonPixel(r: Int, g: Int, b: Int): Boolean =
        r >= 58 &&
            (r - g) >= 28 &&
            (r - b) >= 22 &&
            g <= 85 &&
            b <= 92 &&
            (g - b) <= 8

    /** Legacy magenta/pink/rose festive gift box fallback. */
    private fun isMagentaGiftBoxPixel(r: Int, g: Int, b: Int): Boolean =
        r >= 170 &&
            b >= 120 &&
            g <= 135 &&
            (r - g) >= 48 &&
            (b - g) >= 24

    /** Warm amber/gold cargo crates while rejecting reddish Mars planet surfaces. */
    private fun isGoldCargoPixel(r: Int, g: Int, b: Int): Boolean =
        r >= 190 &&
            g >= 135 &&
            b <= 150 &&
            (r - b) >= 55 &&
            (g - b) >= 22 &&
            (r - g) <= 78

    /** Built-in Palladium ore glint in B-4 Resource mode. */
    private fun isPalladiumGlintPixel(r: Int, g: Int, b: Int): Boolean =
        (b >= 165 && g >= 160 && r in 135..200 && (b - r) in 18..52) ||
            (r >= 175 && g >= 155 && b in 115..165 && (r - g) <= 42 && (g - b) >= 16)

    private fun isKindAllowed(kind: BonusBoxKind, cfg: BotConfig): Boolean = when (kind) {
        BonusBoxKind.BLUE_BONUS -> cfg.collectBonusEnabled
        BonusBoxKind.GIFT_BOX -> cfg.collectGiftEnabled
        BonusBoxKind.GOLD_CARGO -> cfg.collectBonusEnabled || cfg.collectGiftEnabled
        BonusBoxKind.PALLADIUM -> cfg.collectPalladiumEnabled || cfg.palladiumModeEnabled
    }

    private fun matchLearnedPixel(
        r: Int,
        g: Int,
        b: Int,
        positiveProtos: List<LearnedBoxPrototype>,
    ): Pair<BonusBoxKind, Float>? {
        var bestKind: BonusBoxKind? = null
        var bestScore = 0f

        val (hue, sat, lum) = BoxSampleExtractor.rgbToHslQuick(r, g, b)

        for (proto in positiveProtos) {
            if (lum < proto.minLum) continue
            val dr = r - proto.meanR
            val dg = g - proto.meanG
            val db = b - proto.meanB
            val rgbDist = sqrt((dr * dr + dg * dg + db * db).toDouble()).toFloat()
            val rgbMatch = rgbDist <= 68f

            val hueRadius = BoxSampleExtractor.angularDistanceDeg(proto.centerHueDeg, proto.maxHueDeg).coerceIn(22f, 44f)
            val hueMatch = if (proto.meanSat < 0.16f) {
                sat <= 0.34f && abs(lum - proto.meanLum) <= 58f
            } else {
                BoxSampleExtractor.angularDistanceDeg(hue, proto.centerHueDeg) <= hueRadius &&
                    sat >= proto.minSat &&
                    abs(lum - proto.meanLum) <= 64f
            }

            if (rgbMatch || hueMatch) {
                val score = (1f - (rgbDist / 130f)).coerceIn(0.28f, 0.98f)
                if (score > bestScore) {
                    bestScore = score
                    bestKind = proto.kind
                }
            }
        }
        return bestKind?.let { it to bestScore }
    }

    private fun isSuppressedByNegative(
        c: Cluster,
        resolvedKind: BonusBoxKind,
        negativeProtos: List<LearnedBoxPrototype>,
        positiveProtos: List<LearnedBoxPrototype>,
    ): Boolean {
        val n = c.pixelCount.coerceAtLeast(1)
        val mr = (c.sumR / n).toInt()
        val mg = (c.sumG / n).toInt()
        val mb = (c.sumB / n).toInt()
        val (mHue, mSat, mLum) = BoxSampleExtractor.rgbToHslQuick(mr, mg, mb)

        var minNegDist = Float.MAX_VALUE
        for (neg in negativeProtos) {
            val dr = mr - neg.meanR
            val dg = mg - neg.meanG
            val db = mb - neg.meanB
            val rgbDist = sqrt((dr * dr + dg * dg + db * db).toDouble()).toFloat()
            val hueClose = neg.meanSat >= 0.16f &&
                mSat >= 0.16f &&
                BoxSampleExtractor.angularDistanceDeg(mHue, neg.centerHueDeg) <= 22f &&
                abs(mLum - neg.meanLum) <= 42f
            if (rgbDist <= 50f || hueClose) {
                minNegDist = min(minNegDist, rgbDist)
            }
        }
        if (minNegDist == Float.MAX_VALUE) return false

        // Allow if an explicitly taught positive prototype of the same kind is strictly closer
        val minPosDist = positiveProtos
            .filter { it.kind == resolvedKind }
            .minOfOrNull { pos ->
                val dr = mr - pos.meanR
                val dg = mg - pos.meanG
                val db = mb - pos.meanB
                sqrt((dr * dr + dg * dg + db * db).toDouble()).toFloat()
            } ?: Float.MAX_VALUE

        return minNegDist <= minPosDist + 6f
    }

    private fun hasLocalBoxContrast(
        pixels: IntArray,
        width: Int,
        height: Int,
        c: Cluster,
    ): Boolean {
        val gap = (height * 0.018f).toInt().coerceIn(2, 6)
        val sx0 = (c.minX - gap).coerceAtLeast(0)
        val sx1 = (c.maxX + gap).coerceAtMost(width - 1)
        val sy0 = (c.minY - gap).coerceAtLeast(0)
        val sy1 = (c.maxY + gap).coerceAtMost(height - 1)
        val cx = (c.minX + c.maxX) / 2
        val cy = (c.minY + c.maxY) / 2

        val n = c.pixelCount.coerceAtLeast(1)
        val mr = (c.sumR / n).toFloat()
        val mg = (c.sumG / n).toFloat()
        val mb = (c.sumB / n).toFloat()

        val pts = arrayOf(
            sx0 to cy,
            sx1 to cy,
            cx to sy0,
            cx to sy1,
            sx0 to sy0,
            sx1 to sy0,
            sx0 to sy1,
            sx1 to sy1,
        )
        var rgbDeltaSum = 0f
        for ((pxX, pxY) in pts) {
            val px = pixels[pxY * width + pxX]
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val dr = mr - r
            val dg = mg - g
            val db = mb - b
            rgbDeltaSum += sqrt((dr * dr + dg * dg + db * db).toDouble()).toFloat()
        }
        val avgRgbDelta = rgbDeltaSum / pts.size
        return avgRgbDelta >= 44f
    }
}
