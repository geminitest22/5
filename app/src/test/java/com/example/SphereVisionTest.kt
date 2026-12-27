package com.example

import com.example.core.AssistantMode
import com.example.core.ClassificationSource
import com.example.core.CompatibilityState
import com.example.core.DetectedObject
import com.example.core.GameObjectClass
import com.example.core.NormalizedBox
import com.example.core.TargetGameProfile
import com.example.core.VisionConfig
import com.example.core.VisionEngineType
import com.example.core.VisualFeatureVector
import com.example.tracking.MultiClassTracker
import com.example.tracking.TargetSelector
import com.example.vision.KotlinSceneAnalyzer
import com.example.vision.OpenCvSceneAnalyzer
import com.example.vision.VisualPrototypeLearner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SphereVisionTest {

    private fun blankCanvas(width: Int, height: Int, argb: Int = 0xFF060B18.toInt()): IntArray =
        IntArray(width * height) { argb }

    private fun drawShadedCircle(
        pixels: IntArray,
        width: Int,
        height: Int,
        cx: Int,
        cy: Int,
        radius: Int,
        peakRgb: Int,
        edgeRgb: Int,
    ) {
        val rSq = radius * radius
        for (y in (cy - radius)..(cy + radius)) {
            if (y !in 0 until height) continue
            for (x in (cx - radius)..(cx + radius)) {
                if (x !in 0 until width) continue
                val dx = x - cx
                val dy = y - cy
                val dSq = dx * dx + dy * dy
                if (dSq <= rSq) {
                    val t = kotlin.math.sqrt(dSq.toDouble()).toFloat() / radius.toFloat()
                    val v = (peakRgb * (1f - t) + edgeRgb * t).toInt().coerceIn(0, 255)
                    pixels[y * width + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                }
            }
        }
    }

    private fun drawRect(
        pixels: IntArray,
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        argb: Int,
    ) {
        for (y in top until bottom) {
            if (y !in 0 until height) continue
            for (x in left until right) {
                if (x !in 0 until width) continue
                pixels[y * width + x] = argb
            }
        }
    }

    private fun drawSymmetricShip(
        pixels: IntArray,
        width: Int,
        height: Int,
        cx: Int,
        cy: Int,
        halfWidth: Int,
        halfHeight: Int,
        argb: Int,
    ) {
        for (dy in -halfHeight..halfHeight) {
            val y = cy + dy
            if (y !in 0 until height) continue
            val progress = (dy + halfHeight).toFloat() / (2f * halfHeight)
            val span = (progress * halfWidth).toInt().coerceAtLeast(1)
            for (dx in -span..span) {
                val x = cx + dx
                if (x in 0 until width) {
                    pixels[y * width + x] = argb
                }
            }
        }
    }

    private fun drawJaggedObstacle(
        pixels: IntArray,
        width: Int,
        height: Int,
        cx: Int,
        cy: Int,
        size: Int,
        argb: Int,
    ) {
        for (dy in -size..size) {
            val y = cy + dy
            if (y !in 0 until height) continue
            val leftJitter = ((dy * 7) and 5) - 2
            val rightJitter = ((dy * 11) and 7) - 5
            val leftEdge = -size + abs(dy) / 3 + leftJitter
            val rightEdge = size - abs(dy) / 2 + rightJitter
            for (dx in leftEdge..rightEdge) {
                val x = cx + dx
                if (x in 0 until width) {
                    pixels[y * width + x] = argb
                }
            }
        }
    }

    @Test
    fun detectsMultiClassGameObjectsAndMaskPreview() {
        val width = 240
        val height = 320
        val pixels = blankCanvas(width, height)

        // White collectible sphere
        drawShadedCircle(pixels, width, height, cx = 65, cy = 110, radius = 16, peakRgb = 250, edgeRgb = 212)
        // Gray collectible sphere
        drawShadedCircle(pixels, width, height, cx = 175, cy = 135, radius = 15, peakRgb = 168, edgeRgb = 118)
        // Warm saturated red enemy triangle-ish hull
        drawSymmetricShip(pixels, width, height, cx = 120, cy = 85, halfWidth = 14, halfHeight = 14, argb = 0xFFE63946.toInt())
        // Symmetric cool-cyan player ship in lower playfield
        drawSymmetricShip(pixels, width, height, cx = 120, cy = 245, halfWidth = 18, halfHeight = 16, argb = 0xFF38BDF8.toInt())
        // Rugged gray-brown obstacle
        drawJaggedObstacle(pixels, width, height, cx = 60, cy = 195, size = 18, argb = 0xFF6B7280.toInt())
        // Stationary top HUD bar
        drawRect(pixels, width, height, left = 18, top = 12, right = 132, bottom = 28, argb = 0xFFCBD5E1.toInt())

        val learner = VisualPrototypeLearner()
        val analyzer = KotlinSceneAnalyzer(learner)
        val config = VisionConfig(minGrayLuminance = 88, whiteLuminanceThreshold = 200)

        val result = analyzer.analyze(pixels, width, height, config, includeMaskPreview = true)
        val classes = result.detections.map { it.objectClass }.toSet()

        assertEquals(VisionEngineType.KOTLIN_FALLBACK, result.engineType)
        assertNotNull(result.maskPixels)
        assertEquals(width * height, result.maskPixels?.size)
        assertTrue("Expected white sphere in $classes", GameObjectClass.WHITE_SPHERE in classes)
        assertTrue("Expected gray sphere in $classes", GameObjectClass.GRAY_SPHERE in classes)
        assertTrue("Expected enemy in $classes", GameObjectClass.ENEMY in classes)
        assertTrue("Expected UI element in $classes", GameObjectClass.UI_ELEMENT in classes)
        assertTrue("Expected >= 4 detections, got ${result.detections.size}", result.detections.size >= 4)
    }

    @Test
    fun prototypeLearnerOverridesHeuristicAndSuppressesNoise() {
        val learner = VisualPrototypeLearner()
        val config = VisionConfig(minConfidence = 0.46f)

        val ambiguousSample = VisualFeatureVector(
            normArea = 0.014f,
            aspectRatio = 0.72f,
            rectFillRatio = 0.56f,
            circularity = 0.50f,
            meanLuminance = 0.60f,
            meanSaturation = 0.18f,
            hueCos = 0.52f,
            hueSin = 0.48f,
            edgeDensity = 0.15f,
            verticalSymmetry = 0.58f,
            radialHighlight = 0.49f,
            centerY = 0.42f,
        )
        val nearDuplicate = ambiguousSample.copy(centerY = 0.25f, normArea = 0.015f)

        // Teach the learner this visual signature is an ENEMY anywhere on screen
        learner.recordCorrection(ambiguousSample, GameObjectClass.ENEMY)
        val learnedDecision = learner.classify(nearDuplicate, motionScore = 0.10f, config = config)
        assertEquals(GameObjectClass.ENEMY, learnedDecision.objectClass)
        assertEquals(ClassificationSource.LEARNED, learnedDecision.source)
        assertFalse(learnedDecision.suppressed)
        assertEquals(1, learner.positiveCount())

        // Teach a distinct signature to be suppressed as background noise
        val noiseSample = VisualFeatureVector(
            normArea = 0.008f,
            aspectRatio = 0.30f,
            rectFillRatio = 0.88f,
            circularity = 0.22f,
            meanLuminance = 0.32f,
            meanSaturation = 0.65f,
            hueCos = 0.15f,
            hueSin = 0.85f,
            edgeDensity = 0.40f,
            verticalSymmetry = 0.20f,
            radialHighlight = 0.45f,
            centerY = 0.12f,
        )
        learner.recordCorrection(noiseSample, GameObjectClass.UNKNOWN, isNegativeSuppression = true)
        val suppressedDecision = learner.classify(noiseSample, motionScore = 0.0f, config = config)
        assertTrue(suppressedDecision.suppressed)
        assertEquals(1, learner.suppressionCount())
    }

    @Test
    fun trackerPreservesIdsTracksVelocityStationaryFramesAndOverridesLabels() {
        val tracker = MultiClassTracker(maxAssociationDistance = 0.18f)
        val dummyFeatures = VisualFeatureVector.fromFloatArray(FloatArray(VisualFeatureVector.DIM) { 0.5f })

        fun det(cx: Float, cy: Float, cls: GameObjectClass) = DetectedObject(
            box = NormalizedBox(cx - 0.04f, cy - 0.04f, cx + 0.04f, cy + 0.04f),
            centerX = cx,
            centerY = cy,
            radiusNorm = 0.04f,
            objectClass = cls,
            confidence = 0.78f,
            circularity = 0.82f,
            fillRatio = 0.75f,
            meanLuminance = 210f,
            motionScore = 0.12f,
            pixelArea = 220,
            source = ClassificationSource.HEURISTIC,
            features = dummyFeatures,
        )

        val frame1 = tracker.update(
            listOf(det(0.30f, 0.40f, GameObjectClass.GRAY_SPHERE), det(0.15f, 0.08f, GameObjectClass.UI_ELEMENT))
        )
        assertEquals(2, frame1.size)
        val movingId = frame1.first { it.objectClass == GameObjectClass.GRAY_SPHERE }.trackId
        val uiId = frame1.first { it.objectClass == GameObjectClass.UI_ELEMENT }.trackId

        val frame2 = tracker.update(
            listOf(det(0.34f, 0.44f, GameObjectClass.GRAY_SPHERE), det(0.15f, 0.08f, GameObjectClass.UI_ELEMENT))
        )
        val movingTrack = frame2.first { it.trackId == movingId }
        val uiTrack = frame2.first { it.trackId == uiId }
        assertTrue(movingTrack.velocityX > 0f && movingTrack.velocityY > 0f)
        assertEquals(0, movingTrack.stationaryFrames)
        assertTrue(uiTrack.stationaryFrames >= 1)

        // Override track label & remove track
        tracker.overrideTrackLabel(movingId, GameObjectClass.ENEMY)
        val afterOverride = tracker.update(
            listOf(det(0.35f, 0.45f, GameObjectClass.GRAY_SPHERE))
        )
        val overriddenTrack = afterOverride.first { it.trackId == movingId }
        assertEquals(GameObjectClass.ENEMY, overriddenTrack.objectClass)
        assertEquals(ClassificationSource.LEARNED, overriddenTrack.source)

        tracker.removeTrack(uiId)
        val afterRemove = tracker.update(listOf(det(0.35f, 0.45f, GameObjectClass.ENEMY)))
        assertFalse(afterRemove.any { it.trackId == uiId })
    }

    @Test
    fun targetSelectorUsesAutoShipAnchorPrioritizesCollectiblesAndRespectsModes() {
        val tracker = MultiClassTracker()
        val dummyFeatures = VisualFeatureVector.fromFloatArray(FloatArray(VisualFeatureVector.DIM) { 0.5f })

        fun det(cx: Float, cy: Float, cls: GameObjectClass, conf: Float = 0.86f) = DetectedObject(
            box = NormalizedBox(cx - 0.04f, cy - 0.04f, cx + 0.04f, cy + 0.04f),
            centerX = cx,
            centerY = cy,
            radiusNorm = 0.04f,
            objectClass = cls,
            confidence = conf,
            circularity = 0.82f,
            fillRatio = 0.72f,
            meanLuminance = 215f,
            motionScore = 0.1f,
            pixelArea = 250,
            source = ClassificationSource.HEURISTIC,
            features = dummyFeatures,
        )

        val tracks = tracker.update(
            listOf(
                det(0.25f, 0.70f, GameObjectClass.PLAYER_SHIP, 0.92f),
                det(0.30f, 0.62f, GameObjectClass.GRAY_SPHERE, 0.84f), // Closest to detected ship
                det(0.75f, 0.25f, GameObjectClass.WHITE_SPHERE, 0.90f), // Farther away
                det(0.27f, 0.68f, GameObjectClass.ENEMY, 0.95f), // Very close but non-collectible
            )
        )
        val config = VisionConfig(useAutoShipAnchor = true, anchorX = 0.5f, anchorY = 0.72f)

        // Manual mode without pin returns null lock
        val manualRes = TargetSelector.select(tracks, config, AssistantMode.MANUAL, manualPinnedTrackId = null)
        assertNull(manualRes.lockedTarget)
        assertNotNull(manualRes.detectedShipAnchorX)

        // Assisted mode locks onto nearest collectible relative to PLAYER_SHIP, ignoring closer enemy
        val assistedRes = TargetSelector.select(tracks, config, AssistantMode.ASSISTED)
        val lock = assistedRes.lockedTarget
        assertNotNull(lock)
        assertTrue(lock!!.usedAutoShipAnchor)
        assertTrue(lock.objectClass.isCollectible)
        assertEquals(GameObjectClass.GRAY_SPHERE, lock.objectClass)
        assertEquals(0.25f, assistedRes.detectedShipAnchorX!!, 0.001f)

        // Manual pin overrides both mode and priority
        val enemyId = tracks.first { it.objectClass == GameObjectClass.ENEMY }.trackId
        val pinnedRes = TargetSelector.select(tracks, config, AssistantMode.MANUAL, manualPinnedTrackId = enemyId)
        assertNotNull(pinnedRes.lockedTarget)
        assertEquals(enemyId, pinnedRes.lockedTarget!!.trackId)
        assertTrue(pinnedRes.lockedTarget.isManualPin)
    }

    @Test
    fun targetGameProfileMatchesManifestMetadata() {
        assertEquals("com.spaceaces.game", TargetGameProfile.PACKAGE_NAME)
        assertEquals("1.3.3", TargetGameProfile.EXPECTED_VERSION_NAME)
        assertEquals(12L, TargetGameProfile.EXPECTED_VERSION_CODE)
        assertEquals("arm64-v8a", TargetGameProfile.REQUIRED_ABI)
        assertEquals(29, TargetGameProfile.MIN_SDK_VERSION)
        assertEquals(36, TargetGameProfile.TARGET_SDK_VERSION)
        assertEquals(
            CompatibilityState.MATCHED,
            TargetGameProfile.evaluateCompatibility(true, "1.3.3", 12L),
        )
        assertEquals(
            CompatibilityState.VERSION_MISMATCH,
            TargetGameProfile.evaluateCompatibility(true, "1.3.4", 13L),
        )
        assertEquals(
            CompatibilityState.NOT_INSTALLED,
            TargetGameProfile.evaluateCompatibility(false, null, null),
        )
    }

    @Test
    fun openCvAnalyzerFallsBackGracefullyOnJvm() {
        val learner = VisualPrototypeLearner()
        val analyzer = OpenCvSceneAnalyzer(learner)
        val width = 120
        val height = 160
        val pixels = blankCanvas(width, height)
        drawShadedCircle(pixels, width, height, cx = 60, cy = 80, radius = 14, peakRgb = 250, edgeRgb = 210)

        val result = analyzer.analyze(pixels, width, height, VisionConfig(), includeMaskPreview = false)
        assertNotNull(result.detections)
        assertTrue(
            result.engineType == VisionEngineType.KOTLIN_FALLBACK || result.engineType == VisionEngineType.OPENCV
        )
        analyzer.resetTemporalState()
    }
}
