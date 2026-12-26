package com.example.audio

import org.json.JSONArray
import org.json.JSONObject

data class AudioMarker(
    val timestampMs: Long,
    val label: String,
)

/**
 * Lightweight JSON serializer/deserializer for recording timestamp bookmarks.
 * Stored in Room as a JSON string column for zero schema bloat and easy migration.
 */
object AudioMarkerCodec {
    fun decode(json: String?): List<AudioMarker> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val t = obj.optLong("t", -1L)
                    val l = obj.optString("l", "")
                    if (t >= 0L) add(AudioMarker(timestampMs = t, label = l.ifBlank { "মার্কার ${i + 1}" }))
                }
            }.sortedBy { it.timestampMs }
        }.getOrDefault(emptyList())
    }

    fun encode(markers: List<AudioMarker>): String {
        val arr = JSONArray()
        markers.sortedBy { it.timestampMs }.forEach { m ->
            val obj = JSONObject()
            obj.put("t", m.timestampMs.coerceAtLeast(0L))
            obj.put("l", m.label.trim().take(60))
            arr.put(obj)
        }
        return arr.toString()
    }
}

object RecordingFolders {
    val PRESETS = listOf(
        "সাধারণ",
        "ক্লাস",
        "মিটিং",
        "পডকাস্ট",
        "গান",
        "নোটস",
    )
}
