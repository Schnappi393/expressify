package com.spotify.expressive.domain.search

import com.spotify.expressive.ui.i18n.ResolvedLanguage
import com.spotify.expressive.ui.i18n.SearchStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFiltersTest {

    private val eighties = YearRange(1980, 1989)

    @Test
    fun yearsAreAlwaysInOrderAndWithinLimits() {
        assertEquals(YearRange(1985, 1992), yearRange(1992, 1985, currentYear = 2027))
        assertEquals(YearRange(1900, 2027), yearRange(3000, 12, currentYear = 2027))
        assertEquals(YearRange(2027, 2027), yearRange(2028, 2050, currentYear = 2027))
    }

    @Test
    fun typedYearsCountOnlyWhenComplete() {
        assertEquals(YearRange(1985, 1992), parseYearRange("1985", "1992", 2027))
        assertEquals("vertauscht", YearRange(1985, 1992), parseYearRange("1992", "1985", 2027))
        assertEquals("nach oben offen", YearRange(2015, 2027), parseYearRange("2015", "", 2027))
        assertEquals("nach unten offen", YearRange(1900, 1969), parseYearRange(" ", "1969", 2027))
        assertNull(parseYearRange("", "", 2027))
        assertNull(parseYearRange("198", "1992", 2027))
        assertNull(parseYearRange("1985", "19", 2027))
        assertNull(parseYearRange("-198", "", 2027))
        assertNull(parseYearRange("abcd", "", 2027))
    }

    @Test
    fun decadesEndWithTheCurrentYear() {
        val decades = searchDecades(2027)
        assertEquals(YearRange(2020, 2027), decades.first())
        assertEquals(YearRange(1950, 1959), decades.last())
        assertEquals(8, decades.size)
        assertEquals(YearRange(2030, 2030), searchDecades(2030).first())
        assertEquals(1980, eighties.decadeOrNull(2027))
        assertEquals(2020, YearRange(2020, 2027).decadeOrNull(2027))
        assertNull(YearRange(1980, 1988).decadeOrNull(2027))
    }

    @Test
    fun yearsAreNamedLikePeopleSayThem() {
        val german = SearchStrings.forResolved(ResolvedLanguage.DE)
        assertEquals("1980er", german.yearsLabel(eighties, 2027))
        assertEquals("1985", german.yearsLabel(YearRange(1985, 1985), 2027))
        assertEquals("1985–1992", german.yearsLabel(YearRange(1985, 1992), 2027))
    }

    @Test
    fun filtersAllowOnlyKindsSpotifyCanFilter() {
        assertEquals(SearchKind.entries.toSet(), SearchFilters().kinds)
        assertEquals(setOf(SearchKind.TRACKS, SearchKind.ARTISTS, SearchKind.ALBUMS), SearchFilters(years = eighties).kinds)
        assertEquals(setOf(SearchKind.TRACKS, SearchKind.ARTISTS), SearchFilters(genre = "rock").kinds)
        assertEquals(setOf(SearchKind.TRACKS, SearchKind.ARTISTS), SearchFilters(eighties, "rock").kinds)
        assertFalse(SearchFilters().isActive)
        assertTrue(SearchFilters(genre = "rock").isActive)
    }

    @Test
    fun queryJoinsTextAndFilters() {
        assertEquals("", buildSearchQuery("  "))
        assertEquals("nena", buildSearchQuery(" nena "))
        assertEquals("nena year:1980-1989", buildSearchQuery("nena", SearchFilters(years = eighties)))
        assertEquals("nena year:1983", buildSearchQuery("nena", SearchFilters(years = YearRange(1983, 1983))))
        assertEquals("""nena year:1980-1989 genre:"r&b"""", buildSearchQuery("nena", SearchFilters(eighties, "r&b")))
        assertEquals("nur Filter", """year:1980-1989 genre:"hip hop"""", buildSearchQuery(" ", SearchFilters(eighties, "hip hop")))
    }

    @Test
    fun specialCharactersCannotBreakTheFilters() {
        val filters = SearchFilters(eighties, "rock")
        val fields = """year:1980-1989 genre:"rock""""
        assertEquals("AC/DC & Co. 100% #1 $fields", buildSearchQuery("AC/DC & Co. 100% #1", filters))
        assertEquals("ein offenes Anführungszeichen", "live at $fields", buildSearchQuery("live \"at", filters))
        assertEquals("\"back in black\" $fields", buildSearchQuery("\"back in black\"", filters))
        assertEquals("eine Zeile", "a b c $fields", buildSearchQuery("a\n\tb  c", filters))
        assertEquals("東京 🌞 $fields", buildSearchQuery("東京 🌞", filters))
        assertEquals("nur ein Anführungszeichen", "", buildSearchQuery("\""))
    }

    @Test
    fun chosenFilterReplacesATypedOne() {
        assertEquals("nena year:1980-1989", buildSearchQuery("nena year:1999", SearchFilters(years = eighties)))
        assertEquals("""nena genre:"rock"""", buildSearchQuery("nena GENRE:\"new wave\"", SearchFilters(genre = "rock")))
        assertEquals("ohne Knopf bleibt er", "nena year:1999", buildSearchQuery("nena year:1999"))
        assertEquals("andere Felder bleiben", "artist:nena year:1980-1989", buildSearchQuery("artist:nena", SearchFilters(years = eighties)))
    }

    @Test
    fun longTextIsCutButNeverTheFilters() {
        val query = buildSearchQuery("ab ".repeat(200), SearchFilters(eighties, "rock"))
        assertTrue(query.length <= MAX_SEARCH_QUERY_LENGTH)
        assertTrue(query.endsWith("""year:1980-1989 genre:"rock""""))
        val sunny = buildSearchQuery("x" + "🌞".repeat(200))
        assertTrue(sunny.length <= MAX_SEARCH_QUERY_LENGTH)
        assertFalse("kein halbes Emoji", sunny.last().isHighSurrogate())
    }

    @Test
    fun ownGenreKeepsOnlyWhatTheQueryUnderstands() {
        assertEquals("deep house", cleanGenre("  deep   house "))
        assertEquals("rock OR year 1999", cleanGenre("rock\" OR year:1999"))
        assertEquals("aus der Liste", "hip hop", cleanGenre("Hip Hop"))
        assertEquals("j-rock", cleanGenre("j-rock"))
        assertNull(cleanGenre(" \"*\" "))
        assertNull(cleanGenre(""))
        assertEquals(40, cleanGenre("x".repeat(100))?.length)
    }

    @Test
    fun genresAreFoundInAppLanguageAndInEnglish() {
        val name = SearchStrings.forResolved(ResolvedLanguage.DE)::genreName
        assertEquals(MusicGenre.entries, findGenres("", name))
        assertEquals(listOf(MusicGenre.CLASSICAL), findGenres("klassik", name))
        assertEquals(listOf(MusicGenre.CLASSICAL), findGenres("Classical", name))
        assertEquals(listOf(MusicGenre.HIP_HOP), findGenres("hiphop", name))
        assertEquals(emptyList<MusicGenre>(), findGenres("polka", name))

        assertEquals("classical", resolveGenre("Klassik", name))
        assertEquals("genauer Treffer vor K-Pop", "pop", resolveGenre("pop", name))
        assertEquals("einziger Treffer", "drum and bass", resolveGenre("drum", name))
        assertEquals("eigene Eingabe", "deutschrap", resolveGenre("deutschrap", name))
        assertNull(resolveGenre(" ", name))
        assertEquals("ohne Akzent getippt", "electronic", resolveGenre("electronica", SearchStrings.forResolved(ResolvedLanguage.ES)::genreName))
    }

    @Test
    fun everyLanguageNamesEveryGenre() {
        ResolvedLanguage.entries.forEach { language ->
            val texts = SearchStrings.forResolved(language)
            val names = MusicGenre.entries.map(texts::genreName)
            assertTrue("$language: leerer Name", names.none { it.isBlank() })
            assertEquals("$language: doppelter Name", names.size, names.distinct().size)
            assertEquals("$language: eigenes Genre bleibt", "polka", texts.genreLabel("polka"))
            assertEquals("$language: Genre von Spotify", texts.genreName(MusicGenre.RNB), texts.genreLabel("r&b"))
        }
        assertEquals("an Spotify geht jeder Name nur einmal", MusicGenre.entries.size, MusicGenre.entries.distinctBy { it.spotifyName }.size)
    }
}
