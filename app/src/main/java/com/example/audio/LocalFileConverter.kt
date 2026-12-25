package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.data.local.RecordingEntity
import com.example.data.repository.RecordingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.nio.ByteOrder

/**
 * Decodes any device-local audio/video file (M4A, MP4, WAV, AAC, OGG, FLAC, WebM, etc.)
 * via MediaExtractor + MediaCodec and encodes it directly to a real MP3 file.
 */
class LocalFileConverter(
    private val context: Context,
    private val repository: RecordingRepository,
    private val exporter: Mp3Exporter,
) {
    private val _state = MutableStateFlow(ConversionState())
    val state: StateFlow<ConversionState> = _state.asStateFlow()

    fun clearStatus() {
        _state.value = ConversionState()
    }

    suspend fun convertUriToMp3(
        uri: Uri,
        bitrateKbps: Int,
        autoExport: Boolean,
    ): Result<RecordingEntity> = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(uri)
        val cleanTitle = displayName.substringBeforeLast('.').ifBlank { "LocalAudio" }
        _state.value = ConversionState(
            isConverting = true,
            sourceTitle = cleanTitle,
            progress = 0.02f,
            statusMessageBn = "ফাইল বিশ্লেষণ করা হচ্ছে...",
        )

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var encoder: Mp3Encoder? = null
        val (_, outFile) = exporter.createNewInternalMp3File(
            prefix = cleanTitle.replace(Regex("[^a-zA-Z0-9_\\u0980-\\u09FF-]"), "_").take(32),
        )

        try {
            extractor.setDataSource(context, uri, null)

            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = format
                    break
                }
            }

            if (audioTrackIndex < 0 || inputFormat == null) {
                val err = "নির্বাচিত ফাইলে কোনো অডিও ট্র্যাক পাওয়া যায়নি।"
                _state.value = ConversionState(errorMessageBn = err)
                return@withContext Result.failure(IllegalArgumentException(err))
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)!!
            val durationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                inputFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            var sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                44100
            }
            var channels = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            } else {
                2
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var isInputEos = false
            var isOutputEos = false
            var lastProgressUpdate = 0L

            _state.value = _state.value.copy(
                progress = 0.06f,
                statusMessageBn = "MP3 এনকোডিং চলছে ($bitrateKbps kbps)...",
            )

            while (!isOutputEos) {
                if (!isInputEos) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val inBuffer = codec.getInputBuffer(inIndex)
                        if (inBuffer != null) {
                            val readBytes = extractor.readSampleData(inBuffer, 0)
                            if (readBytes < 0) {
                                codec.queueInputBuffer(
                                    inIndex,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                isInputEos = true
                            } else {
                                codec.queueInputBuffer(
                                    inIndex,
                                    0,
                                    readBytes,
                                    extractor.sampleTime,
                                    0,
                                )
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                        }
                    }
                    outIndex >= 0 -> {
                        val outBuffer = codec.getOutputBuffer(outIndex)
                        if (outBuffer != null && bufferInfo.size > 0) {
                            if (encoder == null) {
                                encoder = Mp3Encoder(
                                    outputFile = outFile,
                                    sampleRateHz = sampleRate,
                                    channels = channels,
                                    bitrateKbps = bitrateKbps,
                                    quality = 5,
                                )
                            }
                            outBuffer.position(bufferInfo.offset)
                            outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            val pcmShorts = ShortArray(bufferInfo.size / 2)
                            outBuffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcmShorts)
                            encoder.encodeInterleaved(pcmShorts, pcmShorts.size)
                        }
                        codec.releaseOutputBuffer(outIndex, false)

                        val now = System.currentTimeMillis()
                        if (durationUs > 0 && now - lastProgressUpdate > 120L) {
                            lastProgressUpdate = now
                            val fraction = (bufferInfo.presentationTimeUs.toFloat() / durationUs.toFloat())
                                .coerceIn(0.06f, 0.96f)
                            _state.value = _state.value.copy(progress = fraction)
                        }

                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            isOutputEos = true
                        }
                    }
                }
            }

            encoder?.close()
            encoder = null

            val fileSize = outFile.length()
            if (fileSize <= 0L) {
                outFile.delete()
                val err = "MP3 তৈরি করা যায়নি। অডিও ফরম্যাটটি সমর্থিত নয়।"
                _state.value = ConversionState(errorMessageBn = err)
                return@withContext Result.failure(IllegalStateException(err))
            }

            var mediaUri: String? = null
            var exported = false
            if (autoExport) {
                val res = exporter.exportToPublicMusic(outFile, cleanTitle)
                if (res.success) {
                    mediaUri = res.uriString
                    exported = true
                }
            }

            val entity = RecordingEntity(
                title = cleanTitle,
                fileName = outFile.name,
                filePath = outFile.absolutePath,
                durationMs = (durationUs / 1000L).coerceAtLeast(0L),
                fileSizeBytes = fileSize,
                bitrateKbps = bitrateKbps,
                sampleRateHz = sampleRate,
                channels = channels,
                sourceType = "local",
                mediaStoreUri = mediaUri,
                isExported = exported,
            )
            val id = repository.saveRecording(entity)
            val saved = entity.copy(id = id)

            _state.value = ConversionState(
                isConverting = false,
                sourceTitle = cleanTitle,
                progress = 1f,
                statusMessageBn = if (exported) {
                    "MP3 তৈরি ও Music/SoundCap এ সেভ হয়েছে!"
                } else {
                    "MP3 সফলভাবে লাইব্রেরিতে যুক্ত হয়েছে!"
                },
                completedTitle = cleanTitle,
            )
            Result.success(saved)
        } catch (e: Exception) {
            runCatching { encoder?.close() }
            runCatching { outFile.delete() }
            val msg = "কনভার্ট ব্যর্থ হয়েছে: ${e.localizedMessage ?: "অসমর্থিত ফাইল"}"
            _state.value = ConversionState(errorMessageBn = msg)
            Result.failure(e)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    fun resolveDisplayName(uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (col >= 0) cursor.getString(col) else null
                    } else null
                } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Local_Audio"
        } catch (_: Exception) {
            "Local_Audio"
        }
    }

    companion object {
        val SUPPORTED_API_NOTE = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "MP4, M4A, WAV, AAC, OGG, FLAC, WebM"
        } else {
            "MP4, M4A, WAV, AAC, OGG"
        }
    }
}
