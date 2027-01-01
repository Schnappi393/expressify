package com.spotify.expressive.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PlaylistOrderPlanTest {

    private fun song(id: String) = Track(
        id = id,
        uri = "spotify:track:$id",
        name = id,
        artists = listOf("Band"),
        albumName = "Album",
        albumUri = null,
        imageUrl = null,
        durationMs = 1_000L,
    )

    /** „~“ steht für eine lokale Datei, „-“ für einen leeren Eintrag. */
    private fun arrangementOf(vararg entries: String) = PlaylistArrangement(
        entries.map { id ->
            when {
                id == "-" -> PlaylistEntry(uri = null)
                id.startsWith("~") -> PlaylistEntry(uri = "spotify:local:$id", isLocal = true)
                else -> PlaylistEntry(uri = "spotify:track:$id", track = song(id))
            }
        },
    )

    /** Wie Spotify es beschreibt: Der Block kommt vor den Eintrag, der jetzt an `insertBefore` steht, sonst ans Ende. */
    private fun MutableList<Int>.applyLikeSpotify(move: BlockMove) {
        val block = subList(move.start, move.start + move.length).toList()
        val next = getOrNull(move.insertBefore)
        assertFalse("in sich selbst verschoben: $move", next in block)
        removeAll(block)
        addAll(next?.let(::indexOf) ?: size, block)
    }

    private fun run(moves: List<BlockMove>, size: Int): List<Int> =
        MutableList(size) { it }.apply { moves.forEach { applyLikeSpotify(it) } }

    private fun randomOrder(random: Random, size: Int): List<Int> {
        val places = List(size) { it }
        if (size < 2 || random.nextBoolean()) return places.shuffled(random)
        // Wie im echten Leben: große zusammenhängende Stücke in anderer Reihenfolge
        val cuts = List(random.nextInt(1, 8)) { random.nextInt(size) }.sorted()
        return (listOf(0) + cuts + size).zipWithNext { from, to -> places.subList(from, to) }.shuffled(random).flatten()
    }

    /** Blöcke, die nicht zur längsten schon richtig geordneten Kette gehören, langsam und einfach gezählt. */
    private fun blocksToMove(order: List<Int>): Int {
        val targets = IntArray(order.size).also { order.forEachIndexed { target, place -> it[place] = target } }
        val starts = targets.indices.filter { it == 0 || targets[it] != targets[it - 1] + 1 }
        val longest = IntArray(starts.size)
        starts.forEachIndexed { block, start ->
            longest[block] = 1 + ((0 until block).filter { targets[starts[it]] < targets[start] }.maxOfOrNull { longest[it] } ?: 0)
        }
        return starts.size - (longest.maxOrNull() ?: 0)
    }

    @Test
    fun anyOrderIsReachedWithoutMovingMoreBlocksThanNecessary() {
        val random = Random(15)
        repeat(3_000) {
            val order = randomOrder(random, size = random.nextInt(0, 60))
            val moves = planBlockMoves(order)
            assertEquals(order, run(moves, order.size))
            assertTrue("$order: $moves", moves.size <= blocksToMove(order))
        }
    }

    @Test
    fun movedListMatchesSpotifysDescription() {
        val random = Random(3)
        repeat(1_000) {
            val size = random.nextInt(1, 20)
            val start = random.nextInt(size)
            val length = random.nextInt(1, size - start + 1)
            val insertBefore = ((0..start) + (start + length..size)).random(random)
            val list = List(size) { it }
            val move = BlockMove(start, length, insertBefore)
            if (insertBefore != start) {
                assertEquals("$move", list.toMutableList().apply { applyLikeSpotify(move) }, list.moved(move))
            }
        }
    }

    @Test
    fun sortedListNeedsNoStepAndOneStrayBlockOnlyOne() {
        assertEquals(emptyList<BlockMove>(), planBlockMoves(List(100) { it }))
        assertEquals(emptyList<BlockMove>(), planBlockMoves(emptyList()))
        // Die letzten zwei nach vorn
        assertEquals(listOf(BlockMove(start = 98, length = 2, insertBefore = 0)), planBlockMoves(listOf(98, 99) + List(98) { it }))
        // Der erste ans Ende
        assertEquals(listOf(BlockMove(start = 0, length = 1, insertBefore = 100)), planBlockMoves(List(99) { it + 1 } + 0))
    }

    @Test
    fun reversedListIsReachedOneByOne() {
        val order = List(50) { 49 - it }
        val moves = planBlockMoves(order)
        assertEquals(order, run(moves, 50))
        assertEquals(49, moves.size)
    }

    @Test
    fun thousandSongsArePlannedQuickly() {
        val order = List(1_000) { it }.shuffled(Random(1))
        planBlockMoves(order) // Anlaufen lassen
        val startNs = System.nanoTime()
        val moves = planBlockMoves(order)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000
        assertEquals(order, run(moves, 1_000))
        assertTrue("$elapsedMs ms", elapsedMs < 1_000)
    }

    @Test
    fun hiddenEntriesKeepTheirOrderAtTheEnd() {
        val arrangement = arrangementOf("c", "~lokal", "a", "-", "b", "a")
        val plan = planPlaylistOrder("p", arrangement) { songs -> songs.indices.sortedBy { songs[it].name } }
        val sorted = arrangementOf("a", "a", "b", "c", "~lokal", "-").uris
        assertEquals(sorted, plan.targetUris)
        assertEquals(listOf("a", "a", "b", "c"), plan.sortedTracks.map { it.id })
        assertEquals(sorted, plan.moves.fold(arrangement.uris) { uris, move -> uris.moved(move) })
        assertFalse(plan.isAlreadySorted)
    }

    @Test
    fun hiddenEntriesInBetweenDoNotCountAsUnsorted() {
        val plan = planPlaylistOrder("p", arrangementOf("a", "~lokal", "b")) { it.indices.toList() }
        assertTrue(plan.isAlreadySorted)
    }

    @Test
    fun copiesOfASongMoveIndependently() {
        val arrangement = arrangementOf("x", "a", "x", "b", "x")
        val order = listOf(4, 1, 3, 2, 0)
        val plan = planPlaylistOrder("p", arrangement, order)
        assertEquals(order, run(plan.moves, 5))
        assertEquals(arrangementOf("x", "a", "b", "x", "x").uris, plan.targetUris)
    }

    @Test
    fun stoppedSortingCanBeFinishedFromWhereItStands() {
        val random = Random(8)
        repeat(300) {
            val entries = List(random.nextInt(2, 30)) { "s${random.nextInt(12)}" }
            val plan = planPlaylistOrder("p", arrangementOf(*entries.toTypedArray())) { it.indices.shuffled(random) }
            val halfway = plan.moves.take(random.nextInt(plan.moves.size + 1)).fold(plan.arrangement.uris) { uris, move -> uris.moved(move) }
            val rest = planBlockMoves(orderTowards(halfway, plan.targetUris)!!)
            assertEquals(plan.targetUris, rest.fold(halfway) { uris, move -> uris.moved(move) })
        }
    }

    @Test
    fun otherSongsHaveNoCommonOrder() {
        assertNull(orderTowards(listOf("a", "b"), listOf("a", "c")))
        assertNull(orderTowards(listOf("a", "b"), listOf("a", "a")))
        assertNull(orderTowards(listOf("a"), listOf("a", "a")))
        assertEquals(listOf(1, 0, 2), orderTowards(listOf(null, "a", null), listOf("a", null, null)))
    }

    @Test
    fun placesCountHiddenEntries() {
        val arrangement = arrangementOf("a", "~lokal", "b", "-")
        assertEquals(listOf(0, 2), arrangement.shownPositions)
        assertEquals(listOf(1, 3), arrangement.hiddenPositions)
        assertEquals(2, arrangement.insertPosition(1))
        assertEquals("hinter allem", 4, arrangement.insertPosition(2))
        assertEquals(
            arrangementOf("a", "~lokal", "c", "b", "-").uris,
            arrangement.withInserted(2, PlaylistEntry("spotify:track:c", track = song("c"))).uris,
        )
    }
}
