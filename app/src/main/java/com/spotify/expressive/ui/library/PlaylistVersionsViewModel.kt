package com.spotify.expressive.ui.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PlaylistVersion
import com.spotify.expressive.domain.model.PlaylistVersionComparer
import com.spotify.expressive.domain.model.PlaylistVersionComparison
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.PlaylistVersionRepository
import com.spotify.expressive.domain.repository.TrackTransfer
import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistVersionTexts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

@Immutable
data class PlaylistVersionItem(
    val version: PlaylistVersion,
    /** `null`, solange die heutige Playlist nicht vollständig geladen ist. */
    val comparison: PlaylistVersionComparison?,
)

/** Abgeschlossene Aktion: Das Blatt schließt sich und die Seite meldet [message]. */
@Immutable
data class PlaylistVersionsOutcome(
    val message: String,
    /** Nicht alle Songs sind angekommen; die Meldung ist länger und bleibt länger stehen. */
    val isPartial: Boolean = false,
    /** Neu angelegte Playlist; `null`, wenn die geöffnete Playlist ergänzt wurde. */
    val createdPlaylist: Playlist? = null,
)

@Immutable
data class PlaylistVersionsUiState(
    val isLoading: Boolean = true,
    /** Der neueste Stand zuerst. */
    val items: List<PlaylistVersionItem> = emptyList(),
    val selected: PlaylistVersionItem? = null,
    /** Gesetzt, solange eine Aktion läuft. */
    val busyText: String? = null,
    val problem: String? = null,
    val outcome: PlaylistVersionsOutcome? = null,
) {
    /** Außer dem aktuellen Stand ist noch nichts gemerkt. */
    val hasNoEarlierVersion: Boolean
        get() = items.all { it.comparison?.kind == PlaylistVersionComparison.Kind.SAME }
}

/** „Frühere Stände“ einer Playlist: zeigt sie im Vergleich zu heute und holt Songs daraus zurück. */
class PlaylistVersionsViewModel(
    private val playlistId: String,
    private val repository: PlaylistVersionRepository,
) : ViewModel() {

    private data class Interaction(
        val selectedId: Long? = null,
        val busyText: String? = null,
        val problem: String? = null,
        val outcome: PlaylistVersionsOutcome? = null,
    )

    private val today = MutableStateFlow<List<Track>?>(null)
    private val interaction = MutableStateFlow(Interaction())

    private val items: Flow<List<PlaylistVersionItem>> =
        combine(repository.versions(playlistId), today) { versions, today ->
            val comparer = today?.let(::PlaylistVersionComparer)
            versions.map { PlaylistVersionItem(it, comparer?.compare(it)) }
        }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<PlaylistVersionsUiState> = combine(items, interaction) { items, interaction ->
        PlaylistVersionsUiState(
            isLoading = false,
            items = items,
            selected = items.firstOrNull { it.version.id == interaction.selectedId },
            busyText = interaction.busyText,
            problem = interaction.problem,
            outcome = interaction.outcome,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistVersionsUiState())

    /** @param tracks der heutige Inhalt oder `null`, solange er nicht vollständig bekannt ist. */
    fun onTodayChanged(tracks: List<Track>?) {
        today.value = tracks
    }

    fun onVersionSelected(id: Long) = interaction.update { it.copy(selectedId = id, problem = null) }

    fun onBackToList() = interaction.update { if (it.busyText == null) it.copy(selectedId = null, problem = null) else it }

    /** Blatt geschlossen: Beim nächsten Öffnen beginnt es wieder mit der Liste. */
    fun onClosed() = interaction.update { if (it.busyText == null) Interaction() else it }

    fun onAddConfirmed() {
        val version = uiState.value.selected?.version ?: return
        runAction(currentAppStrings.playlistVersionTexts.adding) {
            repository.addMissingTracks(playlistId, version).fold(
                onSuccess = { currentAppStrings.addResult(it) },
                onFailure = { Interaction(problem = currentAppStrings.errorText(it, currentAppStrings.playlistVersionTexts.notAdded)) },
            )
        }
    }

    fun onCreateConfirmed(name: String) {
        val version = uiState.value.selected?.version ?: return
        runAction(currentAppStrings.playlistVersionTexts.creating) {
            repository.createPlaylistFrom(version, name).fold(
                onSuccess = { currentAppStrings.createResult(it.playlist, it.transfer) },
                onFailure = { Interaction(problem = currentAppStrings.errorText(it, currentAppStrings.playlistVersionTexts.notCreated)) },
            )
        }
    }

    private fun runAction(busyText: String, action: suspend () -> Interaction) {
        if (interaction.value.busyText != null) return
        interaction.update { it.copy(busyText = busyText, problem = null) }
        viewModelScope.launch {
            val result = action()
            interaction.update { it.copy(busyText = null, problem = result.problem, outcome = result.outcome) }
        }
    }

    private fun AppStrings.addResult(transfer: TrackTransfer): Interaction {
        val texts = playlistVersionTexts
        val rejected = transfer.rejectedCount.takeIf { it > 0 }?.let(texts::rejected)
        val error = transfer.error
        return when {
            transfer.requestedCount == 0 -> Interaction(outcome = PlaylistVersionsOutcome(texts.nothingToAdd))

            error != null -> {
                val confirmed = texts.confirmedSoFar
                    .fill("added" to transfer.addedCount, "total" to transfer.requestedCount)
                    .takeIf { transfer.addedCount > 0 || error is IOException }
                Interaction(problem = sentences(confirmed, rejected, errorText(error, texts.notAdded), texts.noDoubles))
            }

            transfer.addedCount == 0 -> Interaction(problem = rejected)

            rejected != null -> Interaction(
                outcome = PlaylistVersionsOutcome(
                    message = sentences(
                        texts.addedPartly.fill("added" to transfer.addedCount, "total" to transfer.requestedCount),
                        rejected,
                    ),
                    isPartial = true,
                ),
            )

            else -> Interaction(outcome = PlaylistVersionsOutcome(texts.added(transfer.addedCount)))
        }
    }

    private fun AppStrings.createResult(playlist: Playlist, transfer: TrackTransfer): Interaction {
        val texts = playlistVersionTexts
        val rejected = transfer.rejectedCount.takeIf { it > 0 }?.let(texts::rejected)
        val error = transfer.error
        if (error != null) {
            val created = texts.createdPartly.fill(
                "added" to transfer.addedCount,
                "total" to transfer.requestedCount,
                "name" to playlist.name,
            )
            return Interaction(problem = sentences(created, rejected, errorText(error, texts.notAdded), texts.createAgain))
        }
        val created = texts.created(transfer.addedCount).fill("name" to playlist.name)
        return Interaction(
            outcome = PlaylistVersionsOutcome(
                message = if (rejected == null) created else sentences("$created.", rejected),
                isPartial = rejected != null,
                createdPlaylist = playlist,
            ),
        )
    }

    private fun sentences(vararg parts: String?): String = parts.filterNotNull().joinToString(" ")

    companion object {
        fun factory(playlistId: String, repository: PlaylistVersionRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    PlaylistVersionsViewModel(playlistId, repository) as T
            }
    }
}
