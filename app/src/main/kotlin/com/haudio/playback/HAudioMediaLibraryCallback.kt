package com.haudio.playback

import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.mapper.toDomain
import com.haudio.core.model.Album
import com.haudio.core.model.AudioTrack
import com.haudio.core.source.api.UserPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class HAudioMediaLibraryCallback(
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val uriParser: (String) -> Uri = Uri::parse,
    private val artUriMapper: (albumArtUri: String?, trackUri: String?) -> Uri? = { art, _ ->
        art?.let(uriParser)
    },
    private val onGrantArtPermission: (packageName: String, uri: Uri) -> Unit = { _, _ -> },
    private val contentStyleExtrasBuilder: ((browsableStyle: Int?, playableStyle: Int?) -> Bundle)? = null,
) : MediaLibrarySession.Callback {

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val rootParams = contentStyleExtrasBuilder?.let { builder ->
            LibraryParams.Builder()
                .setExtras(builder(CONTENT_STYLE_LIST, CONTENT_STYLE_LIST))
                .build()
        } ?: params
        return Futures.immediateFuture(LibraryResult.ofItem(buildRootItem(), rootParams))
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = futureOnIo {
        val pkg = browser.packageName
        val children = when {
            parentId == ROOT_ID -> buildTopCategories()
            parentId == CATEGORY_TRACKS -> {
                val minDurationMs = currentMinDurationMs()
                trackDao.getAllTracksOnce(minDurationMs)
                    .map { it.toDomain().toPlayableMediaItem(pkg) }
            }

            parentId == CATEGORY_ALBUMS -> {
                val minDurationMs = currentMinDurationMs()
                buildAlbumItems(
                    tracks = trackDao.getAllTracksOnce(minDurationMs).map { it.toDomain() },
                    browserPackage = pkg,
                )
            }

            parentId == CATEGORY_PLAYLISTS -> {
                playlistDao.getPlaylistsWithCountOnce()
                    .map { row ->
                        buildBrowsableItem(
                            mediaId = "$PLAYLIST_PREFIX${row.id}",
                            title = row.name,
                            subtitle = "${row.trackCount} трек(ов)",
                            mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                            browsableStyle = CONTENT_STYLE_GRID,
                            playableStyle = CONTENT_STYLE_LIST,
                        )
                    }
            }

            parentId.startsWith(ALBUM_PREFIX) -> {
                val albumId = parentId.removePrefix(ALBUM_PREFIX)
                val minDurationMs = currentMinDurationMs()
                trackDao.getAllTracksOnce(minDurationMs)
                    .asSequence()
                    .map { it.toDomain() }
                    .filter { track ->
                        val artist = track.albumArtist.ifBlank { track.artist }
                        Album.createId(track.album, artist) == albumId
                    }
                    .sortedWith(
                        compareBy<AudioTrack>(
                            { it.discNumber },
                            { it.trackNumber },
                            { it.title.lowercase() },
                        ),
                    )
                    .map { it.toPlayableMediaItem(pkg) }
                    .toList()
            }

            parentId.startsWith(PLAYLIST_PREFIX) -> {
                val playlistId = parentId.removePrefix(PLAYLIST_PREFIX).toLongOrNull()
                    ?: return@futureOnIo LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                playlistDao.getTracksForPlaylistOnce(playlistId)
                    .map { it.toDomain().toPlayableMediaItem(pkg) }
            }

            else -> return@futureOnIo LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        LibraryResult.ofItemList(children.paginate(page = page, pageSize = pageSize), params)
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = futureOnIo {
        val pkg = browser.packageName
        val item = when {
            mediaId == ROOT_ID -> buildRootItem()
            mediaId == CATEGORY_TRACKS -> buildTopCategories()[0]
            mediaId == CATEGORY_ALBUMS -> buildTopCategories()[1]
            mediaId == CATEGORY_PLAYLISTS -> buildTopCategories()[2]
            mediaId.startsWith(ALBUM_PREFIX) -> {
                val albumId = mediaId.removePrefix(ALBUM_PREFIX)
                buildAlbumItems(
                    tracks = trackDao.getAllTracksOnce(currentMinDurationMs()).map { it.toDomain() },
                    browserPackage = pkg,
                )
                    .firstOrNull { it.mediaId == mediaId }
                    ?: run {
                        if (albumId.isBlank()) null else null
                    }
            }

            mediaId.startsWith(PLAYLIST_PREFIX) -> {
                val playlistId = mediaId.removePrefix(PLAYLIST_PREFIX).toLongOrNull()
                playlistId?.let { id ->
                    playlistDao.getPlaylistByIdOnce(id)?.let { row ->
                        buildBrowsableItem(
                            mediaId = mediaId,
                            title = row.name,
                            subtitle = "${row.trackCount} трек(ов)",
                            mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                            browsableStyle = CONTENT_STYLE_GRID,
                            playableStyle = CONTENT_STYLE_LIST,
                        )
                    }
                }
            }

            else -> {
                val trackId = mediaId.removePrefix(TRACK_PREFIX)
                trackDao.getTrackById(trackId)?.toDomain()?.toPlayableMediaItem(pkg)
            }
        }

        if (item != null) {
            LibraryResult.ofItem(item, null)
        } else {
            LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> = futureOnIo {
        resolveMediaItems(mediaItems).toMutableList()
    }

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = futureOnIo {
        val resolved = if (mediaItems.isEmpty()) {
            trackDao.getAllTracksOnce(currentMinDurationMs())
                .map { it.toDomain().toPlayableMediaItem() }
        } else {
            resolveMediaItems(mediaItems)
        }
        val safeIndex = if (resolved.isEmpty()) 0 else startIndex.coerceIn(0, resolved.lastIndex)
        MediaSession.MediaItemsWithStartPosition(resolved, safeIndex, startPositionMs)
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = futureOnIo {
        val trimmed = query.trim()
        val count = if (trimmed.isEmpty()) {
            0
        } else {
            trackDao.searchTracksOnce(trimmed, currentMinDurationMs()).size
        }
        session.notifySearchResultChanged(browser, query, count, params)
        LibraryResult.ofVoid(params)
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = futureOnIo {
        val trimmed = query.trim()
        val pkg = browser.packageName
        val results = if (trimmed.isEmpty()) {
            emptyList()
        } else {
            trackDao.searchTracksOnce(trimmed, currentMinDurationMs())
                .map { it.toDomain().toPlayableMediaItem(pkg) }
        }
        LibraryResult.ofItemList(results.paginate(page = page, pageSize = pageSize), params)
    }

    private suspend fun resolveMediaItems(requestedItems: List<MediaItem>): List<MediaItem> {
        val resolved = mutableListOf<MediaItem>()
        for (item in requestedItems) {
            if (item.localConfiguration != null) {
                resolved += item
                continue
            }

            val id = item.mediaId
            when {
                id.startsWith(ALBUM_PREFIX) -> {
                    val albumId = id.removePrefix(ALBUM_PREFIX)
                    trackDao.getAllTracksOnce(currentMinDurationMs())
                        .asSequence()
                        .map { it.toDomain() }
                        .filter { track ->
                            val artist = track.albumArtist.ifBlank { track.artist }
                            Album.createId(track.album, artist) == albumId
                        }
                        .sortedWith(
                            compareBy<AudioTrack>(
                                { it.discNumber },
                                { it.trackNumber },
                                { it.title.lowercase() },
                            ),
                        )
                        .forEach { resolved += it.toPlayableMediaItem() }
                }

                id.startsWith(PLAYLIST_PREFIX) -> {
                    val playlistId = id.removePrefix(PLAYLIST_PREFIX).toLongOrNull()
                    if (playlistId != null) {
                        playlistDao.getTracksForPlaylistOnce(playlistId)
                            .forEach { resolved += it.toDomain().toPlayableMediaItem() }
                    }
                }

                else -> {
                    val trackId = id.removePrefix(TRACK_PREFIX)
                    val track = trackDao.getTrackById(trackId)?.toDomain()
                    if (track != null) {
                        resolved += track.toPlayableMediaItem()
                    } else {
                        val searchQuery = item.mediaMetadata.title?.toString().orEmpty()
                        if (searchQuery.isNotBlank()) {
                            trackDao.searchTracksOnce(searchQuery, currentMinDurationMs())
                                .firstOrNull()
                                ?.toDomain()
                                ?.let { resolved += it.toPlayableMediaItem() }
                        }
                    }
                }
            }
        }
        return resolved
    }

    private suspend fun currentMinDurationMs(): Long = runCatching {
        preferencesRepository.preferences.first().shortTrackFilter.minDurationMs
    }.getOrDefault(0L)

    private fun buildRootItem(): MediaItem = buildBrowsableItem(
        mediaId = ROOT_ID,
        title = "hAudio",
        subtitle = null,
        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
    )

    private fun buildTopCategories(): List<MediaItem> = listOf(
        buildBrowsableItem(
            mediaId = CATEGORY_TRACKS,
            title = "Все треки",
            subtitle = null,
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
            browsableStyle = CONTENT_STYLE_LIST,
            playableStyle = CONTENT_STYLE_LIST,
        ),
        buildBrowsableItem(
            mediaId = CATEGORY_ALBUMS,
            title = "Альбомы",
            subtitle = null,
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS,
            browsableStyle = CONTENT_STYLE_GRID,
            playableStyle = CONTENT_STYLE_LIST,
        ),
        buildBrowsableItem(
            mediaId = CATEGORY_PLAYLISTS,
            title = "Плейлисты",
            subtitle = null,
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
            browsableStyle = CONTENT_STYLE_GRID,
            playableStyle = CONTENT_STYLE_LIST,
        ),
    )

    private fun buildAlbumItems(
        tracks: List<AudioTrack>,
        browserPackage: String? = null,
    ): List<MediaItem> =
        tracks.groupBy { track ->
            val artist = track.albumArtist.ifBlank { track.artist }
            Album.createId(track.album, artist)
        }.map { (albumId, albumTracks) ->
            val first = albumTracks.first()
            val artist = first.albumArtist.ifBlank { first.artist }
            val artUri = artUriMapper(albumTracks.firstNotNullOfOrNull { it.albumArtUri }, first.uri)
            if (artUri != null && !browserPackage.isNullOrBlank()) {
                onGrantArtPermission(browserPackage, artUri)
            }
            val metadataBuilder = MediaMetadata.Builder()
                .setTitle(first.album)
                .setArtist(artist)
                .setSubtitle("$artist • ${albumTracks.size} трек(ов)")
                .setArtworkUri(artUri)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_ALBUM)
            contentStyleExtrasBuilder?.invoke(CONTENT_STYLE_GRID, CONTENT_STYLE_LIST)
                ?.let(metadataBuilder::setExtras)

            MediaItem.Builder()
                .setMediaId("$ALBUM_PREFIX$albumId")
                .setMediaMetadata(metadataBuilder.build())
                .build()
        }.sortedBy { it.mediaMetadata.title?.toString()?.lowercase().orEmpty() }

    private fun buildBrowsableItem(
        mediaId: String,
        title: String,
        subtitle: String?,
        mediaType: Int,
        browsableStyle: Int? = null,
        playableStyle: Int? = null,
    ): MediaItem {
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(mediaType)
        contentStyleExtrasBuilder?.invoke(browsableStyle, playableStyle)
            ?.let(metadataBuilder::setExtras)

        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    private fun AudioTrack.toPlayableMediaItem(browserPackage: String? = null): MediaItem {
        val artUri = artUriMapper(albumArtUri, uri)
        if (artUri != null && !browserPackage.isNullOrBlank()) {
            onGrantArtPermission(browserPackage, artUri)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(artUri)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build()

        return MediaItem.Builder()
            .setMediaId("$TRACK_PREFIX$id")
            .setUri(uriParser(uri))
            .setMediaMetadata(metadata)
            .build()
    }

    private fun <T> List<T>.paginate(
        page: Int,
        pageSize: Int,
    ): ImmutableList<T> {
        if (isEmpty() || page < 0 || pageSize <= 0) return ImmutableList.of()
        val fromIndex = (page.toLong() * pageSize.toLong()).coerceAtMost(size.toLong()).toInt()
        val toIndex = (fromIndex.toLong() + pageSize.toLong()).coerceAtMost(size.toLong()).toInt()
        return ImmutableList.copyOf(subList(fromIndex, toIndex))
    }

    private fun <T> futureOnIo(block: suspend () -> T): ListenableFuture<T> {
        val future = SettableFuture.create<T>()
        scope.launch(ioDispatcher) {
            try {
                future.set(block())
            } catch (cancellation: CancellationException) {
                future.cancel(false)
                throw cancellation
            } catch (error: Throwable) {
                future.setException(error)
            }
        }
        return future
    }

    companion object {
        const val ROOT_ID = "haudio_root"
        const val CATEGORY_TRACKS = "haudio_tracks"
        const val CATEGORY_ALBUMS = "haudio_albums"
        const val CATEGORY_PLAYLISTS = "haudio_playlists"
        const val TRACK_PREFIX = "track:"
        const val ALBUM_PREFIX = "album:"
        const val PLAYLIST_PREFIX = "playlist:"

        const val CONTENT_STYLE_LIST = 1
        const val CONTENT_STYLE_GRID = 2
        const val EXTRA_CONTENT_STYLE_SUPPORTED = "android.media.browse.CONTENT_STYLE_SUPPORTED"
        const val EXTRA_CONTENT_STYLE_BROWSABLE = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
        const val EXTRA_CONTENT_STYLE_PLAYABLE = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"
    }
}
