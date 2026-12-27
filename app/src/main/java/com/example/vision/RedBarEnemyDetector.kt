package com.example.vision

import com.example.bot.BotConfig
import com.example.bot.VisualEnemyHit
import kotlin.math.sqrt

/**
 * Fast pure-Kotlin visual enemy detector tuned for Space Aces v1.3.3.
 *
 * Detects BOTH:
 * 1. Solid horizontal red HP bars (classic space-shooter bars).
 * 2. Bright crimson-red **NPC nameplate text clusters** (e.g., `>>[Blukaner]<<`,
 *    `=[Elite Blukaner]=`), bridging small horizontal gaps between letters while rejecting
 *    smooth orange-red planet surfaces via local vertical contrast.
 *
 * Strictly excludes Space Aces v1.3.3 HUD zones:
 * - Calibrated top-right circular radar minimap
 * - Top-left HUD & floating bot overlay bar
 * - Left movement joystick / D-pad
 * - Bottom-right red Attack/Fire button & action wheel
 */
object RedBarEnemyDetector {

    private data class Run(val y: Int, val xStart: Int, val xEnd: Int, val strengthSum: Float, val redCount: Int)

    private data class Cluster(
        var minX: Int,
        var maxX: Int,
        var minY: Int,
        var maxY: Int,
        var redCount: Int,
        var strengthSum: Float,
    )

    fun detect(
        pixels: IntArray,
        width: Int,
        height: Int,
        botConfig: BotConfig,
        nowMs: Long = System.currentTimeMillis(),
    ): VisualEnemyHit? {
        if (width < 40 || height < 40 || pixels.size < width * height) return null

        val minX = (width * 0.03f).toInt().coerceAtLeast(1)
        val maxX = (width * 0.97f).toInt().coerceAtMost(width - 2)
        val minY = (height * 0.05f).toInt().coerceAtLeast(1)
        val maxY = (height * 0.94f).toInt().coerceAtMost(height - 2)

        // Small safety pad around calibrated minimap so radar rim/dots never trigger lock
        val padX = (width * 0.01f).toInt().coerceAtLeast(2)
        val padY = (height * 0.015f).toInt().coerceAtLeast(2)
        val mmLeft = (width * botConfig.minimapLeft).toInt() - padX
        val mmRight = (width * botConfig.minimapRight).toInt() + padX
        val mmTop = (height * botConfig.minimapTop).toInt() - padY
        val mmBottom = (height * botConfig.minimapBottom).toInt() + padY

        // Also guard a tight circle around calibrated Fire button position
        val fireCx = botConfig.fireButtonX * width
        val fireCy = botConfig.fireButtonY * height
        val fireExcludeR = maxOf(width * 0.075f, height * 0.14f)
        val fireExcludeR2 = fireExcludeR * fireExcludeR

        fun isExcludedHud(x: Int, y: Int): Boolean {
            // 1. Calibrated minimap radar
            if (x in mmLeft..mmRight && y in mmTop..mmBottom) return true
            val nx = x.toFloat() / width
            val ny = y.toFloat() / height
            // 2. Top-left player HUD + our own floating control bar
            if (nx <= 0.40f && ny <= 0.20f) return true
            // 3. Left movement joystick / D-pad
            if (nx <= 0.23f && ny >= 0.36f) return true
            // 4. Bottom-right Attack/Fire button & action wheel (keeps center-right NPCs visible)
            if (nx >= 0.72f && ny >= 0.50f) return true
            // 5. Lower-right ammo bar (e.g., red x1 button)
            if (nx >= 0.60f && ny >= 0.70f) return true
            // 6. Tight guard around calibrated Fire button even if user moved it slightly
            val dx = x - fireCx
            val dy = y - fireCy
            if (dx * dx + dy * dy <= fireExcludeR2) return true
            return false
        }

        // First try classic solid horizontal red HP bars (aspect >= 2.1, continuous runs)
        val solidBar = detectSolidRedBar(pixels, width, height, minX, maxX, minY, maxY, ::isExcludedHud, nowMs)
        if (solidBar != null) return solidBar

        // Next detect Space Aces bright crimson-red NPC nameplate text (>>[Blukaner]<<, =[Elite Blukaner]=)
        return detectRedNameplate(pixels, width, height, minX, maxX, minY, maxY, ::isExcludedHud, nowMs)
    }

    private fun detectSolidRedBar(
        pixels: IntArray,
        width: Int,
        height: Int,
        minX: Int,
        maxX: Int,
        minY: Int,
        maxY: Int,
        isExcludedHud: (Int, Int) -> Boolean,
        nowMs: Long,
    ): VisualEnemyHit? {
        val minRunPx = (width * 0.025f).toInt().coerceAtLeast(6)
        val maxRunPx = (width * 0.16f).toInt().coerceAtLeast(minRunPx + 8)
        val runs = ArrayList<Run>(16)

        for (y in minY..maxY) {
            val rowOffset = y * width
            var inRun = false
            var runStart = 0
            var strengthSum = 0f

            for (x in minX..maxX) {
                val px = pixels[rowOffset + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF

                val isEnemyRed = !isExcludedHud(x, y) &&
                    r >= 180 &&
                    g <= 90 &&
                    b <= 90 &&
                    (r - g) >= 100 &&
                    (r - b) >= 100

                if (isEnemyRed) {
                    val str = ((r - maxOf(g, b)) / 255f).coerceIn(0f, 1f)
                    if (!inRun) {
                        inRun = true
                        runStart = x
                        strengthSum = str
                    } else {
                        strengthSum += str
                    }
                } else if (inRun) {
                    val len = x - runStart
                    if (len in minRunPx..maxRunPx) {
                        runs += Run(y, runStart, x - 1, strengthSum, len)
                    }
                    inRun = false
                }
            }
            if (inRun) {
                val len = (maxX + 1) - runStart
                if (len in minRunPx..maxRunPx) {
                    runs += Run(y, runStart, maxX, strengthSum, len)
                }
            }
        }

        if (runs.isEmpty()) return null

        val clusters = ArrayList<Cluster>(8)
        for (run in runs) {
            val match = clusters.firstOrNull { c ->
                run.y - c.maxY <= 3 &&
                    run.xStart <= c.maxX + 4 &&
                    run.xEnd >= c.minX - 4
            }
            if (match != null) {
                match.minX = minOf(match.minX, run.xStart)
                match.maxX = maxOf(match.maxX, run.xEnd)
                match.maxY = maxOf(match.maxY, run.y)
                match.redCount += run.redCount
                match.strengthSum += run.strengthSum
            } else {
                clusters += Cluster(run.xStart, run.xEnd, run.y, run.y, run.redCount, run.strengthSum)
            }
        }

        val best = clusters
            .filter { c ->
                val cw = (c.maxX - c.minX + 1).toFloat()
                val ch = (c.maxY - c.minY + 1).toFloat()
                val aspect = cw / ch.coerceAtLeast(1f)
                val density = c.redCount.toFloat() / (cw * ch).coerceAtLeast(1f)
                aspect >= 2.1f &&
                    ch <= (height * 0.065f).coerceAtLeast(10f) &&
                    density >= 0.72f
            }
            .maxByOrNull { c ->
                scoreCluster(c, width, height)
            } ?: return null

        if (!hasVerticalContrast(pixels, width, height, best, minContrastDiff = 32f)) return null

        return toVisualHit(best, width, height, isNameplate = false, nowMs = nowMs)
    }

    private fun detectRedNameplate(
        pixels: IntArray,
        width: Int,
        height: Int,
        minX: Int,
        maxX: Int,
        minY: Int,
        maxY: Int,
        isExcludedHud: (Int, Int) -> Boolean,
        nowMs: Long,
    ): VisualEnemyHit? {
        // Bridge small horizontal gaps between letters like ">>[Blukaner]<<"
        val maxGapPx = (width * 0.020f).toInt().coerceIn(5, 14)
        val minBandWidthPx = (width * 0.045f).toInt().coerceAtLeast(14)
        val maxBandWidthPx = (width * 0.30f).toInt().coerceAtLeast(minBandWidthPx + 24)
        val maxNameplateHeightPx = (height * 0.068f).toFloat().coerceAtLeast(12f)

        val runs = ArrayList<Run>(32)

        for (y in minY..maxY) {
            val rowOffset = y * width
            var inRun = false
            var runStart = 0
            var lastRedX = 0
            var redCount = 0
            var strengthSum = 0f

            for (x in minX..maxX) {
                val px = pixels[rowOffset + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF

                // Strong crimson red for crisp glyphs (also tolerates slight downscale AA if very red-dominant)
                val excluded = isExcludedHud(x, y)
                val redExcess = r - maxOf(g, b)
                val isCrimsonText = !excluded && (
                    (r >= 190 && g <= 80 && b <= 80 && (r - g) >= 120 && (r - b) >= 120) ||
                        (r >= 158 && g <= 72 && b <= 72 && redExcess >= 95)
                    )

                if (isCrimsonText) {
                    val str = (redExcess / 255f).coerceIn(0f, 1f)
                    if (!inRun) {
                        inRun = true
                        runStart = x
                        lastRedX = x
                        redCount = 1
                        strengthSum = str
                    } else {
                        lastRedX = x
                        redCount++
                        strengthSum += str
                    }
                } else if (inRun && (x - lastRedX) > maxGapPx) {
                    val spanW = lastRedX - runStart + 1
                    if (redCount >= 3 && spanW <= maxBandWidthPx) {
                        runs += Run(y, runStart, lastRedX, strengthSum, redCount)
                    }
                    inRun = false
                }
            }
            if (inRun) {
                val spanW = lastRedX - runStart + 1
                if (redCount >= 3 && spanW <= maxBandWidthPx) {
                    runs += Run(y, runStart, lastRedX, strengthSum, redCount)
                }
            }
        }

        if (runs.isEmpty()) return null

        val clusters = ArrayList<Cluster>(16)
        for (run in runs) {
            val match = clusters.firstOrNull { c ->
                run.y - c.maxY <= 3 &&
                    run.xStart <= c.maxX + maxGapPx &&
                    run.xEnd >= c.minX - maxGapPx
            }
            if (match != null) {
                match.minX = minOf(match.minX, run.xStart)
                match.maxX = maxOf(match.maxX, run.xEnd)
                match.maxY = maxOf(match.maxY, run.y)
                match.redCount += run.redCount
                match.strengthSum += run.strengthSum
            } else {
                clusters += Cluster(run.xStart, run.xEnd, run.y, run.y, run.redCount, run.strengthSum)
            }
        }

        val minRedPixels = if (width >= 480) 14 else 9

        val candidates = clusters.filter { c ->
            val cw = (c.maxX - c.minX + 1).toFloat()
            val ch = (c.maxY - c.minY + 1).toFloat()
            val aspect = cw / ch.coerceAtLeast(1f)
            val density = c.redCount.toFloat() / (cw * ch).coerceAtLeast(1f)
            cw >= minBandWidthPx &&
                cw <= maxBandWidthPx &&
                ch >= 2f &&
                ch <= maxNameplateHeightPx &&
                aspect >= 2.2f &&
                c.redCount >= minRedPixels &&
                density in 0.08f..0.85f
        }

        val best = candidates
            .filter { hasVerticalContrast(pixels, width, height, it, minContrastDiff = 45f) }
            .maxByOrNull { scoreCluster(it, width, height) }
            ?: return null

        return toVisualHit(best, width, height, isNameplate = true, nowMs = nowMs)
    }

    /**
     * Rejects smooth orange-red planet surfaces / nebula gradients by verifying that pixels
     * immediately above and below the candidate band have much lower red-excess than the band itself.
     */
    private fun hasVerticalContrast(
        pixels: IntArray,
        width: Int,
        height: Int,
        cluster: Cluster,
        minContrastDiff: Float,
    ): Boolean {
        val avgInnerExcess = (cluster.strengthSum / cluster.redCount.coerceAtLeast(1)) * 255f
        val gap = (height * 0.015f).toInt().coerceIn(2, 6)
        val topSampleY = (cluster.minY - gap).coerceAtLeast(0)
        val botSampleY = (cluster.maxY + gap).coerceAtMost(height - 1)
        val step = ((cluster.maxX - cluster.minX) / 12).coerceAtLeast(1)

        var sumOuterExcess = 0f
        var samples = 0
        var x = cluster.minX
        while (x <= cluster.maxX) {
            val topPx = pixels[topSampleY * width + x]
            val tr = (topPx ushr 16) and 0xFF
            val tg = (topPx ushr 8) and 0xFF
            val tb = topPx and 0xFF
            sumOuterExcess += (tr - maxOf(tg, tb)).coerceAtLeast(0)

            val botPx = pixels[botSampleY * width + x]
            val br = (botPx ushr 16) and 0xFF
            val bg = (botPx ushr 8) and 0xFF
            val bb = botPx and 0xFF
            sumOuterExcess += (br - maxOf(bg, bb)).coerceAtLeast(0)

            samples += 2
            x += step
        }

        val avgOuterExcess = if (samples > 0) sumOuterExcess / samples else 0f
        return (avgInnerExcess - avgOuterExcess) >= minContrastDiff
    }

    private fun scoreCluster(c: Cluster, width: Int, height: Int): Float {
        val cx = ((c.minX + c.maxX) * 0.5f) / width
        val cy = ((c.minY + c.maxY) * 0.5f) / height
        val dx = cx - 0.5f
        val dy = cy - 0.5f
        val centerBonus = 1f - sqrt((dx * dx + dy * dy).toDouble()).toFloat()
        val avgStr = c.strengthSum / c.redCount.coerceAtLeast(1)
        return avgStr * 0.55f + centerBonus * 0.45f
    }

    private fun toVisualHit(
        best: Cluster,
        width: Int,
        height: Int,
        isNameplate: Boolean,
        nowMs: Long,
    ): VisualEnemyHit {
        val avgStr = best.strengthSum / best.redCount.coerceAtLeast(1)
        val cx = ((best.minX + best.maxX) * 0.5f) / width
        val cy = ((best.minY + best.maxY) * 0.5f) / height
        val wn = (best.maxX - best.minX + 1).toFloat() / width
        val hn = (best.maxY - best.minY + 1).toFloat() / height
        val conf = ((if (isNameplate) 0.52f else 0.58f) + avgStr * 0.40f).coerceIn(0.50f, 0.96f)
        return VisualEnemyHit(
            centerX = cx.coerceIn(0f, 1f),
            centerY = cy.coerceIn(0f, 1f),
            widthNorm = wn.coerceIn(0f, 1f),
            heightNorm = hn.coerceIn(0f, 1f),
            confidence = conf,
            detectedAtMs = nowMs,
            isNameplate = isNameplate,
        )
    }
}

