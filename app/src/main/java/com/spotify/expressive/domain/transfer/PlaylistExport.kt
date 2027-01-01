package com.spotify.expressive.domain.transfer

import com.spotify.expressive.domain.model.Track

/** Formate, in denen sich eine eigene Playlist mitnehmen lässt. */
enum class ExportFormat(val extension: String, val mimeType: String) {
    CSV("csv", "text/csv"),
    TEXT("txt", "text/plain"),
}

/** Inhalt der Datei. Die Tabelle beginnt mit einer Kennung, damit auch Excel die Umlaute richtig liest. */
fun exportBytes(tracks: List<Track>, format: ExportFormat): ByteArray = when (format) {
    ExportFormat.CSV -> "\uFEFF" + exportCsv(tracks)
    ExportFormat.TEXT -> exportText(tracks)
}.toByteArray(Charsets.UTF_8)

/** Spaltennamen wie bei Exportify, damit andere Werkzeuge die Datei ohne Nachfragen lesen. */
internal fun exportCsv(tracks: List<Track>): String = writeCsv(
    listOf(EXPORT_COLUMNS) + tracks.map { track ->
        listOf(
            track.uri,
            track.name,
            track.artistLine,
            track.albumName,
            track.releaseYear.orEmpty(),
            track.durationMs.toString(),
            track.explicit.toString(),
            track.addedAt.orEmpty(),
        )
    },
)

/** Je Zeile „Künstler - Titel“. */
fun exportText(tracks: List<Track>): String = buildString {
    tracks.forEach { track ->
        val parts = listOf(track.artistLine, track.name).map { it.replace(WHITESPACE, " ").trim() }
        appendLine(parts.filter { it.isNotEmpty() }.joinToString(" - "))
    }
}

/** Dateiname aus dem Namen der Playlist, auch auf einem PC oder einer Speicherkarte erlaubt. */
fun exportFileName(playlistName: String, format: ExportFormat): String {
    val name = playlistName.replace(FORBIDDEN_IN_FILE_NAMES, "_").replace(WHITESPACE, " ").trim(' ', '.', '_')
        .take(MAX_FILE_NAME_LENGTH).trimEnd { it.isHighSurrogate() || it in " ._" }
    return "${name.ifEmpty { "Playlist" }}.${format.extension}"
}

/** Vorschlag für den Namen der neuen Playlist; `null`, wenn der Dateiname nichts hergibt. */
fun playlistNameFrom(fileName: String): String? = fileName.replace(TEXT_FILE_ENDING, "")
    .replace('_', ' ').replace(WHITESPACE, " ").trim()
    .take(MAX_PLAYLIST_NAME_LENGTH).trimEnd { it.isHighSurrogate() || it == ' ' }
    .ifEmpty { null }

/** Länger darf ein Playlist-Name bei Spotify nicht sein. */
const val MAX_PLAYLIST_NAME_LENGTH = 100

internal val EXPORT_COLUMNS = listOf(
    "Track URI",
    "Track Name",
    "Artist Name(s)",
    "Album Name",
    "Release Year",
    "Track Duration (ms)",
    "Explicit",
    "Added At",
)

private val FORBIDDEN_IN_FILE_NAMES = Regex("""[\\/:*?"<>|\p{Cc}]+""")
private val TEXT_FILE_ENDING = Regex("""(?i)(?:\.(?:csv|tsv|txt))+$""")
private val WHITESPACE = Regex("""[\s\p{Z}]+""")

/** Höchstens 240 Bytes: Mehr als 255 nimmt kaum ein Dateisystem an. */
private const val MAX_FILE_NAME_LENGTH = 80
