package com.spotify.expressive.ui.library

import java.text.Normalizer
import java.util.Locale

private val DIACRITICS = Regex("""\p{Mn}+""")

/** Vergleichsschlüssel für Namen: ohne Groß-/Kleinschreibung und Akzente, damit „Übung“ bei U statt hinter Z steht. */
internal fun nameSortKey(raw: String): String {
    val lower = raw.trim().lowercase(Locale.ROOT)
    if (lower.all { it.code < 128 }) return lower
    return Normalizer.normalize(lower, Normalizer.Form.NFD).replace(DIACRITICS, "").replace("ß", "ss")
}
