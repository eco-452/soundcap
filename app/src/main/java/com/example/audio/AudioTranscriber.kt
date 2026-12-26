package com.example.audio

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import java.io.File

private const val TAG = "AudioTranscriber"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_INLINE_AUDIO_BYTES = 18 * 1024 * 1024 // < 20MB Gemini inline limit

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

enum class TranscriptLanguage(val labelBn: String, val promptInstruction: String) {
    AUTO("স্বয়ংক্রিয়", "Transcribe accurately in the exact language(s) spoken (Bengali, English, or mixed)."),
    BENGALI("বাংলা", "Transcribe accurately in clean Bengali (বাংলা) script with proper punctuation."),
    ENGLISH("English", "Transcribe accurately in clean English with proper punctuation."),
}

/**
 * Transcribes MP3 audio files to clean text via Firebase AI Logic (Gemini).
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW) with automatic transient failover to
 * gemini-3.5-flash-lite (ThinkingLevel.MINIMAL).
 */
class AudioTranscriber {

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
        )

    private val primaryModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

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

    private fun isFirebaseInitialized(): Boolean =
        runCatching { FirebaseApp.getInstance() }.isSuccess

    private fun formatAiError(e: Exception, fallbackBn: String): String {
        val raw = e.message.orEmpty()
        return when {
            "Default FirebaseApp is not initialized" in raw ->
                "এই APK-তে Firebase কনফিগ (app/google-services.json) যুক্ত নেই। AI Studio থেকে app/google-services.json ফাইলটি GitHub রিপোর app/ ফোল্ডারে যোগ করে আবার APK বিল্ড করুন।"
            "app check" in raw.lowercase() || "403" in raw ->
                "Firebase App Check যাচাই ব্যর্থ হয়েছে। AI Studio প্রিভিউ থেকে চালান অথবা Firebase Console-এ এই বিল্ডের App Check টোকেন নিবন্ধন করুন।"
            else -> e.localizedMessage ?: fallbackBn
        }
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        if (!isFirebaseInitialized()) {
            throw IllegalStateException(
                "Default FirebaseApp is not initialized",
            )
        }
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary transcription model timed out; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary transcription hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun transcribeMp3(
        mp3File: File,
        language: TranscriptLanguage,
        onPartialText: (String) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!mp3File.exists() || mp3File.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("অডিও ফাইলটি পাওয়া যায়নি।"))
        }
        if (mp3File.length() > MAX_INLINE_AUDIO_BYTES) {
            return@withContext Result.failure(
                IllegalArgumentException("ফাইলটি খুব বড় (১৮ MB-এর বেশি)। আগে স্প্লিট করে ছোট অংশ ট্রান্সক্রাইব করুন।"),
            )
        }

        try {
            val audioBytes = mp3File.readBytes()
            val prompt = content {
                inlineData(audioBytes, "audio/mpeg")
                text(
                    "${language.promptInstruction} " +
                        "Output only the clean transcript text without preamble or markdown fences. " +
                        "If there is no clear speech, briefly state that no speech was detected.",
                )
            }

            val finalText = runWithFallback { model ->
                val acc = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        acc.append(delta)
                        onPartialText(acc.toString())
                    }
                }
                acc.toString().trim()
            }

            if (finalText.isBlank()) {
                Result.failure(IllegalStateException("অডিও থেকে কোনো লেখা পাওয়া যায়নি।"))
            } else {
                Result.success(finalText)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Transcription timed out", e)
            Result.failure(Exception("সময় শেষ হয়েছে। ইন্টারনেট সংযোগ পরীক্ষা করে আবার চেষ্টা করুন।"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Transcription failed", e)
            Result.failure(Exception(formatAiError(e, "ট্রান্সক্রিপশন সম্পন্ন করা যায়নি।")))
        }
    }

    suspend fun summarizeAudio(
        mp3File: File,
        language: TranscriptLanguage,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!mp3File.exists() || mp3File.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("অডিও ফাইলটি পাওয়া যায়নি।"))
        }
        if (mp3File.length() > MAX_INLINE_AUDIO_BYTES) {
            return@withContext Result.failure(
                IllegalArgumentException("ফাইলটি খুব বড় (১৮ MB-এর বেশি)। আগে স্প্লিট করে নিন।"),
            )
        }
        val langRule = when (language) {
            TranscriptLanguage.ENGLISH -> "Write the summary in clean English."
            TranscriptLanguage.BENGALI -> "Write the summary in clean, natural Bengali (বাংলা)."
            TranscriptLanguage.AUTO -> "Write the summary in the same language spoken in the audio (prefer Bengali if Bengali is spoken)."
        }
        try {
            val bytes = mp3File.readBytes()
            val prompt = content {
                inlineData(bytes, "audio/mpeg")
                text(
                    "$langRule Provide: 1) A short 2-3 sentence summary, 2) 3-5 bullet key takeaways, " +
                        "and 3) any action items/decisions if mentioned. Keep formatting clean without markdown code blocks.",
                )
            }
            val resultText = runWithFallback { model ->
                model.generateContent(prompt).text.orEmpty().trim()
            }
            if (resultText.isBlank()) {
                Result.failure(IllegalStateException("সারাংশ তৈরি করা যায়নি।"))
            } else {
                Result.success(resultText)
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("সময় শেষ হয়েছে। আবার চেষ্টা করুন।"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Summary failed", e)
            Result.failure(Exception(formatAiError(e, "সারাংশ তৈরি করা যায়নি।")))
        }
    }

    suspend fun generateSmartChapters(
        mp3File: File,
        durationMs: Long,
        language: TranscriptLanguage,
    ): Result<List<AudioMarker>> = withContext(Dispatchers.IO) {
        if (!mp3File.exists() || mp3File.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("অডিও ফাইলটি পাওয়া যায়নি।"))
        }
        if (mp3File.length() > MAX_INLINE_AUDIO_BYTES) {
            return@withContext Result.failure(
                IllegalArgumentException("ফাইলটি খুব বড় (১৮ MB-এর বেশি)। আগে স্প্লিট করে নিন।"),
            )
        }
        val langLabel = if (language == TranscriptLanguage.ENGLISH) "English" else "Bengali (বাংলা)"
        try {
            val bytes = mp3File.readBytes()
            val durSec = (durationMs / 1000L).coerceAtLeast(1L)
            val prompt = content {
                inlineData(bytes, "audio/mpeg")
                text(
                    "Identify 3 to 8 logical chapter timestamps in this ${durSec}-second audio. " +
                        "Write short chapter titles (2-5 words) in $langLabel. " +
                        "Respond strictly with a raw JSON array only (no markdown fences, no commentary), " +
                        "format: [{\"t\": 0, \"l\": \"Intro\"}, {\"t\": 15000, \"l\": \"Topic\"}] where t is milliseconds.",
                )
            }
            val raw = runWithFallback { model ->
                model.generateContent(prompt).text.orEmpty().trim()
            }
            val markers = parseChaptersJson(raw, durationMs)
            if (markers.isEmpty()) {
                Result.failure(IllegalStateException("চ্যাপ্টার শনাক্ত করা যায়নি।"))
            } else {
                Result.success(markers)
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("সময় শেষ হয়েছে। আবার চেষ্টা করুন।"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Chapter generation failed", e)
            Result.failure(Exception(formatAiError(e, "অটো-চ্যাপ্টার তৈরি করা যায়নি।")))
        }
    }

    companion object {
        fun parseChaptersJson(raw: String, maxDurationMs: Long): List<AudioMarker> {
            val trimmed = raw
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val start = trimmed.indexOf('[')
            val end = trimmed.lastIndexOf(']')
            if (start < 0 || end <= start) return emptyList()
            val jsonSlice = trimmed.substring(start, end + 1)
            return runCatching {
                val arr = JSONArray(jsonSlice)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val t = obj.optLong("t", -1L)
                        val l = obj.optString("l", "").trim()
                        if (t >= 0L && l.isNotEmpty()) {
                            val clamped = if (maxDurationMs > 0L) t.coerceIn(0L, maxDurationMs) else t
                            add(AudioMarker(timestampMs = clamped, label = l.take(48)))
                        }
                    }
                }.distinctBy { it.timestampMs }.sortedBy { it.timestampMs }
            }.getOrDefault(emptyList())
        }
    }
}
