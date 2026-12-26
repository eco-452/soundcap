package com.example.audio

import com.example.util.Formatters

data class SubtitleCue(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

enum class SubtitleExportFormat(
    val extension: String,
    val mimeType: String,
    val labelBn: String,
) {
    SRT("srt", "application/x-subrip", "SRT সাবটাইটেল"),
    VTT("vtt", "text/vtt", "VTT ওয়েব সাবটাইটেল"),
    TXT("txt", "text/plain", "TXT নোটস ও চ্যাপ্টার"),
}

/**
 * Pure Kotlin exporter that turns any recording's transcript and timestamp markers
 * into valid SubRip (.srt), WebVTT (.vtt), or formatted study/meeting notes (.txt).
 */
object SubtitleExporter {

    fun buildCues(
        transcript: String,
        markers: List<AudioMarker>,
        durationMs: Long,
    ): List<SubtitleCue> {
        val safeDur = durationMs.coerceAtLeast(2_000L)
        val cleanText = transcript.trim()
        if (cleanText.isBlank()) {
            if (markers.isEmpty()) return emptyList()
            val sorted = markers.sortedBy { it.timestampMs }
            return sorted.mapIndexed { idx, marker ->
                val start = marker.timestampMs.coerceIn(0L, safeDur - 500L)
                val end = sorted.getOrNull(idx + 1)?.timestampMs?.coerceIn(start + 400L, safeDur) ?: safeDur
                SubtitleCue(idx + 1, start, end, marker.label)
            }
        }

        // Split transcript into clean readable subtitle chunks (sentences or ~72-char phrases)
        val sentences = cleanText
            .split(Regex("(?<=[।.!?\\n])\\s+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val chunks = mutableListOf<String>()
        for (s in sentences) {
            if (s.length <= 90) {
                chunks.add(s)
            } else {
                val words = s.split(Regex("\\s+"))
                val buf = StringBuilder()
                for (w in words) {
                    if (buf.length + w.length + 1 > 80 && buf.isNotEmpty()) {
                        chunks.add(buf.toString().trim())
                        buf.clear()
                    }
                    if (buf.isNotEmpty()) buf.append(' ')
                    buf.append(w)
                }
                if (buf.isNotEmpty()) chunks.add(buf.toString().trim())
            }
        }

        if (chunks.isEmpty()) return emptyList()
        val totalChars = chunks.sumOf { it.length.coerceAtLeast(1) }.toLong()
        var cursorMs = 0L

        return chunks.mapIndexed { idx, chunk ->
            val shareMs = if (idx == chunks.lastIndex) {
                (safeDur - cursorMs).coerceAtLeast(500L)
            } else {
                ((safeDur * chunk.length.coerceAtLeast(1)) / totalChars).coerceAtLeast(600L)
            }
            val start = cursorMs.coerceIn(0L, safeDur - 200L)
            val end = (cursorMs + shareMs).coerceIn(start + 200L, safeDur)
            cursorMs = end
            SubtitleCue(index = idx + 1, startMs = start, endMs = end, text = chunk)
        }
    }

    fun formatSrt(cues: List<SubtitleCue>): String = buildString {
        cues.forEachIndexed { i, cue ->
            if (i > 0) append('\n')
            append(cue.index).append('\n')
            append(formatTimecode(cue.startMs, ',')).append(" --> ").append(formatTimecode(cue.endMs, ',')).append('\n')
            append(cue.text).append('\n')
        }
    }

    fun formatVtt(cues: List<SubtitleCue>): String = buildString {
        append("WEBVTT\n\n")
        cues.forEachIndexed { i, cue ->
            if (i > 0) append('\n')
            append(formatTimecode(cue.startMs, '.')).append(" --> ").append(formatTimecode(cue.endMs, '.')).append('\n')
            append(cue.text).append('\n')
        }
    }

    fun formatNotesTxt(
        title: String,
        durationMs: Long,
        markers: List<AudioMarker>,
        transcript: String,
        summary: String = "",
    ): String = buildString {
        append(title).append('\n')
        append("দৈর্ঘ্য: ").append(Formatters.formatDuration(durationMs)).append('\n')
        append("================================\n\n")
        if (summary.isNotBlank()) {
            append("## AI সারাংশ\n")
            append(summary.trim()).append("\n\n")
        }
        if (markers.isNotEmpty()) {
            append("## চ্যাপ্টার / মার্কার\n")
            markers.sortedBy { it.timestampMs }.forEach { m ->
                append("- [").append(Formatters.formatDuration(m.timestampMs)).append("] ").append(m.label).append('\n')
            }
            append('\n')
        }
        if (transcript.isNotBlank()) {
            append("## সম্পূর্ণ ট্রান্সক্রিপ্ট\n")
            append(transcript.trim()).append('\n')
        }
    }

    fun formatTimecode(ms: Long, millisSeparator: Char): String {
        val safe = ms.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe % 3_600_000L) / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val millis = safe % 1_000L
        return String.format("%02d:%02d:%02d%c%03d", hours, minutes, seconds, millisSeparator, millis)
    }
}
