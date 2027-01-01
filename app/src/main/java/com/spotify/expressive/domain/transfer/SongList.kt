package com.spotify.expressive.domain.transfer

import androidx.compose.runtime.Immutable
import com.spotify.expressive.domain.model.Track

/** Eine mögliche Deutung einer Zeile. Bei „Queen - Bohemian Rhapsody“ kann jeder der beiden Teile der Titel sein. */
@Immutable
data class SongReading(val title: String, val artist: String)

/**
 * Ein Song, so wie er in der Vorlage steht.
 *
 * @param line Zeile in der Vorlage, gezählt ab 1.
 * @param text Zum Anzeigen, damit sich der Treffer mit der Vorlage vergleichen lässt.
 * @param readings Mögliche Deutungen, die wahrscheinlichste zuerst; leer, wenn nur [uri] oder [isrc] bekannt ist.
 * @param uri Adresse bei Spotify. Ist sie bekannt, muss nicht gesucht werden.
 */
@Immutable
data class SongRequest(
    val line: Int,
    val text: String,
    val readings: List<SongReading> = emptyList(),
    val album: String = "",
    val durationMs: Long? = null,
    val isrc: String? = null,
    val uri: String? = null,
)

/** Der Song einer Zeile mit Adresse. Was die Vorlage nicht nennt, bleibt leer: Zum Anlegen genügt die Adresse. */
fun SongRequest.knownTrack(): Track? {
    val uri = uri ?: return null
    val reading = readings.singleOrNull()
    return Track(
        id = uri.substringAfterLast(':'),
        uri = uri,
        name = reading?.title ?: text,
        artists = listOfNotNull(reading?.artist?.ifEmpty { null }),
        albumName = album,
        albumUri = null,
        imageUrl = null,
        durationMs = durationMs ?: 0L,
    )
}

/** Eine Zeile, aus der sich kein Song ablesen lässt. */
@Immutable
data class UnreadableLine(val line: Int, val text: String)

@Immutable
data class SongList(
    val songs: List<SongRequest> = emptyList(),
    val unreadable: List<UnreadableLine> = emptyList(),
) {
    /** Songs ohne Adresse. Nur sie brauchen eine Suche. */
    val searchCount: Int = songs.count { it.uri == null }
}

/** Liest eine Songliste: eine Tabelle mit Spalten oder einfachen Text mit einem Song je Zeile. */
fun parseSongList(text: String): SongList =
    // Eine Tabelle, die nur aus der Kopfzeile besteht, ist leer. Als einfacher Text gälte die Kopfzeile als Song
    parseSongTable(text)?.takeIf { it.songs.isNotEmpty() || it.unreadable.isEmpty() } ?: parseSongLines(text)
