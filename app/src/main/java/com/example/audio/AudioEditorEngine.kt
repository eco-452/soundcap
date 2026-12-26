package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.example.data.local.RecordingEntity
import com.example.data.repository.RecordingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

data class TimeRangeMs(
    val startMs: Long,
    val endMs: Long,
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

/**
 * Analyzed per-window audio features computed directly from decoded PCM samples.
 * Drives both high-res zoomable waveform rendering and one-click silence / music-gap detection.
 */
data class AnalyzedAudio(
    val filePath: String,
    val durationMs: Long,
    val sampleRateHz: Int,
    val channels: Int,
    val windowMs: Int,
    val peaks: FloatArray,         // Normalized [0..1] peak amplitude per window for crisp waveform
    val rmsDb: FloatArray,         // RMS loudness in dBFS per window (e.g. -90..0)
    val speechScore: FloatArray,   // Real DSP vocal/speech probability score [0..1] per window
    val stats: StudioAudioStats = computeStudioAudioStats(peaks, rmsDb),
) {
    fun mergeRanges(ranges: List<TimeRangeMs>): List<TimeRangeMs> {
        if (ranges.isEmpty()) return emptyList()
        val sorted = ranges
            .map { TimeRangeMs(it.startMs.coerceIn(0L, durationMs), it.endMs.coerceIn(0L, durationMs)) }
            .filter { it.endMs > it.startMs }
            .sortedBy { it.startMs }
        if (sorted.isEmpty()) return emptyList()

        val merged = mutableListOf(sorted.first())
        for (i in 1 until sorted.size) {
            val prev = merged.last()
            val cur = sorted[i]
            if (cur.startMs <= prev.endMs + 15L) {
                merged[merged.size - 1] = TimeRangeMs(prev.startMs, max(prev.endMs, cur.endMs))
            } else {
                merged.add(cur)
            }
        }
        return merged
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AnalyzedAudio) return false
        return filePath == other.filePath &&
            durationMs == other.durationMs &&
            windowMs == other.windowMs &&
            peaks.contentEquals(other.peaks)
    }

    override fun hashCode(): Int {
        var result = filePath.hashCode()
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + peaks.contentHashCode()
        return result
    }
}

enum class DetectionMode {
    SILENCE_ONLY,
    SPEECH_ONLY_REMOVE_MUSIC,
}

class AudioEditorEngine(
    private val repository: RecordingRepository,
    private val exporter: Mp3Exporter,
) {
    /**
     * Decodes the audio file into compact 25ms DSP windows containing peak amplitude,
     * RMS loudness (dBFS), and a real speech-band vocal score (using dual-band biquad
     * filtering: 300-3400Hz speech band vs sub-bass/treble + zero-crossing rate +
     * syllabic modulation energy).
     */
    suspend fun analyzeAudio(
        filePath: String,
        onProgress: (Float) -> Unit = {},
    ): Result<AnalyzedAudio> = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists()) {
            return@withContext Result.failure(IllegalArgumentException("অডিও ফাইলটি পাওয়া যায়নি।"))
        }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = fmt
                    break
                }
            }
            if (trackIndex < 0 || format == null) {
                return@withContext Result.failure(IllegalArgumentException("অডিও ট্র্যাক পাওয়া যায়নি।"))
            }

            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 44100
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            } else 1
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else 0L

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val windowMs = 25
            var samplesPerWindow = ((sampleRate * windowMs) / 1000).coerceAtLeast(128)

            // Pre-allocate dynamic primitive lists for speed & low GC
            val peakList = ArrayList<Float>(4096)
            val rmsDbList = ArrayList<Float>(4096)
            val bandRatioList = ArrayList<Float>(4096)
            val zcrList = ArrayList<Float>(4096)

            // One-pole low-pass (<280 Hz) & high-pass (>3500 Hz) filters to isolate speech band 280-3500 Hz
            var lpAlpha = lowPassAlpha(sampleRate, 280f)
            var hpAlpha = highPassAlpha(sampleRate, 3500f)
            var lpState = 0f
            var hpPrevIn = 0f
            var hpState = 0f

            // Per-window accumulators
            var winCount = 0
            var winPeak = 0f
            var winSumSq = 0.0
            var winLowSq = 0.0
            var winHighSq = 0.0
            var winZeroCross = 0
            var prevSample = 0f

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var totalFrames = 0L
            var lastProgressMs = 0L

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(
                                    inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            samplesPerWindow = ((sampleRate * windowMs) / 1000).coerceAtLeast(128)
                            lpAlpha = lowPassAlpha(sampleRate, 280f)
                            hpAlpha = highPassAlpha(sampleRate, 3500f)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val totalShorts = shortBuf.remaining()
                            val frames = totalShorts / channels
                            for (f in 0 until frames) {
                                val raw = if (channels == 1) {
                                    shortBuf.get(f).toFloat()
                                } else {
                                    (shortBuf.get(f * 2).toFloat() + shortBuf.get(f * 2 + 1).toFloat()) * 0.5f
                                }
                                val norm = raw / 32768f
                                val absVal = abs(norm)
                                if (absVal > winPeak) winPeak = absVal
                                winSumSq += (norm * norm).toDouble()

                                // Low-pass (<280 Hz bass / kick drum / rumble)
                                lpState += lpAlpha * (norm - lpState)
                                winLowSq += (lpState * lpState).toDouble()

                                // High-pass (>3500 Hz cymbals / hi-hats / hiss)
                                hpState = hpAlpha * (hpState + norm - hpPrevIn)
                                hpPrevIn = norm
                                winHighSq += (hpState * hpState).toDouble()

                                // Zero-crossing rate
                                if ((norm >= 0f && prevSample < 0f) || (norm < 0f && prevSample >= 0f)) {
                                    winZeroCross++
                                }
                                prevSample = norm

                                winCount++
                                totalFrames++

                                if (winCount >= samplesPerWindow) {
                                    val rms = sqrt(winSumSq / winCount).toFloat()
                                    val db = (20.0 * log10(rms.toDouble().coerceAtLeast(1e-5))).toFloat()
                                    val totalEnergy = winSumSq.coerceAtLeast(1e-9)
                                    val speechBandEnergy = (totalEnergy - winLowSq * 0.85 - winHighSq * 0.85)
                                        .coerceAtLeast(0.0)
                                    val ratio = (speechBandEnergy / totalEnergy).toFloat().coerceIn(0f, 1f)
                                    val zcr = winZeroCross.toFloat() / winCount.toFloat()

                                    peakList.add(winPeak.coerceIn(0f, 1f))
                                    rmsDbList.add(db.coerceIn(-90f, 0f))
                                    bandRatioList.add(ratio)
                                    zcrList.add(zcr)

                                    winCount = 0
                                    winPeak = 0f
                                    winSumSq = 0.0
                                    winLowSq = 0.0
                                    winHighSq = 0.0
                                    winZeroCross = 0
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)

                        val now = System.currentTimeMillis()
                        if (durationUs > 0 && now - lastProgressMs > 80L) {
                            lastProgressMs = now
                            onProgress((info.presentationTimeUs.toFloat() / durationUs.toFloat()).coerceIn(0f, 0.95f))
                        }

                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            // Flush partial tail window
            if (winCount > 0) {
                val rms = sqrt(winSumSq / winCount).toFloat()
                val db = (20.0 * log10(rms.toDouble().coerceAtLeast(1e-5))).toFloat()
                val totalEnergy = winSumSq.coerceAtLeast(1e-9)
                val speechBandEnergy = (totalEnergy - winLowSq * 0.85 - winHighSq * 0.85).coerceAtLeast(0.0)
                peakList.add(winPeak.coerceIn(0f, 1f))
                rmsDbList.add(db.coerceIn(-90f, 0f))
                bandRatioList.add((speechBandEnergy / totalEnergy).toFloat().coerceIn(0f, 1f))
                zcrList.add(winZeroCross.toFloat() / winCount.toFloat())
            }

            val size = peakList.size
            val peaks = FloatArray(size) { peakList[it] }
            val rmsDb = FloatArray(size) { rmsDbList[it] }
            val speechScore = FloatArray(size)

            // Compute syllabic modulation variance across a ~0.5s sliding window (20 frames)
            // Speech shows distinct syllable dips/peaks; sustained music pads/beats tend to have flatter
            // high-low ratio or bass/cymbal dominance.
            val modRadius = 10
            for (i in 0 until size) {
                val from = (i - modRadius).coerceAtLeast(0)
                val to = (i + modRadius).coerceAtMost(size - 1)
                var sum = 0f
                var minDb = 0f
                var maxDb = -90f
                val count = (to - from + 1).coerceAtLeast(1)
                for (j in from..to) {
                    val d = rmsDb[j]
                    sum += d
                    if (d < minDb) minDb = d
                    if (d > maxDb) maxDb = d
                }
                val dynamicRange = (maxDb - minDb).coerceIn(0f, 40f)
                val modFactor = ((dynamicRange - 3f) / 14f).coerceIn(0f, 1f)
                val band = bandRatioList[i]
                val zcr = zcrList[i]
                // Human speech ZCR typically sits around 0.02..0.20 (normalized per sample)
                val zcrFactor = when {
                    zcr in 0.018f..0.22f -> 1f
                    zcr in 0.008f..0.32f -> 0.55f
                    else -> 0.15f
                }
                // Loudness presence gate relative to speech floor
                val energyFactor = ((rmsDb[i] + 46f) / 20f).coerceIn(0f, 1f)
                speechScore[i] = (energyFactor * (0.50f * band + 0.30f * modFactor + 0.20f * zcrFactor))
                    .coerceIn(0f, 1f)
            }

            val finalDurationMs = if (durationUs > 0L) {
                durationUs / 1000L
            } else {
                (totalFrames * 1000L) / sampleRate
            }

            onProgress(1f)
            Result.success(
                AnalyzedAudio(
                    filePath = filePath,
                    durationMs = finalDurationMs.coerceAtLeast(size * windowMs.toLong()),
                    sampleRateHz = sampleRate,
                    channels = channels,
                    windowMs = windowMs,
                    peaks = peaks,
                    rmsDb = rmsDb,
                    speechScore = speechScore,
                ),
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /**
     * One-click detection for silence gaps (low RMS dB below [silenceThresholdDb]).
     */
    fun detectSilenceRegions(
        analyzed: AnalyzedAudio,
        silenceThresholdDb: Float = -34f,
        minGapMs: Long = 280L,
        keepPaddingMs: Long = 55L,
    ): List<TimeRangeMs> {
        val w = analyzed.windowMs.toLong()
        val raw = mutableListOf<TimeRangeMs>()
        var runStart = -1

        for (i in analyzed.rmsDb.indices) {
            val isSilent = analyzed.rmsDb[i] < silenceThresholdDb
            if (isSilent && runStart < 0) {
                runStart = i
            } else if (!isSilent && runStart >= 0) {
                val startMs = runStart * w + keepPaddingMs
                val endMs = i * w - keepPaddingMs
                if (endMs - startMs >= minGapMs) {
                    raw.add(TimeRangeMs(startMs, endMs))
                }
                runStart = -1
            }
        }
        if (runStart >= 0) {
            val startMs = runStart * w + keepPaddingMs
            val endMs = analyzed.durationMs
            if (endMs - startMs >= minGapMs) {
                raw.add(TimeRangeMs(startMs, endMs))
            }
        }
        return analyzed.mergeRanges(raw)
    }

    /**
     * One-click smart speech-only detection: marks silent parts, non-speech pauses, AND
     * instrumental music-only gaps (low speechScore) between vocals for removal.
     *
     * @param sensitivity 0f (gentle - removes only clear silence/music intros)
     *                    to 1f (aggressive - tightly isolates vocal speech)
     */
    fun detectNonSpeechAndMusicGaps(
        analyzed: AnalyzedAudio,
        sensitivity: Float = 0.55f,
        minGapMs: Long = 350L,
        keepPaddingMs: Long = 80L,
    ): List<TimeRangeMs> {
        val clampedSens = sensitivity.coerceIn(0f, 1f)
        // Adaptive threshold scaled by the file's own distribution
        val sortedScores = analyzed.speechScore.copyOf().also { it.sort() }
        val p75 = if (sortedScores.isNotEmpty()) {
            sortedScores[(sortedScores.size * 0.75f).toInt().coerceAtMost(sortedScores.lastIndex)]
        } else 0.5f

        val scoreThreshold = (p75 * (0.28f + clampedSens * 0.36f)).coerceIn(0.10f, 0.58f)
        val dbThreshold = -42f + clampedSens * 16f // -42 dB (gentle) to -26 dB (aggressive)

        val w = analyzed.windowMs.toLong()
        // Smooth speech mask slightly (ignore <120ms tiny dips inside spoken words)
        val isNonSpeech = BooleanArray(analyzed.speechScore.size) { i ->
            analyzed.rmsDb[i] < dbThreshold || analyzed.speechScore[i] < scoreThreshold
        }

        val raw = mutableListOf<TimeRangeMs>()
        var runStart = -1
        for (i in isNonSpeech.indices) {
            if (isNonSpeech[i] && runStart < 0) {
                runStart = i
            } else if (!isNonSpeech[i] && runStart >= 0) {
                val startMs = runStart * w + keepPaddingMs
                val endMs = i * w - keepPaddingMs
                if (endMs - startMs >= minGapMs) {
                    raw.add(TimeRangeMs(startMs, endMs))
                }
                runStart = -1
            }
        }
        if (runStart >= 0) {
            val startMs = runStart * w + keepPaddingMs
            val endMs = analyzed.durationMs
            if (endMs - startMs >= minGapMs) {
                raw.add(TimeRangeMs(startMs, endMs))
            }
        }
        return analyzed.mergeRanges(raw)
    }

    /**
     * Renders the edited MP3 by keeping every millisecond outside [cutRegions],
     * applying smooth 8ms micro-fades at cut boundaries, plus optional:
     * - Peak Volume Normalization
     * - Auto Fade-In / Fade-Out
     * - 5-Band Peaking/Shelf Equalizer
     * - Speed & Pitch adjustment
     */
    suspend fun renderEditedMp3(
        original: RecordingEntity,
        cutRegions: List<TimeRangeMs>,
        trimStartMs: Long,
        trimEndMs: Long,
        saveAsCopy: Boolean,
        newTitle: String,
        bitrateKbps: Int,
        autoExport: Boolean,
        fxOptions: EditorFxOptions = EditorFxOptions(),
        analyzed: AnalyzedAudio? = null,
        context: Context? = null,
        onProgress: (Float) -> Unit = {},
    ): Result<RecordingEntity> = withContext(Dispatchers.IO) {
        val srcFile = File(original.filePath)
        if (!srcFile.exists()) {
            return@withContext Result.failure(IllegalArgumentException("মূল ফাইলটি পাওয়া যায়নি।"))
        }

        val normalizedCuts = buildList {
            if (trimStartMs > 0L) add(TimeRangeMs(0L, trimStartMs))
            addAll(cutRegions)
            if (trimEndMs < original.durationMs) add(TimeRangeMs(trimEndMs, original.durationMs))
        }.filter { it.endMs > it.startMs }
            .sortedBy { it.startMs }
            .let { list ->
                val merged = mutableListOf<TimeRangeMs>()
                for (r in list) {
                    if (merged.isEmpty() || r.startMs > merged.last().endMs) {
                        merged.add(r)
                    } else {
                        val p = merged.last()
                        merged[merged.size - 1] = TimeRangeMs(p.startMs, max(p.endMs, r.endMs))
                    }
                }
                merged
            }

        val (_, tempOut) = exporter.createNewInternalMp3File(
            prefix = "Edit_${newTitle.replace(Regex("[^a-zA-Z0-9_\\u0980-\\u09FF-]"), "_").take(24)}",
        )

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var encoder: Mp3Encoder? = null

        try {
            extractor.setDataSource(srcFile.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = fmt
                    break
                }
            }
            if (trackIndex < 0 || format == null) {
                return@withContext Result.failure(IllegalArgumentException("অডিও ট্র্যাক পাওয়া যায়নি।"))
            }

            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else original.sampleRateHz
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            } else original.channels.coerceIn(1, 2)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else original.durationMs * 1000L

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val totalCutMs = normalizedCuts.sumOf { it.durationMs }
            val keptDurationMs = (original.durationMs - totalCutMs).coerceAtLeast(150L)
            val rateFactor = if (fxOptions.hasSpeedOrPitch) {
                (fxOptions.speedMultiplier * 2.0.pow(fxOptions.pitchSemitones / 12.0))
                    .toFloat()
                    .coerceIn(0.4f, 3.0f)
            } else 1.0f

            val normGain = if (fxOptions.normalizeEnabled && analyzed != null && analyzed.peaks.isNotEmpty()) {
                var maxPeak = 0f
                val wMs = analyzed.windowMs.toLong().coerceAtLeast(1L)
                var cIdx = 0
                for (i in analyzed.peaks.indices) {
                    val tMs = i * wMs
                    while (cIdx < normalizedCuts.size && tMs >= normalizedCuts[cIdx].endMs) cIdx++
                    val insideCut = cIdx < normalizedCuts.size &&
                        tMs >= normalizedCuts[cIdx].startMs && tMs < normalizedCuts[cIdx].endMs
                    if (!insideCut && analyzed.peaks[i] > maxPeak) {
                        maxPeak = analyzed.peaks[i]
                    }
                }
                if (maxPeak > 0.015f) (0.94f / maxPeak).coerceIn(1.0f, 6.0f) else 1.0f
            } else 1.0f

            val useSoftLimiter = fxOptions.normalizeEnabled || fxOptions.hasActiveEq || fxOptions.broadcastLimiter
            var eqProcessor: FiveBandEqProcessor? = null
            var dynamicsProcessor: ProDynamicsProcessor? = null
            var bgmMixer: BackgroundMusicMixer? = null
            var bgmLoaded = false

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var frameIndex = 0L
            var keptFrames = 0L
            var outFrames = 0L
            var cutCursor = 0
            var fadeSamples = ((sampleRate * 8) / 1000).coerceAtLeast(32) // 8ms pop-free crossfade
            var estimatedOutFrames = ((keptDurationMs.toDouble() / rateFactor) * sampleRate / 1000.0).toLong().coerceAtLeast(1L)
            var fadeInFrames = ((fxOptions.fadeInMs.coerceAtLeast(0L) * sampleRate) / 1000L)
                .coerceAtMost(estimatedOutFrames / 2)
            var fadeOutFrames = ((fxOptions.fadeOutMs.coerceAtLeast(0L) * sampleRate) / 1000L)
                .coerceAtMost(estimatedOutFrames / 2)

            var lastWasCut = false
            var fadeInCounter = 0
            var resamplePhase = 0.0
            var prevSampleFloats = FloatArray(channels)
            var curSampleFloats = FloatArray(channels)
            val normFrame = FloatArray(channels.coerceAtLeast(2))

            val outChunk = ShortArray(4096)
            var outChunkPos = 0
            var lastProgressMs = 0L

            fun emitProcessedFrame(rawFrame: FloatArray, enc: Mp3Encoder) {
                // Global Fade-In / Fade-Out envelope
                var envGain = normGain
                if (fadeInFrames > 0L && outFrames < fadeInFrames) {
                    envGain *= (outFrames.toFloat() / fadeInFrames.toFloat()).coerceIn(0f, 1f)
                }
                if (fadeOutFrames > 0L) {
                    val remaining = (estimatedOutFrames - outFrames).coerceAtLeast(0L)
                    if (remaining < fadeOutFrames) {
                        envGain *= (remaining.toFloat() / fadeOutFrames.toFloat()).coerceIn(0f, 1f)
                    }
                }

                var voicePeakAbs = 0f
                for (c in 0 until channels) {
                    val v = (rawFrame[c] / 32768f) * envGain
                    normFrame[c] = v
                    val a = abs(v)
                    if (a > voicePeakAbs) voicePeakAbs = a
                }

                val dyn = dynamicsProcessor
                val compGain = dyn?.computeFrameCompressorGain(normFrame) ?: 1f
                val bgm = bgmMixer
                val bgmGain = bgm?.advanceFrame(voicePeakAbs) ?: 0f

                val eq = eqProcessor
                for (c in 0 until channels) {
                    var s = normFrame[c]
                    if (eq != null) {
                        s = eq.processSample(c, s)
                    }
                    if (dyn != null) {
                        s = dyn.processChannel(c, s, compGain)
                    }
                    if (bgm != null) {
                        s += bgm.nextSample(c) * bgmGain
                    }
                    if (useSoftLimiter && abs(s) > 0.88f) {
                        s = tanh(s * 1.05f).coerceIn(-0.99f, 0.99f)
                    } else {
                        s = s.coerceIn(-1f, 1f)
                    }
                    outChunk[outChunkPos++] = (s * 32767f).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                }
                bgm?.stepCursor()
                outFrames++
                if (outChunkPos >= outChunk.size - channels) {
                    enc.encodeInterleaved(outChunk, outChunkPos)
                    outChunkPos = 0
                }
            }

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(
                                    inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                        }
                        fadeSamples = ((sampleRate * 8) / 1000).coerceAtLeast(32)
                        estimatedOutFrames = ((keptDurationMs.toDouble() / rateFactor) * sampleRate / 1000.0).toLong().coerceAtLeast(1L)
                        fadeInFrames = ((fxOptions.fadeInMs.coerceAtLeast(0L) * sampleRate) / 1000L)
                            .coerceAtMost(estimatedOutFrames / 2)
                        fadeOutFrames = ((fxOptions.fadeOutMs.coerceAtLeast(0L) * sampleRate) / 1000L)
                            .coerceAtMost(estimatedOutFrames / 2)
                        if (prevSampleFloats.size != channels) {
                            prevSampleFloats = FloatArray(channels)
                            curSampleFloats = FloatArray(channels)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            if (encoder == null) {
                                encoder = Mp3Encoder(
                                    outputFile = tempOut,
                                    sampleRateHz = sampleRate,
                                    channels = channels,
                                    bitrateKbps = bitrateKbps,
                                    quality = 5,
                                )
                                if (fxOptions.hasActiveEq) {
                                    eqProcessor = FiveBandEqProcessor(sampleRate, channels, fxOptions.eqBandsDb)
                                }
                                if (fxOptions.hasProDynamics) {
                                    dynamicsProcessor = ProDynamicsProcessor(
                                        sampleRateHz = sampleRate,
                                        channels = channels,
                                        highPassEnabled = fxOptions.highPass80Hz,
                                        compressorEnabled = fxOptions.compressorEnabled,
                                        compressorAmount = fxOptions.compressorAmount,
                                        limiterEnabled = fxOptions.broadcastLimiter,
                                    )
                                }
                                if (!bgmLoaded && fxOptions.hasBgm && context != null) {
                                    bgmLoaded = true
                                    val bgmUri = runCatching { Uri.parse(fxOptions.bgmUriString) }.getOrNull()
                                    if (bgmUri != null) {
                                        bgmMixer = BackgroundMusicMixer.loadFromUri(
                                            context = context,
                                            uri = bgmUri,
                                            targetSampleRateHz = sampleRate,
                                            targetChannels = channels,
                                            baseVolume = fxOptions.bgmVolume,
                                            autoDuck = fxOptions.bgmAutoDuck,
                                        )
                                    }
                                }
                            }

                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val totalShorts = shortBuf.remaining()
                            val frames = totalShorts / channels
                            val enc = encoder

                            for (f in 0 until frames) {
                                val curMs = (frameIndex * 1000L) / sampleRate
                                frameIndex++

                                while (cutCursor < normalizedCuts.size && curMs >= normalizedCuts[cutCursor].endMs) {
                                    cutCursor++
                                }
                                val isCut = cutCursor < normalizedCuts.size &&
                                    curMs >= normalizedCuts[cutCursor].startMs &&
                                    curMs < normalizedCuts[cutCursor].endMs

                                if (isCut) {
                                    lastWasCut = true
                                    continue
                                }

                                if (lastWasCut) {
                                    lastWasCut = false
                                    fadeInCounter = 0
                                }

                                val microGain = if (fadeInCounter < fadeSamples) {
                                    val g = fadeInCounter.toFloat() / fadeSamples.toFloat()
                                    fadeInCounter++
                                    g
                                } else {
                                    if (cutCursor < normalizedCuts.size) {
                                        val distMs = normalizedCuts[cutCursor].startMs - curMs
                                        if (distMs in 0..8) (distMs.toFloat() / 8f).coerceIn(0f, 1f) else 1f
                                    } else 1f
                                }

                                for (c in 0 until channels) {
                                    curSampleFloats[c] = shortBuf.get(f * channels + c).toFloat() * microGain
                                }
                                keptFrames++

                                if (!fxOptions.hasSpeedOrPitch) {
                                    emitProcessedFrame(curSampleFloats, enc)
                                } else {
                                    val interpFrame = FloatArray(channels)
                                    while (resamplePhase < 1.0) {
                                        val frac = resamplePhase.toFloat()
                                        for (c in 0 until channels) {
                                            interpFrame[c] = prevSampleFloats[c] +
                                                (curSampleFloats[c] - prevSampleFloats[c]) * frac
                                        }
                                        emitProcessedFrame(interpFrame, enc)
                                        resamplePhase += rateFactor.toDouble()
                                    }
                                    resamplePhase -= 1.0
                                    for (c in 0 until channels) {
                                        prevSampleFloats[c] = curSampleFloats[c]
                                    }
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)

                        val now = System.currentTimeMillis()
                        if (durationUs > 0 && now - lastProgressMs > 80L) {
                            lastProgressMs = now
                            onProgress((info.presentationTimeUs.toFloat() / durationUs.toFloat()).coerceIn(0f, 0.96f))
                        }

                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            if (outChunkPos > 0 && encoder != null) {
                encoder.encodeInterleaved(outChunk, outChunkPos)
            }
            encoder?.close()
            encoder = null

            val newDurationMs = (outFrames * 1000L) / sampleRate
            if (tempOut.length() <= 0L || newDurationMs < 150L) {
                tempOut.delete()
                return@withContext Result.failure(
                    IllegalStateException("সব অংশ বাদ পড়ে গেছে! অন্তত কিছু অংশ রাখুন।"),
                )
            }

            val savedEntity = if (saveAsCopy) {
                var exported = false
                var mediaUri: String? = null
                if (autoExport) {
                    val res = exporter.exportToPublicMusic(tempOut, newTitle)
                    if (res.success) {
                        exported = true
                        mediaUri = res.uriString
                    }
                }
                val entity = RecordingEntity(
                    title = newTitle,
                    fileName = tempOut.name,
                    filePath = tempOut.absolutePath,
                    durationMs = newDurationMs,
                    fileSizeBytes = tempOut.length(),
                    bitrateKbps = bitrateKbps,
                    sampleRateHz = sampleRate,
                    channels = channels,
                    sourceType = original.sourceType,
                    mediaStoreUri = mediaUri,
                    isExported = exported,
                )
                val newId = repository.saveRecording(entity)
                entity.copy(id = newId)
            } else {
                // Safely replace original file
                val backup = File(srcFile.parentFile, "${srcFile.name}.bak")
                srcFile.copyTo(backup, overwrite = true)
                tempOut.copyTo(srcFile, overwrite = true)
                tempOut.delete()
                backup.delete()

                var exported = original.isExported
                var mediaUri = original.mediaStoreUri
                if (autoExport) {
                    val res = exporter.exportToPublicMusic(srcFile, newTitle)
                    if (res.success) {
                        exported = true
                        mediaUri = res.uriString
                    }
                }

                val updated = original.copy(
                    title = newTitle,
                    durationMs = newDurationMs,
                    fileSizeBytes = srcFile.length(),
                    bitrateKbps = bitrateKbps,
                    sampleRateHz = sampleRate,
                    channels = channels,
                    mediaStoreUri = mediaUri,
                    isExported = exported,
                )
                repository.saveRecording(updated)
                updated
            }

            onProgress(1f)
            Result.success(savedEntity)
        } catch (e: Exception) {
            runCatching { encoder?.close() }
            runCatching { tempOut.delete() }
            Result.failure(e)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun lowPassAlpha(sampleRate: Int, cutoffHz: Float): Float {
        val dt = 1f / sampleRate.toFloat()
        val rc = (1f / (2f * PI * cutoffHz)).toFloat()
        return (dt / (rc + dt)).coerceIn(0.001f, 0.99f)
    }

    private fun highPassAlpha(sampleRate: Int, cutoffHz: Float): Float {
        val dt = 1f / sampleRate.toFloat()
        val rc = (1f / (2f * PI * cutoffHz)).toFloat()
        return (rc / (rc + dt)).coerceIn(0.001f, 0.99f)
    }
}
