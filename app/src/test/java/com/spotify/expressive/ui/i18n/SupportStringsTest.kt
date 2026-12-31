package com.spotify.expressive.ui.i18n

import com.spotify.expressive.domain.repository.AuthError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportStringsTest {

    private val languages = listOf(AppStrings.en, AppStrings.de, AppStrings.es, AppStrings.fr, AppStrings.pt, AppStrings.it)

    private val errors = listOf(
        AuthError.LoginCancelled,
        AuthError.InvalidClientId,
        AuthError.BrowserMissing,
        AuthError.LoginExpired,
        AuthError.NoConnection,
        AuthError.SessionExpired,
        AuthError.RejectedBySpotify("HTTP 400"),
        AuthError.Unknown,
    )

    @Test
    fun everyLoginErrorHasItsOwnTextInEveryLanguage() {
        languages.forEach { strings ->
            val texts = errors.map(strings.support::authError)
            assertTrue("leerer Text in ${strings.language}", texts.none { it.isBlank() })
            assertEquals("gleiche Texte in ${strings.language}", errors.size, texts.toSet().size)
        }
        errors.forEach { error ->
            assertEquals("nicht übersetzt: $error", languages.size, languages.map { it.support.authError(error) }.toSet().size)
        }
    }

    @Test
    fun rejectedLoginShowsTheReason() {
        languages.forEach { strings ->
            val text = strings.support.authError(AuthError.RejectedBySpotify("HTTP 400"))
            assertTrue(text.contains("HTTP 400"))
            assertFalse(text.contains("{"))
        }
    }

    @Test
    fun entryCountUsesSingularAndPlural() {
        assertEquals("1 Eintrag", AppStrings.de.support.entryCount(1))
        assertEquals("0 Einträge", AppStrings.de.support.entryCount(0))
        assertEquals("12 Einträge", AppStrings.de.support.entryCount(12))
        assertEquals("1 entry", AppStrings.en.support.entryCount(1))
        assertEquals("2 entries", AppStrings.en.support.entryCount(2))
    }

    @Test
    fun loginGuideIsTranslatedInEveryLanguage() {
        val guideTexts: List<(AppStrings) -> String> = listOf(
            AppStrings::loginHeroSubtitle,
            AppStrings::loginHintEmpty,
            AppStrings::loginHintInvalid,
            AppStrings::loginIntroWhy,
            AppStrings::loginStep1Desc,
            AppStrings::loginStep2Desc,
            AppStrings::loginStep3Desc,
            AppStrings::loginStep3Warn,
            AppStrings::loginStep4Desc,
            AppStrings::loginStep5Desc,
            AppStrings::loginStep6Desc,
            AppStrings::loginFaqRedirect,
            AppStrings::loginFaqHex,
            AppStrings::loginPkceFooter,
        )
        guideTexts.forEach { text ->
            assertEquals(languages.size, languages.map(text).toSet().size)
        }
    }

    @Test
    fun guideNamesTheConnectButtonAsItIsLabelled() {
        languages.forEach { strings ->
            assertTrue("${strings.language}", strings.loginStep6Desc.contains(strings.loginConnectBtn))
        }
    }
}
