package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class PlaybackState(
    val activeKey: String? = null,
    val title: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val speed: Float = 1.0f,
    val errorBn: String? = null,
)

class AudioPlayerController(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    fun toggleFile(key: String, filePath: String, title: String) {
        val current = _state.value
        if (current.activeKey == key) {
            togglePauseResume()
            return
        }
        stop()
        val file = File(filePath)
        if (!file.exists()) {
            _state.value = PlaybackState(errorBn = "অডিও ফাইলটি পাওয়া যায়নি।")
            return
        }
        playInternal(key, title) { mp -> mp.setDataSource(file.absolutePath) }
    }

    fun toggleUri(key: String, uri: Uri, title: String) {
        val current = _state.value
        if (current.activeKey == key) {
            togglePauseResume()
            return
        }
        stop()
        playInternal(key, title) { mp -> mp.setDataSource(context, uri) }
    }

    private fun playInternal(key: String, title: String, setSource: (MediaPlayer) -> Unit) {
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                setSource(this)
                prepareAsync()
                setOnPreparedListener { player ->
                    applySpeed(player, _state.value.speed)
                    player.start()
                    _state.value = PlaybackState(
                        activeKey = key,
                        title = title,
                        isPlaying = true,
                        positionMs = 0,
                        durationMs = player.duration.coerceAtLeast(0),
                        speed = _state.value.speed,
                    )
                    startProgressLoop()
                }
                setOnCompletionListener {
                    progressJob?.cancel()
                    _state.value = _state.value.copy(
                        isPlaying = false,
                        positionMs = 0,
                    )
                }
                setOnErrorListener { _, _, _ ->
                    progressJob?.cancel()
                    _state.value = PlaybackState(errorBn = "অডিওটি প্লে করা যাচ্ছে না।")
                    true
                }
            }
            mediaPlayer = mp
        } catch (e: Exception) {
            _state.value = PlaybackState(
                errorBn = "প্লেব্যাক ত্রুটি: ${e.localizedMessage ?: "অজানা"}",
            )
        }
    }

    fun togglePauseResume() {
        val mp = mediaPlayer ?: return
        if (mp.isPlaying) {
            mp.pause()
            progressJob?.cancel()
            _state.value = _state.value.copy(isPlaying = false, positionMs = mp.currentPosition)
        } else {
            mp.start()
            _state.value = _state.value.copy(isPlaying = true)
            startProgressLoop()
        }
    }

    fun seekTo(positionMs: Int) {
        val mp = mediaPlayer ?: return
        val safePos = positionMs.coerceIn(0, _state.value.durationMs.coerceAtLeast(0))
        runCatching { mp.seekTo(safePos) }
        _state.value = _state.value.copy(positionMs = safePos)
    }

    fun cycleSpeed() {
        val nextSpeed = when (_state.value.speed) {
            1.0f -> 1.25f
            1.25f -> 1.5f
            1.5f -> 2.0f
            else -> 1.0f
        }
        _state.value = _state.value.copy(speed = nextSpeed)
        mediaPlayer?.let { applySpeed(it, nextSpeed) }
    }

    private fun applySpeed(player: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && player.isPlaying) {
            runCatching {
                player.playbackParams = PlaybackParams().setSpeed(speed)
            }
        }
    }

    private var previewTrimStartMs: Long = 0L
    private var previewTrimEndMs: Long = Long.MAX_VALUE
    private var previewCutRegions: List<TimeRangeMs> = emptyList()

    fun setPreviewEdits(
        trimStartMs: Long,
        trimEndMs: Long,
        cutRegions: List<TimeRangeMs>,
    ) {
        previewTrimStartMs = trimStartMs
        previewTrimEndMs = trimEndMs
        previewCutRegions = cutRegions.sortedBy { it.startMs }
    }

    fun clearPreviewEdits() {
        previewTrimStartMs = 0L
        previewTrimEndMs = Long.MAX_VALUE
        previewCutRegions = emptyList()
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (mediaPlayer?.isPlaying == true) {
                val mp = mediaPlayer ?: break
                var pos = mp.currentPosition
                val posMs = pos.toLong()

                // Auto-skip excluded trim/cut segments during editor preview
                if (previewCutRegions.isNotEmpty() || previewTrimStartMs > 0L || previewTrimEndMs < Long.MAX_VALUE) {
                    if (posMs < previewTrimStartMs) {
                        pos = previewTrimStartMs.toInt()
                        runCatching { mp.seekTo(pos) }
                    } else if (posMs >= previewTrimEndMs) {
                        mp.pause()
                        runCatching { mp.seekTo(previewTrimStartMs.toInt()) }
                        _state.value = _state.value.copy(
                            isPlaying = false,
                            positionMs = previewTrimStartMs.toInt(),
                        )
                        break
                    } else {
                        val hit = previewCutRegions.firstOrNull { posMs >= it.startMs && posMs < it.endMs }
                        if (hit != null) {
                            val target = hit.endMs.coerceAtMost(previewTrimEndMs).toInt()
                            pos = target
                            runCatching { mp.seekTo(target) }
                        }
                    }
                }

                _state.value = _state.value.copy(
                    positionMs = pos,
                    durationMs = mp.duration.coerceAtLeast(0),
                )
                delay(45L)
            }
        }
    }

    fun stop() {
        progressJob?.cancel()
        clearPreviewEdits()
        runCatching {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        mediaPlayer = null
        _state.value = PlaybackState(speed = _state.value.speed)
    }
}
