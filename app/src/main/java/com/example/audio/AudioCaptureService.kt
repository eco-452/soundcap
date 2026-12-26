package com.example.audio

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.SoundCapApp
import com.example.data.local.RecordingEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class AudioCaptureService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var captureJob: Job? = null
    private var mediaProjection: MediaProjection? = null

    @Volatile
    private var isCapturing = false

    @Volatile
    private var isPaused = false

    private var activeSource: CaptureSource = CaptureSource.INTERNAL
    private var activeBitrate = 192
    private var activeSampleRate = 44100
    private var activeChannels = 2
    private var activeAutoExport = true
    private var activeSkipSilence = false
    private var activeBlockSystemSounds = true
    private var activeVoxEnabled = false
    private var activeVoxThresholdDb = -34f
    private var customTitlePrefix: String = "SoundCap"
    private val sessionMarkers = java.util.Collections.synchronizedList(mutableListOf<AudioMarker>())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (isCapturing) return START_NOT_STICKY
                activeSource = CaptureSource.fromId(
                    intent.getStringExtra(EXTRA_SOURCE) ?: CaptureSource.INTERNAL.id,
                )
                activeBitrate = intent.getIntExtra(EXTRA_BITRATE, 192)
                activeSampleRate = intent.getIntExtra(EXTRA_SAMPLE_RATE, 44100)
                activeChannels = intent.getIntExtra(EXTRA_CHANNELS, 2).coerceIn(1, 2)
                activeAutoExport = intent.getBooleanExtra(EXTRA_AUTO_EXPORT, true)
                activeSkipSilence = intent.getBooleanExtra(EXTRA_SKIP_SILENCE, false)
                activeBlockSystemSounds = intent.getBooleanExtra(EXTRA_BLOCK_SYSTEM_SOUNDS, true)
                activeVoxEnabled = intent.getBooleanExtra(EXTRA_VOX_ENABLED, false)
                activeVoxThresholdDb = intent.getFloatExtra(EXTRA_VOX_THRESHOLD_DB, -34f)
                customTitlePrefix = intent.getStringExtra(EXTRA_TITLE_PREFIX) ?: "SoundCap"
                val autoStopMs = intent.getLongExtra(EXTRA_AUTO_STOP_MS, 0L)
                setAutoStopDuration(autoStopMs)
                sessionMarkers.clear()

                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val projectionData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_PROJECTION_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_PROJECTION_DATA)
                }

                // Android 14+ requires startForeground() with matching type BEFORE getMediaProjection()
                promoteToForeground(isPaused = false, source = activeSource)

                val needsProjection = activeSource == CaptureSource.INTERNAL || activeSource == CaptureSource.MIXED
                if (needsProjection) {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                        postError("অভ্যন্তরীণ অডিও রেকর্ডিংয়ের জন্য Android 10 বা তার উপরের ভার্সন প্রয়োজন। ভয়েস বা মাইক্রোফোন মোড ব্যবহার করুন।")
                        stopSelfSafely()
                        return START_NOT_STICKY
                    }
                    if (resultCode != Activity.RESULT_OK || projectionData == null) {
                        postError("অডিও ক্যাপচারের অনুমতি পাওয়া যায়নি।")
                        stopSelfSafely()
                        return START_NOT_STICKY
                    }
                    val projMgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    mediaProjection = projMgr.getMediaProjection(resultCode, projectionData)?.apply {
                        registerCallback(
                            object : MediaProjection.Callback() {
                                override fun onStop() {
                                    if (isCapturing) {
                                        isCapturing = false
                                    }
                                }
                            },
                            null,
                        )
                    }
                    if (mediaProjection == null) {
                        postError("সিস্টেম অডিও সেশন শুরু করা যায়নি।")
                        stopSelfSafely()
                        return START_NOT_STICKY
                    }
                }

                startCaptureLoop()
            }

            ACTION_PAUSE -> {
                if (isCapturing && !isPaused) {
                    isPaused = true
                    _snapshot.value = _snapshot.value.copy(
                        phase = RecordingPhase.PAUSED,
                        statusMessageBn = "রেকর্ডিং বিরতিতে আছে",
                    )
                    updateNotification(isPaused = true)
                }
            }

            ACTION_RESUME -> {
                if (isCapturing && isPaused) {
                    isPaused = false
                    _snapshot.value = _snapshot.value.copy(
                        phase = RecordingPhase.RECORDING,
                        statusMessageBn = "রেকর্ডিং চলছে...",
                    )
                    updateNotification(isPaused = false)
                }
            }

            ACTION_STOP -> {
                isCapturing = false
                isPaused = false
            }

            ACTION_ADD_MARKER -> {
                if (isCapturing) {
                    val ts = _snapshot.value.elapsedMs
                    val label = intent.getStringExtra(EXTRA_MARKER_LABEL)
                        ?.takeIf { it.isNotBlank() }
                        ?: "মার্কার ${sessionMarkers.size + 1}"
                    sessionMarkers.add(AudioMarker(timestampMs = ts, label = label))
                    _snapshot.value = _snapshot.value.copy(markerCount = sessionMarkers.size)
                }
            }
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startCaptureLoop() {
        isCapturing = true
        isPaused = false

        val container = (application as SoundCapApp).container
        val (title, outFile) = container.exporter.createNewInternalMp3File(prefix = customTitlePrefix)

        _snapshot.value = CaptureSnapshot(
            phase = RecordingPhase.RECORDING,
            source = activeSource,
            elapsedMs = 0L,
            amplitudeHistory = List(WAVEFORM_BAR_COUNT) { 0.04f },
            currentLevel = 0f,
            estimatedBytes = 0L,
            bitrateKbps = activeBitrate,
            sampleRateHz = activeSampleRate,
            channels = activeChannels,
            remainingTimerMs = activeAutoStopDurationMs,
            autoStopDurationMs = activeAutoStopDurationMs,
            voxEnabled = activeVoxEnabled,
            voxListening = activeVoxEnabled,
            markerCount = 0,
            statusMessageBn = when (activeSource) {
                CaptureSource.INTERNAL -> "শুধু মিডিয়া অডিও ক্যাপচার হচ্ছে (সিস্টেম শব্দ ব্লক)..."
                CaptureSource.MY_VOICE -> "আপনার ভয়েস রেকর্ড হচ্ছে (নয়েস ক্যান্সেল + FX)..."
                CaptureSource.MIXED -> "অ্যাপ অডিও + আপনার ভয়েস মিক্স হচ্ছে..."
                CaptureSource.MICROPHONE -> "মাইক্রোফোন রেকর্ড হচ্ছে..."
            },
        )
        com.example.widget.SoundCapWidget.refreshAllWidgets(this)

        captureJob = serviceScope.launch {
            var internalRecord: AudioRecord? = null
            var micRecord: AudioRecord? = null
            var hwNoiseSuppressor: NoiseSuppressor? = null
            var hwEchoCanceler: AcousticEchoCanceler? = null
            var encoder: Mp3Encoder? = null

            val channelMask = if (activeChannels == 1) {
                AudioFormat.CHANNEL_IN_MONO
            } else {
                AudioFormat.CHANNEL_IN_STEREO
            }
            val audioEncoding = AudioFormat.ENCODING_PCM_16BIT

            try {
                val minBufBytes = AudioRecord.getMinBufferSize(activeSampleRate, channelMask, audioEncoding)
                    .coerceAtLeast(4096)
                val readShortsCount = (minBufBytes / 2).coerceIn(1024, 4096)
                    .let { if (activeChannels == 2 && it % 2 != 0) it + 1 else it }

                // 1. Internal App/Web Media Audio Capture (STRICTLY excluding UI/tap/notification/alarm sounds!)
                val wantsInternal = activeSource == CaptureSource.INTERNAL || activeSource == CaptureSource.MIXED
                if (wantsInternal && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mediaProjection != null) {
                    // NOTE: Android forbids combining addMatchingUsage() and excludeUsage() on the same Builder.
                    // addMatchingUsage() is already a strict allowlist: only USAGE_MEDIA and USAGE_GAME are captured,
                    // automatically blocking touch clicks, keyboard sounds, notifications, ringtones, and alarms!
                    val configBuilder = AudioPlaybackCaptureConfiguration.Builder(mediaProjection!!)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)

                    if (!activeBlockSystemSounds) {
                        configBuilder.addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    }

                    val fmt = AudioFormat.Builder()
                        .setEncoding(audioEncoding)
                        .setSampleRate(activeSampleRate)
                        .setChannelMask(channelMask)
                        .build()

                    internalRecord = AudioRecord.Builder()
                        .setAudioPlaybackCaptureConfig(configBuilder.build())
                        .setAudioFormat(fmt)
                        .setBufferSizeInBytes(minBufBytes * 2)
                        .build()
                }

                // 2. Voice / Microphone Capture (with Hardware Noise Suppressor & Echo Canceler!)
                val wantsMic = activeSource == CaptureSource.MICROPHONE ||
                    activeSource == CaptureSource.MY_VOICE ||
                    activeSource == CaptureSource.MIXED
                if (wantsMic) {
                    // VOICE_COMMUNICATION enables OS-level acoustic echo cancellation & noise reduction on supported devices
                    val audioSource = when (activeSource) {
                        CaptureSource.MY_VOICE, CaptureSource.MIXED -> MediaRecorder.AudioSource.VOICE_COMMUNICATION
                        else -> MediaRecorder.AudioSource.MIC
                    }
                    micRecord = AudioRecord(
                        audioSource,
                        activeSampleRate,
                        channelMask,
                        audioEncoding,
                        minBufBytes * 2,
                    )

                    if (micRecord.state == AudioRecord.STATE_INITIALIZED) {
                        val sessionId = micRecord.audioSessionId
                        if (NoiseSuppressor.isAvailable()) {
                            runCatching {
                                hwNoiseSuppressor = NoiseSuppressor.create(sessionId)?.apply {
                                    enabled = liveFxParams.noiseCancelEnabled
                                }
                            }
                        }
                        if (AcousticEchoCanceler.isAvailable()) {
                            runCatching {
                                hwEchoCanceler = AcousticEchoCanceler.create(sessionId)?.apply {
                                    enabled = true
                                }
                            }
                        }
                    }
                }

                val hasInternal = internalRecord?.state == AudioRecord.STATE_INITIALIZED
                val hasMic = micRecord?.state == AudioRecord.STATE_INITIALIZED
                val hwNsEnabled = hwNoiseSuppressor?.enabled == true

                _snapshot.value = _snapshot.value.copy(hardwareNsActive = hwNsEnabled)

                if (activeSource == CaptureSource.INTERNAL && !hasInternal) {
                    postError("অভ্যন্তরীণ অডিও ক্যাপচার চালু করা যায়নি। অনুমতি পরীক্ষা করুন।")
                    return@launch
                }
                if ((activeSource == CaptureSource.MICROPHONE || activeSource == CaptureSource.MY_VOICE) && !hasMic) {
                    postError("মাইক্রোফোন চালু করা যায়নি। অনুগ্রহ করে অনুমতি দিন।")
                    return@launch
                }
                if (!hasInternal && !hasMic) {
                    postError("কোনো অডিও ইনপুট সোর্স পাওয়া যায়নি।")
                    return@launch
                }

                encoder = Mp3Encoder(
                    outputFile = outFile,
                    sampleRateHz = activeSampleRate,
                    channels = activeChannels,
                    bitrateKbps = activeBitrate,
                    quality = 5,
                )

                val voiceDsp = RealTimeAudioProcessor(sampleRateHz = activeSampleRate)

                if (hasInternal) internalRecord?.startRecording()
                if (hasMic) micRecord?.startRecording()

                val internalBuf = ShortArray(readShortsCount)
                val micBuf = ShortArray(readShortsCount)
                val mixedBuf = ShortArray(readShortsCount)
                val waveDeque = ArrayDeque<Float>(WAVEFORM_BAR_COUNT)
                repeat(WAVEFORM_BAR_COUNT) { waveDeque.addLast(0.04f) }

                var recordedFrames = 0L
                var silentFrames = 0L
                var lastUiPushMs = 0L
                var lastHwNsState = hwNsEnabled
                var lastVoxVoiceMs = 0L
                var voxListeningNow = activeVoxEnabled

                while (isCapturing) {
                    val deadline = autoStopDeadlineMs
                    val nowLoopMs = System.currentTimeMillis()
                    if (deadline > 0L && nowLoopMs >= deadline) {
                        isCapturing = false
                        break
                    }

                    val fx = liveFxParams
                    if (hwNoiseSuppressor != null && fx.noiseCancelEnabled != lastHwNsState) {
                        lastHwNsState = fx.noiseCancelEnabled
                        runCatching { hwNoiseSuppressor?.enabled = fx.noiseCancelEnabled }
                    }

                    if (isPaused) {
                        if (hasInternal) internalRecord?.read(internalBuf, 0, internalBuf.size)
                        if (hasMic) micRecord?.read(micBuf, 0, micBuf.size)
                        if (nowLoopMs - lastUiPushMs >= 200L) {
                            lastUiPushMs = nowLoopMs
                            val rem = if (deadline > 0L) (deadline - nowLoopMs).coerceAtLeast(0L) else 0L
                            _snapshot.value = _snapshot.value.copy(
                                remainingTimerMs = rem,
                                autoStopDurationMs = activeAutoStopDurationMs,
                            )
                        }
                        continue
                    }

                    val readInternal = if (hasInternal) {
                        internalRecord!!.read(internalBuf, 0, internalBuf.size)
                    } else 0

                    val readMic = if (hasMic) {
                        micRecord!!.read(micBuf, 0, micBuf.size)
                    } else 0

                    val samplesToProcess = when {
                        hasInternal && hasMic -> min(max(readInternal, 0), max(readMic, 0))
                        hasInternal -> max(readInternal, 0)
                        else -> max(readMic, 0)
                    }

                    if (samplesToProcess <= 0) continue

                    // Apply real-time DSP Noise Cancellation, Echo & Reverb to the voice/mic stream ONLY
                    // (keeps internal media/music clean and un-muddied in MIXED mode!)
                    if (hasMic && readMic > 0) {
                        voiceDsp.processInPlace(
                            samples = micBuf,
                            sampleCount = samplesToProcess,
                            channels = activeChannels,
                            params = fx,
                        )
                    }

                    // If INTERNAL-only mode AND user explicitly enabled Echo or Reverb, apply gently to internal stream
                    if (hasInternal && !hasMic && (fx.echoEnabled || fx.reverbEnabled)) {
                        voiceDsp.processInPlace(
                            samples = internalBuf,
                            sampleCount = samplesToProcess,
                            channels = activeChannels,
                            params = fx.copy(noiseCancelEnabled = false, voiceBoost = 1.0f),
                        )
                    }

                    var sumSq = 0.0
                    var maxAbs = 0
                    for (i in 0 until samplesToProcess) {
                        val sampleInt = when {
                            hasInternal && hasMic -> {
                                (internalBuf[i].toInt() + micBuf[i].toInt())
                                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            }
                            hasInternal -> internalBuf[i].toInt()
                            else -> micBuf[i].toInt()
                        }
                        val s = sampleInt.toShort()
                        mixedBuf[i] = s
                        val absVal = abs(sampleInt)
                        if (absVal > maxAbs) maxAbs = absVal
                        sumSq += sampleInt.toDouble() * sampleInt.toDouble()
                    }

                    val rms = sqrt(sumSq / samplesToProcess).toFloat() / Short.MAX_VALUE.toFloat()
                    val normalizedLevel = (rms * 3.6f).coerceIn(0.03f, 1.0f)
                    val rmsDb = (20.0 * kotlin.math.log10(rms.toDouble().coerceAtLeast(1e-5))).toFloat()

                    val isSilentChunk = maxAbs < 28
                    if (isSilentChunk) {
                        silentFrames += samplesToProcess / activeChannels
                    } else {
                        silentFrames = 0L
                    }

                    val nowEncodeMs = System.currentTimeMillis()
                    val shouldEncode = if (activeVoxEnabled) {
                        if (rmsDb >= activeVoxThresholdDb) {
                            lastVoxVoiceMs = nowEncodeMs
                            voxListeningNow = false
                            true
                        } else if (lastVoxVoiceMs > 0L && nowEncodeMs - lastVoxVoiceMs < 1200L) {
                            // 1.2s hangover prevents chopping the ends of words
                            voxListeningNow = false
                            true
                        } else {
                            voxListeningNow = true
                            false
                        }
                    } else {
                        voxListeningNow = false
                        !(activeSkipSilence && isSilentChunk)
                    }

                    if (shouldEncode) {
                        encoder.encodeInterleaved(mixedBuf, samplesToProcess)
                        recordedFrames += samplesToProcess / activeChannels
                    }

                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastUiPushMs >= 70L) {
                        lastUiPushMs = nowMs
                        if (waveDeque.size >= WAVEFORM_BAR_COUNT) waveDeque.removeFirst()
                        waveDeque.addLast(normalizedLevel)

                        val elapsedMs = (recordedFrames * 1000L) / activeSampleRate
                        val showSilentWarning = activeSource == CaptureSource.INTERNAL &&
                            silentFrames > activeSampleRate * 4L

                        val remainingTimer = if (deadline > 0L) {
                            (deadline - nowMs).coerceAtLeast(0L)
                        } else 0L

                        _snapshot.value = _snapshot.value.copy(
                            phase = RecordingPhase.RECORDING,
                            elapsedMs = elapsedMs,
                            amplitudeHistory = waveDeque.toList(),
                            currentLevel = normalizedLevel,
                            estimatedBytes = encoder.bytesWritten,
                            internalAudioSilentWarning = showSilentWarning,
                            remainingTimerMs = remainingTimer,
                            autoStopDurationMs = activeAutoStopDurationMs,
                            voxEnabled = activeVoxEnabled,
                            voxListening = voxListeningNow,
                            markerCount = sessionMarkers.size,
                        )
                    }
                }

                // Finalize MP3 encoding
                _snapshot.value = _snapshot.value.copy(
                    phase = RecordingPhase.ENCODING,
                    statusMessageBn = "MP3 ফাইল প্রস্তুত ও সেভ হচ্ছে...",
                )

                runCatching { internalRecord?.stop() }
                runCatching { micRecord?.stop() }
                encoder.close()
                encoder = null

                val finalDurationMs = (recordedFrames * 1000L) / activeSampleRate
                val finalSize = outFile.length()

                if (finalSize > 0L && finalDurationMs >= 200L) {
                    var exported = false
                    var mediaUri: String? = null
                    if (activeAutoExport) {
                        val exportRes = container.exporter.exportToPublicMusic(outFile, title)
                        if (exportRes.success) {
                            exported = true
                            mediaUri = exportRes.uriString
                        }
                    }

                    val encodedMarkers = if (sessionMarkers.isNotEmpty()) {
                        AudioMarkerCodec.encode(sessionMarkers.toList())
                    } else ""

                    val entity = RecordingEntity(
                        title = title,
                        fileName = outFile.name,
                        filePath = outFile.absolutePath,
                        durationMs = finalDurationMs,
                        fileSizeBytes = finalSize,
                        bitrateKbps = activeBitrate,
                        sampleRateHz = activeSampleRate,
                        channels = activeChannels,
                        sourceType = activeSource.id,
                        mediaStoreUri = mediaUri,
                        isExported = exported,
                        markersJson = encodedMarkers,
                    )
                    val savedId = container.repository.saveRecording(entity)

                    _snapshot.value = CaptureSnapshot(
                        phase = RecordingPhase.IDLE,
                        source = activeSource,
                        elapsedMs = 0L,
                        amplitudeHistory = List(WAVEFORM_BAR_COUNT) { 0.04f },
                        bitrateKbps = activeBitrate,
                        sampleRateHz = activeSampleRate,
                        channels = activeChannels,
                        statusMessageBn = if (exported) {
                            "MP3 সেভ হয়েছে: Music/SoundCap/"
                        } else {
                            "MP3 লাইব্রেরিতে সেভ হয়েছে!"
                        },
                        lastSavedTitle = title,
                        lastSavedId = savedId,
                    )
                } else {
                    runCatching { outFile.delete() }
                    _snapshot.value = CaptureSnapshot(
                        phase = RecordingPhase.IDLE,
                        source = activeSource,
                        bitrateKbps = activeBitrate,
                        sampleRateHz = activeSampleRate,
                        channels = activeChannels,
                        statusMessageBn = "রেকর্ডিং খুব ছোট হওয়ায় সেভ করা হয়নি।",
                    )
                }
            } catch (e: Exception) {
                runCatching { encoder?.close() }
                runCatching { outFile.delete() }
                postError("রেকর্ডিং ত্রুটি: ${e.localizedMessage ?: "অজানা সমস্যা"}")
            } finally {
                isCapturing = false
                isPaused = false
                autoStopDeadlineMs = 0L
                activeAutoStopDurationMs = 0L
                runCatching { hwNoiseSuppressor?.release() }
                runCatching { hwEchoCanceler?.release() }
                runCatching { internalRecord?.release() }
                runCatching { micRecord?.release() }
                runCatching { mediaProjection?.stop() }
                mediaProjection = null
                com.example.widget.SoundCapWidget.refreshAllWidgets(this@AudioCaptureService)
                stopSelfSafely()
            }
        }
    }

    private fun promoteToForeground(isPaused: Boolean, source: CaptureSource) {
        val notification = buildNotification(isPaused)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val fgType = when (source) {
                CaptureSource.INTERNAL -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                CaptureSource.MICROPHONE, CaptureSource.MY_VOICE -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    } else 0
                }
                CaptureSource.MIXED -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    } else {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    }
                }
            }
            startForeground(NOTIFICATION_ID, notification, fgType)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(isPaused: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(isPaused))
    }

    private fun buildNotification(isPaused: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, AudioCaptureService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val toggleIntent = Intent(this, AudioCaptureService::class.java).apply {
            action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
        }
        val togglePi = PendingIntent.getService(
            this,
            2,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (isPaused) {
            getString(R.string.notification_paused_title)
        } else {
            getString(R.string.notification_recording_title)
        }
        val toggleLabel = if (isPaused) {
            getString(R.string.notification_action_resume)
        } else {
            getString(R.string.notification_action_pause)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText("${activeSource.labelBn} • $activeBitrate kbps MP3")
            .setContentIntent(openPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, toggleLabel, togglePi)
            .addAction(0, getString(R.string.notification_action_stop), stopPi)
            .build()
    }

    private fun postError(messageBn: String) {
        _snapshot.value = CaptureSnapshot(
            phase = RecordingPhase.ERROR,
            source = activeSource,
            errorMessageBn = messageBn,
            bitrateKbps = activeBitrate,
            sampleRateHz = activeSampleRate,
            channels = activeChannels,
        )
    }

    private fun stopSelfSafely() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        isCapturing = false
        captureJob?.cancel()
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "soundcap_capture_channel"
        private const val NOTIFICATION_ID = 4102
        private const val WAVEFORM_BAR_COUNT = 44

        const val ACTION_START = "com.example.audio.START"
        const val ACTION_PAUSE = "com.example.audio.PAUSE"
        const val ACTION_RESUME = "com.example.audio.RESUME"
        const val ACTION_STOP = "com.example.audio.STOP"
        const val ACTION_ADD_MARKER = "com.example.audio.ADD_MARKER"

        const val EXTRA_SOURCE = "extra_source"
        const val EXTRA_BITRATE = "extra_bitrate"
        const val EXTRA_SAMPLE_RATE = "extra_sample_rate"
        const val EXTRA_CHANNELS = "extra_channels"
        const val EXTRA_AUTO_EXPORT = "extra_auto_export"
        const val EXTRA_SKIP_SILENCE = "extra_skip_silence"
        const val EXTRA_BLOCK_SYSTEM_SOUNDS = "extra_block_system_sounds"
        const val EXTRA_VOX_ENABLED = "extra_vox_enabled"
        const val EXTRA_VOX_THRESHOLD_DB = "extra_vox_threshold_db"
        const val EXTRA_TITLE_PREFIX = "extra_title_prefix"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_PROJECTION_DATA = "extra_projection_data"
        const val EXTRA_AUTO_STOP_MS = "extra_auto_stop_ms"
        const val EXTRA_MARKER_LABEL = "extra_marker_label"

        @Volatile
        private var liveFxParams: LiveFxParams = LiveFxParams()

        @Volatile
        private var autoStopDeadlineMs: Long = 0L

        @Volatile
        private var activeAutoStopDurationMs: Long = 0L

        fun updateLiveFx(params: LiveFxParams) {
            liveFxParams = params
        }

        fun setAutoStopDuration(durationMs: Long) {
            if (durationMs > 0L) {
                activeAutoStopDurationMs = durationMs
                autoStopDeadlineMs = System.currentTimeMillis() + durationMs
            } else {
                activeAutoStopDurationMs = 0L
                autoStopDeadlineMs = 0L
            }
            val cur = _snapshot.value
            if (cur.phase == RecordingPhase.RECORDING || cur.phase == RecordingPhase.PAUSED) {
                _snapshot.value = cur.copy(
                    remainingTimerMs = if (durationMs > 0L) durationMs else 0L,
                    autoStopDurationMs = activeAutoStopDurationMs,
                )
            }
        }

        private val _snapshot = MutableStateFlow(CaptureSnapshot())
        val snapshot: StateFlow<CaptureSnapshot> = _snapshot.asStateFlow()

        fun clearTransientMessages() {
            val cur = _snapshot.value
            if (cur.phase == RecordingPhase.ERROR) {
                _snapshot.value = cur.copy(phase = RecordingPhase.IDLE, errorMessageBn = null)
            } else {
                _snapshot.value = cur.copy(
                    statusMessageBn = "",
                    errorMessageBn = null,
                    lastSavedTitle = null,
                    lastSavedId = null,
                )
            }
        }

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.notification_channel_name),
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = context.getString(R.string.notification_channel_desc)
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, AudioCaptureService::class.java).apply {
                this.action = action
            }
            context.startService(intent)
        }
    }
}
