package com.spotify.expressive.ui.player

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.domain.playback.LoopEnd
import com.spotify.expressive.domain.playback.MIN_LOOP_ELSEWHERE_MS
import com.spotify.expressive.domain.playback.PlaybackRules
import com.spotify.expressive.domain.playback.RangeDraft
import com.spotify.expressive.domain.playback.ShowRule
import com.spotify.expressive.domain.playback.SongLoop
import com.spotify.expressive.domain.playback.SongRange
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playbackRuleTexts
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class PlaybackRulesUiState(
    val songs: Map<String, SongRange> = emptyMap(),
    val shows: Map<String, ShowRule> = emptyMap(),
    val loop: SongLoop? = null,
)

interface PlaybackRulesActions {
    fun startLoop(uri: String, range: RangeDraft)
    fun stopLoop()

    /** `null` löscht den Eintrag. */
    fun saveSong(uri: String, range: SongRange?)
    fun saveShow(showId: String, rule: ShowRule?)
}

/** Schleife, eigener Ausschnitt je Song und Einstellungen je Podcast für Player und Podcast-Seite. */
class PlaybackRulesViewModel(private val rules: PlaybackRules) : ViewModel(), PlaybackRulesActions {

    val uiState: StateFlow<PlaybackRulesUiState> = combine(rules.saved, rules.loop) { saved, loop ->
        PlaybackRulesUiState(saved.songs, saved.shows, loop)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        PlaybackRulesUiState(rules.saved.value.songs, rules.saved.value.shows, rules.loop.value),
    )

    private val failures = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** Kurze Hinweise, etwa warum eine Schleife aufgehört hat. */
    val messages: Flow<String> = merge(failures, rules.loopEnded.mapNotNull(::messageFor))

    override fun startLoop(uri: String, range: RangeDraft) = rules.startLoop(uri, range.startMs, range.endMs)

    override fun stopLoop() = rules.stopLoop()

    override fun saveSong(uri: String, range: SongRange?) = save { rules.saveSong(uri, range) }

    override fun saveShow(showId: String, rule: ShowRule?) = save { rules.saveShow(showId, rule) }

    private fun save(block: suspend () -> Result<Unit>) {
        viewModelScope.launch { block().onFailure { failures.tryEmit(currentAppStrings.playbackRuleTexts.saveFailed) } }
    }

    private fun messageFor(end: LoopEnd): String? {
        val texts = currentAppStrings.playbackRuleTexts
        return when (end) {
            LoopEnd.SONG_CHANGED -> null
            LoopEnd.TOO_SHORT_FOR_DEVICE -> texts.loopEndedTooShort.fill("seconds" to MIN_LOOP_ELSEWHERE_MS / 1_000L)
            LoopEnd.SLEEP_TIMER -> texts.loopEndedSleepTimer
            LoopEnd.NO_EFFECT -> texts.loopEndedNoEffect
        }
    }

    companion object {
        fun factory(rules: PlaybackRules): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = PlaybackRulesViewModel(rules) as T
        }
    }
}
