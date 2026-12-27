package com.example.ocr

import java.util.Locale

/**
 * Pure-Kotlin matcher that detects unambiguous Space Aces destroyed / respawn /
 * reconnect modal prompts from ML Kit OCR lines so the full-auto loop can recover
 * without manual taps.
 *
 * Intentionally ignores short HUD labels such as "REP-4", "LPC-11", "PCC-25",
 * "PCC-50", "QRB-101", and generic "OK" so it never false-taps normal gameplay UI.
 */
object SpaceAcesScreenCueMatcher {

    private val respawnKeywords: List<String> = listOf(
        "respawn",
        "revive",
        "repair at base",
        "repair ship",
        "repair here",
        "home base",
        "back to base",
        "return to base",
        "ship destroyed",
        "you were destroyed",
        "play again",
        "retry",
        "reconnect",
        "yeniden doğ",
        "yeniden dog",
        "tekrar doğ",
        "tekrar dog",
        "üs'te tamir",
        "uste tamir",
        "üste tamir",
        "tamir et",
        "oyuna dön",
        "oyuna don",
        "yeniden bağlan",
        "yeniden baglan",
    )

    private val disconnectKeywords: List<String> = listOf(
        "disconnected",
        "connection lost",
        "lost connection",
        "server connection",
        "session expired",
        "reconnect",
        "reload",
        "bağlantı koptu",
        "baglanti koptu",
        "bağlantı kesildi",
        "baglanti kesildi",
        "oturum sona",
        "yeniden bağlan",
        "yeniden baglan",
        "yeniden yükle",
        "yeniden yukle",
        "tekrar bağlan",
        "tekrar baglan",
    )

    private val excludedHudTokens: List<String> = listOf(
        "rep-4",
        "rep4",
        "lpc-11",
        "pcc-25",
        "pcc-50",
        "qrb-101",
    )

    private val killRewardKeywords: List<String> = listOf(
        "you have received",
        "received ",
        "credits",
        "kredi",
        " xp",
        "tecrübe",
        "tecrube",
        "leveled up",
    )

    private val boxRewardKeywords: List<String> = listOf(
        "darkonit",
        "gateway shard",
        "shard",
        "palladium",
        "uridium",
        "titanium",
        "uranit",
        "cobalt",
        "nickel",
        "prometium",
        "credits",
        "kredi",
    )

    private val rewardNumberRegex = Regex("""(\d[\d.,\s]{0,12}\d|\d)""")

    private val nothingToCollectKeywords: List<String> = listOf(
        "nothing to collect",
        "to collect in sight",
        "toplanacak",
    )

    private val mapCodeRegex = Regex(
        """\b([MEVX]-[1-8]|B-[1-4]|ACE\s*GATE|[1-4]-[1-8])\b""",
        RegexOption.IGNORE_CASE,
    )

    private val portalCueKeywords: List<String> = listOf(
        "portal",
        "jump gate",
        "warp gate",
        "gate",
        "geçit",
        "gecit",
    )

    private val jumpPromptKeywords: List<String> = listOf(
        "jump",
        "warp",
        "enter gate",
        "enter portal",
        "atla",
        "portala gir",
        "geçiş yap",
        "gecis yap",
    )

    fun isDisconnectPromptLine(rawText: String, centerXNorm: Float, centerYNorm: Float): Boolean {
        if (centerXNorm !in 0.10f..0.90f || centerYNorm !in 0.12f..0.92f) return false
        val normalized = rawText.trim().lowercase(Locale.ROOT)
        if (normalized.length < 5) return false
        if (excludedHudTokens.any { normalized.contains(it) }) return false
        return disconnectKeywords.any { normalized.contains(it) }
    }

    fun isRespawnPromptLine(rawText: String, centerXNorm: Float, centerYNorm: Float): Boolean {
        // Death/respawn/reconnect modals sit in the central screen band
        if (centerXNorm !in 0.10f..0.90f || centerYNorm !in 0.12f..0.92f) return false
        val normalized = rawText.trim().lowercase(Locale.ROOT)
        if (normalized.length < 5) return false
        if (excludedHudTokens.any { normalized.contains(it) }) return false
        return respawnKeywords.any { normalized.contains(it) } ||
            disconnectKeywords.any { normalized.contains(it) }
    }

    /**
     * Parses quantitative Space Aces reward lines such as:
     * - "You have received 440 XP"
     * - "You have received 400 credits"
     * - "You have received 100 darkonit"
     * - "You have received 1 Ace Gateway Shard"
     * - "You have received 15 palladium" / "50 uridium"
     */
    fun parseRewardEvent(
        rawText: String,
        centerXNorm: Float,
        centerYNorm: Float,
        nowMs: Long = System.currentTimeMillis(),
    ): ParsedRewardEvent? {
        if (centerXNorm > 0.62f || centerYNorm !in 0.04f..0.48f) return null
        val trimmed = rawText.trim()
        if (trimmed.length < 5) return null
        val normalized = trimmed.lowercase(Locale.ROOT)
        if (excludedHudTokens.any { normalized.contains(it) }) return null

        val kind = when {
            normalized.contains("gateway shard") || normalized.contains("shard") -> RewardKind.SHARDS
            normalized.contains("darkonit") -> RewardKind.DARKONIT
            normalized.contains("palladium") -> RewardKind.PALLADIUM
            normalized.contains("uridium") -> RewardKind.URIDIUM
            normalized.contains("credits") || normalized.contains("kredi") -> RewardKind.CREDITS
            Regex("""\bxp\b|tecrübe|tecrube""").containsMatchIn(normalized) -> RewardKind.XP
            else -> return null
        }

        val amount = rewardNumberRegex.findAll(trimmed)
            .mapNotNull { match ->
                val digits = match.groupValues[1].replace(Regex("[^0-9]"), "")
                digits.toLongOrNull()
            }
            .firstOrNull { it > 0L }
            ?: if (kind == RewardKind.SHARDS) 1L else return null

        return ParsedRewardEvent(
            kind = kind,
            amount = amount.coerceIn(1L, 10_000_000L),
            rawLine = trimmed,
            detectedAtMs = nowMs,
        )
    }

    /**
     * Detects Space Aces top-left kill reward feed lines seen when an NPC explodes
     * (e.g., "You have received 440 XP", "You have received 400 credits").
     */
    fun isKillRewardLine(rawText: String, centerXNorm: Float, centerYNorm: Float): Boolean {
        if (centerXNorm > 0.55f || centerYNorm !in 0.06f..0.46f) return false
        val normalized = rawText.trim().lowercase(Locale.ROOT)
        if (normalized.length < 6) return false
        // Do not accidentally clear an active NPC lock on resource box pickups (e.g. "100 darkonit", "1 Ace Gateway Shard")
        if (normalized.contains("darkonit") || normalized.contains("shard") || normalized.contains("palladium")) return false
        return killRewardKeywords.any { normalized.contains(it) }
    }

    /**
     * Detects Space Aces top-left box reward feed lines
     * (e.g., "You have received 100 darkonit", "You have received 1 Ace Gateway Shard").
     */
    fun isBoxRewardLine(rawText: String, centerXNorm: Float, centerYNorm: Float): Boolean {
        if (centerXNorm > 0.58f || centerYNorm !in 0.05f..0.46f) return false
        val normalized = rawText.trim().lowercase(Locale.ROOT)
        if (normalized.length < 6) return false
        return (normalized.contains("received") || normalized.contains("aldınız") || normalized.contains("kazand")) &&
            boxRewardKeywords.any { normalized.contains(it) }
    }

    /**
     * Detects Space Aces "Nothing to collect in sight" status prompt when Collect button
     * was pressed without a nearby box.
     */
    fun isNothingToCollectLine(rawText: String, centerXNorm: Float, centerYNorm: Float): Boolean {
        if (centerXNorm > 0.72f || centerYNorm !in 0.04f..0.52f) return false
        val normalized = rawText.trim().lowercase(Locale.ROOT)
        if (normalized.length < 8) return false
        return nothingToCollectKeywords.any { normalized.contains(it) }
    }

    /**
     * Extracts Space Aces current map label rendered beneath/around the top-right radar
     * (e.g., "M-1 : 36 / 73" -> "M-1", "X-2", "Ace Gate").
     */
    fun extractCurrentMapName(rawText: String, centerXNorm: Float, centerYNorm: Float): String? {
        if (centerXNorm < 0.68f || centerYNorm > 0.42f) return null
        val trimmed = rawText.trim()
        if (trimmed.length < 2) return null
        val norm = trimmed.lowercase(Locale.ROOT)
        if (excludedHudTokens.any { norm.contains(it) }) return null
        val match = mapCodeRegex.find(trimmed) ?: return null
        return normalizeMapCode(match.groupValues[1])
    }

    /**
     * Detects on-screen portal/gate destination tags in the playfield (e.g., "Portal M-2",
     * "Jump Gate X-2", "-> M-3") while excluding top-right minimap self-labels and laser tokens.
     */
    fun matchPortalDestinationLabel(rawText: String, centerXNorm: Float, centerYNorm: Float): String? {
        if (centerXNorm !in 0.06f..0.94f || centerYNorm !in 0.08f..0.90f) return null
        if (centerXNorm >= 0.72f && centerYNorm <= 0.38f) return null
        val trimmed = rawText.trim()
        val norm = trimmed.lowercase(Locale.ROOT)
        if (norm.length < 2 || excludedHudTokens.any { norm.contains(it) }) return null

        val hasPortalWord = portalCueKeywords.any { norm.contains(it) }
        val mapMatch = mapCodeRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let(::normalizeMapCode)

        return when {
            hasPortalWord && mapMatch != null -> mapMatch
            hasPortalWord -> "Portal"
            mapMatch != null && (trimmed.contains("->") || trimmed.contains("→") || trimmed.length <= 8) -> mapMatch
            else -> null
        }
    }

    /**
     * Detects Space Aces Jump / Warp / Enter button or modal prompt when the ship is
     * positioned inside a portal ring.
     */
    fun extractJumpPrompt(rawText: String, centerXNorm: Float, centerYNorm: Float): Pair<String, String?>? {
        if (centerXNorm !in 0.14f..0.94f || centerYNorm !in 0.14f..0.92f) return null
        val trimmed = rawText.trim()
        val norm = trimmed.lowercase(Locale.ROOT)
        if (norm.length < 4 || excludedHudTokens.any { norm.contains(it) }) return null
        if (jumpPromptKeywords.none { norm.contains(it) }) return null
        val destMap = mapCodeRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let(::normalizeMapCode)
        return trimmed.take(24) to destMap
    }

    fun normalizeMapCode(raw: String): String {
        val compact = raw.trim().uppercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        return if (compact == "ACE GATE") "Ace Gate" else compact
    }
}
