package com.spotify.expressive.data.settings

import com.spotify.expressive.data.settings.HomeSectionType.CONTINUE_LISTENING
import com.spotify.expressive.data.settings.HomeSectionType.NEW_RELEASES
import com.spotify.expressive.data.settings.HomeSectionType.PLAYLISTS
import com.spotify.expressive.data.settings.HomeSectionType.PODCASTS
import com.spotify.expressive.data.settings.HomeSectionType.RECENTLY_PLAYED
import com.spotify.expressive.data.settings.HomeSectionType.SMART_MIXES
import com.spotify.expressive.data.settings.HomeSectionType.TOP_TRACKS
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeSectionOrderTest {

    @Test
    fun nothingSavedGivesTheDefaultOrder() {
        assertEquals(HomeSectionType.entries, decodeHomeSectionOrder(null))
        assertEquals(HomeSectionType.entries, decodeHomeSectionOrder(""))
    }

    @Test
    fun defaultOrderSavedByTheOldVersionGetsTheNewSectionInItsPlace() {
        // So hat 1.10.12 die Standardreihenfolge gespeichert
        val saved = "CONTINUE_LISTENING,RECENTLY_PLAYED,TOP_TRACKS,PODCASTS,SMART_MIXES,PLAYLISTS"
        assertEquals(HomeSectionType.entries, decodeHomeSectionOrder(saved))
    }

    @Test
    fun ownOrderFromTheOldVersionStaysAndTheNewSectionFollowsRecentlyPlayed() {
        val saved = "PLAYLISTS,RECENTLY_PLAYED,SMART_MIXES,CONTINUE_LISTENING,PODCASTS,TOP_TRACKS"
        assertEquals(
            listOf(PLAYLISTS, RECENTLY_PLAYED, NEW_RELEASES, SMART_MIXES, CONTINUE_LISTENING, PODCASTS, TOP_TRACKS),
            decodeHomeSectionOrder(saved),
        )
    }

    @Test
    fun movedNewSectionKeepsItsPlace() {
        val order = listOf(NEW_RELEASES, PLAYLISTS, RECENTLY_PLAYED, SMART_MIXES, CONTINUE_LISTENING, PODCASTS, TOP_TRACKS)
        assertEquals(order, decodeHomeSectionOrder(order.joinToString(",") { it.name }))
        assertEquals(order, completeHomeSectionOrder(order))
    }

    @Test
    fun unknownAndRepeatedNamesDoNotBreakTheOrder() {
        val order = decodeHomeSectionOrder(" PLAYLISTS ,GIBT_ES_NICHT,PLAYLISTS,,TOP_TRACKS")
        assertEquals(HomeSectionType.entries.toSet(), order.toSet())
        assertEquals(HomeSectionType.entries.size, order.size)
        assertEquals(listOf(PLAYLISTS, TOP_TRACKS), order.filter { it == PLAYLISTS || it == TOP_TRACKS })
    }
}
