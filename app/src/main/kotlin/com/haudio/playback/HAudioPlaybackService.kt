package com.haudio.playback

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.haudio.artwork.ArtworkBitmapHelper
import com.haudio.core.audioengine.AudioEngineController
import com.haudio.core.audioengine.BitPerfectAudioHelper
import com.haudio.core.audioengine.UsbDacManager
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.mapper.toDomain
import com.haudio.core.network.RemoteStreamResolver
import com.haudio.core.source.api.DspPreferencesRepository
import com.haudio.core.source.api.UserPreferencesRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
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
    lateinit var bitPerfectAudioHelper: BitPerfectAudioHelper

    @Inject
    lateinit var usbDacManager: UsbDacManager

    @Inject
    lateinit var trackDao: TrackDao

    @Inject
    lateinit var playlistDao: PlaylistDao

    @Inject
    lateinit var remoteStreamResolver: RemoteStreamResolver

    @Inject
    lateinit var artworkBitmapHelper: ArtworkBitmapHelper

    private var mediaLibrarySession: MediaLibrarySession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val player = HAudioNativePlayer(
            context = this,
            audioEngineController = audioEngineController,
            bitPerfectAudioHelper = bitPerfectAudioHelper,
            usbDacManager = usbDacManager,
            resolveTrackMetadata = { mediaId, _ ->
                trackDao.getTrackById(mediaId.removePrefix(HAudioMediaLibraryCallback.TRACK_PREFIX))?.toDomain()
            },
            remoteStreamResolver = remoteStreamResolver,
            onStreamMetadataResolved = { mediaId, format, sampleRateHz, bitDepth, bitrateKbps ->
                val cleanId = mediaId.removePrefix(HAudioMediaLibraryCallback.TRACK_PREFIX)
                trackDao.updateTechnicalMetadata(
                    id = cleanId,
                    format = format,
                    sampleRateHz = sampleRateHz,
                    bitDepth = bitDepth,
                    bitrateKbps = bitrateKbps,
                )
            },
            loadArtworkData = { track ->
                artworkBitmapHelper.loadNotificationArtworkJpeg(track, maxDimensionPx = 512)
            },
            ioDispatcher = Dispatchers.IO,
        )

        val libraryCallback = HAudioMediaLibraryCallback(
            trackDao = trackDao,
            playlistDao = playlistDao,
            preferencesRepository = preferencesRepository,
            scope = serviceScope,
            ioDispatcher = Dispatchers.IO,
            artUriMapper = { albumArtUri, trackUri ->
                AlbumArtContentProvider.buildArtworkUri(albumArtUri = albumArtUri, trackUri = trackUri)
            },
            onGrantArtPermission = { packageName, uri ->
                runCatching {
                    grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            },
            contentStyleExtrasBuilder = { browsableStyle, playableStyle ->
                Bundle().apply {
                    putBoolean(HAudioMediaLibraryCallback.EXTRA_CONTENT_STYLE_SUPPORTED, true)
                    browsableStyle?.let {
                        putInt(HAudioMediaLibraryCallback.EXTRA_CONTENT_STYLE_BROWSABLE, it)
                    }
                    playableStyle?.let {
                        putInt(HAudioMediaLibraryCallback.EXTRA_CONTENT_STYLE_PLAYABLE, it)
                    }
                }
            },
        )

        mediaLibrarySession = MediaLibrarySession.Builder(
            this,
            player,
            libraryCallback,
        ).build()

        serviceScope.launch {
            preferencesRepository.preferences
                .distinctUntilChanged()
                .collect { prefs ->
                    player.updatePreferences(prefs)
                }
        }

        serviceScope.launch {
            dspPreferencesRepository.dspSettings
                .distinctUntilChanged()
                .collect { settings ->
                    val route = usbDacManager.resolveActiveOutputRoute()
                    val boundProfile = settings.deviceProfiles.firstOrNull { it.deviceKey == route.deviceKey }
                    val effective = if (boundProfile != null) {
                        settings.copy(
                            eqEnabled = boundProfile.eqEnabled,
                            peqEnabled = boundProfile.peqEnabled,
                            activePresetName = boundProfile.activePresetName,
                            bandGainsDb = boundProfile.bandGainsDb,
                            peqBands = boundProfile.peqBands,
                        )
                    } else {
                        settings
                    }
                    audioEngineController.applyDspSettings(effective)
                }
        }

        serviceScope.launch {
            usbDacManager.connectedUsbDevice.collect {
                val settings = dspPreferencesRepository.dspSettings.first()
                val route = usbDacManager.resolveActiveOutputRoute()
                val boundProfile = settings.deviceProfiles.firstOrNull { it.deviceKey == route.deviceKey }
                if (boundProfile != null) {
                    audioEngineController.applyDspSettings(
                        settings.copy(
                            eqEnabled = boundProfile.eqEnabled,
                            peqEnabled = boundProfile.peqEnabled,
                            activePresetName = boundProfile.activePresetName,
                            bandGainsDb = boundProfile.bandGainsDb,
                            peqBands = boundProfile.peqBands,
                        ),
                    )
                }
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
