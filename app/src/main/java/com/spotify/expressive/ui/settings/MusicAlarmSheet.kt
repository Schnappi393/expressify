@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.spotify.expressive.ui.settings

import com.spotify.expressive.ui.i18n.deviceTexts
import com.spotify.expressive.ui.i18n.LocalAppStrings
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.system.MusicAlarmConfig
import com.spotify.expressive.system.MusicAlarmManager
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import java.util.Locale

@Composable
fun MusicAlarmSheet(
    alarmManager: MusicAlarmManager,
    currentConfig: MusicAlarmConfig,
    isAlarmPlaying: Boolean,
    libraryRepository: LibraryRepository,
    onSaved: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val texts = strings.deviceTexts
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberExpandedModalSheetState()

    var enabled by remember(currentConfig) { mutableStateOf(currentConfig.enabled) }
    var hour by remember(currentConfig) { mutableIntStateOf(currentConfig.hour) }
    var minute by remember(currentConfig) { mutableIntStateOf(currentConfig.minute) }
    var targetType by remember(currentConfig) { mutableStateOf(currentConfig.targetType) }
    var targetPlaylistId by remember(currentConfig) { mutableStateOf(currentConfig.targetPlaylistId) }
    var targetPlaylistName by remember(currentConfig) { mutableStateOf(currentConfig.targetPlaylistName) }
    var targetPlaylistUri by remember(currentConfig) { mutableStateOf(currentConfig.targetPlaylistUri) }
    var fadeInSec by remember(currentConfig) { mutableIntStateOf(currentConfig.fadeInDurationSec) }
    var repeatDays by remember(currentConfig) { mutableStateOf(currentConfig.repeatDays) }
    var playlists by remember { mutableStateOf<List<Playlist>>(emptyList()) }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { /* Nutzer-Entscheidung akzeptieren */ }

    LaunchedEffect(Unit) {
        playlists = libraryRepository.playlists(offset = 0, limit = 30).getOrNull()?.items.orEmpty()
    }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(46.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Alarm,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = texts.alarmTitle,
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                    )
                    Text(
                        text = texts.alarmSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { checked ->
                        enabled = checked
                        if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    },
                )
            }

            if (isAlarmPlaying) {
                Button(
                    onClick = {
                        alarmManager.stopAlarmPlayback()
                        onSaved(texts.alarmStopped)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(texts.alarmStopRunning)
                }
            }

            // Zeitauswahl (Stunde : Minute)
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp, horizontal = 20.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FilledTonalIconButton(onClick = { hour = (hour + 1) % 24 }) {
                            Icon(Icons.Filled.Add, contentDescription = texts.alarmHourUp)
                        }
                        Text(
                            text = String.format(Locale.US, "%02d", hour),
                            style = MaterialTheme.typography.displaySmallEmphasized,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        FilledTonalIconButton(onClick = { hour = (hour + 23) % 24 }) {
                            Icon(Icons.Filled.Remove, contentDescription = texts.alarmHourDown)
                        }
                    }

                    Text(
                        text = ":",
                        style = MaterialTheme.typography.displaySmallEmphasized,
                        color = MaterialTheme.colorScheme.primary,
                    )

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FilledTonalIconButton(onClick = { minute = (minute + 5) % 60 }) {
                            Icon(Icons.Filled.Add, contentDescription = texts.alarmMinuteUp)
                        }
                        Text(
                            text = String.format(Locale.US, "%02d", minute),
                            style = MaterialTheme.typography.displaySmallEmphasized,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        FilledTonalIconButton(onClick = { minute = (minute + 55) % 60 }) {
                            Icon(Icons.Filled.Remove, contentDescription = texts.alarmMinuteDown)
                        }
                    }
                }
            }

            // Wiederholung (Wochentage)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (repeatDays.isEmpty()) texts.alarmRepeatOnce else texts.alarmRepeatDays,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    texts.weekdays.forEachIndexed { index, label ->
                        val dayNum = index + 1
                        val selected = dayNum in repeatDays
                        FilterChip(
                            selected = selected,
                            onClick = {
                                repeatDays = if (selected) repeatDays - dayNum else repeatDays + dayNum
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }

            // Sanftes Fade-In
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = texts.alarmFadeIn,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 60).forEach { sec ->
                        FilterChip(
                            selected = fadeInSec == sec,
                            onClick = { fadeInSec = sec },
                            label = { Text("${sec}s") },
                            leadingIcon = if (fadeInSec == sec) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                        )
                    }
                }
            }

            // Exakte Wecker-Berechtigung (Android 12+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = texts.alarmExactHint,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        },
                                    )
                                }
                            },
                        ) {
                            Text(texts.alarmAllow)
                        }
                    }
                }
            }

            // Ziel-Playlist
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = texts.alarmChooseMusic,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (targetType == MusicAlarmConfig.TARGET_LIKED_SONGS) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            targetType = MusicAlarmConfig.TARGET_LIKED_SONGS
                            targetPlaylistId = null
                            targetPlaylistUri = null
                            targetPlaylistName = "Lieblingssongs"
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Favorite,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Text(
                            text = texts.alarmShuffledName(strings.likedSongs),
                            style = MaterialTheme.typography.bodyLargeEmphasized,
                            modifier = Modifier.weight(1f),
                        )
                        if (targetType == MusicAlarmConfig.TARGET_LIKED_SONGS) {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                if (playlists.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 190.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(playlists, key = { it.id }) { pl ->
                            val selected = targetType == MusicAlarmConfig.TARGET_PLAYLIST && targetPlaylistId == pl.id
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        targetType = MusicAlarmConfig.TARGET_PLAYLIST
                                        targetPlaylistId = pl.id
                                        targetPlaylistUri = pl.uri
                                        targetPlaylistName = pl.name
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    ArtworkImage(
                                        imageUrl = pl.imageUrl,
                                        contentDescription = pl.name,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.size(36.dp),
                                    )
                                    Text(
                                        text = pl.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (selected) {
                                        Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(0.38f),
                ) {
                    Text(strings.cancel)
                }
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        val updated = MusicAlarmConfig(
                            enabled = enabled,
                            hour = hour,
                            minute = minute,
                            targetType = targetType,
                            targetPlaylistId = targetPlaylistId,
                            targetPlaylistName = targetPlaylistName,
                            targetPlaylistUri = targetPlaylistUri,
                            fadeInDurationSec = fadeInSec,
                            repeatDays = repeatDays,
                        )
                        alarmManager.updateConfig(updated)
                        val msg = if (enabled) {
                            texts.alarmSet(
                                time = String.format(Locale.US, "%02d:%02d", hour, minute),
                                name = if (targetType == MusicAlarmConfig.TARGET_LIKED_SONGS) strings.likedSongs else targetPlaylistName,
                            )
                        } else {
                            texts.alarmDisabled
                        }
                        onSaved(msg)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .weight(0.62f)
                        .height(50.dp),
                ) {
                    Text(texts.alarmSave)
                }
            }
        }
    }
}
