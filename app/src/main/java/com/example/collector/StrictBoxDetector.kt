package com.example.collector

import com.example.bot.BonusBoxHit
import com.example.bot.BonusBoxKind
import com.example.bot.BotConfig
import com.example.bot.LearnedBoxPrototype
import com.example.bot.LearnedBoxRegistry
import com.example.vision.BoxSampleExtractor
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Background-independent, map-free Space Aces crate detector calibrated strictly against the
 * two user-provided reference sprites:
 *
 * 1. [BonusBoxKind.BLUE_BONUS] (Bonus Kutusu):
 *    Rounded cylindrical capsule with bright neon cyan/blue outer glow and gray-metallic bands.
 *    Multi-stage validation: HSV cyan hue/sat/val + metallic/glow signature + area + aspect ratio
 *    + fill ratio + local contrast + zero core crimson ribbon.
 *
 * 2. [BonusBoxKind.GIFT_BOX] (Hediye Kutusu):
 *    Cobalt/royal-blue isometric cube with a prominent dark crimson-red ribbon and bow.
 *    Multi-stage validation: HSV cobalt hue/sat/val + mandatory HSV dark-crimson ribbon/bow
 *    co-occurrence + ribbon-bridged merging + area + aspect ratio + fill ratio + local contrast.
 *
 * Strictly ignores asteroids, tiny stars, bright white/pink nebula blooms, ships, HUD controls,
 * minimap, joystick, and control bars. Zero map/coordinate/background assumptions.
 */
object StrictBoxDetector {

    private data class Run(
        val y: Int,
        val xStart: Int,
        val xEnd: Int,
        val pixelCount: Int,
        val sumR: Long,
        val sumG: Long,
        val sumB: Long,
        val cyanCount: Int,
        val cobaltCount: Int,
        val inlineRibbonCount: Int,
        val learnedKind: BonusBoxKind?,
    )

    private data class Cluster(
        var minX: Int,
        var maxX: Int,
        var minY: Int,
        var maxY: Int,
        var pixelCount: Int,
        var sumR: Long,
        var sumG: Long,
        var sumB: Long,
        var cyanCount: Int,
        var cobaltCount: Int,
        var inlineRibbonCount: Int,
        var learnedKind: BonusBoxKind?,
        var learnedHits: Int,
    )

    private data class RibbonStats(
        val coreHits: Int,
        val bboxHits: Int,
    )

    /**
     * Detects and multi-stage-validates ONLY [BonusBoxKind.BLUE_BONUS] and [BonusBoxKind.GIFT_BOX]
     * crates visible in the current frame, sorted by distance to screen center `(0.5, 0.5)`.
     */
    fun detectCandidates(
        pixels: IntArray,
        width: Int,
        height: Int,
        config: BotConfig,
        nowMs: Long = System.currentTimeMillis(),
        learnedPrototypes: List<LearnedBoxPrototype> = LearnedBoxRegistry.getAll(),
        ignoreHudExclusions: Boolean = false,
    ): List<BonusBoxHit> {
        if (width < 48 || height < 48 || pixels.size < width * height) return emptyList()
        val allowBonus = config.collectBonusEnabled
        val allowGift = config.collectGiftEnabled
        if (!allowBonus && !allowGift) return emptyList()

        val positiveProtos = learnedPrototypes.filter { p ->
            !p.isNegativeSuppression &&
                ((p.kind == BonusBoxKind.BLUE_BONUS && allowBonus) ||
                    (p.kind == BonusBoxKind.GIFT_BOX && allowGift))
        }
        val negativeProtos = learnedPrototypes.filter { it.isNegativeSuppression }

        // HUD / interface masking boundaries (always exclude minimap, joystick, right buttons, top HUD, center ship)
        val scanMinX = if (ignoreHudExclusions) 1 else (width * 0.03f).toInt().coerceAtLeast(1)
        val scanMaxX = if (ignoreHudExclusions) width - 2 else (width * 0.97f).toInt().coerceAtMost(width - 2)
        val scanMinY = if (ignoreHudExclusions) 1 else (height * 0.05f).toInt().coerceAtLeast(1)
        val scanMaxY = if (ignoreHudExclusions) height - 2 else (height * 0.93f).toInt().coerceAtMost(height - 2)

        val joyCx = config.joystickX * width
        val joyCy = config.joystickY * height
        val joyExR2 = max(width * 0.11f, height * 0.19f).let { it * it }
        val colCx = config.collectButtonX * width
        val colCy = config.collectButtonY * height
        val colExR2 = max(width * 0.06f, height * 0.105f).let { it * it }

        fun isHudMasked(x: Int, y: Int): Boolean {
            if (ignoreHudExclusions) return false
            val nx = x.toFloat() / width
            val ny = y.toFloat() / height
            // Top-right minimap / radar zone (excluded strictly as UI mask, never read!)
            if (nx >= 0.78f && ny <= 0.34f) return true
            // Top-left stats & floating overlay bar area
            if (nx <= 0.46f && ny <= 0.22f) return true
            // Left joystick & movement control zone
            if (nx <= 0.25f && ny >= 0.35f) return true
            val jdx = x - joyCx
            val jdy = y - joyCy
            if (jdx * jdx + jdy * jdy <= joyExR2) return true
            // Right-side fire / collect / utility button cluster
            if (nx >= 0.56f && ny >= 0.46f) return true
            val cdx = x - colCx
            val cdy = y - colCy
            if (cdx * cdx + cdy * cdy <= colExR2) return true
            // Bottom-right status strip
            if (nx >= 0.65f && ny >= 0.87f) return true
            // Center player ship sprite & nameplate (prevent locking own ship glow)
            if (nx in 0.445f..0.555f && ny in 0.425f..0.540f) return true
            return false
        }

        val maxGapPx = (width * 0.008f).toInt().coerceIn(2, 5)
        val ribbonBridgePx = max(maxGapPx, (width * 0.025f).toInt().coerceIn(5, 16))
        val minDimPx = (width * 0.011f).toInt().coerceAtLeast(5)
        val maxWidthPx = if (ignoreHudExclusions) (width * 0.30f).toInt().coerceAtLeast(24) else (width * 0.085f).toInt().coerceAtLeast(18)
        val maxHeightPx = if (ignoreHudExclusions) (height * 0.30f).toInt().coerceAtLeast(24) else (height * 0.145f).toInt().coerceAtLeast(18)
        val minAreaPx = (if (width >= 420) 20 else 10)
        val maxAreaPx = (maxWidthPx * maxHeightPx)

        val runs = ArrayList<Run>(64)

        for (y in scanMinY..scanMaxY) {
            val rowOff = y * width
            var inRun = false
            var runStart = 0
            var lastHitX = 0
            var hitCount = 0
            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            var cyanCount = 0
            var cobaltCount = 0
            var inlineRibbonCount = 0
            var pendingRibbonCount = 0
            var bridgingRibbon = false
            var gapAfterRibbon = 0
            var runLearnedKind: BonusBoxKind? = null

            fun flushRun() {
                if (!inRun) return
                val spanW = lastHitX - runStart + 1
                if (hitCount >= 2 && spanW <= maxWidthPx) {
                    runs += Run(
                        y = y,
                        xStart = runStart,
                        xEnd = lastHitX,
                        pixelCount = hitCount,
                        sumR = sumR,
                        sumG = sumG,
                        sumB = sumB,
                        cyanCount = cyanCount,
                        cobaltCount = cobaltCount,
                        inlineRibbonCount = inlineRibbonCount,
                        learnedKind = runLearnedKind,
                    )
                }
                inRun = false
                hitCount = 0
                sumR = 0L
                sumG = 0L
                sumB = 0L
                cyanCount = 0
                cobaltCount = 0
                inlineRibbonCount = 0
                pendingRibbonCount = 0
                bridgingRibbon = false
                gapAfterRibbon = 0
                runLearnedKind = null
            }

            for (x in scanMinX..scanMaxX) {
                if (isHudMasked(x, y)) {
                    if (inRun && (x - lastHitX) > maxGapPx) flushRun()
                    continue
                }

                val px = pixels[rowOff + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF

                val isCyan = isBonusCyanHsv(r, g, b)
                val isCobalt = !isCyan && isGiftCobaltHsv(r, g, b)
                val isBlue = isCyan || isCobalt
                val isRibbon = !isBlue && isGiftCrimsonHsv(r, g, b)

                var learnedMatch: BonusBoxKind? = null
                if (!isBlue && !isRibbon && positiveProtos.isNotEmpty()) {
                    learnedMatch = matchLearnedPixel(r, g, b, positiveProtos)
                }

                if (isBlue || learnedMatch != null) {
                    if (!inRun) {
                        inRun = true
                        runStart = x
                        lastHitX = x
                        hitCount = 1
                        sumR = r.toLong()
                        sumG = g.toLong()
                        sumB = b.toLong()
                        cyanCount = if (isCyan) 1 else 0
                        cobaltCount = if (isCobalt) 1 else 0
                        runLearnedKind = learnedMatch
                    } else if ((learnedMatch == null && runLearnedKind == null) ||
                        (learnedMatch != null && runLearnedKind == learnedMatch)
                    ) {
                        if (bridgingRibbon) {
                            inlineRibbonCount += pendingRibbonCount
                            pendingRibbonCount = 0
                            bridgingRibbon = false
                        }
                        gapAfterRibbon = 0
                        lastHitX = x
                        hitCount++
                        sumR += r
                        sumG += g
                        sumB += b
                        if (isCyan) cyanCount++
                        if (isCobalt) cobaltCount++
                    } else {
                        flushRun()
                        inRun = true
                        runStart = x
                        lastHitX = x
                        hitCount = 1
                        sumR = r.toLong()
                        sumG = g.toLong()
                        sumB = b.toLong()
                        cyanCount = if (isCyan) 1 else 0
                        cobaltCount = if (isCobalt) 1 else 0
                        runLearnedKind = learnedMatch
                    }
                } else if (inRun && runLearnedKind == null) {
                    val gap = x - lastHitX
                    if (isRibbon && gap <= ribbonBridgePx) {
                        pendingRibbonCount++
                        bridgingRibbon = true
                        gapAfterRibbon = 0
                    } else if (bridgingRibbon && gapAfterRibbon < 2 && gap <= ribbonBridgePx) {
                        gapAfterRibbon++
                    } else if (gap > (if (bridgingRibbon) ribbonBridgePx else maxGapPx)) {
                        flushRun()
                    }
                } else if (inRun && (x - lastHitX) > maxGapPx) {
                    flushRun()
                }
            }
            flushRun()
        }

        if (runs.isEmpty()) return emptyList()

        // Cluster vertically adjacent runs
        val clusters = ArrayList<Cluster>(24)
        val verticalBridge = (height * 0.015f).toInt().coerceIn(2, 6)
        for (run in runs) {
            val match = clusters.firstOrNull { c ->
                c.learnedKind == run.learnedKind &&
                    run.y - c.maxY <= verticalBridge &&
                    run.xStart <= c.maxX + maxGapPx &&
                    run.xEnd >= c.minX - maxGapPx
            }
            if (match != null) {
                match.minX = min(match.minX, run.xStart)
                match.maxX = max(match.maxX, run.xEnd)
                match.maxY = max(match.maxY, run.y)
                match.pixelCount += run.pixelCount
                match.sumR += run.sumR
                match.sumG += run.sumG
                match.sumB += run.sumB
                match.cyanCount += run.cyanCount
                match.cobaltCount += run.cobaltCount
                match.inlineRibbonCount += run.inlineRibbonCount
                if (run.learnedKind != null) match.learnedHits += run.pixelCount
            } else {
                clusters += Cluster(
                    minX = run.xStart,
                    maxX = run.xEnd,
                    minY = run.y,
                    maxY = run.y,
                    pixelCount = run.pixelCount,
                    sumR = run.sumR,
                    sumG = run.sumG,
                    sumB = run.sumB,
                    cyanCount = run.cyanCount,
                    cobaltCount = run.cobaltCount,
                    inlineRibbonCount = run.inlineRibbonCount,
                    learnedKind = run.learnedKind,
                    learnedHits = if (run.learnedKind != null) run.pixelCount else 0,
                )
            }
        }

        // Merge left & right cobalt faces split by the vertical crimson ribbon on Hediye Kutusu
        val merged = mergeRibbonSplitGiftClusters(
            clusters = clusters,
            pixels = pixels,
            width = width,
            height = height,
            maxGapRatio = if (ignoreHudExclusions) 0.072f else 0.036f,
        )

        val minRibbonPx = if (width >= 420) 8 else 4
        val verified = ArrayList<BonusBoxHit>(8)

        for (c in merged) {
            val cw = (c.maxX - c.minX + 1).toFloat()
            val ch = (c.maxY - c.minY + 1).toFloat()
            val area = cw * ch
            val aspect = cw / ch.coerceAtLeast(1f)

            // Mandatory geometry filters: size, pixel area, aspect ratio
            if (cw < minDimPx || ch < minDimPx || cw > maxWidthPx || ch > maxHeightPx) continue
            if (c.pixelCount < minAreaPx || area > maxAreaPx) continue
            if (aspect !in 0.48f..2.05f) continue

            // Reject bright white/pink nebula glows or flat background patches via local contrast
            if (!hasStrongLocalContrast(pixels, width, height, c)) continue

            val kind: BonusBoxKind
            val fillBonus: Float
            val confidence: Float

            if (c.learnedKind != null) {
                kind = c.learnedKind!!
                fillBonus = 0f
                confidence = 0.80f
            } else {
                val ribbon = countCrimsonRibbonAround(pixels, width, height, c)
                val coreRibbon = max(ribbon.coreHits, c.inlineRibbonCount)
                val totalBlue = c.pixelCount.coerceAtLeast(1)
                val cyanFrac = c.cyanCount.toFloat() / totalBlue
                val cobaltFrac = c.cobaltCount.toFloat() / totalBlue
                val ribbonRatio = ribbon.bboxHits.toFloat() / totalBlue
                val coreRibbonRatio = coreRibbon.toFloat() / totalBlue

                // Rule 2A: Hediye Kutusu MUST co-occur with cobalt cube body AND prominent dark-crimson ribbon/bow
                val isGiftCube = cobaltFrac >= 0.36f &&
                    cyanFrac <= 0.36f &&
                    coreRibbon >= minRibbonPx &&
                    ribbonRatio >= 0.20f &&
                    aspect in 0.55f..1.80f

                // Rule 2B: Bonus Kutusu MUST be neon cyan capsule with metallic/glow details & NO crimson ribbon core
                val isBonusCapsule = !isGiftCube &&
                    cyanFrac >= 0.50f &&
                    coreRibbonRatio < 0.08f &&
                    ribbon.coreHits <= max(2, (totalBlue * 0.08f).toInt()) &&
                    hasBonusCapsuleSignature(pixels, width, height, c)

                kind = when {
                    isGiftCube -> BonusBoxKind.GIFT_BOX
                    isBonusCapsule -> BonusBoxKind.BLUE_BONUS
                    else -> continue
                }

                fillBonus = if (kind == BonusBoxKind.GIFT_BOX) coreRibbon.toFloat() else 0f
                confidence = if (kind == BonusBoxKind.GIFT_BOX) {
                    (0.76f + (ribbonRatio * 0.25f)).coerceIn(0.76f, 0.99f)
                } else {
                    (0.72f + (cyanFrac * 0.24f)).coerceIn(0.72f, 0.98f)
                }
            }

            // Enforce fill density (reject thin lines, stray arcs, or hollow star rings)
            val fillRatio = (c.pixelCount.toFloat() + fillBonus) / area.coerceAtLeast(1f)
            if (fillRatio < 0.26f) continue

            // Negative suppression taught by user
            if (negativeProtos.isNotEmpty() && isSuppressedByNegative(c, kind, negativeProtos, positiveProtos)) {
                continue
            }

            // Enforce user crate toggle AFTER classification so disabled Gift never misclassifies as Bonus
            val allowed = when (kind) {
                BonusBoxKind.BLUE_BONUS -> allowBonus
                BonusBoxKind.GIFT_BOX -> allowGift
                else -> false
            }
            if (!allowed) continue

            val cx = ((c.minX + c.maxX) * 0.5f) / width
            val cy = ((c.minY + c.maxY) * 0.5f) / height

            verified += BonusBoxHit(
                centerX = cx.coerceIn(0f, 1f),
                centerY = cy.coerceIn(0f, 1f),
                widthNorm = (cw / width).coerceIn(0f, 1f),
                heightNorm = (ch / height).coerceIn(0f, 1f),
                confidence = confidence,
                kind = kind,
                detectedAtMs = nowMs,
            )
        }

        // Sort strictly by Euclidean distance to ship at screen center (0.5, 0.5)
        verified.sortBy { hit ->
            hypot((hit.centerX - 0.5f).toDouble(), (hit.centerY - 0.5f).toDouble())
        }
        return verified
    }

    /**
     * HSV range for Space Aces Bonus Kutusu (bright neon cyan/blue capsule & glow).
     * Measured from reference sprite: `H 188°..215°`, `S >= 0.44`, `V >= 0.46`, `b >= g + 10`.
     * Rejects asteroids, brown space (`H 2°..26°`), white/pink nebula (`S <= 0.35`), and emerald greens.
     */
    internal fun isBonusCyanHsv(r: Int, g: Int, b: Int): Boolean {
        val diffBR = b - r
        if (diffBR < 44 || b < 118 || g < 86 || b < g + 10) return false
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        if (delta <= 0) return false
        val sat = delta.toFloat() / maxC
        val value = maxC / 255f
        if (sat < 0.44f || value < 0.46f) return false
        val hue = computeHueDeg(r, g, b, maxC, delta)
        return hue in 188f..215f
    }

    /**
     * HSV range for Space Aces Hediye Kutusu cube body (cobalt / royal blue).
     * Measured from reference sprite: `H 212°..238°`, `S >= 0.36`, `V >= 0.38`, `b > g`.
     */
    internal fun isGiftCobaltHsv(r: Int, g: Int, b: Int): Boolean {
        val diffBR = b - r
        if (diffBR < 34 || b < 98 || r > 150 || b <= g) return false
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        if (delta <= 0) return false
        val sat = delta.toFloat() / maxC
        val value = maxC / 255f
        if (sat < 0.36f || value < 0.38f) return false
        val hue = computeHueDeg(r, g, b, maxC, delta)
        return hue in 212f..238f
    }

    /**
     * HSV range for Space Aces Hediye Kutusu dark crimson-red ribbon & bow.
     * Measured from reference sprite: `H >= 340° || H <= 5°`, `S >= 0.46`, `V 0.16..0.68`, `b >= g - 6`.
     * Strictly rejects Mars rust / brown space / orange nebula (`H 10°..30°`, `g > b`).
     */
    internal fun isGiftCrimsonHsv(r: Int, g: Int, b: Int): Boolean {
        if (r < 52 || r - g < 26 || r - b < 20 || g - b > 6) return false
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        if (delta <= 0) return false
        val sat = delta.toFloat() / maxC
        val value = maxC / 255f
        if (sat < 0.46f || value !in 0.16f..0.68f) return false
        val hue = computeHueDeg(r, g, b, maxC, delta)
        return hue >= 340f || hue <= 5f
    }

    private fun computeHueDeg(r: Int, g: Int, b: Int, maxC: Int, delta: Int): Float {
        val raw = when (maxC) {
            r -> ((g - b).toFloat() / delta) % 6f
            g -> ((b - r).toFloat() / delta) + 2f
            else -> ((r - g).toFloat() / delta) + 4f
        } * 60f
        return if (raw < 0f) raw + 360f else raw
    }

    /**
     * Bonus Kutusu has gray-metallic stripes and/or bright glowing ice-cyan casing highlights.
     * Ensures diffuse flat blue dots or tiny star specks are rejected.
     */
    private fun hasBonusCapsuleSignature(
        pixels: IntArray,
        width: Int,
        height: Int,
        c: Cluster,
    ): Boolean {
        val x0 = c.minX.coerceAtLeast(0)
        val x1 = c.maxX.coerceAtMost(width - 1)
        val y0 = c.minY.coerceAtLeast(0)
        val y1 = c.maxY.coerceAtMost(height - 1)
        var highlightOrMetal = 0
        var vibrantGlow = 0
        for (y in y0..y1) {
            val rowOff = y * width
            for (x in x0..x1) {
                val px = pixels[rowOff + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val sat = if (maxC == 0) 0f else (maxC - minC).toFloat() / maxC
                val v = maxC / 255f
                if (sat <= 0.36f && v in 0.42f..0.95f && b >= r) {
                    highlightOrMetal++
                }
                if (b >= 175 && g >= 120 && (b - r) >= 70) {
                    vibrantGlow++
                }
            }
        }
        return highlightOrMetal >= 2 || vibrantGlow >= max(6, c.pixelCount / 4)
    }

    private fun mergeRibbonSplitGiftClusters(
        clusters: List<Cluster>,
        pixels: IntArray,
        width: Int,
        height: Int,
        maxGapRatio: Float,
    ): List<Cluster> {
        if (clusters.size < 2) return clusters
        val list = clusters.toMutableList()
        val maxGapPx = (width * maxGapRatio).toInt().coerceIn(4, 38)
        var changed = true
        while (changed) {
            changed = false
            outer@ for (i in list.indices) {
                val a = list[i]
                if (a.learnedKind != null) continue
                for (j in i + 1 until list.size) {
                    val b = list[j]
                    if (b.learnedKind != null) continue
                    val overlapY = min(a.maxY, b.maxY) - max(a.minY, b.minY) + 1
                    val minH = min(a.maxY - a.minY + 1, b.maxY - b.minY + 1).coerceAtLeast(1)
                    if (overlapY < minH * 0.45f) continue

                    val (left, right) = if (a.minX <= b.minX) a to b else b to a
                    val hGap = right.minX - left.maxX - 1
                    if (hGap < -2 || hGap > maxGapPx) continue

                    val gx0 = (left.maxX - 1).coerceAtLeast(0)
                    val gx1 = (right.minX + 1).coerceAtMost(width - 1)
                    val gy0 = max(left.minY, right.minY).coerceAtLeast(0)
                    val gy1 = min(left.maxY, right.maxY).coerceAtMost(height - 1)
                    var ribbonHits = 0
                    var rows = 0
                    for (y in gy0..gy1) {
                        rows++
                        val off = y * width
                        for (x in gx0..gx1) {
                            val px = pixels[off + x]
                            if (isGiftCrimsonHsv((px ushr 16) and 0xFF, (px ushr 8) and 0xFF, px and 0xFF)) {
                                ribbonHits++
                            }
                        }
                    }
                    if (ribbonHits >= max(3, rows / 3)) {
                        a.minX = min(a.minX, b.minX)
                        a.maxX = max(a.maxX, b.maxX)
                        a.minY = min(a.minY, b.minY)
                        a.maxY = max(a.maxY, b.maxY)
                        a.pixelCount += b.pixelCount
                        a.sumR += b.sumR
                        a.sumG += b.sumG
                        a.sumB += b.sumB
                        a.cyanCount += b.cyanCount
                        a.cobaltCount += b.cobaltCount
                        a.inlineRibbonCount += b.inlineRibbonCount + ribbonHits
                        list.removeAt(j)
                        changed = true
                        break@outer
                    }
                }
            }
        }
        return list
    }

    private fun countCrimsonRibbonAround(
        pixels: IntArray,
        width: Int,
        height: Int,
        c: Cluster,
    ): RibbonStats {
        val cw = (c.maxX - c.minX + 1).coerceAtLeast(1)
        val ch = (c.maxY - c.minY + 1).coerceAtLeast(1)
        val padX = (cw * 0.08f).toInt().coerceIn(1, 6)
        val bowPadY = (ch * 0.28f).toInt().coerceIn(2, 14)
        val botPadY = (ch * 0.08f).toInt().coerceIn(1, 5)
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
                if (isGiftCrimsonHsv((px ushr 16) and 0xFF, (px ushr 8) and 0xFF, px and 0xFF)) {
                    bboxHits++
                    if (inCoreY && x in c.minX..c.maxX) coreHits++
                }
            }
        }
        return RibbonStats(coreHits = coreHits, bboxHits = bboxHits)
    }

    private fun hasStrongLocalContrast(
        pixels: IntArray,
        width: Int,
        height: Int,
        c: Cluster,
    ): Boolean {
        val gap = (height * 0.02f).toInt().coerceIn(3, 8)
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
            sx0 to cy, sx1 to cy, cx to sy0, cx to sy1,
            sx0 to sy0, sx1 to sy0, sx0 to sy1, sx1 to sy1,
        )
        var deltaSum = 0f
        for ((pxX, pxY) in pts) {
            val px = pixels[pxY * width + pxX]
            val dr = mr - ((px ushr 16) and 0xFF)
            val dg = mg - ((px ushr 8) and 0xFF)
            val db = mb - (px and 0xFF)
            deltaSum += sqrt((dr * dr + dg * dg + db * db).toDouble()).toFloat()
        }
        return (deltaSum / pts.size) >= 48f
    }

    private fun matchLearnedPixel(
        r: Int,
        g: Int,
        b: Int,
        positiveProtos: List<LearnedBoxPrototype>,
    ): BonusBoxKind? {
        val (hue, sat, lum) = BoxSampleExtractor.rgbToHslQuick(r, g, b)
        for (proto in positiveProtos) {
            if (lum < proto.minLum) continue
            val dr = r - proto.meanR
            val dg = g - proto.meanG
            val db = b - proto.meanB
            val rgbDist = sqrt((dr * dr + dg * dg + db * db).toDouble()).toFloat()
            val hueRadius = BoxSampleExtractor.angularDistanceDeg(proto.centerHueDeg, proto.maxHueDeg).coerceIn(18f, 36f)
            val hueMatch = proto.meanSat >= 0.25f &&
                BoxSampleExtractor.angularDistanceDeg(hue, proto.centerHueDeg) <= hueRadius &&
                sat >= proto.minSat &&
                abs(lum - proto.meanLum) <= 56f
            if (rgbDist <= 56f || hueMatch) {
                return proto.kind
            }
        }
        return null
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

        var minNeg = Float.MAX_VALUE
        for (neg in negativeProtos) {
            val dr = mr - neg.meanR
            val dg = mg - neg.meanG
            val db = mb - neg.meanB
            val rgbDist = sqrt((dr * dr + dg * dg + db * db).toDouble()).toFloat()
            val hueClose = neg.meanSat >= 0.16f &&
                mSat >= 0.16f &&
                BoxSampleExtractor.angularDistanceDeg(mHue, neg.centerHueDeg) <= 20f &&
                abs(mLum - neg.meanLum) <= 40f
            if (rgbDist <= 48f || hueClose) {
                minNeg = min(minNeg, rgbDist)
            }
        }
        if (minNeg == Float.MAX_VALUE) return false

        val minPos = positiveProtos
            .filter { it.kind == resolvedKind }
            .minOfOrNull { pos ->
                val dr = mr - pos.meanR
                val dg = mg - pos.meanG
                val db = mb - pos.meanB
                sqrt((dr * dr + dg * dg + db * db).toDouble()).toFloat()
            } ?: Float.MAX_VALUE
        return minNeg <= minPos + 6f
    }
}
