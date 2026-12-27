package com.example.vision

import android.graphics.Bitmap
import com.example.bot.BonusBoxKind
import com.example.bot.BoxTeachDraft
import com.example.bot.LearnedBoxPrototype
import com.example.core.TrackedObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Extracts a compact color/luminance/contrast/size signature around a user's tap point
 * on a Space Aces screenshot or captured frame so Bonus Kutusu, Hediye Paketi, and Palladium
 * crates (as well as false-positive background noise) can be taught interactively.
 */
object BoxSampleExtractor {

    fun extractFromBitmap(
        bitmap: Bitmap,
        normX: Float,
        normY: Float,
        sourceLabel: String = "screenshot",
        nearbyTrack: TrackedObject? = null,
    ): BoxTeachDraft? {
        if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) return null
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val proto = extractPrototype(pixels, w, h, normX, normY, sourceLabel)
        val crop = cropZoomPatch(bitmap, normX, normY)
        return BoxTeachDraft(
            normX = normX.coerceIn(0f, 1f),
            normY = normY.coerceIn(0f, 1f),
            cropBitmap = crop,
            candidate = proto,
            suggestedKind = proto.kind,
            nearbyTrack = nearbyTrack,
        )
    }

    fun extractPrototype(
        pixels: IntArray,
        width: Int,
        height: Int,
        normX: Float,
        normY: Float,
        sourceLabel: String = "screenshot",
        id: Long = System.nanoTime(),
        nowMs: Long = System.currentTimeMillis(),
    ): LearnedBoxPrototype {
        val cx = (normX.coerceIn(0.02f, 0.98f) * width).toInt().coerceIn(2, width - 3)
        val cy = (normY.coerceIn(0.02f, 0.98f) * height).toInt().coerceIn(2, height - 3)

        val rx = (width * 0.024f).toInt().coerceIn(5, 22)
        val ry = (height * 0.040f).toInt().coerceIn(5, 22)
        val x0 = (cx - rx).coerceAtLeast(1)
        val x1 = (cx + rx).coerceAtMost(width - 2)
        val y0 = (cy - ry).coerceAtLeast(1)
        val y1 = (cy + ry).coerceAtMost(height - 2)

        // Estimate local surrounding space/planet background RGB & luminance from 1-ring border
        val ringGap = max(3, rx / 2)
        val bx0 = (x0 - ringGap).coerceAtLeast(0)
        val bx1 = (x1 + ringGap).coerceAtMost(width - 1)
        val by0 = (y0 - ringGap).coerceAtLeast(0)
        val by1 = (y1 + ringGap).coerceAtMost(height - 1)
        var bgR = 0f
        var bgG = 0f
        var bgB = 0f
        var bgCount = 0
        for (bx in bx0..bx1 step 2) {
            for (by in arrayOf(by0, by1)) {
                val px = pixels[by * width + bx]
                bgR += (px ushr 16) and 0xFF
                bgG += (px ushr 8) and 0xFF
                bgB += px and 0xFF
                bgCount++
            }
        }
        for (by in by0..by1 step 2) {
            for (bx in arrayOf(bx0, bx1)) {
                val px = pixels[by * width + bx]
                bgR += (px ushr 16) and 0xFF
                bgG += (px ushr 8) and 0xFF
                bgB += px and 0xFF
                bgCount++
            }
        }
        val safeBgCount = bgCount.coerceAtLeast(1)
        bgR /= safeBgCount
        bgG /= safeBgCount
        bgB /= safeBgCount
        val bgLum = 0.299f * bgR + 0.587f * bgG + 0.114f * bgB

        // Score each pixel inside patch by contrast relative to background + center proximity
        data class SamplePx(
            val x: Int,
            val y: Int,
            val r: Int,
            val g: Int,
            val b: Int,
            val hue: Float,
            val sat: Float,
            val lum: Float,
            val contrast: Float,
        )

        val candidates = ArrayList<SamplePx>((x1 - x0 + 1) * (y1 - y0 + 1))
        for (y in y0..y1) {
            val rowOff = y * width
            for (x in x0..x1) {
                val px = pixels[rowOff + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val (hue, sat, lum) = rgbToHslQuick(r, g, b)
                val dr = r - bgR
                val dg = g - bgG
                val db = b - bgB
                val rgbDist = sqrt((dr * dr + dg * dg + db * db).toDouble()).toFloat() * 0.6f
                val lumBoost = (lum - bgLum).coerceAtLeast(0f) * 0.5f
                val dxNorm = abs(x - cx).toFloat() / rx.coerceAtLeast(1)
                val dyNorm = abs(y - cy).toFloat() / ry.coerceAtLeast(1)
                val centerBias = (1f - 0.35f * (dxNorm + dyNorm) * 0.5f).coerceIn(0.6f, 1.0f)
                val score = (rgbDist + lumBoost) * centerBias
                candidates += SamplePx(x, y, r, g, b, hue, sat, lum, score)
            }
        }

        // Take top contrasting core pixels (minimum 6, up to 35% of patch)
        candidates.sortByDescending { it.contrast }
        val peakContrast = candidates.firstOrNull()?.contrast ?: 0f
        val cutoff = (peakContrast * 0.52f).coerceAtLeast(18f)
        var core = candidates.filter { it.contrast >= cutoff }
        if (core.size < 6) {
            core = candidates.take(min(12, candidates.size))
        }

        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var sumSat = 0f
        var sumLum = 0f
        var sumContrast = 0f
        var sinSum = 0.0
        var cosSum = 0.0
        var minX = width
        var maxX = 0
        var minY = height
        var maxY = 0
        var satWeightSum = 0.0

        for (p in core) {
            sumR += p.r
            sumG += p.g
            sumB += p.b
            sumSat += p.sat
            sumLum += p.lum
            sumContrast += p.contrast
            val wH = p.sat.toDouble().coerceAtLeast(0.08)
            val rad = Math.toRadians(p.hue.toDouble())
            sinSum += sin(rad) * wH
            cosSum += cos(rad) * wH
            satWeightSum += wH
            minX = min(minX, p.x)
            maxX = max(maxX, p.x)
            minY = min(minY, p.y)
            maxY = max(maxY, p.y)
        }

        val n = core.size.coerceAtLeast(1)
        val meanR = (sumR / n).toInt().coerceIn(0, 255)
        val meanG = (sumG / n).toInt().coerceIn(0, 255)
        val meanB = (sumB / n).toInt().coerceIn(0, 255)
        val meanSat = (sumSat / n).coerceIn(0f, 1f)
        val meanLum = (sumLum / n).coerceIn(0f, 255f)
        val meanContrast = (sumContrast / n).coerceIn(0f, 255f)

        var meanHueDeg = (atan2(sinSum, cosSum) * 180.0 / PI).toFloat()
        if (meanHueDeg < 0f) meanHueDeg += 360f

        var maxHueSpread = 22f
        for (p in core) {
            if (p.sat >= 0.14f) {
                val diff = angularDistanceDeg(p.hue, meanHueDeg)
                if (diff <= 55f) {
                    maxHueSpread = max(maxHueSpread, diff + 12f)
                }
            }
        }
        val spread = maxHueSpread.coerceIn(24f, 44f)
        val minHueDeg = ((meanHueDeg - spread) % 360f + 360f) % 360f
        val maxHueDeg = ((meanHueDeg + spread) % 360f + 360f) % 360f

        val minSat = if (meanSat < 0.16f) 0f else (meanSat - 0.24f).coerceIn(0.10f, 0.72f)
        val minLum = (meanLum - 48f).coerceIn(55f, 190f)

        val coreW = ((maxX - minX + 1).toFloat() / width).coerceIn(0.009f, 0.060f)
        val coreH = ((maxY - minY + 1).toFloat() / height).coerceIn(0.014f, 0.095f)

        var localCrimson = 0
        var localCobalt = 0
        var localCyan = 0
        for (c in candidates) {
            if (BonusBoxDetector.isCrimsonRibbonPixel(c.r, c.g, c.b)) localCrimson++
            else if (BonusBoxDetector.isCyanCapsulePixel(c.r, c.g, c.b)) localCyan++
            else if (BonusBoxDetector.isCobaltGiftPixel(c.r, c.g, c.b)) localCobalt++
        }

        val suggested = suggestKind(meanR, meanG, meanB, meanHueDeg, meanSat, localCrimson, localCobalt, localCyan)

        return LearnedBoxPrototype(
            id = id,
            kind = suggested,
            isNegativeSuppression = false,
            centerHueDeg = meanHueDeg,
            minHueDeg = minHueDeg,
            maxHueDeg = maxHueDeg,
            meanSat = meanSat,
            minSat = minSat,
            meanLum = meanLum,
            minLum = minLum,
            meanR = meanR,
            meanG = meanG,
            meanB = meanB,
            contrastDelta = meanContrast,
            widthNorm = coreW,
            heightNorm = coreH,
            createdAtMs = nowMs,
            sourceLabel = sourceLabel,
        )
    }

    private fun suggestKind(
        r: Int,
        g: Int,
        b: Int,
        hueDeg: Float,
        sat: Float,
        localCrimson: Int = 0,
        localCobalt: Int = 0,
        localCyan: Int = 0,
    ): BonusBoxKind {
        // Real Space Aces Gift Box: crimson ribbon + cobalt/royal-blue cube neighborhood
        if ((localCrimson >= 4 && localCobalt >= 4) || BonusBoxDetector.isCrimsonRibbonPixel(r, g, b)) {
            return BonusBoxKind.GIFT_BOX
        }
        // Real Space Aces electric-cyan Bonus Kutusu capsule
        if ((localCyan >= 6 && localCrimson < 4) || BonusBoxDetector.isCyanCapsulePixel(r, g, b)) {
            return BonusBoxKind.BLUE_BONUS
        }
        // Real Space Aces cobalt/royal-blue Hediye Kutusu cube body
        if (BonusBoxDetector.isCobaltGiftPixel(r, g, b)) {
            return BonusBoxKind.GIFT_BOX
        }
        // Blue / Cyan fallback crates -> Bonus Kutusu
        if (b >= 150 && (b - r) >= 35 && hueDeg in 175f..255f) {
            return BonusBoxKind.BLUE_BONUS
        }
        // Silvery/pale-cyan/iridescent crystal glints -> Palladium
        if (sat <= 0.34f && r >= 120 && g >= 130 && b >= 145) {
            return BonusBoxKind.PALLADIUM
        }
        // Magenta / Pink / Rose / Crimson-Gold festive crates -> Hediye Paketi
        if ((hueDeg >= 275f || hueDeg <= 48f) && sat >= 0.30f) {
            return BonusBoxKind.GIFT_BOX
        }
        // Warm yellow/amber -> Hediye Paketi or Palladium fallback
        return if (r >= 180 && g >= 140 && b <= 130) BonusBoxKind.GIFT_BOX else BonusBoxKind.BLUE_BONUS
    }

    private fun cropZoomPatch(bitmap: Bitmap, normX: Float, normY: Float): Bitmap? {
        return runCatching {
            val w = bitmap.width
            val h = bitmap.height
            val halfW = (w * 0.045f).toInt().coerceIn(20, 72)
            val halfH = (h * 0.075f).toInt().coerceIn(20, 72)
            val cx = (normX.coerceIn(0f, 1f) * w).toInt()
            val cy = (normY.coerceIn(0f, 1f) * h).toInt()
            val left = (cx - halfW).coerceIn(0, (w - 8).coerceAtLeast(0))
            val top = (cy - halfH).coerceIn(0, (h - 8).coerceAtLeast(0))
            val right = (cx + halfW).coerceIn(left + 4, w)
            val bottom = (cy + halfH).coerceIn(top + 4, h)
            Bitmap.createBitmap(bitmap, left, top, (right - left).coerceAtLeast(1), (bottom - top).coerceAtLeast(1))
        }.getOrNull()
    }

    fun rgbToHslQuick(r: Int, g: Int, b: Int): Triple<Float, Float, Float> {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val maxC = max(rf, max(gf, bf))
        val minC = min(rf, min(gf, bf))
        val delta = maxC - minC
        val lum = (0.299f * r + 0.587f * g + 0.114f * b)
        val sat = if (maxC <= 0.001f) 0f else (delta / maxC).coerceIn(0f, 1f)
        val hue = if (delta <= 0.0001f) {
            0f
        } else {
            val raw = when (maxC) {
                rf -> ((gf - bf) / delta) % 6f
                gf -> ((bf - rf) / delta) + 2f
                else -> ((rf - gf) / delta) + 4f
            } * 60f
            if (raw < 0f) raw + 360f else raw
        }
        return Triple(hue, sat, lum)
    }

    fun angularDistanceDeg(a: Float, b: Float): Float {
        val d = abs(a - b) % 360f
        return if (d > 180f) 360f - d else d
    }
}
