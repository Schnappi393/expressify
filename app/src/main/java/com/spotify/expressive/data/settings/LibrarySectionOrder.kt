package com.spotify.expressive.data.settings

/**
 * Liest die gespeicherte Reihenfolge der Bibliotheksbereiche. Bereiche, die erst mit einem Update dazukamen, rücken
 * direkt hinter ihren Vorgänger in der Standardreihenfolge, statt am Ende unterzugehen.
 */
internal fun decodeLibrarySectionOrder(raw: String?): List<LibrarySectionType> {
    val defaults = LibrarySectionType.entries
    val order = raw.orEmpty().split(',')
        .mapNotNull { token -> defaults.firstOrNull { it.name == token.trim() } }
        .distinct()
        .toMutableList()
    if (order.isEmpty()) return defaults
    defaults.forEachIndexed { index, section ->
        if (section !in order) order.add(if (index == 0) 0 else order.indexOf(defaults[index - 1]) + 1, section)
    }
    return order
}
