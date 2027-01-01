package com.spotify.expressive.data.settings

/** Liest die gespeicherte Reihenfolge; unbekannte Namen entfallen, fehlende Bereiche kommen dazu. */
internal fun decodeHomeSectionOrder(raw: String?): List<HomeSectionType> = completeHomeSectionOrder(
    raw.orEmpty().split(',').mapNotNull { name -> HomeSectionType.entries.firstOrNull { it.name == name.trim() } },
)

/**
 * Ergänzt Bereiche, die es beim Speichern der Reihenfolge noch nicht gab. Jeder landet hinter dem Bereich, der auch in der
 * Standardreihenfolge vor ihm steht, statt unbemerkt ganz unten.
 */
internal fun completeHomeSectionOrder(saved: List<HomeSectionType>): List<HomeSectionType> {
    val order = saved.distinct().toMutableList()
    HomeSectionType.entries.forEachIndexed { index, section ->
        if (section !in order) {
            val predecessor = HomeSectionType.entries.getOrNull(index - 1)
            order.add(order.indexOf(predecessor) + 1, section)
        }
    }
    return order
}
