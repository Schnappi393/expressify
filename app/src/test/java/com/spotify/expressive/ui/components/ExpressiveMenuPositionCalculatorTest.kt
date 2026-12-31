package com.spotify.expressive.ui.components

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpressiveMenuPositionCalculatorTest {

    @Test
    fun topBarAnchor_placesMenuBelowWithGapAndRightAligned() {
        val placement = ExpressiveMenuPositionCalculator.calculatePlacement(
            anchorBounds = IntRect(offset = IntOffset(920, 180), size = IntSize(110, 110)),
            windowSize = IntSize(width = 1080, height = 2200),
            popupContentSize = IntSize(width = 620, height = 740),
            statusBarTopPx = 140,
            verticalGapPx = 28,
            horizontalMarginPx = 32,
            verticalMarginPx = 32,
        )

        assertEquals(410, placement.x)
        assertEquals(318, placement.y)
        assertEquals(0f, placement.pivotY, 0.0001f)
    }

    @Test
    fun bottomAnchor_flipsMenuAboveWithoutOverlappingButton() {
        val placement = ExpressiveMenuPositionCalculator.calculatePlacement(
            anchorBounds = IntRect(offset = IntOffset(920, 1980), size = IntSize(110, 110)),
            windowSize = IntSize(width = 1080, height = 2200),
            popupContentSize = IntSize(width = 600, height = 520),
            statusBarTopPx = 140,
            verticalGapPx = 24,
            horizontalMarginPx = 32,
            verticalMarginPx = 32,
        )

        assertEquals(430, placement.x)
        assertEquals(1436, placement.y)
        assertEquals(1f, placement.pivotY, 0.0001f)
    }

    @Test
    fun oversizedMenu_neverEntersStatusBarAndRespectsHorizontalMargins() {
        val placement = ExpressiveMenuPositionCalculator.calculatePlacement(
            anchorBounds = IntRect(offset = IntOffset(10, 150), size = IntSize(100, 100)),
            windowSize = IntSize(width = 1080, height = 1000),
            popupContentSize = IntSize(width = 600, height = 980),
            statusBarTopPx = 140,
            verticalGapPx = 28,
            horizontalMarginPx = 32,
            verticalMarginPx = 32,
        )

        assertTrue("Expected x >= 32, got ${placement.x}", placement.x >= 32)
        assertTrue("Expected y >= statusBarTop + margin (172), got ${placement.y}", placement.y >= 172)
    }
}
