package com.spotify.expressive.ui.library

import org.junit.Assert.assertEquals
import org.junit.Test

class NameSortKeyTest {

    @Test
    fun umlautsAndAccentsSortWithTheirBaseLetter() {
        val names = listOf("Zug", "ü30", "Ärger", "berlin", "Étoile", "Straße", "Strasse 2", "夜")
        assertEquals(
            listOf("Ärger", "berlin", "Étoile", "Straße", "Strasse 2", "ü30", "Zug", "夜"),
            names.sortedBy(::nameSortKey),
        )
    }
}
