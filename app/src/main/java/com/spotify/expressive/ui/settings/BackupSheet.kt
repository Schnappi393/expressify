@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.spotify.expressive.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotify.expressive.data.backup.AlarmOutcome
import com.spotify.expressive.data.backup.BackupPart
import com.spotify.expressive.data.backup.BackupSummary
import com.spotify.expressive.data.backup.RestoreReport
import com.spotify.expressive.system.MusicAlarmConfig
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.BackupStrings
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.backupTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistActionTexts
import com.spotify.expressive.ui.i18n.settingsTexts
import java.time.LocalDate
import java.util.Locale

private const val BACKUP_MIME_TYPE = "application/json"

/** Fenster für Sicherung und Wiederherstellung samt der Android-Dateiauswahl. */
@Composable
fun BackupSheet(
    viewModel: BackupViewModel,
    isHapticsEnabled: Boolean,
    onDismiss: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val texts = LocalAppStrings.current.backupTexts
    val haptics = LocalHapticFeedback.current
    var isPickerOpen by remember { mutableStateOf(false) }

    val chooseTarget = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME_TYPE)) { uri ->
        isPickerOpen = false
        if (uri != null) viewModel.onTargetChosen(uri.toString())
    }
    val chooseSource = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        isPickerOpen = false
        if (uri != null) viewModel.onSourceChosen(uri.toString())
    }

    fun openPicker(launch: () -> Unit) {
        // Schnelles Doppeltippen soll keine zweite Dateiauswahl öffnen
        if (isPickerOpen) return
        isPickerOpen = true
        viewModel.onPickerOpened()
        runCatching(launch).onFailure {
            isPickerOpen = false
            viewModel.onPickerMissing()
        }
    }

    fun withFeedback(type: HapticFeedbackType, action: () -> Unit) {
        if (isHapticsEnabled) haptics.performHapticFeedback(type)
        action()
    }

    fun close() {
        if (!state.canClose) return
        viewModel.onReset()
        onDismiss()
    }

    val canClose by rememberUpdatedState(state.canClose)
    val sheetState = rememberExpandedModalSheetState(
        confirmValueChange = remember { { target -> target != SheetValue.Hidden || canClose } },
    )

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = ::close,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        BackupSheetContent(
            state = state,
            onCreate = {
                withFeedback(HapticFeedbackType.Confirm) { openPicker { chooseTarget.launch(texts.fileName(LocalDate.now())) } }
            },
            onRestore = {
                // Manche Dateimanager kennen für „.json“ keinen Typ und würden die Sicherung sonst ausgrauen
                withFeedback(HapticFeedbackType.ContextClick) { openPicker { chooseSource.launch(arrayOf("*/*")) } }
            },
            onConfirm = { withFeedback(HapticFeedbackType.Confirm, viewModel::onRestoreConfirmed) },
            onCancel = { withFeedback(HapticFeedbackType.ContextClick, viewModel::onReset) },
            onUseIcon = { withFeedback(HapticFeedbackType.Confirm, viewModel::onUseSavedIcon) },
            onDone = { withFeedback(HapticFeedbackType.ContextClick, ::close) },
        )
    }
}

@Composable
private fun BackupSheetContent(
    state: BackupUiState,
    onCreate: () -> Unit,
    onRestore: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onUseIcon: () -> Unit,
    onDone: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val texts = strings.backupTexts

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Kopf für alle Schritte derselbe, damit TalkBack jeden neuen Titel ansagt
        val isFinished = state is BackupUiState.Created || state is BackupUiState.Restored
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = MaterialShapes.Cookie9Sided.toShape(),
            modifier = Modifier.size(60.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isFinished) Icons.Filled.CheckCircle else Icons.Filled.SettingsBackupRestore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = state.title(texts),
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
        )
        Spacer(Modifier.height(10.dp))

        when (state) {
            is BackupUiState.Start -> {
                SupportingText(texts.intro)
                if (state.problem != null) {
                    Spacer(Modifier.height(18.dp))
                    ProblemCard(texts.problem(state.problem))
                }
                Spacer(Modifier.height(24.dp))
                PrimaryButton(texts.createButton, Icons.Filled.Save, onCreate)
                Spacer(Modifier.height(8.dp))
                TonalButton(texts.restoreButton, Icons.Filled.SettingsBackupRestore, onRestore)
            }

            is BackupUiState.Working -> {
                Spacer(Modifier.height(18.dp))
                ContainedLoadingIndicator()
                Spacer(Modifier.height(20.dp))
            }

            is BackupUiState.Created -> {
                LineCard(state.summary.lines(texts))
                Spacer(Modifier.height(18.dp))
                SupportingText(texts.createdHint)
                Spacer(Modifier.height(24.dp))
                PrimaryButton(strings.playlistActionTexts.done, null, onDone)
            }

            is BackupUiState.Confirm -> {
                SupportingText(state.summary.origin(texts))
                Spacer(Modifier.height(18.dp))
                LineCard(state.summary.lines(texts, state.emptiedParts))
                Spacer(Modifier.height(18.dp))
                SupportingText(texts.confirmWarning)
                Spacer(Modifier.height(24.dp))
                PrimaryButton(texts.confirmButton, Icons.Filled.SettingsBackupRestore, onConfirm)
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(strings.cancel, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            is BackupUiState.Restored -> {
                SupportingText(texts.restoredText)
                Spacer(Modifier.height(18.dp))
                LineCard(state.report.lines(texts, alarmPlace = strings.catPlaybackTitle))
                SavedIconOffer(state, onUseIcon)
                Spacer(Modifier.height(24.dp))
                PrimaryButton(strings.playlistActionTexts.done, null, onDone)
            }
        }
    }
}

/** Das App-Icon wechselt nur auf ausdrücklichen Wunsch, weil Android die App dabei schließen kann. */
@Composable
private fun ColumnScope.SavedIconOffer(state: BackupUiState.Restored, onUseIcon: () -> Unit) {
    val icon = state.report.otherAppIcon ?: return
    val strings = LocalAppStrings.current
    Spacer(Modifier.height(18.dp))
    if (state.isIconApplied == true) {
        SupportingText(strings.settingsTexts.iconUpdated)
        return
    }
    SupportingText(strings.backupTexts.iconHint.fill("icon" to icon.label))
    if (state.isIconApplied == false) {
        Spacer(Modifier.height(12.dp))
        ProblemCard(strings.settingsTexts.iconFailed)
    }
    Spacer(Modifier.height(12.dp))
    TonalButton(strings.backupTexts.iconButton, null, onUseIcon)
}

@Composable
private fun SupportingText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun ProblemCard(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        IconLine(BackupLine(Icons.Filled.ErrorOutline, text), Modifier.padding(16.dp))
    }
}

@Composable
private fun LineCard(lines: List<BackupLine>) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            lines.forEach { IconLine(it) }
        }
    }
}

@Composable
private fun IconLine(line: BackupLine, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(imageVector = line.icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(text = line.text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun PrimaryButton(text: String, icon: ImageVector?, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
    ) {
        ButtonLabel(text, icon)
    }
}

@Composable
private fun TonalButton(text: String, icon: ImageVector?, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
    ) {
        ButtonLabel(text, icon)
    }
}

@Composable
private fun ButtonLabel(text: String, icon: ImageVector?) {
    if (icon != null) {
        Icon(imageVector = icon, contentDescription = null)
        Spacer(Modifier.width(8.dp))
    }
    Text(text = text, style = MaterialTheme.typography.titleMediumEmphasized, textAlign = TextAlign.Center)
}

private data class BackupLine(val icon: ImageVector, val text: String)

private fun BackupUiState.title(texts: BackupStrings): String = when (this) {
    is BackupUiState.Start -> texts.title
    is BackupUiState.Working -> when (step) {
        BackupStep.CREATING -> texts.creating
        BackupStep.READING -> texts.reading
        BackupStep.RESTORING -> texts.restoring
    }
    is BackupUiState.Created -> texts.createdTitle
    is BackupUiState.Confirm -> texts.confirmTitle
    is BackupUiState.Restored -> texts.restoredTitle
}

private fun BackupSummary.origin(texts: BackupStrings): String = listOfNotNull(
    createdAtMs?.let { texts.createdOnText(it) },
    "Expressify $appVersion".trim(),
).joinToString(" • ")

/** [emptiedParts] sind in der Sicherung leer, jetzt aber nicht: Das soll man vor dem Wiederherstellen sehen. */
private fun BackupSummary.lines(texts: BackupStrings, emptiedParts: Set<BackupPart> = emptySet()): List<BackupLine> = buildList {
    if (hasSettings) add(BackupLine(Icons.Filled.Tune, texts.partSettings))
    if (folderCount > 0) add(BackupLine(Icons.Filled.Folder, texts.folders(folderCount)))
    if (BackupPart.FOLDERS in emptiedParts) add(BackupLine(Icons.Filled.Folder, texts.folderNone))
    if (pinnedCount > 0) add(BackupLine(Icons.Filled.PushPin, texts.pinnedPlaylists(pinnedCount)))
    if (BackupPart.PINNED_PLAYLISTS in emptiedParts) add(BackupLine(Icons.Filled.PushPin, texts.pinnedNone))
    if (hasEqualizer) add(BackupLine(Icons.Rounded.Equalizer, texts.partEqualizer))
    if (soundProfileCount > 0) add(BackupLine(Icons.Filled.GraphicEq, texts.soundProfiles(soundProfileCount)))
    if (BackupPart.SOUND_PROFILES in emptiedParts) add(BackupLine(Icons.Filled.GraphicEq, texts.soundProfileNone))
    if (podcastCount > 0) add(BackupLine(Icons.Filled.Podcasts, texts.podcasts(podcastCount)))
    alarm?.let {
        add(
            if (it.enabled) BackupLine(Icons.Filled.Alarm, texts.alarmOn.fill("time" to it.timeText))
            else BackupLine(Icons.Filled.AlarmOff, texts.alarmOff),
        )
    }
    if (historyCount > 0) add(BackupLine(Icons.Filled.History, texts.historyEntries(historyCount)))
    if (unusableCount > 0) add(BackupLine(Icons.Filled.ErrorOutline, texts.unusableEntries(unusableCount)))
}

private fun RestoreReport.lines(texts: BackupStrings, alarmPlace: String): List<BackupLine> = buildList {
    add(BackupLine(Icons.Filled.History, texts.historyAdded(addedHistoryCount)))
    val time = alarm.timeText
    when (alarmOutcome) {
        AlarmOutcome.UNCHANGED -> Unit
        AlarmOutcome.ACTIVE -> add(BackupLine(Icons.Filled.Alarm, texts.alarmActive.fill("time" to time)))
        AlarmOutcome.TURNED_OFF -> add(BackupLine(Icons.Filled.AlarmOff, texts.alarmTurnedOff))
        AlarmOutcome.INEXACT ->
            add(BackupLine(Icons.Filled.Alarm, texts.alarmInexact.fill("time" to time, "place" to alarmPlace)))
        AlarmOutcome.ALREADY_PASSED -> add(BackupLine(Icons.Filled.AlarmOff, texts.alarmPassed.fill("time" to time)))
        AlarmOutcome.PRESENT_KEPT -> add(BackupLine(Icons.Filled.Alarm, texts.alarmPresentKept.fill("time" to time)))
    }
    if (notificationsNotAllowed) {
        add(BackupLine(Icons.Filled.NotificationsOff, texts.notificationsNotAllowed.fill("place" to alarmPlace)))
    }
    if (unusableCount > 0) add(BackupLine(Icons.Filled.ErrorOutline, texts.unusableEntries(unusableCount)))
}

private val MusicAlarmConfig.timeText: String get() = String.format(Locale.US, "%02d:%02d", hour, minute)
