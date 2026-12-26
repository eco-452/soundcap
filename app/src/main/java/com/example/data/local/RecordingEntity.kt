package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "recordings")
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val fileName: String,
    val filePath: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val bitrateKbps: Int,
    val sampleRateHz: Int,
    val channels: Int,
    val sourceType: String,
    val createdAt: Long = System.currentTimeMillis(),
    val mediaStoreUri: String? = null,
    val isExported: Boolean = false,
    val artist: String = "",
    val album: String = "",
    val year: String = "",
    val coverArtPath: String? = null,
    val folderName: String = "",
    val markersJson: String = "",
    val transcript: String = "",
)
