@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.spotify.expressive.ui.settings

import com.spotify.expressive.ui.components.statusBarScrim
import com.spotify.expressive.ui.i18n.settingsTexts
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spotify.expressive.R
import com.spotify.expressive.data.settings.AccentPreset
import com.spotify.expressive.data.settings.AppIconManager
import com.spotify.expressive.data.settings.AppIconOption
import com.spotify.expressive.data.settings.AppSettings
import com.spotify.expressive.data.settings.SettingsRepository
import com.spotify.expressive.data.settings.ThemeMode
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.MorphingPlayPauseButton
import com.spotify.expressive.ui.components.WavyLinearProgressIndicator
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.theme.SpotifyClassicGreen

private data class DesignStudioThemePreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val previewBg: Color,
    val previewAccent: Color,
    val targetThemeMode: ThemeMode,
    val targetAccentPreset: AccentPreset,
)

/**
 * **Design-Studio & App-Icon-Wechsler (`DesignStudioScreen`)**:
 * - Interaktive Live-Vorschau-Karte (Mini-Player, Buttons & Navigation reagieren sofort)
 * - 4 kuratierte Theme-Modi: Album-Dynamisch, Pure OLED Schwarz (#000000), System Material You & Spotify Classic Grün (#1DB954)
 * - 5 adaptive Launcher-Icons mit sicherem `<activity-alias>`-Wechsel (OAuth-Deep-Links bleiben unberührt)
 */
@Composable
fun DesignStudioScreen(
    settings: AppSettings,
    settingsRepository: SettingsRepository,
    playerState: PlayerUiState,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val strings = LocalAppStrings.current
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val texts = strings.settingsTexts

    var previewPlaying by remember { mutableStateOf(true) }
    var activeIcon by remember(settings.selectedAppIconId) { mutableStateOf(AppIconManager.getCurrentEnabledIcon(context)) }

    LaunchedEffect(Unit) {
        val enabledNow = AppIconManager.getCurrentEnabledIcon(context)
        activeIcon = enabledNow
        if (settings.selectedAppIconId != enabledNow.id) {
            settingsRepository.setSelectedAppIconId(enabledNow.id)
        }
    }

    val themePresets = remember(strings) {
        listOf(
            DesignStudioThemePreset(
                id = "dynamic_album",
                title = strings.presetDynamicTitle,
                subtitle = strings.presetDynamicSub,
                icon = Icons.Filled.AutoAwesome,
                previewBg = Color(0xFF161326),
                previewAccent = Color(0xFFA78BFA),
                targetThemeMode = ThemeMode.DARK,
                targetAccentPreset = AccentPreset.DYNAMIC_ALBUM,
            ),
            DesignStudioThemePreset(
                id = "pure_oled",
                title = strings.presetOledTitle,
                subtitle = strings.presetOledSub,
                icon = Icons.Filled.DarkMode,
                previewBg = Color(0xFF000000),
                previewAccent = Color(0xFF38BDF8),
                targetThemeMode = ThemeMode.OLED_BLACK,
                targetAccentPreset = AccentPreset.DYNAMIC_ALBUM,
            ),
            DesignStudioThemePreset(
                id = "material_you",
                title = strings.presetMaterialYouTitle,
                subtitle = strings.presetMaterialYouSub,
                icon = Icons.Filled.Palette,
                previewBg = Color(0xFF1A221B),
                previewAccent = Color(0xFFA6E3A1),
                targetThemeMode = ThemeMode.SYSTEM,
                targetAccentPreset = AccentPreset.MATERIAL_YOU,
            ),
            DesignStudioThemePreset(
                id = "spotify_classic",
                title = strings.presetSpotifyClassicTitle,
                subtitle = strings.presetSpotifyClassicSub,
                icon = Icons.Filled.ColorLens,
                previewBg = Color(0xFF0D0F0E),
                previewAccent = SpotifyClassicGreen,
                targetThemeMode = ThemeMode.DARK,
                targetAccentPreset = AccentPreset.SPOTIFY_GREEN,
            ),
        )
    }

    val selectedPresetId = when {
        settings.themeMode == ThemeMode.OLED_BLACK && settings.accentPreset == AccentPreset.DYNAMIC_ALBUM -> "pure_oled"
        settings.accentPreset == AccentPreset.MATERIAL_YOU -> "material_you"
        settings.accentPreset == AccentPreset.SPOTIFY_GREEN -> "spotify_classic"
        settings.accentPreset == AccentPreset.DYNAMIC_ALBUM -> "dynamic_album"
        else -> ""
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarScrim(MaterialTheme.colorScheme.background, statusBarTopPadding),
        contentPadding = PaddingValues(
            start = 18.dp,
            end = 18.dp,
            top = statusBarTopPadding + 10.dp,
            bottom = bottomContentPadding + 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header
        item(key = "design_studio_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = {
                        if (settings.hapticFeedbackEnabled) {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        }
                        onBack()
                    },
                    shapes = IconButtonDefaults.shapes(
                        shape = CircleShape,
                        pressedShape = RoundedCornerShape(12.dp),
                    ),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = strings.back,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = strings.designStudioTitle,
                        style = MaterialTheme.typography.headlineMediumEmphasized,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = strings.designStudioSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 1. Interaktive Live-Vorschau-Karte
        item(key = "design_studio_live_preview") {
            DesignStudioLivePreviewCard(
                playerState = playerState,
                isPlaying = previewPlaying,
                expressiveShapes = settings.expressiveShapes,
                onTogglePlay = {
                    if (settings.hapticFeedbackEnabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    }
                    previewPlaying = !previewPlaying
                },
            )
        }

        // 2. Farb- & Theme-Modi (4 Haupt-Modi)
        item(key = "design_studio_theme_modes") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialShapes.Cookie9Sided.toShape(),
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Palette,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column {
                            Text(
                                text = strings.colorAndThemeModes,
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = strings.colorAndThemeModesSub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    themePresets.forEach { preset ->
                        val isSelected = selectedPresetId == preset.id
                        val borderColor by animateColorAsState(
                            targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            label = "presetBorder_${preset.id}",
                        )
                        val cardBg by animateColorAsState(
                            targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                            label = "presetBg_${preset.id}",
                        )

                        Surface(
                            onClick = {
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                }
                                settingsRepository.applyDesignPreset(
                                    themeMode = preset.targetThemeMode,
                                    accentPreset = preset.targetAccentPreset,
                                )
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = cardBg,
                            border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                // Mini-Farbswatch
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(preset.previewBg)
                                        .border(1.5.dp, preset.previewAccent.copy(alpha = 0.85f), RoundedCornerShape(14.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = preset.icon,
                                        contentDescription = null,
                                        tint = preset.previewAccent,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = preset.title,
                                        style = MaterialTheme.typography.titleSmallEmphasized,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = preset.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = strings.active,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = strings.brightnessAndBackground,
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            val selected = settings.themeMode == mode
                            Surface(
                                onClick = {
                                    if (settings.hapticFeedbackEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    }
                                    settingsRepository.setThemeMode(mode)
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            ) {
                                Text(
                                    text = strings.themeModeLabel(mode),
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = strings.accentColor,
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AccentPreset.entries.forEach { preset ->
                            val selected = settings.accentPreset == preset
                            Surface(
                                onClick = {
                                    if (settings.hapticFeedbackEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    }
                                    settingsRepository.setAccentPreset(preset)
                                },
                                shape = RoundedCornerShape(50),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(13.dp)
                                            .clip(CircleShape)
                                            .background(Color(preset.colorHex))
                                            .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                                    )
                                    Text(
                                        text = strings.accentPresetLabel(preset),
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { settingsRepository.setExpressiveShapes(!settings.expressiveShapes) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = strings.expressiveCoverShapes,
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = strings.expressiveCoverShapesSub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.expressiveShapes,
                            onCheckedChange = settingsRepository::setExpressiveShapes,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { settingsRepository.setCompactTrackList(!settings.compactTrackList) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = strings.compactTrackLists,
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = strings.compactTrackListsSub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.compactTrackList,
                            onCheckedChange = settingsRepository::setCompactTrackList,
                        )
                    }
                }
            }
        }

        // 3. App-Icon-Wechsler (5 adaptive Icons)
        item(key = "design_studio_app_icons") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialShapes.Cookie9Sided.toShape(),
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Apps,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column {
                            Text(
                                text = strings.appIconSwitcher,
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = strings.appIconSwitcherSub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    AppIconOption.entries.forEach { option ->
                        val isSelected = activeIcon == option
                        val borderColor by animateColorAsState(
                            targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            label = "iconBorder_${option.id}",
                        )

                        Surface(
                            onClick = {
                                if (activeIcon == option) return@Surface
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                }
                                val ok = AppIconManager.applyIcon(context, option)
                                if (ok) {
                                    activeIcon = option
                                    settingsRepository.setSelectedAppIconId(option.id)
                                    onShowMessage(texts.iconUpdated)
                                } else {
                                    onShowMessage(texts.iconFailed)
                                }
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                AppIconPreviewBadge(option = option)

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = option.label,
                                        style = MaterialTheme.typography.titleSmallEmphasized,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = texts.iconSubtitle(option),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                if (isSelected) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = strings.activeIconCd,
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppIconPreviewBadge(option: AppIconOption) {
    val bgDrawable = when (option) {
        AppIconOption.EXPRESSIVE -> R.drawable.ic_launcher_background
        AppIconOption.CLASSIC_GREEN -> R.drawable.ic_icon_bg_pure_black
        AppIconOption.OLED_MINIMAL -> R.drawable.ic_icon_bg_pure_black
        AppIconOption.MATERIAL_YOU -> R.drawable.ic_icon_bg_material_you
        AppIconOption.NEON_MIDNIGHT -> R.drawable.ic_icon_bg_neon_midnight
    }
    val fgDrawable = when (option) {
        AppIconOption.EXPRESSIVE -> R.drawable.ic_launcher_foreground
        AppIconOption.CLASSIC_GREEN -> R.drawable.ic_icon_fg_classic_green
        AppIconOption.OLED_MINIMAL -> R.drawable.ic_icon_fg_oled_minimal
        AppIconOption.MATERIAL_YOU -> R.drawable.ic_icon_fg_material_you
        AppIconOption.NEON_MIDNIGHT -> R.drawable.ic_icon_fg_neon_midnight
    }

    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(id = bgDrawable),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
        )
        Image(
            painter = painterResource(id = fgDrawable),
            contentDescription = option.label,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun DesignStudioLivePreviewCard(
    playerState: PlayerUiState,
    isPlaying: Boolean,
    expressiveShapes: Boolean,
    onTogglePlay: () -> Unit,
) {
    val previewTitle = playerState.title.ifBlank { "Blinding Lights" }
    val previewArtist = playerState.artist.ifBlank { "The Weeknd • ${LocalAppStrings.current.settingsTexts.previewLabel}" }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                            MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ),
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = LocalAppStrings.current.livePreview,
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.ExtraBold,
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = if (isPlaying) LocalAppStrings.current.active else LocalAppStrings.current.paused,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }

            // Mini-Player Live-Vorschau
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ArtworkImage(
                            imageUrl = playerState.coverUrl,
                            contentDescription = previewTitle,
                            shape = if (expressiveShapes && isPlaying) {
                                MaterialShapes.Cookie9Sided.toShape()
                            } else {
                                RoundedCornerShape(12.dp)
                            },
                            modifier = Modifier.size(46.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = previewTitle,
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = previewArtist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        MorphingPlayPauseButton(
                            isPlaying = isPlaying,
                            onClick = onTogglePlay,
                            size = 42.dp,
                            iconSize = 22.dp,
                        )
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    WavyLinearProgressIndicator(
                        progress = 0.62f,
                        isPlaying = isPlaying,
                        strokeWidth = 3.dp,
                        wavelength = 22.dp,
                    )
                }
            }

            // Button- & Nav-Bar-Vorschau
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onTogglePlay,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(LocalAppStrings.current.primaryAccent, maxLines = 1)
                }
                FilledTonalButton(
                    onClick = onTogglePlay,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(LocalAppStrings.current.secondaryAccent, maxLines = 1)
                }
            }

            // Mini-Nav-Bar Vorschau
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Home,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = LocalAppStrings.current.navHome,
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Icon(
                        imageVector = Icons.Filled.LibraryMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
