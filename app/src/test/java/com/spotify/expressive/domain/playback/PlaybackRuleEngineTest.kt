package com.spotify.expressive.domain.playback

import com.spotify.expressive.domain.playback.RuleAction.JumpTo
import com.spotify.expressive.domain.playback.RuleAction.PlayNext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PlaybackRuleEngineTest {

    private val cut = TitleRules(startMs = 30_000L, endMs = 150_000L)

    /** Spotify im Kleinen: spielt eine Warteschlange ab und führt aus, was die Regeln verlangen. */
    private class Player(var onPhone: Boolean = true, vararg val rules: Pair<String, TitleRules?>) {
        val engine = PlaybackRuleEngine()
        var now = 1_000_000L
        var queue = listOf("a", "b", "c", "d", "e")
        var index = 0
        var position = 0L
        var duration = 200_000L
        var isPlaying = true
        var speed = 1f
        var repeats = false
        var stopsAtEnd = false
        var isAnnounced = false
        var isSwitching = false
        var isEpisode = false
        var loop: SongLoop? = null

        /** Ob Spotify Befehle ausführt. */
        var obeys = true
        /** Ob sich das Gerät von selbst meldet. */
        var reports = true
        val actions = mutableListOf<RuleAction>()
        val actionTimes = mutableListOf<Long>()
        val loopEnds = mutableListOf<LoopEnd>()
        var refreshes = 0
        var nextLookAt: Long? = null
        private var reportedAt = now

        val uri get() = queue[index]
        val jumps get() = actions.filterIsInstance<JumpTo>().map { it.positionMs }

        fun moment() = PlaybackMoment(
            uri = uri, positionMs = position, durationMs = duration, isPlaying = isPlaying, reportedAtMs = reportedAt, speed = speed,
            isAnnounced = isAnnounced, isSwitchingDevice = isSwitching, isOnPhone = onPhone, isEpisode = isEpisode,
            repeatsSong = repeats, stopsAtEnd = stopsAtEnd,
        )

        /** Eine neue Meldung von Spotify. */
        fun report() {
            reportedAt = now
            look()
        }

        fun look() {
            val titleRules = if (rules.any { it.first == uri }) rules.first { it.first == uri }.second else TitleRules()
            val step = engine.step(now, moment(), titleRules, loop)
            nextLookAt = step.checkInMs?.let { now + it }
            if (step.needsFreshState) {
                refreshes++
                if (reports) reportedAt = now
            }
            step.loopEnd?.let {
                loopEnds += it
                loop = null
                look()
            }
            step.action?.let(::perform)
        }

        private fun perform(action: RuleAction) {
            check(!isAnnounced && !isSwitching && isPlaying && action.uri == uri) { "Aktion im falschen Moment: $action" }
            actions += action
            actionTimes += now
            if (obeys) {
                when (action) {
                    is JumpTo -> position = action.positionMs
                    is PlayNext -> {
                        index = (index + 1) % queue.size
                        position = 0L
                    }
                }
            }
            engine.onActionFinished(now, action, succeeded = true)
            report()
        }

        fun run(ms: Long) {
            val until = now + ms
            while (now < until) {
                now += STEP_MS
                if (isPlaying) position += (STEP_MS * speed).toLong()
                if (position >= duration) {
                    if (!repeats) index = (index + 1) % queue.size
                    position = 0L
                    report()
                }
                nextLookAt?.let { if (now >= it) look() }
            }
        }

        /** Von außen: am PC, in der Spotify-App oder am Kopfhörer. */
        fun jump(toIndex: Int = index, toMs: Long = 0L) {
            index = toIndex
            position = toMs
            report()
        }

        /** In der App gespult. */
        fun seek(toMs: Long) {
            engine.onUserSeek(now, toMs)
            position = toMs
            report()
        }

        fun turn(playing: Boolean) {
            isPlaying = playing
            report()
        }

        /** In der App angetippt: erst nur angezeigt, nach [ms] von Spotify bestätigt. */
        fun tap(toIndex: Int, wishMs: Long = 0L, ms: Long = 400L) {
            index = toIndex
            position = wishMs
            isAnnounced = true
            isPlaying = false
            look()
            isPlaying = true
            look()
            val started = now
            while (now < started + ms) {
                now += STEP_MS
                nextLookAt?.let { if (now >= it) look() }
            }
            isAnnounced = false
        }

        companion object {
            const val STEP_MS = 10L
        }
    }

    private fun player(vararg rules: Pair<String, TitleRules?>, onPhone: Boolean = true, atMs: Long = 100_000L) =
        Player(onPhone, *rules).apply {
            position = atMs
            report()
        }

    private fun loop(startMs: Long, endMs: Long, uri: String = "a", id: Long = 1L) = SongLoop(uri, startMs, endMs, id)

    // Ohne Regeln

    @Test
    fun withoutRulesNothingIsDoneAndNothingIsScheduled() {
        for (onPhone in listOf(true, false)) {
            val player = player(onPhone = onPhone)
            player.run(150_000L)
            player.jump(toIndex = 3)
            player.seek(50_000L)
            player.turn(false)
            player.turn(true)
            assertNull(player.nextLookAt)
            assertEquals(emptyList<RuleAction>(), player.actions)
            assertEquals(0, player.refreshes)
        }
    }

    // Start

    @Test
    fun songBeginsOnceAtItsOwnStart() {
        val player = player("b" to cut)
        player.run(110_000L)
        assertEquals(listOf<RuleAction>(JumpTo("b", 30_000L, JumpCause.START)), player.actions)
        assertEquals("b", player.uri)
    }

    @Test
    fun tappedSongWaitsForSpotify() {
        val player = player("b" to cut)
        player.tap(toIndex = 1, ms = 3_000L)
        assertTrue(player.actions.isEmpty())
        player.report()
        player.run(1_000L)
        assertEquals(listOf(30_000L), player.jumps)
    }

    @Test
    fun wishedPositionWinsEvenIfSpotifyFirstReportsTheBeginning() {
        for (reports in listOf(listOf(200L, 60_000L), listOf(60_000L, 300L, 60_100L), listOf(60_000L), listOf(10_000L, 10_000L))) {
            val player = player("b" to cut)
            player.tap(toIndex = 1, wishMs = reports.last())
            reports.forEach {
                player.jump(toIndex = 1, toMs = it)
                player.run(120L)
            }
            player.run(10_000L)
            assertEquals("$reports", emptyList<Long>(), player.jumps)
        }
    }

    @Test
    fun rememberedSongContinuesWhereItWas() {
        val later = Player(true, "a" to cut)
        later.isAnnounced = true
        later.isPlaying = false
        later.position = 20_000L
        later.look()
        later.now += 3_600_000L
        later.isPlaying = true
        later.look()
        later.now += 800L
        later.isAnnounced = false
        later.report()
        later.run(5_000L)
        assertEquals(emptyList<Long>(), later.jumps)

        val fromTheBeginning = Player(true, "a" to cut)
        fromTheBeginning.tap(toIndex = 0)
        fromTheBeginning.report()
        fromTheBeginning.run(5_000L)
        assertEquals(listOf(30_000L), fromTheBeginning.jumps)
    }

    @Test
    fun songAlreadyRunningAtAppStartIsLeftAlone() {
        val running = player("a" to cut, atMs = 12_000L)
        running.run(5_000L)
        assertEquals(emptyList<Long>(), running.jumps)
        val justStarted = player("a" to cut, atMs = 1_500L)
        justStarted.run(1_000L)
        assertEquals(listOf(30_000L), justStarted.jumps)
    }

    @Test
    fun newSongWithTheOldPositionIsNotMistaken() {
        val player = player("b" to cut)
        player.jump(toIndex = 1, toMs = 14_000L)
        player.run(300L)
        assertTrue(player.actions.isEmpty())
        player.jump(toIndex = 1, toMs = 400L)
        player.run(1_000L)
        assertEquals(listOf(30_000L), player.jumps)
    }

    @Test
    fun failedStartFallsBackToTheOldSong() {
        val player = player("a" to cut, "b" to cut, atMs = 12_000L)
        player.tap(toIndex = 1)
        player.jump(toIndex = 0, toMs = 12_400L)
        player.run(3_000L)
        player.tap(toIndex = 0)
        player.jump(toIndex = 0, toMs = 15_800L)
        player.run(3_000L)
        assertEquals(emptyList<Long>(), player.jumps)
    }

    @Test
    fun goingBackToTheBeginningJumpsAgainButADoublePressDoesNot() {
        val player = player("a" to cut, "b" to cut)
        player.jump(toIndex = 1)
        player.run(20_000L)
        assertEquals(1, player.jumps.size)
        player.jump()
        player.run(900L)
        assertEquals(1, player.jumps.size)
        player.run(300L)
        assertEquals(listOf(30_000L, 30_000L), player.jumps)

        player.run(20_000L)
        player.jump()
        player.run(500L)
        player.jump(toIndex = 2)
        player.run(5_000L)
        assertEquals(2, player.jumps.size)
    }

    @Test
    fun repeatedSongBeginsAtItsStartEveryTime() {
        val player = player("a" to TitleRules(startMs = 30_000L))
        player.repeats = true
        player.run(1_000_000L)
        // Nach 100 s, dann alle 170,2 s
        assertEquals(List(6) { 30_000L }, player.jumps)
    }

    @Test
    fun whoSeeksBeforeTheStartMayListenThere() {
        val player = player("b" to cut)
        player.jump(toIndex = 1)
        player.run(10_000L)
        player.seek(0L)
        player.run(8_000L)
        assertEquals(1, player.jumps.size)
        // Auch vom PC aus gespult
        player.jump(toIndex = 1, toMs = 12_000L)
        player.run(5_000L)
        assertEquals(1, player.jumps.size)
    }

    @Test
    fun seekDuringTheFirstMomentCancelsTheJump() {
        val player = player("b" to cut)
        player.jump(toIndex = 1)
        player.run(100L)
        player.seek(5_000L)
        player.run(5_000L)
        assertEquals(emptyList<Long>(), player.jumps)
    }

    @Test
    fun pausedSongJumpsWhenItPlays() {
        val player = player("b" to cut)
        player.isPlaying = false
        player.jump(toIndex = 1)
        assertNull(player.nextLookAt)
        player.now += 60_000L
        player.turn(true)
        assertEquals(listOf(30_000L), player.jumps)
    }

    @Test
    fun ineffectiveStartJumpIsNotRepeated() {
        val player = player("b" to cut)
        player.obeys = false
        player.jump(toIndex = 1)
        player.run(3_000L)
        // Eine verspätete Meldung von vor dem Sprung
        player.jump(toIndex = 1, toMs = 800L)
        player.run(10_000L)
        assertEquals(1, player.actions.size)
    }

    @Test
    fun ruleCreatedWhileListeningDoesNotMoveThePlayback() {
        val rules = mutableListOf<Pair<String, TitleRules?>>()
        val player = player(atMs = 0L)
        player.run(10_000L)
        rules += "a" to cut
        val step = player.engine.step(player.now, player.moment(), cut)
        assertNull(step.action)
        // Schluss gerade auf die gehörte Stelle gesetzt
        player.seek(100_000L)
        player.run(500L)
        val ending = player.engine.step(player.now, player.moment(), TitleRules(endMs = 100_200L))
        assertNull(ending.action)
        assertEquals(200_000L, player.engine.endOf("a", 200_000L))
    }

    @Test
    fun shorterSongIgnoresWhatDoesNotFit() {
        val player = player("b" to cut)
        player.duration = 31_000L
        player.position = 20_000L
        player.report()
        // 11 s Rest von a, dann 31 s b
        player.run(45_000L)
        assertEquals(emptyList<RuleAction>(), player.actions)
        assertEquals("c", player.uri)
    }

    // Schluss

    @Test
    fun reachedEndPlaysTheNextSongOnce() {
        val player = player("a" to cut, atMs = 148_000L)
        player.run(1_870L)
        assertEquals(0, player.actions.size)
        player.run(20L)
        assertEquals(listOf<RuleAction>(PlayNext("a")), player.actions)
        assertEquals("b", player.uri)
        player.run(20_000L)
        assertEquals(1, player.actions.size)
    }

    @Test
    fun sameSongOnceMoreAfterTheEndBeginsAtItsStart() {
        val player = player("a" to cut, atMs = 148_000L)
        player.queue = listOf("a")
        player.run(4_000L)
        val round = listOf(PlayNext("a"), JumpTo("a", 30_000L, JumpCause.START))
        assertEquals(round, player.actions)
        player.run(120_000L)
        assertEquals(round + round, player.actions)
    }

    @Test
    fun slowSkipIsNotSentTwice() {
        val player = player("a" to cut, atMs = 148_000L)
        player.obeys = false
        player.run(2_500L)
        assertEquals(1, player.actions.size)
        // Verspätete Meldung knapp vor dem Schluss
        player.jump(toMs = 149_200L)
        player.run(10_000L)
        assertEquals(1, player.actions.size)
    }

    @Test
    fun smallCorrectionAcrossTheEndStillCounts() {
        val player = player("a" to cut, atMs = 148_500L)
        player.run(1_000L)
        player.jump(toMs = 151_000L)
        assertEquals(1, player.actions.size)
    }

    @Test
    fun endLeadsBackToTheStartWhenTheSongRepeats() {
        val player = player("a" to cut, atMs = 148_000L)
        player.repeats = true
        player.run(243_000L)
        assertEquals(List(3) { 30_000L }, player.jumps)
        assertEquals(3, player.actions.size)
    }

    @Test
    fun whoSeeksBehindTheEndHearsTheRest() {
        for (inApp in listOf(true, false)) {
            val player = player("a" to cut)
            if (inApp) player.seek(160_000L) else player.jump(toMs = 160_000L)
            assertEquals(200_000L, player.engine.endOf("a", 200_000L))
            player.run(30_000L)
            assertEquals(emptyList<RuleAction>(), player.actions)
            // Wieder davor gilt der Schluss wieder
            if (inApp) player.seek(140_000L) else player.jump(toMs = 140_000L)
            assertEquals(150_000L, player.engine.endOf("a", 200_000L))
            player.run(12_000L)
            assertEquals(listOf<RuleAction>(PlayNext("a")), player.actions)
        }
    }

    @Test
    fun smallStepAcrossTheEndIsStillTheUsersWill() {
        val player = player("a" to cut, atMs = 149_000L)
        player.seek(150_100L)
        player.run(20_000L)
        assertEquals(emptyList<RuleAction>(), player.actions)
    }

    @Test
    fun sleepTimerStopsAtTheEndInsteadOfSkipping() {
        val player = player("a" to cut, atMs = 140_000L)
        player.stopsAtEnd = true
        player.report()
        assertEquals(150_000L, player.engine.endOf("a", 200_000L))
        player.run(10_400L)
        assertEquals(emptyList<RuleAction>(), player.actions)
        assertEquals(150_000L, player.engine.endOf("a", 200_000L))
        player.turn(false)
        player.stopsAtEnd = false
        player.look()
        player.now += 8 * 3_600_000L
        // Am Morgen geht es mit dem nächsten Song weiter, wie nach dem echten Ende
        player.turn(true)
        assertEquals(listOf<RuleAction>(PlayNext("a")), player.actions)
    }

    @Test
    fun endIsKnownOnlyForTheRunningSong() {
        val player = player("a" to cut)
        assertEquals(180_000L, player.engine.endOf("b", 180_000L))
        assertEquals(180_000L, PlaybackRuleEngine().endOf("a", 180_000L))
    }

    @Test
    fun oversleptEndIsNotMadeUpFor() {
        val player = player("a" to cut, atMs = 140_000L)
        player.now += 30_000L
        player.position += 30_000L
        player.look()
        assertEquals(emptyList<RuleAction>(), player.actions)
        assertEquals(1, player.refreshes)
        player.run(20_000L)
        assertEquals(emptyList<RuleAction>(), player.actions)
    }

    @Test
    fun fasterPlaybackReachesTheEndSooner() {
        val player = player("a" to cut, atMs = 130_000L)
        player.speed = 2f
        player.report()
        player.run(9_800L)
        assertTrue(player.actions.isEmpty())
        player.run(200L)
        assertEquals(1, player.actions.size)
    }

    @Test
    fun pauseSchedulesNothingAndResumesExactly() {
        val player = player("a" to cut, atMs = 140_000L)
        player.run(5_000L)
        player.turn(false)
        assertNull(player.nextLookAt)
        player.now += 600_000L
        player.turn(true)
        player.run(4_800L)
        assertTrue(player.actions.isEmpty())
        player.run(200L)
        assertEquals(1, player.actions.size)
    }

    // Andere Geräte

    @Test
    fun deviceSwitchInTheMiddleIsNoNewBeginning() {
        val player = player("a" to cut)
        player.run(5_000L)
        player.isSwitching = true
        player.look()
        player.run(4_000L)
        player.isSwitching = false
        player.onPhone = false
        player.jump(toMs = 1_200L)
        player.run(20_000L)
        assertEquals(emptyList<RuleAction>(), player.actions)
        player.jump(toMs = 140_000L)
        player.run(12_000L)
        assertEquals(listOf<RuleAction>(PlayNext("a")), player.actions)
    }

    @Test
    fun otherDevicesAreAskedOnceBeforeTheEnd() {
        val player = player("a" to cut, onPhone = false)
        player.run(45_000L)
        assertEquals(0, player.refreshes)
        player.run(5_000L)
        assertEquals(1, player.refreshes)
        assertEquals(1, player.actions.size)
    }

    @Test
    fun missedSongChangeOnThePhoneIsNoticedBeforeTheEnd() {
        val player = player("a" to cut)
        player.run(45_000L)
        assertEquals(0, player.refreshes)
        player.run(3_000L)
        assertEquals(1, player.refreshes)
        // Die Nachfrage ergibt, dass längst ein anderer Song läuft
        player.jump(toIndex = 1, toMs = 70_000L)
        player.run(20_000L)
        assertEquals(1, player.refreshes)
        assertEquals(0, player.actions.size)
    }

    @Test
    fun freshReportsNeedNoQuestion() {
        val player = player("a" to cut, onPhone = false, atMs = 130_000L)
        repeat(10) {
            player.run(3_000L)
            if (player.uri == "a") player.report()
        }
        assertEquals(0, player.refreshes)
        assertEquals(1, player.actions.size)
    }

    @Test
    fun silentDeviceIsOnlySkippedWhenThereIsEnoughSongLeft() {
        val enough = player("a" to cut, onPhone = false)
        enough.reports = false
        enough.run(52_000L)
        assertEquals(1, enough.actions.size)
        val tooLittle = player("a" to TitleRules(endMs = 190_000L), onPhone = false)
        tooLittle.reports = false
        tooLittle.run(95_000L)
        assertEquals(0, tooLittle.actions.size)
    }

    @Test
    fun inaccurateReportsFromOtherDevicesChangeNothing() {
        val player = player("b" to cut, onPhone = false, atMs = 190_000L)
        player.run(12_000L)
        assertEquals(listOf(30_000L), player.jumps)
        listOf(-2_500L, 1_500L, -1_000L, 3_000L, -2_900L).forEach { error ->
            player.run(3_000L)
            player.jump(toMs = player.position + error)
        }
        player.run(3_000L)
        assertEquals(1, player.actions.size)
    }

    // Schleife

    @Test
    fun loopJumpsRightBeforeItsEndAgainAndAgain() {
        val player = player()
        player.loop = loop(90_000L, 110_000L)
        player.look()
        player.run(9_870L)
        assertEquals(0, player.actions.size)
        player.run(20L)
        assertEquals(listOf<RuleAction>(JumpTo("a", 90_000L, JumpCause.LOOP)), player.actions)
        player.run(200_000L)
        assertEquals(11, player.actions.size)
        assertEquals("a", player.uri)
    }

    @Test
    fun newLoopStartsInsideItsRange() {
        for (at in listOf(20_000L, 150_000L)) {
            val player = player(atMs = at)
            player.loop = loop(60_000L, 90_000L)
            player.look()
            assertEquals(listOf(60_000L), player.jumps)
        }
    }

    @Test
    fun shortestLoopKeepsItsRhythm() {
        val player = player()
        player.loop = loop(99_000L, 102_000L)
        player.look()
        player.run(60_000L)
        // Erst 1,88 s bis zum Schluss, dann je 2,88 s
        assertEquals(21, player.actions.size)
        assertTrue(player.actionTimes.zipWithNext { a, b -> b - a }.all { it >= 2_800L })
    }

    @Test
    fun seekingBehindTheLoopLeadsBackAfterAWhile() {
        val player = player()
        player.loop = loop(90_000L, 110_000L)
        player.look()
        player.seek(150_000L)
        player.run(1_900L)
        assertEquals(0, player.actions.size)
        player.run(200L)
        assertEquals(listOf(90_000L), player.jumps)
        // Davor gespult: spielt von dort bis zum Ende der Schleife
        player.seek(80_000L)
        player.run(29_800L)
        assertEquals(1, player.actions.size)
        player.run(200L)
        assertEquals(2, player.actions.size)
    }

    @Test
    fun loopUpToTheSongEndTurnsInTime() {
        for (onPhone in listOf(true, false)) {
            val player = player(onPhone = onPhone)
            player.loop = loop(160_000L, 200_000L)
            player.look()
            player.run(300_000L)
            assertEquals("a", player.uri)
            assertTrue(player.actions.size >= 7)
        }
    }

    @Test
    fun loopOnOtherDevicesAsksBeforeEveryJumpWhetherTheSongStillPlays() {
        val player = player(onPhone = false)
        player.loop = loop(90_000L, 110_000L)
        player.look()
        player.run(50_000L)
        assertEquals(3, player.actions.size)
        // Vor dem ersten Sprung war die letzte Meldung noch frisch
        assertEquals(2, player.refreshes)
        // Am PC wurde inzwischen weitergeschaltet, das zeigt erst die nächste Nachfrage
        player.run(14_500L)
        assertEquals(3, player.refreshes)
        player.jump(toIndex = 1, toMs = 60_000L)
        player.run(60_000L)
        assertEquals(listOf(LoopEnd.SONG_CHANGED), player.loopEnds)
        assertEquals(3, player.actions.size)
    }

    @Test
    fun loopEndsWithItsSongButNotWithAnUnconfirmedOne() {
        val player = player()
        player.loop = loop(90_000L, 110_000L)
        player.look()
        player.tap(toIndex = 1)
        assertEquals(emptyList<LoopEnd>(), player.loopEnds)
        player.jump(toIndex = 0, toMs = 100_400L)
        assertEquals(emptyList<LoopEnd>(), player.loopEnds)
        player.jump(toIndex = 1)
        assertEquals(listOf(LoopEnd.SONG_CHANGED), player.loopEnds)
        assertNull(player.loop)
    }

    @Test
    fun loopGivesWayToTheSleepTimer() {
        val player = player("a" to cut)
        player.loop = loop(90_000L, 110_000L)
        player.look()
        player.stopsAtEnd = true
        player.look()
        assertEquals(listOf(LoopEnd.SLEEP_TIMER), player.loopEnds)
        assertEquals(150_000L, player.engine.endOf("a", 200_000L))
    }

    @Test
    fun shortLoopEndsOnOtherDevices() {
        val player = player()
        player.loop = loop(90_000L, 100_500L)
        player.look()
        player.onPhone = false
        player.report()
        assertEquals(listOf(LoopEnd.TOO_SHORT_FOR_DEVICE), player.loopEnds)
        assertEquals(0, player.actions.size)
    }

    @Test
    fun loopGivesUpWhenSpotifyDoesNotJump() {
        val player = player()
        player.obeys = false
        player.loop = loop(90_000L, 100_500L)
        player.look()
        player.run(60_000L)
        assertEquals(2, player.actions.size)
        assertEquals(listOf(LoopEnd.NO_EFFECT), player.loopEnds)
    }

    @Test
    fun loopGivesUpWhenCommandsFail() {
        val player = player()
        player.loop = loop(90_000L, 110_000L)
        player.look()
        val jump = JumpTo("a", 90_000L, JumpCause.LOOP)
        repeat(2) { player.engine.onActionFinished(player.now, jump, succeeded = false) }
        player.look()
        assertEquals(listOf(LoopEnd.NO_EFFECT), player.loopEnds)
    }

    @Test
    fun loopPausesWithTheMusic() {
        val player = player()
        player.loop = loop(90_000L, 110_000L)
        player.look()
        player.turn(false)
        assertNull(player.nextLookAt)
        player.now += 3_600_000L
        assertEquals(0, player.actions.size)
        player.turn(true)
        player.run(10_000L)
        assertEquals(1, player.actions.size)
    }

    @Test
    fun loopIgnoresTheRememberedEnd() {
        val player = player("a" to cut, atMs = 140_000L)
        player.loop = loop(135_000L, 170_000L)
        player.look()
        player.run(100_000L)
        assertTrue(player.actions.all { it is JumpTo && it.cause == JumpCause.LOOP })
        player.loop = null
        player.seek(146_000L)
        player.run(4_000L)
        assertEquals(PlayNext("a"), player.actions.last())
    }

    // Podcasts

    private fun episode(rule: TitleRules?, onPhone: Boolean = true) =
        player("b" to rule, onPhone = onPhone).apply { isEpisode = true }

    @Test
    fun introIsSkippedOnceAfterTheEpisodeSettled() {
        for (onPhone in listOf(true, false)) {
            val player = episode(TitleRules(startMs = 60_000L), onPhone)
            player.jump(toIndex = 1)
            player.run(1_400L)
            assertEquals(0, player.actions.size)
            player.run(200L)
            assertEquals(listOf(60_000L), player.jumps)
            // Wer zurückgeht, will das Intro hören
            player.run(20_000L)
            player.jump(toMs = 0L)
            player.run(20_000L)
            assertEquals(1, player.actions.size)
        }
    }

    @Test
    fun episodeContinuedLaterIsLeftAlone() {
        val resumedBySpotify = episode(TitleRules(startMs = 60_000L))
        resumedBySpotify.jump(toIndex = 1)
        resumedBySpotify.run(500L)
        resumedBySpotify.jump(toMs = 90_000L)
        resumedBySpotify.run(10_000L)
        assertEquals(0, resumedBySpotify.actions.size)

        val resumedByTheApp = episode(TitleRules(startMs = 60_000L))
        resumedByTheApp.tap(toIndex = 1, wishMs = 90_000L)
        resumedByTheApp.jump(toIndex = 1)
        resumedByTheApp.run(3_000L)
        assertEquals(0, resumedByTheApp.actions.size)

        val insideTheIntro = episode(TitleRules(startMs = 60_000L))
        insideTheIntro.tap(toIndex = 1, wishMs = 20_000L)
        insideTheIntro.jump(toIndex = 1, toMs = 20_000L)
        insideTheIntro.run(3_000L)
        assertEquals(listOf(60_000L), insideTheIntro.jumps)
    }

    @Test
    fun introWaitsUntilThePodcastIsKnown() {
        val player = Player(true)
        player.isEpisode = true
        player.report()
        player.now += 5_000L
        player.position += 5_000L
        assertNull(player.engine.step(player.now, player.moment(), rules = null).action)
        val step = player.engine.step(player.now, player.moment(), TitleRules(startMs = 60_000L))
        // Ohne Regeln wurde der Beginn schon abgehakt, mit unbekanntem Podcast bleibt er offen
        assertNull(step.action)

        val unknown = PlaybackRuleEngine()
        unknown.step(player.now, player.moment().copy(positionMs = 0L), rules = null)
        val later = player.moment().copy(positionMs = 9_000L)
        assertEquals(JumpTo("a", 60_000L, JumpCause.START), unknown.step(player.now + 9_000L, later, TitleRules(startMs = 60_000L)).action)
    }

    // Zufall

    @Test
    fun randomUseNeverJumpsInQuickSuccession() {
        repeat(400) { seed ->
            val random = Random(seed)
            val player = Player(
                onPhone = random.nextBoolean(),
                "a" to cut, "b" to TitleRules(startMs = 3_000L), "d" to TitleRules(endMs = 20_000L), "e" to TitleRules(5_000L, 8_000L),
            )
            player.report()
            var lastEventAt = player.now
            var checked = 0
            repeat(120) {
                val before = player.now
                when (random.nextInt(16)) {
                    0 -> player.turn(!player.isPlaying)
                    1 -> player.seek(random.nextLong(player.duration))
                    2 -> player.jump(toMs = random.nextLong(player.duration))
                    3 -> player.jump(toIndex = random.nextInt(5))
                    4 -> player.jump()
                    5 -> { player.onPhone = !player.onPhone; player.report() }
                    6 -> { player.loop = loop(40_000L, 40_000L + random.nextLong(3_000L, 40_000L), player.uri, random.nextLong()); player.look() }
                    7 -> player.jump(toMs = (player.position - random.nextLong(1_400L)).coerceAtLeast(0L))
                    8 -> { player.tap(random.nextInt(5)); player.report() }
                    9 -> { player.stopsAtEnd = !player.stopsAtEnd; player.look() }
                    10 -> { player.repeats = !player.repeats; player.look() }
                    11 -> player.obeys = !player.obeys
                    else -> {
                        player.run(random.nextLong(50L, 30_000L))
                        val rest = if (player.onPhone) 2_000L else 5_000L
                        for (i in maxOf(checked, 1) until player.actions.size) {
                            val gap = player.actionTimes[i] - player.actionTimes[i - 1]
                            val isNextSong = player.actions[i].uri != player.actions[i - 1].uri
                            val isUndisturbed = player.actionTimes[i - 1] > lastEventAt
                            assertFalse("Seed $seed: ${player.actions[i - 1]} → ${player.actions[i]} nach $gap ms", isUndisturbed && !isNextSong && gap < rest)
                        }
                        checked = player.actions.size
                        return@repeat
                    }
                }
                lastEventAt = maxOf(lastEventAt, before, player.now)
            }
            player.actionTimes.windowed(6).forEach { assertTrue("Seed $seed: $it", it.last() - it.first() > 5_000L) }
        }
    }
}
