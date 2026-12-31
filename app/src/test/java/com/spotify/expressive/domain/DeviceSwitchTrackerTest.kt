package com.spotify.expressive.domain

import com.spotify.expressive.domain.model.DeviceSwitchTarget
import com.spotify.expressive.domain.model.DeviceSwitchTracker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSwitchTrackerTest {

    private val tracker = DeviceSwitchTracker(maxPendingMs = 10_000L, settleMs = 4_000L)
    private val speaker = DeviceSwitchTarget("speaker", "Wohnzimmer", "Speaker")

    private fun accepts(id: String?, nowMs: Long, name: String? = id, type: String? = null) =
        tracker.accepts(id, name, type, nowMs)

    @Test
    fun acceptsEverythingWithoutSwitch() {
        assertTrue(accepts("phone", 0L))
        assertTrue(accepts(null, 0L))
    }

    @Test
    fun oldDeviceAndEmptyPlayerAreIgnoredWhileSwitching() {
        tracker.begin(speaker, previousDeviceId = "phone", nowMs = 0L)
        assertFalse(accepts("phone", 6_000L))
        assertFalse(accepts(null, 6_000L))
        assertTrue(accepts("speaker", 6_000L))
    }

    @Test
    fun lateReportOfOldDeviceIsIgnoredAfterConfirmation() {
        val token = tracker.begin(speaker, previousDeviceId = "phone", nowMs = 0L)
        tracker.confirm(token, nowMs = 1_000L)
        assertFalse(accepts("phone", 2_000L))
        // Ein drittes Gerät hat jemand anders gewählt, das gilt sofort
        assertTrue(accepts("pc", 2_000L))
        assertTrue(accepts("phone", 5_000L))
    }

    @Test
    fun quickChangeOfMindIgnoresTheSkippedDevice() {
        val first = tracker.begin(speaker, previousDeviceId = "phone", nowMs = 0L)
        val second = tracker.begin(DeviceSwitchTarget("tv", "TV", "TV"), previousDeviceId = "speaker", nowMs = 500L)
        // Das verspätete Ende des ersten Wechsels darf den zweiten nicht beeinflussen
        tracker.confirm(first, 600L)
        assertFalse(tracker.cancel(first))
        assertTrue(tracker.isPending(700L))
        tracker.confirm(second, 1_000L)
        assertFalse(accepts("speaker", 1_100L))
        assertFalse(accepts("phone", 1_100L))
        assertTrue(accepts("tv", 1_100L))
    }

    @Test
    fun switchingBackAcceptsTheFirstDeviceAgain() {
        val away = tracker.begin(speaker, previousDeviceId = "phone", nowMs = 0L)
        tracker.confirm(away, 500L)
        tracker.begin(DeviceSwitchTarget("phone", "Pixel", "Smartphone"), previousDeviceId = "speaker", nowMs = 1_000L)
        assertTrue(accepts("phone", 1_200L))
        assertFalse(accepts("speaker", 1_200L))
    }

    @Test
    fun deviceWithNewIdIsRecognizedByName() {
        tracker.begin(speaker, previousDeviceId = "phone", nowMs = 0L)
        assertTrue(accepts("speaker-neu", 100L, name = "wohnzimmer", type = "CastAudio"))
    }

    @Test
    fun thisPhoneWithoutIdIsRecognizedByType() {
        tracker.begin(DeviceSwitchTarget(id = null, type = "Smartphone"), previousDeviceId = "speaker", nowMs = 0L)
        assertTrue(accepts("abc", 100L, name = "Pixel", type = "Smartphone"))
        assertFalse(accepts("pc", 100L, name = "PC", type = "Computer"))
    }

    @Test
    fun switchExpiresAndCancelReleases() {
        tracker.begin(speaker, previousDeviceId = "phone", nowMs = 0L)
        assertTrue(accepts("phone", 10_000L))
        val token = tracker.begin(speaker, previousDeviceId = "phone", nowMs = 20_000L)
        assertTrue(tracker.cancel(token))
        assertTrue(accepts("phone", 20_001L))
    }
}
