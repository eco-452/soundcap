package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SoundCapApp
import com.example.audio.AnalyzedAudio
import com.example.audio.AudioMarker
import com.example.audio.AudioMarkerCodec
import com.example.audio.EditorFxOptions
import com.example.audio.EqPreset
import com.example.audio.PlaybackState
import com.example.audio.TimeRangeMs
import com.example.audio.VoiceChangerPreset
import com.example.data.local.RecordingEntity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

data class EditSnapshot(
    val trimStartMs: Long,
    val trimEndMs: Long,
    val cutRegions: List<TimeRangeMs>,
)

data class EditorUiState(
    val recording: RecordingEntity? = null,
    val isLoading: Boolean = false,
    val loadProgress: Float = 0f,
    val errorBn: String? = null,
    val analyzed: AnalyzedAudio? = null,

    // Trim keep window
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,

    // Active micro-selection range the user can mark to cut or keep
    val selectionStartMs: Long? = null,
    val selectionEndMs: Long? = null,

    // All marked cut regions (shaded coral-red on waveform)
    val cutRegions: List<TimeRangeMs> = emptyList(),

    // Zoom factor (1x = fit entire file, up to 32x for micro-editing)
    val zoomLevel: Float = 1f,

    // Smart DSP auto-detection controls
    val silenceThresholdDb: Float = -34f,
    val musicRemovalSensitivity: Float = 0.55f,
    val lastDetectionSummaryBn: String? = null,

    // Undo / Redo history
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,

    // Saving state
    val isSaving: Boolean = false,
    val saveProgress: Float = 0f,
    val savedRecording: RecordingEntity? = null,

    // Normalize, Fade, 5-Band EQ, Speed/Pitch DSP options
    val fxOptions: EditorFxOptions = EditorFxOptions(),
    val eqPresetId: String = EqPreset.FLAT.id,
    val activeVoiceChangerId: String = VoiceChangerPreset.NONE.id,
    val markers: List<AudioMarker> = emptyList(),
    val isSplitting: Boolean = false,
) {
    val durationMs: Long get() = analyzed?.durationMs ?: recording?.durationMs ?: 0L

    val totalRemovedMs: Long
        get() {
            val total = durationMs
            if (total <= 0L) return 0L
            val all = buildList {
                if (trimStartMs > 0L) add(TimeRangeMs(0L, trimStartMs))
                addAll(cutRegions)
                if (trimEndMs in 1 until total) add(TimeRangeMs(trimEndMs, total))
            }.filter { it.endMs > it.startMs }.sortedBy { it.startMs }
            if (all.isEmpty()) return 0L
            var sum = 0L
            var curStart = all.first().startMs
            var curEnd = all.first().endMs
            for (i in 1 until all.size) {
                val r = all[i]
                if (r.startMs <= curEnd) {
                    curEnd = max(curEnd, r.endMs)
                } else {
                    sum += curEnd - curStart
                    curStart = r.startMs
                    curEnd = r.endMs
                }
            }
            sum += curEnd - curStart
            return sum.coerceIn(0L, total)
        }

    val remainingDurationMs: Long get() = (durationMs - totalRemovedMs).coerceAtLeast(0L)
    val hasEdits: Boolean get() = totalRemovedMs > 0L || fxOptions.hasAnyEffect
}

class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as SoundCapApp).container
    private val editorEngine = container.editorEngine
    private val toolsEngine = container.toolsEngine
    private val repository = container.repository
    private val playerController = container.playerController

    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    val playbackState: StateFlow<PlaybackState> = playerController.state

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    private val undoStack = ArrayDeque<EditSnapshot>()
    private val redoStack = ArrayDeque<EditSnapshot>()

    fun loadRecording(recordingId: Long) {
        if (_state.value.recording?.id == recordingId && _state.value.analyzed != null) return
        playerController.stop()
        undoStack.clear()
        redoStack.clear()

        _state.value = EditorUiState(isLoading = true, loadProgress = 0.05f)
        viewModelScope.launch {
            val rec = container.database.recordingDao().getById(recordingId)
            if (rec == null) {
                _state.value = EditorUiState(errorBn = "অডিও ফাইলটি খুঁজে পাওয়া যায়নি।")
                return@launch
            }
            _state.value = _state.value.copy(recording = rec)

            val result = editorEngine.analyzeAudio(rec.filePath) { prog ->
                _state.value = _state.value.copy(loadProgress = prog)
            }
            result.onSuccess { analyzed ->
                _state.value = _state.value.copy(
                    isLoading = false,
                    loadProgress = 1f,
                    analyzed = analyzed,
                    trimStartMs = 0L,
                    trimEndMs = analyzed.durationMs,
                    cutRegions = emptyList(),
                    markers = AudioMarkerCodec.decode(rec.markersJson),
                    zoomLevel = 1f,
                )
                syncPreviewEdits()
            }.onFailure { err ->
                _state.value = _state.value.copy(
                    isLoading = false,
                    errorBn = "অডিও বিশ্লেষণ ব্যর্থ: ${err.localizedMessage ?: "ত্রুটি"}",
                )
            }
        }
    }

    private fun pushUndo() {
        val cur = _state.value
        undoStack.addLast(EditSnapshot(cur.trimStartMs, cur.trimEndMs, cur.cutRegions))
        if (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
    }

    private fun updateHistoryFlags() {
        _state.value = _state.value.copy(
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
        )
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        val cur = _state.value
        redoStack.addLast(EditSnapshot(cur.trimStartMs, cur.trimEndMs, cur.cutRegions))
        _state.value = cur.copy(
            trimStartMs = prev.trimStartMs,
            trimEndMs = prev.trimEndMs,
            cutRegions = prev.cutRegions,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
            lastDetectionSummaryBn = null,
        )
        syncPreviewEdits()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        val cur = _state.value
        undoStack.addLast(EditSnapshot(cur.trimStartMs, cur.trimEndMs, cur.cutRegions))
        _state.value = cur.copy(
            trimStartMs = next.trimStartMs,
            trimEndMs = next.trimEndMs,
            cutRegions = next.cutRegions,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
        )
        syncPreviewEdits()
    }

    fun setZoom(zoom: Float) {
        _state.value = _state.value.copy(zoomLevel = zoom.coerceIn(1f, 32f))
    }

    fun zoomIn() = setZoom(_state.value.zoomLevel * 1.6f)
    fun zoomOut() = setZoom(_state.value.zoomLevel / 1.6f)
    fun resetZoom() = setZoom(1f)

    fun updateTrimRange(startMs: Long, endMs: Long) {
        val total = _state.value.durationMs
        if (total <= 0L) return
        val s = startMs.coerceIn(0L, (total - 100L).coerceAtLeast(0L))
        val e = endMs.coerceIn((s + 100L).coerceAtMost(total), total)
        _state.value = _state.value.copy(trimStartMs = s, trimEndMs = e)
        syncPreviewEdits()
    }

    fun commitTrimHistory() {
        pushUndo()
        updateHistoryFlags()
    }

    fun setSelection(startMs: Long, endMs: Long) {
        val total = _state.value.durationMs
        val a = min(startMs, endMs).coerceIn(0L, total)
        val b = max(startMs, endMs).coerceIn(0L, total)
        if (b - a >= 50L) {
            _state.value = _state.value.copy(selectionStartMs = a, selectionEndMs = b)
        }
    }

    fun clearSelection() {
        _state.value = _state.value.copy(selectionStartMs = null, selectionEndMs = null)
    }

    /**
     * Marks the active micro-selection (or creates a small slice around playhead) to be cut out.
     */
    fun cutSelectedRange() {
        val cur = _state.value
        val analyzed = cur.analyzed ?: return
        val start = cur.selectionStartMs ?: return
        val end = cur.selectionEndMs ?: return
        if (end - start < 40L) return

        pushUndo()
        val updated = analyzed.mergeRanges(cur.cutRegions + TimeRangeMs(start, end))
        _state.value = cur.copy(
            cutRegions = updated,
            selectionStartMs = null,
            selectionEndMs = null,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
            lastDetectionSummaryBn = "নির্বাচিত অংশটি কাটার জন্য চিহ্নিত হয়েছে",
        )
        syncPreviewEdits()
    }

    /**
     * Trims the entire file to keep ONLY the currently selected range.
     */
    fun keepOnlySelection() {
        val cur = _state.value
        val start = cur.selectionStartMs ?: return
        val end = cur.selectionEndMs ?: return
        if (end - start < 100L) return

        pushUndo()
        _state.value = cur.copy(
            trimStartMs = start,
            trimEndMs = end,
            cutRegions = emptyList(),
            selectionStartMs = null,
            selectionEndMs = null,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
            lastDetectionSummaryBn = "শুধু নির্বাচিত অংশটি রাখা হয়েছে",
        )
        syncPreviewEdits()
    }

    fun removeCutRegionAt(index: Int) {
        val cur = _state.value
        if (index !in cur.cutRegions.indices) return
        pushUndo()
        val updated = cur.cutRegions.toMutableList().apply { removeAt(index) }
        _state.value = cur.copy(
            cutRegions = updated,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
        )
        syncPreviewEdits()
    }

    fun clearAllCuts() {
        val cur = _state.value
        if (!cur.hasEdits && cur.cutRegions.isEmpty()) return
        pushUndo()
        _state.value = cur.copy(
            trimStartMs = 0L,
            trimEndMs = cur.durationMs,
            cutRegions = emptyList(),
            selectionStartMs = null,
            selectionEndMs = null,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
            lastDetectionSummaryBn = null,
        )
        syncPreviewEdits()
    }

    fun setSilenceThreshold(db: Float) {
        _state.value = _state.value.copy(silenceThresholdDb = db.coerceIn(-48f, -18f))
    }

    fun setMusicSensitivity(sens: Float) {
        _state.value = _state.value.copy(musicRemovalSensitivity = sens.coerceIn(0f, 1f))
    }

    /**
     * One-click silence removal across the entire file.
     */
    fun autoRemoveSilence() {
        val cur = _state.value
        val analyzed = cur.analyzed ?: return
        val detected = editorEngine.detectSilenceRegions(
            analyzed = analyzed,
            silenceThresholdDb = cur.silenceThresholdDb,
            minGapMs = 260L,
            keepPaddingMs = 55L,
        )
        if (detected.isEmpty()) {
            _events.tryEmit("উল্লেখযোগ্য কোনো ফাঁকা অংশ পাওয়া যায়নি। থ্রেশহোল্ড বাড়িয়ে দেখুন।")
            return
        }
        pushUndo()
        val merged = analyzed.mergeRanges(cur.cutRegions + detected)
        _state.value = cur.copy(
            cutRegions = merged,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
            lastDetectionSummaryBn = "${detected.size} টি ফাঁকা/নীরব অংশ চিহ্নিত করা হয়েছে",
        )
        syncPreviewEdits()
        _events.tryEmit("${detected.size} টি ফাঁকা অংশ কাটার জন্য সিলেক্ট হয়েছে!")
    }

    /**
     * One-click speech-only detection: removes silent gaps, non-speech pauses, AND
     * instrumental music-only gaps between vocals.
     */
    fun autoRemoveNonSpeechAndMusic() {
        val cur = _state.value
        val analyzed = cur.analyzed ?: return
        val detected = editorEngine.detectNonSpeechAndMusicGaps(
            analyzed = analyzed,
            sensitivity = cur.musicRemovalSensitivity,
            minGapMs = 320L,
            keepPaddingMs = 75L,
        )
        if (detected.isEmpty()) {
            _events.tryEmit("কথা-বিহীন বা মিউজিক গ্যাপ পাওয়া যায়নি। সংবেদনশীলতা বাড়ান।")
            return
        }
        pushUndo()
        val merged = analyzed.mergeRanges(cur.cutRegions + detected)
        _state.value = cur.copy(
            cutRegions = merged,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
            lastDetectionSummaryBn = "${detected.size} টি নীরব ও মিউজিক/কথা-বিহীন অংশ চিহ্নিত হয়েছে",
        )
        syncPreviewEdits()
        _events.tryEmit("${detected.size} টি নীরব ও মিউজিক অংশ বাদ দেওয়ার জন্য সিলেক্ট হয়েছে!")
    }

    fun togglePreviewPlayback() {
        val rec = _state.value.recording ?: return
        syncPreviewEdits()
        playerController.toggleFile("edit:${rec.id}", rec.filePath, rec.title)
    }

    fun seekTo(ms: Long) {
        val rec = _state.value.recording ?: return
        if (playbackState.value.activeKey != "edit:${rec.id}") {
            // Prepare preview at position without losing edits
            syncPreviewEdits()
        }
        playerController.seekTo(ms.toInt())
    }

    fun stopPlayback() {
        playerController.stop()
    }

    private fun syncPreviewEdits() {
        val cur = _state.value
        playerController.setPreviewEdits(
            trimStartMs = cur.trimStartMs,
            trimEndMs = cur.trimEndMs,
            cutRegions = cur.cutRegions,
        )
    }

    // --- Normalize, Fade-In/Out, 5-Band EQ, Speed/Pitch controls ---
    fun setNormalizeEnabled(enabled: Boolean) {
        val cur = _state.value
        _state.value = cur.copy(fxOptions = cur.fxOptions.copy(normalizeEnabled = enabled))
    }

    fun setFadeInMs(ms: Long) {
        val cur = _state.value
        _state.value = cur.copy(fxOptions = cur.fxOptions.copy(fadeInMs = ms.coerceIn(0L, 10_000L)))
    }

    fun setFadeOutMs(ms: Long) {
        val cur = _state.value
        _state.value = cur.copy(fxOptions = cur.fxOptions.copy(fadeOutMs = ms.coerceIn(0L, 10_000L)))
    }

    fun setEqBand(index: Int, db: Float) {
        val cur = _state.value
        val updated = cur.fxOptions.eqBandsDb.toMutableList()
        if (index in updated.indices) {
            updated[index] = db.coerceIn(-12f, 12f)
            _state.value = cur.copy(
                fxOptions = cur.fxOptions.copy(eqBandsDb = updated),
                eqPresetId = "custom",
            )
        }
    }

    fun applyEqPreset(preset: EqPreset) {
        val cur = _state.value
        _state.value = cur.copy(
            fxOptions = cur.fxOptions.copy(eqBandsDb = preset.bandsDb),
            eqPresetId = preset.id,
            activeVoiceChangerId = VoiceChangerPreset.NONE.id,
        )
    }

    fun applyVoiceChangerPreset(preset: VoiceChangerPreset) {
        val cur = _state.value
        _state.value = cur.copy(
            fxOptions = cur.fxOptions.copy(
                eqBandsDb = preset.eqBandsDb,
                pitchSemitones = preset.pitchSemitones,
                speedMultiplier = preset.speedMultiplier,
            ),
            activeVoiceChangerId = preset.id,
            eqPresetId = if (preset == VoiceChangerPreset.NONE) EqPreset.FLAT.id else "custom",
        )
    }

    fun setSpeedMultiplier(speed: Float) {
        val cur = _state.value
        _state.value = cur.copy(
            fxOptions = cur.fxOptions.copy(speedMultiplier = speed.coerceIn(0.5f, 2.0f)),
            activeVoiceChangerId = VoiceChangerPreset.NONE.id,
        )
    }

    fun setPitchSemitones(semitones: Float) {
        val cur = _state.value
        _state.value = cur.copy(
            fxOptions = cur.fxOptions.copy(pitchSemitones = semitones.coerceIn(-6f, 6f)),
            activeVoiceChangerId = VoiceChangerPreset.NONE.id,
        )
    }

    fun resetAudioFx() {
        val cur = _state.value
        _state.value = cur.copy(
            fxOptions = EditorFxOptions(),
            eqPresetId = EqPreset.FLAT.id,
            activeVoiceChangerId = VoiceChangerPreset.NONE.id,
        )
    }

    // --- Pro Dynamics Mastering & BGM Mixer ---
    fun setHighPass80Hz(enabled: Boolean) {
        val cur = _state.value
        _state.value = cur.copy(fxOptions = cur.fxOptions.copy(highPass80Hz = enabled))
    }

    fun setCompressorEnabled(enabled: Boolean) {
        val cur = _state.value
        _state.value = cur.copy(fxOptions = cur.fxOptions.copy(compressorEnabled = enabled))
    }

    fun setCompressorAmount(amount: Float) {
        val cur = _state.value
        _state.value = cur.copy(fxOptions = cur.fxOptions.copy(compressorAmount = amount.coerceIn(0.1f, 1.0f)))
    }

    fun setBroadcastLimiter(enabled: Boolean) {
        val cur = _state.value
        _state.value = cur.copy(fxOptions = cur.fxOptions.copy(broadcastLimiter = enabled))
    }

    fun applyBroadcastMasterPreset() {
        val cur = _state.value
        _state.value = cur.copy(
            fxOptions = cur.fxOptions.copy(
                normalizeEnabled = true,
                highPass80Hz = true,
                compressorEnabled = true,
                compressorAmount = 0.58f,
                broadcastLimiter = true,
                eqBandsDb = EqPreset.PODCAST_PRO.bandsDb,
            ),
            eqPresetId = EqPreset.PODCAST_PRO.id,
            activeVoiceChangerId = VoiceChangerPreset.NONE.id,
        )
        _events.tryEmit("পডকাস্ট প্রো মাস্টারিং চালু হয়েছে!")
    }

    fun setBgmTrack(uriString: String, title: String) {
        val cur = _state.value
        _state.value = cur.copy(
            fxOptions = cur.fxOptions.copy(
                bgmUriString = uriString,
                bgmTitle = title.ifBlank { "ব্যাকগ্রাউন্ড মিউজিক" },
            ),
        )
        _events.tryEmit("BGM যুক্ত হয়েছে: $title")
    }

    fun clearBgmTrack() {
        val cur = _state.value
        _state.value = cur.copy(
            fxOptions = cur.fxOptions.copy(bgmUriString = null, bgmTitle = ""),
        )
    }

    fun setBgmVolume(volume: Float) {
        val cur = _state.value
        _state.value = cur.copy(fxOptions = cur.fxOptions.copy(bgmVolume = volume.coerceIn(0.05f, 0.60f)))
    }

    fun setBgmAutoDuck(enabled: Boolean) {
        val cur = _state.value
        _state.value = cur.copy(fxOptions = cur.fxOptions.copy(bgmAutoDuck = enabled))
    }

    // --- A-B Loop & Studio Transport ---
    fun setLoopStart(ms: Long) {
        val cur = _state.value
        val s = ms.coerceIn(0L, cur.durationMs)
        playerController.setLoopRange(s, playbackState.value.loopEndMs)
    }

    fun setLoopEnd(ms: Long) {
        val cur = _state.value
        val e = ms.coerceIn(0L, cur.durationMs)
        val a = playbackState.value.loopStartMs ?: 0L
        playerController.setLoopRange(a, e)
    }

    fun clearLoop() {
        playerController.clearLoop()
    }

    fun skipPreviewBy(deltaMs: Long) {
        val curPos = playbackState.value.positionMs.toLong()
        val target = (curPos + deltaMs).coerceIn(0L, _state.value.durationMs)
        playerController.seekTo(target.toInt())
    }

    fun cyclePreviewSpeed() {
        playerController.cycleSpeed()
    }

    fun addMarkerAtPlayhead(playheadMs: Long, label: String = "") {
        val cur = _state.value
        val rec = cur.recording ?: return
        val ts = playheadMs.coerceIn(0L, cur.durationMs)
        val cleanLabel = label.trim().ifBlank { "মার্কার ${cur.markers.size + 1}" }
        val updated = (cur.markers + AudioMarker(ts, cleanLabel)).sortedBy { it.timestampMs }
        _state.value = cur.copy(markers = updated)
        viewModelScope.launch {
            repository.updateMarkers(rec, updated)
            _events.tryEmit("মার্কার যোগ হয়েছে: $cleanLabel")
        }
    }

    fun deleteMarker(index: Int) {
        val cur = _state.value
        val rec = cur.recording ?: return
        if (index !in cur.markers.indices) return
        val updated = cur.markers.toMutableList().apply { removeAt(index) }
        _state.value = cur.copy(markers = updated)
        viewModelScope.launch {
            repository.updateMarkers(rec, updated)
        }
    }

    fun splitByMarkers(bitrateKbps: Int, autoExport: Boolean) {
        val cur = _state.value
        val rec = cur.recording ?: return
        if (cur.isSplitting || cur.isSaving) return
        val points = cur.markers.map { it.timestampMs }
            .filter { it in 300L..(cur.durationMs - 300L) }
            .distinct()
            .sorted()
        if (points.isEmpty()) {
            _events.tryEmit("স্প্লিট করতে অন্তত ১টি মাঝামাঝি মার্কার যোগ করুন")
            return
        }
        playerController.stop()
        _state.value = cur.copy(isSplitting = true)
        viewModelScope.launch {
            val res = toolsEngine.splitRecording(
                recording = rec,
                splitPointsMs = points,
                bitrateKbps = bitrateKbps,
                autoExport = autoExport,
            )
            _state.value = _state.value.copy(isSplitting = false)
            res.onSuccess { parts ->
                _events.tryEmit("মার্কার অনুযায়ী ${parts.size}টি MP3 অংশ তৈরি হয়েছে!")
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "স্প্লিট করা যায়নি")
            }
        }
    }

    fun splitAtPlayhead(playheadMs: Long, bitrateKbps: Int, autoExport: Boolean) {
        val cur = _state.value
        val rec = cur.recording ?: return
        if (cur.isSplitting || cur.isSaving) return
        val point = playheadMs.coerceIn(0L, cur.durationMs)
        if (point < 300L || cur.durationMs - point < 300L) {
            _events.tryEmit("মাঝামাঝি কোনো অবস্থানে প্লেহেড রাখুন")
            return
        }
        playerController.stop()
        _state.value = cur.copy(isSplitting = true)
        viewModelScope.launch {
            val res = toolsEngine.splitRecording(
                recording = rec,
                splitPointsMs = listOf(point),
                bitrateKbps = bitrateKbps,
                autoExport = autoExport,
            )
            _state.value = _state.value.copy(isSplitting = false)
            res.onSuccess { parts ->
                _events.tryEmit("প্লেহেড থেকে ${parts.size}টি আলাদা MP3 তৈরি হয়েছে!")
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "স্প্লিট করা যায়নি")
            }
        }
    }

    fun saveEditedAudio(
        saveAsCopy: Boolean,
        customTitle: String,
        bitrateKbps: Int,
        autoExport: Boolean,
    ) {
        val cur = _state.value
        val rec = cur.recording ?: return
        if (cur.isSaving) return
        if (!cur.hasEdits) {
            _events.tryEmit("প্রথমে কোনো অংশ কাটুন, ট্রিম করুন বা ইফেক্ট পরিবর্তন করুন।")
            return
        }
        playerController.stop()
        _state.value = cur.copy(isSaving = true, saveProgress = 0.04f)

        viewModelScope.launch {
            val result = editorEngine.renderEditedMp3(
                original = rec,
                cutRegions = cur.cutRegions,
                trimStartMs = cur.trimStartMs,
                trimEndMs = cur.trimEndMs,
                saveAsCopy = saveAsCopy,
                newTitle = customTitle.trim().ifBlank {
                    if (saveAsCopy) "${rec.title}_edited" else rec.title
                },
                bitrateKbps = bitrateKbps,
                autoExport = autoExport,
                fxOptions = cur.fxOptions,
                analyzed = cur.analyzed,
                context = getApplication(),
                onProgress = { prog ->
                    _state.value = _state.value.copy(saveProgress = prog)
                },
            )
            result.onSuccess { saved ->
                _state.value = _state.value.copy(
                    isSaving = false,
                    saveProgress = 1f,
                    savedRecording = saved,
                )
                _events.tryEmit(
                    if (saveAsCopy) "নতুন এডিটেড MP3 সেভ হয়েছে!" else "মূল ফাইল আপডেট হয়েছে!",
                )
            }.onFailure { err ->
                _state.value = _state.value.copy(isSaving = false)
                _events.tryEmit(err.localizedMessage ?: "সেভ করা যায়নি")
            }
        }
    }

    fun clearSavedFlag() {
        _state.value = _state.value.copy(savedRecording = null)
    }

    override fun onCleared() {
        playerController.clearPreviewEdits()
        super.onCleared()
    }
}
