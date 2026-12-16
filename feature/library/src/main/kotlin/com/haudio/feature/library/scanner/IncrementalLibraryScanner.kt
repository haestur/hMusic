package com.haudio.feature.library.scanner

import com.haudio.core.database.dao.FolderDao
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.database.mapper.toEntity
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.LibraryScanState
import com.haudio.core.source.api.LocalLibraryScanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class IncrementalLibraryScanner @Inject constructor(
    private val mediaSourceReader: MediaSourceReader,
    private val trackDao: TrackDao,
    private val folderDao: FolderDao,
) : LocalLibraryScanner {

    private val scanMutex = Mutex()
    private val _scanState = MutableStateFlow<LibraryScanState>(LibraryScanState.Idle)
    override val scanState: StateFlow<LibraryScanState> = _scanState.asStateFlow()

    override suspend fun scan(safFolderUris: List<String>): LibraryScanState = scanMutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                _scanState.value = LibraryScanState.Scanning(
                    processedCount = 0,
                    totalCount = null,
                    currentItem = "MediaStore",
                )

                val discoveredByKey = LinkedHashMap<String, AudioTrack>()
                val mediaStoreTracks = mediaSourceReader.readMediaStoreTracks()
                mediaStoreTracks.forEach { track ->
                    discoveredByKey[dedupeKey(track)] = track
                }

                _scanState.value = LibraryScanState.Scanning(
                    processedCount = discoveredByKey.size,
                    totalCount = null,
                    currentItem = "SAF",
                )

                val allSafUris = buildSet {
                    addAll(safFolderUris)
                    folderDao.getAllOnce()
                        .filter { it.isSafTree }
                        .forEach { add(it.uri) }
                }

                allSafUris.forEach { treeUri ->
                    val safTracks = mediaSourceReader.readSafTreeTracks(treeUri)
                    safTracks.forEach { track ->
                        val key = dedupeKey(track)
                        if (key !in discoveredByKey) {
                            discoveredByKey[key] = track
                        }
                    }
                    _scanState.value = LibraryScanState.Scanning(
                        processedCount = discoveredByKey.size,
                        totalCount = null,
                        currentItem = treeUri,
                    )
                }

                val finalTracks = discoveredByKey.values.toList()
                val removedCount = trackDao.syncSourceTracks(
                    sourceId = AudioTrack.LOCAL_SOURCE_ID,
                    incomingTracks = finalTracks.map { it.toEntity() },
                )

                val completed = LibraryScanState.Completed(
                    addedOrUpdatedCount = finalTracks.size,
                    removedCount = removedCount,
                )
                _scanState.value = completed
                completed
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                val failure = LibraryScanState.Error(
                    message = error.message ?: "Library scan failed",
                )
                _scanState.value = failure
                failure
            }
        }
    }

    private fun dedupeKey(track: AudioTrack): String {
        val path = track.filePath.trim()
        return if (path.isNotBlank() && !path.startsWith("content://")) {
            path.lowercase(Locale.ROOT)
        } else {
            track.uri
        }
    }
}
