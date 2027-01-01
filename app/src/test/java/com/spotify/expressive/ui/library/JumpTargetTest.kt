package com.spotify.expressive.ui.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JumpTargetTest {

    @Test
    fun noJumpWhileThePlayingRowIsVisibleOrMissing() {
        assertNull(jumpTarget(emptyList(), 3..9))
        assertNull(jumpTarget(listOf(3), 3..9))
        assertNull(jumpTarget(listOf(0, 9, 50), 3..9))
        assertNull("noch nichts angeordnet", jumpTarget(listOf(5), IntRange.EMPTY))
    }

    @Test
    fun jumpGoesToTheNearestCopy() {
        assertEquals(JumpTarget(2, isAbove = true), jumpTarget(listOf(2), 3..9))
        assertEquals(JumpTarget(10, isAbove = false), jumpTarget(listOf(10), 3..9))
        assertEquals(JumpTarget(12, isAbove = false), jumpTarget(listOf(1, 12, 40), 8..11))
        assertEquals(JumpTarget(7, isAbove = true), jumpTarget(listOf(0, 7, 20), 9..12))
        assertEquals("gleich weit: nach oben", JumpTarget(5, isAbove = true), jumpTarget(listOf(5, 15), 8..12))
    }
}
