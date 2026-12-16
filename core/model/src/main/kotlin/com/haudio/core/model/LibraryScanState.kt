package com.haudio.core.model

public sealed interface LibraryScanState {
    public data object Idle : LibraryScanState

    public data class Scanning(
        public val processedCount: Int,
        public val totalCount: Int? = null,
        public val currentItem: String = "",
    ) : LibraryScanState

    public data class Completed(
        public val addedOrUpdatedCount: Int,
        public val removedCount: Int,
    ) : LibraryScanState

    public data class Error(
        public val message: String,
    ) : LibraryScanState
}

public enum class TrackSortOrder {
    TITLE,
    ARTIST,
    ALBUM,
    DATE_ADDED,
}
