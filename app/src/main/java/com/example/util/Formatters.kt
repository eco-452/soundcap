package com.example.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    fun formatDuration(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatDurationWithTenths(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val totalSeconds = clamped / 1000L
        val tenths = (clamped % 1000L) / 100L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d.%d", hours, minutes, seconds, tenths)
        } else {
            String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatDateTime(timestampMs: Long): String {
        val fmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.US)
        return fmt.format(Date(timestampMs))
    }

    fun sourceLabelBn(sourceType: String): String = when (sourceType) {
        "internal" -> "অ্যাপ/ওয়েব"
        "my_voice" -> "আমার ভয়েস"
        "mixed" -> "অ্যাপ + ভয়েস"
        "microphone" -> "মাইক্রোফোন"
        "local" -> "লোকাল ফাইল"
        "merged" -> "মার্জড"
        "voiceover" -> "AI ভয়েসওভার"
        else -> "অডিও"
    }
}
