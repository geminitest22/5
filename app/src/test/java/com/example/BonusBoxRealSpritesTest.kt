package com.example

import com.example.bot.BonusBoxKind
import com.example.bot.BotConfig
import com.example.bot.LearnedBoxRegistry
import com.example.vision.BonusBoxDetector
import com.example.vision.BoxSampleExtractor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs

class BonusBoxRealSpritesTest {

    @After
    fun tearDown() {
        LearnedBoxRegistry.clearAll()
    }

    private fun loadRealScreenshot(): BufferedImage {
        val candidates = listOf(
            File("../public/assets/aistudio/Screenshot_2026-12-27-16-20-16-274_com.spaceaces.game-edit_22e38a31.jpg"),
            File("public/assets/aistudio/Screenshot_2026-12-27-16-20-16-274_com.spaceaces.game-edit_22e38a31.jpg"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate uploaded Space Aces screenshot in ${File(".").absolutePath}")
        return ImageIO.read(file)
    }

    private fun toArgbArray(img: BufferedImage): IntArray {
        val w = img.width
        val h = img.height
        val out = IntArray(w * h)
        img.getRGB(0, 0, w, h, out, 0, w)
        return out
    }

    private fun scaleImage(src: BufferedImage, targetW: Int, targetH: Int): BufferedImage {
        val dst = BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB)
        val g = dst.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.drawImage(src, 0, 0, targetW, targetH, null)
        g.dispose()
        return dst
    }

    private fun embedOnMarsLandscape(src: BufferedImage, patchW: Int, patchH: Int): Triple<IntArray, Int, Int> {
        val cw = 480
        val ch = 216
        val canvas = BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB)
        val g = canvas.createGraphics()
        // Space Aces M-1 Mars rust background
        g.color = java.awt.Color(56, 28, 20)
        g.fillRect(0, 0, cw, ch)
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        // Place centered inside safe playfield (away from minimap, joystick, top-left HUD, right controls)
        val dx = (cw * 0.30f).toInt()
        val dy = (ch * 0.28f).toInt()
        g.drawImage(src, dx, dy, patchW, patchH, null)
        g.dispose()
        return Triple(toArgbArray(canvas), cw, ch)
    }

    @Test
    fun detectsAllFourRealCratesInFullUploadedScreenshot() {
        val img = loadRealScreenshot()
        val pixels = toArgbArray(img)
        val cfg = BotConfig.boxCollectorPreset(BotConfig.userSelectableInitial())

        val hits = BonusBoxDetector.detectAll(
            pixels = pixels,
            width = img.width,
            height = img.height,
            botConfig = cfg,
            nowMs = 1_000L,
            ignoreHudExclusions = true,
        )

        val gifts = hits.filter { it.kind == BonusBoxKind.GIFT_BOX }
        val bonuses = hits.filter { it.kind == BonusBoxKind.BLUE_BONUS }

        println("FULL (${img.width}x${img.height}) hits=${hits.size}: " +
            hits.joinToString { "${it.kind}@(${"%.2f".format(it.centerX)},${"%.2f".format(it.centerY)},w=${"%.3f".format(it.widthNorm)},h=${"%.3f".format(it.heightNorm)},c=${"%.2f".format(it.confidence)})" })

        assertEquals("Expected exactly 2 real Gift Boxes", 2, gifts.size)
        assertEquals("Expected exactly 2 real Bonus Capsules", 2, bonuses.size)
        assertEquals("Expected zero false positives", 4, hits.size)

        // Verify approximate centers match the actual sprites in the screenshot
        assertTrue(gifts.any { abs(it.centerX - 0.38f) < 0.05f && abs(it.centerY - 0.44f) < 0.05f })
        assertTrue(gifts.any { abs(it.centerX - 0.59f) < 0.05f && abs(it.centerY - 0.87f) < 0.05f })
        assertTrue(bonuses.any { abs(it.centerX - 0.49f) < 0.05f && abs(it.centerY - 0.63f) < 0.05f })
        assertTrue(bonuses.any { abs(it.centerX - 0.27f) < 0.05f && abs(it.centerY - 0.79f) < 0.05f })
    }

    @Test
    fun detectsAllFourRealCratesAtInGameLandscapeScaleAndRespectsToggles() {
        val img = loadRealScreenshot()
        // Downscale the crop so each crate is ~18-24px wide inside a 480x216 landscape playfield
        val (pixels, w, h) = embedOnMarsLandscape(img, patchW = 132, patchH = 148)
        val bothCfg = BotConfig.boxCollectorPreset(BotConfig.userSelectableInitial())

        val allHits = BonusBoxDetector.detectAll(pixels, w, h, bothCfg, nowMs = 2_000L)
        println("LANDSCAPE (480x216) hits=${allHits.size}: " +
            allHits.joinToString { "${it.kind}@(${"%.2f".format(it.centerX)},${"%.2f".format(it.centerY)},c=${"%.2f".format(it.confidence)})" })

        assertEquals(2, allHits.count { it.kind == BonusBoxKind.GIFT_BOX })
        assertEquals(2, allHits.count { it.kind == BonusBoxKind.BLUE_BONUS })
        assertEquals(4, allHits.size)

        // Toggle OFF Gift Box -> must NOT misclassify the 2 blue Gift Boxes as Bonus Capsules!
        val bonusOnlyCfg = bothCfg.copy(collectGiftEnabled = false, collectBonusEnabled = true)
        val bonusOnlyHits = BonusBoxDetector.detectAll(pixels, w, h, bonusOnlyCfg, nowMs = 2_100L)
        assertEquals(2, bonusOnlyHits.size)
        assertTrue(bonusOnlyHits.all { it.kind == BonusBoxKind.BLUE_BONUS })

        // Toggle OFF Bonus Box -> must find ONLY the 2 Gift Boxes!
        val giftOnlyCfg = bothCfg.copy(collectBonusEnabled = false, collectGiftEnabled = true)
        val giftOnlyHits = BonusBoxDetector.detectAll(pixels, w, h, giftOnlyCfg, nowMs = 2_200L)
        assertEquals(2, giftOnlyHits.size)
        assertTrue(giftOnlyHits.all { it.kind == BonusBoxKind.GIFT_BOX })
    }

    @Test
    fun rejectsMarsSpaceAsteroidsAndPeachNebulaWithZeroFalsePositives() {
        val img = loadRealScreenshot()
        // Upper-right empty Mars space + stars
        val spaceCrop = img.getSubimage((img.width * 0.62).toInt(), 0, (img.width * 0.36).toInt(), (img.height * 0.45).toInt())
        val cfg = BotConfig.boxCollectorPreset(BotConfig.userSelectableInitial())
        assertNull(
            BonusBoxDetector.detect(
                pixels = toArgbArray(spaceCrop),
                width = spaceCrop.width,
                height = spaceCrop.height,
                botConfig = cfg,
                nowMs = 3_000L,
            )
        )
        // Bright peach-white nebula + dark asteroids (left lower region, cropped before left bonus box)
        val nebulaCrop = img.getSubimage(0, (img.height * 0.80).toInt(), (img.width * 0.20).toInt(), (img.height * 0.19).toInt())
        assertTrue(
            BonusBoxDetector.detectAll(
                pixels = toArgbArray(nebulaCrop),
                width = nebulaCrop.width,
                height = nebulaCrop.height,
                botConfig = cfg,
                ignoreHudExclusions = true,
            ).isEmpty()
        )
    }

    @Test
    fun detectsDistantRealCratesWhenScaledDown() {
        val img = loadRealScreenshot()
        // Even smaller distant sprites (~12-15px wide) inside a 480x216 landscape playfield
        val (pixels, w, h) = embedOnMarsLandscape(img, patchW = 92, patchH = 104)
        val cfg = BotConfig.boxCollectorPreset(BotConfig.userSelectableInitial())
        val hits = BonusBoxDetector.detectAll(pixels, w, h, cfg, nowMs = 4_000L)
        println("TINY (480x216) hits=${hits.size}: " +
            hits.joinToString { "${it.kind}@(${"%.2f".format(it.centerX)},${"%.2f".format(it.centerY)})" })
        assertTrue("Expected at least 1 real Gift Box at distant scale", hits.any { it.kind == BonusBoxKind.GIFT_BOX })
        assertTrue("Expected at least 1 real Bonus Capsule at distant scale", hits.any { it.kind == BonusBoxKind.BLUE_BONUS })
        assertEquals("Expected zero non-box false positives", 4, hits.size)
    }

    @Test
    fun boxSampleExtractorSuggestsCorrectKindOnRealSprites() {
        val img = loadRealScreenshot()
        val small = scaleImage(img, 240, 270)
        val px = toArgbArray(small)

        // Tap directly on top Gift Box crimson ribbon
        val giftRibbon = BoxSampleExtractor.extractPrototype(px, small.width, small.height, normX = 0.378f, normY = 0.435f)
        assertNotNull(giftRibbon)
        assertEquals(BonusBoxKind.GIFT_BOX, giftRibbon.kind)

        // Tap directly on mid-right Bonus Capsule
        val bonusCap = BoxSampleExtractor.extractPrototype(px, small.width, small.height, normX = 0.490f, normY = 0.630f)
        assertEquals(BonusBoxKind.BLUE_BONUS, bonusCap.kind)

        // Tap directly on bottom-left Bonus Capsule near peach nebula
        val bonusLeft = BoxSampleExtractor.extractPrototype(px, small.width, small.height, normX = 0.275f, normY = 0.790f)
        assertEquals(BonusBoxKind.BLUE_BONUS, bonusLeft.kind)
    }
}
