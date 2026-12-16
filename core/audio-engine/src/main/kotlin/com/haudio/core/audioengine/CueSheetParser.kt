package com.haudio.core.audioengine

import com.haudio.core.model.AudioTrack
import com.haudio.core.model.CueSheet
import com.haudio.core.model.CueTrack
import kotlinx.collections.immutable.toImmutableList

public object CueSheetParser {

    public fun parse(cueContent: String): CueSheet {
        var albumTitle = ""
        var albumPerformer = ""
        var year = 0
        var genre = ""
        var currentFile = ""

        var activeTrackNum: Int? = null
        var activeTitle = ""
        var activePerformer = ""
        var activeStartMs = 0L

        val tracks = mutableListOf<CueTrack>()

        fun flushTrack() {
            val trackNum = activeTrackNum ?: return
            tracks += CueTrack(
                trackNumber = trackNum,
                title = activeTitle.ifBlank { "Track $trackNum" },
                performer = activePerformer.ifBlank { albumPerformer },
                fileName = currentFile,
                startTimeMs = activeStartMs,
            )
            activeTrackNum = null
            activeTitle = ""
            activePerformer = ""
            activeStartMs = 0L
        }

        cueContent.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { line ->
                val upper = line.uppercase()
                when {
                    upper.startsWith("REM GENRE ") -> {
                        genre = unquote(line.substring(10))
                    }

                    upper.startsWith("REM DATE ") -> {
                        year = unquote(line.substring(9)).take(4).toIntOrNull() ?: year
                    }

                    upper.startsWith("FILE ") -> {
                        flushTrack()
                        currentFile = extractFileToken(line.substring(5))
                    }

                    upper.startsWith("TRACK ") -> {
                        flushTrack()
                        val numToken = line.substring(6).trim().substringBefore(' ').toIntOrNull()
                        if (numToken != null) {
                            activeTrackNum = numToken
                        }
                    }

                    upper.startsWith("TITLE ") -> {
                        val value = unquote(line.substring(6))
                        if (activeTrackNum == null) {
                            albumTitle = value
                        } else {
                            activeTitle = value
                        }
                    }

                    upper.startsWith("PERFORMER ") -> {
                        val value = unquote(line.substring(10))
                        if (activeTrackNum == null) {
                            albumPerformer = value
                        } else {
                            activePerformer = value
                        }
                    }

                    upper.startsWith("INDEX 01 ") -> {
                        activeStartMs = parseCueTimestampMs(line.substring(9).trim())
                    }
                }
            }

        flushTrack()

        return CueSheet(
            albumTitle = albumTitle,
            performer = albumPerformer,
            year = year,
            genre = genre,
            tracks = tracks.toImmutableList(),
        )
    }

    public fun expandTrackWithCue(
        baseTrack: AudioTrack,
        cueSheet: CueSheet,
    ): List<AudioTrack> {
        if (cueSheet.tracks.isEmpty()) return listOf(baseTrack)
        return cueSheet.tracks.mapIndexed { index, cue ->
            val nextStart = cueSheet.tracks.getOrNull(index + 1)?.startTimeMs ?: baseTrack.durationMs
            val cueEnd = if (nextStart > cue.startTimeMs) nextStart else baseTrack.durationMs
            val segDuration = (cueEnd - cue.startTimeMs).coerceAtLeast(1L)
            baseTrack.copy(
                id = "${baseTrack.id}_cue_${cue.trackNumber}",
                title = cue.title,
                artist = cue.performer.ifBlank { baseTrack.artist },
                album = cueSheet.albumTitle.ifBlank { baseTrack.album },
                albumArtist = cueSheet.performer.ifBlank { baseTrack.albumArtist },
                year = cueSheet.year.takeIf { it > 0 } ?: baseTrack.year,
                genre = cueSheet.genre.ifBlank { baseTrack.genre },
                trackNumber = cue.trackNumber,
                durationMs = segDuration,
                cueStartMs = cue.startTimeMs,
                cueEndMs = cueEnd,
            )
        }
    }

    public fun parseCueTimestampMs(timestamp: String): Long {
        val parts = timestamp.split(':')
        if (parts.size != 3) return 0L
        val minutes = parts[0].toLongOrNull() ?: return 0L
        val seconds = parts[1].toLongOrNull() ?: return 0L
        val frames = parts[2].toLongOrNull() ?: return 0L
        // 75 frames per second in Red Book CD-DA CUE format
        return (minutes * 60_000L) + (seconds * 1_000L) + ((frames * 1_000L) / 75L)
    }

    private fun extractFileToken(rest: String): String {
        val trimmed = rest.trim()
        return if (trimmed.startsWith('"')) {
            trimmed.drop(1).substringBefore('"')
        } else {
            trimmed.substringBefore(' ')
        }
    }

    private fun unquote(value: String): String =
        value.trim().removeSurrounding("\"").trim()
}
