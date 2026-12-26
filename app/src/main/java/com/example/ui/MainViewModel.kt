package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SoundCapApp
import com.example.audio.AudioCaptureService
import com.example.audio.AudioMarker
import com.example.audio.AudioMarkerCodec
import com.example.audio.CaptureSnapshot
import com.example.audio.CaptureSource
import com.example.audio.ConversionState
import com.example.audio.ExportAudioFormat
import com.example.audio.Id3TagWriter
import com.example.audio.PlaybackState
import com.example.audio.PlaylistItem
import com.example.audio.RingtoneHelper
import com.example.audio.SubtitleExportFormat
import com.example.audio.SubtitleExporter
import com.example.audio.SystemToneType
import com.example.audio.TranscriptLanguage
import com.example.data.local.RecordingEntity
import com.example.data.preferences.AudioSettings
import com.example.data.preferences.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class PickedLocalFile(
    val uri: Uri,
    val displayName: String,
)

data class TranscriptDialogState(
    val targetRecording: RecordingEntity? = null,
    val isLoading: Boolean = false,
    val text: String = "",
    val summaryText: String = "",
    val isSummarizing: Boolean = false,
    val isGeneratingChapters: Boolean = false,
    val chapterCountCreated: Int = 0,
    val errorBn: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as SoundCapApp).container
    private val repository = container.repository
    private val settingsStore = container.settingsStore
    val playerController = container.playerController
    private val converter = container.localFileConverter
    private val toolsEngine = container.toolsEngine
    private val formatConverter = container.formatConverter
    private val transcriber = container.transcriber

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

    private val _sleepTimerMinutes = MutableStateFlow(0)
    val sleepTimerMinutes: StateFlow<Int> = _sleepTimerMinutes.asStateFlow()

    private val _isMergeMode = MutableStateFlow(false)
    val isMergeMode: StateFlow<Boolean> = _isMergeMode.asStateFlow()

    private val _selectedForMergeIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedForMergeIds: StateFlow<Set<Long>> = _selectedForMergeIds.asStateFlow()

    private val _toolBusyMessage = MutableStateFlow<String?>(null)
    val toolBusyMessage: StateFlow<String?> = _toolBusyMessage.asStateFlow()

    private val _toolProgress = MutableStateFlow(0f)
    val toolProgress: StateFlow<Float> = _toolProgress.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _filterSource = MutableStateFlow<String?>(null)
    val filterSource: StateFlow<String?> = _filterSource.asStateFlow()

    private val _filterFolder = MutableStateFlow<String?>(null)
    val filterFolder: StateFlow<String?> = _filterFolder.asStateFlow()

    private val _transcriptState = MutableStateFlow(TranscriptDialogState())
    val transcriptState: StateFlow<TranscriptDialogState> = _transcriptState.asStateFlow()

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
        _filterFolder,
    ) { list, query, srcFilter, folderFilter ->
        list.filter { rec ->
            val matchesQuery = query.isBlank() ||
                rec.title.contains(query, ignoreCase = true) ||
                rec.fileName.contains(query, ignoreCase = true) ||
                rec.folderName.contains(query, ignoreCase = true)
            val matchesSrc = srcFilter == null || rec.sourceType == srcFilter
            val matchesFolder = folderFilter == null || rec.folderName.equals(folderFilter, ignoreCase = true)
            matchesQuery && matchesSrc && matchesFolder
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

    fun setSleepTimerMinutes(minutes: Int) {
        val clamped = minutes.coerceAtLeast(0)
        _sleepTimerMinutes.value = clamped
        AudioCaptureService.setAutoStopDuration(clamped * 60_000L)
        if (clamped > 0) {
            _toastEvents.tryEmit("অটো-স্টপ টাইমার: $clamped মিনিট সেট হয়েছে")
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateFilterSource(sourceType: String?) {
        _filterSource.value = if (_filterSource.value == sourceType) null else sourceType
    }

    fun updateFilterFolder(folder: String?) {
        _filterFolder.value = if (_filterFolder.value == folder) null else folder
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
            putExtra(AudioCaptureService.EXTRA_VOX_ENABLED, s.voxEnabled)
            putExtra(AudioCaptureService.EXTRA_VOX_THRESHOLD_DB, s.voxThresholdDb)
            putExtra(AudioCaptureService.EXTRA_TITLE_PREFIX, titlePrefix)
            putExtra(AudioCaptureService.EXTRA_AUTO_STOP_MS, _sleepTimerMinutes.value * 60_000L)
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

    fun addLiveMarker(label: String = "") {
        val app = getApplication<Application>()
        val intent = Intent(app, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_ADD_MARKER
            if (label.isNotBlank()) putExtra(AudioCaptureService.EXTRA_MARKER_LABEL, label)
        }
        app.startService(intent)
        _toastEvents.tryEmit("মার্কার যোগ করা হয়েছে")
    }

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
        val queue = filteredRecordings.value.ifEmpty { listOf(recording) }
        val startIndex = queue.indexOfFirst { it.id == recording.id }.coerceAtLeast(0)
        val items = queue.map { rec ->
            PlaylistItem(
                key = "rec:${rec.id}",
                filePath = rec.filePath,
                title = rec.title,
                subtitle = rec.folderName,
            )
        }
        playerController.playQueue(items, startIndex)
    }

    fun playNext() = playerController.playNext()
    fun playPrevious() = playerController.playPrevious()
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

    // --- Merge & Split Tools ---
    fun toggleMergeMode() {
        val next = !_isMergeMode.value
        _isMergeMode.value = next
        if (!next) _selectedForMergeIds.value = emptySet()
    }

    fun toggleMergeSelection(recordingId: Long) {
        val cur = _selectedForMergeIds.value.toMutableSet()
        if (!cur.add(recordingId)) cur.remove(recordingId)
        _selectedForMergeIds.value = cur
    }

    fun mergeSelectedRecordings(customTitle: String) {
        val ids = _selectedForMergeIds.value
        val items = recordings.value.filter { it.id in ids }
        if (items.size < 2) {
            _toastEvents.tryEmit("মার্জ করতে অন্তত ২টি অডিও নির্বাচন করুন")
            return
        }
        val title = customTitle.trim().ifBlank { "Merged_${System.currentTimeMillis() % 10000}" }
        val s = settings.value
        playerController.stop()
        _toolBusyMessage.value = "${items.size}টি অডিও মার্জ হচ্ছে..."
        _toolProgress.value = 0.05f
        viewModelScope.launch {
            val res = toolsEngine.mergeRecordings(
                items = items,
                outputTitle = title,
                bitrateKbps = s.bitrateKbps,
                autoExport = s.autoExportToMusic,
                onProgress = { _toolProgress.value = it },
            )
            _toolBusyMessage.value = null
            _toolProgress.value = 0f
            res.onSuccess { merged ->
                _isMergeMode.value = false
                _selectedForMergeIds.value = emptySet()
                _toastEvents.tryEmit("সফলভাবে মার্জ হয়েছে: ${merged.title}")
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "মার্জ করা যায়নি")
            }
        }
    }

    fun splitRecordingEqualParts(recording: RecordingEntity, parts: Int) {
        if (parts < 2 || recording.durationMs < parts * 400L) {
            _toastEvents.tryEmit("অডিওটি $parts ভাগে ভাগ করার জন্য যথেষ্ট বড় নয়")
            return
        }
        val step = recording.durationMs / parts
        val splitPoints = (1 until parts).map { it * step }
        val s = settings.value
        playerController.stop()
        _toolBusyMessage.value = "$parts ভাগে ভাগ করা হচ্ছে..."
        _toolProgress.value = 0.05f
        viewModelScope.launch {
            val res = toolsEngine.splitRecording(
                recording = recording,
                splitPointsMs = splitPoints,
                bitrateKbps = s.bitrateKbps,
                autoExport = s.autoExportToMusic,
                onProgress = { _toolProgress.value = it },
            )
            _toolBusyMessage.value = null
            _toolProgress.value = 0f
            res.onSuccess { created ->
                _toastEvents.tryEmit("${created.size}টি নতুন MP3 অংশ তৈরি হয়েছে!")
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "স্প্লিট করা যায়নি")
            }
        }
    }

    // --- ID3 Tag & Cover Art Editor ---
    fun saveId3Tags(
        recording: RecordingEntity,
        title: String,
        artist: String,
        album: String,
        year: String,
        coverArtUri: Uri?,
    ) {
        val app = getApplication<Application>()
        _toolBusyMessage.value = "ID3 ট্যাগ ও কভার আর্ট সেভ হচ্ছে..."
        _toolProgress.value = 0.5f
        viewModelScope.launch {
            val coverBytes = if (coverArtUri != null) {
                Id3TagWriter.loadCoverArtJpeg(app, coverArtUri)
            } else null

            val coverPath = if (coverBytes != null) {
                withContext(Dispatchers.IO) {
                    val dir = File(app.filesDir, "covers").apply { mkdirs() }
                    val file = File(dir, "cover_${recording.id}.jpg")
                    file.writeBytes(coverBytes)
                    file.absolutePath
                }
            } else recording.coverArtPath

            val res = repository.updateMetadata(
                recording = recording,
                title = title,
                artist = artist,
                album = album,
                year = year,
                coverArtBytes = coverBytes,
                coverArtPath = coverPath,
            )
            _toolBusyMessage.value = null
            _toolProgress.value = 0f
            res.onSuccess {
                _toastEvents.tryEmit("ট্যাগ ও কভার আর্ট MP3 ফাইলে সেভ হয়েছে!")
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "ট্যাগ সেভ ব্যর্থ হয়েছে")
            }
        }
    }

    // --- Ringtone / Alarm / Notification ---
    fun setAsSystemTone(recording: RecordingEntity, toneType: SystemToneType) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val res = RingtoneHelper.setAsSystemTone(
                context = app,
                mp3File = File(recording.filePath),
                title = recording.title,
                toneType = toneType,
            )
            res.onSuccess { msg ->
                _toastEvents.tryEmit(msg)
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "সেট করা যায়নি")
            }
        }
    }

    // --- Folders, Markers, Format Converter & AI Transcription ---
    fun setRecordingFolder(recording: RecordingEntity, folderName: String) {
        viewModelScope.launch {
            repository.updateFolder(recording, folderName)
            _toastEvents.tryEmit(
                if (folderName.isBlank()) "ফোল্ডার সরানো হয়েছে"
                else "“$folderName” ফোল্ডারে রাখা হয়েছে",
            )
        }
    }

    fun addMarker(recording: RecordingEntity, timestampMs: Long, label: String) {
        val current = AudioMarkerCodec.decode(recording.markersJson)
        val cleanLabel = label.trim().ifBlank { "মার্কার ${current.size + 1}" }
        val updated = (current + AudioMarker(timestampMs.coerceAtLeast(0L), cleanLabel))
            .sortedBy { it.timestampMs }
        viewModelScope.launch {
            repository.updateMarkers(recording, updated)
            _toastEvents.tryEmit("মার্কার যোগ হয়েছে")
        }
    }

    fun deleteMarker(recording: RecordingEntity, index: Int) {
        val current = AudioMarkerCodec.decode(recording.markersJson).toMutableList()
        if (index !in current.indices) return
        current.removeAt(index)
        viewModelScope.launch {
            repository.updateMarkers(recording, current)
        }
    }

    fun splitByMarkers(recording: RecordingEntity) {
        val points = AudioMarkerCodec.decode(recording.markersJson)
            .map { it.timestampMs }
            .filter { it in 300L..(recording.durationMs - 300L) }
            .distinct()
            .sorted()
        if (points.isEmpty()) {
            _toastEvents.tryEmit("স্প্লিট করতে অন্তত ১টি মাঝামাঝি মার্কার যোগ করুন")
            return
        }
        val s = settings.value
        playerController.stop()
        _toolBusyMessage.value = "মার্কার অনুযায়ী ভাগ হচ্ছে..."
        _toolProgress.value = 0.05f
        viewModelScope.launch {
            val res = toolsEngine.splitRecording(
                recording = recording,
                splitPointsMs = points,
                bitrateKbps = s.bitrateKbps,
                autoExport = s.autoExportToMusic,
                onProgress = { _toolProgress.value = it },
            )
            _toolBusyMessage.value = null
            _toolProgress.value = 0f
            res.onSuccess { parts ->
                _toastEvents.tryEmit("মার্কার অনুযায়ী ${parts.size}টি MP3 তৈরি হয়েছে!")
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "স্প্লিট করা যায়নি")
            }
        }
    }

    fun convertFormat(recording: RecordingEntity, format: ExportAudioFormat) {
        _toolBusyMessage.value = "${format.labelBn}-এ কনভার্ট হচ্ছে..."
        _toolProgress.value = 0.05f
        viewModelScope.launch {
            val res = formatConverter.convertAndExport(
                sourceFile = File(recording.filePath),
                title = recording.title,
                targetFormat = format,
                onProgress = { _toolProgress.value = it },
            )
            _toolBusyMessage.value = null
            _toolProgress.value = 0f
            res.onSuccess { msg ->
                _toastEvents.tryEmit(msg)
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "কনভার্ট ব্যর্থ হয়েছে")
            }
        }
    }

    fun openTranscriptDialog(recording: RecordingEntity) {
        _transcriptState.value = TranscriptDialogState(
            targetRecording = recording,
            isLoading = false,
            text = recording.transcript,
            errorBn = null,
        )
    }

    fun transcribeRecording(recording: RecordingEntity, language: TranscriptLanguage) {
        _transcriptState.value = TranscriptDialogState(
            targetRecording = recording,
            isLoading = true,
            text = "",
            errorBn = null,
        )
        viewModelScope.launch {
            val res = transcriber.transcribeMp3(
                mp3File = File(recording.filePath),
                language = language,
                onPartialText = { partial ->
                    _transcriptState.value = _transcriptState.value.copy(text = partial)
                },
            )
            res.onSuccess { finalText ->
                repository.updateTranscript(recording, finalText)
                _transcriptState.value = _transcriptState.value.copy(
                    isLoading = false,
                    text = finalText,
                    errorBn = null,
                )
                _toastEvents.tryEmit("ট্রান্সক্রিপশন সম্পন্ন ও সেভ হয়েছে!")
            }.onFailure { err ->
                _transcriptState.value = _transcriptState.value.copy(
                    isLoading = false,
                    errorBn = err.localizedMessage ?: "ট্রান্সক্রিপশন সম্পন্ন করা যায়নি।",
                )
            }
        }
    }

    fun clearTranscriptState() {
        _transcriptState.value = TranscriptDialogState()
    }

    fun summarizeRecording(recording: RecordingEntity, language: TranscriptLanguage) {
        _transcriptState.value = _transcriptState.value.copy(
            isSummarizing = true,
            errorBn = null,
        )
        viewModelScope.launch {
            val res = transcriber.summarizeAudio(
                mp3File = File(recording.filePath),
                language = language,
            )
            res.onSuccess { summary ->
                _transcriptState.value = _transcriptState.value.copy(
                    isSummarizing = false,
                    summaryText = summary,
                )
                _toastEvents.tryEmit("AI সারাংশ তৈরি হয়েছে!")
            }.onFailure { err ->
                _transcriptState.value = _transcriptState.value.copy(
                    isSummarizing = false,
                    errorBn = err.localizedMessage ?: "সারাংশ তৈরি করা যায়নি।",
                )
            }
        }
    }

    fun generateSmartChapters(recording: RecordingEntity, language: TranscriptLanguage) {
        _transcriptState.value = _transcriptState.value.copy(
            isGeneratingChapters = true,
            errorBn = null,
        )
        viewModelScope.launch {
            val res = transcriber.generateSmartChapters(
                mp3File = File(recording.filePath),
                durationMs = recording.durationMs,
                language = language,
            )
            res.onSuccess { markers ->
                repository.updateMarkers(recording, markers)
                _transcriptState.value = _transcriptState.value.copy(
                    isGeneratingChapters = false,
                    chapterCountCreated = markers.size,
                )
                _toastEvents.tryEmit("${markers.size}টি অটো-চ্যাপ্টার মার্কার সেভ হয়েছে!")
            }.onFailure { err ->
                _transcriptState.value = _transcriptState.value.copy(
                    isGeneratingChapters = false,
                    errorBn = err.localizedMessage ?: "অটো-চ্যাপ্টার তৈরি করা যায়নি।",
                )
            }
        }
    }

    fun buildSubtitleExport(
        recording: RecordingEntity,
        format: SubtitleExportFormat,
        transcript: String,
        summary: String,
    ): Pair<String, String> {
        val markers = AudioMarkerCodec.decode(recording.markersJson)
        val safeBase = recording.title
            .trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .take(36)
            .ifBlank { "SoundCap" }
        val fileName = "$safeBase.${format.extension}"
        val content = when (format) {
            SubtitleExportFormat.SRT -> {
                val cues = SubtitleExporter.buildCues(transcript, markers, recording.durationMs)
                SubtitleExporter.formatSrt(cues)
            }
            SubtitleExportFormat.VTT -> {
                val cues = SubtitleExporter.buildCues(transcript, markers, recording.durationMs)
                SubtitleExporter.formatVtt(cues)
            }
            SubtitleExportFormat.TXT -> {
                SubtitleExporter.formatNotesTxt(
                    title = recording.title,
                    durationMs = recording.durationMs,
                    markers = markers,
                    transcript = transcript,
                    summary = summary,
                )
            }
        }
        return fileName to content
    }

    fun notifyCopiedTranscript() {
        _toastEvents.tryEmit("টেক্সট কপি করা হয়েছে")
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
    fun setVoxEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setVoxEnabled(enabled) }
    fun setVoxThresholdDb(db: Float) = viewModelScope.launch { settingsStore.setVoxThresholdDb(db) }
    fun applyPreset(preset: com.example.audio.StudioEffectPreset) = viewModelScope.launch {
        settingsStore.applyPreset(preset)
    }
}
