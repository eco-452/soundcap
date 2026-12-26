package com.example.audio

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.MultiSpeakerVoiceConfig
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.SpeakerVoiceConfig
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.SpeechMetadata
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

private const val TAG = "AiVoiceoverEngine"
private const val PRIMARY_TTS_MODEL = "gemini-3.8-flash-tts"
private const val FALLBACK_TTS_MODEL = "gemini-3.8-flash-lite-tts"
private const val PRIMARY_TIMEOUT_MS = 35_000L
private const val FALLBACK_TIMEOUT_MS = 40_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class VoiceoverEngineMode(val labelBn: String, val subtitleBn: String) {
    STUDIO_AI("স্টুডিও AI (বড় মডেল)", "প্রাকৃতিক বাংলা ও আবেগপূর্ণ কণ্ঠ"),
    OFFLINE_TTS("অফলাইন ভয়েস প্যাক", "ফোনে ডাউনলোড করা বাংলা TTS"),
}

enum class VoiceoverModelTier(val modelName: String, val labelBn: String, val hintBn: String) {
    PRO_HEAVY(PRIMARY_TTS_MODEL, "Pro ভারী", "সর্বোচ্চ স্টুডিও কোয়ালিটি"),
    FAST_LITE(FALLBACK_TTS_MODEL, "দ্রুত", "কম সময়ে জেনারেট"),
}

enum class VoiceoverScriptMode(val labelBn: String) {
    SINGLE("একক কণ্ঠ"),
    PODCAST("২ জন সংলাপ"),
}

enum class VoiceoverLanguage(val labelBn: String, val bcp47: String?) {
    BANGLA("বাংলা", "bn-IN"),
    AUTO("স্বয়ংক্রিয়", null),
    ENGLISH("English", "en-US"),
}

enum class VoiceoverStyle(val labelBn: String, val stylePrompt: String) {
    NATURAL("স্বাভাবিক", "Clear, natural, warm, studio-quality narration with accurate Bengali pronunciation."),
    NEWS("সংবাদ পাঠ", "Professional broadcast news anchor, crisp diction, calm authority, steady pacing."),
    STORY("গল্প বলা", "Warm expressive storyteller with gentle emotion and natural dramatic pauses."),
    ENERGETIC("উদ্দীপনাময়", "Upbeat, lively, enthusiastic, and engaging presenter tone."),
    DOCUMENTARY("গম্ভীর / ডকু", "Deep, calm, reflective documentary narrator with measured pacing."),
    PROMO("বিজ্ঞাপন", "Confident, polished commercial voiceover with clear emphasis."),
}

data class VoiceoverVoice(
    val id: String,
    val labelBn: String,
    val toneBn: String,
    val isFemale: Boolean,
    val isCustom: Boolean = false,
)

data class VocalTagPreset(
    val tag: String,
    val labelBn: String,
)

object VoiceoverCatalog {
    val VOICES: List<VoiceoverVoice> = listOf(
        VoiceoverVoice("Charon", "চারন", "খবর / গভীর", isFemale = false),
        VoiceoverVoice("Kore", "কোরি", "দৃঢ় / স্পষ্ট", isFemale = true),
        VoiceoverVoice("Orus", "ওরাস", "গম্ভীর / ভরাট", isFemale = false),
        VoiceoverVoice("Sulafat", "সুলাফাত", "উষ্ণ / মধুর", isFemale = true),
        VoiceoverVoice("Puck", "পাক", "প্রাণবন্ত", isFemale = false),
        VoiceoverVoice("Aoede", "আওয়েদি", "সাবলীল", isFemale = true),
        VoiceoverVoice("Iapetus", "ইয়াপেটাস", "স্পষ্ট / পরিচ্ছন্ন", isFemale = false),
        VoiceoverVoice("Erinome", "এরিনোমি", "পরিষ্কার / পেশাদার", isFemale = true),
        VoiceoverVoice("Achird", "আকিরড", "বন্ধুত্বপূর্ণ", isFemale = false),
        VoiceoverVoice("Gacrux", "গ্যাক্রাক্স", "পরিণত / ধীর", isFemale = true),
    )

    val VOCAL_TAGS: List<VocalTagPreset> = listOf(
        VocalTagPreset("<short pause>", "বিরতি"),
        VocalTagPreset("<long pause>", "লম্বা বিরতি"),
        VocalTagPreset("<laugh>", "হাসি"),
        VocalTagPreset("<sigh>", "দীর্ঘশ্বাস"),
        VocalTagPreset("<whispers>", "ফিসফিস"),
        VocalTagPreset("<excited>", "উত্তেজিত"),
    )

    fun defaultPrimary(): VoiceoverVoice = VOICES.first() // Charon
    fun defaultSecondary(): VoiceoverVoice = VOICES[1] // Kore
}

data class DialogueTurn(
    val speaker: String,
    val text: String,
)

data class GeneratedVoiceover(
    val durationMs: Long,
    val fileSizeBytes: Long,
    val sampleRateHz: Int,
    val modelUsed: String,
)

data class OfflineBanglaTtsStatus(
    val isChecking: Boolean = false,
    val engineReady: Boolean = false,
    val hasBanglaVoice: Boolean = false,
    val voiceCount: Int = 0,
    val detailBn: String = "",
)

/**
 * Generates studio-quality Bengali & English voiceover MP3 files using Firebase AI Logic's
 * flagship Gemini 3.8 Flash TTS model (with automatic failover to Flash-Lite TTS), or via
 * Android's downloadable offline Bengali TextToSpeech engine.
 */
@OptIn(PublicPreviewAPI::class)
class AiVoiceoverEngine(private val context: Context) {

    private fun isFirebaseInitialized(): Boolean =
        runCatching { FirebaseApp.getInstance() }.isSuccess

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private fun formatVoiceoverError(e: Exception): String {
        val raw = e.message.orEmpty()
        return when {
            "Default FirebaseApp is not initialized" in raw ->
                "এই APK-তে Firebase কনফিগ (app/google-services.json) নেই। কনফিগ যোগ করে আবার APK বিল্ড করুন।"
            "app check" in raw.lowercase() || "403" in raw ->
                "Firebase App Check যাচাই ব্যর্থ হয়েছে। সেটিংসে ডিবাগ টোকেন যাচাই করুন।"
            else -> e.localizedMessage ?: "ভয়েসওভার তৈরি করা যায়নি। আবার চেষ্টা করুন।"
        }
    }

    private fun buildModel(
        modelName: String,
        speechConfig: SpeechConfig,
    ): GenerativeModel {
        // NOTE: Gemini 3.8 TTS rejects temperature, topP, topK, thinkingConfig, and systemInstruction with HTTP 400.
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.AUDIO)
            this.speechConfig = speechConfig
        }
        return Firebase.ai(backend = GenerativeBackend.googleAI())
            .generativeModel(
                modelName = modelName,
                generationConfig = config,
            )
    }

    private suspend fun synthesizeChunkWithFallback(
        primaryModel: GenerativeModel,
        fallbackModel: GenerativeModel?,
        promptContent: com.google.firebase.ai.type.Content,
    ): Pair<ByteArray, String> {
        val firstName = if (fallbackModel != null) PRIMARY_TTS_MODEL else FALLBACK_TTS_MODEL
        try {
            val resp = withTimeout(PRIMARY_TIMEOUT_MS) {
                primaryModel.generateContent(promptContent)
            }
            val audioBytes = resp.inlineDataParts.firstOrNull()?.inlineData
                ?: throw IllegalStateException("মডেল থেকে কোনো অডিও ডেটা পাওয়া যায়নি।")
            return audioBytes to firstName
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (fallbackModel == null) throw e
            Log.w(TAG, "Primary TTS model timed out; falling over to $FALLBACK_TTS_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (fallbackModel == null || !isTransientFailure(e)) throw e
            Log.w(TAG, "Primary TTS hit transient error; falling over to $FALLBACK_TTS_MODEL", e)
        }
        val fallbackResp = withTimeout(FALLBACK_TIMEOUT_MS) {
            fallbackModel.generateContent(promptContent)
        }
        val bytes = fallbackResp.inlineDataParts.firstOrNull()?.inlineData
            ?: throw IllegalStateException("মডেল থেকে কোনো অডিও ডেটা পাওয়া যায়নি।")
        return bytes to FALLBACK_TTS_MODEL
    }

    suspend fun generateStudioAiMp3(
        script: String,
        outputFile: File,
        scriptMode: VoiceoverScriptMode,
        modelTier: VoiceoverModelTier,
        primaryVoice: VoiceoverVoice,
        secondaryVoice: VoiceoverVoice,
        speakerOneName: String,
        speakerTwoName: String,
        language: VoiceoverLanguage,
        stylePrompt: String,
        bitrateKbps: Int,
        applyBroadcastMastering: Boolean = true,
        onProgress: (Float, String) -> Unit,
    ): Result<GeneratedVoiceover> = withContext(Dispatchers.IO) {
        val cleanScript = script.trim()
        if (cleanScript.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("ভয়েসওভারের জন্য বাংলা বা ইংরেজি লেখা লিখুন।"))
        }
        if (!isFirebaseInitialized()) {
            return@withContext Result.failure(
                IllegalStateException("এই APK-তে Firebase কনফিগ (app/google-services.json) নেই।"),
            )
        }

        try {
            val sp1 = speakerOneName.trim().ifBlank { "বক্তা ১" }
            val sp2 = speakerTwoName.trim().ifBlank { "বক্তা ২" }
            val usesCustomVoiceInPodcast = scriptMode == VoiceoverScriptMode.PODCAST &&
                (primaryVoice.isCustom || secondaryVoice.isCustom ||
                    primaryVoice.id.startsWith("voice") || secondaryVoice.id.startsWith("voice"))

            val cleanStyle = stylePrompt.trim().take(240).ifBlank { VoiceoverStyle.NATURAL.stylePrompt }
            val decodedChunks = mutableListOf<DecodedWavPcm>()
            var lastModelUsed = modelTier.modelName

            if (scriptMode == VoiceoverScriptMode.PODCAST) {
                val turns = parseDialogueTurns(cleanScript, sp1, sp2)
                if (turns.isEmpty()) {
                    return@withContext Result.failure(
                        IllegalArgumentException("সংলাপের লাইন পাওয়া যায়নি। যেমন:\n$sp1: নমস্কার!\n$sp2: কেমন আছেন?"),
                    )
                }
                if (usesCustomVoiceInPodcast) {
                    // MultiSpeakerVoiceConfig accepts core prebuilt voices only; synthesize each
                    // cloned/custom-voice turn individually and stitch seamlessly.
                    val sp1Config = SpeechConfig(voice = Voice(primaryVoice.id), languageCode = language.bcp47)
                    val sp2Config = SpeechConfig(voice = Voice(secondaryVoice.id), languageCode = language.bcp47)
                    val sp1Primary = buildModel(modelTier.modelName, sp1Config)
                    val sp1Fallback = if (modelTier == VoiceoverModelTier.PRO_HEAVY) buildModel(FALLBACK_TTS_MODEL, sp1Config) else null
                    val sp2Primary = buildModel(modelTier.modelName, sp2Config)
                    val sp2Fallback = if (modelTier == VoiceoverModelTier.PRO_HEAVY) buildModel(FALLBACK_TTS_MODEL, sp2Config) else null

                    turns.forEachIndexed { idx, turn ->
                        onProgress(
                            0.1f + (idx.toFloat() / turns.size) * 0.65f,
                            "ক্লোন কণ্ঠে সংলাপ তৈরি হচ্ছে (${idx + 1}/${turns.size})...",
                        )
                        val isFirst = turn.speaker == sp1
                        val promptContent = content {
                            text(
                                text = turn.text,
                                speechMetadata = SpeechMetadata(speaker = null, style = cleanStyle),
                            )
                        }
                        val (wavBytes, modelUsed) = synthesizeChunkWithFallback(
                            primaryModel = if (isFirst) sp1Primary else sp2Primary,
                            fallbackModel = if (isFirst) sp1Fallback else sp2Fallback,
                            promptContent = promptContent,
                        )
                        lastModelUsed = modelUsed
                        decodedChunks.add(WavToMp3Converter.parseWavPcm16(wavBytes))
                    }
                } else {
                    val speechConfig = SpeechConfig(
                        multiSpeakerVoiceConfig = MultiSpeakerVoiceConfig(
                            speakerVoiceConfigs = listOf(
                                SpeakerVoiceConfig(speaker = sp1, voice = Voice(primaryVoice.id)),
                                SpeakerVoiceConfig(speaker = sp2, voice = Voice(secondaryVoice.id)),
                            ),
                        ),
                        languageCode = language.bcp47,
                    )
                    val primaryModel = buildModel(modelTier.modelName, speechConfig)
                    val fallbackModel = if (modelTier == VoiceoverModelTier.PRO_HEAVY) {
                        buildModel(FALLBACK_TTS_MODEL, speechConfig)
                    } else {
                        null
                    }
                    val batchedTurns = batchDialogueTurns(turns, maxChars = 1600)
                    batchedTurns.forEachIndexed { idx, batch ->
                        onProgress(
                            0.1f + (idx.toFloat() / batchedTurns.size) * 0.65f,
                            "পডকাস্ট সংলাপ তৈরি হচ্ছে (${idx + 1}/${batchedTurns.size})...",
                        )
                        val promptContent = content {
                            batch.forEach { turn ->
                                text(
                                    text = turn.text,
                                    speechMetadata = SpeechMetadata(speaker = turn.speaker, style = cleanStyle),
                                )
                            }
                        }
                        val (wavBytes, modelUsed) = synthesizeChunkWithFallback(
                            primaryModel = primaryModel,
                            fallbackModel = fallbackModel,
                            promptContent = promptContent,
                        )
                        lastModelUsed = modelUsed
                        decodedChunks.add(WavToMp3Converter.parseWavPcm16(wavBytes))
                    }
                }
            } else {
                val speechConfig = SpeechConfig(
                    voice = Voice(primaryVoice.id),
                    languageCode = language.bcp47,
                )
                val primaryModel = buildModel(modelTier.modelName, speechConfig)
                val fallbackModel = if (modelTier == VoiceoverModelTier.PRO_HEAVY) {
                    buildModel(FALLBACK_TTS_MODEL, speechConfig)
                } else {
                    null
                }
                val textChunks = WavToMp3Converter.splitScriptIntoChunks(cleanScript, maxChars = 1800)
                textChunks.forEachIndexed { idx, chunkText ->
                    onProgress(
                        0.1f + (idx.toFloat() / textChunks.size) * 0.65f,
                        if (textChunks.size > 1) {
                            "ভয়েসওভার তৈরি হচ্ছে (${idx + 1}/${textChunks.size})..."
                        } else {
                            "স্টুডিও AI ভয়েসওভার তৈরি হচ্ছে..."
                        },
                    )
                    val promptContent = content {
                        text(
                            text = chunkText,
                            speechMetadata = SpeechMetadata(speaker = null, style = cleanStyle),
                        )
                    }
                    val (wavBytes, modelUsed) = synthesizeChunkWithFallback(
                        primaryModel = primaryModel,
                        fallbackModel = fallbackModel,
                        promptContent = promptContent,
                    )
                    lastModelUsed = modelUsed
                    decodedChunks.add(WavToMp3Converter.parseWavPcm16(wavBytes))
                }
            }

            if (decodedChunks.isEmpty() || decodedChunks.all { it.samples.isEmpty() }) {
                return@withContext Result.failure(IllegalStateException("অডিও তৈরি করা যায়নি। আবার চেষ্টা করুন।"))
            }

            onProgress(
                0.85f,
                if (applyBroadcastMastering) "ব্রডকাস্ট মাস্টারিং ও MP3 এনকোড হচ্ছে..."
                else "উচ্চমানের MP3 এনকোড হচ্ছে...",
            )
            val durationMs = WavToMp3Converter.encodePcmChunksToMp3(
                chunks = decodedChunks,
                outputFile = outputFile,
                bitrateKbps = bitrateKbps,
                pauseMs = if (usesCustomVoiceInPodcast) 220 else 180,
                applyBroadcastMastering = applyBroadcastMastering,
            )
            onProgress(1f, "সম্পন্ন!")
            Result.success(
                GeneratedVoiceover(
                    durationMs = durationMs,
                    fileSizeBytes = outputFile.length(),
                    sampleRateHz = decodedChunks.first().sampleRateHz,
                    modelUsed = lastModelUsed,
                ),
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "TTS generation timed out", e)
            Result.failure(Exception("সময় শেষ হয়েছে। লেখাটি ছোট করে বা ইন্টারনেট পরীক্ষা করে আবার চেষ্টা করুন।"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "TTS generation failed", e)
            Result.failure(Exception(formatVoiceoverError(e)))
        }
    }

    /**
     * Checks whether the phone currently has an installed Bengali (bn-BD / bn-IN) Android TTS voice.
     */
    suspend fun checkOfflineBanglaTtsStatus(): OfflineBanglaTtsStatus = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            var ttsRef: TextToSpeech? = null
            val finish: (OfflineBanglaTtsStatus) -> Unit = { status ->
                runCatching { ttsRef?.shutdown() }
                if (cont.isActive) cont.resume(status)
            }
            ttsRef = TextToSpeech(context.applicationContext) { initCode ->
                if (initCode != TextToSpeech.SUCCESS) {
                    finish(
                        OfflineBanglaTtsStatus(
                            engineReady = false,
                            hasBanglaVoice = false,
                            detailBn = "ফোনের অফলাইন TTS ইঞ্জিন চালু করা যায়নি।",
                        ),
                    )
                    return@TextToSpeech
                }
                val tts = ttsRef ?: return@TextToSpeech finish(OfflineBanglaTtsStatus())
                val banglaVoices = runCatching {
                    tts.voices.orEmpty().filter {
                        it.locale.language.equals("bn", ignoreCase = true)
                    }
                }.getOrDefault(emptyList())
                val avail = tts.isLanguageAvailable(Locale.forLanguageTag("bn-BD"))
                val availIn = tts.isLanguageAvailable(Locale.forLanguageTag("bn-IN"))
                val supported = banglaVoices.isNotEmpty() ||
                    avail >= TextToSpeech.LANG_AVAILABLE ||
                    availIn >= TextToSpeech.LANG_AVAILABLE
                finish(
                    OfflineBanglaTtsStatus(
                        engineReady = true,
                        hasBanglaVoice = supported,
                        voiceCount = banglaVoices.size,
                        detailBn = if (supported) {
                            "বাংলা অফলাইন ভয়েস প্রস্তুত (${banglaVoices.size.coerceAtLeast(1)}টি ভয়েস)।"
                        } else {
                            "ফোনে বাংলা অফলাইন ভয়েস প্যাক ডাউনলোড করা নেই। নিচের বাটন থেকে ডাউনলোড করে নিন।"
                        },
                    ),
                )
            }
            cont.invokeOnCancellation {
                runCatching { ttsRef?.shutdown() }
            }
        }
    }

    /**
     * Synthesizes speech using Android's offline installed Bengali TextToSpeech engine,
     * then converts the resulting WAV file into a real MP3 via jump3r.
     */
    suspend fun generateOfflineTtsMp3(
        script: String,
        outputFile: File,
        language: VoiceoverLanguage,
        bitrateKbps: Int,
        onProgress: (Float, String) -> Unit,
    ): Result<GeneratedVoiceover> {
        val cleanScript = script.trim()
        if (cleanScript.isEmpty()) {
            return Result.failure(IllegalArgumentException("ভয়েসওভারের জন্য লেখা লিখুন।"))
        }
        val tempWav = File(context.cacheDir, "temp/offline_tts_${System.currentTimeMillis()}.wav").apply {
            parentFile?.mkdirs()
        }
        return try {
            onProgress(0.15f, "অফলাইন TTS ভয়েস দিয়ে অডিও তৈরি হচ্ছে...")
            val synthSuccess = withTimeout(60_000L) {
                synthesizeToTempWav(cleanScript, language, tempWav)
            }
            if (!synthSuccess || !tempWav.exists() || tempWav.length() < 44L) {
                return Result.failure(
                    IllegalStateException("অফলাইন বাংলা ভয়েস পাওয়া যায়নি। নিচের বাটন থেকে বাংলা ভয়েস প্যাক ডাউনলোড করে নিন।"),
                )
            }
            onProgress(0.75f, "MP3 ফাইলে রূপান্তর হচ্ছে...")
            val result = withContext(Dispatchers.IO) {
                val decoded = WavToMp3Converter.parseWavPcm16(tempWav.readBytes())
                val durationMs = WavToMp3Converter.encodePcmChunksToMp3(
                    chunks = listOf(decoded),
                    outputFile = outputFile,
                    bitrateKbps = bitrateKbps,
                )
                GeneratedVoiceover(
                    durationMs = durationMs,
                    fileSizeBytes = outputFile.length(),
                    sampleRateHz = decoded.sampleRateHz,
                    modelUsed = "offline-android-tts",
                )
            }
            onProgress(1f, "সম্পন্ন!")
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Offline TTS failed", e)
            Result.failure(Exception(e.localizedMessage ?: "অফলাইন TTS ব্যর্থ হয়েছে।"))
        } finally {
            runCatching { tempWav.delete() }
        }
    }

    private suspend fun synthesizeToTempWav(
        text: String,
        language: VoiceoverLanguage,
        targetWav: File,
    ): Boolean = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            var ttsRef: TextToSpeech? = null
            val utteranceId = UUID.randomUUID().toString()
            val finish: (Boolean) -> Unit = { ok ->
                runCatching { ttsRef?.shutdown() }
                if (cont.isActive) cont.resume(ok)
            }
            ttsRef = TextToSpeech(context.applicationContext) { status ->
                val tts = ttsRef
                if (status != TextToSpeech.SUCCESS || tts == null) {
                    finish(false)
                    return@TextToSpeech
                }
                val locale = when (language) {
                    VoiceoverLanguage.ENGLISH -> Locale.US
                    else -> {
                        val bd = Locale.forLanguageTag("bn-BD")
                        if (tts.isLanguageAvailable(bd) >= TextToSpeech.LANG_AVAILABLE) {
                            bd
                        } else {
                            Locale.forLanguageTag("bn-IN")
                        }
                    }
                }
                val langRes = tts.setLanguage(locale)
                if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                    finish(false)
                    return@TextToSpeech
                }
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        if (id == utteranceId) finish(true)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (id == utteranceId) finish(false)
                    }

                    override fun onError(id: String?, errorCode: Int) {
                        if (id == utteranceId) finish(false)
                    }
                })
                val res = tts.synthesizeToFile(text.take(3500), Bundle(), targetWav, utteranceId)
                if (res != TextToSpeech.SUCCESS) {
                    finish(false)
                }
            }
            cont.invokeOnCancellation {
                runCatching { ttsRef?.shutdown() }
            }
        }
    }

    /**
     * Launches Android's built-in TTS voice data downloader so users can download offline
     * Bengali voices without leaving the setup flow.
     */
    fun openOfflineVoicePackDownloader(): Boolean {
        return runCatching {
            val intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrElse {
            runCatching {
                val fallback = Intent("com.android.settings.TTS_SETTINGS").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
                true
            }.getOrDefault(false)
        }
    }

    /** Opens Google AI Studio where users can create Gemini 3.8 TTS cloned voice IDs (`voice_...`). */
    fun openVoiceCloneStudioInBrowser(): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    companion object {
        /**
         * Parses dialogue lines formatted as "Speaker: line text" into structured turns.
         * Lines without a colon continue under the current speaker (alternating cleanly if needed).
         */
        fun parseDialogueTurns(
            script: String,
            speakerOne: String,
            speakerTwo: String,
        ): List<DialogueTurn> {
            val lines = script.replace("\r\n", "\n")
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (lines.isEmpty()) return emptyList()

            val turns = mutableListOf<DialogueTurn>()
            var lastSpeaker = speakerOne
            lines.forEachIndexed { idx, line ->
                val colonIdx = line.indexOfAny(charArrayOf(':', 'ঃ'))
                if (colonIdx in 1..28) {
                    val rawName = line.substring(0, colonIdx).trim()
                    val speech = line.substring(colonIdx + 1).trim()
                    if (speech.isNotEmpty()) {
                        val mappedSpeaker = when {
                            rawName.equals(speakerOne, ignoreCase = true) || rawName.endsWith("1") || rawName.endsWith("১") -> speakerOne
                            rawName.equals(speakerTwo, ignoreCase = true) || rawName.endsWith("2") || rawName.endsWith("২") -> speakerTwo
                            turns.isEmpty() -> speakerOne
                            lastSpeaker == speakerOne -> speakerTwo
                            else -> speakerOne
                        }
                        turns.add(DialogueTurn(speaker = mappedSpeaker, text = speech))
                        lastSpeaker = mappedSpeaker
                        return@forEachIndexed
                    }
                }
                val fallbackSpeaker = if (lines.size > 1 && colonIdx < 0) {
                    if (idx % 2 == 0) speakerOne else speakerTwo
                } else {
                    lastSpeaker
                }
                turns.add(DialogueTurn(speaker = fallbackSpeaker, text = line))
                lastSpeaker = fallbackSpeaker
            }
            return turns
        }

        private fun batchDialogueTurns(
            turns: List<DialogueTurn>,
            maxChars: Int,
        ): List<List<DialogueTurn>> {
            val batches = mutableListOf<List<DialogueTurn>>()
            var current = mutableListOf<DialogueTurn>()
            var charCount = 0
            for (turn in turns) {
                if (current.isNotEmpty() && charCount + turn.text.length > maxChars) {
                    batches.add(current)
                    current = mutableListOf()
                    charCount = 0
                }
                current.add(turn)
                charCount += turn.text.length
            }
            if (current.isNotEmpty()) batches.add(current)
            return batches
        }
    }
}
