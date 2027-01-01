package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.Page
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PlaylistOrderPlan
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.UserProfile
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistTrackChangeEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList

/** Playlists im Arbeitsspeicher; alles andere, was ein Test versehentlich aufruft, schlägt sofort fehl. */
internal class FakeLibraryRepository : LibraryRepository by unsupported() {

    var playlists = listOf<Playlist>()
    val contents = HashMap<String, List<Track>>()
    val likedIds = HashSet<String>()

    /** IDs in der Reihenfolge, in der ihre Seiten angefragt wurden. */
    val loads = CopyOnWriteArrayList<String>()
    var beforeLoad: suspend (playlistId: String) -> Unit = {}

    /** Spotify antwortet nicht: Die erste Seite der Playlist-Liste ist nur der alte Stand, weitere scheitern. */
    var listError: Throwable? = null
    var isLikedStateUnknown = false

    var onSaveOrder: suspend (plan: PlaylistOrderPlan, onStep: (Int, Int) -> Unit) -> Result<Unit> = { _, _ -> Result.success(Unit) }

    override val playlistTrackEvents = MutableSharedFlow<PlaylistTrackChangeEvent>()
    override val playlistChanges = MutableSharedFlow<Pair<String, String>>()

    override suspend fun currentUser(): Result<UserProfile> = Result.success(
        UserProfile(id = "me", displayName = "Ich", imageUrl = null, product = null, country = null),
    )

    override suspend fun isLikedOrUnknown(trackId: String): Boolean? = if (isLikedStateUnknown) null else trackId in likedIds

    override suspend fun playlists(offset: Int, limit: Int): Result<Page<Playlist>> {
        val error = listError ?: return Result.success(page(playlists, offset, limit))
        return if (offset == 0) Result.success(page(playlists, 0, limit).copy(fallbackReason = error)) else Result.failure(error)
    }

    override suspend fun playlistTracks(id: String, offset: Int, limit: Int, forceRefresh: Boolean): Result<Page<Track>> {
        loads += id
        return runCatching {
            beforeLoad(id)
            page(contents[id].orEmpty(), offset, limit)
        }
    }

    override suspend fun savePlaylistOrder(plan: PlaylistOrderPlan, onStep: (done: Int, total: Int) -> Unit) = onSaveOrder(plan, onStep)

    private fun <T> page(all: List<T>, offset: Int, limit: Int): Page<T> {
        val items = all.drop(offset).take(limit)
        return Page(items = items, total = all.size, nextOffset = (offset + items.size).takeIf { it < all.size })
    }
}

private fun unsupported(): LibraryRepository = Proxy.newProxyInstance(
    LibraryRepository::class.java.classLoader,
    arrayOf(LibraryRepository::class.java),
) { _, method, _ -> error("${method.name} wird in diesem Test nicht gebraucht") } as LibraryRepository
