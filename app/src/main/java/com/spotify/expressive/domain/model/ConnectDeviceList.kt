package com.spotify.expressive.domain.model

/**
 * Geräteliste für die Anzeige: feste Reihenfolge, das Ziel eines laufenden Wechsels bleibt markiert und
 * eine gerade eingestellte Lautstärke springt nicht auf den alten Wert zurück.
 */
class ConnectDeviceList(
    private val tracker: DeviceSwitchTracker = DeviceSwitchTracker(),
) {
    private var heldVolumeDeviceId: String? = null
    private var heldVolume: Int = 0
    private var heldVolumeUntilMs: Long = 0L

    fun beginSwitch(target: DeviceSwitchTarget, current: List<PlaybackDevice>, nowMs: Long): Long =
        tracker.begin(target, current.firstOrNull { it.isActive }?.id, nowMs)

    fun confirmSwitch(token: Long, nowMs: Long) = tracker.confirm(token, nowMs)

    fun cancelSwitch(token: Long): Boolean = tracker.cancel(token)

    fun holdVolume(deviceId: String, volumePercent: Int, nowMs: Long) {
        heldVolumeDeviceId = deviceId
        heldVolume = volumePercent
        heldVolumeUntilMs = nowMs + VOLUME_HOLD_MS
    }

    /** Verbindet Spotifys Meldung [incoming] mit der angezeigten Liste [current]. */
    fun merge(incoming: List<PlaybackDevice>, current: List<PlaybackDevice>, nowMs: Long): List<PlaybackDevice> {
        // Spotify sortiert bei jeder Abfrage anders; sonst rutscht beim Tippen ein anderes Gerät unter den Finger
        val known = current.withIndex().associate { (index, device) -> device.id to index }
        val ordered = incoming.sortedBy { known[it.id] ?: Int.MAX_VALUE }
        return markActive(ordered, current, nowMs).map { withHeldVolume(it, nowMs) }
    }

    fun mark(devices: List<PlaybackDevice>, target: DeviceSwitchTarget): List<PlaybackDevice> {
        val chosen = devices.firstOrNull { it.id == target.id }
            ?: devices.firstOrNull { target.matches(it.id, it.name, it.type) }
        return devices.map { it.copy(isActive = it.id == chosen?.id) }
    }

    private fun markActive(
        incoming: List<PlaybackDevice>,
        current: List<PlaybackDevice>,
        nowMs: Long,
    ): List<PlaybackDevice> {
        val target = tracker.heldTarget(nowMs) ?: return incoming
        val active = incoming.firstOrNull { it.isActive }
        if (active != null && tracker.accepts(active.id, active.name, active.type, nowMs)) return incoming
        // Während des Aufwachens fehlt das Zielgerät manchmal kurz in der Liste
        val missing = current.firstOrNull { it.id == target.id }?.takeIf { row ->
            incoming.none { target.matches(it.id, it.name, it.type) || it.id == row.id }
        }
        return mark(if (missing == null) incoming else incoming + missing, target)
    }

    private fun withHeldVolume(device: PlaybackDevice, nowMs: Long): PlaybackDevice {
        if (device.id != heldVolumeDeviceId || nowMs >= heldVolumeUntilMs) return device
        return device.copy(volumePercent = heldVolume)
    }

    companion object {
        const val VOLUME_HOLD_MS = 4_000L
    }
}

/** Ob [deviceName] eines dieser Handynamen ist – Spotify meldet den Gerätenamen oder das Modell. */
fun isSamePhoneName(deviceName: String, phoneNames: List<String>): Boolean {
    val reported = deviceName.trim()
    return reported.isNotEmpty() && phoneNames.any { it.isNotBlank() && it.trim().equals(reported, ignoreCase = true) }
}
