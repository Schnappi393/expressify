package com.spotify.expressive

import com.spotify.expressive.data.repository.LocalLibraryCacheCodec
import com.spotify.expressive.data.repository.SavedAlbumList
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLibraryCacheCodecTest {

    @Test
    fun playlistsRoundTripPreservesDelimiterCharactersAndSanitizesNullDescription() {
        val input = listOf(
            Playlist(
                id = "p1",
                uri = "spotify:playlist:p1",
                name = "Mix ### with ||| pipes \"quotes\"\nline2 🎧",
                description = "Desc ### ||| ;; &amp; more",
                imageUrl = "https://i.scdn.co/image/abc",
                ownerName = "Alice ###",
                trackCount = 142,
                ownerId = "user_alice",
                collaborative = true,
                isPublic = false,
                snapshotId = "snap_1",
            ),
            Playlist(
                id = "p2",
                uri = "spotify:playlist:p2",
                name = "Empty Desc",
                description = "null",
                imageUrl = null,
                ownerName = "Bob",
                trackCount = 0,
            ),
        )

        val encoded = LocalLibraryCacheCodec.encodePlaylists(input)
        val decoded = LocalLibraryCacheCodec.decodePlaylists(encoded)

        assertEquals(2, decoded.size)
        assertEquals("Mix ### with ||| pipes \"quotes\"\nline2 🎧", decoded[0].name)
        assertEquals("Desc ### ||| ;; & more", decoded[0].description)
        assertEquals("Alice ###", decoded[0].ownerName)
        assertEquals(142, decoded[0].trackCount)
        assertEquals("user_alice", decoded[0].ownerId)
        assertTrue(decoded[0].collaborative)
        assertEquals(false, decoded[0].isPublic)
        assertEquals("snap_1", decoded[0].snapshotId)
        assertNull(decoded[1].description)
    }

    @Test
    fun tracksRoundTripPreservesArtistsAndSpecialChars() {
        val input = listOf(
            Track(
                id = "t1",
                uri = "spotify:track:t1",
                name = "Track ||| ### \"Live\"",
                artists = listOf("Artist;;One", "Artist ### Two"),
                albumName = "Album ||| One",
                albumUri = "spotify:album:a1",
                imageUrl = "https://i.scdn.co/image/xyz",
                durationMs = 213_456L,
                explicit = true,
                addedAt = "2026-12-01T12:00:00Z",
                popularity = 88,
            ),
        )

        val decoded = LocalLibraryCacheCodec.decodeTracks(LocalLibraryCacheCodec.encodeTracks(input))
        assertEquals(input, decoded)
    }

    @Test
    fun showsAndUserRoundTripAndCorruptInputSafe() {
        val shows = listOf(
            PodcastShow(
                id = "s1",
                uri = "spotify:show:s1",
                name = "Show ### |||",
                publisher = "Pub ||| Inc.",
                description = "Line1\nLine2 ###",
                htmlDescription = null,
                imageUrl = "https://i.scdn.co/image/show",
                totalEpisodes = 77,
                isFollowed = true,
            ),
        )
        assertEquals(shows, LocalLibraryCacheCodec.decodeShows(LocalLibraryCacheCodec.encodeShows(shows)))

        val user = UserProfile(
            id = "u_123",
            displayName = "Test User ###",
            imageUrl = "https://i.scdn.co/image/user",
            product = "premium",
            country = "DE",
        )
        assertEquals(user, LocalLibraryCacheCodec.decodeUser(LocalLibraryCacheCodec.encodeUser(user)))

        assertTrue(LocalLibraryCacheCodec.decodePlaylists("{broken json").isEmpty())
        assertTrue(LocalLibraryCacheCodec.decodeTracks("legacy|||delimited###data").isEmpty())
        assertTrue(LocalLibraryCacheCodec.decodeShows(null).isEmpty())
        assertNull(LocalLibraryCacheCodec.decodeUser("not-json"))
    }

    @Test
    fun savedAlbumsKeepOrderTotalAndSpecialCharacters() {
        val album = Album(
            id = "a1",
            uri = "spotify:album:a1",
            name = "Sólo ### \"Live\" 🎧",
            artists = listOf("Ällä", "東京ノイズ"),
            imageUrl = "https://i.scdn.co/image/a1",
            releaseYear = "2024",
            totalTracks = 12,
            albumType = "single",
            releaseDate = "2024-05-01",
        )
        val sparse = album.copy(id = "a2", imageUrl = null, releaseYear = null, releaseDate = null)
        val list = SavedAlbumList(listOf(album, sparse), total = 2)
        assertEquals(list, LocalLibraryCacheCodec.decodeAlbums(LocalLibraryCacheCodec.encodeAlbums(list)))
        assertEquals(SavedAlbumList(), LocalLibraryCacheCodec.decodeAlbums("{kaputt"))
        assertEquals(SavedAlbumList(), LocalLibraryCacheCodec.decodeAlbums(null))
    }
}
