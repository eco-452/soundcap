package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

enum class StudioEffectPreset(
    val id: String,
    val labelBn: String,
    val noiseCancelEnabled: Boolean,
    val noiseCancelStrength: Float,
    val echoEnabled: Boolean,
    val echoMix: Float,
    val echoDelayMs: Int,
    val reverbEnabled: Boolean,
    val reverbMix: Float,
    val reverbRoomSize: Float,
    val voiceBoost: Float,
) {
    CLEAN(
        id = "clean",
        labelBn = "ক্লিন ভয়েস",
        noiseCancelEnabled = true,
        noiseCancelStrength = 0.65f,
        echoEnabled = false,
        echoMix = 0f,
        echoDelayMs = 280,
        reverbEnabled = false,
        reverbMix = 0f,
        reverbRoomSize = 0.4f,
        voiceBoost = 1.0f,
    ),
    PODCAST(
        id = "podcast",
        labelBn = "পডকাস্ট",
        noiseCancelEnabled = true,
        noiseCancelStrength = 0.80f,
        echoEnabled = false,
        echoMix = 0f,
        echoDelayMs = 260,
        reverbEnabled = true,
        reverbMix = 0.16f,
        reverbRoomSize = 0.30f,
        voiceBoost = 1.25f,
    ),
    STUDIO_VOCAL(
        id = "studio",
        labelBn = "স্টুডিও গান",
        noiseCancelEnabled = true,
        noiseCancelStrength = 0.55f,
        echoEnabled = true,
        echoMix = 0.22f,
        echoDelayMs = 310,
        reverbEnabled = true,
        reverbMix = 0.38f,
        reverbRoomSize = 0.62f,
        voiceBoost = 1.15f,
    ),
    HALL_ECHO(
        id = "hall",
        labelBn = "হল ইকো",
        noiseCancelEnabled = true,
        noiseCancelStrength = 0.60f,
        echoEnabled = true,
        echoMix = 0.45f,
        echoDelayMs = 420,
        reverbEnabled = true,
        reverbMix = 0.58f,
        reverbRoomSize = 0.84f,
        voiceBoost = 1.1f,
    );

    companion object {
        fun fromId(id: String): StudioEffectPreset =
            entries.firstOrNull { it.id == id } ?: CLEAN
    }
}

/**
 * Live runtime FX parameters updated safely from UI while recording is active.
 */
data class LiveFxParams(
    val noiseCancelEnabled: Boolean = true,
    val noiseCancelStrength: Float = 0.65f,  // 0..1
    val echoEnabled: Boolean = false,
    val echoMix: Float = 0.25f,              // 0..0.85
    val echoDelayMs: Int = 300,              // 120..600 ms
    val reverbEnabled: Boolean = false,
    val reverbMix: Float = 0.32f,            // 0..0.85
    val reverbRoomSize: Float = 0.55f,       // 0.2..0.92
    val voiceBoost: Float = 1.0f,            // 0.6..2.0
)

/**
 * Pure-Kotlin, zero-allocation real-time audio DSP chain supporting:
 * 1. One-pole high-pass filter (~95Hz) to strip AC hum, wind, handling bumps & rumble
 * 2. Adaptive noise floor estimator + smooth soft-knee noise gate (real noise cancellation)
 * 3. Warm damped feedback delay Echo line
 * 4. Schroeder-style 4-comb + 2-allpass Reverb engine
 * 5. Smooth soft-clipper limiter to avoid digital distortion
 */
class RealTimeAudioProcessor(
    private val sampleRateHz: Int,
) {
    // High-pass filter state (~95 Hz cutoff removes desk taps, wind, low hum)
    private val hpAlpha: Float = run {
        val dt = 1f / sampleRateHz.toFloat()
        val rc = (1f / (2f * PI * 95.0)).toFloat()
        (rc / (rc + dt)).coerceIn(0.85f, 0.998f)
    }
    private var hpPrevIn = 0f
    private var hpPrevOut = 0f

    // Adaptive noise cancellation state
    private var noiseFloor = 0.004f
    private var gateGain = 1.0f

    // Echo feedback delay buffer (max 700ms)
    private val maxEchoSamples = ((sampleRateHz * 700) / 1000).coerceAtLeast(4096)
    private val echoBuf = FloatArray(maxEchoSamples)
    private var echoWriteIdx = 0
    private var echoDampState = 0f

    // Schroeder Reverb: 4 parallel damped comb filters + 2 series all-pass filters
    private val combDelays = intArrayOf(
        ((sampleRateHz * 29.7f) / 1000f).toInt().coerceAtLeast(64),
        ((sampleRateHz * 37.1f) / 1000f).toInt().coerceAtLeast(64),
        ((sampleRateHz * 41.1f) / 1000f).toInt().coerceAtLeast(64),
        ((sampleRateHz * 43.7f) / 1000f).toInt().coerceAtLeast(64),
    )
    private val combBuffers = Array(combDelays.size) { FloatArray(combDelays[it]) }
    private val combIndices = IntArray(combDelays.size)
    private val combDampStates = FloatArray(combDelays.size)

    private val allPassDelays = intArrayOf(
        ((sampleRateHz * 5.0f) / 1000f).toInt().coerceAtLeast(16),
        ((sampleRateHz * 1.7f) / 1000f).toInt().coerceAtLeast(16),
    )
    private val allPassBuffers = Array(allPassDelays.size) { FloatArray(allPassDelays[it]) }
    private val allPassIndices = IntArray(allPassDelays.size)

    /**
     * Processes an interleaved PCM buffer in-place (or mono/stereo), applying
     * noise cancellation, voice boost, echo, and reverb smoothly in real time.
     */
    fun processInPlace(
        samples: ShortArray,
        sampleCount: Int,
        channels: Int,
        params: LiveFxParams,
    ) {
        if (sampleCount <= 0) return
        val frames = sampleCount / channels
        if (frames <= 0) return

        // Pre-compute chunk RMS for smooth adaptive noise gate tracking
        var sumSq = 0.0
        for (i in 0 until sampleCount) {
            val v = samples[i].toFloat() / 32768f
            sumSq += (v * v).toDouble()
        }
        val chunkRms = sqrt(sumSq / sampleCount).toFloat()

        val ncStrength = params.noiseCancelStrength.coerceIn(0f, 1f)
        if (params.noiseCancelEnabled) {
            // Adapt noise floor quickly downward, slowly upward during sustained steady noise
            noiseFloor = if (chunkRms < noiseFloor) {
                noiseFloor * 0.85f + chunkRms * 0.15f
            } else if (chunkRms < noiseFloor * 2.2f) {
                noiseFloor * 0.992f + chunkRms * 0.008f
            } else {
                noiseFloor
            }
            noiseFloor = noiseFloor.coerceIn(0.0015f, 0.06f)
        }

        // Gate threshold scales with noiseCancelStrength
        val threshold = max(noiseFloor * (1.6f + ncStrength * 2.6f), 0.006f + ncStrength * 0.020f)
        val minGateAttenuation = 1f - (ncStrength * 0.92f) // up to ~-22 dB noise floor suppression
        val targetGate = when {
            !params.noiseCancelEnabled -> 1f
            chunkRms >= threshold -> 1f
            chunkRms <= threshold * 0.35f -> minGateAttenuation
            else -> {
                val t = (chunkRms - threshold * 0.35f) / (threshold * 0.65f)
                minGateAttenuation + t * (1f - minGateAttenuation)
            }
        }

        val echoDelaySamples = ((sampleRateHz * params.echoDelayMs.coerceIn(120, 600)) / 1000)
            .coerceIn(1, maxEchoSamples - 1)
        val echoFeedback = (0.28f + params.echoMix * 0.42f).coerceIn(0.1f, 0.68f)
        val echoMix = if (params.echoEnabled) params.echoMix.coerceIn(0f, 0.85f) else 0f

        val reverbMix = if (params.reverbEnabled) params.reverbMix.coerceIn(0f, 0.85f) else 0f
        val roomFeedback = (0.58f + params.reverbRoomSize.coerceIn(0.2f, 0.92f) * 0.32f)
            .coerceIn(0.50f, 0.89f)
        val damping = 0.28f
        val boost = params.voiceBoost.coerceIn(0.6f, 2.0f)

        val attackCoeff = 0.015f
        val releaseCoeff = 0.002f

        for (f in 0 until frames) {
            // Mix down frame to mono for consistent vocal FX chain
            val dryRaw = if (channels == 1) {
                samples[f].toFloat() / 32768f
            } else {
                (samples[f * 2].toFloat() + samples[f * 2 + 1].toFloat()) * (0.5f / 32768f)
            }

            // 1. High-pass filter when noise cancel is active (removes low rumble/taps/hum)
            var x = if (params.noiseCancelEnabled) {
                val hpOut = hpAlpha * (hpPrevOut + dryRaw - hpPrevIn)
                hpPrevIn = dryRaw
                hpPrevOut = hpOut
                hpOut
            } else {
                dryRaw
            }

            // 2. Smooth adaptive noise gate
            val coeff = if (targetGate > gateGain) attackCoeff else releaseCoeff
            gateGain += (targetGate - gateGain) * coeff
            x *= gateGain * boost

            // 3. Feedback Delay Echo (warm damped repeats)
            var echoWet = 0f
            if (echoMix > 0.005f) {
                val readIdx = (echoWriteIdx - echoDelaySamples + maxEchoSamples) % maxEchoSamples
                val delayed = echoBuf[readIdx]
                // Gentle low-pass damping so echoes sound warm & natural
                echoDampState = echoDampState * 0.38f + delayed * 0.62f
                echoBuf[echoWriteIdx] = (x + echoDampState * echoFeedback).coerceIn(-1.2f, 1.2f)
                echoWriteIdx = (echoWriteIdx + 1) % maxEchoSamples
                echoWet = echoDampState
            } else {
                // Keep buffer gently cleared when turned off
                echoBuf[echoWriteIdx] = 0f
                echoWriteIdx = (echoWriteIdx + 1) % maxEchoSamples
            }

            val reverbInput = x + echoWet * (echoMix * 0.45f)

            // 4. Schroeder Reverb (4 parallel damped comb + 2 series all-pass)
            var reverbWet = 0f
            if (reverbMix > 0.005f) {
                var combSum = 0f
                for (c in combBuffers.indices) {
                    val buf = combBuffers[c]
                    val idx = combIndices[c]
                    val outSample = buf[idx]
                    combDampStates[c] = outSample * (1f - damping) + combDampStates[c] * damping
                    buf[idx] = (reverbInput + combDampStates[c] * roomFeedback).coerceIn(-1.4f, 1.4f)
                    combIndices[c] = (idx + 1) % buf.size
                    combSum += outSample
                }
                var diffused = combSum * 0.25f

                for (a in allPassBuffers.indices) {
                    val buf = allPassBuffers[a]
                    val idx = allPassIndices[a]
                    val bufOut = buf[idx]
                    val apGain = 0.5f
                    val inSample = diffused
                    diffused = -inSample + bufOut
                    buf[idx] = (inSample + bufOut * apGain).coerceIn(-1.4f, 1.4f)
                    allPassIndices[a] = (idx + 1) % buf.size
                }
                reverbWet = diffused
            }

            val combined = x + echoWet * echoMix + reverbWet * reverbMix

            // 5. Soft limiter to guarantee zero harsh digital clipping
            val limited = softLimit(combined)
            val finalShort = (limited * 32767f).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()

            if (channels == 1) {
                samples[f] = finalShort
            } else {
                // Keep subtle stereo width when reverb is enabled
                val rightShort = if (reverbMix > 0.02f) {
                    val wider = softLimit(x + echoWet * echoMix * 0.92f - reverbWet * reverbMix * 0.85f)
                    (wider * 32767f).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                } else {
                    finalShort
                }
                samples[f * 2] = finalShort
                samples[f * 2 + 1] = rightShort
            }
        }
    }

    private fun softLimit(x: Float): Float {
        val ax = abs(x)
        return when {
            ax <= 0.80f -> x
            else -> {
                val sign = if (x >= 0f) 1f else -1f
                val over = (ax - 0.80f) / 0.20f
                val compressed = 0.80f + 0.19f * (over / (1f + over))
                sign * compressed.coerceAtMost(0.99f)
            }
        }
    }

    fun reset() {
        hpPrevIn = 0f
        hpPrevOut = 0f
        noiseFloor = 0.004f
        gateGain = 1.0f
        echoDampState = 0f
        echoBuf.fill(0f)
        combBuffers.forEach { it.fill(0f) }
        combDampStates.fill(0f)
        allPassBuffers.forEach { it.fill(0f) }
    }
}
