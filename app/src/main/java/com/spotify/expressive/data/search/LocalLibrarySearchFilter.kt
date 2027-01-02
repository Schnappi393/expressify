package com.spotify.expressive.data.search

import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.SearchResults
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.search.SearchKind
import java.util.Locale

/** Reiter über den Treffern; [kind] ist die gezeigte Art, nur „Alle“ hat keine. */
enum class SearchFilterCategory(val kind: SearchKind?) {
    ALL(null),
    TRACKS(SearchKind.TRACKS),
    ARTISTS(SearchKind.ARTISTS),
    ALBUMS(SearchKind.ALBUMS),
    PLAYLISTS(SearchKind.PLAYLISTS),
    SHOWS(SearchKind.SHOWS),
    EPISODES(SearchKind.EPISODES),
}

/**
 * Durchsucht die geladene persönliche Bibliothek (Lieblingssongs, Playlists, Alben, Künstler, Shows & Folgen)
 * vollständig lokal ohne globalen Spotify-Katalog-Aufruf.
 */
fun filterLibraryLocally(
    query: String,
    likedTracks: List<Track>,
    playlists: List<Playlist>,
    followedProfiles: List<FollowedProfile>,
    savedShows: List<PodcastShow>,
    savedEpisodes: List<PodcastEpisode>,
    savedAlbums: List<Album> = emptyList(),
): SearchResults {
    val tokens = query
        .trim()
        .lowercase(Locale.ROOT)
        .split(WHITESPACE_REGEX)
        .filter { it.isNotBlank() }

    if (tokens.isEmpty()) return SearchResults()

    fun matches(vararg fields: String?): Boolean {
        val haystack = fields.filterNotNull().joinToString(" ").lowercase(Locale.ROOT)
        return tokens.all { haystack.contains(it) }
    }

    val matchedTracks = likedTracks.filter { t ->
        matches(t.name, t.artistLine, t.albumName)
    }

    val matchedArtists = followedProfiles.filter { p ->
        matches(p.name, p.subtitle, p.genres.joinToString(" "))
    }

    val matchedPlaylists = playlists.filter { pl ->
        matches(pl.name, pl.description, pl.ownerName)
    }

    val matchedShows = savedShows.filter { show ->
        matches(show.name, show.publisher, show.description)
    }

    val matchedEpisodes = savedEpisodes.filter { ep ->
        matches(ep.name, ep.showName, ep.description)
    }

    val matchedSavedAlbums = savedAlbums.filter { album ->
        matches(album.name, album.artistLine)
    }

    // Weitere Alben aus passenden Lieblingssongs ableiten (nur gültige Album-URIs)
    val matchedAlbums = matchedSavedAlbums + likedTracks
        .filter { track ->
            !track.albumUri.isNullOrBlank() &&
                track.albumName.isNotBlank() &&
                matches(track.albumName, track.artistLine)
        }
        .distinctBy { it.albumUri }
        .map { track ->
            val albumUri = track.albumUri.orEmpty()
            Album(
                id = albumUri.substringAfterLast(':'),
                uri = albumUri,
                name = track.albumName,
                artists = track.artists,
                imageUrl = track.imageUrl,
                releaseYear = track.releaseYear,
                totalTracks = 0,
            )
        }

    return SearchResults(
        tracks = matchedTracks,
        artists = matchedArtists,
        albums = matchedAlbums.distinctBy { it.id },
        playlists = matchedPlaylists,
        shows = matchedShows,
        episodes = matchedEpisodes,
    )
}

private val WHITESPACE_REGEX = Regex("\\s+")
