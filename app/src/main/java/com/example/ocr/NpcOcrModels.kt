package com.example.ocr

import androidx.compose.runtime.Immutable
import com.example.bot.JumpPromptDetection
import com.example.bot.PortalDetection
import com.example.core.NormalizedBox
import org.json.JSONArray
import org.json.JSONObject

enum class TargetingMode(val label: String) {
    NPC_OCR("NPC OCR"),
    COLLECTIBLES("Collectibles"),
}

enum class SpaceAcesMapPreset(val label: String, val subtitle: String) {
    X1("X-1", "Blukaner"),
    X2("X-2", "Luminid"),
    X3("X-3", "Sylox • Morlok • Dreadnex"),
    X4("X-4", "Morlok • Sirelon"),
    ACE_GATE("Ace Gate", "Alpha–Delta dalgaları"),
}

@Immutable
data class NpcTargetEntry(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val priority: Int = 2,
    val circleEnabled: Boolean = true,
    val circleRadius: Float = 0.65f,
    val ammoSlot: Int = 1,
    val fleeFrom: Boolean = false,
    val statsHint: String = "",
) {
    companion object {
        fun encodeList(list: List<NpcTargetEntry>): String {
            val arr = JSONArray()
            for (item in list) {
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("name", item.name)
                        put("enabled", item.enabled)
                        put("priority", item.priority.coerceIn(1, 9))
                        put("circleEnabled", item.circleEnabled)
                        put("circleRadius", item.circleRadius.coerceIn(0.30f, 1.0f).toDouble())
                        put("ammoSlot", item.ammoSlot.coerceIn(1, 4))
                        put("fleeFrom", item.fleeFrom)
                        if (item.statsHint.isNotBlank()) put("statsHint", item.statsHint)
                    }
                )
            }
            return arr.toString()
        }

        fun decodeList(raw: String?): List<NpcTargetEntry> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").ifBlank { continue }
                        val name = obj.optString("name").trim().ifBlank { continue }
                        val enabled = obj.optBoolean("enabled", true)
                        val priority = obj.optInt("priority", 2).coerceIn(1, 9)
                        val circleEnabled = obj.optBoolean("circleEnabled", true)
                        val circleRadius = obj.optDouble("circleRadius", 0.65).toFloat().coerceIn(0.30f, 1.0f)
                        val ammoSlot = obj.optInt("ammoSlot", 1).coerceIn(1, 4)
                        val fleeFrom = obj.optBoolean("fleeFrom", false)
                        val statsHint = obj.optString("statsHint", "")
                        add(
                            NpcTargetEntry(
                                id = id,
                                name = name,
                                enabled = enabled,
                                priority = priority,
                                circleEnabled = circleEnabled,
                                circleRadius = circleRadius,
                                ammoSlot = ammoSlot,
                                fleeFrom = fleeFrom,
                                statsHint = statsHint,
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun spaceAcesPresets(preset: SpaceAcesMapPreset = SpaceAcesMapPreset.X1): List<NpcTargetEntry> = when (preset) {
            SpaceAcesMapPreset.X1 -> listOf(
                NpcTargetEntry("sa-x1-blukaner", "Blukaner", true, priority = 2, circleEnabled = true, circleRadius = 0.55f, ammoSlot = 1, fleeFrom = false, statsHint = "X-1 • 800 HP / 400 Kalkan"),
                NpcTargetEntry("sa-x1-elite-blukaner", "Elite Blukaner", true, priority = 1, circleEnabled = true, circleRadius = 0.68f, ammoSlot = 2, fleeFrom = false, statsHint = "X-1 • 3.2K HP / 1.6K Kalkan"),
                NpcTargetEntry("sa-x1-ultra-blukaner", "Ultra Blukaner", true, priority = 1, circleEnabled = true, circleRadius = 0.74f, ammoSlot = 2, fleeFrom = false, statsHint = "X-1 • 6.4K HP / 3.2K Kalkan"),
            )
            SpaceAcesMapPreset.X2 -> listOf(
                NpcTargetEntry("sa-x2-luminid", "Luminid", true, priority = 2, circleEnabled = true, circleRadius = 0.60f, ammoSlot = 1, fleeFrom = false, statsHint = "X-2 • 2K HP / 2K Kalkan"),
                NpcTargetEntry("sa-x2-elite-luminid", "Elite Luminid", true, priority = 1, circleEnabled = true, circleRadius = 0.72f, ammoSlot = 2, fleeFrom = false, statsHint = "X-2 • 8K HP / 8K Kalkan"),
            )
            SpaceAcesMapPreset.X3 -> listOf(
                NpcTargetEntry("sa-x3-sylox", "Sylox", true, priority = 3, circleEnabled = true, circleRadius = 0.62f, ammoSlot = 1, fleeFrom = false, statsHint = "X-3 • 6K HP / 3K Kalkan"),
                NpcTargetEntry("sa-x3-elite-sylox", "Elite Sylox", true, priority = 2, circleEnabled = true, circleRadius = 0.70f, ammoSlot = 2, fleeFrom = false, statsHint = "X-3 • 24K HP / 12K Kalkan"),
                NpcTargetEntry("sa-x3-morlok", "Morlok", true, priority = 2, circleEnabled = true, circleRadius = 0.72f, ammoSlot = 2, fleeFrom = false, statsHint = "X-3 • 20K HP / 10K Kalkan"),
                NpcTargetEntry("sa-x3-dreadnex", "Dreadnex", true, priority = 1, circleEnabled = true, circleRadius = 0.80f, ammoSlot = 3, fleeFrom = false, statsHint = "X-3 • 100K HP / 100K Kalkan • Cobalt"),
                NpcTargetEntry("sa-x3-elite-dreadnex", "Elite Dreadnex", true, priority = 1, circleEnabled = true, circleRadius = 0.85f, ammoSlot = 4, fleeFrom = true, statsHint = "X-3 Boss • 400K HP / 400K Kalkan"),
            )
            SpaceAcesMapPreset.X4 -> listOf(
                NpcTargetEntry("sa-x4-sylox", "Sylox", true, priority = 3, circleEnabled = true, circleRadius = 0.62f, ammoSlot = 1, fleeFrom = false, statsHint = "X-4 • 6K HP / 3K Kalkan"),
                NpcTargetEntry("sa-x4-morlok", "Morlok", true, priority = 2, circleEnabled = true, circleRadius = 0.72f, ammoSlot = 2, fleeFrom = false, statsHint = "X-4 • 20K HP / 10K Kalkan"),
                NpcTargetEntry("sa-x4-elite-morlok", "Elite Morlok", true, priority = 2, circleEnabled = true, circleRadius = 0.78f, ammoSlot = 3, fleeFrom = false, statsHint = "X-4 • 80K HP / 40K Kalkan"),
                NpcTargetEntry("sa-x4-sirelon", "Sirelon", true, priority = 1, circleEnabled = true, circleRadius = 0.82f, ammoSlot = 3, fleeFrom = false, statsHint = "X-4 • 200K HP / 200K Kalkan • Nickel"),
                NpcTargetEntry("sa-x4-elite-sirelon", "Elite Sirelon", true, priority = 1, circleEnabled = true, circleRadius = 0.88f, ammoSlot = 4, fleeFrom = true, statsHint = "X-4 Boss • 800K HP / 800K Kalkan"),
            )
            SpaceAcesMapPreset.ACE_GATE -> listOf(
                NpcTargetEntry("sa-ag-blukaner", "Blukaner", true, priority = 3, circleEnabled = true, circleRadius = 0.60f, ammoSlot = 1, fleeFrom = false, statsHint = "Ace Gate • Alpha dalgası"),
                NpcTargetEntry("sa-ag-luminid", "Luminid", true, priority = 3, circleEnabled = true, circleRadius = 0.64f, ammoSlot = 2, fleeFrom = false, statsHint = "Ace Gate • Dalga NPC"),
                NpcTargetEntry("sa-ag-sylox", "Sylox", true, priority = 2, circleEnabled = true, circleRadius = 0.70f, ammoSlot = 2, fleeFrom = false, statsHint = "Ace Gate • Dalga NPC"),
                NpcTargetEntry("sa-ag-morlok", "Morlok", true, priority = 2, circleEnabled = true, circleRadius = 0.76f, ammoSlot = 3, fleeFrom = false, statsHint = "Ace Gate • Dalga NPC"),
                NpcTargetEntry("sa-ag-sirelon", "Sirelon", true, priority = 1, circleEnabled = true, circleRadius = 0.84f, ammoSlot = 4, fleeFrom = false, statsHint = "Ace Gate • Delta dalgası"),
            )
        }

        /**
         * Out-of-the-box Space Aces NPC starter pack used when the user has not yet saved
         * a custom list so Full Auto works immediately on first launch.
         */
        fun defaultFullAutoPresets(): List<NpcTargetEntry> =
            (spaceAcesPresets(SpaceAcesMapPreset.X1) +
                spaceAcesPresets(SpaceAcesMapPreset.X2) +
                spaceAcesPresets(SpaceAcesMapPreset.X3))
                .distinctBy { it.name.lowercase() }
    }
}

@Immutable
data class NpcOcrConfig(
    val targetingMode: TargetingMode = TargetingMode.NPC_OCR,
    val yOffsetPx: Int = -45,
    val tapDurationMs: Int = 65,
    val tapCooldownMs: Int = 500,
    val ocrIntervalMs: Int = 200,
    val roiMarginHorizontal: Float = 0.06f,
    val roiMarginVertical: Float = 0.06f,
    val maxEditDistance: Int = 2,
)

@Immutable
data class NpcOcrDetection(
    val matchedTargetName: String,
    val recognizedText: String,
    val box: NormalizedBox,
    val centerX: Float,
    val centerY: Float,
    val editDistance: Int,
    val confidenceScore: Float,
    val isPrimaryTarget: Boolean = false,
    val detectedAtMs: Long = 0L,
    val priority: Int = 2,
    val fleeFrom: Boolean = false,
)

enum class RewardKind(val label: String) {
    XP("XP"),
    CREDITS("Kredi"),
    DARKONIT("Darkonit"),
    SHARDS("Shard"),
    PALLADIUM("Palladium"),
    URIDIUM("Uridium"),
}

@Immutable
data class ParsedRewardEvent(
    val kind: RewardKind,
    val amount: Long,
    val rawLine: String,
    val detectedAtMs: Long = 0L,
)

@Immutable
data class RespawnPromptDetection(
    val matchedText: String,
    val centerX: Float,
    val centerY: Float,
    val detectedAtMs: Long = 0L,
    val isDisconnectModal: Boolean = false,
)

@Immutable
data class NpcOcrSnapshot(
    val detections: List<NpcOcrDetection> = emptyList(),
    val primaryTarget: NpcOcrDetection? = null,
    val respawnPrompt: RespawnPromptDetection? = null,
    val killRewardTimestampMs: Long = 0L,
    val boxRewardTimestampMs: Long = 0L,
    val nothingToCollectTimestampMs: Long = 0L,
    val parsedRewards: List<ParsedRewardEvent> = emptyList(),
    val currentMapName: String? = null,
    val portalCues: List<PortalDetection> = emptyList(),
    val jumpPrompt: JumpPromptDetection? = null,
    val totalBlocksScanned: Int = 0,
    val lastOcrMs: Float = 0f,
    val timestampMs: Long = 0L,
    val sourceWidth: Int = 0,
    val sourceHeight: Int = 0,
    val lastError: String? = null,
    val sampleTexts: List<String> = emptyList(),
)
