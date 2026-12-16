package com.haudio.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.PlaybackState
import com.haudio.core.model.RepeatMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Media3PlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
) : PlaybackController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var pendingCommand: ((MediaController) -> Unit)? = null
    private var positionTickerJob: Job? = null
    private var currentQueue: List<AudioTrack> = emptyList()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncFromController()
            if (isPlaying) {
                startPositionTicker()
            } else {
                stopPositionTicker()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncFromController()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncFromController()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            syncFromController()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            syncFromController()
        }

        @OptIn(UnstableApi::class)
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            _state.update { it.copy(audioSessionId = audioSessionId) }
        }
    }

    init {
        connectController()
    }

    override fun playQueue(
        tracks: List<AudioTrack>,
        startIndex: Int,
        shuffle: Boolean,
    ) {
        if (tracks.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        currentQueue = tracks.toList()

        withController { mediaController ->
            val mediaItems = tracks.map { it.toMediaItem() }
            mediaController.shuffleModeEnabled = shuffle
            mediaController.setMediaItems(mediaItems, safeIndex, C.TIME_UNSET)
            mediaController.prepare()
            mediaController.play()
            syncFromController()
        }
    }

    override fun playPause() {
        withController { mediaController ->
            if (mediaController.isPlaying) {
                mediaController.pause()
            } else {
                if (mediaController.playbackState == Player.STATE_IDLE && currentQueue.isNotEmpty()) {
                    mediaController.prepare()
                }
                mediaController.play()
            }
        }
    }

    override fun seekTo(positionMs: Long) {
        withController { mediaController ->
            val clamped = positionMs.coerceAtLeast(0L)
            mediaController.seekTo(clamped)
            _state.update { it.copy(positionMs = clamped) }
        }
    }

    override fun skipNext() {
        withController { mediaController ->
            if (mediaController.hasNextMediaItem()) {
                mediaController.seekToNextMediaItem()
            }
        }
    }

    override fun skipPrevious() {
        withController { mediaController ->
            if (mediaController.currentPosition > RESTART_THRESHOLD_MS) {
                mediaController.seekTo(0L)
            } else if (mediaController.hasPreviousMediaItem()) {
                mediaController.seekToPreviousMediaItem()
            } else {
                mediaController.seekTo(0L)
            }
        }
    }

    override fun toggleShuffle() {
        withController { mediaController ->
            mediaController.shuffleModeEnabled = !mediaController.shuffleModeEnabled
            syncFromController()
        }
    }

    override fun cycleRepeatMode() {
        withController { mediaController ->
            val nextMode = when (mediaController.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
            mediaController.repeatMode = nextMode
            syncFromController()
        }
    }

    override fun playFromQueueIndex(index: Int) {
        if (index !in currentQueue.indices) return
        withController { mediaController ->
            mediaController.seekToDefaultPosition(index)
            mediaController.play()
            syncFromController()
        }
    }

    override fun removeFromQueue(index: Int) {
        if (index !in currentQueue.indices) return
        val mutableQueue = currentQueue.toMutableList()
        mutableQueue.removeAt(index)
        currentQueue = mutableQueue

        withController { mediaController ->
            if (index < mediaController.mediaItemCount) {
                mediaController.removeMediaItem(index)
            }
            syncFromController()
        }
    }

    private fun connectController() {
        val sessionToken = SessionToken(
            context,
            ComponentName(context, HAudioPlaybackService::class.java),
        )
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }.onSuccess { mediaController ->
                    controller = mediaController
                    mediaController.addListener(playerListener)
                    syncFromController()
                    pendingCommand?.invoke(mediaController)
                    pendingCommand = null
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun withController(block: (MediaController) -> Unit) {
        val active = controller
        if (active != null) {
            block(active)
        } else {
            pendingCommand = block
            if (controllerFuture == null) {
                connectController()
            }
        }
    }

    private fun startPositionTicker() {
        if (positionTickerJob?.isActive == true) return
        positionTickerJob = scope.launch {
            while (isActive) {
                val active = controller
                if (active != null && active.isPlaying) {
                    val duration = active.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                        ?: _state.value.currentTrack?.durationMs
                        ?: 0L
                    _state.update {
                        it.copy(
                            positionMs = active.currentPosition.coerceAtLeast(0L),
                            durationMs = duration,
                        )
                    }
                }
                delay(POSITION_UPDATE_INTERVAL_MS)
            }
        }
    }

    private fun stopPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = null
    }

    private fun syncFromController() {
        val active = controller ?: return
        val index = active.currentMediaItemIndex
        val track = currentQueue.getOrNull(index)
        val duration = active.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            ?: track?.durationMs
            ?: 0L

        _state.update { previous ->
            previous.copy(
                currentTrack = track,
                queue = currentQueue,
                currentIndex = if (track != null) index else -1,
                isPlaying = active.isPlaying,
                positionMs = active.currentPosition.coerceAtLeast(0L),
                durationMs = duration,
                repeatMode = when (active.repeatMode) {
                    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                    else -> RepeatMode.OFF
                },
                shuffleEnabled = active.shuffleModeEnabled,
            )
        }
    }

    private fun AudioTrack.toMediaItem(): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(albumArtUri?.let(Uri::parse))
            .build()

        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(Uri.parse(uri))
            .setMediaMetadata(metadata)
            .build()
    }

    private companion object {
        private const val POSITION_UPDATE_INTERVAL_MS = 250L
        private const val RESTART_THRESHOLD_MS = 3_000L
    }
}
