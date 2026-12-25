package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportResult(
    val success: Boolean,
    val uriString: String? = null,
    val displayLocationBn: String = "",
    val errorBn: String? = null,
)

class Mp3Exporter(private val context: Context) {

    val recordingsDir: File
        get() = File(context.filesDir, "recordings").apply { mkdirs() }

    fun createNewInternalMp3File(prefix: String = "SoundCap"): Pair<String, File> {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val baseTitle = "${prefix}_$stamp"
        val fileName = "$baseTitle.mp3"
        return baseTitle to File(recordingsDir, fileName)
    }

    fun sanitizeFileName(rawTitle: String): String {
        val cleaned = rawTitle
            .trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .take(64)
            .ifBlank { "SoundCap_${System.currentTimeMillis()}" }
        return if (cleaned.endsWith(".mp3", ignoreCase = true)) cleaned else "$cleaned.mp3"
    }

    /**
     * Exports a local MP3 file into the user's public Music/SoundCap directory using MediaStore
     * (zero storage permissions needed on Android 10+).
     */
    suspend fun exportToPublicMusic(
        sourceFile: File,
        displayTitle: String,
    ): ExportResult = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return@withContext ExportResult(
                success = false,
                errorBn = "অডিও ফাইলটি পাওয়া যায়নি বা খালি।",
            )
        }

        val finalFileName = sanitizeFileName(displayTitle)
        return@withContext try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, finalFileName)
                    put(MediaStore.Audio.Media.TITLE, displayTitle.removeSuffix(".mp3"))
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/SoundCap")
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }

                val resolver = context.contentResolver
                val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val uri = resolver.insert(collection, values)
                    ?: return@withContext ExportResult(
                        success = false,
                        errorBn = "ফোন স্টোরেজে ফাইল তৈরি করা যায়নি।",
                    )

                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out, bufferSize = 32768)
                    }
                } ?: return@withContext ExportResult(
                    success = false,
                    errorBn = "স্টোরেজে ডেটা লেখা যায়নি।",
                )

                val doneValues = ContentValues().apply {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)

                ExportResult(
                    success = true,
                    uriString = uri.toString(),
                    displayLocationBn = "Music/SoundCap/$finalFileName",
                )
            } else {
                @Suppress("DEPRECATION")
                val targetDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                    "SoundCap",
                ).apply { mkdirs() }
                val destFile = File(targetDir, finalFileName)
                FileInputStream(sourceFile).use { input ->
                    FileOutputStream(destFile).use { out ->
                        input.copyTo(out, bufferSize = 32768)
                    }
                }
                ExportResult(
                    success = true,
                    uriString = Uri.fromFile(destFile).toString(),
                    displayLocationBn = "Music/SoundCap/$finalFileName",
                )
            }
        } catch (e: Exception) {
            ExportResult(
                success = false,
                errorBn = "ডাউনলোড ব্যর্থ হয়েছে: ${e.localizedMessage ?: "অজানা ত্রুটি"}",
            )
        }
    }

    /**
     * Copies an internal MP3 directly to a user-chosen SAF destination URI.
     */
    suspend fun exportToUri(sourceFile: File, targetUri: Uri): ExportResult =
        withContext(Dispatchers.IO) {
            return@withContext try {
                if (!sourceFile.exists()) {
                    return@withContext ExportResult(false, errorBn = "ফাইলটি পাওয়া যায়নি।")
                }
                context.contentResolver.openOutputStream(targetUri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out, bufferSize = 32768)
                    }
                } ?: return@withContext ExportResult(false, errorBn = "নির্বাচিত ফোল্ডারে সেভ করা যায়নি।")

                ExportResult(
                    success = true,
                    uriString = targetUri.toString(),
                    displayLocationBn = "নির্বাচিত ফোল্ডারে সেভ হয়েছে",
                )
            } catch (e: Exception) {
                ExportResult(
                    success = false,
                    errorBn = "ফাইল এক্সপোর্ট ব্যর্থ: ${e.localizedMessage ?: "ত্রুটি"}",
                )
            }
        }

    fun shareMp3(file: File, title: String) {
        if (!file.exists()) return
        val authority = "${context.packageName}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/mpeg"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_TITLE, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(shareIntent, "MP3 শেয়ার করুন").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
