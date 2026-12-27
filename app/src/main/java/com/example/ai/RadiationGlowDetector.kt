package com.example.ai

import com.example.bot.BotConfig

/**
 * Ultra-fast on-device border vignette classifier that detects Space Aces
 * radiation-zone warning glow on the screen edges while excluding HUD controls
 * (top-right minimap and bottom-right red fire button).
 *
 * Designed to execute in <0.5 ms per frame on ARM64 / Dimensity 9500 cores.
 */
object RadiationGlowDetector {

    fun analyze(
        pixels: IntArray,
        width: Int,
        height: Int,
        botConfig: BotConfig,
        nowMs: Long = System.currentTimeMillis(),
    ): RadiationBorderTelemetry {
        if (width < 40 || height < 40 || pixels.size < width * height) {
            return RadiationBorderTelemetry(detectedAtMs = nowMs)
        }

        val bandX = (width * 0.065f).toInt().coerceIn(3, width / 8)
        val bandY = (height * 0.075f).toInt().coerceIn(3, height / 8)
        val step = (minOf(width, height) / 64).coerceIn(2, 6)

        val mmLeftPx = (botConfig.minimapLeft * width).toInt()
        val mmBottomPx = (botConfig.minimapBottom * height).toInt()
        val fireX = botConfig.fireButtonX * width
        val fireY = botConfig.fireButtonY * height
        val fireR = width * 0.11f

        var leftHits = 0; var leftTotal = 0
        var rightHits = 0; var rightTotal = 0
        var topHits = 0; var topTotal = 0
        var bottomHits = 0; var bottomTotal = 0

        fun isRadiationPixel(argb: Int): Boolean {
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            // Space Aces radiation glow produces saturated crimson/orange-red border haze
            // distinct from neutral deep-space blue/black or muted brown planet rock.
            if (r < 145) return false
            val rgGap = r - g
            val rbGap = r - b
            return rgGap >= 62 && rbGap >= 78 && g <= 115 && b <= 95
        }

        fun insideHudExclusion(x: Int, y: Int): Boolean {
            // Top-right radar minimap
            if (x >= mmLeftPx - 6 && y <= mmBottomPx + 6) return true
            // Bottom-right fire button glow
            val dx = x - fireX
            val dy = y - fireY
            if (dx * dx + dy * dy <= fireR * fireR) return true
            return false
        }

        // Left & Right strips
        var y = bandY
        while (y < height - bandY) {
            var x = 0
            while (x < bandX) {
                leftTotal++
                if (isRadiationPixel(pixels[y * width + x])) leftHits++
                x += step
            }
            x = width - bandX
            while (x < width) {
                if (!insideHudExclusion(x, y)) {
                    rightTotal++
                    if (isRadiationPixel(pixels[y * width + x])) rightHits++
                }
                x += step
            }
            y += step
        }

        // Top & Bottom strips
        var x = bandX
        while (x < width - bandX) {
            var ty = 0
            while (ty < bandY) {
                if (!insideHudExclusion(x, ty)) {
                    topTotal++
                    if (isRadiationPixel(pixels[ty * width + x])) topHits++
                }
                ty += step
            }
            var by = height - bandY
            while (by < height) {
                if (!insideHudExclusion(x, by)) {
                    bottomTotal++
                    if (isRadiationPixel(pixels[by * width + x])) bottomHits++
                }
                by += step
            }
            x += step
        }

        val leftScore = if (leftTotal > 0) leftHits.toFloat() / leftTotal else 0f
        val rightScore = if (rightTotal > 0) rightHits.toFloat() / rightTotal else 0f
        val topScore = if (topTotal > 0) topHits.toFloat() / topTotal else 0f
        val bottomScore = if (bottomTotal > 0) bottomHits.toFloat() / bottomTotal else 0f

        // Overall risk weights max active edge + spread across edges (radiation zone pulses multiple edges)
        val maxEdge = maxOf(leftScore, rightScore, topScore, bottomScore)
        val avgEdge = (leftScore + rightScore + topScore + bottomScore) * 0.25f
        val overall = (maxEdge * 0.65f + avgEdge * 0.35f).coerceIn(0f, 1f)

        // Escape vector pushes ship AWAY from the most intense radiation edges
        val escX = (leftScore - rightScore).coerceIn(-1f, 1f)
        val escY = (topScore - bottomScore).coerceIn(-1f, 1f)
        val isDanger = maxEdge >= 0.42f || overall >= 0.34f

        return RadiationBorderTelemetry(
            overallRisk = overall,
            leftEdge = leftScore,
            rightEdge = rightScore,
            topEdge = topScore,
            bottomEdge = bottomScore,
            isDanger = isDanger,
            escapeVectorX = escX,
            escapeVectorY = escY,
            detectedAtMs = nowMs,
        )
    }
}
