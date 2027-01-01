package com.spotify.expressive.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NewReleasesStateTest {

    private val today = LocalDate.of(2026, 12, 11)
    private val hour = 60L * 60L * 1000L
    private val now = 1_000_000L * hour

    private fun album(
        id: String,
        date: String?,
        name: String = "Name $id",
        artist: String = "Mira Sol",
        type: String = "single",
        tracks: Int = 1,
    ) = Album(
        id = id,
        uri = "spotify:album:$id",
        name = name,
        artists = listOf(artist),
        imageUrl = null,
        releaseYear = date?.take(4),
        totalTracks = tracks,
        albumType = type,
        releaseDate = date,
    )

    private fun stateWith(vararg albums: Album) =
        NewReleasesState(artists = listOf(FollowedArtistReleases("a", checkedAt = now, releases = albums.toList())))

    private fun NewReleasesState.visibleIds(day: LocalDate = today) = visibleReleases(day).map { it.id }

    /** Zustand mit bereits einmal geprüften Künstlern und eingeschalteten Benachrichtigungen. */
    private fun watching(vararg artistIds: String, since: LocalDate = today.minusDays(30)) = NewReleasesState(
        artists = artistIds.map { FollowedArtistReleases(it, checkedAt = now - 24 * hour) },
        notifySince = since,
    )

    // Datum

    @Test
    fun readsDatesOfEveryPrecision() {
        assertEquals(LocalDate.of(2026, 5, 3), releaseDay("2026-05-03"))
        assertEquals(LocalDate.of(2026, 5, 1), releaseDay("2026-05"))
        assertEquals(LocalDate.of(2026, 1, 1), releaseDay("2026"))
    }

    @Test
    fun unusableDatesAreIgnored() {
        listOf(null, "", "0000-00-00", "2026-13-01", "2026-02-30", "bald", "2026-05-03-01").forEach {
            assertNull("$it", releaseDay(it))
        }
    }

    // Anzeige

    @Test
    fun showsTheLastNinetyDaysNewestFirst() {
        val state = stateWith(
            album("alt", "2026-09-11"),
            album("grenze", "2026-09-12"),
            album("heute", "2026-12-11"),
            album("mitte", "2026-11-01"),
        )
        assertEquals(listOf("heute", "mitte", "grenze"), state.visibleIds())
    }

    @Test
    fun futureReleasesAppearOnTheirDay() {
        val state = stateWith(album("bald", "2026-12-12"), album("da", "2026-12-10"))
        assertEquals(listOf("da"), state.visibleIds())
        assertEquals(listOf("bald", "da"), state.visibleIds(today.plusDays(1)))
    }

    @Test
    fun impreciseDatesNeverCountAsNewerThanTheySurelyAre() {
        val state = stateWith(
            album("jahr", "2026"),
            album("monat", "2026-11"),
            album("naechstes", "2027"),
            album("tag", "2026-11-02"),
            album("ohne", null),
        )
        assertEquals(listOf("tag", "monat"), state.visibleIds())
        // Im neuen Jahr zählt auch die reine Jahresangabe
        assertEquals(listOf("naechstes", "tag", "monat"), state.visibleIds(LocalDate.of(2027, 1, 5)))
    }

    @Test
    fun severalEditionsAppearOnceWithTheMostCompleteOne() {
        val state = stateWith(
            album("clean", "2026-12-01", name = "Nachtzug", type = "album", tracks = 11),
            album("explicit", "2026-12-01", name = " nachtzug ", type = "album", tracks = 12),
            album("frueher", "2026-11-20", name = "NACHTZUG", type = "album", tracks = 20),
        )
        assertEquals(listOf("explicit"), state.visibleIds())
    }

    @Test
    fun sameNameOfAnotherKindOrArtistIsNotADuplicate() {
        val state = stateWith(
            album("single", "2026-11-01", name = "Nachtzug"),
            album("album", "2026-12-01", name = "Nachtzug", type = "album", tracks = 12),
            album("fremd", "2026-10-01", name = "Nachtzug", artist = "Kilometer 48"),
        )
        assertEquals(listOf("album", "single", "fremd"), state.visibleIds())
    }

    @Test
    fun jointReleaseOfTwoFollowedArtistsAppearsOnce() {
        val joint = album("zusammen", "2026-12-01")
        val state = NewReleasesState(
            artists = listOf(
                FollowedArtistReleases("a", now, listOf(joint)),
                FollowedArtistReleases("b", now, listOf(joint)),
            ),
        )
        assertEquals(listOf("zusammen"), state.visibleIds())
    }

    // Reihenfolge der Prüfungen

    @Test
    fun longestUncheckedArtistComesFirstAndRecentOnesWait() {
        val state = NewReleasesState(
            artists = listOf(
                FollowedArtistReleases("gestern", checkedAt = now - 23 * hour),
                FollowedArtistReleases("eben", checkedAt = now - hour),
                FollowedArtistReleases("nie"),
                FollowedArtistReleases("vorgestern", checkedAt = now - 48 * hour),
            ),
        )
        val order = generateSequence(state to state.nextArtistToCheck(now)) { (current, artist) ->
            val next = current.afterFailedCheck(artist ?: return@generateSequence null, now)
            next to next.nextArtistToCheck(now)
        }.map { it.second }.toList()
        assertEquals(listOf("nie", "vorgestern", "gestern", null), order)
    }

    @Test
    fun dailyBudgetLimitsTheChecks() {
        var state = NewReleasesState(artists = List(200) { FollowedArtistReleases("a$it") })
        var checks = 0
        while (true) {
            val artist = state.nextArtistToCheck(now + checks) ?: break
            state = state.afterFailedCheck(artist, now + checks)
            checks++
        }
        assertEquals(NewReleasesState.MAX_CHECKS_PER_DAY, checks)
        // Am nächsten Tag geht es mit den noch nicht geprüften weiter
        assertEquals("a$checks", state.nextArtistToCheck(now + 24 * hour))
    }

    @Test
    fun wrongClockDoesNotBlockAnArtist() {
        val state = NewReleasesState(artists = listOf(FollowedArtistReleases("zukunft", checkedAt = now + 500 * hour)))
        assertEquals("zukunft", state.nextArtistToCheck(now))
        assertTrue(NewReleasesState(artistsLoadedAt = now + 500 * hour).isFollowListOutdated(now))
        assertFalse(NewReleasesState(pausedUntil = now + 500 * hour).isPaused(now))
    }

    @Test
    fun pauseLastsAsLongAsSpotifyAsksButAtMostOneDay() {
        val short = NewReleasesState().pausedFor(5_000L, now)
        assertTrue(short.isPaused(now + 30_000L))
        assertFalse(short.isPaused(now + 60_000L))
        val long = NewReleasesState().pausedFor(1_000 * hour, now)
        assertTrue(long.isPaused(now + 23 * hour))
        assertFalse(long.isPaused(now + 24 * hour))
    }

    // Gefolgte Künstler

    @Test
    fun unfollowedArtistsDisappearAndNewOnesStartUnchecked() {
        val kept = FollowedArtistReleases("bleibt", now, listOf(album("x", "2026-12-01")))
        val state = NewReleasesState(
            artists = listOf(kept, FollowedArtistReleases("weg", now, listOf(album("y", "2026-12-02")))),
        ).withFollowedArtists(listOf("neu", "bleibt", "neu"), now)

        assertEquals(listOf(FollowedArtistReleases("neu"), kept), state.artists)
        assertEquals(listOf("x"), state.visibleIds())
        assertFalse(state.isFollowListOutdated(now + hour))
    }

    @Test
    fun followingInTheAppTakesEffectImmediately() {
        val state = stateWith(album("x", "2026-12-01"))
        assertEquals(emptyList<String>(), state.withFollowChange("a", followed = false).visibleIds())
        assertEquals(state, state.withFollowChange("a", followed = true))
        assertEquals("b", state.withFollowChange("b", followed = true).nextArtistToCheck(now))
    }

    // Benachrichtigungen

    @Test
    fun firstCheckOfAnArtistOnlyRemembers() {
        val state = NewReleasesState(artists = listOf(FollowedArtistReleases("neu")), notifySince = today.minusDays(30))
        val (next, news) = state.afterCheck("neu", listOf(album("x", "2026-12-11")), today, now)
        assertEquals(emptyList<Album>(), news)
        assertEquals(listOf("x"), next.visibleIds())
        // Auch danach nicht, denn es ist schon bekannt
        assertEquals(emptyList<Album>(), next.afterCheck("neu", listOf(album("x", "2026-12-11")), today, now).second)
    }

    @Test
    fun newReleaseIsReportedExactlyOnce() {
        val found = listOf(album("x", "2026-12-11"))
        val (next, news) = watching("a").afterCheck("a", found, today, now)
        assertEquals(found, news)
        assertEquals(emptyList<Album>(), next.afterCheck("a", found, today.plusDays(1), now + 24 * hour).second)
    }

    @Test
    fun jointReleaseAndOtherEditionsAreReportedOnce() {
        val joint = album("x", "2026-12-11", name = "Nachtzug")
        val (afterA, news) = watching("a", "b").afterCheck("a", listOf(joint, joint.copy(id = "y")), today, now)
        assertEquals(1, news.size)
        assertEquals(emptyList<Album>(), afterA.afterCheck("b", listOf(joint), today, now).second)
        // Dieselbe ID unter neuem Namen und derselbe Name unter neuer ID gelten beide als bekannt
        val renamed = listOf(joint.copy(name = "Nachtzug (Remix)"), joint.copy(id = "z"))
        assertEquals(emptyList<Album>(), afterA.afterCheck("a", renamed, today, now).second)
    }

    @Test
    fun announcedReleaseIsReportedOnItsDay() {
        val announced = listOf(album("x", "2026-12-12"))
        val (before, tooEarly) = watching("a").afterCheck("a", announced, today, now)
        assertEquals(emptyList<Album>(), tooEarly)
        assertEquals(announced, before.afterCheck("a", announced, today.plusDays(1), now + 24 * hour).second)
    }

    @Test
    fun olderFindsAndReleasesFromBeforeSwitchingOnAreNotReported() {
        val (_, old) = watching("a").afterCheck("a", listOf(album("alt", "2026-11-20")), today, now)
        assertEquals(emptyList<Album>(), old)

        val sinceToday = watching("a", since = today)
        assertEquals(emptyList<Album>(), sinceToday.afterCheck("a", listOf(album("gestern", "2026-12-10")), today, now).second)
        assertEquals(1, sinceToday.afterCheck("a", listOf(album("heute", "2026-12-11")), today, now).second.size)
    }

    @Test
    fun withoutNotificationsEverythingIsOnlyRemembered() {
        val off = watching("a").withNotifications(enabled = false, today = today)
        val found = listOf(album("x", "2026-12-11"))
        val (next, news) = off.afterCheck("a", found, today, now)
        assertEquals(emptyList<Album>(), news)

        val onAgain = next.withNotifications(enabled = true, today = today)
        assertEquals(today, onAgain.notifySince)
        assertEquals(emptyList<Album>(), onAgain.afterCheck("a", found, today, now).second)
        // Ein zweites Einschalten verschiebt den Beginn nicht
        assertEquals(onAgain, onAgain.withNotifications(enabled = true, today = today.plusDays(5)))
    }

    @Test
    fun forgetsWhatIsNoLongerShown() {
        val (first, _) = watching("a").afterCheck("a", listOf(album("x", "2026-12-11")), today, now)
        assertEquals(2, first.known.size)
        val (later, _) = first.afterCheck("a", listOf(album("x", "2026-12-11")), today.plusDays(91), now)
        assertEquals(emptyMap<String, LocalDate>(), later.known)
        assertEquals(emptyList<Album>(), later.artists.single().releases)
    }

    @Test
    fun resultOfAnUnfollowedArtistIsDropped() {
        val state = watching("a")
        val (next, news) = state.afterCheck("weg", listOf(album("x", "2026-12-11")), today, now)
        assertEquals(state, next)
        assertEquals(emptyList<Album>(), news)
    }

    @Test
    fun keyIgnoresCaseAndSpacing() {
        assertEquals(album("1", null, name = "Nacht  zug").releaseKey(), album("2", null, name = " nacht zug").releaseKey())
        assertNotEquals(album("1", null, name = "Nachtzug").releaseKey(), album("2", null, name = "Nachtzug II").releaseKey())
        assertEquals(album("1", null, type = "ep", name = "N").releaseKey(), album("2", null, type = "single", name = "N").releaseKey())
    }
}
