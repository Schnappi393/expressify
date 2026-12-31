package com.spotify.expressive.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.data.repository.TrackCoverResolver
import com.spotify.expressive.data.settings.AppSettings
import com.spotify.expressive.ui.theme.AlbumColors
import com.spotify.expressive.ui.theme.AlbumColorsStore
import com.spotify.expressive.ui.theme.AlbumPaletteExtractor
import com.spotify.expressive.ui.theme.ExpressiveDynamicTheme
import com.spotify.expressive.ui.theme.toDarkColorScheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Die Farben des letzten Songs müssen schon im ersten Bild stimmen, ohne Cover und ohne Netz. */
@RunWith(AndroidJUnit4::class)
class AlbumColorsAtStartTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val colors = AlbumColors(
        vibrant = Color(0xFFD02060),
        lightVibrant = Color(0xFFF080A0),
        darkVibrant = Color(0xFF601030),
        muted = Color(0xFF906070),
        darkMuted = Color(0xFF402030),
        dominant = Color(0xFFC02858),
    )

    @After
    fun tearDown() {
        context.getSharedPreferences("album_colors", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun firstFrameHasTheColorsOfTheLastSong() {
        val cover = "https://example.invalid/first-frame"
        assertNull(AlbumPaletteExtractor.getCached(cover))
        AlbumColorsStore(context).save(cover, colors)
        AlbumColorsStore(context).restore()
        val seen = mutableListOf<Color>()
        compose.setContent {
            ExpressiveDynamicTheme(coverUrl = cover, settings = AppSettings()) {
                val primary = MaterialTheme.colorScheme.primary
                SideEffect { seen += primary }
            }
        }
        compose.waitForIdle()
        assertEquals(setOf(colors.toDarkColorScheme().primary), seen.toSet())
    }

    @Test
    fun songWithoutImageAddressIsRestoredToo() {
        val image = "https://example.invalid/resolved"
        TrackCoverResolver.remember("spotify:track:resolved", image)
        AlbumColorsStore(context).save("spotify:track:resolved", colors)
        AlbumColorsStore(context).restore()
        assertEquals(colors, AlbumPaletteExtractor.getCached("spotify:track:resolved"))
        assertEquals(colors, AlbumPaletteExtractor.getCached(image))
    }
}
