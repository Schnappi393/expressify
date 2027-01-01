package com.spotify.expressive.domain.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.charset.Charset

class TextDecodingTest {
    private val text = "Ällä – Sólo una vez más\r\n東京ノイズ – Glühwürmchen €"

    private fun bytes(vararg start: Int, rest: ByteArray = ByteArray(0)) = ByteArray(start.size) { start[it].toByte() } + rest

    @Test
    fun `utf-8 mit und ohne Kennung`() {
        assertEquals(text, decodeText(text.toByteArray()))
        assertEquals(text, decodeText(bytes(0xEF, 0xBB, 0xBF, rest = text.toByteArray())))
        assertEquals("", decodeText(ByteArray(0)))
    }

    @Test
    fun `utf-16 mit Kennung in beiden Reihenfolgen`() {
        assertEquals(text, decodeText(bytes(0xFF, 0xFE, rest = text.toByteArray(Charsets.UTF_16LE))))
        assertEquals(text, decodeText(bytes(0xFE, 0xFF, rest = text.toByteArray(Charsets.UTF_16BE))))
    }

    @Test
    fun `utf-16 ohne Kennung verraten die Nullbytes`() {
        val list = "Queen - Bohemian Rhapsody\nABBA - Waterloo\n"
        assertEquals(list, decodeText(list.toByteArray(Charsets.UTF_16LE)))
        assertEquals(list, decodeText(list.toByteArray(Charsets.UTF_16BE)))
    }

    @Test
    fun `alte Windows-Dateien mit Umlauten`() {
        val list = "Künstler;Titel\r\nDie Ärzte;Männer sind Schweine – Café „Zürich“ €"
        assertEquals(list, decodeText(list.toByteArray(Charset.forName("windows-1252"))))
    }

    @Test
    fun `bilder und Excel-Dateien sind kein Text`() {
        assertNull(decodeText(bytes(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x06, 0x00, 0x08, 0x00, 0x00, 0x00, 0x21, 0x00, 0x41, 0x37)))
        assertNull(decodeText(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52)))
    }
}
