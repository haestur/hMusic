package com.haudio.core.database.mapper

import com.haudio.core.database.dao.PlaylistWithTrackCount
import com.haudio.core.database.entity.TrackEntity
import com.haudio.core.database.entity.WatchedFolderEntity
import com.haudio.core.model.AudioFolder
import com.haudio.core.model.AudioTrack
import com.haudio.core.model.Playlist

public fun TrackEntity.toDomain(): AudioTrack = AudioTrack(
    id = id,
    uri = uri,
    filePath = filePath,
    title = title,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    durationMs = durationMs,
    trackNumber = trackNumber,
    discNumber = discNumber,
    year = year,
    genre = genre,
    bitrateKbps = bitrateKbps,
    sampleRateHz = sampleRateHz,
    bitDepth = bitDepth,
    format = format,
    sizeBytes = sizeBytes,
    dateAddedEpochSec = dateAddedEpochSec,
    albumArtUri = albumArtUri,
    sourceId = sourceId,
    replayGainTrackDb = replayGainTrackDb,
    replayGainAlbumDb = replayGainAlbumDb,
    replayGainPeak = replayGainPeak,
    cueStartMs = cueStartMs,
    cueEndMs = cueEndMs,
    coverVersion = coverVersion,
)

public fun AudioTrack.toEntity(): TrackEntity = TrackEntity(
    id = id,
    uri = uri,
    filePath = filePath,
    title = title,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    durationMs = durationMs,
    trackNumber = trackNumber,
    discNumber = discNumber,
    year = year,
    genre = genre,
    bitrateKbps = bitrateKbps,
    sampleRateHz = sampleRateHz,
    bitDepth = bitDepth,
    format = format,
    sizeBytes = sizeBytes,
    dateAddedEpochSec = dateAddedEpochSec,
    albumArtUri = albumArtUri,
    sourceId = sourceId,
    replayGainTrackDb = replayGainTrackDb,
    replayGainAlbumDb = replayGainAlbumDb,
    replayGainPeak = replayGainPeak,
    cueStartMs = cueStartMs,
    cueEndMs = cueEndMs,
    coverVersion = coverVersion,
)

public fun PlaylistWithTrackCount.toDomain(artworkUris: List<String> = emptyList()): Playlist = Playlist(
    id = id,
    name = name,
    trackCount = trackCount,
    createdAtEpochSec = createdAtEpochSec,
    updatedAtEpochSec = updatedAtEpochSec,
    totalDurationMs = totalDurationMs,
    artworkUris = artworkUris,
)

public fun WatchedFolderEntity.toDomain(trackCount: Int = 0): AudioFolder = AudioFolder(
    id = uri,
    uri = uri,
    name = name,
    path = displayPath,
    trackCount = trackCount,
    isSafTree = isSafTree,
    addedAtEpochSec = addedAtEpochSec,
)
