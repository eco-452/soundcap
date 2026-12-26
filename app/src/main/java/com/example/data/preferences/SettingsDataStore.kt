package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.audio.CaptureSource
import com.example.audio.LiveFxParams
import com.example.audio.StudioEffectPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

data class SavedCustomVoice(
    val id: String,
    val name: String,
    val isFemale: Boolean = false,
)

private val Context.soundCapDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "soundcap_settings",
)

enum class ThemePreference(val id: String, val labelBn: String) {
    DARK("dark", "ডার্ক স্টুডিও"),
    LIGHT("light", "লাইট পেপার"),
    SYSTEM("system", "সিস্টেম অনুযায়ী");

    companion object {
        fun fromId(id: String): ThemePreference =
            entries.firstOrNull { it.id == id } ?: DARK
    }
}

data class AudioSettings(
    val bitrateKbps: Int = 192,
    val sampleRateHz: Int = 44100,
    val channels: Int = 2,
    val defaultSource: CaptureSource = CaptureSource.INTERNAL,
    val themePreference: ThemePreference = ThemePreference.DARK,
    val autoExportToMusic: Boolean = true,
    val skipSilence: Boolean = false,
    val blockSystemSounds: Boolean = true,
    val noiseCancelEnabled: Boolean = true,
    val noiseCancelStrength: Float = 0.65f,
    val echoEnabled: Boolean = false,
    val echoMix: Float = 0.25f,
    val echoDelayMs: Int = 300,
    val reverbEnabled: Boolean = false,
    val reverbMix: Float = 0.32f,
    val reverbRoomSize: Float = 0.55f,
    val voiceBoost: Float = 1.0f,
    val activePresetId: String = StudioEffectPreset.CLEAN.id,
    val voxEnabled: Boolean = false,
    val voxThresholdDb: Float = -34f,
) {
    fun toLiveFxParams(): LiveFxParams = LiveFxParams(
        noiseCancelEnabled = noiseCancelEnabled,
        noiseCancelStrength = noiseCancelStrength,
        echoEnabled = echoEnabled,
        echoMix = echoMix,
        echoDelayMs = echoDelayMs,
        reverbEnabled = reverbEnabled,
        reverbMix = reverbMix,
        reverbRoomSize = reverbRoomSize,
        voiceBoost = voiceBoost,
    )
}

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val BITRATE = intPreferencesKey("bitrate_kbps")
        val SAMPLE_RATE = intPreferencesKey("sample_rate_hz")
        val CHANNELS = intPreferencesKey("channels")
        val DEFAULT_SOURCE = stringPreferencesKey("default_source")
        val THEME = stringPreferencesKey("theme_preference")
        val AUTO_EXPORT = booleanPreferencesKey("auto_export_music")
        val SKIP_SILENCE = booleanPreferencesKey("skip_silence")
        val BLOCK_SYSTEM_SOUNDS = booleanPreferencesKey("block_system_sounds")
        val NOISE_CANCEL_ENABLED = booleanPreferencesKey("noise_cancel_enabled")
        val NOISE_CANCEL_STRENGTH = floatPreferencesKey("noise_cancel_strength")
        val ECHO_ENABLED = booleanPreferencesKey("echo_enabled")
        val ECHO_MIX = floatPreferencesKey("echo_mix")
        val ECHO_DELAY_MS = intPreferencesKey("echo_delay_ms")
        val REVERB_ENABLED = booleanPreferencesKey("reverb_enabled")
        val REVERB_MIX = floatPreferencesKey("reverb_mix")
        val REVERB_ROOM_SIZE = floatPreferencesKey("reverb_room_size")
        val VOICE_BOOST = floatPreferencesKey("voice_boost")
        val PRESET_ID = stringPreferencesKey("active_preset_id")
        val VOX_ENABLED = booleanPreferencesKey("vox_enabled")
        val VOX_THRESHOLD_DB = floatPreferencesKey("vox_threshold_db")
        val CUSTOM_VOICES_JSON = stringPreferencesKey("custom_voices_json")
    }

    val settingsFlow: Flow<AudioSettings> = context.soundCapDataStore.data.map { prefs ->
        AudioSettings(
            bitrateKbps = prefs[Keys.BITRATE] ?: 192,
            sampleRateHz = prefs[Keys.SAMPLE_RATE] ?: 44100,
            channels = prefs[Keys.CHANNELS] ?: 2,
            defaultSource = CaptureSource.fromId(prefs[Keys.DEFAULT_SOURCE] ?: CaptureSource.INTERNAL.id),
            themePreference = ThemePreference.fromId(prefs[Keys.THEME] ?: ThemePreference.DARK.id),
            autoExportToMusic = prefs[Keys.AUTO_EXPORT] ?: true,
            skipSilence = prefs[Keys.SKIP_SILENCE] ?: false,
            blockSystemSounds = prefs[Keys.BLOCK_SYSTEM_SOUNDS] ?: true,
            noiseCancelEnabled = prefs[Keys.NOISE_CANCEL_ENABLED] ?: true,
            noiseCancelStrength = prefs[Keys.NOISE_CANCEL_STRENGTH] ?: 0.65f,
            echoEnabled = prefs[Keys.ECHO_ENABLED] ?: false,
            echoMix = prefs[Keys.ECHO_MIX] ?: 0.25f,
            echoDelayMs = prefs[Keys.ECHO_DELAY_MS] ?: 300,
            reverbEnabled = prefs[Keys.REVERB_ENABLED] ?: false,
            reverbMix = prefs[Keys.REVERB_MIX] ?: 0.32f,
            reverbRoomSize = prefs[Keys.REVERB_ROOM_SIZE] ?: 0.55f,
            voiceBoost = prefs[Keys.VOICE_BOOST] ?: 1.0f,
            activePresetId = prefs[Keys.PRESET_ID] ?: StudioEffectPreset.CLEAN.id,
            voxEnabled = prefs[Keys.VOX_ENABLED] ?: false,
            voxThresholdDb = prefs[Keys.VOX_THRESHOLD_DB] ?: -34f,
        )
    }

    suspend fun setBitrate(bitrateKbps: Int) {
        context.soundCapDataStore.edit { it[Keys.BITRATE] = bitrateKbps }
    }

    suspend fun setSampleRate(sampleRateHz: Int) {
        context.soundCapDataStore.edit { it[Keys.SAMPLE_RATE] = sampleRateHz }
    }

    suspend fun setChannels(channels: Int) {
        context.soundCapDataStore.edit { it[Keys.CHANNELS] = channels }
    }

    suspend fun setDefaultSource(source: CaptureSource) {
        context.soundCapDataStore.edit { it[Keys.DEFAULT_SOURCE] = source.id }
    }

    suspend fun setTheme(theme: ThemePreference) {
        context.soundCapDataStore.edit { it[Keys.THEME] = theme.id }
    }

    suspend fun setAutoExport(enabled: Boolean) {
        context.soundCapDataStore.edit { it[Keys.AUTO_EXPORT] = enabled }
    }

    suspend fun setSkipSilence(enabled: Boolean) {
        context.soundCapDataStore.edit { it[Keys.SKIP_SILENCE] = enabled }
    }

    suspend fun setBlockSystemSounds(enabled: Boolean) {
        context.soundCapDataStore.edit { it[Keys.BLOCK_SYSTEM_SOUNDS] = enabled }
    }

    suspend fun setNoiseCancelEnabled(enabled: Boolean) {
        context.soundCapDataStore.edit { it[Keys.NOISE_CANCEL_ENABLED] = enabled }
    }

    suspend fun setNoiseCancelStrength(value: Float) {
        context.soundCapDataStore.edit { it[Keys.NOISE_CANCEL_STRENGTH] = value.coerceIn(0f, 1f) }
    }

    suspend fun setEchoEnabled(enabled: Boolean) {
        context.soundCapDataStore.edit { it[Keys.ECHO_ENABLED] = enabled }
    }

    suspend fun setEchoMix(value: Float) {
        context.soundCapDataStore.edit { it[Keys.ECHO_MIX] = value.coerceIn(0f, 0.85f) }
    }

    suspend fun setEchoDelayMs(ms: Int) {
        context.soundCapDataStore.edit { it[Keys.ECHO_DELAY_MS] = ms.coerceIn(120, 600) }
    }

    suspend fun setReverbEnabled(enabled: Boolean) {
        context.soundCapDataStore.edit { it[Keys.REVERB_ENABLED] = enabled }
    }

    suspend fun setReverbMix(value: Float) {
        context.soundCapDataStore.edit { it[Keys.REVERB_MIX] = value.coerceIn(0f, 0.85f) }
    }

    suspend fun setReverbRoomSize(value: Float) {
        context.soundCapDataStore.edit { it[Keys.REVERB_ROOM_SIZE] = value.coerceIn(0.2f, 0.92f) }
    }

    suspend fun setVoiceBoost(value: Float) {
        context.soundCapDataStore.edit { it[Keys.VOICE_BOOST] = value.coerceIn(0.6f, 2.0f) }
    }

    suspend fun applyPreset(preset: StudioEffectPreset) {
        context.soundCapDataStore.edit {
            it[Keys.PRESET_ID] = preset.id
            it[Keys.NOISE_CANCEL_ENABLED] = preset.noiseCancelEnabled
            it[Keys.NOISE_CANCEL_STRENGTH] = preset.noiseCancelStrength
            it[Keys.ECHO_ENABLED] = preset.echoEnabled
            it[Keys.ECHO_MIX] = preset.echoMix
            it[Keys.ECHO_DELAY_MS] = preset.echoDelayMs
            it[Keys.REVERB_ENABLED] = preset.reverbEnabled
            it[Keys.REVERB_MIX] = preset.reverbMix
            it[Keys.REVERB_ROOM_SIZE] = preset.reverbRoomSize
            it[Keys.VOICE_BOOST] = preset.voiceBoost
        }
    }

    suspend fun setVoxEnabled(enabled: Boolean) {
        context.soundCapDataStore.edit { it[Keys.VOX_ENABLED] = enabled }
    }

    suspend fun setVoxThresholdDb(db: Float) {
        context.soundCapDataStore.edit { it[Keys.VOX_THRESHOLD_DB] = db.coerceIn(-46f, -18f) }
    }

    val customVoicesFlow: Flow<List<SavedCustomVoice>> = context.soundCapDataStore.data.map { prefs ->
        decodeCustomVoices(prefs[Keys.CUSTOM_VOICES_JSON].orEmpty())
    }

    suspend fun saveCustomVoice(voice: SavedCustomVoice) {
        val cleanId = voice.id.trim()
        val cleanName = voice.name.trim().take(32)
        if (cleanId.isEmpty() || cleanName.isEmpty()) return
        context.soundCapDataStore.edit { prefs ->
            val current = decodeCustomVoices(prefs[Keys.CUSTOM_VOICES_JSON].orEmpty())
                .filterNot { it.id == cleanId }
                .toMutableList()
            current.add(0, SavedCustomVoice(id = cleanId, name = cleanName, isFemale = voice.isFemale))
            prefs[Keys.CUSTOM_VOICES_JSON] = encodeCustomVoices(current.take(20))
        }
    }

    suspend fun removeCustomVoice(voiceId: String) {
        context.soundCapDataStore.edit { prefs ->
            val updated = decodeCustomVoices(prefs[Keys.CUSTOM_VOICES_JSON].orEmpty())
                .filterNot { it.id == voiceId }
            prefs[Keys.CUSTOM_VOICES_JSON] = encodeCustomVoices(updated)
        }
    }

    private fun encodeCustomVoices(list: List<SavedCustomVoice>): String {
        val arr = JSONArray()
        list.forEach { v ->
            arr.put(
                JSONObject()
                    .put("id", v.id)
                    .put("name", v.name)
                    .put("female", v.isFemale),
            )
        }
        return arr.toString()
    }

    private fun decodeCustomVoices(raw: String): List<SavedCustomVoice> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    val name = obj.optString("name", "").trim()
                    if (id.isNotEmpty() && name.isNotEmpty()) {
                        add(SavedCustomVoice(id = id, name = name, isFemale = obj.optBoolean("female", false)))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }
}
