package com.haudio.widget

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.service.quicksettings.TileService
import androidx.glance.appwidget.updateAll
import com.haudio.artwork.ArtworkBitmapHelper
import com.haudio.core.model.AudioFormatFormatter
import com.haudio.core.model.AudioTrack
import com.haudio.tile.HAudioTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

data class WidgetSnapshot(
    val title: String,
    val artist: String,
    val formatBadge: String,
    val isPlaying: Boolean,
    val coverFilePath: String,
)

object HAudioWidgetUpdater {
    private const val PREFS_NAME = "haudio_widget_state"
    private const val KEY_TITLE = "title"
    private const val KEY_ARTIST = "artist"
    private const val KEY_FORMAT = "format"
    private const val KEY_PLAYING = "is_playing"
    private const val KEY_COVER_TRACK_ID = "cover_track_id"
    private const val KEY_COVER_VERSION = "cover_version"
    private const val COVER_FILE_NAME = "widget_cover.jpg"

    @Volatile
    private var widgetUpdateJob: Job? = null

    fun readSnapshot(context: Context): WidgetSnapshot {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return WidgetSnapshot(
            title = prefs.getString(KEY_TITLE, "hAudio").orEmpty().ifBlank { "hAudio" },
            artist = prefs.getString(KEY_ARTIST, "Выберите трек").orEmpty(),
            formatBadge = prefs.getString(KEY_FORMAT, "").orEmpty(),
            isPlaying = prefs.getBoolean(KEY_PLAYING, false),
            coverFilePath = File(context.cacheDir, COVER_FILE_NAME).absolutePath,
        )
    }

    fun notifyPlaybackStateChanged(
        context: Context,
        scope: CoroutineScope,
        track: AudioTrack?,
        isPlaying: Boolean,
        artworkBitmapHelper: ArtworkBitmapHelper? = null,
        forceCoverRefresh: Boolean = false,
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val badge = track?.let { AudioFormatFormatter.formatTrackQualityBadge(it) }.orEmpty()
        val prevTrackId = prefs.getString(KEY_COVER_TRACK_ID, null)
        val prevCoverVersion = prefs.getLong(KEY_COVER_VERSION, -1L)
        val trackCoverChanged = track == null ||
            forceCoverRefresh ||
            track.id != prevTrackId ||
            track.coverVersion != prevCoverVersion

        prefs.edit()
            .putString(KEY_TITLE, track?.title ?: "hAudio")
            .putString(KEY_ARTIST, track?.artist ?: "Готов к воспроизведению")
            .putString(KEY_FORMAT, badge)
            .putBoolean(KEY_PLAYING, isPlaying)
            .apply()

        widgetUpdateJob?.cancel()
        widgetUpdateJob = scope.launch(Dispatchers.IO) {
            if (trackCoverChanged) {
                val targetFile = File(context.cacheDir, COVER_FILE_NAME)
                val bitmap = if (track != null && artworkBitmapHelper != null) {
                    artworkBitmapHelper.loadWidgetArtworkBitmap(track, maxDimensionPx = 384)
                } else {
                    null
                }
                if (bitmap != null) {
                    val tmpFile = File(context.cacheDir, "$COVER_FILE_NAME.tmp")
                    runCatching {
                        tmpFile.outputStream().use { out ->
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                            out.flush()
                        }
                        if (targetFile.exists()) targetFile.delete()
                        tmpFile.renameTo(targetFile)
                    }
                    bitmap.recycle()
                } else if (track == null || artworkBitmapHelper != null) {
                    if (targetFile.exists()) targetFile.delete()
                }
                prefs.edit()
                    .putString(KEY_COVER_TRACK_ID, track?.id)
                    .putLong(KEY_COVER_VERSION, track?.coverVersion ?: 0L)
                    .apply()
            }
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
