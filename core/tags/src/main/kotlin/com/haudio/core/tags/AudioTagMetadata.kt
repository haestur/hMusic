package com.haudio.core.tags

public data class AudioTagMetadata(
    public val title: String = "",
    public val artist: String = "",
    public val album: String = "",
    public val albumArtist: String = "",
    public val year: Int = 0,
    public val genre: String = "",
    public val trackNumber: Int = 0,
    public val discNumber: Int = 0,
    public val comment: String = "",
    public val lyrics: String = "",
    public val artworkBytes: ByteArray? = null,
    public val removeArtwork: Boolean = false,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioTagMetadata) return false
        return title == other.title &&
            artist == other.artist &&
            album == other.album &&
            albumArtist == other.albumArtist &&
            year == other.year &&
            genre == other.genre &&
            trackNumber == other.trackNumber &&
            discNumber == other.discNumber &&
            comment == other.comment &&
            lyrics == other.lyrics &&
            removeArtwork == other.removeArtwork &&
            artworkBytes.contentEquals(other.artworkBytes)
    }

    override fun hashCode(): Int {
        var result = title.hashCode()
        result = 31 * result + artist.hashCode()
        result = 31 * result + album.hashCode()
        result = 31 * result + albumArtist.hashCode()
        result = 31 * result + year
        result = 31 * result + genre.hashCode()
        result = 31 * result + trackNumber
        result = 31 * result + discNumber
        result = 31 * result + comment.hashCode()
        result = 31 * result + lyrics.hashCode()
        result = 31 * result + removeArtwork.hashCode()
        result = 31 * result + (artworkBytes?.contentHashCode() ?: 0)
        return result
    }
}
