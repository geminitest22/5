package com.example

import com.example.core.NormalizedBox
import com.example.interaction.GesturePlanResult
import com.example.interaction.GesturePlanner
import com.example.interaction.InteractionStatus
import com.example.ocr.NpcNameMatcher
import com.example.ocr.NpcOcrConfig
import com.example.ocr.NpcOcrDetection
import com.example.ocr.NpcTargetEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NpcOcrTest {

    private val defaultTargets = listOf(
        NpcTargetEntry(id = "1", name = "Valkyrie", enabled = true),
        NpcTargetEntry(id = "2", name = "Scout", enabled = true),
        NpcTargetEntry(id = "3", name = "Star Boss", enabled = true),
        NpcTargetEntry(id = "4", name = "DisabledNpc", enabled = false),
        NpcTargetEntry(id = "5", name = "Ace", enabled = true),
    )

    @Test
    fun exactAndSubstringCaseInsensitiveMatch() {
        val exact = NpcNameMatcher.matchText("valkyrie", defaultTargets)
        assertNotNull(exact)
        assertEquals("Valkyrie", exact?.target?.name)
        assertEquals(0, exact?.editDistance)

        val sub = NpcNameMatcher.matchText("[LV 4] VALKYRIE", defaultTargets)
        assertNotNull(sub)
        assertEquals("Valkyrie", sub?.target?.name)
        assertEquals(0, sub?.editDistance)
    }

    @Test
    fun fuzzyLevenshteinMatchesOcrErrors() {
        val fuzzy1 = NpcNameMatcher.matchText("Sc0ut", defaultTargets)
        assertNotNull(fuzzy1)
        assertEquals("Scout", fuzzy1?.target?.name)
        assertEquals(1, fuzzy1?.editDistance)

        val fuzzy2 = NpcNameMatcher.matchText("Va1kyr1e", defaultTargets)
        assertNotNull(fuzzy2)
        assertEquals("Valkyrie", fuzzy2?.target?.name)
        assertEquals(2, fuzzy2?.editDistance)
    }

    @Test
    fun compactNoSpaceMatchesMergedName() {
        val merged = NpcNameMatcher.matchText("StarBoss", defaultTargets)
        assertNotNull(merged)
        assertEquals("Star Boss", merged?.target?.name)
        assertEquals(0, merged?.editDistance)
    }

    @Test
    fun shortNamesRejectFuzzyFalsePositivesAndDisabledIgnored() {
        assertNull(NpcNameMatcher.matchText("Axe", defaultTargets))
        assertNotNull(NpcNameMatcher.matchText("ACE", defaultTargets))
        assertNull(NpcNameMatcher.matchText("DisabledNpc", defaultTargets))
    }

    @Test
    fun roiFilterExcludesOuterMargins() {
        assertTrue(NpcNameMatcher.isInsideRoi(0.50f, 0.50f))
        assertTrue(NpcNameMatcher.isInsideRoi(0.12f, 0.10f))
        assertTrue(NpcNameMatcher.isInsideRoi(0.88f, 0.90f))
        assertFalse(NpcNameMatcher.isInsideRoi(0.05f, 0.50f))
        assertFalse(NpcNameMatcher.isInsideRoi(0.95f, 0.50f))
        assertFalse(NpcNameMatcher.isInsideRoi(0.50f, 0.05f))
        assertFalse(NpcNameMatcher.isInsideRoi(0.50f, 0.95f))
    }

    @Test
    fun planNpcTapAppliesYOffsetAndTapDurationClamping() {
        val detection = NpcOcrDetection(
            matchedTargetName = "Valkyrie",
            recognizedText = "Valkyrie",
            box = NormalizedBox(0.45f, 0.48f, 0.55f, 0.52f),
            centerX = 0.50f,
            centerY = 0.50f,
            editDistance = 0,
            confidenceScore = 1.0f,
            isPrimaryTarget = true,
        )
        val result = GesturePlanner.planNpcTap(
            status = InteractionStatus.ARMED,
            serviceConnected = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            nowMs = 1_000L,
            detection = detection,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            ocrConfig = NpcOcrConfig(yOffsetPx = -45, tapDurationMs = 65, tapCooldownMs = 500),
        )
        assertTrue(result is GesturePlanResult.Dispatch)
        val cmd = (result as GesturePlanResult.Dispatch).command
        assertTrue(cmd.isTap)
        assertEquals(1200f, cmd.startX, 0.5f)
        assertEquals(495f, cmd.startY, 0.5f)
        assertEquals(cmd.startX, cmd.endX, 0.01f)
        assertEquals(cmd.startY, cmd.endY, 0.01f)
        assertEquals(65L, cmd.durationMs)
    }

    @Test
    fun planNpcTapEnforcesCooldownDurationBoundsAndSafetyGates() {
        val detection = NpcOcrDetection(
            matchedTargetName = "Scout",
            recognizedText = "Scout",
            box = NormalizedBox(0.45f, 0.01f, 0.55f, 0.04f),
            centerX = 0.50f,
            centerY = 0.02f,
            editDistance = 0,
            confidenceScore = 1.0f,
        )

        // Cooldown gate
        val cooldown = GesturePlanner.planNpcTap(
            status = InteractionStatus.ARMED,
            serviceConnected = true,
            isGestureInFlight = false,
            lastDispatchMs = 1_000L,
            nowMs = 1_300L,
            detection = detection,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            ocrConfig = NpcOcrConfig(tapCooldownMs = 500),
        )
        assertEquals(GesturePlanResult.Skip("cooldown_active"), cooldown)

        // Paused gate
        val paused = GesturePlanner.planNpcTap(
            status = InteractionStatus.PAUSED,
            serviceConnected = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            nowMs = 2_000L,
            detection = detection,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            ocrConfig = NpcOcrConfig(),
        )
        assertEquals(GesturePlanResult.Skip("status_paused"), paused)

        // Gesture in flight gate
        val inFlight = GesturePlanner.planNpcTap(
            status = InteractionStatus.ARMED,
            serviceConnected = true,
            isGestureInFlight = true,
            lastDispatchMs = 0L,
            nowMs = 2_000L,
            detection = detection,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            ocrConfig = NpcOcrConfig(),
        )
        assertEquals(GesturePlanResult.Skip("gesture_in_flight"), inFlight)

        // Safe margin clamp + duration clamp (10 -> 50)
        val clamped = GesturePlanner.planNpcTap(
            status = InteractionStatus.ARMED,
            serviceConnected = true,
            isGestureInFlight = false,
            lastDispatchMs = 0L,
            nowMs = 2_000L,
            detection = detection,
            screenWidthPx = 2400,
            screenHeightPx = 1080,
            ocrConfig = NpcOcrConfig(yOffsetPx = -150, tapDurationMs = 10),
        )
        assertTrue(clamped is GesturePlanResult.Dispatch)
        val cmd = (clamped as GesturePlanResult.Dispatch).command
        assertEquals(50L, cmd.durationMs)
        assertEquals(1080f * 0.04f, cmd.startY, 0.5f)
    }

    @Test
    fun alignScreenSizeToFramePreventsTransposedTapCoordinates() {
        val swapped = com.example.interaction.GameInteractionService.alignScreenSizeToFrame(
            screenWidthPx = 1220,
            screenHeightPx = 2712,
            frameWidth = 1600,
            frameHeight = 720,
        )
        assertEquals(2712 to 1220, swapped)

        val matched = com.example.interaction.GameInteractionService.alignScreenSizeToFrame(
            screenWidthPx = 2712,
            screenHeightPx = 1220,
            frameWidth = 1600,
            frameHeight = 720,
        )
        assertEquals(2712 to 1220, matched)
    }
}
