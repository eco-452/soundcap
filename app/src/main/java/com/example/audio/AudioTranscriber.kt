package com.example.audio

import android.util.Log
import com.google.firebase.Firebase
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

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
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
            Result.failure(Exception(e.localizedMessage ?: "ট্রান্সক্রিপশন সম্পন্ন করা যায়নি।"))
        }
    }
}
