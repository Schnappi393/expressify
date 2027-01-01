package com.spotify.expressive.ui.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.data.backup.BackupContent
import com.spotify.expressive.data.backup.BackupException
import com.spotify.expressive.data.backup.BackupPart
import com.spotify.expressive.data.backup.BackupProblem
import com.spotify.expressive.data.backup.BackupRepository
import com.spotify.expressive.data.backup.BackupSummary
import com.spotify.expressive.data.backup.RestoreReport
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class BackupStep { CREATING, READING, RESTORING }

@Immutable
sealed interface BackupUiState {
    /** Auswahl zwischen Sichern und Wiederherstellen. [problem] erklärt, warum es zuletzt nicht geklappt hat. */
    data class Start(val problem: BackupProblem? = null) : BackupUiState
    data class Working(val step: BackupStep) : BackupUiState
    data class Created(val summary: BackupSummary) : BackupUiState

    /** Die Datei ist geprüft, geändert ist noch nichts. */
    data class Confirm(val summary: BackupSummary, val emptiedParts: Set<BackupPart>) : BackupUiState

    /** [isIconApplied] ist `null`, solange das gesicherte App-Icon nur angeboten wird. */
    data class Restored(val report: RestoreReport, val isIconApplied: Boolean? = null) : BackupUiState

    /**
     * Das Wiederherstellen ist kurz, und sein Ergebnis soll niemand verpassen. Sichern und Lesen können dagegen an einem
     * langsamen Cloud-Speicher hängen, deshalb darf man das Fenster dabei schließen.
     */
    val canClose: Boolean get() = this != Working(BackupStep.RESTORING)
}

/** Ablauf von Sicherung und Wiederherstellung. Überlebt Drehen und Designwechsel, damit nichts doppelt läuft. */
class BackupViewModel(private val repository: BackupRepository) : ViewModel() {

    private val _uiState = MutableStateFlow<BackupUiState>(BackupUiState.Start())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    /** Geprüfte Sicherung, die auf die Bestätigung wartet. */
    private var pending: BackupContent? = null
    private var readJob: Job? = null
    private var iconJob: Job? = null

    /** Ein alter Fehler soll nach einer abgebrochenen Dateiauswahl nicht wie ein neuer aussehen. */
    fun onPickerOpened() {
        _uiState.update { if (it is BackupUiState.Start) BackupUiState.Start() else it }
    }

    fun onPickerMissing() {
        _uiState.update { if (it is BackupUiState.Start) BackupUiState.Start(BackupProblem.NO_FILE_PICKER) else it }
    }

    fun onTargetChosen(uri: String) {
        if (_uiState.value !is BackupUiState.Start) return
        work(BackupStep.CREATING) {
            repository.create(uri).map { BackupUiState.Created(it) }
        }
    }

    fun onSourceChosen(uri: String) {
        if (_uiState.value !is BackupUiState.Start) return
        readJob = work(BackupStep.READING) {
            val content = repository.read(uri).getOrElse { return@work Result.failure(it) }
            repository.emptiedParts(content).map { emptied ->
                pending = content
                BackupUiState.Confirm(repository.summaryOf(content), emptied)
            }
        }
    }

    fun onRestoreConfirmed() {
        val content = pending ?: return
        pending = null
        work(BackupStep.RESTORING) {
            repository.restore(content).map { BackupUiState.Restored(it) }
        }
    }

    fun onUseSavedIcon() {
        val icon = (_uiState.value as? BackupUiState.Restored)?.report?.otherAppIcon ?: return
        if (iconJob?.isActive == true) return
        iconJob = viewModelScope.launch {
            val isApplied = repository.applyAppIcon(icon)
            _uiState.update { if (it is BackupUiState.Restored) it.copy(isIconApplied = isApplied) else it }
        }
    }

    /**
     * Zurück zur Auswahl, beim Abbrechen und beim Schließen des Fensters. Ein begonnener Schreibvorgang läuft weiter und
     * zeigt sein Ergebnis beim nächsten Öffnen.
     */
    fun onReset() {
        val step = (_uiState.value as? BackupUiState.Working)?.step
        if (step == BackupStep.CREATING || step == BackupStep.RESTORING) return
        readJob?.cancel()
        pending = null
        _uiState.value = BackupUiState.Start()
    }

    private fun work(step: BackupStep, block: suspend () -> Result<BackupUiState>): Job {
        _uiState.value = BackupUiState.Working(step)
        return viewModelScope.launch {
            _uiState.value = block()
                .onSuccess { DiagnosticsLogger.logInfo(LogCategory.SYSTEM, "Sicherung: $step abgeschlossen") }
                .getOrElse { error ->
                    val problem = (error as BackupException).problem
                    // Ohne Text der Ausnahme, denn darin kann der Ablageort der Datei stehen
                    val cause = error.cause?.let { " (${it.javaClass.simpleName})" }.orEmpty()
                    DiagnosticsLogger.logWarn(LogCategory.SYSTEM, "Sicherung: $step gescheitert, $problem$cause")
                    BackupUiState.Start(problem)
                }
        }
    }

    companion object {
        fun factory(repository: BackupRepository): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = BackupViewModel(repository) as T
        }
    }
}
