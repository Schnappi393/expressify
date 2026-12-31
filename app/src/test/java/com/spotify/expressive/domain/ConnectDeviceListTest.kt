package com.spotify.expressive.domain

import com.spotify.expressive.domain.model.ConnectDeviceList
import com.spotify.expressive.domain.model.DeviceSwitchTarget
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.model.isSamePhoneName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectDeviceListTest {

    private val list = ConnectDeviceList()

    private fun device(id: String, active: Boolean = false, volume: Int? = 50, type: String = "Speaker") =
        PlaybackDevice(id = id, name = id, type = type, isActive = active, volumePercent = volume)

    private fun List<PlaybackDevice>.activeId() = singleOrNull { it.isActive }?.id
    private fun target(id: String) = DeviceSwitchTarget(id, id, "Speaker")

    @Test
    fun keepsRowOrderAndAppendsNewDevices() {
        val current = listOf(device("a"), device("b"), device("c"))
        val merged = list.merge(listOf(device("c"), device("neu"), device("a"), device("b")), current, 0L)
        assertEquals(listOf("a", "b", "c", "neu"), merged.map { it.id })
    }

    @Test
    fun targetStaysMarkedWhileSpotifyStillReportsTheOldDevice() {
        val before = listOf(device("phone", active = true), device("speaker"))
        val token = list.beginSwitch(target("speaker"), before, 0L)
        val shown = list.mark(before, target("speaker"))
        assertEquals("speaker", list.merge(before, shown, 1_000L).activeId())
        list.confirmSwitch(token, 2_000L)
        assertEquals("speaker", list.merge(before, shown, 3_000L).activeId())
        assertEquals("phone", list.merge(before, shown, 7_000L).activeId())
    }

    @Test
    fun wakingTargetDoesNotDisappearFromTheList() {
        val before = listOf(device("phone", active = true), device("speaker"))
        list.beginSwitch(target("speaker"), before, 0L)
        val shown = list.mark(before, target("speaker"))
        val merged = list.merge(listOf(device("phone", active = true)), shown, 1_000L)
        assertEquals("speaker", merged.activeId())
    }

    @Test
    fun cancelledSwitchShowsSpotifysReportAgain() {
        val before = listOf(device("phone", active = true), device("speaker"))
        val token = list.beginSwitch(target("speaker"), before, 0L)
        list.cancelSwitch(token)
        assertEquals("phone", list.merge(before, before, 100L).activeId())
    }

    @Test
    fun chosenVolumeDoesNotJumpBack() {
        list.holdVolume("speaker", 80, nowMs = 0L)
        val report = listOf(device("speaker", active = true, volume = 30), device("pc", volume = 10))
        assertEquals(listOf(80, 10), list.merge(report, report, 3_000L).map { it.volumePercent })
        assertEquals(30, list.merge(report, report, 4_000L).first().volumePercent)
    }

    @Test
    fun recognizesOwnPhoneByName() {
        val names = listOf("Pixel 10 Pro XL", "")
        assertTrue(isSamePhoneName(" pixel 10 pro xl ", names))
        assertFalse(isSamePhoneName("Pixel 10", names))
        assertFalse(isSamePhoneName("", names))
    }
}
