package com.spotify.expressive.ui.i18n

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CollectionStringsTest {

    private fun names(date: LocalDate) =
        ResolvedLanguage.entries.associateWith { CollectionStrings.forResolved(it).queueNameFor(date) }

    @Test
    fun queueNamesUseTheDateOfTheAppLanguage() {
        assertEquals(
            mapOf(
                ResolvedLanguage.EN to "Queue January 1",
                ResolvedLanguage.DE to "Warteschlange 1. Januar",
                ResolvedLanguage.ES to "Cola del 1 de enero",
                ResolvedLanguage.FR to "File d'attente du 1er janvier",
                ResolvedLanguage.PT to "Fila de 1º de janeiro",
                ResolvedLanguage.IT to "Coda 1° gennaio",
            ),
            names(LocalDate.of(2027, 1, 1)),
        )
        assertEquals(
            mapOf(
                ResolvedLanguage.EN to "Queue March 12",
                ResolvedLanguage.DE to "Warteschlange 12. März",
                ResolvedLanguage.ES to "Cola del 12 de marzo",
                ResolvedLanguage.FR to "File d'attente du 12 mars",
                ResolvedLanguage.PT to "Fila de 12 de março",
                ResolvedLanguage.IT to "Coda 12 marzo",
            ),
            names(LocalDate.of(2027, 3, 12)),
        )
    }

    @Test
    fun namesFromTheUserAreTakenLiterally() {
        val texts = CollectionStrings.forResolved(ResolvedLanguage.DE)
        assertEquals("„{count}“ läuft: 1 Song", texts.folderStarted("{count}", 1, shuffled = false))
        assertEquals("„{count}“ mit 2 Songs gespeichert", texts.queueSaved("{count}", 2))
    }
}
