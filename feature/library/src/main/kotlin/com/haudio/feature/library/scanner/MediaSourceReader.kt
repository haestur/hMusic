package com.haudio.feature.library.scanner

import com.haudio.core.model.AudioTrack

internal interface MediaSourceReader {
    suspend fun readMediaStoreTracks(): List<AudioTrack>

    suspend fun readSafTreeTracks(treeUri: String): List<AudioTrack>
}
