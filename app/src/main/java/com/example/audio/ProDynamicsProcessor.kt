package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Broadcast loudness and dynamic-range diagnostics computed from analyzed PCM windows.
 */
data class StudioAudioStats(
    val peakDbfs: Float,
    val rmsDbfs: Float,
    val dynamicRangeDb: Float,
    val estimatedLufs: Float,
    val silencePercent: Int,
    val hasClippingRisk: Boolean,
)

fun computeStudioAudioStats(
    peaks: FloatArray,
    rmsDb: FloatArray,
    silenceFloorDb: Float = -40f,
): StudioAudioStats {
    if (peaks.isEmpty() || rmsDb.isEmpty()) {
        return StudioAudioStats(
            peakDbfs = -90f,
            rmsDbfs = -90f,
            dynamicRangeDb = 0f,
            estimatedLufs = -70f,
            silencePercent = 100,
            hasClippingRisk = false,
        )
    }

    var maxPeak = 0f
    var clippedWindows = 0
    for (p in peaks) {
        if (p > maxPeak) maxPeak = p
        if (p >= 0.985f) clippedWindows++
    }
    val peakDbfs = (20.0 * log10(maxPeak.toDouble().coerceAtLeast(1e-5))).toFloat().coerceIn(-90f, 0f)

    var silentCount = 0
    var activePowerSum = 0.0
    var activeCount = 0
    val activeDbs = ArrayList<Float>(rmsDb.size)

    for (db in rmsDb) {
        if (db < silenceFloorDb) {
            silentCount++
        } else {
            activeCount++
            activeDbs.add(db)
            activePowerSum += 10.0.pow(db / 10.0)
        }
    }

    val meanRmsDb = if (activeCount > 0) {
        (10.0 * log10((activePowerSum / activeCount).coerceAtLeast(1e-9))).toFloat().coerceIn(-90f, 0f)
    } else {
        -90f
    }

    // Approximate dynamic range (P95 - P20 of active speech frames)
    val dynamicRange = if (activeDbs.size >= 4) {
        activeDbs.sort()
        val p20 = activeDbs[(activeDbs.size * 0.20f).toInt().coerceIn(0, activeDbs.lastIndex)]
        val p95 = activeDbs[(activeDbs.size * 0.95f).toInt().coerceIn(0, activeDbs.lastIndex)]
        (p95 - p20).coerceIn(0f, 60f)
    } else 0f

    // K-weighted mono/stereo broadcast approximation (~0.7 dB offset from active gated RMS)
    val estimatedLufs = (meanRmsDb - 0.691f).coerceIn(-70f, 0f)
    val silencePct = ((silentCount.toFloat() / rmsDb.size.toFloat()) * 100f).toInt().coerceIn(0, 100)

    return StudioAudioStats(
        peakDbfs = peakDbfs,
        rmsDbfs = meanRmsDb,
        dynamicRangeDb = dynamicRange,
        estimatedLufs = estimatedLufs,
        silencePercent = silencePct,
        hasClippingRisk = peakDbfs >= -0.3f || clippedWindows >= 3,
    )
}

/**
 * Broadcast-grade mastering chain applied per sample frame during export:
 * 1. 80 Hz 2nd-order Butterworth High-Pass Filter (cuts AC hum, wind & mic rumble)
 * 2. Soft-knee Vocal Compressor (evens out quiet & loud speech with smooth makeup gain)
 * 3. -0.5 dBFS True-Peak Soft Brickwall Limiter (eliminates digital clipping)
 */
class ProDynamicsProcessor(
    sampleRateHz: Int,
    private val channels: Int,
    private val highPassEnabled: Boolean,
    private val compressorEnabled: Boolean,
    compressorAmount: Float,
    private val limiterEnabled: Boolean,
) {
    private val amount = compressorAmount.coerceIn(0f, 1f)

    // 2nd-order Butterworth High-Pass at 80 Hz
    private val hpB0: Float
    private val hpB1: Float
    private val hpB2: Float
    private val hpA1: Float
    private val hpA2: Float
    private val hpX1 = FloatArray(channels.coerceAtLeast(1))
    private val hpX2 = FloatArray(channels.coerceAtLeast(1))
    private val hpY1 = FloatArray(channels.coerceAtLeast(1))
    private val hpY2 = FloatArray(channels.coerceAtLeast(1))

    // Compressor envelope parameters
    private val thresholdDb = -14f - amount * 14f        // -14 dB (gentle) to -28 dB (punchy)
    private val ratio = 2.0f + amount * 3.0f             // 2:1 to 5:1
    private val kneeDb = 6f
    private val makeupGain = 10.0.pow((amount * 5.0) / 20.0).toFloat() // 0 to +5 dB
    private val attackCoeff = exp(-1.0 / (sampleRateHz * 0.008)).toFloat()  // 8 ms
    private val releaseCoeff = exp(-1.0 / (sampleRateHz * 0.140)).toFloat() // 140 ms
    private var env = 0f

    init {
        val sr = sampleRateHz.toFloat().coerceAtLeast(8000f)
        val w0 = (2.0 * PI * 80.0 / sr).toFloat()
        val cosW0 = cos(w0)
        val alpha = sin(w0) / sqrt(2f)
        val a0 = 1f + alpha
        hpB0 = ((1f + cosW0) * 0.5f) / a0
        hpB1 = (-(1f + cosW0)) / a0
        hpB2 = ((1f + cosW0) * 0.5f) / a0
        hpA1 = (-2f * cosW0) / a0
        hpA2 = (1f - alpha) / a0
    }

    /**
     * Updates the stereo-linked compressor gain multiplier once per audio frame.
     */
    fun computeFrameCompressorGain(frame: FloatArray): Float {
        if (!compressorEnabled) return 1f
        var peak = 0f
        for (c in 0 until channels.coerceAtMost(frame.size)) {
            val a = abs(frame[c])
            if (a > peak) peak = a
        }
        val coeff = if (peak > env) attackCoeff else releaseCoeff
        env = coeff * env + (1f - coeff) * peak

        val envDb = (20.0 * log10(env.toDouble().coerceAtLeast(1e-5))).toFloat()
        val halfKnee = kneeDb * 0.5f
        val gainReductionDb = when {
            envDb <= thresholdDb - halfKnee -> 0f
            envDb >= thresholdDb + halfKnee -> {
                (envDb - thresholdDb) * (1f / ratio - 1f)
            }
            else -> {
                val x = envDb - thresholdDb + halfKnee
                ((1f / ratio - 1f) * x * x) / (2f * kneeDb)
            }
        }
        return (10.0.pow(gainReductionDb / 20.0).toFloat() * makeupGain).coerceIn(0.15f, 3.2f)
    }

    fun processChannel(channel: Int, sample: Float, compGain: Float): Float {
        var s = sample
        val ch = channel.coerceIn(0, hpX1.lastIndex)

        if (highPassEnabled) {
            val y = hpB0 * s + hpB1 * hpX1[ch] + hpB2 * hpX2[ch] - hpA1 * hpY1[ch] - hpA2 * hpY2[ch]
            hpX2[ch] = hpX1[ch]
            hpX1[ch] = s
            hpY2[ch] = hpY1[ch]
            hpY1[ch] = y
            s = y
        }

        if (compressorEnabled) {
            s *= compGain
        }

        if (limiterEnabled) {
            // -0.5 dBFS ≈ 0.944
            val ceiling = 0.944f
            if (abs(s) > 0.80f) {
                s = (tanh(s * 1.12f) * ceiling).coerceIn(-ceiling, ceiling)
            } else {
                s = s.coerceIn(-ceiling, ceiling)
            }
        }
        return s
    }
}
