package com.spotify.expressive.domain.transfer

import java.text.Normalizer

/**
 * Vergleichsform eines Titels oder Namens: klein, ohne Akzente, Apostrophe und Satzzeichen, „&“ und „und“ gleich.
 * „Glühwürmchen“ und „Gluehwuermchen“ ergeben dasselbe, ebenso „P!nk“ und „Pink“.
 */
internal fun comparisonKey(text: String): String = rawKey(text).withoutUmlautSpelling()

/** Wie [comparisonKey], zusätzlich ohne Leerzeichen: „AC/DC“ und „ACDC“ oder „R.E.M.“ und „REM“ sind dann gleich. */
internal fun compactKey(text: String): String = rawKey(text).replace(" ", "").withoutUmlautSpelling()

private fun rawKey(text: String): String {
    val decomposed = Normalizer.normalize(text.filterNot { it in APOSTROPHES }, Normalizer.Form.NFKD)
        .filterNot { it.category == CharCategory.NON_SPACING_MARK }
    val key = StringBuilder(decomposed.length)
    decomposed.forEachIndexed { index, char ->
        val followsLetter = index > 0 && decomposed[index - 1].isLetter()
        val precedesLetter = index < decomposed.lastIndex && decomposed[index + 1].isLetter()
        when {
            char.isLetterOrDigit() -> char.lowercaseChar().let { key.append(LETTER_SPELLINGS[it] ?: it) }
            char == '$' && (followsLetter || precedesLetter) -> key.append('s')
            char == '!' && followsLetter && precedesLetter -> key.append('i')
            char == '&' || char == '+' -> key.append(" and ")
            else -> key.append(' ')
        }
    }
    return key.split(' ').filter { it.isNotEmpty() }.joinToString(" ") { if (it in WORDS_FOR_AND) "and" else it }
}

private fun String.withoutUmlautSpelling() = replace("ae", "a").replace("oe", "o").replace("ue", "u")

/** 1 = gleich, 0 = nichts gemeinsam. */
internal fun similarity(a: String, b: String): Double {
    val longest = maxOf(a.length, b.length)
    return if (longest == 0) 1.0 else 1.0 - editDistance(a, b).toDouble() / longest
}

/** Wie viele Buchstaben eingefügt, gelöscht oder ersetzt werden müssen. */
internal fun editDistance(a: String, b: String): Int {
    var previous = IntArray(b.length + 1) { it }
    var current = IntArray(b.length + 1)
    for (i in 1..a.length) {
        current[0] = i
        for (j in 1..b.length) {
            val replaced = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(replaced, previous[j] + 1, current[j - 1] + 1)
        }
        val done = previous
        previous = current
        current = done
    }
    return previous[b.length]
}

private const val APOSTROPHES = "'’‘`´ʼ′"
private val WORDS_FOR_AND = setOf("und", "et", "y", "e")
private val LETTER_SPELLINGS = mapOf(
    'ß' to "ss", 'æ' to "ae", 'œ' to "oe", 'ø' to "o", 'đ' to "d", 'ð' to "d", 'þ' to "th", 'ł' to "l", 'ı' to "i",
)
