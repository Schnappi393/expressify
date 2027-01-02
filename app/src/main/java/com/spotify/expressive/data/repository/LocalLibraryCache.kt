package com.spotify.expressive.data.repository

import android.content.Context
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.UserProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class CachedPlaylistEntry(
    val id: String,
    val uri: String,
    val name: String,
    val description: String? = null,
    val imageUrl: String? = null,
    val ownerName: String? = null,
    val trackCount: Int = 0,
    val ownerId: String? = null,
    val collaborative: Boolean = false,
    val isPublic: Boolean? = null,
    val snapshotId: String? = null,
)

@Serializable
data class CachedTrackEntry(
    val id: String,
    val uri: String,
    val name: String,
    val artists: List<String> = emptyList(),
    val albumName: String = "",
    val albumUri: String? = null,
    val imageUrl: String? = null,
    val durationMs: Long = 0L,
    val explicit: Boolean = false,
    val addedAt: String? = null,
    val popularity: Int? = null,
    val releaseYear: String? = null,
    val artistIds: List<String> = emptyList(),
)

@Serializable
data class CachedPodcastShowEntry(
    val id: String,
    val uri: String,
    val name: String,
    val publisher: String = "",
    val description: String? = null,
    val imageUrl: String? = null,
    val totalEpisodes: Int = 0,
)

@Serializable
data class CachedAlbumEntry(
    val id: String,
    val uri: String,
    val name: String,
    val artists: List<String> = emptyList(),
    val imageUrl: String? = null,
    val releaseYear: String? = null,
    val totalTracks: Int = 0,
    val albumType: String = "album",
    val releaseDate: String? = null,
)

@Serializable
data class CachedSavedAlbums(
    val albums: List<CachedAlbumEntry> = emptyList(),
    val total: Int? = null,
)

@Serializable
data class CachedUserProfileEntry(
    val id: String,
    val displayName: String,
    val imageUrl: String? = null,
    val product: String? = null,
    val country: String? = null,
)

/**
 * Typsicherer, reiner Kotlin-JSON-Codec für den lokalen Bibliotheks-Cache.
 * Ersetzt die frühere fehleranfällige Trennzeichen-Serialisierung (`|||` / `###` / `;;`),
 * sodass Sonderzeichen, Zeilenumbrüche, Emojis und Anführungszeichen in Namen oder
 * Beschreibungen verlustfrei gespeichert und geladen werden können.
 */
object LocalLibraryCacheCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun encodePlaylists(playlists: List<Playlist>, limit: Int = MAX_CACHED_PLAYLISTS): String {
        val entries = playlists.take(limit).map { p ->
            CachedPlaylistEntry(
                id = p.id,
                uri = p.uri,
                name = p.name,
                description = p.description.sanitizePlaylistDescription().ifEmpty { null },
                imageUrl = p.imageUrl,
                ownerName = p.ownerName,
                trackCount = p.trackCount,
                ownerId = p.ownerId,
                collaborative = p.collaborative,
                isPublic = p.isPublic,
                snapshotId = p.snapshotId,
            )
        }
        return json.encodeToString(entries)
    }

    fun decodePlaylists(raw: String?): List<Playlist> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<CachedPlaylistEntry>>(raw).map { e ->
                Playlist(
                    id = e.id,
                    uri = e.uri,
                    name = e.name,
                    description = e.description.sanitizePlaylistDescription().ifEmpty { null },
                    imageUrl = e.imageUrl?.takeIf { it.isNotBlank() },
                    ownerName = e.ownerName?.takeIf { it.isNotBlank() },
                    trackCount = e.trackCount,
                    ownerId = e.ownerId?.takeIf { it.isNotBlank() },
                    collaborative = e.collaborative,
                    isPublic = e.isPublic,
                    snapshotId = e.snapshotId?.takeIf { it.isNotBlank() },
                )
            }
        }.getOrDefault(emptyList())
    }

    fun encodeTracks(tracks: List<Track>): String {
        val entries = tracks.take(MAX_CACHED_TRACKS).map { t ->
            CachedTrackEntry(
                id = t.id,
                uri = t.uri,
                name = t.name,
                artists = t.artists,
                albumName = t.albumName,
                albumUri = t.albumUri,
                imageUrl = t.imageUrl,
                durationMs = t.durationMs,
                explicit = t.explicit,
                addedAt = t.addedAt,
                popularity = t.popularity,
                releaseYear = t.releaseYear,
                artistIds = t.artistIds,
            )
        }
        return json.encodeToString(entries)
    }

    fun decodeTracks(raw: String?): List<Track> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<CachedTrackEntry>>(raw).map { e ->
                Track(
                    id = e.id,
                    uri = e.uri,
                    name = e.name,
                    artists = e.artists,
                    albumName = e.albumName,
                    albumUri = e.albumUri?.takeIf { it.isNotBlank() },
                    imageUrl = e.imageUrl?.takeIf { it.isNotBlank() },
                    durationMs = e.durationMs,
                    explicit = e.explicit,
                    addedAt = e.addedAt?.takeIf { it.isNotBlank() },
                    popularity = e.popularity,
                    releaseYear = e.releaseYear?.takeIf { it.isNotBlank() },
                    artistIds = e.artistIds,
                )
            }
        }.getOrDefault(emptyList())
    }

    fun encodeShows(shows: List<PodcastShow>): String {
        val entries = shows.take(MAX_CACHED_SHOWS).map { s ->
            CachedPodcastShowEntry(
                id = s.id,
                uri = s.uri,
                name = s.name,
                publisher = s.publisher,
                description = s.description?.takeIf { it.isNotBlank() },
                imageUrl = s.imageUrl,
                totalEpisodes = s.totalEpisodes,
            )
        }
        return json.encodeToString(entries)
    }

    fun decodeShows(raw: String?): List<PodcastShow> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<CachedPodcastShowEntry>>(raw).map { e ->
                PodcastShow(
                    id = e.id,
                    uri = e.uri,
                    name = e.name,
                    publisher = e.publisher,
                    description = e.description?.takeIf { it.isNotBlank() },
                    htmlDescription = null,
                    imageUrl = e.imageUrl?.takeIf { it.isNotBlank() },
                    totalEpisodes = e.totalEpisodes,
                    isFollowed = true,
                )
            }
        }.getOrDefault(emptyList())
    }

    /** Anders als die übrigen Bereiche vollständig: Nur dann reicht beim Abgleich meist eine Seite. */
    internal fun encodeAlbums(list: SavedAlbumList): String = json.encodeToString(
        CachedSavedAlbums(
            albums = list.albums.map { a ->
                CachedAlbumEntry(
                    id = a.id,
                    uri = a.uri,
                    name = a.name,
                    artists = a.artists,
                    imageUrl = a.imageUrl,
                    releaseYear = a.releaseYear,
                    totalTracks = a.totalTracks,
                    albumType = a.albumType,
                    releaseDate = a.releaseDate,
                )
            },
            total = list.total,
        ),
    )

    internal fun decodeAlbums(raw: String?): SavedAlbumList {
        if (raw.isNullOrBlank()) return SavedAlbumList()
        return runCatching {
            val cached = json.decodeFromString<CachedSavedAlbums>(raw)
            SavedAlbumList(
                albums = cached.albums.map { e ->
                    Album(
                        id = e.id,
                        uri = e.uri,
                        name = e.name,
                        artists = e.artists,
                        imageUrl = e.imageUrl,
                        releaseYear = e.releaseYear,
                        totalTracks = e.totalTracks,
                        albumType = e.albumType,
                        releaseDate = e.releaseDate,
                    )
                },
                total = cached.total,
            )
        }.getOrDefault(SavedAlbumList())
    }

    fun encodeUser(user: UserProfile): String =
        json.encodeToString(
            CachedUserProfileEntry(
                id = user.id,
                displayName = user.displayName,
                imageUrl = user.imageUrl,
                product = user.product,
                country = user.country,
            ),
        )

    fun decodeUser(raw: String?): UserProfile? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val e = json.decodeFromString<CachedUserProfileEntry>(raw)
            if (e.id.isBlank() || e.displayName.isBlank()) return@runCatching null
            UserProfile(
                id = e.id,
                displayName = e.displayName,
                imageUrl = e.imageUrl?.takeIf { it.isNotBlank() },
                product = e.product?.takeIf { it.isNotBlank() },
                country = e.country?.takeIf { it.isNotBlank() },
            )
        }.getOrNull()
    }

    private const val MAX_CACHED_PLAYLISTS = 50
    private const val MAX_CACHED_SHOWS = 50
    private const val MAX_CACHED_TRACKS = 50
}

/**
 * Persistenter JSON-basierter Disk-Cache für Playlists, Tracks, Podcast-Shows und Nutzerprofil.
 * Ignoriert bewusst den alten Trennzeichen-Cache (`spotify_repo_cache`) und bereinigt ihn
 * beim ersten Schreiben in `spotify_repo_cache_v2`.
 */
class LocalLibraryCache(context: Context) {
    private val appContext = context.applicationContext
    private val prefs by lazy {
        appContext.getSharedPreferences(PREFS_NAME_V2, Context.MODE_PRIVATE)
    }

    /** Eigene Datei, weil die Liste lang werden kann: So bremst sie den App-Start nicht, der die übrigen Bereiche liest. */
    private val albumPrefs by lazy {
        appContext.getSharedPreferences(ALBUM_PREFS_NAME, Context.MODE_PRIVATE)
    }

    /** Auch eine eigene Datei: Hier stehen alle bekannten Playlists, nicht nur die erste Seite. */
    private val knownPlaylistPrefs by lazy {
        appContext.getSharedPreferences(KNOWN_PLAYLIST_PREFS_NAME, Context.MODE_PRIVATE)
    }

    @Volatile
    private var legacyCleared = false

    private fun clearLegacyPrefsOnce() {
        if (legacyCleared) return
        legacyCleared = true
        runCatching {
            val legacy = appContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
            if (legacy.all.isNotEmpty()) {
                legacy.edit().clear().apply()
            }
        }
    }

    fun savePlaylists(playlists: List<Playlist>) {
        runCatching {
            clearLegacyPrefsOnce()
            prefs.edit().putString(KEY_PLAYLISTS, LocalLibraryCacheCodec.encodePlaylists(playlists)).apply()
        }
    }

    fun loadPlaylists(): List<Playlist> =
        LocalLibraryCacheCodec.decodePlaylists(prefs.getString(KEY_PLAYLISTS, null))

    fun saveKnownPlaylists(playlists: List<Playlist>) {
        runCatching {
            val json = LocalLibraryCacheCodec.encodePlaylists(playlists, limit = playlists.size)
            knownPlaylistPrefs.edit().putString(KEY_KNOWN_PLAYLISTS, json).apply()
        }
    }

    fun loadKnownPlaylists(): List<Playlist> =
        LocalLibraryCacheCodec.decodePlaylists(knownPlaylistPrefs.getString(KEY_KNOWN_PLAYLISTS, null))

    fun saveShows(shows: List<PodcastShow>) {
        runCatching {
            clearLegacyPrefsOnce()
            prefs.edit().putString(KEY_SHOWS, LocalLibraryCacheCodec.encodeShows(shows)).apply()
        }
    }

    fun loadShows(): List<PodcastShow> =
        LocalLibraryCacheCodec.decodeShows(prefs.getString(KEY_SHOWS, null))

    internal fun saveAlbums(list: SavedAlbumList) {
        runCatching {
            albumPrefs.edit().putString(KEY_ALBUMS, LocalLibraryCacheCodec.encodeAlbums(list)).apply()
        }
    }

    internal fun loadAlbums(): SavedAlbumList =
        LocalLibraryCacheCodec.decodeAlbums(albumPrefs.getString(KEY_ALBUMS, null))

    fun saveTracks(key: String, tracks: List<Track>) {
        runCatching {
            clearLegacyPrefsOnce()
            prefs.edit().putString(key, LocalLibraryCacheCodec.encodeTracks(tracks)).apply()
        }
    }

    fun loadTracks(key: String): List<Track> =
        LocalLibraryCacheCodec.decodeTracks(prefs.getString(key, null))

    fun saveUser(user: UserProfile) {
        runCatching {
            clearLegacyPrefsOnce()
            prefs.edit().putString(KEY_USER, LocalLibraryCacheCodec.encodeUser(user)).apply()
        }
    }

    fun loadUser(): UserProfile? =
        LocalLibraryCacheCodec.decodeUser(prefs.getString(KEY_USER, null))

    fun clearAll() {
        runCatching {
            prefs.edit().clear().apply()
            albumPrefs.edit().clear().apply()
            knownPlaylistPrefs.edit().clear().apply()
            clearLegacyPrefsOnce()
        }
    }

    private companion object {
        const val PREFS_NAME_V2 = "spotify_repo_cache_v2"
        const val LEGACY_PREFS_NAME = "spotify_repo_cache"
        const val KEY_PLAYLISTS = "cached_playlists_json"
        const val KEY_SHOWS = "cached_shows_json"
        const val KEY_USER = "cached_user_json"
        const val ALBUM_PREFS_NAME = "spotify_saved_albums_cache"
        const val KEY_ALBUMS = "saved_albums_json"
        const val KNOWN_PLAYLIST_PREFS_NAME = "spotify_known_playlists_cache"
        const val KEY_KNOWN_PLAYLISTS = "known_playlists_json"
    }
}
