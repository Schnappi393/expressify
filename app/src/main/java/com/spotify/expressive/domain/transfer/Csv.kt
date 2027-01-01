package com.spotify.expressive.domain.transfer

/** Eine Zeile einer Tabelle. [line] ist die Zeile in der Vorlage, in der sie beginnt, gezählt ab 1. */
internal data class CsvRow(val line: Int, val cells: List<String>)

/**
 * Liest eine Tabelle nach RFC 4180, auch mit Zeilenumbrüchen in Zellen. Leere Zeilen entfallen. Ein Anführungszeichen
 * ohne Gegenstück gilt als normales Zeichen, damit es nicht den Rest der Datei verschluckt.
 */
internal fun parseCsv(text: String, separator: Char, maxRows: Int = Int.MAX_VALUE): List<CsvRow> {
    val rows = ArrayList<CsvRow>()
    var cells = ArrayList<String>()
    val cell = StringBuilder()
    var line = 1
    var rowStart = 1
    var position = 0

    fun endRow() {
        cells += cell.toString()
        cell.setLength(0)
        if (cells.any { it.isNotBlank() }) rows += CsvRow(rowStart, cells)
        cells = ArrayList()
    }

    while (position < text.length && rows.size < maxRows) {
        val char = text[position]
        val quoted = if (char == '"' && cell.isBlank()) readQuoted(text, position, separator) else null
        when {
            quoted != null -> {
                cell.setLength(0)
                cell.append(quoted.value)
                line += quoted.lineBreaks
                position = quoted.end
            }
            char == separator -> {
                cells += cell.toString()
                cell.setLength(0)
                position++
            }
            char == '\n' || char == '\r' -> {
                endRow()
                position += if (char == '\r' && text.getOrNull(position + 1) == '\n') 2 else 1
                line++
                rowStart = line
            }
            else -> {
                cell.append(char)
                position++
            }
        }
    }
    if (rows.size < maxRows) endRow()
    return rows
}

private class QuotedCell(val value: String, val end: Int, val lineBreaks: Int)

private fun readQuoted(text: String, start: Int, separator: Char): QuotedCell? {
    val value = StringBuilder()
    var position = start + 1
    var lineBreaks = 0
    while (position < text.length) {
        val char = text[position]
        when {
            char != '"' -> {
                if (char == '\n' || (char == '\r' && text.getOrNull(position + 1) != '\n')) lineBreaks++
                if (lineBreaks > MAX_LINE_BREAKS_IN_CELL) return null
                value.append(char)
                position++
            }
            text.getOrNull(position + 1) == '"' -> {
                value.append('"')
                position += 2
            }
            else -> {
                // Geht es danach mitten im Text weiter, gehörten die beiden Anführungszeichen gar nicht zusammen
                val next = (position + 1..text.lastIndex).firstOrNull { text[it] == separator || !text[it].isWhitespace() || text[it] in "\r\n" }
                val isEnd = next == null || text[next] == separator || text[next] in "\r\n"
                return if (isEnd || lineBreaks == 0) QuotedCell(value.toString(), position + 1, lineBreaks) else null
            }
        }
    }
    return null
}

/** Schreibt eine Tabelle nach RFC 4180: Komma, CRLF, Anführungszeichen nur wo nötig. */
internal fun writeCsv(rows: List<List<String>>): String = buildString {
    rows.forEach { row ->
        row.forEachIndexed { index, cell ->
            if (index > 0) append(',')
            appendCell(cell.withoutFormula())
        }
        append("\r\n")
    }
}

private fun StringBuilder.appendCell(cell: String) {
    val needsQuotes = cell.any { it in "\",\r\n;\t" } || cell.firstOrNull()?.isWhitespace() == true || cell.lastOrNull()?.isWhitespace() == true
    if (!needsQuotes) {
        append(cell)
        return
    }
    append('"')
    cell.forEach { char -> if (char == '"') append("\"\"") else append(char) }
    append('"')
}

/** Tabellenprogramme führen Zellen mit diesem Anfang als Formel aus. Ein `'` davor macht sie zu Text. */
private fun String.withoutFormula(): String = if (FORMULA.containsMatchIn(this)) "'$this" else this

/** Gegenstück zu [withoutFormula]. Schon vorhandene `'` bleiben dadurch erhalten. */
internal fun String.withFormulaRestored(): String = if (PROTECTED_FORMULA.containsMatchIn(this)) drop(1) else this

private val FORMULA = Regex("^'*[=+\\-@]")
private val PROTECTED_FORMULA = Regex("^'+[=+\\-@]")
private const val MAX_LINE_BREAKS_IN_CELL = 20
