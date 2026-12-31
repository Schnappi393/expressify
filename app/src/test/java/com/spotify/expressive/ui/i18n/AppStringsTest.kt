package com.spotify.expressive.ui.i18n

import com.spotify.expressive.data.settings.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Field
import java.lang.reflect.Modifier

class AppStringsTest {

    private val translations = listOf(AppStrings.de, AppStrings.es, AppStrings.fr, AppStrings.pt, AppStrings.it)

    /** Alle Text-Felder; das Changelog wird mit jeder Version neu geschrieben und bleibt außen vor. */
    private val textFields: List<Field> = AppStrings::class.java.declaredFields
        .filter { it.type == String::class.java && !Modifier.isStatic(it.modifiers) }
        .onEach { it.isAccessible = true }

    private fun Field.textIn(strings: AppStrings): String = get(strings) as String

    /** Texte, die in der jeweiligen Sprache zu Recht genauso lauten wie im Englischen. */
    private val sameAsEnglish: Map<ResolvedLanguage, Set<String>> = mapOf(
        ResolvedLanguage.DE to setOf(
            "navHome", "podcasts", "songs", "play", "songsBadgeSuffix", "sortNameAsc", "sortNameDesc", "equalizer",
            "oledDeskMode", "videoInSpotify", "languageSystemSubPrefix", "playlists", "podcastsAndShows", "peakPrefix",
        ),
        ResolvedLanguage.ES to setOf(
            "podcasts", "hoursShort", "minutesShort", "lessThanOneMinute", "languageSystemSubPrefix", "playlists",
        ),
        ResolvedLanguage.FR to setOf(
            "podcasts", "actionBadge", "hoursShort", "minutesShort", "lessThanOneMinute", "designStudioTitle", "playlists",
        ),
        ResolvedLanguage.PT to setOf(
            "podcasts", "hoursShort", "minutesShort", "lessThanOneMinute", "designStudioTitle", "languageSystemSubPrefix",
            "playlists",
        ),
        ResolvedLanguage.IT to setOf(
            "navHome", "hoursShort", "minutesShort", "lessThanOneMinute", "designStudioTitle", "languageSystemSubPrefix",
        ),
    )

    @Test
    fun resolveExplicitLanguages() {
        assertEquals(ResolvedLanguage.EN, resolveAppLanguage(AppLanguage.ENGLISH, "de"))
        assertEquals(ResolvedLanguage.DE, resolveAppLanguage(AppLanguage.GERMAN, "en"))
        assertEquals(ResolvedLanguage.ES, resolveAppLanguage(AppLanguage.SPANISH, "en"))
        assertEquals(ResolvedLanguage.FR, resolveAppLanguage(AppLanguage.FRENCH, "en"))
        assertEquals(ResolvedLanguage.PT, resolveAppLanguage(AppLanguage.PORTUGUESE, "en"))
        assertEquals(ResolvedLanguage.IT, resolveAppLanguage(AppLanguage.ITALIAN, "en"))
    }

    @Test
    fun resolveSystemLanguageWithEnglishFallback() {
        assertEquals(ResolvedLanguage.DE, resolveAppLanguage(AppLanguage.SYSTEM, "de"))
        assertEquals(ResolvedLanguage.DE, resolveAppLanguage(AppLanguage.SYSTEM, "de-AT"))
        assertEquals(ResolvedLanguage.EN, resolveAppLanguage(AppLanguage.SYSTEM, "en"))
        assertEquals(ResolvedLanguage.ES, resolveAppLanguage(AppLanguage.SYSTEM, "es"))
        assertEquals(ResolvedLanguage.FR, resolveAppLanguage(AppLanguage.SYSTEM, "fr"))
        assertEquals(ResolvedLanguage.PT, resolveAppLanguage(AppLanguage.SYSTEM, "pt-BR"))
        assertEquals(ResolvedLanguage.IT, resolveAppLanguage(AppLanguage.SYSTEM, "it"))
        assertEquals(ResolvedLanguage.EN, resolveAppLanguage(AppLanguage.SYSTEM, "ja"))
        assertEquals(ResolvedLanguage.EN, resolveAppLanguage(AppLanguage.SYSTEM, "tr"))
    }

    @Test
    fun allSixLanguagesHaveNonBlankCoreLabels() {
        val locales = listOf(
            AppStrings.en,
            AppStrings.de,
            AppStrings.es,
            AppStrings.fr,
            AppStrings.pt,
            AppStrings.it,
        )
        assertEquals(6, locales.size)
        locales.forEach { s ->
            assertTrue("navHome blank for ${s.language}", s.navHome.isNotBlank())
            assertTrue("navSearch blank for ${s.language}", s.navSearch.isNotBlank())
            assertTrue("navLibrary blank for ${s.language}", s.navLibrary.isNotBlank())
            assertTrue("navStats blank for ${s.language}", s.navStats.isNotBlank())
            assertTrue("settingsTitle blank for ${s.language}", s.settingsTitle.isNotBlank())
            assertTrue("designStudioTitle blank for ${s.language}", s.designStudioTitle.isNotBlank())
            assertTrue("likedSongs blank for ${s.language}", s.likedSongs.isNotBlank())
            assertTrue("loginConnectBtn blank for ${s.language}", s.loginConnectBtn.isNotBlank())
            assertTrue("languageCardTitle blank for ${s.language}", s.languageCardTitle.isNotBlank())
            assertTrue("whatsNewF1Title blank for ${s.language}", s.whatsNewF1Title.isNotBlank())
        }
    }

    @Test
    fun everyTextIsTranslated() {
        assertTrue("Text-Felder nicht gefunden: ${textFields.size}", textFields.size > 200)
        translations.forEach { strings ->
            val identical = textFields
                .filter { it.textIn(strings) == it.textIn(AppStrings.en) }
                .map { it.name }
                .toSet()
            // Vergleich in beide Richtungen: Auch veraltete Einträge der Ausnahmeliste fallen auf.
            assertEquals("gleich wie Englisch in ${strings.language}", sameAsEnglish.getValue(strings.language), identical)
        }
    }

    @Test
    fun placeholdersMatchInEveryLanguage() {
        val placeholder = Regex("\\{\\w+\\}")
        fun placeholders(text: String) = placeholder.findAll(text).map { it.value }.sorted().toList()
        textFields.forEach { field ->
            val expected = placeholders(field.textIn(AppStrings.en))
            translations.forEach { strings ->
                assertEquals("${field.name} in ${strings.language}", expected, placeholders(field.textIn(strings)))
            }
        }
    }

    @Test
    fun countsUseSingularAndPlural() {
        assertEquals("1 Song", AppStrings.de.songsCount(1))
        assertEquals("2 Songs", AppStrings.de.songsCount(2))
        assertEquals("1 canción", AppStrings.es.songsCount(1))
        assertEquals("2 canciones", AppStrings.es.songsCount(2))
        assertEquals("0 titre", AppStrings.fr.songsCount(0))
        assertEquals("1 episodio salvato", AppStrings.it.savedEpisodesCount(1))
        assertEquals("Ordner • 1 Playlist", AppStrings.de.folderWithCount(1))
        assertEquals("Pasta • 3 playlists", AppStrings.pt.folderWithCount(3))
        assertEquals("Cartella • 3 playlist", AppStrings.it.folderWithCount(3))
        assertEquals("Racha de 5 días", AppStrings.es.streakLabel(5))
        assertEquals("5-day streak", AppStrings.en.streakLabel(5))
    }

    @Test
    fun remainingTimeReadsNaturally() {
        assertEquals("5 min left", AppStrings.en.formatRemaining("5 min"))
        assertEquals("Noch 5 Min.", AppStrings.de.formatRemaining("5 Min."))
        assertEquals("Queda 1 min", AppStrings.es.formatRemaining("1 min"))
        assertEquals("Quedan 15 min", AppStrings.es.formatRemaining("15 min"))
        assertEquals("Il reste 5 min", AppStrings.fr.formatRemaining("5 min"))
    }

    @Test
    fun noResultsKeepsLabelAndQuery() {
        assertEquals("Keine Folgen für „Nena“ gefunden.", AppStrings.de.noResultsFor(AppStrings.de.episodes, "Nena"))
        assertEquals("No songs found for “Nena”.", AppStrings.en.noResultsFor(AppStrings.en.songs, "Nena"))
        assertEquals("Épisodes : aucun résultat pour « Nena ».", AppStrings.fr.noResultsFor(AppStrings.fr.episodes, "Nena"))
        assertEquals("Non abbiamo trovato brani per «Nena».", AppStrings.it.noResultsFor(AppStrings.it.songs, "Nena"))
    }
}
