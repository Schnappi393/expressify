package com.spotify.expressive.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutTest {

    @Test
    fun compactPhoneUsesBottomBarAndSinglePane() {
        val info = computeAdaptiveLayout(412)
        assertEquals(WindowWidthClass.COMPACT, info.widthClass)
        assertFalse(info.useNavigationRail)
        assertFalse(info.useTwoPaneDetail)
        assertEquals(2, info.libraryGridColumns)
    }

    @Test
    fun mediumFoldableUsesRailAndOptionalTwoPane() {
        val smallMedium = computeAdaptiveLayout(650)
        assertEquals(WindowWidthClass.MEDIUM, smallMedium.widthClass)
        assertTrue(smallMedium.useNavigationRail)
        assertFalse(smallMedium.useTwoPaneDetail)
        assertEquals(3, smallMedium.libraryGridColumns)

        val largeMedium = computeAdaptiveLayout(760)
        assertTrue(largeMedium.useTwoPaneDetail)
    }

    @Test
    fun expandedTabletUsesRailTwoPaneAndFourColumns() {
        val info = computeAdaptiveLayout(1024)
        assertEquals(WindowWidthClass.EXPANDED, info.widthClass)
        assertTrue(info.useNavigationRail)
        assertTrue(info.useTwoPaneDetail)
        assertEquals(4, info.libraryGridColumns)
    }
}
