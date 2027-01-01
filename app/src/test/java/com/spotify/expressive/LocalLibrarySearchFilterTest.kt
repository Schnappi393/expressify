package com.spotify.expressive

import com.spotify.expressive.data.search.filterLibraryLocally
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.ProfileType
import com.spotify.expressive.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalLibrarySearchFilterTest {

    @Test
    fun filtersAcrossAllLibraryCategoriesAndDerivesAlbums() {
        val tracks = listOf(
            Track(
                id = "t1",
                uri = "spotify:track:t1",
                name = "Neon Nights",
                artists = listOf("Synth Hero"),
                albumName = "Night Drive LP",
                albumUri = "spotify:album:a1",
                imageUrl = null,
                durationMs = 210_000L,
                releaseYear = "2024",
            ),
        )
        val playlists = listOf(
            Playlist("p1", "spotify:playlist:p1", "Night Coding", null, null, "Alex", 20),
        )
        val artists = listOf(
            FollowedProfile("ar1", "spotify:artist:ar1", "Nightwish", "Metal", null, ProfileType.ARTIST),
        )
        val shows = listOf(
            PodcastShow("s1", "spotify:show:s1", "Night Talk", "Host", null, null, null),
        )
        val episodes = listOf(
            PodcastEpisode("e1", "spotify:episode:e1", "Late Night Q&A", null, null, 900_000L, null, null),
        )

        val result = filterLibraryLocally("night", tracks, playlists, artists, shows, episodes)
        assertEquals(1, result.tracks.size)
        assertEquals(1, result.albums.size)
        assertEquals(1, result.playlists.size)
        assertEquals(1, result.artists.size)
        assertEquals(1, result.shows.size)
        assertEquals(1, result.episodes.size)
    }

    @Test
    fun savedAlbumsComeFirstAndOnlyOnce() {
        fun album(id: String, name: String) =
            Album(id, "spotify:album:$id", name, listOf("Synth Hero"), null, "2024", 10)

        fun liked(albumId: String, albumName: String) = Track(
            id = "t_$albumId",
            uri = "spotify:track:t_$albumId",
            name = "Song",
            artists = listOf("Synth Hero"),
            albumName = albumName,
            albumUri = "spotify:album:$albumId",
            imageUrl = null,
            durationMs = 210_000L,
        )

        val result = filterLibraryLocally(
            query = "night",
            likedTracks = listOf(liked("a1", "Night Drive LP"), liked("a4", "Late Night")),
            playlists = emptyList(),
            followedProfiles = emptyList(),
            savedShows = emptyList(),
            savedEpisodes = emptyList(),
            savedAlbums = listOf(album("a2", "Nightfall"), album("a1", "Night Drive LP"), album("a3", "Morgenrot")),
        )
        assertEquals(listOf("a2", "a1", "a4"), result.albums.map { it.id })
    }
}
