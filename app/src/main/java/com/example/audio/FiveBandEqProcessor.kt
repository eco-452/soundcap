package com.example.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class EqPreset(
    val id: String,
    val labelBn: String,
    val bandsDb: List<Float>, // 60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz
) {
    FLAT("flat", "ফ্ল্যাট", listOf(0f, 0f, 0f, 0f, 0f)),
    BASS_BOOST("bass", "বেস বুস্ট", listOf(8f, 5f, 0f, -1f, 0f)),
    VOCAL_CLARITY("vocal", "ভোকাল স্পষ্ট", listOf(-3f, -1f, 4f, 6f, 2f)),
    TREBLE_BOOST("treble", "ট্রেবল বুস্ট", listOf(-1f, 0f, 1f, 5f, 8f)),
    PODCAST_PRO("podcast_pro", "পডকাস্ট প্রো", listOf(-4f, 2f, 3f, 5f, 2f));
}

enum class VoiceChangerPreset(
    val id: String,
    val labelBn: String,
    val eqBandsDb: List<Float>,
    val pitchSemitones: Float,
    val speedMultiplier: Float,
) {
    NONE("none", "স্বাভাবিক", listOf(0f, 0f, 0f, 0f, 0f), 0f, 1.0f),
    DEEP_VOICE("deep", "ডিপ ভয়েস", listOf(7f, 4f, -1f, -3f, -4f), -4f, 1.0f),
    HELIUM("helium", "হিলিয়াম / চিপমাঙ্ক", listOf(-6f, -3f, 2f, 5f, 4f), 5f, 1.05f),
    RADIO("radio", "এফএম রেডিও", listOf(-8f, 3f, 6f, 4f, -5f), 0f, 1.0f),
    TELEPHONE("phone", "টেলিফোন", listOf(-12f, -10f, 7f, 4f, -12f), 0f, 1.0f),
    STUDIO_WARM("studio_warm", "স্টুডিও ওয়ার্ম", listOf(4f, 3f, 1f, 3f, 2f), -1f, 1.0f),
    STORYTELLER("story", "গল্পকার / ভারী", listOf(5f, 2f, 2f, 3f, 0f), -2f, 0.95f),
}

data class EditorFxOptions(
    val normalizeEnabled: Boolean = false,
    val fadeInMs: Long = 0L,
    val fadeOutMs: Long = 0L,
    val eqBandsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val speedMultiplier: Float = 1.0f, // 0.5x .. 2.0x
    val pitchSemitones: Float = 0f,    // -6 .. +6 semitones
    // Pro Broadcast Dynamics
    val highPass80Hz: Boolean = false,
    val compressorEnabled: Boolean = false,
    val compressorAmount: Float = 0.5f,
    val broadcastLimiter: Boolean = false,
    // Dual-Track Background Music Overlay + Auto-Ducking
    val bgmUriString: String? = null,
    val bgmTitle: String = "",
    val bgmVolume: Float = 0.22f,
    val bgmAutoDuck: Boolean = true,
) {
    val hasActiveEq: Boolean get() = eqBandsDb.any { kotlin.math.abs(it) > 0.15f }
    val hasSpeedOrPitch: Boolean
        get() = kotlin.math.abs(speedMultiplier - 1.0f) > 0.02f ||
            kotlin.math.abs(pitchSemitones) > 0.15f
    val hasProDynamics: Boolean
        get() = highPass80Hz || compressorEnabled || broadcastLimiter
    val hasBgm: Boolean
        get() = !bgmUriString.isNullOrBlank()
    val hasAnyEffect: Boolean
        get() = normalizeEnabled || fadeInMs > 0L || fadeOutMs > 0L ||
            hasActiveEq || hasSpeedOrPitch || hasProDynamics || hasBgm
}

/**
 * Real-time 5-band Audio EQ using Audio EQ Cookbook peaking/shelf Biquad filters:
 * Band 0: Low Shelf  60 Hz
 * Band 1: Peaking   230 Hz
 * Band 2: Peaking   910 Hz
 * Band 3: Peaking  3600 Hz
 * Band 4: HighShelf 14000 Hz
 */
class FiveBandEqProcessor(
    sampleRateHz: Int,
    private val channels: Int,
    bandsDb: List<Float>,
) {
    private class Biquad {
        var b0 = 1f; var b1 = 0f; var b2 = 0f; var a1 = 0f; var a2 = 0f
        var x1 = 0f; var x2 = 0f; var y1 = 0f; var y2 = 0f

        fun process(x: Float): Float {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x
            y2 = y1; y1 = y
            return y
        }

        fun configurePeaking(sr: Float, freq: Float, q: Float, gainDb: Float) {
            if (kotlin.math.abs(gainDb) < 0.05f || freq >= sr * 0.48f) {
                b0 = 1f; b1 = 0f; b2 = 0f; a1 = 0f; a2 = 0f
                return
            }
            val a = 10.0.pow(gainDb / 40.0).toFloat()
            val w0 = (2.0 * PI * freq / sr).toFloat()
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2f * q)
            val a0 = 1f + alpha / a
            b0 = (1f + alpha * a) / a0
            b1 = (-2f * cosW0) / a0
            b2 = (1f - alpha * a) / a0
            a1 = (-2f * cosW0) / a0
            a2 = (1f - alpha / a) / a0
        }

        fun configureLowShelf(sr: Float, freq: Float, gainDb: Float) {
            if (kotlin.math.abs(gainDb) < 0.05f) {
                b0 = 1f; b1 = 0f; b2 = 0f; a1 = 0f; a2 = 0f
                return
            }
            val a = 10.0.pow(gainDb / 40.0).toFloat()
            val w0 = (2.0 * PI * freq / sr).toFloat()
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 * 0.5f * sqrt(2f)
            val twoSqrtAAlpha = 2f * sqrt(a) * alpha
            val a0 = (a + 1f) + (a - 1f) * cosW0 + twoSqrtAAlpha
            b0 = (a * ((a + 1f) - (a - 1f) * cosW0 + twoSqrtAAlpha)) / a0
            b1 = (2f * a * ((a - 1f) - (a + 1f) * cosW0)) / a0
            b2 = (a * ((a + 1f) - (a - 1f) * cosW0 - twoSqrtAAlpha)) / a0
            a1 = (-2f * ((a - 1f) + (a + 1f) * cosW0)) / a0
            a2 = ((a + 1f) + (a - 1f) * cosW0 - twoSqrtAAlpha) / a0
        }

        fun configureHighShelf(sr: Float, freq: Float, gainDb: Float) {
            if (kotlin.math.abs(gainDb) < 0.05f || freq >= sr * 0.48f) {
                b0 = 1f; b1 = 0f; b2 = 0f; a1 = 0f; a2 = 0f
                return
            }
            val a = 10.0.pow(gainDb / 40.0).toFloat()
            val w0 = (2.0 * PI * freq / sr).toFloat()
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 * 0.5f * sqrt(2f)
            val twoSqrtAAlpha = 2f * sqrt(a) * alpha
            val a0 = (a + 1f) - (a - 1f) * cosW0 + twoSqrtAAlpha
            b0 = (a * ((a + 1f) + (a - 1f) * cosW0 + twoSqrtAAlpha)) / a0
            b1 = (-2f * a * ((a - 1f) + (a + 1f) * cosW0)) / a0
            b2 = (a * ((a + 1f) + (a - 1f) * cosW0 - twoSqrtAAlpha)) / a0
            a1 = (2f * ((a - 1f) - (a + 1f) * cosW0)) / a0
            a2 = ((a + 1f) - (a - 1f) * cosW0 - twoSqrtAAlpha) / a0
        }
    }

    private val filtersPerChannel = Array(channels.coerceIn(1, 2)) {
        Array(5) { Biquad() }.also { chain ->
            val sr = sampleRateHz.toFloat()
            chain[0].configureLowShelf(sr, 60f, bandsDb.getOrElse(0) { 0f })
            chain[1].configurePeaking(sr, 230f, 1.0f, bandsDb.getOrElse(1) { 0f })
            chain[2].configurePeaking(sr, 910f, 1.0f, bandsDb.getOrElse(2) { 0f })
            chain[3].configurePeaking(sr, 3600f, 1.0f, bandsDb.getOrElse(3) { 0f })
            chain[4].configureHighShelf(sr, 12000f, bandsDb.getOrElse(4) { 0f })
        }
    }

    fun processSample(channelIndex: Int, value: Float): Float {
        val ch = channelIndex.coerceIn(0, filtersPerChannel.lastIndex)
        var s = value
        val chain = filtersPerChannel[ch]
        for (i in chain.indices) {
            s = chain[i].process(s)
        }
        return s
    }

    companion object {
        val BAND_LABELS = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")
    }
}
