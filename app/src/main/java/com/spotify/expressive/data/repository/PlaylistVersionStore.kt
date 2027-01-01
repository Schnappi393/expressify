package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.LoadedPlaylist
import com.spotify.expressive.domain.model.PlaylistVersion
import com.spotify.expressive.domain.model.Track
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

internal const val MAX_PLAYLIST_VERSIONS = 20

/** Inhalt einer Datei: jeder Song einmal, dazu je Stand nur die Reihenfolge. Der älteste Stand zuerst. */
@Serializable
internal data class StoredPlaylistVersions(
    val tracks: List<StoredVersionTrack> = emptyList(),
    val versions: List<StoredVersion> = emptyList(),
)

@Serializable
internal data class StoredVersionTrack(
    val uri: String,
    val name: String = "",
    val artists: List<String> = emptyList(),
    val album: String = "",
    val image: String? = null,
    val durationMs: Long = 0L,
)

@Serializable
internal data class StoredVersion(
    val id: Long,
    val savedAt: Long,
    val name: String = "",
    val snapshotId: String? = null,
    /** Positionen in [StoredPlaylistVersions.tracks]. */
    val order: List<Int> = emptyList(),
)

private fun StoredPlaylistVersions.urisOf(version: StoredVersion): List<String> = version.order.map { tracks[it].uri }

/** Hängt den geladenen Inhalt als neuesten Stand an; `null`, wenn es nichts Neues zu merken gibt. */
internal fun StoredPlaylistVersions.withVersion(loaded: LoadedPlaylist, savedAt: Long): StoredPlaylistVersions? {
    val uris = loaded.tracks.map { it.uri }
    val snapshotId = loaded.playlist.snapshotId?.takeIf { it.isNotBlank() }
    val latest = versions.lastOrNull()
    if (latest != null && urisOf(latest) == uris) return null
    // Spotify vergibt jede Kennung nur einmal: Kommt ein älterer Stand unter seiner alten Kennung, ist die Antwort verspätet
    if (snapshotId != null && versions.any { it.snapshotId == snapshotId && urisOf(it) == uris }) return null

    val kept = versions.takeLast(MAX_PLAYLIST_VERSIONS - 1)
    val details = HashMap<String, StoredVersionTrack>()
    tracks.forEach { details[it.uri] = it }
    loaded.tracks.forEach { details[it.uri] = it.toStored() }

    val positions = LinkedHashMap<String, Int>()
    fun orderOf(songs: List<String>): List<Int> = songs.map { uri -> positions.getOrPut(uri) { positions.size } }
    val updated = kept.map { it.copy(order = orderOf(urisOf(it))) } + StoredVersion(
        id = (latest?.id ?: 0L) + 1L,
        savedAt = savedAt,
        name = loaded.playlist.name,
        snapshotId = snapshotId,
        order = orderOf(uris),
    )
    return StoredPlaylistVersions(tracks = positions.keys.map(details::getValue), versions = updated)
}

/** Der neueste Stand zuerst. */
internal fun StoredPlaylistVersions.toDomain(): List<PlaylistVersion> {
    val songs = tracks.map { it.toTrack() }
    return versions.asReversed().map { version ->
        PlaylistVersion(
            id = version.id,
            savedAt = version.savedAt,
            name = version.name,
            snapshotId = version.snapshotId,
            tracks = version.order.map(songs::get),
        )
    }
}

private fun Track.toStored() = StoredVersionTrack(
    uri = uri,
    name = name,
    artists = artists,
    album = albumName,
    image = imageUrl,
    durationMs = durationMs,
)

private fun StoredVersionTrack.toTrack() = Track(
    id = uri.substringAfterLast(':'),
    uri = uri,
    name = name,
    artists = artists,
    albumName = album,
    albumUri = null,
    imageUrl = image,
    durationMs = durationMs,
)

/**
 * Eine Datei je Playlist. Eine kaputte Datei gilt als leer und führt nie zu einem Absturz. Zugriffe reiht der
 * Besitzer hintereinander ein; sie lesen und schreiben Dateien und gehören nicht auf den Main-Thread.
 */
internal class PlaylistVersionStore(
    private val directory: File,
    private val json: Json,
    private val maxPlaylists: Int = MAX_PLAYLISTS,
    private val maxBytes: Long = MAX_BYTES,
) {
    private val accountFile = File(directory, "account")
    private var openAccount: String? = null

    /** Die Stände gehören zu einem Konto. Meldet sich ein anderes an, beginnt der Speicher leer. */
    fun openFor(accountId: String) {
        if (openAccount == accountId) return
        val owner = if (accountFile.isFile) accountFile.readText() else null
        if (owner != accountId) {
            clear()
            directory.mkdirs()
            accountFile.writeText(accountId)
        }
        openAccount = accountId
    }

    /** `null` ohne Datei oder bei kaputtem Inhalt. Wirft, wenn sie sich nur gerade nicht lesen lässt, damit niemand sie ersetzt. */
    fun read(playlistId: String): StoredPlaylistVersions? {
        val text = fileFor(playlistId)?.takeIf { it.isFile }?.readText() ?: return null
        val stored = try {
            json.decodeFromString<StoredPlaylistVersions>(text)
        } catch (_: IllegalArgumentException) {
            return null
        }
        val readable = stored.versions.filter { version -> version.order.all { it in stored.tracks.indices } }
        return if (readable.size == stored.versions.size) stored else stored.copy(versions = readable)
    }

    /** Ersetzt die Datei erst, wenn die neue vollständig geschrieben ist. Wirft, wenn das nicht gelingt. */
    fun write(playlistId: String, versions: StoredPlaylistVersions) {
        val file = fileFor(playlistId) ?: return
        val draft = File(directory, "${file.name}.$DRAFT_TYPE")
        runCatching {
            directory.mkdirs()
            draft.outputStream().use { output ->
                output.write(json.encodeToString(versions).toByteArray())
                output.fd.sync()
            }
            if (!draft.renameTo(file)) throw IOException("${draft.name} ließ sich nicht umbenennen")
        }.onFailure { draft.delete() }.getOrThrow()
        runCatching { tidyUp(justWritten = file) }
    }

    /** Hält die Playlist unter den zuletzt benutzten, auch wenn sich an ihr nichts geändert hat. */
    fun markUsed(playlistId: String, now: Long) {
        fileFor(playlistId)?.setLastModified(now)
    }

    fun clear() {
        openAccount = null
        directory.deleteRecursively()
    }

    /** Entfernt liegen gebliebene Entwürfe und begrenzt den Platz auf die zuletzt benutzten Playlists. */
    private fun tidyUp(justWritten: File) {
        val files = directory.listFiles().orEmpty()
        files.filter { it.extension == DRAFT_TYPE }.forEach(File::delete)
        var bytes = justWritten.length()
        files.filter { it.extension == FILE_TYPE && it != justWritten }
            .map { it to it.lastModified() }
            .sortedByDescending { (_, lastUsed) -> lastUsed }
            .forEachIndexed { index, (file, _) ->
                bytes += file.length()
                if (index + 1 >= maxPlaylists || bytes > maxBytes) file.delete()
            }
    }

    private fun fileFor(playlistId: String): File? =
        playlistId.takeIf { SAFE_ID.matches(it) }?.let { File(directory, "$it.$FILE_TYPE") }

    private companion object {
        const val FILE_TYPE = "json"
        const val DRAFT_TYPE = "tmp"
        const val MAX_PLAYLISTS = 100

        /** Bleibt weit unter den 25 MB, die Android je App sichert; sonst fiele auch die Sicherung der übrigen Daten aus. */
        const val MAX_BYTES = 10L * 1024 * 1024
        val SAFE_ID = Regex("[A-Za-z0-9_-]{1,64}")
    }
}
