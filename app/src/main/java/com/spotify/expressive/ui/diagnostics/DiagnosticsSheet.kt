@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.spotify.expressive.ui.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotify.expressive.MainActivity
import com.spotify.expressive.diagnostics.CrashReport
import com.spotify.expressive.diagnostics.DiagnosticEntry
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.diagnostics.LogLevel
import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.support

private enum class DiagFilter {
    ALL,
    ERRORS_ONLY,
    AUTH,
    HTTP,
    APP_REMOTE,
    PLAYBACK,
}

/** Technische Kategorien heißen in jeder Sprache gleich, nur die allgemeinen Filter werden übersetzt. */
private fun AppStrings.diagFilterLabel(filter: DiagFilter): String = when (filter) {
    DiagFilter.ALL -> all
    DiagFilter.ERRORS_ONLY -> support.filterErrors
    DiagFilter.AUTH -> "Auth / PKCE"
    DiagFilter.HTTP -> "Web API / HTTP"
    DiagFilter.APP_REMOTE -> "App Remote"
    DiagFilter.PLAYBACK -> "Playback"
}

/**
 * Automatischer Dialog beim App-Start, falls beim vorherigen Lauf ein unbehandelter Absturz
 * aufgetreten ist. Erlaubt das sofortige Kopieren des Stacktraces + der letzten Logs.
 */
@Composable
fun CrashReportDialog(
    crashReport: CrashReport,
    onOpenConsole: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val strings = LocalAppStrings.current
    val texts = strings.support

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp),
            )
        },
        title = {
            Text(
                text = texts.crashDetected,
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${crashReport.exceptionType}: ${crashReport.message}",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.error,
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = crashReport.stackTrace.lines().take(12).joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 12,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(12.dp),
                    )
                }
                Text(
                    text = texts.crashHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    copyToClipboard(context, crashReport.toFormattedReport(), texts.crashCopied)
                    DiagnosticsLogger.dismissCrashReport()
                    onDismiss()
                },
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(texts.copyReport)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        onOpenConsole()
                    },
                ) {
                    Text(texts.details)
                }
                TextButton(
                    onClick = {
                        DiagnosticsLogger.dismissCrashReport()
                        onDismiss()
                    },
                ) {
                    Text(texts.discard)
                }
            }
        },
    )
}

/**
 * Vollständige In-App-Diagnose- und Bug-Konsole als ModalBottomSheet:
 * - Zeigt alle HTTP-, OAuth/PKCE-, App-Remote-, Playback- und System-Logs samt Stacktraces & Response-Bodies
 * - Ein-Klick-Export in die Zwischenablage oder per Android Share-Sheet
 */
@Composable
fun DiagnosticsSheet(
    extraStateSummary: String = "",
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val strings = LocalAppStrings.current
    val texts = strings.support
    val sheetState = rememberExpandedModalSheetState()

    val entries by DiagnosticsLogger.entries.collectAsStateWithLifecycle()
    val lastCrash by DiagnosticsLogger.lastCrash.collectAsStateWithLifecycle()
    var activeFilter by remember { mutableStateOf(DiagFilter.ALL) }

    val filteredEntries = remember(entries, activeFilter) {
        entries.filter { entry ->
            when (activeFilter) {
                DiagFilter.ALL -> true
                DiagFilter.ERRORS_ONLY -> entry.level == LogLevel.ERROR || entry.level == LogLevel.WARN || entry.level == LogLevel.CRASH
                DiagFilter.AUTH -> entry.category == LogCategory.AUTH
                DiagFilter.HTTP -> entry.category == LogCategory.HTTP
                DiagFilter.APP_REMOTE -> entry.category == LogCategory.APP_REMOTE
                DiagFilter.PLAYBACK -> entry.category == LogCategory.PLAYBACK
            }
        }
    }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Ohne weight nimmt ein langer Titel bei großer Schrift die ganze Zeile ein und verdrängt den Schließen-Knopf
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = CircleShape,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(
                                imageVector = Icons.Filled.BugReport,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = strings.diagnostics,
                            style = MaterialTheme.typography.titleLargeEmphasized,
                        )
                        Text(
                            text = "${texts.entryCount(entries.size)} • ${texts.tapForDetails}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                FilledTonalIconButton(
                    onClick = onDismiss,
                    shapes = IconButtonDefaults.shapes(
                        shape = CircleShape,
                        pressedShape = RoundedCornerShape(12.dp),
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = texts.close,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Aktionsleiste: Alles kopieren, Teilen, Leeren
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        val report = DiagnosticsLogger.buildFullReport(extraStateSummary)
                        copyToClipboard(context, report, texts.reportCopied)
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(texts.copyReport)
                }

                FilledTonalButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        val report = DiagnosticsLogger.buildFullReport(extraStateSummary)
                        shareReport(context, report, texts.shareReport)
                    },
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = texts.share,
                        modifier = Modifier.size(18.dp),
                    )
                }

                FilledTonalButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Reject)
                        DiagnosticsLogger.clearLogs()
                    },
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = texts.clearLog,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Filter-Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DiagFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = activeFilter == filter,
                        onClick = { activeFilter = filter },
                        label = { Text(strings.diagFilterLabel(filter)) },
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                lastCrash?.let { crash ->
                    item(key = "last_crash_card") {
                        CrashBannerCard(
                            crash = crash,
                            onCopy = {
                                copyToClipboard(context, crash.toFormattedReport(), texts.crashCopied)
                            },
                            onDismiss = { DiagnosticsLogger.dismissCrashReport() },
                        )
                    }
                }

                if (filteredEntries.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = texts.noEntries,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    items(
                        items = filteredEntries,
                        key = { it.id },
                        contentType = { "diagnostic_entry" },
                    ) { entry ->
                        DiagnosticEntryCard(
                            entry = entry,
                            onCopyEntry = {
                                val text = buildString {
                                    appendLine("[${entry.formattedTime}] [${entry.level.badge}] [${entry.category.label}]")
                                    appendLine(entry.message)
                                    if (!entry.details.isNullOrBlank()) {
                                        appendLine()
                                        appendLine(entry.details)
                                    }
                                }
                                copyToClipboard(context, text, texts.entryCopied)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CrashBannerCard(
    crash: CrashReport,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    var expanded by remember { mutableStateOf(true) }
    val texts = LocalAppStrings.current.support
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable { expanded = !expanded },
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "${texts.lastCrash} (${crash.formattedTime})",
                            style = MaterialTheme.typography.labelSmallEmphasized,
                        )
                        Text(
                            text = "${crash.exceptionType}: ${crash.message}",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                        )
                    }
                }
                IconButton(onClick = onCopy) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = texts.copyCrash,
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = crash.stackTrace.trim(),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Color.Black.copy(alpha = 0.25f),
                                RoundedCornerShape(12.dp),
                            )
                            .padding(10.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onCopy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        ) {
                            Text(texts.copyStackTrace)
                        }
                        TextButton(onClick = onDismiss) {
                            Text(texts.hide)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticEntryCard(
    entry: DiagnosticEntry,
    onCopyEntry: () -> Unit,
) {
    var expanded by remember { mutableStateOf(entry.level == LogLevel.ERROR || entry.level == LogLevel.CRASH) }
    val badgeColor = when (entry.level) {
        LogLevel.INFO -> MaterialTheme.colorScheme.primary
        LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
        LogLevel.ERROR, LogLevel.CRASH -> MaterialTheme.colorScheme.error
    }

    Surface(
        color = when (entry.level) {
            LogLevel.ERROR, LogLevel.CRASH -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.38f)
            LogLevel.WARN -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.32f)
            LogLevel.INFO -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { expanded = !expanded },
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        color = badgeColor.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = entry.level.badge,
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = entry.category.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        text = entry.formattedTime.substringAfter(' '),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                IconButton(
                    onClick = onCopyEntry,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = LocalAppStrings.current.support.copyEntry,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Text(
                text = entry.message,
                style = MaterialTheme.typography.bodyMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (!entry.details.isNullOrBlank()) {
                AnimatedVisibility(visible = expanded) {
                    Text(
                        text = entry.details,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
                                RoundedCornerShape(10.dp),
                            )
                            .padding(10.dp),
                    )
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String, toastMessage: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Expressify Diagnose", text))
    Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
}

private fun shareReport(context: Context, text: String, title: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Expressify – $title")
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val chooser = Intent.createChooser(sendIntent, title)
        // Expressify nimmt selbst Text entgegen und stünde sonst mit in der Auswahl
        .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
    context.startActivity(chooser)
}
