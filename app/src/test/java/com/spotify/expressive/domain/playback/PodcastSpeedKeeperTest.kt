package com.spotify.expressive.domain.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PodcastSpeedKeeperTest {

    /** Spotify mit seinem einen Tempo für alle Podcasts und dem dauerhaft gemerkten früheren. */
    private class Phone(var speed: Float = 1f) {
        val keeper = PodcastSpeedKeeper()
        var memory: SpeedMemory? = null
        var commands = 0

        fun play(episode: String, rule: Float?) {
            val decision = keeper.decide(episode, rule, speed, memory) ?: return
            memory = decision.memory
            decision.setTo?.let {
                speed = it
                commands++
            }
        }
    }

    @Test
    fun otherPodcastsReturnToTheSpeedBefore() {
        val phone = Phone(speed = 1.2f)
        phone.play("a1", rule = 1.8f)
        assertEquals(1.8f, phone.speed)
        phone.play("a2", rule = 1.8f)
        phone.play("b1", rule = 0.8f)
        assertEquals(0.8f, phone.speed)
        phone.play("c1", rule = null)
        assertEquals(1.2f, phone.speed)
        assertNull(phone.memory)
        assertEquals(3, phone.commands)
    }

    @Test
    fun withoutRulesNothingHappens() {
        val phone = Phone(speed = 1.5f)
        listOf("a", "b", "b", "a").forEach { phone.play(it, rule = null) }
        assertEquals(0, phone.commands)
        assertEquals(1.5f, phone.speed)
        assertNull(phone.memory)
    }

    @Test
    fun speedIsSetOncePerEpisode() {
        val phone = Phone()
        repeat(5) { phone.play("a1", rule = 2f) }
        assertEquals(1, phone.commands)
        // In Spotify selbst geändert: gilt für diese Folge
        phone.speed = 1f
        phone.play("a1", rule = 2f)
        assertEquals(1f, phone.speed)
    }

    @Test
    fun spotifyReportsItsOwnStep() {
        val phone = Phone()
        phone.play("a1", rule = 1.8f)
        phone.speed = 2f
        phone.play("a2", rule = 1.8f)
        assertEquals(1, phone.commands)
        phone.play("b1", rule = null)
        assertEquals(1f, phone.speed)
    }

    @Test
    fun ownChoiceInSpotifyBecomesTheGeneralSpeed() {
        val phone = Phone()
        phone.play("a1", rule = 2f)
        phone.speed = 1.2f
        phone.play("a2", rule = 2f)
        assertEquals(SpeedMemory(1.2f, 2f), phone.memory)
        phone.speed = 1.5f
        phone.play("b1", rule = null)
        assertEquals(1.5f, phone.speed)
        assertNull(phone.memory)
    }

    @Test
    fun ruleCreatedDuringTheEpisodeKeepsTheSpeedFromItsStart() {
        val phone = Phone()
        phone.play("a1", rule = null)
        // Erst schneller gestellt, dann gemerkt
        phone.speed = 1.5f
        phone.play("a1", rule = 1.5f)
        assertEquals(SpeedMemory(1f, 1.5f), phone.memory)
        phone.play("b1", rule = null)
        assertEquals(1f, phone.speed)
    }

    @Test
    fun changedRuleAppliesAtOnceAndKeepsTheGeneralSpeed() {
        val phone = Phone()
        phone.play("a1", rule = 1.5f)
        phone.play("a1", rule = 2f)
        assertEquals(2f, phone.speed)
        assertEquals(SpeedMemory(1f, 2f), phone.memory)
        // Die Regel kann vor der Anzeige ankommen
        phone.memory = SpeedMemory(1f, 3f)
        phone.play("a1", rule = 3f)
        assertEquals(SpeedMemory(1f, 3f), phone.memory)
    }

    @Test
    fun removedRuleLeavesTheEpisodeAloneButNotTheNextPodcast() {
        val phone = Phone()
        phone.play("a1", rule = 1.5f)
        phone.play("a1", rule = null)
        assertEquals(1.5f, phone.speed)
        phone.play("b1", rule = null)
        assertEquals(1f, phone.speed)
    }

    @Test
    fun returningToThePhoneCountsAsNew() {
        val phone = Phone()
        phone.play("a1", rule = 1.5f)
        phone.keeper.forget()
        phone.speed = 1f
        phone.play("a1", rule = 1.5f)
        assertEquals(1.5f, phone.speed)
    }
}
