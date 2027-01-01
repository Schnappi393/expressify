package com.spotify.expressive.ui.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PlaylistArrangement
import com.spotify.expressive.domain.model.PlaylistOrderPlan
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.orderTowards
import com.spotify.expressive.domain.model.planPlaylistOrder
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistOrderRun
import com.spotify.expressive.domain.repository.PlaylistOrderSaver
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.playlistActionTexts
import com.spotify.expressive.ui.i18n.playlistCareTexts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class PlaylistOrderUiState(
    /** Die angezeigte Reihenfolge wird gerade mit der in Spotify verglichen. */
    val isComparing: Boolean = false,
    val question: PlaylistOrderQuestion? = null,
    val isCopying: Boolean = false,
    /** Fertige Kopie, die noch geöffnet werden soll. */
    val createdCopy: Playlist? = null,
    val message: String? = null,
    /** Der Lauf, der gerade diese Playlist ordnet. */
    val activeRun: PlaylistOrderRun? = null,
)

/** Rückfrage vor dem Speichern. */
@Immutable
data class PlaylistOrderQuestion(
    val sortOption: PlaylistSortOption,
    val stepCount: Int,
    val hiddenCount: Int,
) {
    /** So viele Schritte kosten zu viele Anfragen; dann bleibt nur eine neue Playlist. */
    val isTooLong: Boolean get() = stepCount > MAX_STEPS

    /** Ein Schritt braucht samt Pause gut eine halbe Sekunde. */
    val durationSeconds: Int get() = (stepCount * 3 + 4) / 5

    private companion object {
        const val MAX_STEPS = 300
    }
}

/** Vergleicht die angezeigte Reihenfolge mit der in Spotify, fragt nach und übergibt das Ordnen an [orderSaver]. */
class PlaylistOrderViewModel(
    private val playlistId: String,
    private val libraryRepository: LibraryRepository,
    private val orderSaver: PlaylistOrderSaver,
) : ViewModel() {

    private val localState = MutableStateFlow(PlaylistOrderUiState())

    val uiState: StateFlow<PlaylistOrderUiState> = combine(localState, orderSaver.run) { state, run ->
        state.copy(activeRun = run?.takeIf { it.playlistId == playlistId && it.result == null })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), localState.value)

    private var plan: PlaylistOrderPlan? = null
    private var compareJob: Job? = null

    /** @param displayOrder ordnet Songs wie die Playlist-Seite und nennt ihre bisherigen Plätze. */
    fun compare(sortOption: PlaylistSortOption, displayOrder: (List<Track>) -> List<Int>) {
        if (localState.value != PlaylistOrderUiState()) return
        if (isAnyRunActive()) {
            localState.value = PlaylistOrderUiState(message = currentAppStrings.playlistCareTexts.otherOrderRunning)
            return
        }
        localState.value = PlaylistOrderUiState(isComparing = true)
        compareJob = viewModelScope.launch {
            val arrangement = libraryRepository.playlistArrangement(playlistId).getOrElse { error ->
                val message = currentAppStrings.errorText(error, currentAppStrings.playlistCareTexts.orderNotCompared)
                localState.value = PlaylistOrderUiState(message = message)
                return@launch
            }
            val newPlan = withContext(Dispatchers.Default) { planFor(arrangement, sortOption, displayOrder) }
            if (newPlan.isAlreadySorted) {
                localState.value = PlaylistOrderUiState(message = currentAppStrings.playlistCareTexts.alreadySorted)
                return@launch
            }
            plan = newPlan
            localState.value = PlaylistOrderUiState(
                question = PlaylistOrderQuestion(
                    sortOption = sortOption,
                    stepCount = newPlan.moves.size,
                    hiddenCount = arrangement.hiddenPositions.size,
                ),
            )
        }
    }

    private fun planFor(
        arrangement: PlaylistArrangement,
        sortOption: PlaylistSortOption,
        displayOrder: (List<Track>) -> List<Int>,
    ): PlaylistOrderPlan {
        // Ein angehaltener Lauf macht dort weiter, wo er war: Songs mit gleichem Datum stünden sonst jedes Mal anders
        val unfinished = orderSaver.unfinishedTarget(playlistId, sortOption.name)
            ?.takeIf { sortOption != PlaylistSortOption.MOST_PLAYED } // kann sich seither geändert haben
            ?.let { target -> orderTowards(arrangement.uris, target) }
        return if (unfinished != null) {
            planPlaylistOrder(playlistId, arrangement, unfinished)
        } else {
            planPlaylistOrder(playlistId, arrangement, displayOrder)
        }
    }

    fun saveHere(playlistName: String) {
        val sortOption = localState.value.question?.takeIf { !it.isTooLong }?.sortOption ?: return
        val confirmed = plan ?: return
        dismiss()
        if (!orderSaver.start(confirmed, playlistName, orderName = sortOption.name)) {
            localState.update { it.copy(message = currentAppStrings.playlistCareTexts.otherOrderRunning) }
        }
    }

    fun saveAsNew(playlistName: String, description: String?) {
        val tracks = plan?.sortedTracks ?: return
        dismiss()
        localState.update { it.copy(isCopying = true) }
        viewModelScope.launch {
            val result = libraryRepository.duplicatePlaylist(playlistName, description, tracks)
            localState.update { state ->
                result.fold(
                    onSuccess = { copy ->
                        state.copy(
                            isCopying = false,
                            createdCopy = copy.takeIf { state.isCopying },
                            message = currentAppStrings.playerTexts.createdName.fill("name" to copy.name),
                        )
                    },
                    onFailure = { error ->
                        val fallback = currentAppStrings.playlistActionTexts.notDuplicated
                        state.copy(isCopying = false, message = currentAppStrings.errorText(error, fallback))
                    },
                )
            }
        }
    }

    /** Die Kopie wird trotzdem fertig, öffnet sich dann aber nicht mehr von selbst. */
    fun hideCopying() = localState.update { it.copy(isCopying = false) }

    fun consumeCreatedCopy() = localState.update { it.copy(createdCopy = null) }

    fun consumeMessage() = localState.update { it.copy(message = null) }

    fun dismiss() {
        compareJob?.cancel()
        plan = null
        localState.update { it.copy(isComparing = false, question = null) }
    }

    fun stop() = orderSaver.stop()

    private fun isAnyRunActive(): Boolean = orderSaver.run.value?.let { it.result == null } == true

    companion object {
        fun factory(
            playlistId: String,
            libraryRepository: LibraryRepository,
            orderSaver: PlaylistOrderSaver,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                PlaylistOrderViewModel(playlistId, libraryRepository, orderSaver) as T
        }
    }
}
