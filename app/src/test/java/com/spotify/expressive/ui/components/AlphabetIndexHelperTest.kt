package com.spotify.expressive.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlphabetIndexHelperTest {

    @Test
    fun normalizedInitial_handlesDiacriticsPunctuationAndDigits() {
        assertEquals('A', AlphabetIndexHelper.normalizedInitial("Äpfel"))
        assertEquals('E', AlphabetIndexHelper.normalizedInitial("  \"Été\""))
        assertEquals('O', AlphabetIndexHelper.normalizedInitial("Öffnen"))
        assertEquals('#', AlphabetIndexHelper.normalizedInitial("99 Luftballons"))
        assertEquals('#', AlphabetIndexHelper.normalizedInitial("!!!"))
        assertEquals('Z', AlphabetIndexHelper.normalizedInitial("zucker"))
    }

    @Test
    fun buildFirstIndexMap_respectsOffsetAndFirstOccurrence() {
        val labels = listOf("Alpha", "Abend", "Berlin", "123", "Zorro")
        val map = AlphabetIndexHelper.buildFirstIndexMap(labels, indexOffset = 2)
        assertEquals(2, map['A'])
        assertEquals(4, map['B'])
        assertEquals(5, map['#'])
        assertEquals(6, map['Z'])
    }

    @Test
    fun buildFirstIndexMap_respectsGridColumns() {
        val labels = listOf("Alpha", "Beta", "Gamma", "Delta", "Epsilon")
        val map = AlphabetIndexHelper.buildFirstIndexMap(labels, indexOffset = 3, gridColumns = 2)
        assertEquals(3, map['A'])
        assertEquals(3, map['B'])
        assertEquals(4, map['G'])
        assertEquals(4, map['D'])
        assertEquals(5, map['E'])
    }

    @Test
    fun resolveNearestTargetIndex_fallsBackToClosestLetter() {
        val map = mapOf('A' to 1, 'D' to 10, 'M' to 25)
        assertEquals(10, AlphabetIndexHelper.resolveNearestTargetIndex('D', map))
        assertEquals(1, AlphabetIndexHelper.resolveNearestTargetIndex('B', map))
        assertEquals(10, AlphabetIndexHelper.resolveNearestTargetIndex('C', map))
        assertEquals(25, AlphabetIndexHelper.resolveNearestTargetIndex('Z', map))
    }

    @Test
    fun computeScrollFraction_handlesTopMiddleAndBottomIncludingTallHeader() {
        val topVisible = listOf(
            AlphabetIndexHelper.VisibleItemMetric(index = 0, offset = 0, size = 400),
            AlphabetIndexHelper.VisibleItemMetric(index = 1, offset = 410, size = 100),
            AlphabetIndexHelper.VisibleItemMetric(index = 2, offset = 520, size = 100),
        )
        assertEquals(
            0f,
            AlphabetIndexHelper.computeScrollFraction(
                firstVisibleItemIndex = 0,
                firstVisibleItemScrollOffset = 0,
                totalItemsCount = 20,
                contentViewportHeight = 620,
                mainAxisItemSpacing = 10,
                canScrollBackward = false,
                canScrollForward = true,
                visibleItems = topVisible,
            ),
            0.0001f,
        )

        val midVisible = (7..12).mapIndexed { i, idx ->
            AlphabetIndexHelper.VisibleItemMetric(index = idx, offset = i * 110, size = 100)
        }
        val midFraction = AlphabetIndexHelper.computeScrollFraction(
            firstVisibleItemIndex = 7,
            firstVisibleItemScrollOffset = 0,
            totalItemsCount = 20,
            contentViewportHeight = 660,
            mainAxisItemSpacing = 10,
            canScrollBackward = true,
            canScrollForward = true,
            visibleItems = midVisible,
        )
        assertTrue("Expected mid fraction near 0.5, got $midFraction", midFraction in 0.45f..0.55f)

        assertEquals(
            1f,
            AlphabetIndexHelper.computeScrollFraction(
                firstVisibleItemIndex = 14,
                firstVisibleItemScrollOffset = 0,
                totalItemsCount = 20,
                contentViewportHeight = 660,
                mainAxisItemSpacing = 10,
                canScrollBackward = true,
                canScrollForward = false,
                visibleItems = midVisible,
            ),
            0.0001f,
        )
    }

    @Test
    fun computeProportionalTarget_returnsEndpointsAndSmoothIntermediateOffset() {
        assertEquals(0 to 0, AlphabetIndexHelper.computeProportionalTarget(0f, 100, 10f, 120f))
        assertEquals(99 to 0, AlphabetIndexHelper.computeProportionalTarget(1f, 100, 10f, 120f))

        val (midIdx, midOffset) = AlphabetIndexHelper.computeProportionalTarget(0.5f, 101, 11f, 100f)
        assertEquals(45, midIdx)
        assertEquals(0, midOffset)

        val (subIdx, subOffset) = AlphabetIndexHelper.computeProportionalTarget(0.505f, 101, 11f, 100f)
        assertEquals(45, subIdx)
        assertTrue("Expected positive sub-item offset, got $subOffset", subOffset > 0)
    }

    @Test
    fun computePixelScrollFraction_isStrictlyMonotonicAcrossTallHeaderBoundary() {
        val headerStep = 950f
        val rowStep = 180f
        val viewport = 1200
        val totalItems = 21

        val top = AlphabetIndexHelper.computePixelScrollFraction(
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffset = 0,
            totalItemsCount = totalItems,
            contentViewportHeight = viewport,
            headerStepPx = headerStep,
            rowStepPx = rowStep,
            canScrollBackward = false,
            canScrollForward = true,
        )
        assertEquals(0f, top, 0.0001f)

        val nearHeaderEnd = AlphabetIndexHelper.computePixelScrollFraction(
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffset = 940,
            totalItemsCount = totalItems,
            contentViewportHeight = viewport,
            headerStepPx = headerStep,
            rowStepPx = rowStep,
            canScrollBackward = true,
            canScrollForward = true,
        )
        val firstRowStart = AlphabetIndexHelper.computePixelScrollFraction(
            firstVisibleItemIndex = 1,
            firstVisibleItemScrollOffset = 0,
            totalItemsCount = totalItems,
            contentViewportHeight = viewport,
            headerStepPx = headerStep,
            rowStepPx = rowStep,
            canScrollBackward = true,
            canScrollForward = true,
        )
        val midList = AlphabetIndexHelper.computePixelScrollFraction(
            firstVisibleItemIndex = 10,
            firstVisibleItemScrollOffset = 0,
            totalItemsCount = totalItems,
            contentViewportHeight = viewport,
            headerStepPx = headerStep,
            rowStepPx = rowStep,
            canScrollBackward = true,
            canScrollForward = true,
        )
        val bottom = AlphabetIndexHelper.computePixelScrollFraction(
            firstVisibleItemIndex = 15,
            firstVisibleItemScrollOffset = 0,
            totalItemsCount = totalItems,
            contentViewportHeight = viewport,
            headerStepPx = headerStep,
            rowStepPx = rowStep,
            canScrollBackward = true,
            canScrollForward = false,
        )

        assertTrue("Expected nearHeaderEnd > top", nearHeaderEnd > top)
        assertTrue("Expected firstRowStart >= nearHeaderEnd without jump", firstRowStart >= nearHeaderEnd)
        assertTrue("Boundary delta should stay tiny, got ${firstRowStart - nearHeaderEnd}", (firstRowStart - nearHeaderEnd) < 0.01f)
        assertTrue("Expected midList > firstRowStart", midList > firstRowStart)
        assertEquals(1f, bottom, 0.0001f)
    }

    @Test
    fun computePixelScrollTarget_invertsFractionSmoothlyAcrossHeaderBoundary() {
        val headerStep = 950f
        val rowStep = 180f
        val viewport = 1200
        val totalItems = 21

        assertEquals(0 to 0, AlphabetIndexHelper.computePixelScrollTarget(0f, totalItems, viewport, headerStep, rowStep))
        assertEquals(20 to 0, AlphabetIndexHelper.computePixelScrollTarget(1f, totalItems, viewport, headerStep, rowStep))

        val cases = listOf(0 to 200, 0 to 900, 1 to 50, 5 to 90, 12 to 140)
        for ((expectedIdx, expectedOffset) in cases) {
            val fraction = AlphabetIndexHelper.computePixelScrollFraction(
                firstVisibleItemIndex = expectedIdx,
                firstVisibleItemScrollOffset = expectedOffset,
                totalItemsCount = totalItems,
                contentViewportHeight = viewport,
                headerStepPx = headerStep,
                rowStepPx = rowStep,
                canScrollBackward = true,
                canScrollForward = true,
            )
            val (actualIdx, actualOffset) = AlphabetIndexHelper.computePixelScrollTarget(
                fraction = fraction,
                totalItemsCount = totalItems,
                contentViewportHeight = viewport,
                headerStepPx = headerStep,
                rowStepPx = rowStep,
            )
            assertEquals("Index mismatch for ($expectedIdx, $expectedOffset)", expectedIdx, actualIdx)
            assertTrue(
                "Offset mismatch for ($expectedIdx, $expectedOffset): got $actualOffset",
                kotlin.math.abs(expectedOffset - actualOffset) <= 1,
            )
        }
    }
}
