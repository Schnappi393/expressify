package com.spotify.expressive.ui.shortcut

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.system.PlaylistIcon
import com.spotify.expressive.system.PlaylistShortcut
import com.spotify.expressive.system.PlaylistShortcutTarget
import com.spotify.expressive.system.PlaylistShortcuts
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PlaylistShortcutMessage { UPDATED, NOT_ACCEPTED }

data class PlaylistShortcutUiState(
    val isSupported: Boolean = false,
    /** Gesetzt, solange das Blatt offen ist. */
    val playlist: PlaylistShortcutTarget? = null,
    /** Vorbelegung des Blatts: vom schon angelegten Symbol, sonst von der Playlist. */
    val label: String = "",
    val playsOnTap: Boolean = true,
    val isOnHomeScreen: Boolean = false,
    /** `null`, solange das Cover noch lädt. */
    val icon: PlaylistIcon? = null,
    val message: PlaylistShortcutMessage? = null,
)

/** „Zum Startbildschirm hinzufügen“ für eine Playlist. */
class PlaylistShortcutViewModel(private val shortcuts: PlaylistShortcuts) : ViewModel() {

    private val _uiState = MutableStateFlow(PlaylistShortcutUiState())
    val uiState: StateFlow<PlaylistShortcutUiState> = _uiState.asStateFlow()

    private var opening: Job? = null

    init {
        viewModelScope.launch {
            val isSupported = shortcuts.isSupported()
            _uiState.update { it.copy(isSupported = isSupported) }
        }
    }

    fun open(playlist: PlaylistShortcutTarget) {
        opening?.cancel()
        opening = viewModelScope.launch {
            val existing = shortcuts.find(playlist.playlistId)
            _uiState.update {
                it.copy(
                    playlist = playlist,
                    label = existing?.label ?: playlist.name,
                    playsOnTap = existing?.playsOnTap ?: true,
                    isOnHomeScreen = existing != null,
                    icon = null,
                )
            }
            val icon = shortcuts.icon(playlist.coverUrl)
            _uiState.update { it.copy(icon = icon) }
        }
    }

    fun dismiss() {
        opening?.cancel()
        _uiState.update { it.copy(playlist = null, icon = null) }
    }

    /** Legt das Symbol an oder ändert das vorhandene; [addsAnother] fragt auch dann nach einem neuen. */
    fun confirm(label: String, playsOnTap: Boolean, addsAnother: Boolean) {
        val state = _uiState.value
        val playlist = state.playlist ?: return
        val icon = state.icon ?: return
        val shortcut = PlaylistShortcut(playlist.playlistId, label.trim().ifEmpty { return }, playsOnTap)
        // Das Blatt schließt sofort: Ein zweiter Tipp fragt nicht noch einmal, und der Dialog des Systems liegt frei
        dismiss()
        viewModelScope.launch {
            val message = if (state.isOnHomeScreen && !addsAnother) {
                if (shortcuts.update(shortcut, icon)) PlaylistShortcutMessage.UPDATED else PlaylistShortcutMessage.NOT_ACCEPTED
            } else {
                if (shortcuts.request(shortcut, icon)) null else PlaylistShortcutMessage.NOT_ACCEPTED
            }
            _uiState.update { it.copy(message = message) }
        }
    }

    fun consumeMessage() = _uiState.update { it.copy(message = null) }

    companion object {
        fun factory(shortcuts: PlaylistShortcuts): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = PlaylistShortcutViewModel(shortcuts) as T
        }
    }
}
