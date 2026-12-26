package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlin.math.abs
import kotlin.math.exp
import java.nio.ByteOrder

/**
 * Loads a secondary background music / ambient audio track (via zero-permission SAF Uri),
 * resamples it to match the output sample rate, loops smoothly if shorter than the voice,
 * and applies smooth real-time auto-ducking whenever speech energy rises.
 */
class BackgroundMusicMixer private constructor(
    private val pcmMonoOrStereo: ShortArray,
    private val channels: Int,
    private val sampleRateHz: Int,
    private val baseVolume: Float,
    private val autoDuck: Boolean,
) {
    private val totalFrames = (pcmMonoOrStereo.size / channels).coerceAtLeast(1)
    private var cursorFrame = 0

    // Speech envelope follower for auto-ducking
    private var speechEnv = 0f
    private var duckGain = 1f
    private val envAttack = exp(-1.0 / (sampleRateHz * 0.020)).toFloat()
    private val envRelease = exp(-1.0 / (sampleRateHz * 0.250)).toFloat()
    private val duckAttack = exp(-1.0 / (sampleRateHz * 0.045)).toFloat()
    private val duckRelease = exp(-1.0 / (sampleRateHz * 0.420)).toFloat()

    /**
     * Returns the next BGM sample value (normalized -1..1) for the requested channel and
     * updates the auto-ducking envelope from the current voice frame energy.
     */
    fun advanceFrame(voicePeakAbs: Float): Float {
        val envCoeff = if (voicePeakAbs > speechEnv) envAttack else envRelease
        speechEnv = envCoeff * speechEnv + (1f - envCoeff) * voicePeakAbs

        val targetDuck = if (autoDuck) {
            if (speechEnv > 0.045f) 0.28f else 1.0f
        } else {
            1.0f
        }
        val dCoeff = if (targetDuck < duckGain) duckAttack else duckRelease
        duckGain = dCoeff * duckGain + (1f - dCoeff) * targetDuck
        return duckGain * baseVolume
    }

    fun nextSample(channel: Int): Float {
        val ch = channel.coerceIn(0, channels - 1)
        val idx = (cursorFrame % totalFrames) * channels + ch
        return pcmMonoOrStereo[idx].toFloat() / 32768f
    }

    fun stepCursor() {
        cursorFrame++
        if (cursorFrame >= totalFrames) {
            cursorFrame = 0
        }
    }

    companion object {
        private const val MAX_BGM_SECONDS = 120 // Keep RAM footprint safe (~10-20 MB max)

        fun loadFromUri(
            context: Context,
            uri: Uri,
            targetSampleRateHz: Int,
            targetChannels: Int,
            baseVolume: Float,
            autoDuck: Boolean,
        ): BackgroundMusicMixer? {
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                extractor.setDataSource(context, uri, null)
                var trackIdx = -1
                var format: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                        trackIdx = i
                        format = fmt
                        break
                    }
                }
                if (trackIdx < 0 || format == null) return null

                extractor.selectTrack(trackIdx)
                val mime = format.getString(MediaFormat.KEY_MIME)!!
                var srcSr = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else targetSampleRateHz
                var srcCh = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                } else 2

                codec = MediaCodec.createDecoderByType(mime)
                codec.configure(format, null, null, 0)
                codec.start()

                val outCh = targetChannels.coerceIn(1, 2)
                val maxFrames = targetSampleRateHz * MAX_BGM_SECONDS
                val buffer = ShortArray(minOf(maxFrames * outCh, 44100 * 2 * 60))
                var collected = mutableListOf<Short>()
                val useGrowable = maxFrames * outCh > buffer.size
                var writePos = 0

                val info = MediaCodec.BufferInfo()
                var inDone = false
                var outDone = false
                var phase = 0.0
                var prevL = 0f
                var prevR = 0f
                var framesWritten = 0

                fun pushSample(s: Short) {
                    if (useGrowable) {
                        collected.add(s)
                    } else if (writePos < buffer.size) {
                        buffer[writePos++] = s
                    }
                }

                while (!outDone && framesWritten < maxFrames) {
                    if (!inDone) {
                        val inIdx = codec.dequeueInputBuffer(8_000)
                        if (inIdx >= 0) {
                            val ib = codec.getInputBuffer(inIdx) ?: continue
                            val sz = extractor.readSampleData(ib, 0)
                            if (sz < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sz, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 8_000)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val of = codec.outputFormat
                            if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                srcSr = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                srcCh = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                            }
                        }
                        outIdx >= 0 -> {
                            val ob = codec.getOutputBuffer(outIdx)
                            if (ob != null && info.size > 0) {
                                ob.position(info.offset)
                                ob.limit(info.offset + info.size)
                                val sb = ob.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                val frames = sb.remaining() / srcCh
                                val step = srcSr.toDouble() / targetSampleRateHz.toDouble()
                                for (f in 0 until frames) {
                                    if (framesWritten >= maxFrames) break
                                    val curL = sb.get(f * srcCh).toFloat()
                                    val curR = if (srcCh == 1) curL else sb.get(f * srcCh + 1).toFloat()
                                    if (srcSr == targetSampleRateHz) {
                                        if (outCh == 1) {
                                            pushSample(((curL + curR) * 0.5f).toInt().toShort())
                                        } else {
                                            pushSample(curL.toInt().toShort())
                                            pushSample(curR.toInt().toShort())
                                        }
                                        framesWritten++
                                    } else {
                                        while (phase < 1.0 && framesWritten < maxFrames) {
                                            val l = (prevL + (curL - prevL) * phase).toInt()
                                                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                                            val r = (prevR + (curR - prevR) * phase).toInt()
                                                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                                            if (outCh == 1) {
                                                pushSample(((l + r) / 2).toShort())
                                            } else {
                                                pushSample(l.toShort())
                                                pushSample(r.toShort())
                                            }
                                            framesWritten++
                                            phase += step
                                        }
                                        phase -= 1.0
                                    }
                                    prevL = curL
                                    prevR = curR
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outDone = true
                            }
                        }
                    }
                }

                val finalArray = if (useGrowable) {
                    if (collected.isEmpty()) return null
                    ShortArray(collected.size) { collected[it] }
                } else {
                    if (writePos == 0) return null
                    buffer.copyOf(writePos)
                }

                // Apply tiny 25ms loop edge fade so looping never clicks
                val fadeFrames = ((targetSampleRateHz * 25) / 1000).coerceAtMost(finalArray.size / (outCh * 4))
                if (fadeFrames > 0) {
                    val total = finalArray.size / outCh
                    for (f in 0 until fadeFrames) {
                        val g = f.toFloat() / fadeFrames.toFloat()
                        for (c in 0 until outCh) {
                            val startIdx = f * outCh + c
                            val endIdx = (total - 1 - f) * outCh + c
                            finalArray[startIdx] = (finalArray[startIdx] * g).toInt().toShort()
                            finalArray[endIdx] = (finalArray[endIdx] * g).toInt().toShort()
                        }
                    }
                }

                return BackgroundMusicMixer(
                    pcmMonoOrStereo = finalArray,
                    channels = outCh,
                    sampleRateHz = targetSampleRateHz,
                    baseVolume = baseVolume.coerceIn(0.02f, 0.75f),
                    autoDuck = autoDuck,
                )
            } catch (_: Exception) {
                return null
            } finally {
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                runCatching { extractor.release() }
            }
        }
    }
}
