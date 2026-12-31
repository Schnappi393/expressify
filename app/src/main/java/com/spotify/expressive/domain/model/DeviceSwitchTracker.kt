package com.spotify.expressive.domain.model

/** Wohin die Wiedergabe wechseln soll. Ohne [id] zählt der Gerätetyp („dieses Smartphone“). */
data class DeviceSwitchTarget(
    val id: String?,
    val name: String? = null,
    val type: String? = null,
) {
    /**
     * Cast-Geräte und Lautsprechergruppen melden sich nach dem Aufwachen teils mit neuer ID,
     * behalten aber ihren Namen.
     */
    fun matches(deviceId: String?, deviceName: String?, deviceType: String?): Boolean = when {
        id != null && id == deviceId -> true
        !name.isNullOrBlank() && name.equals(deviceName, ignoreCase = true) -> true
        else -> id == null && type != null && type.equals(deviceType, ignoreCase = true)
    }
}

/**
 * Merkt sich einen laufenden Gerätewechsel. Spotify nennt nach dem Umschalten noch einige Sekunden das
 * alte Gerät; ohne diese Schranke springt die Anzeige zurück und Befehle landen am falschen Gerät.
 *
 * Reine Logik ohne Android-Abhängigkeiten; Zugriffe sind synchronisiert, da Polling und Befehle parallel laufen.
 */
class DeviceSwitchTracker(
    private val maxPendingMs: Long = DEFAULT_MAX_PENDING_MS,
    private val settleMs: Long = DEFAULT_SETTLE_MS,
) {
    private var token: Long = 0L
    private var target: DeviceSwitchTarget? = null
    private var pendingUntilMs: Long = 0L
    private var settleUntilMs: Long = 0L
    private var confirmed: Boolean = false

    /** Geräte, von denen weg gewechselt wurde – bei schnellem Umentscheiden auch die übersprungenen. */
    private val supersededIds = HashSet<String>()

    /** Beginnt einen Wechsel und ersetzt einen noch laufenden. Das Ergebnis weist ihn später aus. */
    @Synchronized
    fun begin(target: DeviceSwitchTarget, previousDeviceId: String?, nowMs: Long): Long {
        if (!holding(nowMs)) supersededIds.clear()
        this.target?.id?.let { supersededIds += it }
        previousDeviceId?.let { supersededIds += it }
        target.id?.let { supersededIds -= it }
        this.target = target
        confirmed = false
        pendingUntilMs = nowMs + maxPendingMs
        settleUntilMs = 0L
        return ++token
    }

    /** Das Zielgerät spielt. Verspätete Meldungen vom alten Gerät bleiben noch kurz ausgesperrt. */
    @Synchronized
    fun confirm(token: Long, nowMs: Long) {
        if (token != this.token || target == null) return
        confirmed = true
        settleUntilMs = nowMs + settleMs
    }

    /** Beendet den Wechsel ohne Erfolg. `false`, wenn ihn inzwischen ein neuerer abgelöst hat. */
    @Synchronized
    fun cancel(token: Long): Boolean {
        if (token != this.token) return false
        target = null
        confirmed = false
        supersededIds.clear()
        return true
    }

    @Synchronized
    fun isCurrent(token: Long): Boolean = token == this.token && target != null

    @Synchronized
    fun isPending(nowMs: Long): Boolean = target != null && !confirmed && nowMs < pendingUntilMs

    @Synchronized
    fun isHolding(nowMs: Long): Boolean = holding(nowMs)

    @Synchronized
    fun isSuperseded(deviceId: String?): Boolean = deviceId != null && deviceId in supersededIds

    /** Das Ziel, solange die Anzeige noch daran festhält. */
    @Synchronized
    fun heldTarget(nowMs: Long): DeviceSwitchTarget? = target?.takeIf { holding(nowMs) }

    /** Ob die Meldung „dieses Gerät ist aktiv“ zum Wechsel passt. Ohne Wechsel gilt jede Meldung. */
    @Synchronized
    fun accepts(deviceId: String?, deviceName: String?, deviceType: String?, nowMs: Long): Boolean {
        val expected = target
        if (expected == null || !holding(nowMs)) return true
        if (expected.matches(deviceId, deviceName, deviceType)) return true
        // Nach der Bestätigung darf ein drittes Gerät übernehmen, z. B. wenn jemand am PC umschaltet
        return confirmed && deviceId != null && deviceId !in supersededIds
    }

    private fun holding(nowMs: Long): Boolean =
        target != null && nowMs < (if (confirmed) settleUntilMs else pendingUntilMs)

    companion object {
        const val DEFAULT_MAX_PENDING_MS = 20_000L
        const val DEFAULT_SETTLE_MS = 4_000L
    }
}
