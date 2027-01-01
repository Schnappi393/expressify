package com.spotify.expressive.ui.cover

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.spotify.expressive.data.cover.CoverFiles
import com.spotify.expressive.domain.model.CoverContent
import com.spotify.expressive.domain.model.CoverDesign
import com.spotify.expressive.ui.i18n.coverDesignerTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

@Immutable
data class CoverDesignerUiState(
    val design: CoverDesign,
    /** Zuletzt übernommener Entwurf oder der Anfang; dorthin führt das Verwerfen zurück. */
    val appliedDesign: CoverDesign,
    val photo: Bitmap? = null,
    val isLoadingPhoto: Boolean = false,
    val isSaving: Boolean = false,
    val problem: String? = null,
    /** Fertiges Bild, bis das Bearbeiten-Blatt es übernommen hat. */
    val result: Uri? = null,
) {
    val hasChanges: Boolean get() = design != appliedDesign
}

/** Gestaltet ein Playlist-Cover und legt es als Bilddatei ab. Hochgeladen wird hier nichts. */
class CoverDesignerViewModel(
    private val files: CoverFiles,
    private val savedState: SavedStateHandle,
    playlistName: String,
) : ViewModel() {

    private val _uiState: MutableStateFlow<CoverDesignerUiState>
    val uiState: StateFlow<CoverDesignerUiState>
    private var photoJob: Job? = null

    init {
        val applied = restored(KEY_APPLIED) ?: CoverDesign(text = playlistName)
        _uiState = MutableStateFlow(CoverDesignerUiState(design = restored(KEY_DESIGN) ?: applied, appliedDesign = applied))
        uiState = _uiState.asStateFlow()
        viewModelScope.launch { files.removeOutdated() }
        loadPhotoOfDesign()
    }

    fun onDesignChange(change: (CoverDesign) -> CoverDesign) {
        _uiState.update { it.copy(design = change(it.design), problem = null) }
        remember(KEY_DESIGN, _uiState.value.design)
    }

    fun onShuffle() = onDesignChange { it.shuffled() }

    fun onPhotoPicked(uri: Uri) {
        photoJob?.cancel()
        _uiState.update { it.copy(isLoadingPhoto = true, problem = null) }
        photoJob = viewModelScope.launch {
            files.importPhoto(uri)
                .onSuccess { photo ->
                    _uiState.update { it.copy(photo = photo.bitmap, isLoadingPhoto = false) }
                    onDesignChange { it.copy(content = CoverContent.PHOTO, photoFile = photo.name) }
                }
                .onFailure {
                    _uiState.update { it.copy(isLoadingPhoto = false, problem = currentAppStrings.coverDesignerTexts.photoFailed) }
                    // Kam die Auswahl dem Laden des bisherigen Fotos zuvor, wird es jetzt nachgeholt
                    if (_uiState.value.photo == null) loadPhotoOfDesign()
                }
        }
    }

    fun onApply() {
        val state = _uiState.value
        if (state.isSaving || state.isLoadingPhoto) return
        _uiState.update { it.copy(isSaving = true, problem = null) }
        viewModelScope.launch {
            runCatching { CoverPainter.render(state.design, state.photo) }
                .mapCatching { files.saveCover(it).getOrThrow() }
                .onSuccess { uri ->
                    remember(KEY_APPLIED, state.design)
                    _uiState.update { it.copy(appliedDesign = state.design, isSaving = false, result = uri) }
                }
                .onFailure {
                    _uiState.update { it.copy(isSaving = false, problem = currentAppStrings.coverDesignerTexts.saveFailed) }
                }
        }
    }

    fun onResultHandled() = _uiState.update { it.copy(result = null) }

    fun onDiscard() {
        photoJob?.cancel()
        _uiState.update { it.copy(photo = null, isLoadingPhoto = false) }
        onDesignChange { _uiState.value.appliedDesign }
        loadPhotoOfDesign()
    }

    private fun loadPhotoOfDesign() {
        val name = _uiState.value.design.photoFile ?: return
        _uiState.update { it.copy(isLoadingPhoto = true) }
        photoJob = viewModelScope.launch {
            val photo = files.loadPhoto(name).getOrNull()
            _uiState.update { it.copy(photo = photo?.bitmap, isLoadingPhoto = false) }
            // Android hat den Cache geleert: ohne Foto weiter statt mit einer leeren Form
            if (photo == null) {
                onDesignChange {
                    it.copy(photoFile = null, content = if (it.content == CoverContent.PHOTO) CoverContent.SYMBOL else it.content)
                }
            }
        }
    }

    private fun remember(key: String, design: CoverDesign) {
        savedState[key] = Json.encodeToString(design)
    }

    private fun restored(key: String): CoverDesign? =
        savedState.get<String>(key)?.let { runCatching { Json.decodeFromString<CoverDesign>(it) }.getOrNull() }

    companion object {
        private const val KEY_DESIGN = "design"
        private const val KEY_APPLIED = "applied_design"

        fun factory(context: Context, playlistName: String): ViewModelProvider.Factory = viewModelFactory {
            initializer { CoverDesignerViewModel(CoverFiles(context.applicationContext), createSavedStateHandle(), playlistName) }
        }
    }
}
