@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class,
)

package com.spotify.expressive.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode as ComposeRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Tablet
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.remote.localPhoneNames
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.model.isSamePhoneName
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import java.util.Locale
import kotlin.math.roundToInt

/** Geräteauswahl für Spotify Connect: aktives Gerät mit Lautstärke, darunter alle wählbaren Geräte. */
@Composable
internal fun ConnectHubSheet(
    devices: List<PlaybackDevice>,
    deviceSwitch: PlayerViewModel.DeviceSwitchUiState,
    isPlaying: Boolean,
    isRemoteConnected: Boolean,
    isRemoteConnecting: Boolean,
    needsRemoteAuthorization: Boolean,
    onDismiss: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onSwitchToThisPhone: () -> Unit,
    onReconnectRemote: () -> Unit,
    onAuthorizeRemote: () -> Unit,
    onOpenOfficialSpotify: () -> Unit,
    onStartPolling: () -> Unit,
    onStopPolling: () -> Unit,
    onSetVolume: (Int) -> Unit,
) {
    val texts = LocalAppStrings.current.playerTexts
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val phoneNames = remember(context) { localPhoneNames(context) }

    DisposableEffect(Unit) {
        onStartPolling()
        onDispose { onStopPolling() }
    }

    val thisPhone = remember(devices, phoneNames) {
        devices.firstOrNull { it.isSmartphone && isSamePhoneName(it.name, phoneNames) }
    }
    val switchingToPhone = deviceSwitch.isRunning && deviceSwitch.targetId == PlayerViewModel.THIS_PHONE_ID
    // Eigene Zeile nur, solange Spotify dieses Handy nicht ohnehin in der Liste führt
    val showPhoneRow = thisPhone == null && (switchingToPhone || devices.none { it.isSmartphone && it.isActive })

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedModalSheetState(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HubHeader()

            ActiveDeviceCard(
                device = devices.firstOrNull { it.isActive },
                isSwitching = deviceSwitch.isRunning,
                switchesToPhone = switchingToPhone,
                isPlaying = isPlaying,
                onSetVolume = onSetVolume,
            )

            AnimatedVisibility(visible = deviceSwitch.errorMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = deviceSwitch.errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }

            Text(
                text = texts.availableDevices,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            val rowCount = devices.size + if (showPhoneRow) 1 else 0
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                devices.forEachIndexed { index, device ->
                    key(device.id) {
                        val isTarget = deviceSwitch.isRunning && deviceSwitch.targetId == device.id
                        val kind = if (device.id == thisPhone?.id) texts.thisPhone else texts.deviceType(device.type)
                        val volume = device.volumePercent?.takeIf { device.supportsVolume }
                            ?.let { " • " + texts.volumePercent.fill("percent" to it) }.orEmpty()
                        DeviceRow(
                            icon = connectDeviceIcon(device.type),
                            title = device.name,
                            subtitle = when {
                                isTarget -> texts.connectingTo
                                device.isRestricted -> texts.deviceNotControllable
                                else -> kind + volume
                            },
                            isActive = device.isActive,
                            isSwitching = isTarget,
                            isPlaying = isPlaying,
                            enabled = !device.isRestricted,
                            shape = segmentShape(index = index, count = rowCount),
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                onSelectDevice(device.id)
                            },
                        )
                    }
                }
                // Am Ende, damit beim Auftauchen keine andere Zeile unter dem Finger wegrutscht
                if (showPhoneRow) {
                    DeviceRow(
                        icon = Icons.Rounded.Smartphone,
                        title = texts.thisPhone,
                        subtitle = when {
                            switchingToPhone -> texts.connectingTo
                            isRemoteConnected -> texts.takeOverHere
                            else -> texts.wakeAndPlay
                        },
                        isActive = switchingToPhone,
                        isSwitching = switchingToPhone,
                        isPlaying = isPlaying,
                        enabled = true,
                        shape = segmentShape(index = devices.size, count = rowCount),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            if (!switchingToPhone) onSwitchToThisPhone()
                        },
                    )
                }
            }

            if (devices.isEmpty()) {
                Text(
                    text = texts.searchingDevices,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            RemoteConnectionRow(
                isConnected = isRemoteConnected,
                isConnecting = isRemoteConnecting,
                needsAuthorization = needsRemoteAuthorization,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    if (needsRemoteAuthorization) onAuthorizeRemote() else onReconnectRemote()
                },
            )

            Text(
                text = texts.sleepingDevicesHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            if (!isRemoteConnected && devices.none { it.isSmartphone }) {
                FilledTonalButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onOpenOfficialSpotify()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(LocalAppStrings.current.errOpenSpotify)
                }
            }
        }
    }
}

@Composable
private fun HubHeader() {
    val texts = LocalAppStrings.current.playerTexts
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = MaterialShapes.Cookie9Sided.toShape(),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Devices,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Column {
            Text(
                text = texts.connectHub,
                style = MaterialTheme.typography.titleLargeEmphasized,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = texts.deviceDiscovery,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun ActiveDeviceCard(
    device: PlaybackDevice?,
    isSwitching: Boolean,
    switchesToPhone: Boolean,
    isPlaying: Boolean,
    onSetVolume: (Int) -> Unit,
) {
    val texts = LocalAppStrings.current.playerTexts
    val motion = MaterialTheme.motionScheme
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .animateContentSize(motion.defaultSpatialSpec())
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                    if (isSwitching) {
                        LoadingIndicator(color = MaterialTheme.colorScheme.onPrimaryContainer)
                    } else {
                        Icon(
                            imageVector = device?.let { connectDeviceIcon(it.type) } ?: Icons.Rounded.Devices,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    if (device != null || isSwitching) {
                        Text(
                            text = if (isSwitching) texts.connectingTo else texts.playingOn,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    Text(
                        text = when {
                            device != null -> device.name
                            switchesToPhone -> texts.thisPhone
                            else -> texts.noActiveDevice
                        },
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (device != null && !isSwitching) SoundWaveIndicator(isPlaying)
            }
            if (device != null && !isSwitching && device.supportsVolume && !device.isRestricted) {
                Spacer(Modifier.height(8.dp))
                key(device.id) { VolumeRow(volumePercent = device.volumePercent ?: DEFAULT_VOLUME, onSetVolume = onSetVolume) }
            }
        }
    }
}

@Composable
private fun VolumeRow(volumePercent: Int, onSetVolume: (Int) -> Unit) {
    var isDragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(volumePercent.toFloat()) }
    // Während der Finger am Regler ist, zählt nur er; sonst zieht die nächste Abfrage den Regler zurück
    val shown = if (isDragging) dragValue else volumePercent.toFloat()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.VolumeDown,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Slider(
            value = shown,
            onValueChange = { value ->
                isDragging = true
                val changed = value.roundToInt() != dragValue.roundToInt()
                dragValue = value
                if (changed) onSetVolume(value.roundToInt())
            },
            onValueChangeFinished = {
                onSetVolume(dragValue.roundToInt())
                isDragging = false
            },
            valueRange = 0f..100f,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = "${shown.roundToInt()}%",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun DeviceRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isActive: Boolean,
    isSwitching: Boolean,
    isPlaying: Boolean,
    enabled: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(
        targetValue = if (isActive) colors.secondaryContainer else colors.surfaceContainerHigh,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "connectDeviceBg",
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = background,
        contentColor = if (isActive) colors.onSecondaryContainer else colors.onSurface,
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { selected = isActive },
    ) {
        Row(
            modifier = Modifier
                .graphicsLayer { alpha = if (enabled) 1f else DISABLED_ALPHA }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = if (isActive) colors.primary else colors.surfaceContainerHighest,
                contentColor = if (isActive) colors.onPrimary else colors.onSurfaceVariant,
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isActive) colors.onSecondaryContainer else colors.onSurfaceVariant,
                )
            }
            when {
                isSwitching -> CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.5.dp,
                    color = colors.primary,
                )

                isActive -> SoundWaveIndicator(isPlaying)
            }
        }
    }
}

@Composable
private fun RemoteConnectionRow(
    isConnected: Boolean,
    isConnecting: Boolean,
    needsAuthorization: Boolean,
    onClick: () -> Unit,
) {
    val texts = LocalAppStrings.current.playerTexts
    Surface(
        onClick = onClick,
        enabled = !isConnecting && !isConnected,
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Link,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = texts.localAppRemote, style = MaterialTheme.typography.titleSmallEmphasized)
                Text(
                    text = when {
                        isConnected -> texts.remoteConnected
                        isConnecting -> texts.remoteConnecting
                        needsAuthorization -> texts.remoteNeedsAuth
                        else -> texts.remoteTapToConnect
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when {
                isConnecting -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )

                isConnected -> Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private val PlaybackDevice.isSmartphone: Boolean get() = type.equals("Smartphone", ignoreCase = true)

/** Zusammengehörige Zeilen: außen stark, innen nur leicht gerundet. */
private fun segmentShape(index: Int, count: Int): RoundedCornerShape {
    val top = if (index == 0) 22.dp else 6.dp
    val bottom = if (index == count - 1) 22.dp else 6.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

private fun connectDeviceIcon(type: String): ImageVector = when (type.lowercase(Locale.ROOT)) {
    "computer" -> Icons.Rounded.Computer
    "smartphone" -> Icons.Rounded.Smartphone
    "tablet" -> Icons.Rounded.Tablet
    "watch", "wearable" -> Icons.Rounded.Watch
    "tv", "cast_video" -> Icons.Rounded.Tv
    "avr", "stb", "audio_dongle" -> Icons.Rounded.Router
    "game_console", "gameconsole" -> Icons.Rounded.SportsEsports
    else -> Icons.Rounded.Speaker
}

/** Bewegt sich nur, solange wirklich Musik läuft. */
@Composable
private fun SoundWaveIndicator(isPlaying: Boolean) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(22.dp)
            .padding(horizontal = 4.dp),
    ) {
        if (isPlaying) {
            val transition = rememberInfiniteTransition(label = "soundWave")
            repeat(WAVE_BARS) { index ->
                val fraction = transition.animateFloat(
                    initialValue = WAVE_REST,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 420 + index * 90, easing = FastOutSlowInEasing),
                        repeatMode = ComposeRepeatMode.Reverse,
                    ),
                    label = "waveBar_$index",
                )
                WaveBar { fraction.value }
            }
        } else {
            repeat(WAVE_BARS) { WaveBar { WAVE_REST } }
        }
    }
}

@Composable
private fun WaveBar(fraction: () -> Float) {
    Box(
        modifier = Modifier
            .width(3.5.dp)
            .height(20.dp)
            .graphicsLayer { scaleY = fraction() }
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary),
    )
}

private const val WAVE_BARS = 4
private const val WAVE_REST = 0.25f
private const val DEFAULT_VOLUME = 50
private const val DISABLED_ALPHA = 0.5f
