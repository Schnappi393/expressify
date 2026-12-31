package com.spotify.expressive.data.settings

import com.spotify.expressive.ui.i18n.ResolvedLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTranslationLanguageTest {

    @Test
    fun lyricsAreTranslatedIntoTheAppLanguageByDefault() {
        assertEquals(LyricsTranslationLanguage.GERMAN, LyricsTranslationLanguage.defaultFor(AppLanguage.GERMAN))
        assertEquals(LyricsTranslationLanguage.FRENCH, LyricsTranslationLanguage.defaultFor(AppLanguage.FRENCH))
        assertEquals(LyricsTranslationLanguage.PORTUGUESE, LyricsTranslationLanguage.defaultFor(AppLanguage.PORTUGUESE))
    }

    @Test
    fun everyAppLanguageCanBeATranslationTarget() {
        ResolvedLanguage.entries.forEach { language ->
            assertTrue(language.code, LyricsTranslationLanguage.entries.any { it.code == language.code })
        }
    }
}
