package com.spotify.expressive.domain.model

/** Warum Spotify einen Song nicht abspielt. */
enum class UnplayableReason {
    /** Im Land des Kontos nicht verfügbar. */
    MARKET,

    /** Nicht im Abo des Kontos enthalten. */
    PRODUCT,

    /** Songs mit anstößigen Texten sind im Konto ausgeschaltet. */
    EXPLICIT,
    OTHER,
}

/** Song, den Spotify nicht mehr abspielt. [track] trägt die URI, unter der er wirklich in der Liste steht. */
data class UnplayableSong(val track: Track, val reason: UnplayableReason)

/** Zwischenstand und am Ende Ergebnis der Prüfung einer Playlist oder der Lieblingssongs. */
data class PlayabilityCheck(
    /** Geprüfte Einträge, auch lokale Dateien und leere. */
    val checkedCount: Int = 0,
    val totalCount: Int = 0,
    /** Songs und Folgen darunter, ohne lokale Dateien und leere Einträge. */
    val songCount: Int = 0,
    val unplayable: List<UnplayableSong> = emptyList(),
    /** Zu so vielen Songs hat Spotify nicht gesagt, ob es sie abspielt. */
    val unknownCount: Int = 0,
    /** Einträge ganz ohne Song: Spotify kennt sie selbst nicht mehr. */
    val emptyCount: Int = 0,
    val isFinished: Boolean = false,
    /** Warum die Prüfung vorzeitig endete. */
    val error: Throwable? = null,
)
