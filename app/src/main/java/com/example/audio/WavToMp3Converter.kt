package com.example.audio

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class DecodedWavPcm(
    val samples: ShortArray,
    val sampleRateHz: Int,
    val channels: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DecodedWavPcm) return false
        return sampleRateHz == other.sampleRateHz &&
            channels == other.channels &&
            samples.contentEquals(other.samples)
    }

    override fun hashCode(): Int {
        var result = samples.contentHashCode()
        result = 31 * result + sampleRateHz
        result = 31 * result + channels
        return result
    }
}

/**
 * Parses WAV (RIFF/WAVE 16-bit PCM) returned by Gemini 3.8 TTS or Android TextToSpeech,
 * splits long Bengali/English scripts cleanly on sentence boundaries, and encodes the
 * stitched PCM stream into a high-quality MP3 using jump3r (LAME).
 */
object WavToMp3Converter {

    private const val DEFAULT_TTS_SAMPLE_RATE = 24000
    private const val DEFAULT_TTS_CHANNELS = 1

    /**
     * Parses a complete RIFF/WAVE byte array (scanning past any extra chunks like LIST/INFO)
     * into 16-bit signed PCM samples. If no RIFF/WAVE header is present, treats the bytes as
     * headerless little-endian 16-bit mono PCM at 24 kHz.
     */
    fun parseWavPcm16(bytes: ByteArray): DecodedWavPcm {
        if (bytes.size >= 44 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'A'.code.toByte() &&
            bytes[10] == 'V'.code.toByte() &&
            bytes[11] == 'E'.code.toByte()
        ) {
            var sampleRate = DEFAULT_TTS_SAMPLE_RATE
            var channels = DEFAULT_TTS_CHANNELS
            var bitsPerSample = 16
            var dataStart = -1
            var dataSize = 0

            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            var pos = 12
            while (pos + 8 <= bytes.size) {
                val id = String(bytes, pos, 4, Charsets.US_ASCII)
                val chunkSize = buf.getInt(pos + 4)
                val payloadStart = pos + 8
                if (chunkSize < 0) break

                when (id) {
                    "fmt " -> {
                        if (payloadStart + 16 <= bytes.size) {
                            channels = buf.getShort(payloadStart + 2).toInt().coerceIn(1, 2)
                            sampleRate = buf.getInt(payloadStart + 4).coerceIn(8000, 96000)
                            bitsPerSample = buf.getShort(payloadStart + 14).toInt()
                        }
                    }
                    "data" -> {
                        dataStart = payloadStart
                        dataSize = chunkSize.coerceAtMost(bytes.size - payloadStart).coerceAtLeast(0)
                        break
                    }
                }
                val paddedSize = chunkSize + (chunkSize and 1)
                val nextPos = payloadStart + paddedSize
                if (nextPos <= pos || nextPos > bytes.size) break
                pos = nextPos
            }

            if (dataStart >= 0 && dataSize >= 2 && bitsPerSample == 16) {
                val sampleCount = dataSize / 2
                val samples = ShortArray(sampleCount)
                val pcmBuf = ByteBuffer.wrap(bytes, dataStart, sampleCount * 2)
                    .order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until sampleCount) {
                    samples[i] = pcmBuf.short
                }
                return DecodedWavPcm(samples = samples, sampleRateHz = sampleRate, channels = channels)
            }
        }

        // Fallback: headerless 16-bit little-endian PCM (e.g. streaming audio/l16)
        val sampleCount = bytes.size / 2
        val samples = ShortArray(sampleCount)
        if (sampleCount > 0) {
            val pcmBuf = ByteBuffer.wrap(bytes, 0, sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until sampleCount) {
                samples[i] = pcmBuf.short
            }
        }
        return DecodedWavPcm(
            samples = samples,
            sampleRateHz = DEFAULT_TTS_SAMPLE_RATE,
            channels = DEFAULT_TTS_CHANNELS,
        )
    }

    /**
     * Splits a long Bengali or English voiceover script into natural chunks without cutting
     * words mid-sentence, prioritizing paragraph breaks and Bengali danda ('।').
     */
    fun splitScriptIntoChunks(script: String, maxChars: Int = 1800): List<String> {
        val cleaned = script.replace("\r\n", "\n").trim()
        if (cleaned.isEmpty()) return emptyList()
        if (cleaned.length <= maxChars) return listOf(cleaned)

        val chunks = mutableListOf<String>()
        var remaining = cleaned
        while (remaining.isNotEmpty()) {
            if (remaining.length <= maxChars) {
                chunks.add(remaining)
                break
            }
            val window = remaining.substring(0, maxChars)
            val splitAt = listOf(
                window.lastIndexOf("\n\n"),
                window.lastIndexOf('\n'),
                window.lastIndexOf('।'),
                window.lastIndexOf('.'),
                window.lastIndexOf('?'),
                window.lastIndexOf('!'),
                window.lastIndexOf(' '),
            ).firstOrNull { it >= maxChars / 3 } ?: maxChars

            val inclusiveEnd = if (splitAt < maxChars &&
                remaining[splitAt] in charArrayOf('।', '.', '?', '!')
            ) {
                splitAt + 1
            } else {
                splitAt
            }

            val piece = remaining.substring(0, inclusiveEnd).trim()
            if (piece.isNotEmpty()) chunks.add(piece)
            remaining = remaining.substring(inclusiveEnd).trim()
        }
        return chunks
    }

    /**
     * Encodes one or more decoded PCM segments into a single studio-quality MP3 file.
     * Inserts a short silence pause between segments so stitched chunks sound natural, and
     * optionally applies the Pro broadcast mastering chain (80 Hz HPF, vocal compressor,
     * -0.5 dBFS soft limiter, and -1.0 dBFS peak normalization).
     * Returns total duration in milliseconds.
     */
    fun encodePcmChunksToMp3(
        chunks: List<DecodedWavPcm>,
        outputFile: File,
        bitrateKbps: Int = 192,
        pauseMs: Int = 180,
        applyBroadcastMastering: Boolean = false,
    ): Long {
        require(chunks.isNotEmpty()) { "No audio chunks to encode." }
        val targetRate = chunks.first().sampleRateHz.coerceIn(16000, 48000)
        val targetChannels = chunks.first().channels.coerceIn(1, 2)
        val frameStep = 4096 * targetChannels

        // Stitch & normalize first when broadcast mastering is requested
        val stitchedChunks = if (applyBroadcastMastering) {
            chunks.map { chunk ->
                val norm = if (chunk.sampleRateHz == targetRate && chunk.channels == targetChannels) {
                    chunk.samples
                } else {
                    resampleAndMatchChannels(chunk, targetRate, targetChannels)
                }
                DecodedWavPcm(norm, targetRate, targetChannels)
            }
        } else {
            chunks
        }

        val finalChunks = if (applyBroadcastMastering) {
            val masteredList = masterChunksForBroadcast(stitchedChunks, targetRate, targetChannels)
            masteredList.map { DecodedWavPcm(it, targetRate, targetChannels) }
        } else {
            stitchedChunks
        }

        var totalFramesWritten = 0L
        val encoder = Mp3Encoder(
            outputFile = outputFile,
            sampleRateHz = targetRate,
            channels = targetChannels,
            bitrateKbps = bitrateKbps.coerceIn(64, 320),
            quality = 2, // Highest LAME quality for clean studio voiceover output
        )

        encoder.use { enc ->
            finalChunks.forEachIndexed { idx, chunk ->
                val normalized = if (chunk.sampleRateHz == targetRate && chunk.channels == targetChannels) {
                    chunk.samples
                } else {
                    resampleAndMatchChannels(chunk, targetRate, targetChannels)
                }

                var offset = 0
                while (offset < normalized.size) {
                    val count = (normalized.size - offset).coerceAtMost(frameStep)
                    val slice = if (offset == 0 && count == normalized.size) {
                        normalized
                    } else {
                        normalized.copyOfRange(offset, offset + count)
                    }
                    enc.encodeInterleaved(slice, count)
                    totalFramesWritten += count / targetChannels
                    offset += count
                }

                if (idx < finalChunks.lastIndex && pauseMs > 0) {
                    val silenceFrames = (targetRate * pauseMs) / 1000
                    val silence = ShortArray(silenceFrames * targetChannels)
                    enc.encodeInterleaved(silence, silence.size)
                    totalFramesWritten += silenceFrames
                }
            }
        }

        return (totalFramesWritten * 1000L) / targetRate.coerceAtLeast(1)
    }

    /**
     * Runs the broadcast mastering chain across sequential speech chunks with continuous
     * filter/compressor state and smooth -1.0 dBFS peak normalization.
     */
    fun masterChunksForBroadcast(
        chunks: List<DecodedWavPcm>,
        sampleRateHz: Int,
        channels: Int,
    ): List<ShortArray> {
        val processor = ProDynamicsProcessor(
            sampleRateHz = sampleRateHz,
            channels = channels,
            highPassEnabled = true,
            compressorEnabled = true,
            compressorAmount = 0.42f,
            limiterEnabled = true,
        )
        val frame = FloatArray(channels)
        val floatChunks = chunks.map { chunk ->
            val src = chunk.samples
            val frames = src.size / channels.coerceAtLeast(1)
            val dst = FloatArray(frames * channels)
            for (f in 0 until frames) {
                val base = f * channels
                for (c in 0 until channels) {
                    frame[c] = src[base + c] / 32768f
                }
                val compGain = processor.computeFrameCompressorGain(frame)
                for (c in 0 until channels) {
                    dst[base + c] = processor.processChannel(c, frame[c], compGain)
                }
            }
            dst
        }

        // Peak normalize to -1.0 dBFS (~0.891) capped at +10 dB gain
        var peak = 0f
        for (arr in floatChunks) {
            for (v in arr) {
                val a = kotlin.math.abs(v)
                if (a > peak) peak = a
            }
        }
        val gain = if (peak > 1e-4f) {
            (0.891f / peak).coerceIn(0.25f, 3.16f)
        } else {
            1f
        }

        return floatChunks.map { arr ->
            ShortArray(arr.size) { i ->
                (arr[i] * gain * 32767f)
                    .toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
        }
    }

    private fun resampleAndMatchChannels(
        src: DecodedWavPcm,
        targetRate: Int,
        targetChannels: Int,
    ): ShortArray {
        val srcFrames = src.samples.size / src.channels.coerceAtLeast(1)
        if (srcFrames <= 0) return ShortArray(0)
        val dstFrames = ((srcFrames.toLong() * targetRate) / src.sampleRateHz.coerceAtLeast(1)).toInt()
            .coerceAtLeast(1)
        val out = ShortArray(dstFrames * targetChannels)
        for (i in 0 until dstFrames) {
            val pos = (i.toDouble() * (srcFrames - 1)) / (dstFrames - 1).coerceAtLeast(1)
            val lo = pos.toInt().coerceIn(0, srcFrames - 1)
            val hi = (lo + 1).coerceAtMost(srcFrames - 1)
            val frac = (pos - lo).toFloat()
            val s0 = src.samples[lo * src.channels]
            val s1 = src.samples[hi * src.channels]
            val mono = (s0 + (s1 - s0) * frac).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            if (targetChannels == 1) {
                out[i] = mono
            } else {
                out[i * 2] = mono
                out[i * 2 + 1] = mono
            }
        }
        return out
    }
}
