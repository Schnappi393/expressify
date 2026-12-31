package com.spotify.expressive.ui.player

import com.spotify.expressive.ui.i18n.deviceTexts
import com.spotify.expressive.ui.i18n.LocalAppStrings
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotify.expressive.data.audio.AudioOutputRouteType
import com.spotify.expressive.data.audio.EqualizerManager
import com.spotify.expressive.data.audio.EqualizerPreset
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveEqualizerSheet(
    equalizerManager: EqualizerManager,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberExpandedModalSheetState()
    val state by equalizerManager.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val texts = strings.deviceTexts
    val haptics = LocalHapticFeedback.current
    // AOSP MusicFX (z. B. Google Pixel) prüft getCallingPackage() und schließt sofort,
    // wenn der Intent mit startActivity() statt startActivityForResult() gestartet wird.
    val systemEqLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { /* Ergebnis optional – Equalizer-Einstellungen werden direkt vom System übernommen */ }

    var showSaveCustomDialog by remember { mutableStateOf(false) }
    var customPresetName by remember { mutableStateOf("") }

    val allPresets = state.allPresets
    val currentRoute = state.activeOutput.routeType

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 420.dp, max = 760.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header with Master Switch & Active Output Route Badge
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = MaterialShapes.Cookie9Sided.toShape(),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Equalizer,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Expressive Equalizer",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = routeIcon(currentRoute),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = listOf(
                                        texts.routeShortName(currentRoute),
                                        state.activeOutput.deviceName.takeIf { it.isNotBlank() }?.let { "($it)" },
                                    ).filterNotNull().joinToString(" "),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Switch(
                        checked = state.enabled,
                        onCheckedChange = { enabled ->
                            haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                            equalizerManager.setEnabled(enabled)
                        }
                    )
                }
            }

            // Preset Carousel + Save Custom Button
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = texts.eqPresets,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalIconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    equalizerManager.resetToFlat()
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = texts.eqResetCd,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            FilledTonalIconButton(
                                onClick = {
                                    customPresetName = ""
                                    showSaveCustomDialog = true
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = texts.eqSaveCd,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(allPresets, key = { it.id }) { preset ->
                            val selected = state.activePresetId == preset.id
                            PresetCard(
                                preset = preset,
                                selected = selected,
                                onSelect = {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    equalizerManager.selectPreset(preset.id)
                                },
                                onDelete = if (preset.isCustom) {
                                    { equalizerManager.deleteCustomPreset(preset.id) }
                                } else null
                            )
                        }
                    }
                }
            }

            // Real-time Bézier Frequency Curve + Vertical 5-Band Sliders
            item {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Bézier Curve Canvas
                        BezierFrequencyResponseCanvas(
                            bandGainsDb = state.bandGainsDb,
                            enabled = state.enabled,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(116.dp)
                        )

                        // 5 Vertical Frequency Band Sliders (gleichmäßig verteilt via Modifier.weight(1f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            state.bandLabels.forEachIndexed { index, freqLabel ->
                                val gain = state.bandGainsDb.getOrElse(index) { 0f }
                                VerticalEqBandSlider(
                                    label = freqLabel,
                                    gainDb = gain,
                                    enabled = state.enabled,
                                    onGainChange = { newGain ->
                                        equalizerManager.setBandGain(index, newGain)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        }
                    }
                }
            }

            // Bass-Punch & Raumklang (Virtualizer)
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = texts.eqDynamics,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )

                        // Bass-Punch
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = texts.eqBassPunch,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp)
                                )
                                Text(
                                    text = "${state.bassBoostPercent.roundToInt()}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Slider(
                                value = state.bassBoostPercent,
                                onValueChange = { equalizerManager.setBassBoost(it) },
                                valueRange = 0f..100f,
                                enabled = state.enabled
                            )
                        }

                        // Virtualizer / Spatial Soundstage
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = texts.eqSpatial,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp)
                                )
                                Text(
                                    text = "${state.virtualizerPercent.roundToInt()}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Slider(
                                value = state.virtualizerPercent,
                                onValueChange = { equalizerManager.setVirtualizer(it) },
                                valueRange = 0f..100f,
                                enabled = state.enabled
                            )
                        }
                    }
                }
            }

            // Auto-Preset per Audio Output Route
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = texts.eqAuto,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = texts.eqAutoSub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = state.autoSwitchEnabled,
                                onCheckedChange = { equalizerManager.setAutoSwitchEnabled(it) }
                            )
                        }

                        if (state.autoSwitchEnabled) {
                            AudioOutputRouteType.entries.forEach { route ->
                                val assignedId = state.autoRoutePresets[route.id] ?: EqualizerManager.PRESET_FLAT_ID
                                val assignedName = allPresets.firstOrNull { it.id == assignedId }?.let { texts.presetName(it) } ?: texts.eqFlatName
                                RoutePresetRow(
                                    route = route,
                                    isCurrentRoute = currentRoute == route,
                                    assignedPresetName = assignedName,
                                    onCyclePreset = {
                                        val idx = allPresets.indexOfFirst { it.id == assignedId }
                                        val next = allPresets[(idx + 1).mod(allPresets.size.coerceAtLeast(1))]
                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        equalizerManager.setAutoPresetForRoute(route, next.id)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Native Android System Equalizer Button (mit sauberem Fallback auf Toneinstellungen)
            item {
                FilledTonalButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        val eqIntent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, equalizerManager.currentAudioSessionId)
                            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                        }
                        val openedSystemEq = try {
                            if (eqIntent.resolveActivity(context.packageManager) != null) {
                                systemEqLauncher.launch(eqIntent)
                                true
                            } else {
                                false
                            }
                        } catch (_: Throwable) {
                            false
                        }
                        if (!openedSystemEq) {
                            val openedSoundSettings = try {
                                val soundIntent = Intent(Settings.ACTION_SOUND_SETTINGS)
                                if (soundIntent.resolveActivity(context.packageManager) != null) {
                                    context.startActivity(soundIntent)
                                    Toast.makeText(
                                        context,
                                        texts.eqSoundSettingsOpened,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    true
                                } else {
                                    false
                                }
                            } catch (_: Throwable) {
                                false
                            }
                            if (!openedSoundSettings) {
                                Toast.makeText(
                                    context,
                                    texts.eqUnavailable,
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = texts.eqOpenSystem,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showSaveCustomDialog) {
        AlertDialog(
            onDismissRequest = { showSaveCustomDialog = false },
            title = { Text(texts.eqSaveTitle) },
            text = {
                OutlinedTextField(
                    value = customPresetName,
                    onValueChange = { customPresetName = it },
                    label = { Text(texts.eqSaveLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (customPresetName.isNotBlank()) {
                            equalizerManager.saveCustomPreset(customPresetName)
                            showSaveCustomDialog = false
                        }
                    }
                ) {
                    Text(texts.alarmSave)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveCustomDialog = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}

@Composable
private fun BezierFrequencyResponseCanvas(
    bandGainsDb: List<Float>,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val primaryColor = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val bandCount = bandGainsDb.size.coerceAtLeast(1)

    // Weiche Animation der Frequenzbänder beim Preset-Wechsel
    val animatedGains = List(bandCount) { idx ->
        val target = bandGainsDb.getOrElse(idx) { 0f }
        val anim by animateFloatAsState(
            targetValue = target,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
            label = "eqBandCurve_$idx",
        )
        anim
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val padY = 16.dp.toPx()
        val midY = h / 2f
        val usableHalfH = ((h - 2f * padY) / 2f).coerceAtLeast(1f)
        val maxDb = 8f

        // Center 0dB line + +/-4dB reference lines inside 16.dp vertical padding
        drawLine(
            color = gridColor,
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = 2f
        )
        drawLine(
            color = gridColor.copy(alpha = 0.22f),
            start = Offset(0f, midY - usableHalfH * 0.5f),
            end = Offset(w, midY - usableHalfH * 0.5f),
            strokeWidth = 1f
        )
        drawLine(
            color = gridColor.copy(alpha = 0.22f),
            start = Offset(0f, midY + usableHalfH * 0.5f),
            end = Offset(w, midY + usableHalfH * 0.5f),
            strokeWidth = 1f
        )

        if (animatedGains.isEmpty()) return@Canvas

        // Exakte horizontale Ausrichtung mit den Mitten der Modifier.weight(1f) Slider-Spalten
        val colWidth = w / animatedGains.size.coerceAtLeast(1).toFloat()
        val points = animatedGains.mapIndexed { index, db ->
            val x = colWidth * index + colWidth / 2f
            val normalized = (db.coerceIn(-maxDb, maxDb) / maxDb)
            val y = (midY - normalized * usableHalfH).coerceIn(padY, h - padY)
            Offset(x, y)
        }

        val curvePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 0 until points.size - 1) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val controlX1 = (p0.x + p1.x) / 2f
                val controlY1 = p0.y
                val controlX2 = (p0.x + p1.x) / 2f
                val controlY2 = p1.y
                cubicTo(controlX1, controlY1, controlX2, controlY2, p1.x, p1.y)
            }
        }

        val bottomY = h - padY * 0.35f
        val fillPath = Path().apply {
            addPath(curvePath)
            lineTo(points.last().x, bottomY)
            lineTo(points.first().x, bottomY)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0.32f),
                    primaryColor.copy(alpha = 0.02f)
                ),
                startY = padY,
                endY = bottomY,
            )
        )

        drawPath(
            path = curvePath,
            color = primaryColor,
            style = Stroke(width = 5.5f, cap = StrokeCap.Round)
        )

        points.forEach { pt ->
            drawCircle(
                color = primaryColor,
                radius = 6.5f,
                center = pt
            )
        }
    }
}

@Composable
private fun VerticalEqBandSlider(
    label: String,
    gainDb: Float,
    enabled: Boolean,
    onGainChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxDb = 8f
    val targetNormalized = ((gainDb.coerceIn(-maxDb, maxDb) + maxDb) / (2f * maxDb)).coerceIn(0f, 1f)
    val animatedNormalized by animateFloatAsState(
        targetValue = targetNormalized,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "eqSliderThumb_$label",
    )
    val accentColor = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val texts = LocalAppStrings.current.deviceTexts
    val formattedDb = remember(gainDb, texts) {
        val rounded = (gainDb * 2f).roundToInt() / 2f
        when {
            kotlin.math.abs(rounded) < 0.05f -> texts.decibel(0f)
            rounded > 0f -> texts.decibel(rounded)
            else -> texts.decibel(rounded)
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Text(
            text = formattedDb,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = accentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .width(34.dp)
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        val h = size.height.coerceAtLeast(1).toFloat()
                        val pad = 12.dp.toPx()
                        val usableH = (h - 2f * pad).coerceAtLeast(1f)
                        val y = (change.position.y - pad).coerceIn(0f, usableH)
                        val frac = 1f - (y / usableH)
                        val db = (frac * 2f * maxDb) - maxDb
                        onGainChange((db * 2f).roundToInt() / 2f)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val h = size.height
                val pad = 12.dp.toPx()
                val midY = h / 2f
                val thumbY = (1f - animatedNormalized) * (h - 2f * pad) + pad

                // Track background
                drawLine(
                    color = Color.Gray.copy(alpha = 0.28f),
                    start = Offset(cx, pad),
                    end = Offset(cx, h - pad),
                    strokeWidth = 10f,
                    cap = StrokeCap.Round
                )

                // Active fill from center 0dB to thumb
                drawLine(
                    color = accentColor,
                    start = Offset(cx, midY),
                    end = Offset(cx, thumbY),
                    strokeWidth = 10f,
                    cap = StrokeCap.Round
                )

                // Thumb
                drawCircle(
                    color = accentColor,
                    radius = 10.5f,
                    center = Offset(cx, thumbY)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
        )
    }
}

@Composable
private fun PresetCard(
    preset: EqualizerPreset,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val texts = LocalAppStrings.current.deviceTexts
    val bg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        label = "presetBg"
    )
    val border by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            Color.Transparent
        },
        label = "presetBorder"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = bg,
        border = BorderStroke(1.5.dp, border),
        modifier = Modifier
            .width(172.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onSelect)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = texts.presetName(preset),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (onDelete != null) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = LocalAppStrings.current.delete,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { onDelete() }
                    )
                }
            }
            Text(
                text = texts.presetSubtitle(preset),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RoutePresetRow(
    route: AudioOutputRouteType,
    isCurrentRoute: Boolean,
    assignedPresetName: String,
    onCyclePreset: () -> Unit,
) {
    val texts = LocalAppStrings.current.deviceTexts
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isCurrentRoute) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onCyclePreset)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = routeIcon(route),
                    contentDescription = null,
                    tint = if (isCurrentRoute) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = texts.routeName(route),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isCurrentRoute) FontWeight.Bold else FontWeight.Medium
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    text = assignedPresetName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

private fun routeIcon(route: AudioOutputRouteType) = when (route) {
    AudioOutputRouteType.USB_DAC -> Icons.Rounded.Usb
    AudioOutputRouteType.BLUETOOTH -> Icons.Rounded.Bluetooth
    AudioOutputRouteType.WIRED_IEM -> Icons.Rounded.Headphones
    AudioOutputRouteType.SPEAKER -> Icons.Rounded.Speaker
}
