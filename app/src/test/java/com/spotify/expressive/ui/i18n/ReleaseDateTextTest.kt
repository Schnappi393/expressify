package com.spotify.expressive.ui.i18n

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseDateTextTest {

    @Test
    fun writesDatesInTheAppLanguage() {
        assertEquals("May 3, 2026", AppStrings.en.releaseDateText("2026-05-03"))
        assertEquals("3. Mai 2026", AppStrings.de.releaseDateText("2026-05-03"))
        assertEquals("3 de mayo de 2026", AppStrings.es.releaseDateText("2026-05-03"))
        assertEquals("Mai 2026", AppStrings.de.releaseDateText("2026-05"))
    }

    @Test
    fun keepsYearsAndUnknownFormats() {
        assertEquals("1999", AppStrings.de.releaseDateText("1999"))
        assertEquals("0000-00-00", AppStrings.de.releaseDateText("0000-00-00"))
        assertEquals("", AppStrings.de.releaseDateText(null))
    }
}
