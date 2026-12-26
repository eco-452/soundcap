package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.audio.AudioCaptureService
import com.example.audio.RecordingPhase

class SoundCapWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { id ->
            updateWidget(context, appWidgetManager, id)
        }
    }

    companion object {
        const val ACTION_QUICK_VOICE = "com.example.ACTION_QUICK_VOICE"
        const val ACTION_QUICK_RECORD = "com.example.ACTION_QUICK_RECORD"
        const val ACTION_OPEN_LIBRARY = "com.example.ACTION_OPEN_LIBRARY"

        fun refreshAllWidgets(context: Context) {
            runCatching {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, SoundCapWidget::class.java))
                ids.forEach { updateWidget(context, mgr, it) }
            }
        }

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            widgetId: Int,
        ) {
            val snap = AudioCaptureService.snapshot.value
            val isRecording = snap.phase == RecordingPhase.RECORDING || snap.phase == RecordingPhase.PAUSED

            val views = RemoteViews(context.packageName, R.layout.widget_soundcap)
            views.setTextViewText(
                R.id.widget_status,
                when (snap.phase) {
                    RecordingPhase.RECORDING -> "রেকর্ডিং চলছে..."
                    RecordingPhase.PAUSED -> "বিরতিতে আছে"
                    RecordingPhase.ENCODING -> "MP3 সেভ হচ্ছে..."
                    else -> "রেকর্ডের জন্য প্রস্তুত"
                },
            )
            views.setTextViewText(
                R.id.widget_btn_record,
                if (isRecording) "■ থামান" else "● রেকর্ড",
            )

            // Record / Stop action
            val recordPi = if (isRecording) {
                val stopIntent = Intent(context, AudioCaptureService::class.java).apply {
                    action = AudioCaptureService.ACTION_STOP
                }
                PendingIntent.getService(
                    context,
                    301,
                    stopIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            } else {
                val startIntent = Intent(context, MainActivity::class.java).apply {
                    action = ACTION_QUICK_RECORD
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                PendingIntent.getActivity(
                    context,
                    302,
                    startIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
            views.setOnClickPendingIntent(R.id.widget_btn_record, recordPi)

            // Quick My Voice button
            val voiceIntent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_QUICK_VOICE
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val voicePi = PendingIntent.getActivity(
                context,
                303,
                voiceIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_btn_voice, voicePi)

            // Root tap opens app normally
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openPi = PendingIntent.getActivity(
                context,
                304,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_title, openPi)

            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
