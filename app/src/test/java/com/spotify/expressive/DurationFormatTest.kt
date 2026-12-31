package com.spotify.expressive

import com.spotify.expressive.ui.components.formatDuration
import com.spotify.expressive.ui.components.formatTotalDurationGerman
import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.currentAppStrings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class DurationFormatTest {

    @Before
    fun setUp() {
        currentAppStrings = AppStrings.de
    }

    @After
    fun tearDown() {
        currentAppStrings = AppStrings.en
    }

    @Test
    fun formatDuration_handlesZeroNegativeAndMinutes() {
        assertEquals("0:00", formatDuration(0L))
        assertEquals("0:00", formatDuration(-5_000L))
        assertEquals("0:09", formatDuration(9_500L))
        assertEquals("3:45", formatDuration(225_000L))
        assertEquals("61:02", formatDuration(3_662_000L))
    }

    @Test
    fun formatTotalDurationGerman_formatsRangesCorrectly() {
        assertEquals("", formatTotalDurationGerman(0L))
        assertEquals("", formatTotalDurationGerman(-1_000L))
        assertEquals("< 1 Min.", formatTotalDurationGerman(45_000L))
        assertEquals("42 Min.", formatTotalDurationGerman(42 * 60_000L))
        assertEquals("2 Std.", formatTotalDurationGerman(120 * 60_000L))
        assertEquals("3 Std. 24 Min.", formatTotalDurationGerman((3 * 60 + 24) * 60_000L))
    }
}
