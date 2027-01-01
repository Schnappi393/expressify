package com.spotify.expressive.domain.transfer

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/**
 * Liest eine Textdatei, ohne dass jemand ihren Zeichensatz angeben muss: UTF-8 und UTF-16 (mit oder ohne Kennung am
 * Anfang), sonst Windows-1252. `null`, wenn es gar kein Text ist, etwa eine Excel-Mappe oder ein Bild.
 */
fun decodeText(bytes: ByteArray): String? {
    val text = when {
        bytes.startsWith(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        bytes.startsWith(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        bytes.startsWith(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        else -> {
            val utf16 = utf16WithoutMark(bytes)
            when {
                utf16 != null -> String(bytes, utf16)
                bytes.any { it == ZERO } -> return null
                else -> strictUtf8(bytes) ?: String(bytes, WINDOWS_1252)
            }
        }
    }
    return text.removePrefix(BYTE_ORDER_MARK)
}

/** In UTF-16 ist bei lateinischem Text jedes zweite Byte null, und zwar immer dieselbe Hälfte. */
private fun utf16WithoutMark(bytes: ByteArray): Charset? {
    val sample = minOf(bytes.size, SAMPLE_SIZE) / 2 * 2
    if (sample < 4 || bytes.size % 2 != 0) return null
    val half = sample / 2
    val zerosFirst = (0 until sample step 2).count { bytes[it] == ZERO }
    val zerosSecond = (1 until sample step 2).count { bytes[it] == ZERO }
    return when {
        zerosSecond > half * 0.4 && zerosFirst < half * 0.05 -> Charsets.UTF_16LE
        zerosFirst > half * 0.4 && zerosSecond < half * 0.05 -> Charsets.UTF_16BE
        else -> null
    }
}

private fun strictUtf8(bytes: ByteArray): String? = try {
    // Ein eigener Decoder ersetzt fehlerhafte Stellen nicht, sondern meldet sie
    Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
} catch (_: CharacterCodingException) {
    null
}

private fun ByteArray.startsWith(vararg start: Int) =
    size >= start.size && start.indices.all { this[it] == start[it].toByte() }

private const val ZERO: Byte = 0
private const val SAMPLE_SIZE = 4_096
private const val BYTE_ORDER_MARK = "\uFEFF"
private val WINDOWS_1252: Charset = Charset.forName("windows-1252")
