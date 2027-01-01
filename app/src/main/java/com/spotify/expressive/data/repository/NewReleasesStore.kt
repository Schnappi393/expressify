package com.spotify.expressive.data.repository

import android.content.Context
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.FollowedArtistReleases
import com.spotify.expressive.domain.model.NewReleasesState
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

internal interface NewReleasesStore {
    fun load(): NewReleasesState
    fun save(state: NewReleasesState)
}

/** Ablage in der SharedPreferences-Datei `new_releases`. */
internal class PrefsNewReleasesStore(private val context: Context) : NewReleasesStore {

    // Erst beim ersten Zugriff, denn der liest die Datei und gehört nicht auf den Main-Thread
    private val prefs by lazy { context.getSharedPreferences("new_releases", Context.MODE_PRIVATE) }

    override fun load(): NewReleasesState = decodeNewReleases(prefs.getString(KEY_STATE, null))

    override fun save(state: NewReleasesState) {
        prefs.edit().putString(KEY_STATE, encodeNewReleases(state)).apply()
    }

    private companion object {
        const val KEY_STATE = "state"
    }
}

internal fun encodeNewReleases(state: NewReleasesState): String = json.encodeToString(
    StoredState(
        artists = state.artists.map { artist ->
            StoredArtist(
                id = artist.artistId,
                checkedAt = artist.checkedAt,
                releases = artist.releases.map {
                    StoredRelease(
                        id = it.id,
                        uri = it.uri,
                        name = it.name,
                        artists = it.artists,
                        imageUrl = it.imageUrl,
                        tracks = it.totalTracks,
                        type = it.albumType,
                        date = it.releaseDate,
                    )
                },
            )
        },
        artistsLoadedAt = state.artistsLoadedAt,
        pausedUntil = state.pausedUntil,
        notifySince = state.notifySince?.toEpochDay(),
        known = state.known.mapValues { (_, day) -> day.toEpochDay() },
    ),
)

internal fun decodeNewReleases(raw: String?): NewReleasesState {
    val stored = raw?.let { runCatching { json.decodeFromString<StoredState>(it) }.getOrNull() } ?: return NewReleasesState()
    return NewReleasesState(
        artists = stored.artists.map { artist ->
            FollowedArtistReleases(
                artistId = artist.id,
                checkedAt = artist.checkedAt,
                releases = artist.releases.map {
                    Album(
                        id = it.id,
                        uri = it.uri,
                        name = it.name,
                        artists = it.artists,
                        imageUrl = it.imageUrl,
                        releaseYear = it.date?.take(4),
                        totalTracks = it.tracks,
                        albumType = it.type,
                        releaseDate = it.date,
                    )
                },
            )
        },
        artistsLoadedAt = stored.artistsLoadedAt,
        pausedUntil = stored.pausedUntil,
        notifySince = stored.notifySince?.let(LocalDate::ofEpochDay),
        known = stored.known.mapValues { (_, day) -> LocalDate.ofEpochDay(day) },
    )
}

private val json = Json { ignoreUnknownKeys = true }

@Serializable
private data class StoredState(
    val artists: List<StoredArtist> = emptyList(),
    val artistsLoadedAt: Long = 0L,
    val pausedUntil: Long = 0L,
    val notifySince: Long? = null,
    val known: Map<String, Long> = emptyMap(),
)

@Serializable
private data class StoredArtist(
    val id: String,
    val checkedAt: Long = 0L,
    val releases: List<StoredRelease> = emptyList(),
)

@Serializable
private data class StoredRelease(
    val id: String,
    val uri: String,
    val name: String = "",
    val artists: List<String> = emptyList(),
    val imageUrl: String? = null,
    val tracks: Int = 0,
    val type: String = "album",
    val date: String? = null,
)
