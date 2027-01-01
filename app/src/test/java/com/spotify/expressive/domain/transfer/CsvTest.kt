package com.spotify.expressive.domain.transfer

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvTest {
    private fun cells(text: String, separator: Char = ',') = parseCsv(text, separator).map { it.cells }

    @Test
    fun `alle Zeilenenden und leere Zeilen`() {
        val expected = listOf(listOf("a", "b"), listOf("c", "d"))
        listOf("a,b\nc,d", "a,b\r\nc,d\r\n", "a,b\rc,d\r", "\n\na,b\n\n  \n,\nc,d\n\n").forEach { assertEquals(it, expected, cells(it)) }
    }

    @Test
    fun `anführungszeichen schützen Trennzeichen, Zeilenumbrüche und sich selbst`() {
        assertEquals(
            listOf(listOf("Earth, Wind & Fire", "Say \"Yes\"", "zwei\nZeilen"), listOf("x", "", "z")),
            cells("\"Earth, Wind & Fire\",\"Say \"\"Yes\"\"\",\"zwei\nZeilen\"\nx,,z"),
        )
    }

    @Test
    fun `zeilennummern zählen Umbrüche in Zellen mit`() {
        assertEquals(listOf(1, 2, 4), parseCsv("a,b\n\"c\nd\",e\nf,g", ',').map { it.line })
    }

    @Test
    fun `ein verirrtes Anführungszeichen verschluckt nicht den Rest der Datei`() {
        val rows = cells("\"Weird Al,Eat It\nQueen,Innuendo\n7\" Version,x")
        assertEquals(3, rows.size)
        assertEquals(listOf("Queen", "Innuendo"), rows[1])
        assertEquals(listOf("7\" Version", "x"), rows[2])
    }

    @Test
    fun `geschriebene Tabellen kommen unverändert zurück`() {
        val rows = listOf(
            listOf("Titel", "Künstler, Gäste", "\"Zitat\""),
            listOf("=1+1", "+44", "-"),
            listOf("@home", "'n Sync", "Zeile 1\r\nZeile 2"),
            listOf(" mit Rand ", "'=x", "ä;ö\tü"),
        )
        val text = writeCsv(rows)
        assertEquals(rows, parseCsv(text, ',').map { row -> row.cells.map { it.withFormulaRestored() } })
    }

    @Test
    fun `formeln sind für Tabellenprogramme entschärft`() {
        assertEquals("'=SUM(A1),'+1,'-1,'@x,harmlos\r\n", writeCsv(listOf(listOf("=SUM(A1)", "+1", "-1", "@x", "harmlos"))))
    }
}
