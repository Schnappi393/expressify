@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.repository.PlaylistOrderResult
import com.spotify.expressive.domain.repository.PlaylistOrderRun
import com.spotify.expressive.domain.repository.PlaylistOrderSaver
import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistCareTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.support
import com.spotify.expressive.ui.song.LoadingDialog

/** Vergleich und Rückfrage vor dem Speichern einer Reihenfolge. */
@Composable
internal fun PlaylistOrderDialogs(
    uiState: PlaylistOrderUiState,
    playlistName: String,
    onSaveHere: () -> Unit,
    onSaveAsNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val texts = strings.playlistCareTexts
    if (uiState.isComparing) LoadingDialog(text = texts.comparingOrder, onCancel = onDismiss)
    val question = uiState.question ?: return
    val haptics = LocalHapticFeedback.current
    val hapticsEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    fun confirm(action: () -> Unit) {
        if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        action()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(texts.saveOrderTitle) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                question.explanation(strings, playlistName).forEach { paragraph ->
                    Text(paragraph, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!question.isTooLong) {
                    Button(
                        onClick = { confirm(onSaveHere) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(texts.saveHere, textAlign = TextAlign.Center)
                    }
                }
                FilledTonalButton(
                    onClick = { confirm(onSaveAsNew) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(texts.saveAsNew, textAlign = TextAlign.Center)
                }
                TextButton(
                    onClick = onDismiss,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(strings.cancel)
                }
            }
        },
    )
}

private fun PlaylistOrderQuestion.explanation(strings: AppStrings, playlistName: String): List<String> {
    val texts = strings.playlistCareTexts
    val order = texts.newOrder.fill("name" to playlistName, "order" to strings.playlistTexts.sortLabel(sortOption))
    val hidden = texts.hiddenEntries(hiddenCount).takeIf { hiddenCount > 0 }
    return if (isTooLong) {
        listOfNotNull(order, texts.tooManySteps.fill("count" to stepCount), hidden)
    } else {
        listOfNotNull(order, texts.effort(stepCount, durationSeconds), texts.visibleToAll, hidden, texts.copyKeepsOriginal)
    }
}

/** Schwebende Anzeige auf der Playlist-Seite, solange die Reihenfolge gespeichert wird. */
@Composable
internal fun PlaylistOrderProgress(
    run: PlaylistOrderRun,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val texts = strings.playlistCareTexts
    val haptics = LocalHapticFeedback.current
    val hapticsEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    val progress by animateFloatAsState(
        targetValue = run.doneSteps.toFloat() / run.totalSteps.coerceAtLeast(1),
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "playlistOrderProgress",
    )
    Surface(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .widthIn(max = 480.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (run.isStopping) texts.stoppingOrder else texts.savingOrder,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.weight(1f))
                    Text(
                        text = texts.stepProgress.fill("done" to run.doneSteps, "total" to run.totalSteps),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            TextButton(
                onClick = {
                    if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onStop()
                },
                shapes = ButtonDefaults.shapes(),
                enabled = !run.isStopping && run.doneSteps < run.totalSteps,
            ) {
                Text(strings.cancel)
            }
        }
    }
}

/**
 * Meldet, wie ein Lauf ausging, egal welche Seite gerade offen ist. Nach einem Abbruch als Dialog: Dass nur ein Teil
 * sortiert ist und kein Song fehlt, muss ganz zu lesen sein.
 */
@Composable
internal fun PlaylistOrderResultHost(orderSaver: PlaylistOrderSaver, snackbarHostState: SnackbarHostState) {
    val latestRun by orderSaver.run.collectAsStateWithLifecycle()
    val run = latestRun ?: return
    val result = run.result ?: return
    val strings = LocalAppStrings.current
    val texts = strings.playlistCareTexts
    if (result == PlaylistOrderResult.Saved) {
        LaunchedEffect(run.id) {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = currentAppStrings.playlistCareTexts.orderSaved.fill("name" to run.playlistName),
                duration = SnackbarDuration.Short,
            )
            orderSaver.dismiss(run)
        }
        return
    }
    val reason = (result as? PlaylistOrderResult.Failed)?.let { strings.errorText(it.error, texts.stepFailed) }
    val outcome = if (run.doneSteps > 0) texts.partlySorted else texts.nothingChanged
    AlertDialog(
        onDismissRequest = { orderSaver.dismiss(run) },
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text((if (reason == null) texts.orderStopped else texts.orderFailed).fill("name" to run.playlistName)) },
        text = {
            Text(
                text = listOfNotNull(reason, outcome).joinToString("\n\n"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            TextButton(onClick = { orderSaver.dismiss(run) }, shapes = ButtonDefaults.shapes()) {
                Text(strings.support.close)
            }
        },
    )
}
