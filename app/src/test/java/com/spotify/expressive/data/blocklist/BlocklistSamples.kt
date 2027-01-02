package com.spotify.expressive.data.blocklist

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.spotify.expressive.domain.model.BlockedEntry
import com.spotify.expressive.domain.model.BlockedKind
import com.spotify.expressive.domain.model.Blocklist
import com.spotify.expressive.domain.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.IOException

internal fun song(id: String, name: String = "Song $id", artist: String = "Band $id", artistId: String? = "id-$artist") = Track(
    id = id,
    uri = "spotify:track:$id",
    name = name,
    artists = listOf(artist),
    albumName = "Album",
    albumUri = null,
    imageUrl = null,
    durationMs = 200_000L,
    artistIds = listOfNotNull(artistId),
)

internal fun blockedSongs(vararg ids: String, untilMs: Long? = null) =
    ids.map { checkNotNull(song(it).toBlockedEntry(nowMs = 0L, untilMs = untilMs)) }

internal fun blockedArtist(name: String, id: String = "id-$name") = BlockedEntry(kind = BlockedKind.ARTIST, id = id, name = name)

internal fun blocklistOf(vararg entries: BlockedEntry) = Blocklist(entries.toList())

/** Einstellungen im Arbeitsspeicher. */
internal class MemoryPreferences : DataStore<Preferences> {
    override val data = MutableStateFlow(emptyPreferences())
    var isFull = false

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        if (isFull) throw IOException("Speicher voll")
        return transform(data.value).also { data.value = it }
    }
}
