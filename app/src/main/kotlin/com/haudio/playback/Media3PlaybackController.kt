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
import com.haudio.artwork.ArtworkBitmapHelper
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.mapper.toDomain
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.PlaybackSessionSnapshot
import com.haudio.core.model.PlaybackState
import com.haudio.core.model.RepeatMode
import com.haudio.core.model.SleepTimerState
import com.haudio.widget.HAudioWidgetUpdater
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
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
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Media3PlaybackController internal constructor(
    private val context: Context,
    private val trackDao: TrackDao,
    private val sessionRepository: DataStorePlaybackSessionRepository,
    private val artworkBitmapHelper: ArtworkBitmapHelper,
    connectOnInit: Boolean = true,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : PlaybackController {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        trackDao: TrackDao,
        sessionRepository: DataStorePlaybackSessionRepository,
        artworkBitmapHelper: ArtworkBitmapHelper,
    ) : this(
        context = context,
        trackDao = trackDao,
        sessionRepository = sessionRepository,
        artworkBitmapHelper = artworkBitmapHelper,
        connectOnInit = true,
        ioDispatcher = Dispatchers.IO,
        mainDispatcher = Dispatchers.Main.immediate,
    )

    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _sleepTimerState = MutableStateFlow(SleepTimerState())
    override val sleepTimerState: StateFlow<SleepTimerState> = _sleepTimerState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var pendingCommand: ((MediaController) -> Unit)? = null
    private var positionTickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var persistSessionJob: Job? = null
    private var currentQueue: List<AudioTrack> = emptyList()
    private var restoredStartIndex: Int = 0
    private var restoredStartPositionMs: Long = 0L

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncFromController()
            if (isPlaying) {
                startPositionTicker()
            } else {
                stopPositionTicker()
                schedulePersistSession()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val stopAfterTrack = _sleepTimerState.value.stopAfterCurrentTrack
            val isNaturalTransition = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            if (stopAfterTrack && isNaturalTransition) {
                controller?.pause()
                _sleepTimerState.value = SleepTimerState()
            }
            syncFromController()
            schedulePersistSession()
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            syncFromController()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncFromController()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            syncFromController()
            schedulePersistSession()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            syncFromController()
            schedulePersistSession()
        }

        @OptIn(UnstableApi::class)
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            _state.update { it.copy(audioSessionId = audioSessionId) }
        }
    }

    init {
        if (connectOnInit) {
            restoreLastSession()
            connectController()
        }
    }

    internal fun setStateAndControllerForTest(
        playbackState: PlaybackState,
        mediaController: MediaController?,
    ) {
        currentQueue = playbackState.queue
        _state.value = playbackState
        controller = mediaController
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
            schedulePersistSession()
        }
    }

    override fun playNext(track: AudioTrack) {
        if (currentQueue.isEmpty()) {
            playQueue(listOf(track), startIndex = 0)
            return
        }
        val insertIndex = (_state.value.currentIndex + 1).coerceIn(0, currentQueue.size)
        val mutable = currentQueue.toMutableList()
        mutable.add(insertIndex, track)
        currentQueue = mutable

        withController { mediaController ->
            mediaController.addMediaItem(insertIndex, track.toMediaItem())
            syncFromController()
        }
    }

    override fun addToQueue(track: AudioTrack) {
        if (currentQueue.isEmpty()) {
            playQueue(listOf(track), startIndex = 0)
            return
        }
        val insertIndex = currentQueue.size
        currentQueue = currentQueue + track

        withController { mediaController ->
            mediaController.addMediaItem(insertIndex, track.toMediaItem())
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
            schedulePersistSession()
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

    override fun setSleepTimer(durationMs: Long?) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (durationMs == null || durationMs <= 0L) {
            _sleepTimerState.value = SleepTimerState()
            return
        }
        _sleepTimerState.value = SleepTimerState(
            remainingMs = durationMs,
            stopAfterCurrentTrack = false,
        )
        sleepTimerJob = scope.launch {
            var remaining = durationMs
            while (isActive && remaining > 0L) {
                val step = minOf(1_000L, remaining)
                delay(step)
                remaining -= step
                _sleepTimerState.value = SleepTimerState(
                    remainingMs = remaining.coerceAtLeast(0L),
                    stopAfterCurrentTrack = false,
                )
            }
            if (isActive) {
                controller?.pause()
                _sleepTimerState.value = SleepTimerState()
            }
        }
    }

    override fun setSleepAfterCurrentTrack(enabled: Boolean) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerState.value = SleepTimerState(
            remainingMs = 0L,
            stopAfterCurrentTrack = enabled,
        )
    }

    override fun refreshTrackMetadata(trackId: String) {
        if (trackId.isBlank()) return
        scope.launch {
            val updatedTrack = withContext(ioDispatcher) {
                trackDao.getTrackById(trackId)?.toDomain()
            } ?: return@launch

            val artworkJpeg = withContext(ioDispatcher) {
                artworkBitmapHelper.loadNotificationArtworkJpeg(updatedTrack, maxDimensionPx = 512)
            }

            val updatedIndices = mutableListOf<Int>()
            val mutableQueue = currentQueue.toMutableList()
            for (idx in mutableQueue.indices) {
                if (mutableQueue[idx].id == trackId) {
                    mutableQueue[idx] = updatedTrack
                    updatedIndices += idx
                }
            }
            if (updatedIndices.isNotEmpty()) {
                currentQueue = mutableQueue
                val refreshedItem = updatedTrack.toMediaItem(artworkJpeg)
                controller?.let { mediaController ->
                    updatedIndices.forEach { idx ->
                        if (idx < mediaController.mediaItemCount) {
                            mediaController.replaceMediaItem(idx, refreshedItem)
                        }
                    }
                }
                _state.update { prev ->
                    val newCurrent = if (prev.currentTrack?.id == trackId) updatedTrack else prev.currentTrack
                    prev.copy(
                        currentTrack = newCurrent,
                        queue = currentQueue,
                    )
                }
                val current = _state.value.currentTrack
                if (current != null && current.id == trackId) {
                    HAudioWidgetUpdater.notifyPlaybackStateChanged(
                        context = context,
                        scope = scope,
                        track = updatedTrack,
                        isPlaying = _state.value.isPlaying,
                        artworkBitmapHelper = artworkBitmapHelper,
                        forceCoverRefresh = true,
                    )
                }
            } else if (_state.value.currentTrack?.id == trackId) {
                _state.update { it.copy(currentTrack = updatedTrack) }
                HAudioWidgetUpdater.notifyPlaybackStateChanged(
                    context = context,
                    scope = scope,
                    track = updatedTrack,
                    isPlaying = _state.value.isPlaying,
                    artworkBitmapHelper = artworkBitmapHelper,
                    forceCoverRefresh = true,
                )
            }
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
                    val pending = pendingCommand
                    pendingCommand = null
                    if (pending != null) {
                        syncFromController()
                        pending.invoke(mediaController)
                    } else if (currentQueue.isNotEmpty() && mediaController.mediaItemCount == 0) {
                        applyRestoredQueueToController(mediaController)
                    } else {
                        syncFromController()
                    }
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
            var tickCount = 0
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
                    tickCount++
                    if (tickCount % 8 == 0) {
                        schedulePersistSession()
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
        val rawTrack = currentQueue.getOrNull(index)
        val extras = active.currentMediaItem?.mediaMetadata?.extras
        val track = if (rawTrack != null && extras != null) {
            val resolvedFormat = extras.getString(HAudioNativePlayer.EXTRA_FORMAT).orEmpty()
            val resolvedRate = extras.getInt(HAudioNativePlayer.EXTRA_SAMPLE_RATE, 0)
            val resolvedDepth = extras.getInt(HAudioNativePlayer.EXTRA_BIT_DEPTH, 0)
            val resolvedBitrate = extras.getInt(HAudioNativePlayer.EXTRA_BITRATE, 0)
            val updatedTrack = rawTrack.copy(
                format = resolvedFormat.ifBlank { rawTrack.format },
                sampleRateHz = if (resolvedRate > 0) resolvedRate else rawTrack.sampleRateHz,
                bitDepth = if (resolvedDepth > 0) resolvedDepth else rawTrack.bitDepth,
                bitrateKbps = if (resolvedBitrate > 0) resolvedBitrate else rawTrack.bitrateKbps,
            )
            if (updatedTrack != rawTrack && index in currentQueue.indices) {
                currentQueue = currentQueue.toMutableList().apply { set(index, updatedTrack) }
            }
            updatedTrack
        } else {
            rawTrack
        }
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
        HAudioWidgetUpdater.notifyPlaybackStateChanged(
            context = context,
            scope = scope,
            track = track,
            isPlaying = active.isPlaying,
            artworkBitmapHelper = artworkBitmapHelper,
        )
    }

    private fun restoreLastSession() {
        scope.launch {
            val snapshot = withContext(ioDispatcher) {
                sessionRepository.loadSnapshot()
            } ?: return@launch

            if (snapshot.queueTrackIds.isEmpty()) return@launch
            val resolvedTracks = withContext(ioDispatcher) {
                snapshot.queueTrackIds.mapNotNull { id -> trackDao.getTrackById(id)?.toDomain() }
            }
            if (resolvedTracks.isEmpty() || currentQueue.isNotEmpty()) return@launch

            val safeIdx = snapshot.currentIndex.coerceIn(0, resolvedTracks.lastIndex)
            val current = resolvedTracks[safeIdx]
            val safePos = snapshot.positionMs.coerceIn(0L, current.durationMs.coerceAtLeast(0L))

            currentQueue = resolvedTracks
            restoredStartIndex = safeIdx
            restoredStartPositionMs = safePos

            _state.value = PlaybackState(
                currentTrack = current,
                queue = resolvedTracks,
                currentIndex = safeIdx,
                isPlaying = false,
                positionMs = safePos,
                durationMs = current.durationMs,
                repeatMode = snapshot.repeatMode,
                shuffleEnabled = snapshot.shuffleEnabled,
            )
            HAudioWidgetUpdater.notifyPlaybackStateChanged(
                context = context,
                scope = scope,
                track = current,
                isPlaying = false,
                artworkBitmapHelper = artworkBitmapHelper,
            )

            controller?.let { mediaController ->
                if (mediaController.mediaItemCount == 0) {
                    applyRestoredQueueToController(mediaController)
                }
            }
        }
    }

    private fun applyRestoredQueueToController(mediaController: MediaController) {
        if (currentQueue.isEmpty()) return
        val items = currentQueue.map { it.toMediaItem() }
        val safeIdx = restoredStartIndex.coerceIn(0, items.lastIndex)
        mediaController.repeatMode = when (_state.value.repeatMode) {
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
        }
        mediaController.shuffleModeEnabled = _state.value.shuffleEnabled
        mediaController.setMediaItems(items, safeIdx, restoredStartPositionMs)
        mediaController.prepare()
    }

    private fun schedulePersistSession() {
        val current = _state.value
        val activeTrack = current.currentTrack ?: return
        if (activeTrack.sourceId == "radio") return
        val snapshot = PlaybackSessionSnapshot(
            queueTrackIds = current.queue.map { it.id },
            currentIndex = current.currentIndex.coerceAtLeast(0),
            positionMs = current.positionMs.coerceAtLeast(0L),
            repeatMode = current.repeatMode,
            shuffleEnabled = current.shuffleEnabled,
        )
        if (snapshot.queueTrackIds.isEmpty()) return

        persistSessionJob?.cancel()
        persistSessionJob = scope.launch {
            delay(SESSION_SAVE_DEBOUNCE_MS)
            withContext(ioDispatcher) {
                sessionRepository.saveSnapshot(snapshot)
            }
        }
    }

    private fun AudioTrack.toMediaItem(artworkJpeg: ByteArray? = null): MediaItem {
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(albumArtUri?.let(Uri::parse))
        if (artworkJpeg != null && artworkJpeg.isNotEmpty()) {
            metaBuilder.setArtworkData(artworkJpeg, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }

        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(Uri.parse(uri))
            .setMediaMetadata(metaBuilder.build())
            .build()
    }

    private companion object {
        private const val POSITION_UPDATE_INTERVAL_MS = 250L
        private const val SESSION_SAVE_DEBOUNCE_MS = 1_000L
        private const val RESTART_THRESHOLD_MS = 3_000L
    }
}
