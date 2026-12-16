package com.haudio.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes as PlatformAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.haudio.core.audioengine.AudioEngineController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
class HAudioNativePlayer(
    private val context: Context,
    private val audioEngineController: AudioEngineController,
    private val resolveMediaUri: suspend (String) -> Uri?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : SimpleBasePlayer(Looper.getMainLooper()) {

    private data class QueueEntry(
        val uid: String,
        val mediaItem: MediaItem,
        val durationMs: Long = 0L,
    )

    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val queue = mutableListOf<QueueEntry>()
    private var nextEntryUid = 0L
    private var currentIndex: Int = C.INDEX_UNSET
    private var loadedEntryUid: String? = null
    private var pendingPositionMs: Long = 0L

    private var currentPlayWhenReady: Boolean = false
    private var playWhenReadyChangeReason: Int = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
    private var currentPlaybackState: Int = Player.STATE_IDLE
    private var currentRepeatMode: Int = Player.REPEAT_MODE_OFF
    private var currentShuffleEnabled: Boolean = false
    private var currentAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    private var pauseOnDisconnect: Boolean = true
    private var noisyReceiverRegistered: Boolean = false
    private var resumeOnAudioFocusGain: Boolean = false
    private var activeFocusRequest: AudioFocusRequest? = null
    private var monitorJob: Job? = null
    private var openJob: Job? = null

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && pauseOnDisconnect) {
                pauseFromSystemEvent()
            }
        }
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnAudioFocusGain = false
                pauseFromSystemEvent()
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            -> {
                if (currentPlayWhenReady) {
                    resumeOnAudioFocusGain = true
                    pauseFromSystemEvent()
                }
            }

            AudioManager.AUDIOFOCUS_GAIN -> {
                if (resumeOnAudioFocusGain) {
                    resumeOnAudioFocusGain = false
                    resumeFromAudioFocusGainInternal()
                }
            }
        }
    }

    fun setPauseOnDisconnect(enabled: Boolean) {
        pauseOnDisconnect = enabled
        updateNoisyReceiverRegistration()
    }

    override fun getState(): State {
        val playlistData = queue.map { entry ->
            MediaItemData.Builder(entry.uid)
                .setMediaItem(entry.mediaItem)
                .setMediaMetadata(entry.mediaItem.mediaMetadata)
                .setDurationUs(
                    if (entry.durationMs > 0L) entry.durationMs * 1_000L else C.TIME_UNSET,
                )
                .setIsSeekable(true)
                .build()
        }

        val resolvedIndex = if (queue.isEmpty()) {
            C.INDEX_UNSET
        } else {
            currentIndex.coerceIn(0, queue.lastIndex)
        }

        return State.Builder()
            .setAvailableCommands(AVAILABLE_COMMANDS)
            .setPlayWhenReady(currentPlayWhenReady, playWhenReadyChangeReason)
            .setPlaybackState(currentPlaybackState)
            .setAudioAttributes(currentAudioAttributes)
            .setRepeatMode(currentRepeatMode)
            .setShuffleModeEnabled(currentShuffleEnabled)
            .setPlaylist(playlistData)
            .setCurrentMediaItemIndex(resolvedIndex)
            .setContentPositionMs {
                val activeUid = queue.getOrNull(resolvedIndex)?.uid
                if (activeUid != null && activeUid == loadedEntryUid) {
                    audioEngineController.getPositionMs().coerceAtLeast(0L)
                } else {
                    pendingPositionMs.coerceAtLeast(0L)
                }
            }
            .build()
    }

    override fun handleSetMediaItems(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<*> {
        openJob?.cancel()
        stopMonitor()
        queue.clear()
        mediaItems.forEach { item ->
            queue.add(QueueEntry(uid = nextUid(), mediaItem = item))
        }
        loadedEntryUid = null
        pendingPositionMs = if (startPositionMs == C.TIME_UNSET) 0L else startPositionMs.coerceAtLeast(0L)

        if (queue.isEmpty()) {
            currentIndex = C.INDEX_UNSET
            currentPlayWhenReady = false
            currentPlaybackState = Player.STATE_IDLE
            audioEngineController.stop()
            abandonAudioFocus()
            return Futures.immediateVoidFuture()
        }

        currentIndex = if (startIndex == C.INDEX_UNSET) 0 else startIndex.coerceIn(0, queue.lastIndex)
        return if (currentPlaybackState != Player.STATE_IDLE || currentPlayWhenReady) {
            openEntryAsync(index = currentIndex, startPosMs = pendingPositionMs)
        } else {
            Futures.immediateVoidFuture()
        }
    }

    override fun handleAddMediaItems(
        index: Int,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<*> {
        if (mediaItems.isEmpty()) return Futures.immediateVoidFuture()
        val insertIndex = index.coerceIn(0, queue.size)
        val entries = mediaItems.map { item -> QueueEntry(uid = nextUid(), mediaItem = item) }
        queue.addAll(insertIndex, entries)
        if (currentIndex == C.INDEX_UNSET) {
            currentIndex = 0
        } else if (insertIndex <= currentIndex) {
            currentIndex += entries.size
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        if (queue.isEmpty() || fromIndex >= toIndex) return Futures.immediateVoidFuture()
        val safeFrom = fromIndex.coerceIn(0, queue.lastIndex)
        val safeTo = toIndex.coerceIn(safeFrom, queue.size)
        val removingCurrent = currentIndex in safeFrom until safeTo

        for (i in safeTo - 1 downTo safeFrom) {
            queue.removeAt(i)
        }

        if (queue.isEmpty()) {
            openJob?.cancel()
            stopMonitor()
            audioEngineController.stop()
            loadedEntryUid = null
            currentIndex = C.INDEX_UNSET
            currentPlayWhenReady = false
            currentPlaybackState = Player.STATE_IDLE
            pendingPositionMs = 0L
            abandonAudioFocus()
            return Futures.immediateVoidFuture()
        }

        return when {
            removingCurrent -> {
                currentIndex = safeFrom.coerceAtMost(queue.lastIndex)
                pendingPositionMs = 0L
                loadedEntryUid = null
                if (currentPlaybackState != Player.STATE_IDLE || currentPlayWhenReady) {
                    openEntryAsync(index = currentIndex, startPosMs = 0L)
                } else {
                    Futures.immediateVoidFuture()
                }
            }

            currentIndex >= safeTo -> {
                currentIndex -= (safeTo - safeFrom)
                Futures.immediateVoidFuture()
            }

            else -> Futures.immediateVoidFuture()
        }
    }

    override fun handleMoveMediaItems(
        fromIndex: Int,
        toIndex: Int,
        newIndex: Int,
    ): ListenableFuture<*> {
        if (queue.isEmpty() || fromIndex >= toIndex) return Futures.immediateVoidFuture()
        val safeFrom = fromIndex.coerceIn(0, queue.lastIndex)
        val safeTo = toIndex.coerceIn(safeFrom, queue.size)
        val moved = queue.subList(safeFrom, safeTo).toList()
        val currentUid = queue.getOrNull(currentIndex)?.uid

        for (i in safeTo - 1 downTo safeFrom) {
            queue.removeAt(i)
        }
        val adjustedNewIndex = newIndex.coerceIn(0, queue.size)
        queue.addAll(adjustedNewIndex, moved)
        if (currentUid != null) {
            currentIndex = queue.indexOfFirst { it.uid == currentUid }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        if (queue.isEmpty()) {
            currentPlaybackState = Player.STATE_ENDED
            return Futures.immediateVoidFuture()
        }
        val targetIndex = currentIndex.coerceIn(0, queue.lastIndex)
        currentIndex = targetIndex
        val entry = queue[targetIndex]
        if (loadedEntryUid == entry.uid && currentPlaybackState == Player.STATE_READY) {
            return Futures.immediateVoidFuture()
        }
        return openEntryAsync(index = targetIndex, startPosMs = pendingPositionMs)
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        playWhenReadyChangeReason = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
        if (!playWhenReady) {
            resumeOnAudioFocusGain = false
            currentPlayWhenReady = false
            audioEngineController.pause()
            stopMonitor()
            updateNoisyReceiverRegistration()
            return Futures.immediateVoidFuture()
        }

        if (queue.isEmpty()) {
            currentPlayWhenReady = false
            return Futures.immediateVoidFuture()
        }

        if (!requestAudioFocus()) {
            currentPlayWhenReady = false
            return Futures.immediateVoidFuture()
        }

        currentPlayWhenReady = true
        updateNoisyReceiverRegistration()

        val safeIndex = currentIndex.coerceIn(0, queue.lastIndex)
        currentIndex = safeIndex
        val currentEntry = queue[safeIndex]

        if (loadedEntryUid != currentEntry.uid) {
            return openEntryAsync(index = safeIndex, startPosMs = pendingPositionMs)
        }

        if (currentPlaybackState == Player.STATE_ENDED) {
            audioEngineController.seekTo(0L)
            pendingPositionMs = 0L
            currentPlaybackState = Player.STATE_READY
        }

        if (audioEngineController.play()) {
            startMonitor()
        } else {
            currentPlayWhenReady = false
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int,
    ): ListenableFuture<*> {
        if (queue.isEmpty()) return Futures.immediateVoidFuture()

        val targetIndex = if (mediaItemIndex == C.INDEX_UNSET) {
            currentIndex.coerceIn(0, queue.lastIndex)
        } else {
            mediaItemIndex.coerceIn(0, queue.lastIndex)
        }
        val targetPos = if (positionMs == C.TIME_UNSET) 0L else positionMs.coerceAtLeast(0L)
        val targetEntry = queue[targetIndex]

        if (targetIndex != currentIndex || loadedEntryUid != targetEntry.uid) {
            currentIndex = targetIndex
            pendingPositionMs = targetPos
            return openEntryAsync(index = targetIndex, startPosMs = targetPos)
        }

        pendingPositionMs = targetPos
        audioEngineController.seekTo(targetPos)
        if (currentPlaybackState == Player.STATE_ENDED) {
            currentPlaybackState = Player.STATE_READY
        }
        if (currentPlayWhenReady && !audioEngineController.isPlaying()) {
            if (requestAudioFocus() && audioEngineController.play()) {
                startMonitor()
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        openJob?.cancel()
        stopMonitor()
        currentPlayWhenReady = false
        currentPlaybackState = Player.STATE_IDLE
        loadedEntryUid = null
        pendingPositionMs = 0L
        audioEngineController.stop()
        abandonAudioFocus()
        updateNoisyReceiverRegistration()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        currentRepeatMode = repeatMode
        return Futures.immediateVoidFuture()
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        currentShuffleEnabled = shuffleModeEnabled
        return Futures.immediateVoidFuture()
    }

    override fun handleSetAudioAttributes(
        audioAttributes: AudioAttributes,
        handleAudioFocus: Boolean,
    ): ListenableFuture<*> {
        currentAudioAttributes = audioAttributes
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        openJob?.cancel()
        stopMonitor()
        unregisterNoisyReceiver()
        abandonAudioFocus()
        audioEngineController.release()
        scope.cancel()
        return Futures.immediateVoidFuture()
    }

    private fun openEntryAsync(index: Int, startPosMs: Long): ListenableFuture<Void?> {
        openJob?.cancel()
        stopMonitor()
        val entry = queue.getOrNull(index) ?: return Futures.immediateVoidFuture()
        val future = SettableFuture.create<Void?>()
        currentPlaybackState = Player.STATE_BUFFERING

        openJob = scope.launch {
            try {
                val openResult = withContext(ioDispatcher) {
                    val uri = entry.mediaItem.localConfiguration?.uri
                        ?: resolveMediaUri(entry.mediaItem.mediaId)
                        ?: return@withContext OpenResult.Failed

                    val opened = context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        audioEngineController.openFd(pfd.fd)
                    } ?: false

                    if (!opened) {
                        OpenResult.Failed
                    } else {
                        if (startPosMs > 0L) {
                            audioEngineController.seekTo(startPosMs)
                        }
                        val decodedDuration = audioEngineController.getDurationMs()
                            .takeIf { it > 0L }
                            ?: entry.durationMs
                        OpenResult.Success(decodedDuration)
                    }
                }

                when (openResult) {
                    is OpenResult.Success -> {
                        val updatedIndex = queue.indexOfFirst { it.uid == entry.uid }
                        if (updatedIndex >= 0) {
                            queue[updatedIndex] = queue[updatedIndex].copy(durationMs = openResult.durationMs)
                            currentIndex = updatedIndex
                            loadedEntryUid = entry.uid
                            pendingPositionMs = startPosMs
                            currentPlaybackState = Player.STATE_READY

                            if (currentPlayWhenReady && requestAudioFocus()) {
                                if (audioEngineController.play()) {
                                    startMonitor()
                                } else {
                                    currentPlayWhenReady = false
                                }
                            }
                        }
                    }

                    OpenResult.Failed -> {
                        loadedEntryUid = null
                        currentPlayWhenReady = false
                        currentPlaybackState = Player.STATE_ENDED
                    }
                }
                invalidateState()
                future.set(null)
            } catch (cancelled: CancellationException) {
                future.cancel(false)
                throw cancelled
            } catch (t: Throwable) {
                loadedEntryUid = null
                currentPlayWhenReady = false
                currentPlaybackState = Player.STATE_ENDED
                invalidateState()
                future.set(null)
            }
        }

        return future
    }

    private fun startMonitor() {
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch {
            while (isActive && currentPlayWhenReady) {
                delay(MONITOR_INTERVAL_MS)
                if (audioEngineController.isTrackEnded()) {
                    handleTrackCompleted()
                }
            }
        }
    }

    private fun stopMonitor() {
        monitorJob?.cancel()
        monitorJob = null
    }

    private fun handleTrackCompleted() {
        if (queue.isEmpty()) {
            stopMonitor()
            currentPlayWhenReady = false
            currentPlaybackState = Player.STATE_ENDED
            abandonAudioFocus()
            invalidateState()
            return
        }

        if (currentRepeatMode == Player.REPEAT_MODE_ONE) {
            audioEngineController.seekTo(0L)
            pendingPositionMs = 0L
            audioEngineController.play()
            invalidateState()
            return
        }

        val nextIdx = computeNextIndex()
        if (nextIdx != null) {
            currentIndex = nextIdx
            pendingPositionMs = 0L
            loadedEntryUid = null
            openEntryAsync(index = nextIdx, startPosMs = 0L)
        } else {
            stopMonitor()
            currentPlayWhenReady = false
            playWhenReadyChangeReason = Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM
            currentPlaybackState = Player.STATE_ENDED
            audioEngineController.stop()
            abandonAudioFocus()
            updateNoisyReceiverRegistration()
            invalidateState()
        }
    }

    private fun computeNextIndex(): Int? {
        if (queue.isEmpty()) return null
        if (currentShuffleEnabled && queue.size > 1) {
            val candidates = queue.indices.filter { it != currentIndex }
            return candidates.random()
        }
        val next = currentIndex + 1
        return when {
            next in queue.indices -> next
            currentRepeatMode == Player.REPEAT_MODE_ALL -> 0
            else -> null
        }
    }

    private fun pauseFromSystemEvent() {
        playWhenReadyChangeReason = Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
        currentPlayWhenReady = false
        audioEngineController.pause()
        stopMonitor()
        updateNoisyReceiverRegistration()
        invalidateState()
    }

    private fun resumeFromAudioFocusGainInternal() {
        if (queue.isEmpty()) return
        playWhenReadyChangeReason = Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
        currentPlayWhenReady = true
        updateNoisyReceiverRegistration()
        if (loadedEntryUid != null && audioEngineController.play()) {
            startMonitor()
        } else if (currentIndex in queue.indices) {
            openEntryAsync(index = currentIndex, startPosMs = pendingPositionMs)
        }
        invalidateState()
    }

    private fun requestAudioFocus(): Boolean {
        val existing = activeFocusRequest
        if (existing != null) {
            return audioManager.requestAudioFocus(existing) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }

        val attrs = PlatformAudioAttributes.Builder()
            .setUsage(PlatformAudioAttributes.USAGE_MEDIA)
            .setContentType(PlatformAudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener(audioFocusChangeListener)
            .build()
        activeFocusRequest = request
        return audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        activeFocusRequest?.let { request ->
            audioManager.abandonAudioFocusRequest(request)
        }
        activeFocusRequest = null
    }

    private fun updateNoisyReceiverRegistration() {
        val shouldRegister = pauseOnDisconnect && currentPlayWhenReady
        if (shouldRegister && !noisyReceiverRegistered) {
            ContextCompat.registerReceiver(
                context,
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            noisyReceiverRegistered = true
        } else if (!shouldRegister && noisyReceiverRegistered) {
            unregisterNoisyReceiver()
        }
    }

    private fun unregisterNoisyReceiver() {
        if (noisyReceiverRegistered) {
            runCatching { context.unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
    }

    private fun nextUid(): String = "entry_${nextEntryUid++}"

    private sealed interface OpenResult {
        data class Success(val durationMs: Long) : OpenResult
        data object Failed : OpenResult
    }

    private companion object {
        private const val MONITOR_INTERVAL_MS = 200L

        private val AVAILABLE_COMMANDS = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_STOP,
                Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_MEDIA_ITEM,
                Player.COMMAND_SET_SHUFFLE_MODE,
                Player.COMMAND_SET_REPEAT_MODE,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_TIMELINE,
                Player.COMMAND_GET_MEDIA_ITEMS_METADATA,
                Player.COMMAND_SET_MEDIA_ITEM,
                Player.COMMAND_CHANGE_MEDIA_ITEMS,
                Player.COMMAND_SET_AUDIO_ATTRIBUTES,
                Player.COMMAND_RELEASE,
            )
            .build()
    }
}
