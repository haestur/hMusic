package com.haudio.widget

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import androidx.glance.appwidget.updateAll
import com.haudio.core.model.AudioFormatFormatter
import com.haudio.core.model.AudioTrack
import com.haudio.tile.HAudioTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class WidgetSnapshot(
    val title: String,
    val artist: String,
    val formatBadge: String,
    val isPlaying: Boolean,
)

object HAudioWidgetUpdater {
    private const val PREFS_NAME = "haudio_widget_state"
    private const val KEY_TITLE = "title"
    private const val KEY_ARTIST = "artist"
    private const val KEY_FORMAT = "format"
    private const val KEY_PLAYING = "is_playing"

    fun readSnapshot(context: Context): WidgetSnapshot {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return WidgetSnapshot(
            title = prefs.getString(KEY_TITLE, "hAudio").orEmpty().ifBlank { "hAudio" },
            artist = prefs.getString(KEY_ARTIST, "Выберите трек").orEmpty(),
            formatBadge = prefs.getString(KEY_FORMAT, "").orEmpty(),
            isPlaying = prefs.getBoolean(KEY_PLAYING, false),
        )
    }

    fun notifyPlaybackStateChanged(
        context: Context,
        scope: CoroutineScope,
        track: AudioTrack?,
        isPlaying: Boolean,
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val badge = track?.let { AudioFormatFormatter.formatTrackQualityBadge(it) }.orEmpty()
        prefs.edit()
            .putString(KEY_TITLE, track?.title ?: "hAudio")
            .putString(KEY_ARTIST, track?.artist ?: "Готов к воспроизведению")
            .putString(KEY_FORMAT, badge)
            .putBoolean(KEY_PLAYING, isPlaying)
            .apply()

        scope.launch(Dispatchers.IO) {
            runCatching { HAudioWidget().updateAll(context) }
        }
        runCatching {
            TileService.requestListeningState(
                context,
                ComponentName(context, HAudioTileService::class.java),
            )
        }
    }
}
