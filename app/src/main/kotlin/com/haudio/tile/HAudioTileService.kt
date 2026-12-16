package com.haudio.tile

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.haudio.core.audioengine.PlaybackController
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface TilePlaybackEntryPoint {
    fun playbackController(): PlaybackController
}

class HAudioTileService : TileService() {

    private fun controller(): PlaybackController = EntryPointAccessors.fromApplication(
        applicationContext,
        TilePlaybackEntryPoint::class.java,
    ).playbackController()

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        controller().playPause()
        refreshTile(toggleHint = true)
    }

    private fun refreshTile(toggleHint: Boolean = false) {
        val tile = qsTile ?: return
        val state = controller().state.value
        val active = if (toggleHint) !state.isPlaying else state.isPlaying
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = state.currentTrack?.title?.ifBlank { null } ?: "hAudio"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) {
                state.currentTrack?.artist?.ifBlank { null } ?: "Воспроизведение"
            } else {
                "Пауза"
            }
        }
        tile.updateTile()
    }
}
