package com.spotify.expressive.data.blocklist

import com.spotify.expressive.domain.model.BlockCandidate
import com.spotify.expressive.domain.model.BlockMatch
import com.spotify.expressive.domain.model.Blocklist
import com.spotify.expressive.domain.model.PlaybackEngine
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.PlayerUiState

/** Ein vom Player bestätigter Song, soweit [BlockedSongRules] ihn braucht. */
data class SongMoment(
    val uri: String,
    val title: String,
    val artists: List<PlayerArtistRef>,
    val isPlaying: Boolean,
    val canSkipNext: Boolean,
    val isWebApi: Boolean,
) {
    val song: BlockCandidate by lazy(LazyThreadSafetyMode.PUBLICATION) { blockCandidateOf(uri, title, artists) }
    val hasArtistIds: Boolean get() = artists.any { it.id.isNotBlank() }
    val isAd: Boolean get() = uri.startsWith("spotify:ad:")
}

/** `null`, solange nichts sicher läuft: Der Song ist nur gemerkt oder vor dem echten Start schon angezeigt. */
fun PlayerUiState.toSongMoment(): SongMoment? {
    val uri = trackUri?.takeIf { !isRemembered && positionTimestamp > 0L } ?: return null
    return SongMoment(
        uri = uri,
        title = title,
        artists = artistRefs.ifEmpty { listOf(PlayerArtistRef(id = "", name = artist)) },
        isPlaying = isPlaying,
        canSkipNext = canSkipNext,
        isWebApi = engine == PlaybackEngine.WEB_API,
    )
}

/** Wann der Song von selbst endet; `null`, wenn er schon am Ende ist oder seine Länge fehlt. */
fun PlayerUiState.endsAtMs(): Long? {
    val leftMs = duration - playbackPosition
    return when {
        duration <= 0L || leftMs <= BlockedSongRules.END_TOLERANCE_MS -> null
        isPlaying -> positionTimestamp + (leftMs / playbackSpeed.coerceAtLeast(0.1f)).toLong()
        else -> Long.MAX_VALUE
    }
}

enum class SkipStep {
    NONE,
    NEXT,

    /** Mit „Zurück“ hierher gekommen: weiter zurück, sonst käme man an dem Song nie vorbei. */
    PREVIOUS,
    STOP_TOO_MANY,
    STOP_NO_NEXT,
}

/**
 * Entscheidet, was bei einem gesperrten Song passiert. Kennt weder Android noch den Player; alle Zeiten kommen von außen.
 *
 * Jeder Auftritt eines Songs löst höchstens einen Schritt aus und gilt danach als erledigt, bis ein anderer Song läuft.
 * Drückt der Nutzer nach dem Anhalten auf Play, darf der angezeigte Song also spielen.
 */
class BlockedSongRules {

    private class Wish(val song: BlockCandidate, val atMs: Long)
    private class Command(val isBack: Boolean, val atMs: Long)
    private class Start(val shownUri: String?, val atMs: Long)

    // Was der Player anzeigt
    private var seenUri: String? = null
    private var playingSinceMs: Long? = null
    private var pausedSinceMs: Long? = null
    private var isResumed = false
    private var endsAtMs: Long? = null
    private var hasEnded = true

    private var confirmedUri: String? = null

    /** Ändert sich mit jedem bestätigten Songwechsel und jedem neuen Wunsch des Nutzers: Ältere Sprünge sind damit überholt. */
    @get:Synchronized
    var changes: Int = 0
        private set

    // Der laufende Song
    private var currentUri: String? = null
    private var currentSong: BlockCandidate? = null
    private var isBack = false
    private var isWished = false
    private var isHandled = false

    /** Der Weg hierher mit dem laufenden Song am Ende; „Zurück“ nimmt das Ende wieder weg. */
    private val trail = ArrayDeque<String>()
    private var skipsInRow = 0
    private var lastSkippedUri: String? = null
    private var lastSkipAtMs = 0L

    private var command: Command? = null
    private var start: Start? = null
    private var chosen: Wish? = null
    private val queued = ArrayDeque<BlockCandidate>()

    /** Der Nutzer startet etwas; [song] ist gesetzt, wenn er genau diesen Song angetippt hat. */
    @Synchronized
    fun onStarted(song: BlockCandidate?, shownUri: String?, nowMs: Long) {
        chosen = song?.takeIf { it.songId != null }?.let { Wish(it, nowMs) }
        start = Start(shownUri, nowMs)
        command = null
        trail.clear()
        skipsInRow = 0
        changes++
    }

    /** Ein eingereihter Song wird einmal gespielt, sobald er an der Reihe ist. */
    @Synchronized
    fun onQueued(song: BlockCandidate) {
        if (song.songId == null) return
        if (queued.size >= MAX_QUEUED) queued.removeFirst()
        queued.addLast(song)
    }

    @Synchronized
    fun onSkipPressed(isBack: Boolean, nowMs: Long) {
        onOwnCommand(isBack, nowMs)
        skipsInRow = 0
        changes++
    }

    @Synchronized
    fun onOwnCommand(isBack: Boolean, nowMs: Long) {
        command = Command(isBack, nowMs)
    }

    /** Eine neue Sperre ist jünger als jeder Wunsch davor und gilt auch für den laufenden Song. */
    @Synchronized
    fun onBlocked(added: Blocklist) {
        fun isHit(song: BlockCandidate?) = song != null && added.match(song) != BlockMatch.NONE
        if (isHit(chosen?.song)) chosen = null
        queued.removeAll { isHit(it) }
        if (isHit(currentSong)) {
            isWished = false
            isHandled = false
            isBack = false
            skipsInRow = 0
        }
    }

    /** Jede Meldung des Players; [moment] ist `null`, solange nichts bestätigt ist. */
    @Synchronized
    fun onState(moment: SongMoment?, endsAtMs: Long?, nowMs: Long) {
        if (moment?.uri != seenUri) {
            if (seenUri != null) hasEnded = this.endsAtMs?.let { nowMs >= it - END_TOLERANCE_MS } ?: true
            seenUri = moment?.uri
            playingSinceMs = null
            pausedSinceMs = null
            isResumed = false
        }
        if (moment != null && moment.uri != confirmedUri) {
            confirmedUri = moment.uri
            changes++
        }
        this.endsAtMs = endsAtMs
        when {
            moment == null -> Unit
            !moment.isPlaying -> {
                playingSinceMs = null
                if (pausedSinceMs == null) pausedSinceMs = nowMs
            }
            playingSinceMs == null -> {
                playingSinceMs = nowMs
                isResumed = pausedSinceMs?.let { nowMs - it >= LONG_PAUSE_MS } ?: false
                pausedSinceMs = null
            }
        }
    }

    /** So lange muss [moment] noch unverändert bleiben, damit ein Sprung sicher den richtigen Song trifft. */
    @Synchronized
    fun waitMs(moment: SongMoment, nowMs: Long): Long {
        val settleMs = when {
            // Ein Gerät, das seine Songs nicht meldet: Die Anzeige rechnet nur mit, ein früher Sprung ginge verloren
            moment.isWebApi && !moment.hasArtistIds -> SILENT_DEVICE_MS
            // Über das Netz kommt nach einem Sprung mitunter noch einmal der alte Song
            moment.isWebApi && moment.uri == lastSkippedUri && nowMs - lastSkipAtMs < STALE_WINDOW_MS -> STALE_MS
            // Nach einer Pause steht oft noch der alte Song da, während schon ein anderer startet
            isResumed -> RESUMED_MS
            !moment.canSkipNext -> NO_NEXT_MS
            else -> SETTLE_MS
        }
        val settledAtMs = (playingSinceMs ?: nowMs) + settleMs
        val replacedAtMs = start?.takeIf { it.shownUri == moment.uri }?.atMs ?: return settledAtMs - nowMs
        return maxOf(settledAtMs, replacedAtMs + STARTED_MS) - nowMs
    }

    @Synchronized
    fun onSong(moment: SongMoment, isBlocked: Boolean, nowMs: Long): SkipStep {
        if (moment.uri != seenUri || !moment.isPlaying || moment.isAd) return SkipStep.NONE
        if (moment.uri != currentUri) beginSong(moment, nowMs)
        claimWish(moment.song, nowMs)
        if (!isBlocked || isWished) {
            skipsInRow = 0
            return SkipStep.NONE
        }
        if (isHandled) return SkipStep.NONE
        isHandled = true
        return when {
            skipsInRow >= MAX_SKIPS_IN_ROW -> {
                skipsInRow = 0
                SkipStep.STOP_TOO_MANY
            }
            !isBack && !moment.canSkipNext -> SkipStep.STOP_NO_NEXT
            else -> {
                skipsInRow++
                lastSkippedUri = moment.uri
                lastSkipAtMs = nowMs
                command = Command(isBack, nowMs)
                if (isBack) SkipStep.PREVIOUS else SkipStep.NEXT
            }
        }
    }

    private fun beginSong(moment: SongMoment, nowMs: Long) {
        val wasBefore = trail.size >= 2 && trail[trail.size - 2] == moment.uri
        // „Zurück“ am Kopfhörer oder in der Spotify-App meldet niemand; es verrät sich durch den Weg
        isBack = command?.takeIf { nowMs - it.atMs <= COMMAND_VALID_MS }?.isBack ?: (wasBefore && !hasEnded)
        // Ein Befehl führt zu einem Song. Bliebe er gültig, ginge es nach „Zurück“ und „Weiter“ am Kopfhörer wieder zurück
        command = null
        when {
            isBack && wasBefore -> trail.removeLast()
            isBack -> {
                trail.clear()
                trail.addLast(moment.uri)
            }
            else -> {
                if (trail.size >= MAX_TRAIL) trail.removeFirst()
                trail.addLast(moment.uri)
            }
        }
        currentUri = moment.uri
        currentSong = moment.song
        isWished = false
        isHandled = false
    }

    private fun claimWish(song: BlockCandidate, nowMs: Long) {
        val wish = chosen
        if (wish != null && nowMs - wish.atMs > WISH_VALID_MS) {
            chosen = null
        } else if (wish != null && wish.song.isSameSongAs(song)) {
            chosen = null
            isWished = true
        }
        if (isWished) return
        val index = queued.indexOfFirst { it.isSameSongAs(song) }
        if (index >= 0) {
            queued.removeAt(index)
            isWished = true
        }
    }

    companion object {
        const val MAX_SKIPS_IN_ROW = 15

        /** Überblendung und verspätete Meldungen: So kurz vor Schluss gilt ein Song als zu Ende gespielt. */
        const val END_TOLERANCE_MS = 15_000L
        const val SETTLE_MS = 400L
        const val NO_NEXT_MS = 1_500L
        const val RESUMED_MS = 2_500L
        const val SILENT_DEVICE_MS = 3_000L
        const val STARTED_MS = 3_000L
        const val STALE_MS = 4_000L
        const val STALE_WINDOW_MS = 10_000L
        private const val LONG_PAUSE_MS = 1_500L
        private const val COMMAND_VALID_MS = 10_000L
        private const val WISH_VALID_MS = 60_000L
        private const val MAX_QUEUED = 50
        private const val MAX_TRAIL = 30
    }
}
