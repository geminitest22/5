package com.example.vision

import com.example.core.DetectedObject
import com.example.core.NormalizedBox
import com.example.core.VisionConfig
import com.example.core.VisionEngineType
import com.example.core.VisualFeatureVector
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class SceneAnalysisResult(
    val detections: List<DetectedObject>,
    val engineType: VisionEngineType,
    val maskPixels: IntArray? = null,
    val maskWidth: Int = 0,
    val maskHeight: Int = 0,
)

/**
 * Unified interface for real-time multi-class game frame recognition.
 * Implemented by [OpenCvSceneAnalyzer] (native OpenCV 4.12) and [KotlinSceneAnalyzer]
 * (pure-Kotlin fallback for JVM tests or unsupported ABIs).
 */
interface SceneAnalyzer {
    val engineType: VisionEngineType
    fun analyze(
        pixels: IntArray,
        width: Int,
        height: Int,
        config: VisionConfig,
        includeMaskPreview: Boolean = false,
    ): SceneAnalysisResult

    fun resetTemporalState()
}

/**
 * Pure-Kotlin multi-class computer-vision analyzer producing 12-D visual descriptors
 * and delegating classification to [VisualPrototypeLearner].
 */
class KotlinSceneAnalyzer(
    private val learner: VisualPrototypeLearner,
) : SceneAnalyzer {

    override val engineType: VisionEngineType = VisionEngineType.KOTLIN_FALLBACK

    private var prevGray = FloatArray(0)
    private var prevW = 0
    private var prevH = 0

    override fun resetTemporalState() {
        prevGray = FloatArray(0)
        prevW = 0
        prevH = 0
    }

    override fun analyze(
        pixels: IntArray,
        width: Int,
        height: Int,
        config: VisionConfig,
        includeMaskPreview: Boolean,
    ): SceneAnalysisResult {
        val total = width * height
        if (width <= 2 || height <= 2 || pixels.size < total) {
            return SceneAnalysisResult(emptyList(), engineType)
        }

        val lum = FloatArray(total)
        val sat = FloatArray(total)
        val hue = FloatArray(total)
        val edges = FloatArray(total)
        val motion = FloatArray(total)
        val mask = ByteArray(total)
        val visited = BooleanArray(total)

        val minLum = config.minGrayLuminance.coerceIn(20, 240).toFloat()
        val maxSat = config.maxColorSaturation.coerceIn(0.05f, 0.85f)
        val hasPrev = prevW == width && prevH == height && prevGray.size == total

        // Pass 1: RGB -> HSV / Luminance + temporal motion diff
        for (i in 0 until total) {
            val argb = pixels[i]
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF

            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val delta = (maxC - minC).toFloat()
            val s = if (maxC == 0) 0f else delta / maxC.toFloat()
            val l = 0.299f * r + 0.587f * g + 0.114f * b
            val h = if (delta <= 1e-3f) {
                0f
            } else {
                when (maxC) {
                    r -> ((g - b) / delta).let { if (it < 0f) it + 6f else it } * 60f
                    g -> (((b - r) / delta) + 2f) * 60f
                    else -> (((r - g) / delta) + 4f) * 60f
                }
            }

            lum[i] = l
            sat[i] = s
            hue[i] = h
            if (hasPrev) {
                motion[i] = if (abs(l - prevGray[i]) > 18f) 1f else 0f
            }
        }

        prevGray = lum.copyOf()
        prevW = width
        prevH = height

        // Pass 2: Simple Sobel gradient edge magnitude + combined multi-class foreground mask
        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                val i = row + x
                val gx = abs(lum[i + 1] - lum[i - 1])
                val gy = abs(lum[i + width] - lum[i - width])
                val edgeMag = gx + gy
                edges[i] = if (edgeMag > 52f) 1f else 0f

                val achromaticFg = lum[i] >= minLum && sat[i] <= maxSat
                val chromaticFg = sat[i] > maxSat && lum[i] >= 55f
                val obstacleEdgeFg = edgeMag > 65f && lum[i] >= 36f
                mask[i] = when {
                    achromaticFg -> 1 // gray/white candidate
                    chromaticFg -> 2 // colorful ship/enemy candidate
                    obstacleEdgeFg -> 3 // structural edge/obstacle/HUD candidate
                    else -> 0
                }
            }
        }

        // Pass 3: Connected-component extraction -> 12-D descriptors -> learner.classify()
        val queue = IntArray(total)
        val compPixels = IntArray(min(total, 16000))
        val minDim = min(width, height).toFloat()
        val minArea = (total * 0.00055f).toInt().coerceAtLeast(18)
        val maxArea = (total * 0.24f).toInt()
        val candidates = ArrayList<DetectedObject>(24)

        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                val start = row + x
                if (mask[start].toInt() == 0 || visited[start]) continue

                var qH = 0
                var qT = 0
                queue[qT++] = start
                visited[start] = true

                var count = 0
                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                var perimeter = 0

                while (qH < qT) {
                    val idx = queue[qH++]
                    val px = idx % width
                    val py = idx / width
                    if (count < compPixels.size) compPixels[count] = idx
                    count++

                    if (px < minX) minX = px
                    if (px > maxX) maxX = px
                    if (py < minY) minY = py
                    if (py > maxY) maxY = py

                    if (px == 0 || mask[idx - 1].toInt() == 0 ||
                        px == width - 1 || mask[idx + 1].toInt() == 0 ||
                        py == 0 || mask[idx - width].toInt() == 0 ||
                        py == height - 1 || mask[idx + width].toInt() == 0
                    ) {
                        perimeter++
                    }

                    for (ny in max(0, py - 1)..min(height - 1, py + 1)) {
                        val nRow = ny * width
                        for (nx in max(0, px - 1)..min(width - 1, px + 1)) {
                            if (nx == px && ny == py) continue
                            val nIdx = nRow + nx
                            if (mask[nIdx].toInt() != 0 && !visited[nIdx]) {
                                visited[nIdx] = true
                                queue[qT++] = nIdx
                            }
                        }
                    }
                }

                if (count < minArea || count > maxArea) continue

                val boxW = (maxX - minX + 1).coerceAtLeast(1)
                val boxH = (maxY - minY + 1).coerceAtLeast(1)
                val aspect = min(boxW, boxH).toFloat() / max(boxW, boxH).toFloat()
                val rectFill = (count.toFloat() / (boxW * boxH).toFloat()).coerceIn(0f, 1f)
                val estRadius = (boxW + boxH) * 0.25f
                val perimF = perimeter.toFloat().coerceAtLeast(1f)
                val circ = (1f - abs(perimF / (2f * PI.toFloat() * estRadius).coerceAtLeast(1f) - 1f) / 0.85f)
                    .coerceIn(0f, 1f)

                val sampled = min(count, compPixels.size)
                var lumSum = 0.0
                var satSum = 0.0
                var cosSum = 0.0
                var sinSum = 0.0
                var edgeSum = 0f
                var motionSum = 0f
                var coreSum = 0.0
                var coreCnt = 0
                var rimSum = 0.0
                var rimCnt = 0
                val cx = (minX + maxX) * 0.5f
                val cy = (minY + maxY) * 0.5f

                for (i in 0 until sampled) {
                    val idx = compPixels[i]
                    val px = idx % width
                    val py = idx / width
                    val l = lum[idx]
                    lumSum += l
                    satSum += sat[idx]
                    val rad = Math.toRadians(hue[idx].toDouble())
                    cosSum += cos(rad)
                    sinSum += sin(rad)
                    edgeSum += edges[idx]
                    motionSum += motion[idx]

                    val d = sqrt((px - cx) * (px - cx) + (py - cy) * (py - cy))
                    if (d <= estRadius * 0.50f) {
                        coreSum += l
                        coreCnt++
                    } else if (d >= estRadius * 0.65f) {
                        rimSum += l
                        rimCnt++
                    }
                }

                val meanLumNorm = ((lumSum / sampled) / 255.0).toFloat().coerceIn(0f, 1f)
                val meanSat = (satSum / sampled).toFloat().coerceIn(0f, 1f)
                val hueCos = (((cosSum / sampled) + 1.0) * 0.5).toFloat().coerceIn(0f, 1f)
                val hueSin = (((sinSum / sampled) + 1.0) * 0.5).toFloat().coerceIn(0f, 1f)
                val edgeDensity = (edgeSum / sampled).coerceIn(0f, 1f)
                val motionScore = (motionSum / sampled).coerceIn(0f, 1f)
                val radialHighlight = if (coreCnt > 0 && rimCnt > 0) {
                    val diff = ((coreSum / coreCnt) - (rimSum / rimCnt)).toFloat() / 100f
                    (0.5f + diff).coerceIn(0f, 1f)
                } else 0.5f

                val symmetry = computeHorizontalSymmetry(
                    lum = lum,
                    width = width,
                    minX = minX,
                    maxX = maxX,
                    minY = minY,
                    maxY = maxY,
                )

                val features = VisualFeatureVector(
                    normArea = (count.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                    aspectRatio = aspect.coerceIn(0f, 1f),
                    rectFillRatio = rectFill,
                    circularity = circ,
                    meanLuminance = meanLumNorm,
                    meanSaturation = meanSat,
                    hueCos = hueCos,
                    hueSin = hueSin,
                    edgeDensity = edgeDensity,
                    verticalSymmetry = symmetry,
                    radialHighlight = radialHighlight,
                    centerY = (cy / height).coerceIn(0f, 1f),
                )

                val decision = learner.classify(features, motionScore, config)
                if (decision.suppressed) continue
                if (decision.confidence < config.minConfidence * 0.72f) continue

                candidates += DetectedObject(
                    box = NormalizedBox(
                        left = (minX.toFloat() / width).coerceIn(0f, 1f),
                        top = (minY.toFloat() / height).coerceIn(0f, 1f),
                        right = ((maxX + 1).toFloat() / width).coerceIn(0f, 1f),
                        bottom = ((maxY + 1).toFloat() / height).coerceIn(0f, 1f),
                    ),
                    centerX = (cx / width).coerceIn(0f, 1f),
                    centerY = (cy / height).coerceIn(0f, 1f),
                    radiusNorm = (estRadius / minDim).coerceIn(0.006f, 0.45f),
                    objectClass = decision.objectClass,
                    confidence = decision.confidence,
                    circularity = circ,
                    fillRatio = rectFill,
                    meanLuminance = meanLumNorm * 255f,
                    motionScore = motionScore,
                    pixelArea = count,
                    source = decision.source,
                    features = features,
                )
            }
        }

        val maskOut = if (includeMaskPreview) buildMultiClassMaskPixels(mask, lum, total) else null
        return SceneAnalysisResult(
            detections = nonMaxSuppress(candidates, 0.45f),
            engineType = engineType,
            maskPixels = maskOut,
            maskWidth = if (maskOut != null) width else 0,
            maskHeight = if (maskOut != null) height else 0,
        )
    }

    companion object {
        fun computeHorizontalSymmetry(
            lum: FloatArray,
            width: Int,
            minX: Int,
            maxX: Int,
            minY: Int,
            maxY: Int,
        ): Float {
            val boxW = maxX - minX + 1
            val boxH = maxY - minY + 1
            if (boxW < 4 || boxH < 4) return 0.5f
            val stepY = max(1, boxH / 12)
            val halfW = boxW / 2
            val stepX = max(1, halfW / 8)
            var diffSum = 0f
            var samples = 0

            var y = minY
            while (y <= maxY) {
                val row = y * width
                var dx = 0
                while (dx < halfW) {
                    val leftLum = lum[row + (minX + dx)]
                    val rightLum = lum[row + (maxX - dx)]
                    diffSum += abs(leftLum - rightLum) / 255f
                    samples++
                    dx += stepX
                }
                y += stepY
            }
            return if (samples == 0) 0.5f else (1f - (diffSum / samples) * 1.4f).coerceIn(0f, 1f)
        }

        fun buildMultiClassMaskPixels(mask: ByteArray, lum: FloatArray, total: Int): IntArray {
            val out = IntArray(total)
            for (i in 0 until total) {
                out[i] = when (mask[i].toInt()) {
                    1 -> {
                        val v = lum[i].toInt().coerceIn(110, 255)
                        (0xFF shl 24) or (v shl 16) or (min(255, v + 12) shl 8) or 255
                    }
                    2 -> (0xFF shl 24) or (0xFF shl 16) or (0x52 shl 8) or 0x62
                    3 -> (0xFF shl 24) or (0xFF shl 16) or (0xB3 shl 8) or 0x00
                    else -> {
                        val dim = (lum[i] * 0.12f).toInt().coerceIn(0, 24)
                        (0xFF shl 24) or (dim shl 16) or ((dim + 5).coerceAtMost(255) shl 8) or (dim + 12).coerceAtMost(255)
                    }
                }
            }
            return out
        }

        fun nonMaxSuppress(candidates: List<DetectedObject>, iouThreshold: Float): List<DetectedObject> {
            if (candidates.size <= 1) return candidates
            val sorted = candidates.sortedByDescending { it.confidence }
            val kept = ArrayList<DetectedObject>(sorted.size)
            for (c in sorted) {
                val overlaps = kept.any { computeIoU(it.box, c.box) > iouThreshold }
                if (!overlaps) kept += c
            }
            return kept
        }

        fun computeIoU(a: NormalizedBox, b: NormalizedBox): Float {
            val interLeft = max(a.left, b.left)
            val interTop = max(a.top, b.top)
            val interRight = min(a.right, b.right)
            val interBottom = min(a.bottom, b.bottom)
            val interW = (interRight - interLeft).coerceAtLeast(0f)
            val interH = (interBottom - interTop).coerceAtLeast(0f)
            val interArea = interW * interH
            if (interArea <= 0f) return 0f
            val unionArea = (a.width * a.height) + (b.width * b.height) - interArea
            return if (unionArea <= 0f) 0f else interArea / unionArea
        }
    }
}
