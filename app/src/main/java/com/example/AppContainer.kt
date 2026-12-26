package com.example

import android.content.Context
import com.example.audio.AudioPlayerController
import com.example.audio.LocalFileConverter
import com.example.audio.Mp3Exporter
import com.example.data.local.AppDatabase
import com.example.data.preferences.SettingsDataStore
import com.example.data.repository.RecordingRepository

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.getInstance(appContext) }
    val exporter: Mp3Exporter by lazy { Mp3Exporter(appContext) }
    val repository: RecordingRepository by lazy {
        RecordingRepository(database.recordingDao(), exporter)
    }
    val settingsStore: SettingsDataStore by lazy { SettingsDataStore(appContext) }
    val playerController: AudioPlayerController by lazy { AudioPlayerController(appContext) }
    val localFileConverter: LocalFileConverter by lazy {
        LocalFileConverter(appContext, repository, exporter)
    }
    val editorEngine: com.example.audio.AudioEditorEngine by lazy {
        com.example.audio.AudioEditorEngine(repository, exporter)
    }
    val toolsEngine: com.example.audio.AudioToolsEngine by lazy {
        com.example.audio.AudioToolsEngine(repository, exporter)
    }
    val formatConverter: com.example.audio.AudioFormatConverter by lazy {
        com.example.audio.AudioFormatConverter(appContext)
    }
    val transcriber: com.example.audio.AudioTranscriber by lazy {
        com.example.audio.AudioTranscriber()
    }
    val voiceoverEngine: com.example.audio.AiVoiceoverEngine by lazy {
        com.example.audio.AiVoiceoverEngine(appContext)
    }
}
