package com.spotify.expressive.domain.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class BlockedKind { SONG, ARTIST }

/** Ein Song oder Künstler, den der Nutzer nicht mehr hören möchte. */
@Immutable
@Serializable
data class BlockedEntry(
    val kind: BlockedKind,
    /** ID des Songs oder Künstlers bei Spotify. */
    val id: String,
    val name: String,
    /** Nur bei Songs; der Hauptkünstler zuerst. */
    val artists: List<String> = emptyList(),
    val imageUrl: String? = null,
    /** Erkennt denselben Song unter einer anderen ID, etwa als Single und auf dem Album. */
    val recording: String? = null,
    val blockedAtMs: Long = 0L,
    /** Ende der Sperre; `null` heißt für immer. */
    val untilMs: Long? = null,
) {
    val key: String get() = "$kind:$id"

    fun isActiveAt(nowMs: Long): Boolean = untilMs == null || untilMs > nowMs

    /** Verbleibende Tage, der angebrochene zählt mit; `null` bei einer Sperre für immer. */
    fun daysLeft(nowMs: Long): Int? = untilMs?.let { end ->
        ((end - nowMs + DAY_MS - 1) / DAY_MS).coerceAtLeast(1L).toInt()
    }

    companion object {
        const val DAY_MS = 86_400_000L
    }
}

/** Ein Song, soweit ihn die Sperrliste zum Vergleichen braucht. */
class BlockCandidate(
    /** `null` bei Podcast-Folgen, Werbung und lokalen Dateien: Sie lassen sich nicht sperren. */
    val songId: String?,
    /** Alle Beteiligten, der Hauptkünstler zuerst; die ID ist leer, wenn die Quelle nur den Namen nennt. */
    val artists: List<PlayerArtistRef>,
    findRecording: () -> String? = { null },
) {
    val recording: String? by lazy(LazyThreadSafetyMode.PUBLICATION, findRecording)

    fun isSameSongAs(other: BlockCandidate): Boolean =
        songId != null && (songId == other.songId || (recording != null && recording == other.recording))
}

enum class BlockMatch {
    NONE,

    /** Ein Künstler heißt wie ein gesperrter, seine ID ist aber unbekannt: Es könnte ein anderer sein. */
    UNSURE,
    BLOCKED,
}

@Immutable
data class Blocklist(
    /** Die neuesten zuerst; abgelaufene sind nicht dabei. */
    val entries: List<BlockedEntry> = emptyList(),
) {
    private val songs = entries.filter { it.kind == BlockedKind.SONG }
    private val artists = entries.filter { it.kind == BlockedKind.ARTIST }
    private val songIds = songs.mapTo(HashSet()) { it.id }
    private val recordings = songs.mapNotNullTo(HashSet()) { it.recording }

    /** Nur bei diesen Hauptkünstlern lohnt der aufwendigere Vergleich der Aufnahme. */
    private val recordedArtists = songs.mapNotNullTo(HashSet()) { song -> song.artists.firstOrNull()?.let(::nameKey) }
    private val artistIds = artists.mapTo(HashSet()) { it.id }
    private val artistNames = artists.mapTo(HashSet()) { nameKey(it.name) }

    val isEmpty: Boolean get() = entries.isEmpty()

    /** Ein Song gilt auch dann als gesperrt, wenn der gesperrte Künstler nur mitwirkt. */
    fun match(song: BlockCandidate): BlockMatch {
        val songId = song.songId
        return when {
            isEmpty || songId == null -> BlockMatch.NONE
            songId in songIds || isSameRecording(song) -> BlockMatch.BLOCKED
            song.artists.any { it.id.isNotBlank() && it.id in artistIds } -> BlockMatch.BLOCKED
            song.artists.any { it.id.isBlank() && nameKey(it.name) in artistNames } -> BlockMatch.UNSURE
            else -> BlockMatch.NONE
        }
    }

    private fun isSameRecording(song: BlockCandidate): Boolean {
        val mainArtist = song.artists.firstOrNull() ?: return false
        if (nameKey(mainArtist.name) !in recordedArtists) return false
        val recording = song.recording ?: return false
        return recording in recordings
    }

    /** Alle Sperren, wegen denen [song] nicht gespielt wird. */
    fun entriesFor(song: BlockCandidate): List<BlockedEntry> {
        if (match(song) == BlockMatch.NONE) return emptyList()
        return entries.filter { Blocklist(listOf(it)).match(song) != BlockMatch.NONE }
    }

    fun artistEntry(artistId: String): BlockedEntry? = artists.firstOrNull { it.id == artistId }

    companion object {
        val EMPTY = Blocklist()
    }
}

private fun nameKey(name: String): String = name.trim().lowercase()
