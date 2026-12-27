package com.example.vision

import android.content.Context
import com.example.core.GameObjectClass
import com.example.core.LearnedPrototype
import com.example.core.VisualFeatureVector
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persists user-corrected visual feature prototypes locally in app-private internal storage.
 * No gameplay frames or user data ever leave the device.
 */
class PrototypeStore(context: Context) {

    private val storageFile = File(context.filesDir, FILE_NAME)

    fun load(): List<LearnedPrototype> {
        if (!storageFile.exists()) return emptyList()
        return try {
            val raw = storageFile.readText(Charsets.UTF_8)
            val arr = JSONArray(raw)
            val result = ArrayList<LearnedPrototype>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val label = runCatching {
                    GameObjectClass.valueOf(obj.getString("label"))
                }.getOrDefault(GameObjectClass.UNKNOWN)
                val featArr = obj.getJSONArray("features")
                val vals = FloatArray(featArr.length()) { idx -> featArr.getDouble(idx).toFloat() }
                if (vals.size >= VisualFeatureVector.DIM) {
                    result += LearnedPrototype(
                        id = obj.getLong("id"),
                        label = label,
                        isNegativeSuppression = obj.optBoolean("negative", false),
                        features = VisualFeatureVector.fromFloatArray(vals),
                        createdAtMs = obj.optLong("createdAtMs", 0L),
                        sourceNote = obj.optString("sourceNote", "user_correction"),
                    )
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(prototypes: List<LearnedPrototype>) {
        try {
            val arr = JSONArray()
            for (p in prototypes) {
                val featArr = JSONArray()
                for (v in p.features.toFloatArray()) {
                    featArr.put(v.toDouble())
                }
                val obj = JSONObject()
                    .put("id", p.id)
                    .put("label", p.label.name)
                    .put("negative", p.isNegativeSuppression)
                    .put("createdAtMs", p.createdAtMs)
                    .put("sourceNote", p.sourceNote)
                    .put("features", featArr)
                arr.put(obj)
            }
            val tmpFile = File(storageFile.parentFile, "$FILE_NAME.tmp")
            tmpFile.writeText(arr.toString(), Charsets.UTF_8)
            if (!tmpFile.renameTo(storageFile)) {
                storageFile.writeText(arr.toString(), Charsets.UTF_8)
                tmpFile.delete()
            }
        } catch (_: Exception) {
            // Keep app responsive if internal storage is temporarily full
        }
    }

    fun clear() {
        runCatching {
            if (storageFile.exists()) storageFile.delete()
        }
    }

    companion object {
        private const val FILE_NAME = "space_aces_learned_prototypes.json"
    }
}
