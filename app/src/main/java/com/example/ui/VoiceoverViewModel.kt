package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SoundCapApp
import com.example.audio.OfflineBanglaTtsStatus
import com.example.audio.PlaybackState
import com.example.audio.VoiceoverCatalog
import com.example.audio.VoiceoverEngineMode
import com.example.audio.VoiceoverLanguage
import com.example.audio.VoiceoverModelTier
import com.example.audio.VoiceoverScriptMode
import com.example.audio.VoiceoverStyle
import com.example.audio.VoiceoverVoice
import com.example.data.local.RecordingEntity
import com.example.data.preferences.SavedCustomVoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VoiceoverUiState(
    val script: String = "",
    val title: String = "",
    val engineMode: VoiceoverEngineMode = VoiceoverEngineMode.STUDIO_AI,
    val modelTier: VoiceoverModelTier = VoiceoverModelTier.PRO_HEAVY,
    val scriptMode: VoiceoverScriptMode = VoiceoverScriptMode.SINGLE,
    val language: VoiceoverLanguage = VoiceoverLanguage.BANGLA,
    val style: VoiceoverStyle = VoiceoverStyle.NATURAL,
    val customStyleNote: String = "",
    val primaryVoice: VoiceoverVoice = VoiceoverCatalog.defaultPrimary(),
    val secondaryVoice: VoiceoverVoice = VoiceoverCatalog.defaultSecondary(),
    val speakerOneName: String = "বক্তা ১",
    val speakerTwoName: String = "বক্তা ২",
    val bitrateKbps: Int = 192,
    val autoExportToMusic: Boolean = false,
    val applyBroadcastMastering: Boolean = true,
    val customVoices: List<VoiceoverVoice> = emptyList(),
    val isGenerating: Boolean = false,
    val progress: Float = 0f,
    val statusBn: String = "",
    val errorBn: String? = null,
    val lastGenerated: RecordingEntity? = null,
    val lastModelUsed: String = "",
    val offlineStatus: OfflineBanglaTtsStatus = OfflineBanglaTtsStatus(),
)

class VoiceoverViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as SoundCapApp).container
    private val engine = container.voiceoverEngine
    private val exporter = container.exporter
    private val repository = container.repository
    private val settingsStore = container.settingsStore
    val playerController = container.playerController

    val playbackState: StateFlow<PlaybackState> = playerController.state

    private val _state = MutableStateFlow(VoiceoverUiState())
    val state: StateFlow<VoiceoverUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    init {
        refreshOfflineStatus()
        viewModelScope.launch {
            settingsStore.customVoicesFlow.collect { saved ->
                val mapped = saved.map {
                    VoiceoverVoice(
                        id = it.id,
                        labelBn = it.name,
                        toneBn = if (it.id.startsWith("voicekey_")) "অস্থায়ী ক্লোন" else "আমার ক্লোন",
                        isFemale = it.isFemale,
                        isCustom = true,
                    )
                }
                _state.update { it.copy(customVoices = mapped) }
            }
        }
    }

    fun updateScript(text: String) {
        _state.update { it.copy(script = text, errorBn = null) }
    }

    fun updateTitle(text: String) {
        _state.update { it.copy(title = text) }
    }

    fun setEngineMode(mode: VoiceoverEngineMode) {
        _state.update { it.copy(engineMode = mode, errorBn = null) }
        if (mode == VoiceoverEngineMode.OFFLINE_TTS) {
            refreshOfflineStatus()
        }
    }

    fun setModelTier(tier: VoiceoverModelTier) {
        _state.update { it.copy(modelTier = tier) }
    }

    fun setScriptMode(mode: VoiceoverScriptMode) {
        _state.update { it.copy(scriptMode = mode, errorBn = null) }
    }

    fun setLanguage(lang: VoiceoverLanguage) {
        _state.update { it.copy(language = lang) }
    }

    fun setStyle(style: VoiceoverStyle) {
        _state.update { it.copy(style = style) }
    }

    fun updateCustomStyleNote(text: String) {
        _state.update { it.copy(customStyleNote = text) }
    }

    fun selectPrimaryVoice(voice: VoiceoverVoice) {
        _state.update { it.copy(primaryVoice = voice) }
    }

    fun selectSecondaryVoice(voice: VoiceoverVoice) {
        _state.update { it.copy(secondaryVoice = voice) }
    }

    fun updateSpeakerOneName(name: String) {
        _state.update { it.copy(speakerOneName = name.take(24)) }
    }

    fun updateSpeakerTwoName(name: String) {
        _state.update { it.copy(speakerTwoName = name.take(24)) }
    }

    fun setBitrate(kbps: Int) {
        _state.update { it.copy(bitrateKbps = kbps) }
    }

    fun setAutoExport(enabled: Boolean) {
        _state.update { it.copy(autoExportToMusic = enabled) }
    }

    fun setBroadcastMastering(enabled: Boolean) {
        _state.update { it.copy(applyBroadcastMastering = enabled) }
    }

    fun insertVocalTag(tag: String) {
        _state.update { cur ->
            val sep = if (cur.script.isEmpty() || cur.script.endsWith(" ") || cur.script.endsWith("\n")) "" else " "
            cur.copy(script = "${cur.script}$sep$tag ", errorBn = null)
        }
    }

    fun saveCustomClonedVoice(name: String, rawVoiceId: String, isFemale: Boolean): Boolean {
        val cleanName = name.trim()
        val cleanId = rawVoiceId.trim()
        if (cleanName.isEmpty() || cleanId.length < 4) return false
        viewModelScope.launch {
            settingsStore.saveCustomVoice(
                SavedCustomVoice(id = cleanId, name = cleanName, isFemale = isFemale),
            )
            val newVoice = VoiceoverVoice(
                id = cleanId,
                labelBn = cleanName,
                toneBn = if (cleanId.startsWith("voicekey_")) "অস্থায়ী ক্লোন" else "আমার ক্লোন",
                isFemale = isFemale,
                isCustom = true,
            )
            _state.update { it.copy(primaryVoice = newVoice) }
            _events.tryEmit("ক্লোন ভয়েস “$cleanName” সেভ ও সিলেক্ট হয়েছে!")
        }
        return true
    }

    fun removeCustomVoice(voiceId: String) {
        viewModelScope.launch {
            settingsStore.removeCustomVoice(voiceId)
            _state.update { st ->
                val newPrimary = if (st.primaryVoice.id == voiceId) VoiceoverCatalog.defaultPrimary() else st.primaryVoice
                val newSecondary = if (st.secondaryVoice.id == voiceId) VoiceoverCatalog.defaultSecondary() else st.secondaryVoice
                st.copy(primaryVoice = newPrimary, secondaryVoice = newSecondary)
            }
            _events.tryEmit("ক্লোন ভয়েস মুছে ফেলা হয়েছে।")
        }
    }

    fun openVoiceCloneStudio() {
        val opened = engine.openVoiceCloneStudioInBrowser()
        if (!opened) {
            _events.tryEmit("ব্রাউজারে aistudio.google.com খুলে ভয়েস ক্লোন তৈরি করুন।")
        }
    }

    fun applySampleScript(sampleTitle: String, sampleText: String, style: VoiceoverStyle, mode: VoiceoverScriptMode) {
        _state.update {
            it.copy(
                title = sampleTitle,
                script = sampleText,
                style = style,
                scriptMode = mode,
                errorBn = null,
            )
        }
    }

    fun refreshOfflineStatus() {
        viewModelScope.launch {
            _state.update { it.copy(offlineStatus = it.offlineStatus.copy(isChecking = true)) }
            val status = engine.checkOfflineBanglaTtsStatus()
            _state.update { it.copy(offlineStatus = status) }
        }
    }

    fun openOfflineVoicePackDownloader() {
        val opened = engine.openOfflineVoicePackDownloader()
        if (!opened) {
            _events.tryEmit("ফোনের সেটিংস → Language & Input → Text-to-speech থেকে বাংলা ভয়েস ডাউনলোড করুন।")
        }
    }

    fun generateVoiceover() {
        val snapshot = _state.value
        if (snapshot.isGenerating) return
        if (snapshot.script.isBlank()) {
            _state.update { it.copy(errorBn = "আগে ভয়েসওভারের জন্য বাংলা বা ইংরেজি লেখা দিন।") }
            return
        }

        viewModelScope.launch {
            _state.update {
                it.copy(
                    isGenerating = true,
                    progress = 0.05f,
                    statusBn = "প্রস্তুত হচ্ছে...",
                    errorBn = null,
                )
            }

            val prefix = snapshot.title
                .trim()
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .take(36)
                .ifBlank { "Voiceover" }
            val (defaultBaseTitle, outFile) = exporter.createNewInternalMp3File(prefix = prefix)
            val displayTitle = snapshot.title.trim().ifBlank { defaultBaseTitle }

            try {
                val styleCombined = buildString {
                    append(snapshot.style.stylePrompt)
                    if (snapshot.customStyleNote.isNotBlank()) {
                        append(' ')
                        append(snapshot.customStyleNote.trim())
                    }
                }

                val result = if (snapshot.engineMode == VoiceoverEngineMode.STUDIO_AI) {
                    engine.generateStudioAiMp3(
                        script = snapshot.script,
                        outputFile = outFile,
                        scriptMode = snapshot.scriptMode,
                        modelTier = snapshot.modelTier,
                        primaryVoice = snapshot.primaryVoice,
                        secondaryVoice = snapshot.secondaryVoice,
                        speakerOneName = snapshot.speakerOneName,
                        speakerTwoName = snapshot.speakerTwoName,
                        language = snapshot.language,
                        stylePrompt = styleCombined,
                        bitrateKbps = snapshot.bitrateKbps,
                        applyBroadcastMastering = snapshot.applyBroadcastMastering,
                        onProgress = { pct, msg ->
                            _state.update { st -> st.copy(progress = pct, statusBn = msg) }
                        },
                    )
                } else {
                    engine.generateOfflineTtsMp3(
                        script = snapshot.script,
                        outputFile = outFile,
                        language = snapshot.language,
                        bitrateKbps = snapshot.bitrateKbps,
                        onProgress = { pct, msg ->
                            _state.update { st -> st.copy(progress = pct, statusBn = msg) }
                        },
                    )
                }

                result.onSuccess { generated ->
                    val entity = RecordingEntity(
                        title = displayTitle,
                        fileName = outFile.name,
                        filePath = outFile.absolutePath,
                        durationMs = generated.durationMs,
                        fileSizeBytes = generated.fileSizeBytes,
                        bitrateKbps = snapshot.bitrateKbps,
                        sampleRateHz = generated.sampleRateHz,
                        channels = 1,
                        sourceType = "voiceover",
                        folderName = "AI ভয়েসওভার",
                        transcript = snapshot.script.trim(),
                    )
                    val newId = repository.saveRecording(entity)
                    val savedEntity = entity.copy(id = newId)
                    if (snapshot.autoExportToMusic) {
                        val exportRes = repository.exportToPublicMusic(savedEntity)
                        if (exportRes.success) {
                            _events.tryEmit("সেভ হয়েছে: ${exportRes.displayLocationBn}")
                        }
                    } else {
                        _events.tryEmit("MP3 ভয়েসওভার লাইব্রেরিতে সেভ হয়েছে!")
                    }
                    _state.update {
                        it.copy(
                            isGenerating = false,
                            progress = 1f,
                            statusBn = "সম্পন্ন! নিচে শুনে দেখুন বা এডিট করুন।",
                            lastGenerated = savedEntity,
                            lastModelUsed = generated.modelUsed,
                        )
                    }
                }.onFailure { err ->
                    runCatching { outFile.delete() }
                    _state.update {
                        it.copy(
                            isGenerating = false,
                            progress = 0f,
                            statusBn = "",
                            errorBn = err.message ?: "ভয়েসওভার তৈরি করা যায়নি।",
                        )
                    }
                }
            } catch (e: CancellationException) {
                runCatching { outFile.delete() }
                throw e
            } catch (e: Exception) {
                runCatching { outFile.delete() }
                _state.update {
                    it.copy(
                        isGenerating = false,
                        progress = 0f,
                        statusBn = "",
                        errorBn = e.localizedMessage ?: "ভয়েসওভার তৈরি করা যায়নি।",
                    )
                }
            }
        }
    }

    fun togglePreviewLastGenerated() {
        val rec = _state.value.lastGenerated ?: return
        playerController.toggleFile(
            key = "rec:${rec.id}",
            filePath = rec.filePath,
            title = rec.title,
        )
    }

    fun downloadLastToMusic() {
        val rec = _state.value.lastGenerated ?: return
        viewModelScope.launch {
            val res = repository.exportToPublicMusic(rec)
            _events.tryEmit(
                if (res.success) "ডাউনলোড হয়েছে: ${res.displayLocationBn}"
                else res.errorBn ?: "ডাউনলোড করা যায়নি।",
            )
        }
    }

    fun shareLastGenerated() {
        val rec = _state.value.lastGenerated ?: return
        repository.shareRecording(rec)
    }
}
