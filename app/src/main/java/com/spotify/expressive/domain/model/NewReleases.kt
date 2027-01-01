package com.spotify.expressive.domain.model

import java.time.DateTimeException
import java.time.LocalDate

/** Veröffentlichungen eines gefolgten Künstlers; [checkedAt] ist `0`, solange er noch nie geprüft wurde. */
data class FollowedArtistReleases(
    val artistId: String,
    val checkedAt: Long = 0L,
    val releases: List<Album> = emptyList(),
)

/**
 * Stand der Neuerscheinungen gefolgter Künstler samt den Regeln, was als neu gilt, was zusammengehört und wer als
 * Nächstes geprüft wird. Reine Logik ohne Android, Netz und Uhr.
 */
data class NewReleasesState(
    val artists: List<FollowedArtistReleases> = emptyList(),
    /** Wann die Liste der gefolgten Künstler zuletzt vollständig geladen wurde. */
    val artistsLoadedAt: Long = 0L,
    /** Vorher nichts abfragen, z. B. nach einem Rate-Limit. */
    val pausedUntil: Long = 0L,
    /** Ab diesem Erscheinungstag wird benachrichtigt; `null`, solange die Benachrichtigungen aus sind. */
    val notifySince: LocalDate? = null,
    /** Bekannte Veröffentlichungen (ID und [releaseKey]) mit ihrem Erscheinungstag, damit nichts doppelt gemeldet wird. */
    val known: Map<String, LocalDate> = emptyMap(),
) {
    fun isPaused(now: Long): Boolean = pausedUntil - now in 1..MAX_PAUSE_MS

    fun isFollowListOutdated(now: Long): Boolean = now - artistsLoadedAt !in 0 until FOLLOW_LIST_MAX_AGE_MS

    /** Pausiert die Abfragen für die von Spotify verlangte Zeit. */
    fun pausedFor(durationMs: Long, now: Long): NewReleasesState =
        copy(pausedUntil = now + durationMs.coerceIn(MIN_PAUSE_MS, MAX_PAUSE_MS))

    /** Übernimmt die aktuelle Liste: Entfolgte fallen mit ihren Veröffentlichungen heraus, neue kommen ungeprüft dazu. */
    fun withFollowedArtists(artistIds: List<String>, now: Long): NewReleasesState {
        val previous = artists.associateBy { it.artistId }
        return copy(
            artists = artistIds.distinct().map { previous[it] ?: FollowedArtistReleases(it) },
            artistsLoadedAt = now,
        )
    }

    fun withFollowChange(artistId: String, followed: Boolean): NewReleasesState = when {
        !followed -> copy(artists = artists.filterNot { it.artistId == artistId })
        artistId.isBlank() || artists.any { it.artistId == artistId } -> this
        else -> copy(artists = artists + FollowedArtistReleases(artistId))
    }

    fun withNotifications(enabled: Boolean, today: LocalDate): NewReleasesState = when {
        !enabled -> copy(notifySince = null)
        notifySince == null -> copy(notifySince = today)
        else -> this
    }

    /**
     * Der am längsten nicht geprüfte Künstler. `null`, wenn alle in den letzten Stunden dran waren oder das Tagesbudget
     * aufgebraucht ist; bei sehr vielen Künstlern verteilt sich eine Runde so auf mehrere Tage.
     */
    fun nextArtistToCheck(now: Long): String? {
        val (recent, due) = artists.partition { now - it.checkedAt in 0 until RECHECK_AFTER_MS }
        if (recent.size >= MAX_CHECKS_PER_DAY) return null
        // Ein Zeitpunkt in der Zukunft stammt von einer verstellten Uhr
        return due.minByOrNull { if (it.checkedAt > now) 0L else it.checkedAt }?.artistId
    }

    /** Der Künstler ließ sich nicht abfragen: erst morgen wieder, damit er die übrigen nicht aufhält. */
    fun afterFailedCheck(artistId: String, now: Long): NewReleasesState = updateArtist(artistId) {
        it.copy(checkedAt = now)
    }

    /**
     * Übernimmt das Ergebnis einer Prüfung und nennt, was davon gemeldet werden soll. Bei der ersten Prüfung eines
     * Künstlers wird nur der Stand gemerkt.
     */
    fun afterCheck(
        artistId: String,
        found: List<Album>,
        today: LocalDate,
        now: Long,
    ): Pair<NewReleasesState, List<Album>> {
        val artist = artists.firstOrNull { it.artistId == artistId } ?: return this to emptyList()
        val oldest = today.minusDays(VISIBLE_DAYS)
        val dated = found.mapNotNull { album -> releaseDay(album.releaseDate)?.let { album to it } }
            .filter { (_, day) -> day >= oldest }
        val released = dated.filter { (_, day) -> day <= today }

        val reportFrom = notifySince?.takeIf { artist.checkedAt > 0L }?.let { maxOf(it, today.minusDays(REPORT_DAYS)) }
        val news = released
            .filter { (album, day) ->
                reportFrom != null && day >= reportFrom && album.id !in known && album.releaseKey() !in known
            }
            .map { (album, _) -> album }
            .distinctBy { it.releaseKey() }

        val nowKnown = known + released.flatMap { (album, day) -> listOf(album.id to day, album.releaseKey() to day) }
        val next = updateArtist(artistId) { it.copy(checkedAt = now, releases = dated.map { (album, _) -> album }) }
            .copy(known = nowKnown.filterValues { it >= oldest })
        return next to news
    }

    /**
     * Erschienenes der letzten [VISIBLE_DAYS] Tage, neueste zuerst. Gemeinsame Veröffentlichungen und mehrere Fassungen
     * desselben Titels stehen nur einmal darin, und zwar mit der neuesten und vollständigsten Fassung.
     */
    fun visibleReleases(today: LocalDate): List<Album> {
        val window = today.minusDays(VISIBLE_DAYS)..today
        return artists
            .flatMap { it.releases }
            .mapNotNull { album -> releaseDay(album.releaseDate)?.takeIf { it in window }?.let { album to it } }
            .sortedWith(
                compareByDescending<Pair<Album, LocalDate>> { (_, day) -> day }
                    .thenByDescending { (album, _) -> album.totalTracks },
            )
            .map { (album, _) -> album }
            .distinctBy { it.id }
            .distinctBy { it.releaseKey() }
    }

    private fun updateArtist(
        artistId: String,
        transform: (FollowedArtistReleases) -> FollowedArtistReleases,
    ): NewReleasesState = copy(artists = artists.map { if (it.artistId == artistId) transform(it) else it })

    companion object {
        const val VISIBLE_DAYS = 90L

        /** Ältere Funde wurden nur nachgetragen und sind keine Meldung wert. */
        const val REPORT_DAYS = 14L

        /** Obergrenze für alle Künstler zusammen, denn das Abfrage-Kontingent teilen sich alle Funktionen der App. */
        const val MAX_CHECKS_PER_DAY = 80

        private const val HOUR_MS = 60L * 60L * 1000L

        /** Etwas weniger als ein Tag, damit sich der Zeitpunkt nicht täglich nach hinten verschiebt. */
        const val RECHECK_AFTER_MS = 22L * HOUR_MS
        const val FOLLOW_LIST_MAX_AGE_MS = 12L * HOUR_MS
        private const val MIN_PAUSE_MS = 60_000L
        private const val MAX_PAUSE_MS = 24L * HOUR_MS
    }
}

/**
 * Der früheste Tag, den ein Spotify-Datum bedeuten kann. Es besteht je nach Genauigkeit nur aus dem Jahr oder aus Jahr und
 * Monat; ungenaue Angaben gelten so nie als neuer, als sie sicher sind.
 */
internal fun releaseDay(raw: String?): LocalDate? {
    val parts = raw?.split('-')?.map { it.toIntOrNull() ?: return null } ?: return null
    if (parts.size > 3) return null
    return try {
        LocalDate.of(parts[0], parts.getOrElse(1) { 1 }, parts.getOrElse(2) { 1 })
    } catch (_: DateTimeException) {
        null
    }
}

/** Gleich für alle Fassungen einer Veröffentlichung. Single und Album mit gleichem Namen bleiben getrennt. */
internal fun Album.releaseKey(): String {
    val kind = if (albumType == "single" || albumType == "ep") "single" else "album"
    return listOf(kind, artists.firstOrNull().orEmpty(), name)
        .joinToString("|") { it.trim().lowercase().replace(WHITESPACE, " ") }
}

private val WHITESPACE = Regex("\\s+")
