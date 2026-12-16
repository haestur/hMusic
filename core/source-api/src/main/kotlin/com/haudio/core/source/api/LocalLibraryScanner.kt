package com.haudio.core.source.api

import com.haudio.core.model.LibraryScanState
import kotlinx.coroutines.flow.StateFlow

public interface LocalLibraryScanner {
    public val scanState: StateFlow<LibraryScanState>

    public suspend fun scan(safFolderUris: List<String> = emptyList()): LibraryScanState
}
