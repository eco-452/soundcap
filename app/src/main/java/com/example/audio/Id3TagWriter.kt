package com.example.audio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class Id3Metadata(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val year: String = "",
    val coverArtBytes: ByteArray? = null,
)

/**
 * Pure-Kotlin ID3v2.3 tag writer & strip helper.
 * Prepends valid UTF-8/ISO-8859-1 compatible ID3v2.3 frames (TIT2, TPE1, TALB, TYER, APIC)
 * directly to any MP3 file without re-encoding or degrading audio quality!
 */
object Id3TagWriter {

    suspend fun writeTagsToFile(
        mp3File: File,
        metadata: Id3Metadata,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!mp3File.exists()) {
            return@withContext Result.failure(IllegalArgumentException("MP3 ফাইলটি পাওয়া যায়নি।"))
        }
        val tempFile = File(mp3File.parentFile, "${mp3File.name}.id3tmp")
        try {
            val frames = ByteArrayOutputStream()
            if (metadata.title.isNotBlank()) frames.write(buildTextFrame("TIT2", metadata.title.trim()))
            if (metadata.artist.isNotBlank()) frames.write(buildTextFrame("TPE1", metadata.artist.trim()))
            if (metadata.album.isNotBlank()) frames.write(buildTextFrame("TALB", metadata.album.trim()))
            if (metadata.year.isNotBlank()) frames.write(buildTextFrame("TYER", metadata.year.trim().take(4)))
            metadata.coverArtBytes?.let { img ->
                if (img.isNotEmpty()) {
                    frames.write(buildApicFrame(img, "image/jpeg"))
                }
            }

            val bodyBytes = frames.toByteArray()
            val header = buildId3v23Header(bodyBytes.size)

            FileInputStream(mp3File).use { input ->
                // Skip any existing ID3v2 tag header so we never stack duplicate tags
                val skipBytes = readExistingId3Size(mp3File)
                if (skipBytes > 0L) {
                    var remaining = skipBytes
                    while (remaining > 0L) {
                        val skipped = input.skip(remaining)
                        if (skipped <= 0L) break
                        remaining -= skipped
                    }
                }
                FileOutputStream(tempFile).use { out ->
                    if (bodyBytes.isNotEmpty()) {
                        out.write(header)
                        out.write(bodyBytes)
                    }
                    input.copyTo(out, bufferSize = 32768)
                    out.flush()
                }
            }

            if (!tempFile.renameTo(mp3File)) {
                tempFile.copyTo(mp3File, overwrite = true)
                tempFile.delete()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            runCatching { tempFile.delete() }
            Result.failure(e)
        }
    }

    /**
     * Loads and downscales any picked image URI into a crisp <= 600px JPEG byte array for ID3 APIC cover art.
     */
    suspend fun loadCoverArtJpeg(context: Context, uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        return@withContext runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
            val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return@runCatching null
            val maxDim = 600
            val scale = minOf(1f, maxDim.toFloat() / maxOf(bmp.width, bmp.height).toFloat())
            val targetW = (bmp.width * scale).toInt().coerceAtLeast(1)
            val targetH = (bmp.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bmp, targetW, targetH, true) else bmp
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            if (scaled !== bmp) scaled.recycle()
            bmp.recycle()
            out.toByteArray()
        }.getOrNull()
    }

    private fun readExistingId3Size(file: File): Long {
        if (file.length() < 10L) return 0L
        return FileInputStream(file).use { input ->
            val hdr = ByteArray(10)
            if (input.read(hdr) != 10) return@use 0L
            if (hdr[0] == 'I'.code.toByte() && hdr[1] == 'D'.code.toByte() && hdr[2] == '3'.code.toByte()) {
                val synchsafeSize = ((hdr[6].toInt() and 0x7F) shl 21) or
                    ((hdr[7].toInt() and 0x7F) shl 14) or
                    ((hdr[8].toInt() and 0x7F) shl 7) or
                    (hdr[9].toInt() and 0x7F)
                10L + synchsafeSize.toLong()
            } else 0L
        }
    }

    private fun buildId3v23Header(bodySize: Int): ByteArray = byteArrayOf(
        'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
        0x03, 0x00, // ID3v2.3
        0x00,       // flags
        ((bodySize ushr 21) and 0x7F).toByte(),
        ((bodySize ushr 14) and 0x7F).toByte(),
        ((bodySize ushr 7) and 0x7F).toByte(),
        (bodySize and 0x7F).toByte(),
    )

    private fun buildTextFrame(frameId: String, text: String): ByteArray {
        val out = ByteArrayOutputStream()
        // Use UTF-16 (0x01) with BOM so Bengali script renders properly in all modern players!
        val payload = ByteArrayOutputStream().apply {
            write(0x01) // UTF-16 with BOM
            write(text.toByteArray(Charsets.UTF_16))
        }.toByteArray()

        out.write(frameId.toByteArray(Charsets.ISO_8859_1))
        out.write(intToBigEndian(payload.size))
        out.write(byteArrayOf(0x00, 0x00)) // frame flags
        out.write(payload)
        return out.toByteArray()
    }

    private fun buildApicFrame(imageBytes: ByteArray, mimeType: String): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            write(0x00) // ISO-8859-1 encoding for mime/description
            write(mimeType.toByteArray(Charsets.ISO_8859_1))
            write(0x00) // null terminator
            write(0x03) // picture type: front cover
            write(0x00) // empty description null terminator
            write(imageBytes)
        }.toByteArray()

        return ByteArrayOutputStream().apply {
            write("APIC".toByteArray(Charsets.ISO_8859_1))
            write(intToBigEndian(payload.size))
            write(byteArrayOf(0x00, 0x00))
            write(payload)
        }.toByteArray()
    }

    private fun intToBigEndian(v: Int): ByteArray = byteArrayOf(
        ((v ushr 24) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(),
        ((v ushr 8) and 0xFF).toByte(),
        (v and 0xFF).toByte(),
    )
}
