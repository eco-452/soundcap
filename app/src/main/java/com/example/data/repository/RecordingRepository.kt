package com.example.data.repository

import android.net.Uri
import com.example.audio.ExportResult
import com.example.audio.Mp3Exporter
import com.example.data.local.RecordingDao
import com.example.data.local.RecordingEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class RecordingRepository(
    private val dao: RecordingDao,
    private val exporter: Mp3Exporter,
) {
    val recordings: Flow<List<RecordingEntity>> = dao.getAllRecordings()
    val totalStorageBytes: Flow<Long> = dao.getTotalStorageBytes()

    suspend fun saveRecording(recording: RecordingEntity): Long = dao.insert(recording)

    suspend fun renameRecording(recording: RecordingEntity, newTitle: String) {
        val trimmed = newTitle.trim().ifBlank { return }
        dao.update(recording.copy(title = trimmed))
    }

    suspend fun deleteRecording(recording: RecordingEntity) {
        withContext(Dispatchers.IO) {
            runCatching { File(recording.filePath).delete() }
        }
        dao.deleteById(recording.id)
    }

    suspend fun exportToPublicMusic(recording: RecordingEntity): ExportResult {
        val result = exporter.exportToPublicMusic(File(recording.filePath), recording.title)
        if (result.success) {
            dao.update(
                recording.copy(
                    isExported = true,
                    mediaStoreUri = result.uriString,
                ),
            )
        }
        return result
    }

    suspend fun exportToCustomUri(recording: RecordingEntity, uri: Uri): ExportResult {
        return exporter.exportToUri(File(recording.filePath), uri)
    }

    fun shareRecording(recording: RecordingEntity) {
        exporter.shareMp3(File(recording.filePath), recording.title)
    }
}
