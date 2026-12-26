package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class ExportAudioFormat(
    val id: String,
    val labelBn: String,
    val subtitleBn: String,
    val extension: String,
    val mimeType: String,
) {
    MP3_SMALL(
        id = "mp3_64",
        labelBn = "কমপ্রেসড MP3 (64 kbps)",
        subtitleBn = "খুব ছোট সাইজ — হোয়াটসঅ্যাপ ও ইমেইলের জন্য সেরা",
        extension = "mp3",
        mimeType = "audio/mpeg",
    ),
    MP3_STANDARD(
        id = "mp3_128",
        labelBn = "স্ট্যান্ডার্ড MP3 (128 kbps)",
        subtitleBn = "ভালো মান ও মাঝারি ফাইল সাইজ",
        extension = "mp3",
        mimeType = "audio/mpeg",
    ),
    M4A_AAC(
        id = "m4a",
        labelBn = "M4A / AAC (96 kbps)",
        subtitleBn = "আধুনিক ও পরিষ্কার অডিও, MP3-এর চেয়েও ছোট",
        extension = "m4a",
        mimeType = "audio/mp4",
    ),
    WAV_LOSSLESS(
        id = "wav",
        labelBn = "WAV (লসলেস PCM)",
        subtitleBn = "সর্বোচ্চ অডিও মান — স্টুডিও এডিটিংয়ের জন্য",
        extension = "wav",
        mimeType = "audio/wav",
    ),
}

/**
 * Converts any MP3 recording into WAV (lossless 16-bit PCM), M4A (AAC-LC via MediaMuxer),
 * or compressed MP3 (64/128 kbps) and saves directly to Music/SoundCap/.
 */
class AudioFormatConverter(private val context: Context) {

    suspend fun convertAndExport(
        sourceFile: File,
        title: String,
        targetFormat: ExportAudioFormat,
        onProgress: (Float) -> Unit = {},
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("মূল অডিও ফাইলটি পাওয়া যায়নি।"))
        }

        val tempDir = File(context.cacheDir, "format_exports").apply { mkdirs() }
        val safeBase = title
            .trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .take(40)
            .ifBlank { "SoundCap_Export" }
        val tempOut = File(tempDir, "${safeBase}_${System.currentTimeMillis()}.${targetFormat.extension}")

        try {
            val ok = when (targetFormat) {
                ExportAudioFormat.WAV_LOSSLESS -> convertToWav(sourceFile, tempOut, onProgress)
                ExportAudioFormat.M4A_AAC -> convertToM4a(sourceFile, tempOut, onProgress)
                ExportAudioFormat.MP3_SMALL -> convertToCompressedMp3(sourceFile, tempOut, bitrateKbps = 64, mono = true, onProgress)
                ExportAudioFormat.MP3_STANDARD -> convertToCompressedMp3(sourceFile, tempOut, bitrateKbps = 128, mono = false, onProgress)
            }
            if (!ok || !tempOut.exists() || tempOut.length() == 0L) {
                return@withContext Result.failure(IllegalStateException("ফরম্যাট কনভার্ট করা যায়নি।"))
            }

            val finalName = "${safeBase}_${targetFormat.id}.${targetFormat.extension}"
            saveToPublicMusic(tempOut, finalName, targetFormat.mimeType)
            val sizeMb = String.format("%.2f MB", tempOut.length() / (1024.0 * 1024.0))
            Result.success("সেভ হয়েছে: Music/SoundCap/$finalName ($sizeMb)")
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { tempOut.delete() }
        }
    }

    private fun convertToWav(src: File, out: File, onProgress: (Float) -> Unit): Boolean {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var fos: FileOutputStream? = null
        try {
            val (trackIdx, fmt) = findAudioTrack(extractor, src) ?: return false
            extractor.selectTrack(trackIdx)
            val mime = fmt.getString(MediaFormat.KEY_MIME)!!
            var sr = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2) else 2
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L

            fos = FileOutputStream(out)
            // Reserve 44-byte RIFF WAV header
            fos.write(ByteArray(44))

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(fmt, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var totalDataBytes = 0L

            while (!outDone) {
                if (!inDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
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
                            val bytes = ByteArray(info.size)
                            ob.get(bytes)
                            fos.write(bytes)
                            totalDataBytes += bytes.size
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (durUs > 0L) onProgress((info.presentationTimeUs.toFloat() / durUs).coerceIn(0f, 0.96f))
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                    }
                }
            }
            fos.flush()
            fos.close()
            fos = null

            // Patch RIFF WAV header
            RandomAccessFile(out, "rw").use { raf ->
                raf.seek(0)
                raf.write(buildWavHeader(totalDataBytes, sr, ch, 16))
            }
            onProgress(1f)
            return totalDataBytes > 0L
        } finally {
            runCatching { fos?.close() }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun convertToCompressedMp3(
        src: File,
        out: File,
        bitrateKbps: Int,
        mono: Boolean,
        onProgress: (Float) -> Unit,
    ): Boolean {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var encoder: Mp3Encoder? = null
        try {
            val (trackIdx, fmt) = findAudioTrack(extractor, src) ?: return false
            extractor.selectTrack(trackIdx)
            val mime = fmt.getString(MediaFormat.KEY_MIME)!!
            var sr = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2) else 2
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
            val targetCh = if (mono) 1 else ch

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(fmt, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            val bufOut = ShortArray(4096)

            while (!outDone) {
                if (!inDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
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
                                encoder = Mp3Encoder(out, sr, targetCh, bitrateKbps, 5)
                            }
                            ob.position(info.offset)
                            ob.limit(info.offset + info.size)
                            val sb = ob.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val frames = sb.remaining() / ch
                            var pos = 0
                            for (f in 0 until frames) {
                                if (targetCh == 1 && ch == 2) {
                                    val avg = (sb.get(f * 2).toInt() + sb.get(f * 2 + 1).toInt()) / 2
                                    bufOut[pos++] = avg.toShort()
                                } else {
                                    for (c in 0 until targetCh) {
                                        bufOut[pos++] = sb.get(f * ch + c.coerceAtMost(ch - 1))
                                    }
                                }
                                if (pos >= bufOut.size - 2) {
                                    encoder.encodeInterleaved(bufOut, pos)
                                    pos = 0
                                }
                            }
                            if (pos > 0) encoder.encodeInterleaved(bufOut, pos)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (durUs > 0L) onProgress((info.presentationTimeUs.toFloat() / durUs).coerceIn(0f, 0.96f))
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                    }
                }
            }
            encoder?.close()
            encoder = null
            onProgress(1f)
            return out.length() > 0L
        } finally {
            runCatching { encoder?.close() }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun convertToM4a(src: File, out: File, onProgress: (Float) -> Unit): Boolean {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var aacEncoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var muxTrack = -1
        try {
            val (trackIdx, fmt) = findAudioTrack(extractor, src) ?: return false
            extractor.selectTrack(trackIdx)
            val mime = fmt.getString(MediaFormat.KEY_MIME)!!
            var sr = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2) else 2
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L

            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(fmt, null, null, 0)
            decoder.start()

            fun createAacEncoder(sampleRate: Int, channels: Int): MediaCodec {
                val encFmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
                }
                return MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                    configure(encFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    start()
                }
            }

            muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()
            var inDone = false
            var decDone = false
            var encDone = false
            var totalFrames = 0L

            fun drainEncoder() {
                val enc = aacEncoder ?: return
                while (true) {
                    val idx = enc.dequeueOutputBuffer(encInfo, 5_000)
                    when {
                        idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                muxTrack = muxer.addTrack(enc.outputFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        idx >= 0 -> {
                            val buf = enc.getOutputBuffer(idx)
                            if (buf != null && encInfo.size > 0 && muxerStarted &&
                                (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                            ) {
                                buf.position(encInfo.offset)
                                buf.limit(encInfo.offset + encInfo.size)
                                muxer.writeSampleData(muxTrack, buf, encInfo)
                            }
                            enc.releaseOutputBuffer(idx, false)
                            if ((encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                encDone = true
                                break
                            }
                        }
                        else -> break
                    }
                }
            }

            while (!encDone) {
                if (!inDone) {
                    val inIdx = decoder.dequeueInputBuffer(5_000)
                    if (inIdx >= 0) {
                        val ib = decoder.getInputBuffer(inIdx) ?: continue
                        val sz = extractor.readSampleData(ib, 0)
                        if (sz < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sz, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                if (!decDone) {
                    val outIdx = decoder.dequeueOutputBuffer(decInfo, 5_000)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val of = decoder.outputFormat
                            if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sr = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                        }
                        outIdx >= 0 -> {
                            val ob = decoder.getOutputBuffer(outIdx)
                            if (ob != null && decInfo.size > 0) {
                                if (aacEncoder == null) aacEncoder = createAacEncoder(sr, ch)
                                ob.position(decInfo.offset)
                                ob.limit(decInfo.offset + decInfo.size)
                                val pcmBytes = ByteArray(decInfo.size)
                                ob.get(pcmBytes)
                                var offset = 0
                                while (offset < pcmBytes.size) {
                                    val encInIdx = aacEncoder!!.dequeueInputBuffer(10_000)
                                    if (encInIdx >= 0) {
                                        val encInBuf = aacEncoder!!.getInputBuffer(encInIdx) ?: break
                                        encInBuf.clear()
                                        val chunkLen = minOf(encInBuf.remaining(), pcmBytes.size - offset)
                                        encInBuf.put(pcmBytes, offset, chunkLen)
                                        val ptsUs = (totalFrames * 1_000_000L) / sr
                                        aacEncoder!!.queueInputBuffer(encInIdx, 0, chunkLen, ptsUs, 0)
                                        totalFrames += (chunkLen / (2 * ch))
                                        offset += chunkLen
                                    }
                                    drainEncoder()
                                }
                            }
                            decoder.releaseOutputBuffer(outIdx, false)
                            if (durUs > 0L) onProgress((decInfo.presentationTimeUs.toFloat() / durUs).coerceIn(0f, 0.95f))
                            if ((decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                decDone = true
                                val enc = aacEncoder
                                if (enc != null) {
                                    val eosIdx = enc.dequeueInputBuffer(10_000)
                                    if (eosIdx >= 0) {
                                        val ptsUs = (totalFrames * 1_000_000L) / sr
                                        enc.queueInputBuffer(eosIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    }
                                } else {
                                    encDone = true
                                }
                            }
                        }
                    }
                }
                drainEncoder()
            }

            onProgress(1f)
            return out.length() > 0L
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { aacEncoder?.stop() }
            runCatching { aacEncoder?.release() }
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun findAudioTrack(extractor: MediaExtractor, file: File): Pair<Int, MediaFormat>? {
        extractor.setDataSource(file.absolutePath)
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                return i to fmt
            }
        }
        return null
    }

    private fun buildWavHeader(dataLen: Long, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val totalLen = dataLen + 36L
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalLen.toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1) // PCM
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataLen.toInt())
        }.array()
    }

    private fun saveToPublicMusic(srcFile: File, displayName: String, mimeType: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/SoundCap")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: throw IllegalStateException("Music ফোল্ডারে ফাইল তৈরি করা যায়নি।")
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(srcFile).use { input -> input.copyTo(out, 32768) }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "SoundCap")
            dir.mkdirs()
            srcFile.copyTo(File(dir, displayName), overwrite = true)
        }
    }
}
