package com.spotify.expressive.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotify.expressive.data.settings.AccentPreset
import com.spotify.expressive.data.settings.AppLanguage
import com.spotify.expressive.data.settings.AppSettings
import com.spotify.expressive.domain.repository.AuthError
import com.spotify.expressive.ui.diagnostics.DiagnosticsSheet
import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.support
import com.spotify.expressive.ui.login.LoginScreen
import com.spotify.expressive.ui.theme.ExpressiveDynamicTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Login-Seite und Diagnose ohne Netzwerk. Die Uhr läuft manuell, weil der Login-Hintergrund endlos animiert ist. */
@RunWith(AndroidJUnit4::class)
class LoginAndDiagnosticsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val validId = "0123456789abcdef0123456789abcdef"
    private var error by mutableStateOf<AuthError?>(null)
    private val logins = mutableListOf<String>()

    @Before
    fun setUp() {
        compose.mainClock.autoAdvance = false
    }

    private fun show(language: AppLanguage, fontScale: Float = 1f, content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                ExpressiveDynamicTheme(
                    coverUrl = null,
                    settings = AppSettings(appLanguage = language, accentPreset = AccentPreset.SPOTIFY_GREEN),
                    content = content,
                )
            }
        }
        advance()
    }

    private fun advance() = compose.mainClock.advanceTimeBy(1_500L)

    private fun showLogin(language: AppLanguage = AppLanguage.GERMAN) = show(language) {
        LoginScreen(
            savedClientId = "",
            onLoginClick = { logins += it },
            error = error,
            onClientIdEdited = { error = null },
        )
    }

    @Test
    fun validClientIdClosesTheGuideAndCanBeSubmittedFromTheKeyboard() {
        showLogin()
        compose.onNodeWithText(AppStrings.de.loginStep1Title).assertExists()
        compose.onNodeWithText(AppStrings.de.loginConnectBtn).assertIsNotEnabled()

        compose.onNode(hasSetTextAction()).performTextReplacement("abc")
        advance()
        compose.onNode(hasSetTextAction()).performImeAction()
        advance()
        assertEquals("unvollständige ID darf keinen Login starten", emptyList<String>(), logins)

        compose.onNode(hasSetTextAction()).performTextReplacement(validId)
        advance()
        compose.onNodeWithText(AppStrings.de.loginStep1Title).assertDoesNotExist()
        compose.onNodeWithText(AppStrings.de.loginConnectBtn).assertIsEnabled()

        compose.onNode(hasSetTextAction()).performImeAction()
        advance()
        assertEquals(listOf(validId), logins)
    }

    @Test
    fun loginErrorIsTranslatedAndDisappearsWhenTheIdChanges() {
        error = AuthError.LoginCancelled
        showLogin(AppLanguage.ENGLISH)
        val message = AppStrings.en.support.authError(AuthError.LoginCancelled)
        // Das Scrollen ist animiert und kommt mit angehaltener Uhr nie an.
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText(message).performScrollTo()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(message).assertIsDisplayed()

        compose.onNode(hasSetTextAction()).performTextReplacement("abc")
        advance()
        assertNull(error)
        compose.onNodeWithText(message).assertDoesNotExist()
    }

    @Test
    fun diagnosticsCanBeClosedWithLargeText() {
        show(AppLanguage.GERMAN, fontScale = 1.5f) { DiagnosticsSheet(onDismiss = {}) }
        compose.onNodeWithText(AppStrings.de.diagnostics).assertIsDisplayed()
        compose.onNodeWithContentDescription(AppStrings.de.support.close).assertIsDisplayed()
    }

    @Test
    fun diagnosticsFollowTheAppLanguage() {
        show(AppLanguage.FRENCH) { DiagnosticsSheet(onDismiss = {}) }
        compose.onNodeWithText(AppStrings.fr.support.copyReport).assertIsDisplayed()
        compose.onNodeWithText(AppStrings.fr.support.filterErrors).assertIsDisplayed()
    }
}
