package com.example.audio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import java.lang.ref.WeakReference

object PlaybackNotificationHelper {
    const val CHANNEL_PLAYBACK = "soundcap_playback_channel"
    const val NOTIFICATION_ID = 2042

    const val ACTION_PREV = "com.example.audio.PLAYBACK_PREV"
    const val ACTION_TOGGLE = "com.example.audio.PLAYBACK_TOGGLE"
    const val ACTION_NEXT = "com.example.audio.PLAYBACK_NEXT"
    const val ACTION_STOP = "com.example.audio.PLAYBACK_STOP"

    @Volatile
    private var controllerRef: WeakReference<AudioPlayerController>? = null

    fun attachController(controller: AudioPlayerController) {
        controllerRef = WeakReference(controller)
    }

    internal fun dispatchAction(action: String?) {
        val controller = controllerRef?.get() ?: return
        when (action) {
            ACTION_PREV -> controller.playPrevious()
            ACTION_TOGGLE -> controller.togglePauseResume()
            ACTION_NEXT -> controller.playNext()
            ACTION_STOP -> controller.stop()
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (mgr.getNotificationChannel(CHANNEL_PLAYBACK) == null) {
                val ch = NotificationChannel(
                    CHANNEL_PLAYBACK,
                    "প্লেব্যাক কন্ট্রোল",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "লাইব্রেরি অডিও প্লেলিস্টের ব্যাকগ্রাউন্ড নিয়ন্ত্রণ"
                    setShowBadge(false)
                }
                mgr.createNotificationChannel(ch)
            }
        }
    }

    fun showOrUpdate(context: Context, state: PlaybackState) {
        if (state.activeKey == null || state.activeKey.startsWith("edit:")) {
            cancel(context)
            return
        }
        ensureChannel(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPi = PendingIntent.getActivity(
            context,
            400,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        fun actionPi(action: String, reqCode: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                reqCode,
                Intent(context, PlaybackActionReceiver::class.java).apply { this.action = action },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        val subText = if (state.queueSize > 1) {
            "প্লেলিস্ট ${state.queueIndex + 1}/${state.queueSize}"
        } else {
            if (state.isPlaying) "প্লে হচ্ছে..." else "বিরতিতে আছে"
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_PLAYBACK)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(state.title.ifBlank { "সাউন্ডক্যাপ অডিও" })
            .setContentText(subText)
            .setContentIntent(openPi)
            .setOngoing(state.isPlaying)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (state.queueSize > 1) {
            builder.addAction(
                android.R.drawable.ic_media_previous,
                "পূর্ববর্তী",
                actionPi(ACTION_PREV, 401),
            )
        }
        builder.addAction(
            if (state.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (state.isPlaying) "বিরতি" else "প্লে",
            actionPi(ACTION_TOGGLE, 402),
        )
        if (state.queueSize > 1) {
            builder.addAction(
                android.R.drawable.ic_media_next,
                "পরবর্তী",
                actionPi(ACTION_NEXT, 403),
            )
        }
        builder.addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            "বন্ধ",
            actionPi(ACTION_STOP, 404),
        )

        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { mgr.notify(NOTIFICATION_ID, builder.build()) }
    }

    fun cancel(context: Context) {
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { mgr.cancel(NOTIFICATION_ID) }
    }
}

class PlaybackActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        PlaybackNotificationHelper.dispatchAction(intent?.action)
    }
}
