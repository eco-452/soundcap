package com.example.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.example.data.local.RecordingEntity
import com.example.data.repository.RecordingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import kotlin.math.min

/**
 * Handles multi-file MP3 Merging (with automatic resampling across 44.1kHz/48kHz & mono/stereo)
 * and Splitting any MP3 recording into separate clean MP3 files.
 */
class AudioToolsEngine(
    private val repository: RecordingRepository,
    private val exporter: Mp3Exporter,
) {
    /**
     * Merges multiple recordings sequentially into one seamless stereo MP3 file.
     */
    suspend fun mergeRecordings(
        items: List<RecordingEntity>,
        outputTitle: String,
        bitrateKbps: Int,
        autoExport: Boolean,
        onProgress: (Float) -> Unit = {},
    ): Result<RecordingEntity> = withContext(Dispatchers.IO) {
        if (items.size < 2) {
            return@withContext Result.failure(IllegalArgumentException("মার্জ করতে অন্তত ২টি ফাইল নির্বাচন করুন।"))
        }

        val targetRate = 44100
        val targetChannels = 2
        val (_, outFile) = exporter.createNewInternalMp3File(
            prefix = "Merge_${outputTitle.replace(Regex("[^a-zA-Z0-9_\\u0980-\\u09FF-]"), "_").take(22)}",
        )

        var encoder: Mp3Encoder? = null
        try {
            val activeEncoder = Mp3Encoder(
                outputFile = outFile,
                sampleRateHz = targetRate,
                channels = targetChannels,
                bitrateKbps = bitrateKbps,
                quality = 5,
            )
            encoder = activeEncoder

            var totalOutFrames = 0L
            val outChunk = ShortArray(4096)
            var outPos = 0

            items.forEachIndexed { idx, rec ->
                val srcFile = File(rec.filePath)
                if (!srcFile.exists()) return@forEachIndexed

                val trackFrames = decodeIntoStereo44100(srcFile) { left, right ->
                    outChunk[outPos++] = left
                    outChunk[outPos++] = right
                    totalOutFrames++
                    if (outPos >= outChunk.size - 2) {
                        activeEncoder.encodeInterleaved(outChunk, outPos)
                        outPos = 0
                    }
                }
                // Insert a brief smooth 120ms silence gap between merged tracks
                if (trackFrames > 0L && idx < items.lastIndex) {
                    repeat((targetRate * 120) / 1000) {
                        outChunk[outPos++] = 0
                        outChunk[outPos++] = 0
                        totalOutFrames++
                        if (outPos >= outChunk.size - 2) {
                            encoder.encodeInterleaved(outChunk, outPos)
                            outPos = 0
                        }
                    }
                }
                onProgress(((idx + 1).toFloat() / items.size.toFloat()).coerceIn(0f, 0.96f))
            }

            if (outPos > 0) {
                encoder.encodeInterleaved(outChunk, outPos)
            }
            encoder.close()
            encoder = null

            val durMs = (totalOutFrames * 1000L) / targetRate
            if (outFile.length() <= 0L || durMs < 200L) {
                outFile.delete()
                return@withContext Result.failure(IllegalStateException("ফাইলগুলো মার্জ করা যায়নি।"))
            }

            var exported = false
            var mediaUri: String? = null
            if (autoExport) {
                val res = exporter.exportToPublicMusic(outFile, outputTitle)
                if (res.success) {
                    exported = true
                    mediaUri = res.uriString
                }
            }

            val entity = RecordingEntity(
                title = outputTitle,
                fileName = outFile.name,
                filePath = outFile.absolutePath,
                durationMs = durMs,
                fileSizeBytes = outFile.length(),
                bitrateKbps = bitrateKbps,
                sampleRateHz = targetRate,
                channels = targetChannels,
                sourceType = "merged",
                mediaStoreUri = mediaUri,
                isExported = exported,
            )
            val id = repository.saveRecording(entity)
            onProgress(1f)
            Result.success(entity.copy(id = id))
        } catch (e: Exception) {
            runCatching { encoder?.close() }
            runCatching { outFile.delete() }
            Result.failure(e)
        }
    }

    /**
     * Splits a single recording into 2 or more separate MP3 files at the provided millisecond boundaries.
     */
    suspend fun splitRecording(
        recording: RecordingEntity,
        splitPointsMs: List<Long>,
        bitrateKbps: Int,
        autoExport: Boolean,
        onProgress: (Float) -> Unit = {},
    ): Result<List<RecordingEntity>> = withContext(Dispatchers.IO) {
        val srcFile = File(recording.filePath)
        if (!srcFile.exists()) {
            return@withContext Result.failure(IllegalArgumentException("মূল ফাইলটি পাওয়া যায়নি।"))
        }

        val dur = recording.durationMs.coerceAtLeast(1L)
        val sortedCuts = splitPointsMs
            .map { it.coerceIn(200L, (dur - 200L).coerceAtLeast(200L)) }
            .distinct()
            .sorted()

        if (sortedCuts.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("সঠিক স্প্লিট পয়েন্ট নির্বাচন করুন।"))
        }

        val boundaries = buildList {
            add(0L)
            addAll(sortedCuts)
            add(dur)
        }

        val parts = mutableListOf<RecordingEntity>()
        val numParts = boundaries.size - 1
        try {
            for (p in 0 until numParts) {
                val startMs = boundaries[p]
                val endMs = boundaries[p + 1]
                if (endMs - startMs < 150L) continue

                val partTitle = "${recording.title}_Part${p + 1}"
                val (_, partFile) = exporter.createNewInternalMp3File(
                    prefix = "Part${p + 1}_${recording.title.replace(Regex("[^a-zA-Z0-9_\\u0980-\\u09FF-]"), "_").take(18)}",
                )

                val result = sliceRangeToMp3(
                    srcFile = srcFile,
                    outFile = partFile,
                    startMs = startMs,
                    endMs = endMs,
                    bitrateKbps = bitrateKbps,
                )
                if (result != null && partFile.length() > 0L) {
                    val (partDurMs, sr, ch) = result
                    var exported = false
                    var mediaUri: String? = null
                    if (autoExport) {
                        val exp = exporter.exportToPublicMusic(partFile, partTitle)
                        if (exp.success) {
                            exported = true
                            mediaUri = exp.uriString
                        }
                    }
                    val entity = RecordingEntity(
                        title = partTitle,
                        fileName = partFile.name,
                        filePath = partFile.absolutePath,
                        durationMs = partDurMs,
                        fileSizeBytes = partFile.length(),
                        bitrateKbps = bitrateKbps,
                        sampleRateHz = sr,
                        channels = ch,
                        sourceType = recording.sourceType,
                        mediaStoreUri = mediaUri,
                        isExported = exported,
                    )
                    val id = repository.saveRecording(entity)
                    parts.add(entity.copy(id = id))
                } else {
                    partFile.delete()
                }
                onProgress(((p + 1).toFloat() / numParts.toFloat()).coerceIn(0f, 1f))
            }

            if (parts.isEmpty()) {
                Result.failure(IllegalStateException("অডিও ভাগ করা যায়নি।"))
            } else {
                Result.success(parts)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun sliceRangeToMp3(
        srcFile: File,
        outFile: File,
        startMs: Long,
        endMs: Long,
        bitrateKbps: Int,
    ): Triple<Long, Int, Int>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var encoder: Mp3Encoder? = null
        try {
            extractor.setDataSource(srcFile.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    trackIndex = i
                    format = fmt
                    break
                }
            }
            if (trackIndex < 0 || format == null) return null

            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            var sr = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var ch = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2) else 2

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var frameIndex = 0L
            var keptFrames = 0L
            val chunk = ShortArray(4096)
            var chunkPos = 0

            while (!outDone) {
                if (!inDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)
                        if (buf != null) {
                            val sz = extractor.readSampleData(buf, 0)
                            if (sz < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sz, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = codec.outputFormat
                        if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sr = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                    }
                    outIdx >= 0 -> {
                        val ob = codec.getOutputBuffer(outIdx)
                        if (ob != null && info.size > 0) {
                            if (encoder == null) {
                                encoder = Mp3Encoder(outFile, sr, ch, bitrateKbps, 5)
                            }
                            ob.position(info.offset)
                            ob.limit(info.offset + info.size)
                            val sb = ob.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val frames = sb.remaining() / ch
                            for (f in 0 until frames) {
                                val curMs = (frameIndex * 1000L) / sr
                                frameIndex++
                                if (curMs < startMs) continue
                                if (curMs >= endMs) {
                                    outDone = true
                                    break
                                }
                                for (c in 0 until ch) {
                                    chunk[chunkPos++] = sb.get(f * ch + c)
                                }
                                keptFrames++
                                if (chunkPos >= chunk.size - ch) {
                                    encoder.encodeInterleaved(chunk, chunkPos)
                                    chunkPos = 0
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                    }
                }
            }
            if (chunkPos > 0) encoder?.encodeInterleaved(chunk, chunkPos)
            encoder?.close()
            encoder = null
            return Triple((keptFrames * 1000L) / sr, sr, ch)
        } finally {
            runCatching { encoder?.close() }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun decodeIntoStereo44100(
        srcFile: File,
        onFrame: (Short, Short) -> Unit,
    ): Long {
        val targetSr = 44100.0
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var emitted = 0L
        try {
            extractor.setDataSource(srcFile.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    trackIndex = i
                    format = fmt
                    break
                }
            }
            if (trackIndex < 0 || format == null) return 0L

            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            var sr = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var ch = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2) else 2

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var phase = 0.0
            var prevL = 0f
            var prevR = 0f

            while (!outDone) {
                if (!inDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)
                        if (buf != null) {
                            val sz = extractor.readSampleData(buf, 0)
                            if (sz < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sz, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = codec.outputFormat
                        if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sr = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                    }
                    outIdx >= 0 -> {
                        val ob = codec.getOutputBuffer(outIdx)
                        if (ob != null && info.size > 0) {
                            ob.position(info.offset)
                            ob.limit(info.offset + info.size)
                            val sb = ob.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val frames = sb.remaining() / ch
                            val step = sr.toDouble() / targetSr
                            for (f in 0 until frames) {
                                val curL = sb.get(f * ch).toFloat()
                                val curR = if (ch == 1) curL else sb.get(f * ch + 1).toFloat()
                                if (sr == 44100) {
                                    onFrame(curL.toInt().toShort(), curR.toInt().toShort())
                                    emitted++
                                } else {
                                    while (phase < 1.0) {
                                        val l = (prevL + (curL - prevL) * phase).toInt()
                                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                                        val r = (prevR + (curR - prevR) * phase).toInt()
                                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                                        onFrame(l, r)
                                        emitted++
                                        phase += step
                                    }
                                    phase -= 1.0
                                }
                                prevL = curL
                                prevR = curR
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                    }
                }
            }
            return min(emitted, Long.MAX_VALUE)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}
