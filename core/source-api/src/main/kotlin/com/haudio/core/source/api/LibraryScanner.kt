package com.haudio.core.source.api

import com.haudio.core.model.AudioTrack
import kotlinx.coroutines.flow.Flow

public interface LibraryScanner {
    public fun scan(roots: List<String>): Flow<AudioTrack>
}
