package com.example.data.repository

import android.net.Uri
import com.example.audio.AudioMarker
import com.example.audio.AudioMarkerCodec
import com.example.audio.ExportResult
import com.example.audio.Id3Metadata
import com.example.audio.Id3TagWriter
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

    suspend fun updateFolder(recording: RecordingEntity, folderName: String) {
        dao.update(recording.copy(folderName = folderName.trim().take(32)))
    }

    suspend fun updateMarkers(recording: RecordingEntity, markers: List<AudioMarker>) {
        dao.update(recording.copy(markersJson = AudioMarkerCodec.encode(markers)))
    }

    suspend fun updateTranscript(recording: RecordingEntity, transcript: String) {
        dao.update(recording.copy(transcript = transcript.trim()))
    }

    suspend fun updateMetadata(
        recording: RecordingEntity,
        title: String,
        artist: String,
        album: String,
        year: String,
        coverArtBytes: ByteArray?,
        coverArtPath: String?,
    ): Result<RecordingEntity> = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim().ifBlank { recording.title }
        val cleanArtist = artist.trim()
        val cleanAlbum = album.trim()
        val cleanYear = year.trim().take(4)

        val mp3File = File(recording.filePath)
        val existingCoverBytes = if (coverArtBytes == null && coverArtPath != null) {
            runCatching { File(coverArtPath).takeIf { it.exists() }?.readBytes() }.getOrNull()
        } else coverArtBytes

        val writeRes = Id3TagWriter.writeTagsToFile(
            mp3File = mp3File,
            metadata = Id3Metadata(
                title = cleanTitle,
                artist = cleanArtist,
                album = cleanAlbum,
                year = cleanYear,
                coverArtBytes = existingCoverBytes,
            ),
        )
        if (writeRes.isFailure) {
            return@withContext Result.failure(writeRes.exceptionOrNull() ?: IllegalStateException("ট্যাগ লেখা যায়নি।"))
        }

        val updated = recording.copy(
            title = cleanTitle,
            artist = cleanArtist,
            album = cleanAlbum,
            year = cleanYear,
            coverArtPath = coverArtPath ?: recording.coverArtPath,
            fileSizeBytes = mp3File.length().coerceAtLeast(recording.fileSizeBytes),
        )
        dao.update(updated)
        Result.success(updated)
    }

    suspend fun deleteRecording(recording: RecordingEntity) {
        withContext(Dispatchers.IO) {
            runCatching { File(recording.filePath).delete() }
            recording.coverArtPath?.let { runCatching { File(it).delete() } }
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
