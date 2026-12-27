package com.example.vision

import com.example.bot.BotConfig
import com.example.bot.PortalDetection
import com.example.bot.PortalSource
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin Space Aces jump-gate (portal) detector.
 *
 * Recognizes portals from two visual channels in <1 ms:
 * 1. **Playfield swirling cyan/blue jump-gate rings**: bright luminous cyan/electric-blue
 *    circular/elliptical gates floating in deep space (strictly excluding HUD, radar,
 *    left joystick, and bottom-right fire/ammo wheel).
 * 2. **Minimap portal blips**: bright cyan/sky-blue markers inside the calibrated
 *    top-right radar minimap (excluding the radar outer rim and central player ship cross).
 */
object PortalDetector {

    private data class Run(
        val y: Int,
        val xStart: Int,
        val xEnd: Int,
        val pixelCount: Int,
        val strengthSum: Float,
    )

    private data class Cluster(
        var minX: Int,
        var maxX: Int,
        var minY: Int,
        var maxY: Int,
        var pixelCount: Int,
        var strengthSum: Float,
    )

    fun detect(
        pixels: IntArray,
        width: Int,
        height: Int,
        botConfig: BotConfig,
        nowMs: Long = System.currentTimeMillis(),
    ): List<PortalDetection> {
        if (width < 48 || height < 48 || pixels.size < width * height) return emptyList()
        val playfield = detectPlayfieldPortals(pixels, width, height, botConfig, nowMs)
        val minimap = detectMinimapPortals(pixels, width, height, botConfig, nowMs)
        return (playfield + minimap).take(6)
    }

    fun detectPlayfieldPortals(
        pixels: IntArray,
        width: Int,
        height: Int,
        botConfig: BotConfig,
        nowMs: Long = System.currentTimeMillis(),
    ): List<PortalDetection> {
        if (width < 48 || height < 48 || pixels.size < width * height) return emptyList()

        val minX = (width * 0.04f).toInt().coerceAtLeast(1)
        val maxX = (width * 0.96f).toInt().coerceAtMost(width - 2)
        val minY = (height * 0.07f).toInt().coerceAtLeast(1)
        val maxY = (height * 0.91f).toInt().coerceAtMost(height - 2)

        val padX = (width * 0.012f).toInt().coerceAtLeast(2)
        val padY = (height * 0.018f).toInt().coerceAtLeast(2)
        val mmLeft = (width * botConfig.minimapLeft).toInt() - padX
        val mmRight = (width * botConfig.minimapRight).toInt() + padX
        val mmTop = (height * botConfig.minimapTop).toInt() - padY
        val mmBottom = (height * botConfig.minimapBottom).toInt() + padY

        val fireCx = botConfig.fireButtonX * width
        val fireCy = botConfig.fireButtonY * height
        val fireExR2 = max(width * 0.09f, height * 0.16f).let { it * it }

        val joyCx = botConfig.joystickX * width
        val joyCy = botConfig.joystickY * height
        val joyExR2 = max(width * 0.10f, height * 0.18f).let { it * it }

        fun isExcludedHud(x: Int, y: Int): Boolean {
            if (x in mmLeft..mmRight && y in mmTop..mmBottom) return true
            val nx = x.toFloat() / width
            val ny = y.toFloat() / height
            // Top-left HP / stats HUD & floating overlay bar
            if (nx <= 0.42f && ny <= 0.21f) return true
            // Left movement wheel
            if (nx <= 0.24f && ny >= 0.35f) return true
            val jdx = x - joyCx
            val jdy = y - joyCy
            if (jdx * jdx + jdy * jdy <= joyExR2) return true
            // Bottom-right attack wheel & ammo slots
            if (nx >= 0.58f && ny >= 0.48f) return true
            val fdx = x - fireCx
            val fdy = y - fireCy
            if (fdx * fdx + fdy * fdy <= fireExR2) return true
            return false
        }

        val maxGapPx = (width * 0.022f).toInt().coerceIn(3, 14)
        val minWidthPx = (width * 0.042f).toInt().coerceAtLeast(10)
        val maxWidthPx = (width * 0.32f).toInt().coerceAtLeast(minWidthPx + 10)
        val minHeightPx = (height * 0.050f).toInt().coerceAtLeast(8)
        val maxHeightPx = (height * 0.40f).toInt().coerceAtLeast(minHeightPx + 10)

        val runs = ArrayList<Run>(32)

        for (y in minY..maxY) {
            val rowOffset = y * width
            var inRun = false
            var runStart = 0
            var lastHitX = 0
            var hitCount = 0
            var strengthSum = 0f

            for (x in minX..maxX) {
                val px = pixels[rowOffset + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF

                // Luminous cyan / electric-blue swirling jump-gate rim
                val isPortalCyan = !isExcludedHud(x, y) &&
                    b >= 150 &&
                    g >= 100 &&
                    (b - r) >= 34 &&
                    r <= 175

                if (isPortalCyan) {
                    val str = (((b - r) + (g - r).coerceAtLeast(0)) / 360f).coerceIn(0f, 1f)
                    if (!inRun) {
                        inRun = true
                        runStart = x
                        lastHitX = x
                        hitCount = 1
                        strengthSum = str
                    } else {
                        lastHitX = x
                        hitCount++
                        strengthSum += str
                    }
                } else if (inRun && (x - lastHitX) > maxGapPx) {
                    val spanW = lastHitX - runStart + 1
                    if (hitCount >= 3 && spanW <= maxWidthPx) {
                        runs += Run(y, runStart, lastHitX, hitCount, strengthSum)
                    }
                    inRun = false
                }
            }
            if (inRun) {
                val spanW = lastHitX - runStart + 1
                if (hitCount >= 3 && spanW <= maxWidthPx) {
                    runs += Run(y, runStart, lastHitX, hitCount, strengthSum)
                }
            }
        }

        if (runs.isEmpty()) return emptyList()

        val clusters = ArrayList<Cluster>(12)
        val verticalBridge = (height * 0.020f).toInt().coerceIn(3, 8)
        for (run in runs) {
            val match = clusters.firstOrNull { c ->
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
            } else {
                clusters += Cluster(run.xStart, run.xEnd, run.y, run.y, run.pixelCount, run.strengthSum)
            }
        }

        // Merge nearby overlapping arcs belonging to the same circular portal ring
        val merged = mergeNearbyClusters(clusters, maxDistPx = (width * 0.03f).toInt().coerceIn(4, 16))

        val minPixels = if (width >= 420) 28 else 16
        return merged
            .asSequence()
            .filter { c ->
                val cw = (c.maxX - c.minX + 1).toFloat()
                val ch = (c.maxY - c.minY + 1).toFloat()
                val aspect = cw / ch.coerceAtLeast(1f)
                val fill = c.pixelCount.toFloat() / (cw * ch).coerceAtLeast(1f)
                cw >= minWidthPx &&
                    cw <= maxWidthPx &&
                    ch >= minHeightPx &&
                    ch <= maxHeightPx &&
                    aspect in 0.52f..1.95f &&
                    c.pixelCount >= minPixels &&
                    fill in 0.08f..0.72f &&
                    hasOuterSpaceContrast(pixels, width, height, c)
            }
            .mapIndexed { idx, c ->
                val cw = (c.maxX - c.minX + 1).toFloat() / width
                val ch = (c.maxY - c.minY + 1).toFloat() / height
                val cx = ((c.minX + c.maxX) * 0.5f) / width
                val cy = ((c.minY + c.maxY) * 0.5f) / height
                val radiusNorm = ((cw + ch) * 0.25f).coerceIn(0.03f, 0.22f)
                val avgStr = c.strengthSum / c.pixelCount.coerceAtLeast(1)
                val conf = (0.54f + avgStr * 0.36f).coerceIn(0.50f, 0.94f)
                PortalDetection(
                    id = "ring-$idx",
                    centerX = cx.coerceIn(0f, 1f),
                    centerY = cy.coerceIn(0f, 1f),
                    radiusNorm = radiusNorm,
                    confidence = conf,
                    source = PortalSource.VISION_RING,
                    detectedAtMs = nowMs,
                )
            }
            .sortedByDescending { it.confidence * (1f + it.radiusNorm) }
            .take(3)
            .toList()
    }

    fun detectMinimapPortals(
        pixels: IntArray,
        width: Int,
        height: Int,
        botConfig: BotConfig,
        nowMs: Long = System.currentTimeMillis(),
    ): List<PortalDetection> {
        if (width < 48 || height < 48 || pixels.size < width * height) return emptyList()

        val ml = (botConfig.minimapLeft.coerceIn(0f, 0.94f) * width).toInt()
        val mr = (botConfig.minimapRight.coerceIn(0.06f, 1f) * width).toInt()
        val mt = (botConfig.minimapTop.coerceIn(0f, 0.94f) * height).toInt()
        val mb = (botConfig.minimapBottom.coerceIn(0.06f, 1f) * height).toInt()

        val mw = mr - ml + 1
        val mh = mb - mt + 1
        if (mw < 14 || mh < 14 || mr >= width || mb >= height) return emptyList()

        val cxPx = (ml + mr) * 0.5f
        val cyPx = (mt + mb) * 0.5f
        val rx = mw * 0.5f
        val ry = mh * 0.5f

        val runs = ArrayList<Run>(16)
        for (y in mt..mb) {
            val rowOffset = y * width
            var inRun = false
            var runStart = 0
            var strengthSum = 0f
            var count = 0

            for (x in ml..mr) {
                val nx = (x - cxPx) / rx
                val ny = (y - cyPx) / ry
                val rad = sqrt((nx * nx + ny * ny).toDouble()).toFloat()
                // Stay strictly inside circular radar interior, away from outer cyan border rim (rad > 0.84)
                // and central ship cross/dot (rad < 0.14)
                val insideRadar = rad in 0.14f..0.84f

                val px = pixels[rowOffset + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val isBlip = insideRadar && b >= 165 && g >= 120 && (b - r) >= 35

                if (isBlip) {
                    val str = ((b - r) / 255f).coerceIn(0f, 1f)
                    if (!inRun) {
                        inRun = true
                        runStart = x
                        count = 1
                        strengthSum = str
                    } else {
                        count++
                        strengthSum += str
                    }
                } else if (inRun) {
                    if (count in 1..(mw / 3).coerceAtLeast(4)) {
                        runs += Run(y, runStart, x - 1, count, strengthSum)
                    }
                    inRun = false
                }
            }
            if (inRun && count in 1..(mw / 3).coerceAtLeast(4)) {
                runs += Run(y, runStart, mr, count, strengthSum)
            }
        }

        if (runs.isEmpty()) return emptyList()

        val clusters = ArrayList<Cluster>(8)
        for (run in runs) {
            val match = clusters.firstOrNull { c ->
                run.y - c.maxY <= 2 &&
                    run.xStart <= c.maxX + 2 &&
                    run.xEnd >= c.minX - 2
            }
            if (match != null) {
                match.minX = min(match.minX, run.xStart)
                match.maxX = max(match.maxX, run.xEnd)
                match.maxY = max(match.maxY, run.y)
                match.pixelCount += run.pixelCount
                match.strengthSum += run.strengthSum
            } else {
                clusters += Cluster(run.xStart, run.xEnd, run.y, run.y, run.pixelCount, run.strengthSum)
            }
        }

        val minBlipPx = if (mw >= 70) 4 else 2
        val maxBlipPx = (mw * mh * 0.14f).toInt().coerceAtLeast(24)

        return clusters
            .asSequence()
            .filter { c ->
                val cw = (c.maxX - c.minX + 1).toFloat()
                val ch = (c.maxY - c.minY + 1).toFloat()
                val aspect = cw / ch.coerceAtLeast(1f)
                c.pixelCount in minBlipPx..maxBlipPx &&
                    aspect in 0.45f..2.2f &&
                    cw <= mw * 0.34f &&
                    ch <= mh * 0.34f
            }
            .mapIndexed { idx, c ->
                val bx = (c.minX + c.maxX) * 0.5f
                val by = (c.minY + c.maxY) * 0.5f
                val u = ((bx - ml) / mw.toFloat()).coerceIn(0.05f, 0.95f)
                val v = ((by - mt) / mh.toFloat()).coerceIn(0.05f, 0.95f)
                val avgStr = c.strengthSum / c.pixelCount.coerceAtLeast(1)
                PortalDetection(
                    id = "mm-$idx",
                    centerX = (bx / width).coerceIn(0f, 1f),
                    centerY = (by / height).coerceIn(0f, 1f),
                    radiusNorm = (max(c.maxX - c.minX + 1, c.maxY - c.minY + 1) * 0.5f / width).coerceIn(0.008f, 0.04f),
                    confidence = (0.58f + avgStr * 0.34f).coerceIn(0.55f, 0.92f),
                    source = PortalSource.MINIMAP_MARKER,
                    minimapU = u,
                    minimapV = v,
                    detectedAtMs = nowMs,
                )
            }
            .sortedByDescending { it.confidence }
            .take(4)
            .toList()
    }

    fun fuse(
        visualPortals: List<PortalDetection>,
        minimapPortals: List<PortalDetection>,
        ocrPortalCues: List<PortalDetection>,
        nowMs: Long = System.currentTimeMillis(),
    ): List<PortalDetection> {
        val fused = ArrayList<PortalDetection>(8)
        val matchedCueIds = HashSet<String>()

        for (vp in visualPortals) {
            val nearbyCue = ocrPortalCues.minByOrNull { cue ->
                hypot((cue.centerX - vp.centerX).toDouble(), (cue.centerY - vp.centerY).toDouble())
            }?.takeIf { cue ->
                hypot((cue.centerX - vp.centerX).toDouble(), (cue.centerY - vp.centerY).toDouble()) <= 0.18
            }
            if (nearbyCue != null) {
                matchedCueIds += nearbyCue.id
                fused += vp.copy(
                    destinationLabel = nearbyCue.destinationLabel ?: vp.destinationLabel,
                    confidence = max(vp.confidence, (vp.confidence + 0.12f).coerceAtMost(0.98f)),
                    detectedAtMs = nowMs,
                )
            } else {
                fused += vp
            }
        }

        for (cue in ocrPortalCues) {
            if (cue.id !in matchedCueIds) {
                fused += cue
            }
        }

        fused += minimapPortals
        return fused.take(7)
    }

    private fun mergeNearbyClusters(clusters: List<Cluster>, maxDistPx: Int): List<Cluster> {
        if (clusters.size <= 1) return clusters
        val out = ArrayList<Cluster>(clusters.size)
        for (c in clusters) {
            val match = out.firstOrNull { existing ->
                c.minX <= existing.maxX + maxDistPx &&
                    c.maxX >= existing.minX - maxDistPx &&
                    c.minY <= existing.maxY + maxDistPx &&
                    c.maxY >= existing.minY - maxDistPx
            }
            if (match != null) {
                match.minX = min(match.minX, c.minX)
                match.maxX = max(match.maxX, c.maxX)
                match.minY = min(match.minY, c.minY)
                match.maxY = max(match.maxY, c.maxY)
                match.pixelCount += c.pixelCount
                match.strengthSum += c.strengthSum
            } else {
                out += c.copy()
            }
        }
        return out
    }

    private fun hasOuterSpaceContrast(
        pixels: IntArray,
        width: Int,
        height: Int,
        c: Cluster,
    ): Boolean {
        val gap = (height * 0.02f).toInt().coerceIn(2, 6)
        val sx0 = (c.minX - gap).coerceAtLeast(0)
        val sx1 = (c.maxX + gap).coerceAtMost(width - 1)
        val sy0 = (c.minY - gap).coerceAtLeast(0)
        val sy1 = (c.maxY + gap).coerceAtMost(height - 1)
        val cx = (c.minX + c.maxX) / 2
        val cy = (c.minY + c.maxY) / 2

        val pts = arrayOf(
            sx0 to cy,
            sx1 to cy,
            cx to sy0,
            cx to sy1,
        )
        var outerBlueSum = 0f
        for ((pxX, pxY) in pts) {
            val px = pixels[pxY * width + pxX]
            val r = (px ushr 16) and 0xFF
            val b = px and 0xFF
            outerBlueSum += abs(b - r).toFloat()
        }
        val avgOuterDelta = outerBlueSum / pts.size
        val avgInnerDelta = (c.strengthSum / c.pixelCount.coerceAtLeast(1)) * 300f
        return (avgInnerDelta - avgOuterDelta) >= 24f
    }
}
