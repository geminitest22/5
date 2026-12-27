package com.example.vision

import com.example.core.DetectedObject
import com.example.core.NormalizedBox
import com.example.core.VisionConfig
import com.example.core.VisionEngineType
import com.example.core.VisualFeatureVector
import org.opencv.android.OpenCVLoader
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real-time multi-class OpenCV 4.12 game scene analyzer.
 *
 * Uses OpenCV Mats, HSV segmentation, Canny edge extraction, morphological closing,
 * inter-frame absdiff motion energy, and external contour geometry to detect:
 * - Player spaceship
 * - Gray and white collectible spheres
 * - Enemies
 * - Obstacles
 * - Game UI elements
 *
 * Falls back cleanly to [KotlinSceneAnalyzer] if native OpenCV binaries are unavailable
 * on the current host ABI or JVM test runner.
 */
class OpenCvSceneAnalyzer(
    private val learner: VisualPrototypeLearner,
) : SceneAnalyzer {

    private val fallback = KotlinSceneAnalyzer(learner)
    private val openCvReady: Boolean = try {
        OpenCVLoader.initLocal()
    } catch (_: Throwable) {
        false
    }

    override val engineType: VisionEngineType
        get() = if (openCvReady) VisionEngineType.OPENCV else VisionEngineType.KOTLIN_FALLBACK

    private var prevGrayMat: Mat? = null

    override fun resetTemporalState() {
        fallback.resetTemporalState()
        try {
            prevGrayMat?.release()
        } catch (_: Throwable) {
        }
        prevGrayMat = null
    }

    override fun analyze(
        pixels: IntArray,
        width: Int,
        height: Int,
        config: VisionConfig,
        includeMaskPreview: Boolean,
    ): SceneAnalysisResult {
        if (!openCvReady || width <= 4 || height <= 4 || pixels.size < width * height) {
            return fallback.analyze(pixels, width, height, config, includeMaskPreview)
        }

        val total = width * height
        val rgbaBytes = ByteArray(total * 4)
        var bIdx = 0
        for (i in 0 until total) {
            val argb = pixels[i]
            rgbaBytes[bIdx++] = ((argb ushr 16) and 0xFF).toByte()
            rgbaBytes[bIdx++] = ((argb ushr 8) and 0xFF).toByte()
            rgbaBytes[bIdx++] = (argb and 0xFF).toByte()
            rgbaBytes[bIdx++] = 0xFF.toByte()
        }

        val rgbaMat = Mat(height, width, CvType.CV_8UC4)
        val rgbMat = Mat()
        val hsvMat = Mat()
        val grayMat = Mat()
        val blurredMat = Mat()
        val achromMask = Mat()
        val chromaMask = Mat()
        val edgesMat = Mat()
        val closedEdgesMat = Mat()
        val combinedMask = Mat()
        val diffMat = Mat()
        val motionMask = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))
        val hierarchy = Mat()
        val contours = ArrayList<MatOfPoint>()

        try {
            rgbaMat.put(0, 0, rgbaBytes)
            Imgproc.cvtColor(rgbaMat, rgbMat, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgbMat, hsvMat, Imgproc.COLOR_RGB2HSV)
            Imgproc.cvtColor(rgbMat, grayMat, Imgproc.COLOR_RGB2GRAY)
            Imgproc.GaussianBlur(grayMat, blurredMat, Size(3.0, 3.0), 0.0)

            // 1. Inter-frame motion energy map (helps separate moving entities vs stationary HUD)
            val prev = prevGrayMat
            val hasMotion = if (prev != null && prev.width() == width && prev.height() == height) {
                Core.absdiff(blurredMat, prev, diffMat)
                Imgproc.threshold(diffMat, motionMask, 18.0, 255.0, Imgproc.THRESH_BINARY)
                true
            } else {
                false
            }
            prevGrayMat?.release()
            prevGrayMat = blurredMat.clone()

            // 2. Achromatic mask (gray & white collectible spheres; OpenCV S range is 0..255)
            val maxSatCv = (config.maxColorSaturation.coerceIn(0.05f, 0.85f) * 255f).toDouble()
            val minLumCv = config.minGrayLuminance.coerceIn(20, 240).toDouble()
            Core.inRange(hsvMat, Scalar(0.0, 0.0, minLumCv), Scalar(180.0, maxSatCv, 255.0), achromMask)

            // 3. Chromatic mask (player ship, colored enemies, active projectiles/indicators)
            Core.inRange(
                hsvMat,
                Scalar(0.0, maxSatCv + 1.0, 58.0),
                Scalar(180.0, 255.0, 255.0),
                chromaMask,
            )

            // 4. Structural edge mask (dark obstacles, asteroids, crisp HUD frames)
            Imgproc.Canny(blurredMat, edgesMat, 55.0, 145.0)
            Imgproc.morphologyEx(edgesMat, closedEdgesMat, Imgproc.MORPH_CLOSE, kernel)

            // Combine masks & smooth isolated noise pixels
            Core.bitwise_or(achromMask, chromaMask, combinedMask)
            Core.bitwise_or(combinedMask, closedEdgesMat, combinedMask)
            Imgproc.morphologyEx(combinedMask, combinedMask, Imgproc.MORPH_OPEN, kernel)

            val contoursInput = combinedMask.clone()
            try {
                // Extract external contours with OpenCV
                Imgproc.findContours(
                    contoursInput,
                    contours,
                    hierarchy,
                    Imgproc.RETR_EXTERNAL,
                    Imgproc.CHAIN_APPROX_SIMPLE,
                )
            } finally {
                contoursInput.release()
            }

            // Read compact raw planes for fast per-contour descriptor sampling
            val hsvBytes = ByteArray(total * 3)
            hsvMat.get(0, 0, hsvBytes)
            val grayBytes = ByteArray(total)
            grayMat.get(0, 0, grayBytes)
            val edgeBytes = ByteArray(total)
            edgesMat.get(0, 0, edgeBytes)
            val motionBytes = if (hasMotion) {
                ByteArray(total).also { motionMask.get(0, 0, it) }
            } else null

            val grayFloat = FloatArray(total) { (grayBytes[it].toInt() and 0xFF).toFloat() }
            val minDim = min(width, height).toFloat()
            val minAreaPx = (total * 0.00050f).toDouble().coerceAtLeast(18.0)
            val maxAreaPx = (total * 0.25f).toDouble()

            val candidates = ArrayList<DetectedObject>(contours.size.coerceAtMost(32))

            for (contour in contours) {
                val area = Imgproc.contourArea(contour)
                if (area < minAreaPx || area > maxAreaPx) continue

                val rect = Imgproc.boundingRect(contour)
                if (rect.width < 4 || rect.height < 4) continue

                val contour2f = org.opencv.core.MatOfPoint2f(*contour.toArray())
                val perimeter = Imgproc.arcLength(contour2f, true).toFloat().coerceAtLeast(1f)
                contour2f.release()

                val boxArea = (rect.width * rect.height).toFloat().coerceAtLeast(1f)
                val rectFill = (area.toFloat() / boxArea).coerceIn(0f, 1f)
                val aspect = min(rect.width, rect.height).toFloat() / max(rect.width, rect.height).toFloat()
                val circularity = ((4.0 * PI * area) / (perimeter * perimeter)).toFloat().coerceIn(0f, 1f)
                val estRadius = (rect.width + rect.height) * 0.25f

                // Sample HSV, luminance, edge density, motion, and radial shading inside bounding box
                var lumSum = 0.0
                var satSum = 0.0
                var cosSum = 0.0
                var sinSum = 0.0
                var edgeSum = 0f
                var motionSum = 0f
                var coreLumSum = 0.0
                var coreCnt = 0
                var rimLumSum = 0.0
                var rimCnt = 0
                var sampled = 0

                val cx = rect.x + rect.width * 0.5f
                val cy = rect.y + rect.height * 0.5f
                val step = max(1, min(rect.width, rect.height) / 14)

                var py = rect.y
                while (py < rect.y + rect.height && py < height) {
                    val row = py * width
                    var px = rect.x
                    while (px < rect.x + rect.width && px < width) {
                        val idx = row + px
                        val hDeg = (hsvBytes[idx * 3].toInt() and 0xFF) * 2.0 // OpenCV H is 0..179
                        val sNorm = (hsvBytes[idx * 3 + 1].toInt() and 0xFF) / 255.0
                        val lumVal = grayFloat[idx]
                        lumSum += lumVal
                        satSum += sNorm
                        val rad = Math.toRadians(hDeg)
                        cosSum += cos(rad)
                        sinSum += sin(rad)
                        if ((edgeBytes[idx].toInt() and 0xFF) > 0) edgeSum += 1f
                        if (motionBytes != null && (motionBytes[idx].toInt() and 0xFF) > 0) motionSum += 1f

                        val dist = sqrt((px - cx) * (px - cx) + (py - cy) * (py - cy))
                        if (dist <= estRadius * 0.50f) {
                            coreLumSum += lumVal
                            coreCnt++
                        } else if (dist >= estRadius * 0.65f) {
                            rimLumSum += lumVal
                            rimCnt++
                        }
                        sampled++
                        px += step
                    }
                    py += step
                }
                if (sampled == 0) continue

                val meanLumNorm = ((lumSum / sampled) / 255.0).toFloat().coerceIn(0f, 1f)
                val meanSat = (satSum / sampled).toFloat().coerceIn(0f, 1f)
                val hueCos = (((cosSum / sampled) + 1.0) * 0.5).toFloat().coerceIn(0f, 1f)
                val hueSin = (((sinSum / sampled) + 1.0) * 0.5).toFloat().coerceIn(0f, 1f)
                val edgeDensity = (edgeSum / sampled).coerceIn(0f, 1f)
                val motionScore = (motionSum / sampled).coerceIn(0f, 1f)
                val radialHighlight = if (coreCnt > 0 && rimCnt > 0) {
                    val diff = ((coreLumSum / coreCnt) - (rimLumSum / rimCnt)).toFloat() / 100f
                    (0.5f + diff).coerceIn(0f, 1f)
                } else 0.5f

                val symmetry = KotlinSceneAnalyzer.computeHorizontalSymmetry(
                    lum = grayFloat,
                    width = width,
                    minX = rect.x.coerceIn(0, width - 1),
                    maxX = (rect.x + rect.width - 1).coerceIn(0, width - 1),
                    minY = rect.y.coerceIn(0, height - 1),
                    maxY = (rect.y + rect.height - 1).coerceIn(0, height - 1),
                )

                val features = VisualFeatureVector(
                    normArea = (area.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                    aspectRatio = aspect.coerceIn(0f, 1f),
                    rectFillRatio = rectFill,
                    circularity = circularity,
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
                        left = (rect.x.toFloat() / width).coerceIn(0f, 1f),
                        top = (rect.y.toFloat() / height).coerceIn(0f, 1f),
                        right = ((rect.x + rect.width).toFloat() / width).coerceIn(0f, 1f),
                        bottom = ((rect.y + rect.height).toFloat() / height).coerceIn(0f, 1f),
                    ),
                    centerX = (cx / width).coerceIn(0f, 1f),
                    centerY = (cy / height).coerceIn(0f, 1f),
                    radiusNorm = (estRadius / minDim).coerceIn(0.006f, 0.45f),
                    objectClass = decision.objectClass,
                    confidence = decision.confidence,
                    circularity = circularity,
                    fillRatio = rectFill,
                    meanLuminance = meanLumNorm * 255f,
                    motionScore = motionScore,
                    pixelArea = area.toInt(),
                    source = decision.source,
                    features = features,
                )
            }

            val maskPixels = if (includeMaskPreview) {
                val aBytes = ByteArray(total)
                achromMask.get(0, 0, aBytes)
                val cBytes = ByteArray(total)
                chromaMask.get(0, 0, cBytes)
                val codeMask = ByteArray(total) { i ->
                    when {
                        (aBytes[i].toInt() and 0xFF) > 0 -> 1
                        (cBytes[i].toInt() and 0xFF) > 0 -> 2
                        (edgeBytes[i].toInt() and 0xFF) > 0 -> 3
                        else -> 0
                    }
                }
                KotlinSceneAnalyzer.buildMultiClassMaskPixels(codeMask, grayFloat, total)
            } else null

            return SceneAnalysisResult(
                detections = KotlinSceneAnalyzer.nonMaxSuppress(candidates, 0.45f),
                engineType = VisionEngineType.OPENCV,
                maskPixels = maskPixels,
                maskWidth = if (maskPixels != null) width else 0,
                maskHeight = if (maskPixels != null) height else 0,
            )
        } catch (_: Throwable) {
            return fallback.analyze(pixels, width, height, config, includeMaskPreview)
        } finally {
            contours.forEach { it.release() }
            hierarchy.release()
            kernel.release()
            rgbaMat.release()
            rgbMat.release()
            hsvMat.release()
            grayMat.release()
            blurredMat.release()
            achromMask.release()
            chromaMask.release()
            edgesMat.release()
            closedEdgesMat.release()
            combinedMask.release()
            diffMat.release()
            motionMask.release()
        }
    }
}
