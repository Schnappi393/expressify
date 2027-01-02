package com.spotify.expressive.domain.search

import com.spotify.expressive.domain.model.SearchResults

/** So viele Treffer je Art liefert Spotify höchstens auf einmal. */
const val SEARCH_PAGE_SIZE = 10

/** Weiter hinten beantwortet Spotify keine Abfrage mehr: `offset` und `limit` dürfen zusammen nicht darüber liegen. */
const val MAX_SEARCH_DEPTH = 1000

/** Platz der nächsten Seite oder `null` am Ende. [rawCount] zählt auch Einträge, die Spotify leer lässt. */
fun nextSearchOffset(offset: Int, rawCount: Int, hasNext: Boolean): Int? =
    (offset + SEARCH_PAGE_SIZE).takeIf { hasNext && rawCount > 0 && it + SEARCH_PAGE_SIZE <= MAX_SEARCH_DEPTH }

fun SearchResults.count(kind: SearchKind): Int = when (kind) {
    SearchKind.TRACKS -> tracks.size
    SearchKind.ARTISTS -> artists.size
    SearchKind.ALBUMS -> albums.size
    SearchKind.PLAYLISTS -> playlists.size
    SearchKind.SHOWS -> shows.size
    SearchKind.EPISODES -> episodes.size
}

/** Jeder Eintrag nur einmal, denn seine ID ist in den Listen der Schlüssel. */
fun SearchResults.withoutDuplicates(): SearchResults = SearchResults(nextOffsets = nextOffsets).let { empty ->
    SearchKind.entries.fold(empty) { found, kind -> found.withNew(kind, this) }
}

/**
 * Hängt die nächste Seite einer Art hinten an. Was schon dasteht, behält Platz und Zustand und kommt nicht noch einmal;
 * alle anderen Arten bleiben, wie sie sind.
 */
fun SearchResults.withPage(kind: SearchKind, page: SearchResults): SearchResults {
    val next = page.nextOffsets[kind]?.takeIf { it > (nextOffsets[kind] ?: 0) }
    return withNew(kind, page).copy(nextOffsets = if (next == null) nextOffsets - kind else nextOffsets + (kind to next))
}

private fun SearchResults.withNew(kind: SearchKind, more: SearchResults): SearchResults = when (kind) {
    SearchKind.TRACKS -> copy(tracks = tracks.plusNew(more.tracks) { it.id })
    SearchKind.ARTISTS -> copy(artists = artists.plusNew(more.artists) { it.id })
    SearchKind.ALBUMS -> copy(albums = albums.plusNew(more.albums) { it.id })
    SearchKind.PLAYLISTS -> copy(playlists = playlists.plusNew(more.playlists) { it.id })
    SearchKind.SHOWS -> copy(shows = shows.plusNew(more.shows) { it.id })
    SearchKind.EPISODES -> copy(episodes = episodes.plusNew(more.episodes) { it.id })
}

private fun <T> List<T>.plusNew(more: List<T>, id: (T) -> String): List<T> {
    val known = mapTo(HashSet(), id)
    return this + more.filter { known.add(id(it)) }
}
