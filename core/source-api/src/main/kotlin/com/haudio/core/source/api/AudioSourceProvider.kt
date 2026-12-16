package com.haudio.core.source.api

import com.haudio.core.model.AudioTrack
import com.haudio.core.model.StreamDescriptor

public enum class SourceSearchFilter {
    ALL,
    TRACKS,
    ALBUMS,
    ARTISTS,
    PLAYLISTS,
}

public interface AudioSourceProvider {
    public val sourceId: String
    public val displayName: String

    public suspend fun search(
        query: String,
        filter: SourceSearchFilter = SourceSearchFilter.ALL,
    ): List<AudioTrack>

    public suspend fun resolveStream(trackId: String): StreamDescriptor
}
