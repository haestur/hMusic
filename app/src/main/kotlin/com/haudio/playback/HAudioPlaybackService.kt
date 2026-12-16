package com.haudio.playback

import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.haudio.core.audioengine.AudioEngineController
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.source.api.DspPreferencesRepository
import com.haudio.core.source.api.UserPreferencesRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class HAudioPlaybackService : MediaLibraryService() {

    @Inject
    lateinit var preferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var dspPreferencesRepository: DspPreferencesRepository

    @Inject
    lateinit var audioEngineController: AudioEngineController

    @Inject
    lateinit var trackDao: TrackDao

    @Inject
    lateinit var playlistDao: PlaylistDao

    private var mediaLibrarySession: MediaLibrarySession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val player = HAudioNativePlayer(
            context = this,
            audioEngineController = audioEngineController,
            resolveMediaUri = { mediaId ->
                trackDao.getTrackById(mediaId)?.uri?.let(Uri::parse)
            },
            ioDispatcher = Dispatchers.IO,
        )

        val libraryCallback = HAudioMediaLibraryCallback(
            trackDao = trackDao,
            playlistDao = playlistDao,
            preferencesRepository = preferencesRepository,
            scope = serviceScope,
            ioDispatcher = Dispatchers.IO,
        )

        mediaLibrarySession = MediaLibrarySession.Builder(
            this,
            player,
            libraryCallback,
        ).build()

        serviceScope.launch {
            preferencesRepository.preferences
                .map { it.pauseOnDisconnect }
                .distinctUntilChanged()
                .collect { pauseOnDisconnect ->
                    player.setPauseOnDisconnect(pauseOnDisconnect)
                }
        }

        serviceScope.launch {
            dspPreferencesRepository.dspSettings
                .distinctUntilChanged()
                .collect { settings ->
                    audioEngineController.applyDspSettings(settings)
                }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaLibrarySession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaLibrarySession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        mediaLibrarySession?.run {
            player.release()
            release()
        }
        mediaLibrarySession = null
        super.onDestroy()
    }
}
