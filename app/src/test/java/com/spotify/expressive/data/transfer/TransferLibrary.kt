package com.spotify.expressive.data.transfer

import com.spotify.expressive.domain.model.Page
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
import java.lang.reflect.Proxy

internal fun song(number: Int, name: String = "Song $number", artist: String = "Band") = Track(
    id = number.toString().padStart(22, '0'),
    uri = "spotify:track:" + number.toString().padStart(22, '0'),
    name = name,
    artists = listOf(artist),
    albumName = "Album",
    albumUri = null,
    imageUrl = null,
    durationMs = 200_000L,
)

internal fun httpError(code: Int) = HttpException(Response.error<Unit>(code, "".toResponseBody(null)))

/** Spotify im Arbeitsspeicher. Alles, was Import und Export nicht brauchen, schlägt sofort fehl. */
internal class TransferLibrary : LibraryRepository by unsupported() {
    val contents = HashMap<String, MutableList<Track>>()
    val liked = ArrayList<Track>()

    /** Lokale Dateien am Ende jeder Playlist: Spotify zählt sie mit, liefert aber keinen Song dazu. */
    var localFileCount = 0
    val queries = ArrayList<String>()
    val batches = ArrayList<List<Track>>()
    val createdNames = ArrayList<String>()
    val pageLoads = ArrayList<Int>()

    var onSearch: suspend (query: String) -> Result<List<Track>> = { Result.success(emptyList()) }

    /** Liefert den Fehler, mit dem dieses Bündel abgelehnt wird; `null` fügt es hinzu. */
    var onAdd: suspend (songs: List<Track>) -> Throwable? = { null }
    var createError: Throwable? = null
    var onPage: suspend (offset: Int) -> Throwable? = { null }

    override suspend fun searchTracks(query: String, limit: Int): Result<List<Track>> {
        queries += query
        return onSearch(query)
    }

    override suspend fun createPlaylist(name: String, description: String, isPublic: Boolean): Result<Playlist> {
        check(!isPublic)
        createError?.let { return Result.failure(it) }
        createdNames += name
        val id = "neu${createdNames.size}"
        contents[id] = ArrayList()
        return Result.success(Playlist(id, "spotify:playlist:$id", name, null, null, null, 0))
    }

    override suspend fun addTracksToPlaylistBatch(playlistId: String, tracks: List<Track>): Result<Unit> {
        batches += tracks
        onAdd(tracks)?.let { return Result.failure(it) }
        contents.getValue(playlistId) += tracks
        return Result.success(Unit)
    }

    override suspend fun playlistTracks(id: String, offset: Int, limit: Int, forceRefresh: Boolean): Result<Page<Track>> =
        page(contents.getValue(id), localFileCount, offset, limit)

    override suspend fun likedTracks(offset: Int, limit: Int): Result<Page<Track>> = page(liked, 0, offset, limit)

    private suspend fun page(songs: List<Track>, missing: Int, offset: Int, limit: Int): Result<Page<Track>> {
        pageLoads += offset
        onPage(offset)?.let { return Result.failure(it) }
        val total = songs.size + missing
        val end = minOf(offset + limit, total)
        return Result.success(
            Page(
                items = songs.drop(offset).take(limit),
                total = total,
                nextOffset = end.takeIf { it < total },
                rawPageSize = end - offset,
            ),
        )
    }
}

private fun unsupported(): LibraryRepository = Proxy.newProxyInstance(
    LibraryRepository::class.java.classLoader,
    arrayOf(LibraryRepository::class.java),
) { _, method, _ -> error("${method.name} wird in diesem Test nicht gebraucht") } as LibraryRepository
