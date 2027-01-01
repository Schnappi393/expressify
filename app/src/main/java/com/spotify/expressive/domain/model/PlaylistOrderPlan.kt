package com.spotify.expressive.domain.model

/**
 * Setzt [length] Einträge ab [start] vor den Platz [insertBefore]. Wie bei Spotify gelten alle Plätze vor dem
 * Herausnehmen; ans Ende kommt ein Block mit der Länge der Liste als [insertBefore].
 */
data class BlockMove(val start: Int, val length: Int, val insertBefore: Int)

/** Berechneter Weg von der jetzigen Anordnung einer Playlist zu einer neuen Reihenfolge. */
data class PlaylistOrderPlan(
    val playlistId: String,
    val arrangement: PlaylistArrangement,
    /** Jetzige Plätze in der neuen Reihenfolge. */
    val order: List<Int>,
    val moves: List<BlockMove>,
) {
    /** So stehen die Einträge am Ende in der Playlist. */
    val targetUris: List<String?> get() = order.map { arrangement.entries[it].uri }

    /** Die angezeigten Songs in der neuen Reihenfolge. */
    val sortedTracks: List<Track> get() = order.mapNotNull { arrangement.entries[it].track }

    /** An den angezeigten Songs ändert sich nichts. */
    val isAlreadySorted: Boolean get() = order.filter { arrangement.entries[it].track != null } == arrangement.shownPositions
}

/**
 * Plant die Reihenfolge, die [sortedIndices] für die angezeigten Songs liefert. Lokale Dateien und leere Einträge
 * lassen sich nicht einsortieren: Sie behalten ihre Reihenfolge und kommen ans Ende.
 */
fun planPlaylistOrder(
    playlistId: String,
    arrangement: PlaylistArrangement,
    sortedIndices: (List<Track>) -> List<Int>,
): PlaylistOrderPlan {
    val shown = arrangement.shownPositions
    val order = sortedIndices(shown.mapNotNull { arrangement.entries[it].track }).map { shown[it] }
    return planPlaylistOrder(playlistId, arrangement, order + arrangement.hiddenPositions)
}

fun planPlaylistOrder(playlistId: String, arrangement: PlaylistArrangement, order: List<Int>): PlaylistOrderPlan =
    PlaylistOrderPlan(playlistId, arrangement, order, planBlockMoves(order))

/**
 * Jetzige Plätze der Einträge von [current] in der Reihenfolge [target]; `null`, wenn nicht genau dieselben Einträge
 * darin stehen. So lässt sich eine angehaltene Sortierung bis zum selben Ziel fortsetzen.
 */
fun <T> orderTowards(current: List<T>, target: List<T>): List<Int>? {
    if (current.size != target.size) return null
    val places = HashMap<T, ArrayDeque<Int>>()
    current.forEachIndexed { place, entry -> places.getOrPut(entry) { ArrayDeque() }.addLast(place) }
    return target.map { entry -> places[entry]?.removeFirstOrNull() ?: return null }
}

/** Die Liste nach der Verschiebung [move]. */
fun <T> List<T>.moved(move: BlockMove): List<T> {
    val end = move.start + move.length
    val rest = subList(0, move.start) + subList(end, size)
    val target = if (move.insertBefore > move.start) move.insertBefore - move.length else move.insertBefore
    return rest.subList(0, target) + subList(move.start, end) + rest.subList(target, rest.size)
}

/**
 * Möglichst wenige Verschiebungen, die eine Liste in die Reihenfolge [order] bringen; `order[k]` ist der jetzige Platz
 * des Eintrags, der am Ende an Platz k steht. Gerechnet wird nur mit Plätzen, weil ein Song mehrfach vorkommen kann.
 *
 * Was jetzt und am Ende direkt aufeinanderfolgt, bildet einen Block. Die längste Kette von Blöcken, die schon in der
 * richtigen Reihenfolge stehen, bleibt liegen; jeder andere Block kommt direkt hinter seinen Vorgänger.
 */
fun planBlockMoves(order: List<Int>): List<BlockMove> {
    val size = order.size
    val targets = IntArray(size)
    order.forEachIndexed { target, place -> targets[place] = target }

    val stays = targetsThatStay(targets)
    val moves = mutableListOf<BlockMove>()
    var target = 0
    while (target < size) {
        if (stays[target]) {
            target++
            continue
        }
        // Was inzwischen hintereinander steht, wandert gemeinsam
        val start = targets.indexOf(target)
        var length = 1
        while (start + length < size && targets[start + length] == target + length && !stays[target + length]) length++
        val insertBefore = if (target == 0) 0 else targets.indexOf(target - 1) + 1
        if (insertBefore != start) {
            val move = BlockMove(start, length, insertBefore)
            targets.move(move)
            moves += move
        }
        target += length
    }
    return moves
}

private fun IntArray.move(move: BlockMove) {
    val end = move.start + move.length
    val block = copyOfRange(move.start, end)
    if (move.insertBefore > move.start) {
        copyInto(this, destinationOffset = move.start, startIndex = end, endIndex = move.insertBefore)
        block.copyInto(this, destinationOffset = move.insertBefore - move.length)
    } else {
        copyInto(this, destinationOffset = move.insertBefore + move.length, startIndex = move.insertBefore, endIndex = move.start)
        block.copyInto(this, destinationOffset = move.insertBefore)
    }
}

/**
 * Zielplätze, deren Einträge liegen bleiben: die aufsteigende Kette mit den meisten Blöcken, denn jeder andere Block
 * kostet einen Schritt. Bei gleich vielen zählt die mit mehr Einträgen. [targets] nennt zu jedem Platz den Zielplatz.
 */
private fun targetsThatStay(targets: IntArray): BooleanArray {
    val size = targets.size
    val starts = targets.indices.filter { it == 0 || targets[it] != targets[it - 1] + 1 }
    val ends = starts.drop(1) + size
    val previous = IntArray(starts.size) { NONE }

    // Fenwick-Baum über die Zielplätze: beste Kette unter allen Blöcken, deren Ziel weiter vorn liegt
    val bestValue = LongArray(size + 1)
    val bestBlock = IntArray(size + 1) { NONE }
    var lastValue = 0L
    var last = NONE
    starts.forEachIndexed { block, start ->
        var value = 0L
        var node = targets[start]
        while (node > 0) {
            if (bestValue[node] > value) {
                value = bestValue[node]
                previous[block] = bestBlock[node]
            }
            node -= node and -node
        }
        value += ONE_BLOCK + (ends[block] - start)
        if (value > lastValue) {
            lastValue = value
            last = block
        }
        node = targets[start] + 1
        while (node <= size) {
            if (value > bestValue[node]) {
                bestValue[node] = value
                bestBlock[node] = block
            }
            node += node and -node
        }
    }

    val stays = BooleanArray(size)
    while (last != NONE) {
        for (place in starts[last] until ends[last]) stays[targets[place]] = true
        last = previous[last]
    }
    return stays
}

private const val NONE = -1

/** Ein Block mehr wiegt immer schwerer als jede Zahl von Einträgen. */
private const val ONE_BLOCK = 1L shl 32
