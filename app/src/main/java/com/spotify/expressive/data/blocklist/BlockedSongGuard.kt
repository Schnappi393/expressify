package com.spotify.expressive.data.blocklist

import android.os.SystemClock
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.domain.model.BlockCandidate
import com.spotify.expressive.domain.model.BlockMatch
import com.spotify.expressive.domain.model.Blocklist
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Weshalb die Wiedergabe steht oder ein gesperrter Song doch weiterläuft. */
enum class BlockedSongNotice { TOO_MANY, NO_NEXT, SKIP_FAILED }

/**
 * Beobachtet die Wiedergabe und springt weiter, sobald ein gesperrter Song läuft. Die Entscheidungen trifft
 * [BlockedSongRules]. Ohne Einträge in der Sperrliste hört hier niemand zu.
 */
class BlockedSongGuard(
    private val playerState: StateFlow<PlayerUiState>,
    private val blocklist: StateFlow<Blocklist>,
    private val skipNext: suspend () -> Unit,
    private val skipPrevious: suspend () -> Unit,
    private val pause: suspend () -> Unit,
    private val loadArtists: suspend (songId: String) -> List<PlayerArtistRef>?,
    private val scope: CoroutineScope,
    /** Der Wecker klingelt: Dann läuft lieber ein gesperrter Song weiter, als dass es still wird. */
    private val mustKeepPlaying: () -> Boolean = { false },
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
    private val wait: suspend (Long) -> Unit = { delay(it) },
    private val log: (String) -> Unit = { DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, it) },
) {
    @Volatile
    private var rules = BlockedSongRules()

    private val createdAtMs = nowMs()

    /** Gleich nach dem Start der App, etwa über das Widget, ist die Sperrliste noch nicht geladen. */
    private val isNeeded: Boolean get() = !blocklist.value.isEmpty || nowMs() - createdAtMs < LOADING_MS

    private val _notice = MutableStateFlow<BlockedSongNotice?>(null)

    /** Bleibt stehen, bis [noticeShown] ihn abräumt: Oft ist die App gerade nicht zu sehen. */
    val notice: StateFlow<BlockedSongNotice?> = _notice.asStateFlow()

    /** Song, den ein eigener Sprung gerade verlässt, bis sich die Wirkung gezeigt hat. */
    @Volatile
    var skippingUri: String? = null
        private set

    init {
        scope.launch {
            blocklist.map { it.isEmpty }.distinctUntilChanged().collectLatest { isEmpty ->
                if (isEmpty) return@collectLatest
                try {
                    watch()
                } finally {
                    rules = BlockedSongRules()
                }
            }
        }
    }

    fun noticeShown() {
        _notice.value = null
    }

    fun blocks(track: Track): Boolean = blocklist.value.blocks(track)

    fun playable(tracks: List<Track>, startIndex: Int, isStartChosen: Boolean): PlayableTracks =
        blocklist.value.playable(tracks, startIndex, isStartChosen)

    /** Genau dieser Song wurde angetippt: Er läuft einmal, auch wenn er gesperrt ist. Vor dem Start aufrufen. */
    fun onSongChosen(uri: String, track: Track? = null) = onStarted(track?.blockCandidate() ?: blockCandidateOf(uri))

    /** Eine Liste wurde gestartet, ohne darin einen Song zu wählen. Vor dem Start aufrufen. */
    fun onListStarted() = onStarted(null)

    private fun onStarted(song: BlockCandidate?) {
        if (isNeeded) rules.onStarted(song, playerState.value.trackUri, nowMs())
    }

    fun onQueued(track: Track) {
        if (isNeeded) rules.onQueued(track.blockCandidate())
    }

    fun onSkipPressed(isBack: Boolean) {
        if (isNeeded) rules.onSkipPressed(isBack, nowMs())
    }

    private suspend fun watch() {
        var known = blocklist.value
        val moments = playerState
            .map { state ->
                val moment = state.toSongMoment()
                rules.onState(moment, moment?.let { state.endsAtMs() }, nowMs())
                moment
            }
            .distinctUntilChanged()
        combine(moments, blocklist) { moment, list -> moment to list }.collectLatest { (moment, list) ->
            val added = list.entries - known.entries.toSet()
            known = list
            if (added.isNotEmpty()) rules.onBlocked(Blocklist(added))
            if (moment != null && moment.isPlaying) check(moment, list)
        }
    }

    private suspend fun check(moment: SongMoment, list: Blocklist) {
        while (true) {
            val leftMs = rules.waitMs(moment, nowMs())
            if (leftMs <= 0L) break
            wait(leftMs)
        }
        val isBlocked = when (list.match(moment.song)) {
            BlockMatch.NONE -> false
            BlockMatch.UNSURE -> isBlockedById(moment.song, list)
            BlockMatch.BLOCKED -> true
        }
        val step = rules.onSong(moment, isBlocked, nowMs())
        // Eigener Ablauf: Die nächste Meldung des Players darf den Befehl nicht abbrechen
        if (step != SkipStep.NONE) scope.launch { perform(step, moment) }
    }

    /** Derselbe Name kann ein anderer Künstler sein. Antwortet Spotify nicht, zählt der Name. */
    private suspend fun isBlockedById(song: BlockCandidate, list: Blocklist): Boolean {
        val artists = song.songId?.let { loadArtists(it) }.orEmpty()
        return artists.isEmpty() || list.match(BlockCandidate(song.songId, artists)) != BlockMatch.NONE
    }

    private suspend fun perform(step: SkipStep, moment: SongMoment, isRetry: Boolean = false) {
        val changesBefore = rules.changes
        // Inzwischen hat der Nutzer etwas anderes gestartet: Der Befehl träfe den falschen Song
        if (!isRunning(moment)) return
        if ((step == SkipStep.STOP_TOO_MANY || step == SkipStep.STOP_NO_NEXT) && mustKeepPlaying()) return
        log("Sperrliste: $step bei ${moment.uri}")
        skippingUri = moment.uri
        try {
            carryOut(step, moment, changesBefore, isRetry)
        } finally {
            // Der nächste gesperrte Song kann inzwischen selbst an der Reihe sein
            if (skippingUri == moment.uri) skippingUri = null
        }
    }

    private suspend fun carryOut(step: SkipStep, moment: SongMoment, changesBefore: Int, isRetry: Boolean) {
        try {
            when (step) {
                SkipStep.NONE -> return
                SkipStep.NEXT -> skipNext()
                SkipStep.PREVIOUS -> skipPrevious()
                SkipStep.STOP_TOO_MANY, SkipStep.STOP_NO_NEXT -> pause()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // Kein zweiter Versuch: Der Befehl kann trotz Fehler angekommen sein und träfe dann den nächsten Song
            log("Sperrliste: $step fehlgeschlagen (${error.message})")
            _notice.value = BlockedSongNotice.SKIP_FAILED
            return
        }
        when (step) {
            SkipStep.STOP_TOO_MANY -> _notice.value = BlockedSongNotice.TOO_MANY
            SkipStep.STOP_NO_NEXT -> _notice.value = BlockedSongNotice.NO_NEXT
            else -> checkEffect(moment, changesBefore, isRetry)
        }
    }

    /**
     * Läuft derselbe Song trotz Sprung weiter (erster Song der Liste, zweimal derselbe hintereinander, Ende der
     * Liste), geht es noch einmal nach vorn. Hilft auch das nicht, ist Schluss.
     */
    private suspend fun checkEffect(moment: SongMoment, changesBefore: Int, isRetry: Boolean) {
        val sentAtMs = nowMs()
        wait(if (moment.isWebApi) WEB_EFFECT_MS else EFFECT_MS)
        // Über das Netz zählt nur eine Meldung, die deutlich jünger als der Befehl ist
        val isUpToDate = !moment.isWebApi || playerState.value.positionTimestamp > sentAtMs + WEB_REPORT_DELAY_MS
        val stillRuns = rules.changes == changesBefore && isRunning(moment) && isUpToDate &&
            blocklist.value.match(moment.song) != BlockMatch.NONE
        if (!stillRuns) return
        rules.onOwnCommand(isBack = false, nowMs())
        perform(if (isRetry) SkipStep.STOP_NO_NEXT else SkipStep.NEXT, moment, isRetry = true)
    }

    private fun isRunning(moment: SongMoment): Boolean =
        playerState.value.toSongMoment()?.let { it.isPlaying && it.uri == moment.uri } == true

    companion object {
        private const val LOADING_MS = 3_000L
        const val EFFECT_MS = 3_000L
        const val WEB_EFFECT_MS = 8_000L
        const val WEB_REPORT_DELAY_MS = 3_000L
    }
}
