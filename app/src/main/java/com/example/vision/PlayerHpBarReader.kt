package com.example.vision

import com.example.bot.BotConfig

/**
 * Pure-Kotlin live player HP bar reader for DarkBot / EBG Bot-style safety logic.
 *
 * Samples the calibrated [BotConfig.hpBarLeft]..[BotConfig.hpBarRight] x
 * [BotConfig.hpBarTop]..[BotConfig.hpBarBottom] strip on the captured frame and estimates
 * the horizontal fill percentage (0..100%) of green / lime / yellow / red HP pixels.
 *
 * Returns `null` when the region does not contain a recognizable HP bar (e.g., outside
 * the game or uncalibrated), so the bot never triggers false fleeing outside Space Aces.
 */
object PlayerHpBarReader {

    fun readPercent(
        pixels: IntArray,
        width: Int,
        height: Int,
        config: BotConfig,
    ): Int? {
        if (width < 40 || height < 40 || pixels.size < width * height) return null

        val x0 = (config.hpBarLeft.coerceIn(0f, 0.95f) * width).toInt()
        val x1 = (config.hpBarRight.coerceIn(0.05f, 1f) * width).toInt()
        val y0 = (config.hpBarTop.coerceIn(0f, 0.95f) * height).toInt()
        val y1 = (config.hpBarBottom.coerceIn(0.03f, 1f) * height).toInt()

        val barW = x1 - x0 + 1
        val barH = y1 - y0 + 1
        if (barW < 10 || barH < 2 || x1 >= width || y1 >= height) return null

        var lastFilledCol = -1
        var filledCols = 0
        var darkBgCols = 0

        for (x in x0..x1) {
            var hpHits = 0
            var darkHits = 0
            for (y in y0..y1) {
                val px = pixels[y * width + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF

                val isGreenHp = g >= 120 && (g - r) >= 28 && (g - b) >= 28
                val isYellowHp = r >= 150 && g >= 125 && b <= 85 && (r - b) >= 65
                val isRedHp = r >= 165 && g <= 85 && b <= 85 && (r - g) >= 80
                val isDarkTrack = r <= 55 && g <= 65 && b <= 75

                if (isGreenHp || isYellowHp || isRedHp) hpHits++
                if (isDarkTrack) darkHits++
            }
            if (hpHits * 2 >= barH) {
                filledCols++
                lastFilledCol = x - x0
            } else if (darkHits * 2 >= barH) {
                darkBgCols++
            }
        }

        // Must resemble a real HP bar (either meaningful filled columns or dark track behind empty portion)
        if (filledCols < 2 && darkBgCols < (barW * 0.5f).toInt()) {
            return null
        }
        val recognizedCols = filledCols + darkBgCols
        if (recognizedCols < (barW * 0.45f).toInt()) {
            return null
        }

        if (filledCols == 0) return 0
        val pctByEnd = ((lastFilledCol + 1) * 100f / barW).toInt()
        return pctByEnd.coerceIn(0, 100)
    }
}
