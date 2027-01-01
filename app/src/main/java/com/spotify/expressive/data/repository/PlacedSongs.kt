package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.SongSet

/** Songs, die schon in einer Playlist stecken, wiedererkannt an derselben URI oder demselben [recordingKey]. */
class PlacedSongs(private val uris: Set<String>, private val recordings: Set<String>) : SongSet {

    override fun contains(track: Track): Boolean =
        track.uri in uris || track.recordingKey()?.let { it in recordings } == true
}
