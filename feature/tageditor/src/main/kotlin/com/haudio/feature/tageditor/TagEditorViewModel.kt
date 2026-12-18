package com.haudio.feature.tageditor

import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.haudio.core.audioengine.PlaybackController
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.mapper.toDomain
import com.haudio.core.database.mapper.toEntity
import com.haudio.core.model.Album
import com.haudio.core.model.AudioTrack
import com.haudio.core.tags.AudioTagMetadata
import com.haudio.core.tags.TagRepository
import com.haudio.core.tags.TagWriteOutcome
import com.haudio.feature.tageditor.di.TagEditorIoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject

@Immutable
public data class TagEditorUiState(
    public val backendInfo: String = "",
    public val targetTracks: ImmutableList<AudioTrack> = persistentListOf(),
    public val isBatchMode: Boolean = false,
    public val title: String = "",
    public val artist: String = "",
    public val album: String = "",
    public val albumArtist: String = "",
    public val yearText: String = "",
    public val genre: String = "",
    public val trackNumberText: String = "",
    public val discNumberText: String = "",
    public val comment: String = "",
    public val lyrics: String = "",
    public val artworkBytes: ByteArray? = null,
    public val artworkInfo: String = "Обложка отсутствует",
    public val removeArtwork: Boolean = false,
    public val compressArtwork: Boolean = false,
    public val isLoading: Boolean = true,
    public val isSaving: Boolean = false,
    public val saveResultMessage: String? = null,
    public val pendingWritePermissionSender: IntentSender? = null,
    public val lastSavedEpochMs: Long = 0L,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TagEditorUiState) return false
        return backendInfo == other.backendInfo &&
            targetTracks == other.targetTracks &&
            isBatchMode == other.isBatchMode &&
            title == other.title &&
            artist == other.artist &&
            album == other.album &&
            albumArtist == other.albumArtist &&
            yearText == other.yearText &&
            genre == other.genre &&
            trackNumberText == other.trackNumberText &&
            discNumberText == other.discNumberText &&
            comment == other.comment &&
            lyrics == other.lyrics &&
            artworkInfo == other.artworkInfo &&
            removeArtwork == other.removeArtwork &&
            compressArtwork == other.compressArtwork &&
            isLoading == other.isLoading &&
            isSaving == other.isSaving &&
            saveResultMessage == other.saveResultMessage &&
            pendingWritePermissionSender == other.pendingWritePermissionSender &&
            lastSavedEpochMs == other.lastSavedEpochMs &&
            artworkBytes.contentEquals(other.artworkBytes)
    }

    override fun hashCode(): Int {
        var result = backendInfo.hashCode()
        result = 31 * result + targetTracks.hashCode()
        result = 31 * result + isBatchMode.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + artist.hashCode()
        result = 31 * result + album.hashCode()
        result = 31 * result + albumArtist.hashCode()
        result = 31 * result + yearText.hashCode()
        result = 31 * result + genre.hashCode()
        result = 31 * result + trackNumberText.hashCode()
        result = 31 * result + discNumberText.hashCode()
        result = 31 * result + comment.hashCode()
        result = 31 * result + lyrics.hashCode()
        result = 31 * result + artworkInfo.hashCode()
        result = 31 * result + removeArtwork.hashCode()
        result = 31 * result + compressArtwork.hashCode()
        result = 31 * result + isLoading.hashCode()
        result = 31 * result + isSaving.hashCode()
        result = 31 * result + (saveResultMessage?.hashCode() ?: 0)
        result = 31 * result + (pendingWritePermissionSender?.hashCode() ?: 0)
        result = 31 * result + lastSavedEpochMs.hashCode()
        result = 31 * result + (artworkBytes?.contentHashCode() ?: 0)
        return result
    }
}

public sealed interface TagEditorUiIntent {
    public data class UpdateTitle(public val value: String) : TagEditorUiIntent
    public data class UpdateArtist(public val value: String) : TagEditorUiIntent
    public data class UpdateAlbum(public val value: String) : TagEditorUiIntent
    public data class UpdateAlbumArtist(public val value: String) : TagEditorUiIntent
    public data class UpdateYear(public val value: String) : TagEditorUiIntent
    public data class UpdateGenre(public val value: String) : TagEditorUiIntent
    public data class UpdateTrackNumber(public val value: String) : TagEditorUiIntent
    public data class UpdateDiscNumber(public val value: String) : TagEditorUiIntent
    public data class UpdateComment(public val value: String) : TagEditorUiIntent
    public data class UpdateLyrics(public val value: String) : TagEditorUiIntent
    public data class ReplaceArtwork(public val bytes: ByteArray) : TagEditorUiIntent {
        override fun equals(other: Any?): Boolean =
            this === other || (other is ReplaceArtwork && bytes.contentEquals(other.bytes))

        override fun hashCode(): Int = bytes.contentHashCode()
    }

    public data object RemoveArtwork : TagEditorUiIntent
    public data class SetCompressArtwork(public val compress: Boolean) : TagEditorUiIntent
    public data object Save : TagEditorUiIntent
    public data object WritePermissionGranted : TagEditorUiIntent
    public data class WritePermissionDenied(
        public val message: String = "Доступ к записи отклонен пользователем",
    ) : TagEditorUiIntent
    public data object DismissMessage : TagEditorUiIntent
}

@HiltViewModel
public class TagEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val tagRepository: TagRepository,
    private val trackDao: TrackDao,
    private val playbackController: PlaybackController,
    @TagEditorIoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val trackId: String = savedStateHandle.get<String>(ARG_TRACK_ID).orEmpty()
    private val albumId: String = savedStateHandle.get<String>(ARG_ALBUM_ID).orEmpty()

    private val _uiState = MutableStateFlow(
        TagEditorUiState(backendInfo = tagRepository.backendInfo()),
    )
    public val uiState: StateFlow<TagEditorUiState> = _uiState.asStateFlow()

    init {
        loadTarget()
    }

    public fun onIntent(intent: TagEditorUiIntent) {
        when (intent) {
            is TagEditorUiIntent.UpdateTitle -> _uiState.update { it.copy(title = intent.value) }
            is TagEditorUiIntent.UpdateArtist -> _uiState.update { it.copy(artist = intent.value) }
            is TagEditorUiIntent.UpdateAlbum -> _uiState.update { it.copy(album = intent.value) }
            is TagEditorUiIntent.UpdateAlbumArtist -> _uiState.update { it.copy(albumArtist = intent.value) }
            is TagEditorUiIntent.UpdateYear -> _uiState.update {
                it.copy(yearText = intent.value.filter(Char::isDigit).take(4))
            }

            is TagEditorUiIntent.UpdateGenre -> _uiState.update { it.copy(genre = intent.value) }
            is TagEditorUiIntent.UpdateTrackNumber -> _uiState.update {
                it.copy(trackNumberText = intent.value.filter(Char::isDigit).take(4))
            }

            is TagEditorUiIntent.UpdateDiscNumber -> _uiState.update {
                it.copy(discNumberText = intent.value.filter(Char::isDigit).take(3))
            }

            is TagEditorUiIntent.UpdateComment -> _uiState.update { it.copy(comment = intent.value) }
            is TagEditorUiIntent.UpdateLyrics -> _uiState.update { it.copy(lyrics = intent.value) }
            is TagEditorUiIntent.ReplaceArtwork -> _uiState.update {
                it.copy(
                    artworkBytes = intent.bytes,
                    artworkInfo = describeArtworkBytes(intent.bytes),
                    removeArtwork = false,
                )
            }

            TagEditorUiIntent.RemoveArtwork -> _uiState.update {
                it.copy(
                    artworkBytes = null,
                    artworkInfo = "Будет удалена при сохранении",
                    removeArtwork = true,
                )
            }

            is TagEditorUiIntent.SetCompressArtwork -> _uiState.update {
                it.copy(compressArtwork = intent.compress)
            }

            TagEditorUiIntent.Save -> saveAll(permissionAlreadyRequested = false)
            TagEditorUiIntent.WritePermissionGranted -> {
                _uiState.update { it.copy(pendingWritePermissionSender = null) }
                saveAll(permissionAlreadyRequested = true)
            }

            is TagEditorUiIntent.WritePermissionDenied -> _uiState.update {
                it.copy(
                    pendingWritePermissionSender = null,
                    isSaving = false,
                    saveResultMessage = intent.message,
                )
            }

            TagEditorUiIntent.DismissMessage -> _uiState.update { it.copy(saveResultMessage = null) }
        }
    }

    private fun loadTarget() {
        viewModelScope.launch {
            val loadedTracks = withContext(ioDispatcher) {
                when {
                    albumId.isNotBlank() -> trackDao.getAllTracksOnce(0L)
                        .map { it.toDomain() }
                        .filter { track ->
                            val artist = track.albumArtist.ifBlank { track.artist }
                            Album.createId(track.album, artist) == albumId
                        }

                    trackId.isNotBlank() -> listOfNotNull(trackDao.getTrackById(trackId)?.toDomain())
                    else -> emptyList()
                }
            }

            if (loadedTracks.isEmpty()) {
                _uiState.update { it.copy(isLoading = false, saveResultMessage = "Трек не найден") }
                return@launch
            }

            val first = loadedTracks.first()
            val tags = withContext(ioDispatcher) { tagRepository.readTags(first) }
            val batch = loadedTracks.size > 1

            _uiState.update {
                it.copy(
                    targetTracks = loadedTracks.toImmutableList(),
                    isBatchMode = batch,
                    title = if (batch) "" else tags.title,
                    artist = tags.artist,
                    album = tags.album,
                    albumArtist = tags.albumArtist,
                    yearText = tags.year.takeIf { y -> y > 0 }?.toString().orEmpty(),
                    genre = tags.genre,
                    trackNumberText = if (batch) "" else tags.trackNumber.takeIf { n -> n > 0 }?.toString().orEmpty(),
                    discNumberText = tags.discNumber.takeIf { d -> d > 0 }?.toString().orEmpty(),
                    comment = tags.comment,
                    lyrics = if (batch) "" else tags.lyrics,
                    artworkBytes = tags.artworkBytes,
                    artworkInfo = describeArtworkBytes(tags.artworkBytes),
                    isLoading = false,
                )
            }
        }
    }

    private fun saveAll(permissionAlreadyRequested: Boolean = false) {
        val current = _uiState.value
        if (current.targetTracks.isEmpty() || current.isSaving) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSaving = true,
                    saveResultMessage = null,
                    pendingWritePermissionSender = null,
                )
            }

            if (!permissionAlreadyRequested) {
                val batchSender = withContext(ioDispatcher) {
                    tagRepository.createBatchWritePermissionRequest(current.targetTracks)
                }
                if (batchSender != null) {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            pendingWritePermissionSender = batchSender,
                        )
                    }
                    return@launch
                }
            }

            val yearInt = current.yearText.toIntOrNull() ?: 0
            val discInt = current.discNumberText.toIntOrNull() ?: 0
            val singleTrackNum = current.trackNumberText.toIntOrNull() ?: 0

            val finalArtworkBytes = withContext(ioDispatcher) {
                val raw = current.artworkBytes
                if (!current.removeArtwork && raw != null && current.compressArtwork) {
                    compressArtworkBytes(raw)
                } else {
                    raw
                }
            }

            var successCount = 0
            var requestedPermissionSender: IntentSender? = null
            val failureReasons = mutableListOf<String>()
            val updatedDbTracks = mutableListOf<AudioTrack>()

            val saveTimestamp = System.currentTimeMillis()
            withContext(ioDispatcher) {
                for (track in current.targetTracks) {
                    val meta = AudioTagMetadata(
                        title = if (current.isBatchMode) track.title else current.title,
                        artist = current.artist,
                        album = current.album,
                        albumArtist = current.albumArtist,
                        year = yearInt,
                        genre = current.genre,
                        trackNumber = if (current.isBatchMode) track.trackNumber else singleTrackNum,
                        discNumber = discInt.takeIf { it > 0 } ?: track.discNumber,
                        comment = current.comment,
                        lyrics = if (current.isBatchMode) "" else current.lyrics,
                        artworkBytes = finalArtworkBytes,
                        removeArtwork = current.removeArtwork,
                    )
                    when (val outcome = tagRepository.writeTagsDetailed(track, meta)) {
                        TagWriteOutcome.Success -> {
                            successCount++
                            updatedDbTracks += track.copy(
                                title = meta.title.ifBlank { track.title },
                                artist = meta.artist.ifBlank { track.artist },
                                album = meta.album.ifBlank { track.album },
                                albumArtist = meta.albumArtist,
                                year = meta.year,
                                genre = meta.genre,
                                trackNumber = meta.trackNumber,
                                discNumber = meta.discNumber,
                                albumArtUri = when {
                                    current.removeArtwork -> null
                                    finalArtworkBytes != null -> track.uri
                                    else -> track.albumArtUri
                                },
                                coverVersion = saveTimestamp,
                            )
                        }

                        is TagWriteOutcome.NeedsPermission -> {
                            if (!permissionAlreadyRequested) {
                                requestedPermissionSender = outcome.intentSender
                                break
                            } else {
                                failureReasons += "Нет системного разрешения на запись файла ${track.title}"
                            }
                        }

                        is TagWriteOutcome.Failure -> {
                            failureReasons += outcome.reason
                        }
                    }
                }
                if (updatedDbTracks.isNotEmpty()) {
                    trackDao.upsertAll(updatedDbTracks.map { it.toEntity() })
                }
            }

            if (updatedDbTracks.isNotEmpty()) {
                updatedDbTracks.forEach { updated ->
                    playbackController.refreshTrackMetadata(updated.id)
                }
            }

            if (requestedPermissionSender != null) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        pendingWritePermissionSender = requestedPermissionSender,
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    isSaving = false,
                    targetTracks = if (updatedDbTracks.isNotEmpty()) {
                        updatedDbTracks.toImmutableList()
                    } else {
                        it.targetTracks
                    },
                    artworkBytes = finalArtworkBytes,
                    artworkInfo = describeArtworkBytes(finalArtworkBytes),
                    lastSavedEpochMs = if (updatedDbTracks.isNotEmpty()) saveTimestamp else it.lastSavedEpochMs,
                    saveResultMessage = when {
                        successCount == current.targetTracks.size ->
                            "Сохранено атомарно ($successCount трек.)"

                        failureReasons.isNotEmpty() ->
                            "Ошибка сохранения: ${failureReasons.first()}"

                        else ->
                            "Сохранено $successCount из ${current.targetTracks.size}"
                    },
                )
            }
        }
    }

    private fun describeArtworkBytes(bytes: ByteArray?): String {
        if (bytes == null || bytes.isEmpty()) return "Обложка отсутствует"
        val sizeKb = (bytes.size / 1024).coerceAtLeast(1)
        val bounds = runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) "${opts.outWidth}×${opts.outHeight} px" else null
        }.getOrNull()
        return if (bounds != null) "$bounds • $sizeKb КБ" else "$sizeKb КБ"
    }

    private fun compressArtworkBytes(raw: ByteArray): ByteArray = runCatching {
        val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return raw
        val maxDim = 1000
        val scale = minOf(1f, maxDim.toFloat() / maxOf(bitmap.width, bitmap.height).coerceAtLeast(1))
        val target = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        target.compress(Bitmap.CompressFormat.JPEG, 88, out)
        if (target !== bitmap) target.recycle()
        bitmap.recycle()
        out.toByteArray()
    }.getOrDefault(raw)

    public companion object {
        public const val ARG_TRACK_ID: String = "trackId"
        public const val ARG_ALBUM_ID: String = "albumId"
    }
}
