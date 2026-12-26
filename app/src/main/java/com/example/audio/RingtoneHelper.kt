package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

enum class SystemToneType(val labelBn: String, val ringtoneManagerType: Int) {
    RINGTONE("রিংটোন", RingtoneManager.TYPE_RINGTONE),
    ALARM("অ্যালার্ম", RingtoneManager.TYPE_ALARM),
    NOTIFICATION("নোটিফিকেশন", RingtoneManager.TYPE_NOTIFICATION),
}

object RingtoneHelper {

    fun canWriteSettings(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.System.canWrite(context)
        } else true
    }

    fun createWriteSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun setAsSystemTone(
        context: Context,
        mp3File: File,
        title: String,
        toneType: SystemToneType,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!canWriteSettings(context)) {
            return@withContext Result.failure(
                SecurityException("সিস্টেম সেটিংস পরিবর্তনের অনুমতি প্রয়োজন।"),
            )
        }
        if (!mp3File.exists() || mp3File.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("অডিও ফাইলটি পাওয়া যায়নি।"))
        }

        return@withContext try {
            val safeName = title
                .trim()
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .take(48)
                .ifBlank { "SoundCap_Tone" } + ".mp3"

            val dir = when (toneType) {
                SystemToneType.RINGTONE -> Environment.DIRECTORY_RINGTONES
                SystemToneType.ALARM -> Environment.DIRECTORY_ALARMS
                SystemToneType.NOTIFICATION -> Environment.DIRECTORY_NOTIFICATIONS
            }

            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, safeName)
                put(MediaStore.Audio.Media.TITLE, title)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                put(MediaStore.Audio.Media.IS_RINGTONE, if (toneType == SystemToneType.RINGTONE) 1 else 0)
                put(MediaStore.Audio.Media.IS_ALARM, if (toneType == SystemToneType.ALARM) 1 else 0)
                put(MediaStore.Audio.Media.IS_NOTIFICATION, if (toneType == SystemToneType.NOTIFICATION) 1 else 0)
                put(MediaStore.Audio.Media.IS_MUSIC, 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "$dir/SoundCap")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
            }

            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }

            val uri = resolver.insert(collection, values)
                ?: return@withContext Result.failure(IllegalStateException("রিংটোন ফোল্ডারে সেভ করা যায়নি।"))

            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(mp3File).use { input ->
                    input.copyTo(out, bufferSize = 32768)
                }
            } ?: return@withContext Result.failure(IllegalStateException("অডিও ডেটা লেখা যায়নি।"))

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) },
                    null,
                    null,
                )
            }

            RingtoneManager.setActualDefaultRingtoneUri(context, toneType.ringtoneManagerType, uri)
            Result.success("সফলভাবে ${toneType.labelBn} হিসেবে সেট হয়েছে!")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
