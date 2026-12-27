package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `npc target json round trip preserves statsHint and decodes legacy entries`() {
    val original = com.example.ocr.NpcTargetEntry.spaceAcesPresets(
      com.example.ocr.SpaceAcesMapPreset.X3
    )
    val encoded = com.example.ocr.NpcTargetEntry.encodeList(original)
    val decoded = com.example.ocr.NpcTargetEntry.decodeList(encoded)

    org.junit.Assert.assertEquals(original.size, decoded.size)
    val boss = decoded.first { it.name == "Elite Dreadnex" }
    org.junit.Assert.assertEquals(4, boss.ammoSlot)
    assertTrue(boss.fleeFrom)
    assertTrue(boss.circleEnabled)
    org.junit.Assert.assertEquals(1, boss.priority)
    assertTrue(boss.statsHint.contains("400K"))

    val legacy = com.example.ocr.NpcTargetEntry.decodeList(
      """[{"id":"old","name":"Scout","enabled":true}]"""
    )
    org.junit.Assert.assertEquals(1, legacy.size)
    org.junit.Assert.assertEquals("Scout", legacy[0].name)
    org.junit.Assert.assertEquals("", legacy[0].statsHint)
    org.junit.Assert.assertEquals(2, legacy[0].priority)
    org.junit.Assert.assertEquals(1, legacy[0].ammoSlot)
    assertTrue(legacy[0].circleEnabled)
    org.junit.Assert.assertFalse(legacy[0].fleeFrom)
  }
}
