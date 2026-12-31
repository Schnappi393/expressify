package com.spotify.expressive.ui.i18n

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Setzt Platzhalter ein: `"{count} Songs".fill("count" to 3)` ergibt `"3 Songs"`. */
fun String.fill(vararg values: Pair<String, Any?>): String =
    values.fold(this) { text, (name, value) -> text.replace("{$name}", value.toString()) }

/**
 * Wählt Einzahl oder Mehrzahl und setzt `{count}` ein.
 * Französisch und Portugiesisch verwenden auch bei 0 die Einzahl („0 titre“).
 */
fun ResolvedLanguage.plural(count: Int, one: String, many: String): String {
    val singular = when (this) {
        ResolvedLanguage.FR, ResolvedLanguage.PT -> count in 0..1
        else -> count == 1
    }
    return (if (singular) one else many).fill("count" to count)
}

/**
 * Schreibt ein Veröffentlichungsdatum der Web API (`2026-05-03`, `2026-05`, `2026`) in der Schreibweise
 * der App-Sprache. Unbekannte Formate bleiben unverändert.
 */
fun AppStrings.releaseDateText(raw: String?): String {
    val value = raw?.trim().orEmpty()
    val dateLocale = Locale.forLanguageTag(language.code)
    return runCatching {
        when (value.length) {
            10 -> LocalDate.parse(value).format(DateTimeFormatter.ofPattern(playerTexts.releaseDayPattern, dateLocale))
            7 -> YearMonth.parse(value).format(DateTimeFormatter.ofPattern(playerTexts.releaseMonthPattern, dateLocale))
            else -> value
        }
    }.getOrDefault(value)
}
