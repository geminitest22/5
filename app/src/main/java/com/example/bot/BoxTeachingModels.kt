package com.example.bot

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * User-taught or pre-calibrated visual signature for a Space Aces collectible crate
 * (Bonus Kutusu, Hediye Paketi, or Palladium) or a negative noise suppression sample.
 */
@Immutable
data class LearnedBoxPrototype(
    val id: Long,
    val kind: BonusBoxKind,
    val isNegativeSuppression: Boolean = false,
    val centerHueDeg: Float,
    val minHueDeg: Float,
    val maxHueDeg: Float,
    val meanSat: Float,
    val minSat: Float,
    val meanLum: Float,
    val minLum: Float,
    val meanR: Int,
    val meanG: Int,
    val meanB: Int,
    val contrastDelta: Float,
    val widthNorm: Float,
    val heightNorm: Float,
    val createdAtMs: Long = System.currentTimeMillis(),
    val sourceLabel: String = "screenshot",
) {
    fun toJsonString(): String {
        val safeSource = sourceLabel.replace("\\", "").replace("\"", "").replace(",", " ").replace("}", "")
        return buildString {
            append('{')
            append("\"id\":").append(id).append(',')
            append("\"kind\":\"").append(kind.name).append("\",")
            append("\"isNegativeSuppression\":").append(isNegativeSuppression).append(',')
            append("\"centerHueDeg\":").append(String.format(Locale.US, "%.2f", centerHueDeg)).append(',')
            append("\"minHueDeg\":").append(String.format(Locale.US, "%.2f", minHueDeg)).append(',')
            append("\"maxHueDeg\":").append(String.format(Locale.US, "%.2f", maxHueDeg)).append(',')
            append("\"meanSat\":").append(String.format(Locale.US, "%.3f", meanSat)).append(',')
            append("\"minSat\":").append(String.format(Locale.US, "%.3f", minSat)).append(',')
            append("\"meanLum\":").append(String.format(Locale.US, "%.2f", meanLum)).append(',')
            append("\"minLum\":").append(String.format(Locale.US, "%.2f", minLum)).append(',')
            append("\"meanR\":").append(meanR).append(',')
            append("\"meanG\":").append(meanG).append(',')
            append("\"meanB\":").append(meanB).append(',')
            append("\"contrastDelta\":").append(String.format(Locale.US, "%.2f", contrastDelta)).append(',')
            append("\"widthNorm\":").append(String.format(Locale.US, "%.4f", widthNorm)).append(',')
            append("\"heightNorm\":").append(String.format(Locale.US, "%.4f", heightNorm)).append(',')
            append("\"createdAtMs\":").append(createdAtMs).append(',')
            append("\"sourceLabel\":\"").append(safeSource).append('"')
            append('}')
        }
    }

    companion object {
        private val objectRegex = Regex("\\{([^}]*)\\}")
        private val fieldRegex = Regex("\"([^\"]+)\"\\s*:\\s*(?:\"([^\"]*)\"|([^,}\\s]+))")

        fun fromJsonObjectString(rawObj: String): LearnedBoxPrototype? {
            val fields = HashMap<String, String>()
            for (match in fieldRegex.findAll(rawObj)) {
                val key = match.groupValues[1]
                val strVal = match.groupValues[2]
                val primVal = match.groupValues[3]
                fields[key] = if (match.groups[2] != null) strVal else primVal
            }
            val parsedKind = fields["kind"]?.let { name ->
                runCatching { BonusBoxKind.valueOf(name) }.getOrNull()
            } ?: return null

            return LearnedBoxPrototype(
                id = fields["id"]?.toLongOrNull() ?: System.nanoTime(),
                kind = parsedKind,
                isNegativeSuppression = fields["isNegativeSuppression"]?.toBooleanStrictOrNull() ?: false,
                centerHueDeg = (fields["centerHueDeg"]?.toFloatOrNull() ?: 200f).coerceIn(0f, 360f),
                minHueDeg = (fields["minHueDeg"]?.toFloatOrNull() ?: 170f).coerceIn(0f, 360f),
                maxHueDeg = (fields["maxHueDeg"]?.toFloatOrNull() ?: 230f).coerceIn(0f, 360f),
                meanSat = (fields["meanSat"]?.toFloatOrNull() ?: 0.5f).coerceIn(0f, 1f),
                minSat = (fields["minSat"]?.toFloatOrNull() ?: 0.25f).coerceIn(0f, 1f),
                meanLum = (fields["meanLum"]?.toFloatOrNull() ?: 170f).coerceIn(0f, 255f),
                minLum = (fields["minLum"]?.toFloatOrNull() ?: 110f).coerceIn(0f, 255f),
                meanR = (fields["meanR"]?.toIntOrNull() ?: 120).coerceIn(0, 255),
                meanG = (fields["meanG"]?.toIntOrNull() ?: 180).coerceIn(0, 255),
                meanB = (fields["meanB"]?.toIntOrNull() ?: 230).coerceIn(0, 255),
                contrastDelta = (fields["contrastDelta"]?.toFloatOrNull() ?: 45f).coerceIn(0f, 255f),
                widthNorm = (fields["widthNorm"]?.toFloatOrNull() ?: 0.025f).coerceIn(0.004f, 0.12f),
                heightNorm = (fields["heightNorm"]?.toFloatOrNull() ?: 0.042f).coerceIn(0.006f, 0.15f),
                createdAtMs = fields["createdAtMs"]?.toLongOrNull() ?: 0L,
                sourceLabel = fields["sourceLabel"] ?: "screenshot",
            )
        }

        fun encodeList(list: List<LearnedBoxPrototype>): String =
            list.joinToString(prefix = "[", postfix = "]", separator = ",") { it.toJsonString() }

        fun decodeList(raw: String?): List<LearnedBoxPrototype> {
            if (raw.isNullOrBlank()) return emptyList()
            return objectRegex.findAll(raw)
                .mapNotNull { match -> fromJsonObjectString(match.value) }
                .toList()
        }
    }
}

/**
 * In-memory draft produced when the user taps on a screenshot or paused frame to teach
 * Bonus Kutusu, Hediye Paketi, or Palladium (or suppress a false-positive spot).
 */
@Immutable
data class BoxTeachDraft(
    val normX: Float,
    val normY: Float,
    val cropBitmap: Bitmap?,
    val candidate: LearnedBoxPrototype,
    val suggestedKind: BonusBoxKind,
    val nearbyTrack: com.example.core.TrackedObject? = null,
)

/**
 * Process-wide thread-safe cache of user-taught crate prototypes synced with SettingsRepository,
 * readable directly by BonusBoxDetector in both live MediaProjection frames and photo analysis.
 */
object LearnedBoxRegistry {
    private val items = CopyOnWriteArrayList<LearnedBoxPrototype>()

    @Volatile
    private var snapshot: List<LearnedBoxPrototype> = emptyList()

    fun getAll(): List<LearnedBoxPrototype> = snapshot

    fun setAll(prototypes: List<LearnedBoxPrototype>) {
        items.clear()
        items.addAll(prototypes)
        snapshot = items.toList()
    }

    fun add(prototype: LearnedBoxPrototype): List<LearnedBoxPrototype> {
        items.add(prototype)
        val next = items.toList()
        snapshot = next
        return next
    }

    fun remove(id: Long): List<LearnedBoxPrototype> {
        items.removeAll { it.id == id }
        val next = items.toList()
        snapshot = next
        return next
    }

    fun clearAll(): List<LearnedBoxPrototype> {
        items.clear()
        snapshot = emptyList()
        return emptyList()
    }
}
