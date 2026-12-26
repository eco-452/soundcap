package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.os.PowerManager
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

data class PlaylistItem(
    val key: String,
    val filePath: String,
    val title: String,
    val subtitle: String = "",
)

data class PlaybackState(
    val activeKey: String? = null,
    val title: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val speed: Float = 1.0f,
    val queueIndex: Int = -1,
    val queueSize: Int = 0,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val loopStartMs: Long? = null,
    val loopEndMs: Long? = null,
    val errorBn: String? = null,
)

class AudioPlayerController(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    private var playlist: List<PlaylistItem> = emptyList()
    private var currentQueueIndex: Int = -1

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    init {
        PlaybackNotificationHelper.attachController(this)
    }

    fun playQueue(items: List<PlaylistItem>, startIndex: Int) {
        if (items.isEmpty() || startIndex !in items.indices) return
        val target = items[startIndex]
        val current = _state.value
        if (current.activeKey == target.key) {
            playlist = items
            currentQueueIndex = startIndex
            syncQueueFlags()
            togglePauseResume()
            return
        }
        playlist = items
        currentQueueIndex = startIndex
        playQueueItem(startIndex)
    }

    private fun playQueueItem(index: Int) {
        if (index !in playlist.indices) {
            stop()
            return
        }
        val item = playlist[index]
        currentQueueIndex = index
        stopPlayerOnly()
        val file = File(item.filePath)
        if (!file.exists()) {
            _state.value = PlaybackState(
                errorBn = "অডিও ফাইলটি পাওয়া যায়নি।",
                speed = _state.value.speed,
            )
            PlaybackNotificationHelper.cancel(context)
            return
        }
        playInternal(item.key, item.title, isQueueItem = true) { mp ->
            mp.setDataSource(file.absolutePath)
        }
    }

    fun playNext() {
        if (playlist.isEmpty()) return
        val next = currentQueueIndex + 1
        if (next in playlist.indices) {
            playQueueItem(next)
        } else {
            stop()
        }
    }

    fun playPrevious() {
        if (playlist.isEmpty()) return
        val pos = _state.value.positionMs
        if (pos > 3000) {
            seekTo(0)
            return
        }
        val prev = currentQueueIndex - 1
        if (prev in playlist.indices) {
            playQueueItem(prev)
        } else {
            seekTo(0)
        }
    }

    fun toggleFile(key: String, filePath: String, title: String) {
        val current = _state.value
        if (current.activeKey == key) {
            togglePauseResume()
            return
        }
        playlist = emptyList()
        currentQueueIndex = -1
        stopPlayerOnly()
        val file = File(filePath)
        if (!file.exists()) {
            _state.value = PlaybackState(errorBn = "অডিও ফাইলটি পাওয়া যায়নি।")
            return
        }
        playInternal(key, title, isQueueItem = false) { mp -> mp.setDataSource(file.absolutePath) }
    }

    fun toggleUri(key: String, uri: Uri, title: String) {
        val current = _state.value
        if (current.activeKey == key) {
            togglePauseResume()
            return
        }
        playlist = emptyList()
        currentQueueIndex = -1
        stopPlayerOnly()
        playInternal(key, title, isQueueItem = false) { mp -> mp.setDataSource(context, uri) }
    }

    private fun playInternal(
        key: String,
        title: String,
        isQueueItem: Boolean,
        setSource: (MediaPlayer) -> Unit,
    ) {
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                runCatching { setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK) }
                setSource(this)
                prepareAsync()
                setOnPreparedListener { player ->
                    applySpeed(player, _state.value.speed)
                    player.start()
                    val qSize = if (isQueueItem) playlist.size else 0
                    val qIdx = if (isQueueItem) currentQueueIndex else -1
                    val newState = PlaybackState(
                        activeKey = key,
                        title = title,
                        isPlaying = true,
                        positionMs = 0,
                        durationMs = player.duration.coerceAtLeast(0),
                        speed = _state.value.speed,
                        queueIndex = qIdx,
                        queueSize = qSize,
                        hasNext = isQueueItem && qIdx in 0 until qSize - 1,
                        hasPrevious = isQueueItem && qIdx > 0,
                    )
                    _state.value = newState
                    PlaybackNotificationHelper.showOrUpdate(context, newState)
                    startProgressLoop()
                }
                setOnCompletionListener {
                    progressJob?.cancel()
                    val inEditor = key.startsWith("edit:")
                    if (!inEditor && isQueueItem && currentQueueIndex + 1 in playlist.indices) {
                        playQueueItem(currentQueueIndex + 1)
                    } else {
                        val doneState = _state.value.copy(
                            isPlaying = false,
                            positionMs = 0,
                        )
                        _state.value = doneState
                        PlaybackNotificationHelper.showOrUpdate(context, doneState)
                    }
                }
                setOnErrorListener { _, _, _ ->
                    progressJob?.cancel()
                    _state.value = PlaybackState(errorBn = "অডিওটি প্লে করা যাচ্ছে না।")
                    PlaybackNotificationHelper.cancel(context)
                    true
                }
            }
            mediaPlayer = mp
        } catch (e: Exception) {
            _state.value = PlaybackState(
                errorBn = "প্লেব্যাক ত্রুটি: ${e.localizedMessage ?: "অজানা"}",
            )
            PlaybackNotificationHelper.cancel(context)
        }
    }

    private fun syncQueueFlags() {
        val qSize = playlist.size
        val qIdx = currentQueueIndex
        _state.value = _state.value.copy(
            queueIndex = qIdx,
            queueSize = qSize,
            hasNext = qIdx in 0 until qSize - 1,
            hasPrevious = qIdx > 0,
        )
    }

    fun togglePauseResume() {
        val mp = mediaPlayer ?: return
        if (mp.isPlaying) {
            mp.pause()
            progressJob?.cancel()
            val s = _state.value.copy(isPlaying = false, positionMs = mp.currentPosition)
            _state.value = s
            PlaybackNotificationHelper.showOrUpdate(context, s)
        } else {
            mp.start()
            val s = _state.value.copy(isPlaying = true)
            _state.value = s
            PlaybackNotificationHelper.showOrUpdate(context, s)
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
            2.0f -> 0.75f
            else -> 1.0f
        }
        setSpeed(nextSpeed)
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        _state.value = _state.value.copy(speed = clamped)
        mediaPlayer?.let { applySpeed(it, clamped) }
    }

    fun setLoopRange(startMs: Long?, endMs: Long?) {
        val s = startMs?.coerceAtLeast(0L)
        val e = endMs?.coerceAtLeast(0L)
        if (s != null && e != null && e <= s + 200L) {
            _state.value = _state.value.copy(loopStartMs = s, loopEndMs = null)
        } else {
            _state.value = _state.value.copy(loopStartMs = s, loopEndMs = e)
        }
    }

    fun clearLoop() {
        _state.value = _state.value.copy(loopStartMs = null, loopEndMs = null)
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

                // A-B Loop support for precision review / language & music practice
                val loopA = _state.value.loopStartMs
                val loopB = _state.value.loopEndMs
                if (loopA != null && loopB != null && loopB > loopA + 200L && posMs >= loopB) {
                    pos = loopA.toInt()
                    runCatching { mp.seekTo(pos) }
                }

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

    private fun stopPlayerOnly() {
        progressJob?.cancel()
        clearPreviewEdits()
        runCatching {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        mediaPlayer = null
    }

    fun stop() {
        stopPlayerOnly()
        playlist = emptyList()
        currentQueueIndex = -1
        _state.value = PlaybackState(speed = _state.value.speed)
        PlaybackNotificationHelper.cancel(context)
    }
}
