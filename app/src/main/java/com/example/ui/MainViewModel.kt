package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SoundCapApp
import com.example.audio.AudioCaptureService
import com.example.audio.CaptureSnapshot
import com.example.audio.CaptureSource
import com.example.audio.ConversionState
import com.example.audio.PlaybackState
import com.example.data.local.RecordingEntity
import com.example.data.preferences.AudioSettings
import com.example.data.preferences.ThemePreference
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PickedLocalFile(
    val uri: Uri,
    val displayName: String,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as SoundCapApp).container
    private val repository = container.repository
    private val settingsStore = container.settingsStore
    val playerController = container.playerController
    private val converter = container.localFileConverter

    val settings: StateFlow<AudioSettings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AudioSettings(),
    )

    val captureSnapshot: StateFlow<CaptureSnapshot> = AudioCaptureService.snapshot
    val playbackState: StateFlow<PlaybackState> = playerController.state
    val conversionState: StateFlow<ConversionState> = converter.state

    private val _selectedSource = MutableStateFlow(CaptureSource.INTERNAL)
    val selectedSource: StateFlow<CaptureSource> = _selectedSource.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _filterSource = MutableStateFlow<String?>(null)
    val filterSource: StateFlow<String?> = _filterSource.asStateFlow()

    private val _pickedLocalFile = MutableStateFlow<PickedLocalFile?>(null)
    val pickedLocalFile: StateFlow<PickedLocalFile?> = _pickedLocalFile.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents = _toastEvents.asSharedFlow()

    val recordings: StateFlow<List<RecordingEntity>> = repository.recordings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val filteredRecordings: StateFlow<List<RecordingEntity>> = combine(
        repository.recordings,
        _searchQuery,
        _filterSource,
    ) { list, query, srcFilter ->
        list.filter { rec ->
            val matchesQuery = query.isBlank() ||
                rec.title.contains(query, ignoreCase = true) ||
                rec.fileName.contains(query, ignoreCase = true)
            val matchesSrc = srcFilter == null || rec.sourceType == srcFilter
            matchesQuery && matchesSrc
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val totalStorageBytes: StateFlow<Long> = repository.totalStorageBytes.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0L,
    )

    private var pendingExportRecording: RecordingEntity? = null

    init {
        viewModelScope.launch {
            settingsStore.settingsFlow.collect { s ->
                AudioCaptureService.updateLiveFx(s.toLiveFxParams())
                if (_selectedSource.value == CaptureSource.INTERNAL && s.defaultSource != CaptureSource.INTERNAL) {
                    _selectedSource.value = s.defaultSource
                }
            }
        }
    }

    fun selectSource(source: CaptureSource) {
        _selectedSource.value = source
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateFilterSource(sourceType: String?) {
        _filterSource.value = if (_filterSource.value == sourceType) null else sourceType
    }

    fun startCaptureService(
        source: CaptureSource,
        resultCode: Int = 0,
        projectionData: Intent? = null,
        titlePrefix: String = "SoundCap",
    ) {
        playerController.stop()
        val s = settings.value
        val app = getApplication<Application>()
        AudioCaptureService.updateLiveFx(s.toLiveFxParams())
        val intent = Intent(app, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_START
            putExtra(AudioCaptureService.EXTRA_SOURCE, source.id)
            putExtra(AudioCaptureService.EXTRA_BITRATE, s.bitrateKbps)
            putExtra(AudioCaptureService.EXTRA_SAMPLE_RATE, s.sampleRateHz)
            putExtra(AudioCaptureService.EXTRA_CHANNELS, s.channels)
            putExtra(AudioCaptureService.EXTRA_AUTO_EXPORT, s.autoExportToMusic)
            putExtra(AudioCaptureService.EXTRA_SKIP_SILENCE, s.skipSilence)
            putExtra(AudioCaptureService.EXTRA_BLOCK_SYSTEM_SOUNDS, s.blockSystemSounds)
            putExtra(AudioCaptureService.EXTRA_TITLE_PREFIX, titlePrefix)
            putExtra(AudioCaptureService.EXTRA_RESULT_CODE, resultCode)
            if (projectionData != null) {
                putExtra(AudioCaptureService.EXTRA_PROJECTION_DATA, projectionData)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            app.startForegroundService(intent)
        } else {
            app.startService(intent)
        }
    }

    fun pauseCapture() = AudioCaptureService.sendAction(getApplication(), AudioCaptureService.ACTION_PAUSE)
    fun resumeCapture() = AudioCaptureService.sendAction(getApplication(), AudioCaptureService.ACTION_RESUME)
    fun stopCapture() = AudioCaptureService.sendAction(getApplication(), AudioCaptureService.ACTION_STOP)
    fun dismissCaptureMessage() = AudioCaptureService.clearTransientMessages()

    fun onLocalFilePicked(uri: Uri) {
        val name = converter.resolveDisplayName(uri)
        _pickedLocalFile.value = PickedLocalFile(uri = uri, displayName = name)
    }

    fun clearPickedLocalFile() {
        val activeKey = playbackState.value.activeKey
        if (activeKey?.startsWith("local:") == true) {
            playerController.stop()
        }
        _pickedLocalFile.value = null
    }

    fun togglePlayPickedLocal() {
        val picked = _pickedLocalFile.value ?: return
        playerController.clearPreviewEdits()
        playerController.toggleUri("local:${picked.uri}", picked.uri, picked.displayName)
    }

    fun convertPickedLocalToMp3() {
        val picked = _pickedLocalFile.value ?: return
        if (conversionState.value.isConverting) return
        val s = settings.value
        viewModelScope.launch {
            val res = converter.convertUriToMp3(
                uri = picked.uri,
                bitrateKbps = s.bitrateKbps,
                autoExport = s.autoExportToMusic,
            )
            res.onSuccess {
                _toastEvents.tryEmit("MP3 সফলভাবে তৈরি হয়েছে: ${it.title}")
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "কনভার্ট ব্যর্থ হয়েছে")
            }
        }
    }

    fun clearConversionStatus() = converter.clearStatus()

    fun togglePlayRecording(recording: RecordingEntity) {
        playerController.clearPreviewEdits()
        playerController.toggleFile("rec:${recording.id}", recording.filePath, recording.title)
    }

    fun seekPlayback(positionMs: Int) = playerController.seekTo(positionMs)
    fun cyclePlaybackSpeed() = playerController.cycleSpeed()
    fun stopPlayback() = playerController.stop()

    fun renameRecording(recording: RecordingEntity, newTitle: String) {
        viewModelScope.launch {
            repository.renameRecording(recording, newTitle)
            _toastEvents.tryEmit("নাম পরিবর্তন করা হয়েছে")
        }
    }

    fun deleteRecording(recording: RecordingEntity) {
        if (playbackState.value.activeKey == "rec:${recording.id}") {
            playerController.stop()
        }
        viewModelScope.launch {
            repository.deleteRecording(recording)
            _toastEvents.tryEmit("ফাইলটি মুছে ফেলা হয়েছে")
        }
    }

    fun downloadToMusic(recording: RecordingEntity) {
        viewModelScope.launch {
            val result = repository.exportToPublicMusic(recording)
            if (result.success) {
                _toastEvents.tryEmit("ডাউনলোড সম্পন্ন: ${result.displayLocationBn}")
            } else {
                _toastEvents.tryEmit(result.errorBn ?: "ডাউনলোড ব্যর্থ হয়েছে")
            }
        }
    }

    fun prepareCustomExport(recording: RecordingEntity) {
        pendingExportRecording = recording
    }

    fun completeCustomExport(targetUri: Uri) {
        val rec = pendingExportRecording ?: return
        pendingExportRecording = null
        viewModelScope.launch {
            val result = repository.exportToCustomUri(rec, targetUri)
            _toastEvents.tryEmit(
                if (result.success) result.displayLocationBn else (result.errorBn ?: "সেভ ব্যর্থ হয়েছে"),
            )
        }
    }

    fun shareRecording(recording: RecordingEntity) {
        runCatching { repository.shareRecording(recording) }
            .onFailure { _toastEvents.tryEmit("শেয়ার করা যায়নি") }
    }

    // Settings updates
    fun setBitrate(kbps: Int) = viewModelScope.launch { settingsStore.setBitrate(kbps) }
    fun setSampleRate(hz: Int) = viewModelScope.launch { settingsStore.setSampleRate(hz) }
    fun setChannels(ch: Int) = viewModelScope.launch { settingsStore.setChannels(ch) }
    fun setDefaultSource(source: CaptureSource) = viewModelScope.launch {
        settingsStore.setDefaultSource(source)
        _selectedSource.value = source
    }
    fun setTheme(theme: ThemePreference) = viewModelScope.launch { settingsStore.setTheme(theme) }
    fun setAutoExport(enabled: Boolean) = viewModelScope.launch { settingsStore.setAutoExport(enabled) }
    fun setSkipSilence(enabled: Boolean) = viewModelScope.launch { settingsStore.setSkipSilence(enabled) }
    fun setBlockSystemSounds(enabled: Boolean) = viewModelScope.launch { settingsStore.setBlockSystemSounds(enabled) }
    fun setNoiseCancelEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setNoiseCancelEnabled(enabled) }
    fun setNoiseCancelStrength(value: Float) = viewModelScope.launch { settingsStore.setNoiseCancelStrength(value) }
    fun setEchoEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setEchoEnabled(enabled) }
    fun setEchoMix(value: Float) = viewModelScope.launch { settingsStore.setEchoMix(value) }
    fun setEchoDelayMs(ms: Int) = viewModelScope.launch { settingsStore.setEchoDelayMs(ms) }
    fun setReverbEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setReverbEnabled(enabled) }
    fun setReverbMix(value: Float) = viewModelScope.launch { settingsStore.setReverbMix(value) }
    fun setReverbRoomSize(value: Float) = viewModelScope.launch { settingsStore.setReverbRoomSize(value) }
    fun setVoiceBoost(value: Float) = viewModelScope.launch { settingsStore.setVoiceBoost(value) }
    fun applyPreset(preset: com.example.audio.StudioEffectPreset) = viewModelScope.launch {
        settingsStore.applyPreset(preset)
    }
}
