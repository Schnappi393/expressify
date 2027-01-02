@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.spotify.expressive.ui.settings

import com.spotify.expressive.domain.login.LoginReminderState
import com.spotify.expressive.ui.blocklist.BlocklistSettingsButton
import com.spotify.expressive.ui.components.ConfirmDialog
import com.spotify.expressive.ui.components.FittingLabel
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.statusBarScrim
import com.spotify.expressive.ui.i18n.backupTexts
import com.spotify.expressive.ui.i18n.settingsTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.settings.AppLanguage
import com.spotify.expressive.data.settings.AppSettings
import com.spotify.expressive.data.settings.LyricsFontScale
import com.spotify.expressive.data.settings.LyricsTranslationLanguage
import com.spotify.expressive.data.settings.SettingsRepository
import com.spotify.expressive.data.settings.ShakeSensitivity
import com.spotify.expressive.data.settings.ThemeMode
import com.spotify.expressive.data.settings.VisualizerColorMode
import com.spotify.expressive.data.settings.VisualizerStyle
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.releaseTexts
import com.spotify.expressive.ui.i18n.resolveAppLanguage
import kotlin.math.roundToInt

/**
 * Modulare Einstellungs-Kategorien (analog zum Design-Studio) mit eigenem Unterbildschirm.
 */
enum class SettingsCategory(
    val id: String,
    val icon: ImageVector,
) {
    VISUALIZER(
        id = "visualizer",
        icon = Icons.Filled.GraphicEq,
    ),
    BLUR(
        id = "blur",
        icon = Icons.Filled.BlurOn,
    ),
    LYRICS(
        id = "lyrics",
        icon = Icons.Filled.Lyrics,
    ),
    GESTURES(
        id = "gestures",
        icon = Icons.Filled.ScreenRotation,
    ),
    PLAYBACK(
        id = "playback",
        icon = Icons.Filled.Tune,
    ),
    SYSTEM(
        id = "system",
        icon = Icons.Filled.Sync,
    );

    companion object {
        fun fromId(id: String): SettingsCategory =
            entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

/**
 * Aufgeräumte Material 3 Expressive **Einstellungen-Übersicht (`SettingsScreen`)**:
 * - Gruppiert alle Bereiche in klare, anklickbare Kategorie-Karten im Design-Studio-Stil
 * - Doppelter Block "App-Aussehen & Design" wurde entfernt (lebt vollständig im Design-Studio)
 * - 100% deckender Hintergrund für nahtloses 120Hz Predictive Back ohne Durchscheinen
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    isRemoteConnected: Boolean,
    needsRemoteAuthorization: Boolean = false,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onOpenDesignStudio: () -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit = {},
    modifier: Modifier = Modifier,
    onOpenBackup: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val (appVersion, buildCode) = rememberAppVersionInfo(context)
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val isPureOled = settings.themeMode == ThemeMode.OLED_BLACK
    var showLanguageSheet by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(if (isPureOled) Color.Black else MaterialTheme.colorScheme.background)
            .statusBarScrim(if (isPureOled) Color.Black else MaterialTheme.colorScheme.background, statusBarTopPadding),
        contentPadding = PaddingValues(
            start = 18.dp,
            end = 18.dp,
            top = statusBarTopPadding + 10.dp,
            bottom = bottomContentPadding + 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Kopfbereich
        item(key = "header", contentType = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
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
                        text = strings.settingsTitle,
                        style = MaterialTheme.typography.headlineMediumEmphasized,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = strings.settingsSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Kategorie: Sprache / Language (live ohne Neustart)
        item(key = "category_language", contentType = "category") {
            SettingsCategoryRowCard(
                title = strings.languageCardTitle,
                subtitle = strings.languageSummary(settings.appLanguage),
                icon = Icons.Rounded.Language,
                onClick = {
                    if (settings.hapticFeedbackEnabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    }
                    showLanguageSheet = true
                },
            )
        }

        // Kategorie: Design-Studio & App-Icon (einheitlich im Expressive-Karten-Stil)
        item(key = "category_design_studio", contentType = "category") {
            SettingsCategoryRowCard(
                title = strings.designStudioCardTitle,
                subtitle = "${strings.themeModeLabel(settings.themeMode)} • ${strings.accentPresetLabel(settings.accentPreset)} • ${strings.appIconsCountLabel}",
                icon = Icons.Filled.Palette,
                onClick = {
                    if (settings.hapticFeedbackEnabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    }
                    onOpenDesignStudio()
                },
            )
        }

        // Alle weiteren Einstellungs-Kategorien einheitlich im Design-Studio-Stil mit Live-Status-Vorschau
        items(
            items = SettingsCategory.entries,
            key = { "category_${it.id}" },
            contentType = { "category" },
        ) { category ->
            val liveSubtitle = remember(
                category,
                settings,
                isRemoteConnected,
                needsRemoteAuthorization,
                appVersion,
                buildCode,
                strings,
            ) {
                strings.settingsCategoryDesc(category)
            }
            SettingsCategoryRowCard(
                title = strings.settingsCategoryTitle(category),
                subtitle = liveSubtitle,
                icon = category.icon,
                badgeText = if (category == SettingsCategory.SYSTEM && needsRemoteAuthorization && !isRemoteConnected) {
                    strings.actionBadge
                } else {
                    null
                },
                onClick = {
                    if (settings.hapticFeedbackEnabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    }
                    onOpenCategory(category)
                },
            )
        }

        if (onOpenBackup != null) {
            item(key = "category_backup", contentType = "category") {
                SettingsCategoryRowCard(
                    title = strings.backupTexts.title,
                    subtitle = strings.backupTexts.cardSubtitle,
                    icon = Icons.Filled.SettingsBackupRestore,
                    onClick = {
                        if (settings.hapticFeedbackEnabled) {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        }
                        onOpenBackup()
                    },
                )
            }
        }

        // Dezente Versions-Fußzeile
        item(key = "settings_footer", contentType = "footer") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Expressify v$appVersion (Build $buildCode)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                )
            }
        }
    }

    if (showLanguageSheet) {
        ModalBottomSheet(
            properties = expressiveSheetProperties(),
            onDismissRequest = { showLanguageSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = strings.languageSheetTitle,
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = strings.languageSheetSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                AppLanguage.entries.forEach { lang ->
                    val selected = lang == settings.appLanguage
                    val title = if (lang == AppLanguage.SYSTEM) {
                        "${strings.languageSystemOption} (${resolveAppLanguage(lang).nativeName})"
                    } else {
                        lang.nativeLabel
                    }
                    Surface(
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable {
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                }
                                onSelectLanguage(lang)
                                showLanguageSheet = false
                            },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(
                                        text = lang.shortCode,
                                        style = MaterialTheme.typography.labelSmallEmphasized,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dedizierter Unterbildschirm für eine ausgewählte [SettingsCategory].
 */
@Composable
fun SettingsCategoryScreen(
    category: SettingsCategory,
    settings: AppSettings,
    settingsRepository: SettingsRepository,
    isRemoteConnected: Boolean,
    needsRemoteAuthorization: Boolean = false,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onReconnectRemote: () -> Unit,
    onAuthorizeRemote: () -> Unit = onReconnectRemote,
    onOpenDiagnostics: () -> Unit,
    onLogout: () -> Unit,
    onCheckForUpdates: () -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
    onOpenWhatsNew: () -> Unit = {},
    onOpenMusicAlarm: (() -> Unit)? = null,
    musicAlarmSummary: String = currentAppStrings.settingsTexts.off,
    onTogglePodcastNotifications: ((Boolean) -> Unit)? = null,
    onCheckPodcastsNow: (() -> Unit)? = null,
    loginState: LoginReminderState = LoginReminderState(),
    onRenewLogin: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val texts = strings.settingsTexts
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            settingsRepository.setPodcastNotificationsEnabled(true)
            onTogglePodcastNotifications?.invoke(true)
        }
    }
    val newReleasePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) settingsRepository.setNewReleaseNotificationsEnabled(true)
    }
    val (appVersion, buildCode) = rememberAppVersionInfo(context)
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val isPureOled = settings.themeMode == ThemeMode.OLED_BLACK
    var showResetConfirm by remember { mutableStateOf(false) }

    if (showResetConfirm) {
        ConfirmDialog(
            title = texts.resetConfirmTitle,
            message = texts.resetConfirmMessage,
            confirmLabel = texts.reset,
            onConfirm = settingsRepository::resetToDefaults,
            onDismiss = { showResetConfirm = false },
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(if (isPureOled) Color.Black else MaterialTheme.colorScheme.background)
            .statusBarScrim(if (isPureOled) Color.Black else MaterialTheme.colorScheme.background, statusBarTopPadding),
        contentPadding = PaddingValues(
            start = 18.dp,
            end = 18.dp,
            top = statusBarTopPadding + 10.dp,
            bottom = bottomContentPadding + 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Kategorie-Kopfbereich
        item(key = "category_header", contentType = "header") {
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.settingsCategoryTitle(category),
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = strings.settingsCategoryDesc(category),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Kategorie-Inhalt
        when (category) {
            SettingsCategory.VISUALIZER -> {
                item(key = "section_visualizer", contentType = "section") {
                    SettingsSectionCard(
                        title = texts.visTitle,
                        subtitle = texts.visSubtitle,
                        icon = Icons.Filled.GraphicEq,
                    ) {
                        SettingsSwitchRow(
                            title = texts.visEnable,
                            subtitle = texts.visEnableSub,
                            checked = settings.visualizerEnabled,
                            onCheckedChange = settingsRepository::setVisualizerEnabled,
                        )

                        if (settings.visualizerEnabled) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = texts.visStyle,
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                VisualizerStyle.entries.forEach { style ->
                                    SettingsChoiceChip(
                                        selected = settings.visualizerStyle == style,
                                        label = texts.label(style),
                                        onClick = {
                                            if (settings.hapticFeedbackEnabled) {
                                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                            }
                                            if (settings.visualizerStyle == style && style != VisualizerStyle.NONE) {
                                                settingsRepository.setVisualizerStyle(VisualizerStyle.NONE)
                                            } else {
                                                settingsRepository.setVisualizerStyle(style)
                                            }
                                        },
                                    )
                                }
                            }

                            if (settings.visualizerStyle != VisualizerStyle.NONE) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = texts.visColorMode,
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.height(6.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    VisualizerColorMode.entries.forEach { mode ->
                                        SettingsChoiceChip(
                                            selected = settings.visualizerColorMode == mode,
                                            label = texts.label(mode),
                                            onClick = {
                                                if (settings.hapticFeedbackEnabled) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                                }
                                                settingsRepository.setVisualizerColorMode(mode)
                                            },
                                        )
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = texts.visBarCount,
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.height(6.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    listOf(32, 48, 64, 80).forEach { count ->
                                        SettingsChoiceChip(
                                            selected = settings.visualizerBarCount == count,
                                            label = texts.bars(count),
                                            onClick = {
                                                if (settings.hapticFeedbackEnabled) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                                }
                                                settingsRepository.setVisualizerBarCount(count)
                                            },
                                        )
                                    }
                                }

                                Spacer(Modifier.height(8.dp))
                                SettingsSliderRow(
                                    title = texts.visSensitivity,
                                    valueLabel = texts.decimal("%.2fx", settings.visualizerSensitivity),
                                    value = settings.visualizerSensitivity,
                                    valueRange = 0.4f..2.0f,
                                    onValueChange = settingsRepository::setVisualizerSensitivity,
                                )
                                SettingsSliderRow(
                                    title = texts.visSmoothing,
                                    valueLabel = "${(settings.visualizerSmoothing * 100).roundToInt()}%",
                                    value = settings.visualizerSmoothing,
                                    valueRange = 0.2f..0.92f,
                                    onValueChange = settingsRepository::setVisualizerSmoothing,
                                )
                            } else {
                                Spacer(Modifier.height(8.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = texts.visPatternOff,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                            }
                            SettingsSwitchRow(
                                title = texts.visBass,
                                subtitle = texts.visBassSub,
                                checked = settings.visualizerBeatBounce,
                                onCheckedChange = settingsRepository::setVisualizerBeatBounce,
                            )
                            SettingsSwitchRow(
                                title = texts.visGlow,
                                subtitle = texts.visGlowSub,
                                checked = settings.visualizerCoverGlow,
                                onCheckedChange = settingsRepository::setVisualizerCoverGlow,
                            )
                        }
                    }
                }
            }

            SettingsCategory.BLUR -> {
                item(key = "section_blur", contentType = "section") {
                    SettingsSectionCard(
                        title = texts.blurTitle,
                        subtitle = texts.blurSubtitle,
                        icon = Icons.Filled.BlurOn,
                    ) {
                        SettingsSwitchRow(
                            title = texts.blurEnable,
                            subtitle = texts.blurEnableSub,
                            checked = settings.appBlurEnabled,
                            onCheckedChange = settingsRepository::setAppBlurEnabled,
                        )

                        if (settings.appBlurEnabled) {
                            Spacer(Modifier.height(6.dp))
                            SettingsSliderRow(
                                title = texts.blurPlayer,
                                valueLabel = "${settings.nowPlayingBackdropBlurDp} dp",
                                value = settings.nowPlayingBackdropBlurDp.toFloat(),
                                valueRange = 0f..90f,
                                onValueChange = { settingsRepository.setNowPlayingBackdropBlurDp(it.roundToInt()) },
                            )
                            SettingsSliderRow(
                                title = texts.blurAmbient,
                                valueLabel = "${settings.ambientBackgroundBlurDp} dp",
                                value = settings.ambientBackgroundBlurDp.toFloat(),
                                valueRange = 0f..80f,
                                onValueChange = { settingsRepository.setAmbientBackgroundBlurDp(it.roundToInt()) },
                            )
                            SettingsSliderRow(
                                title = texts.blurBar,
                                valueLabel = "${settings.bottomBarGlassBlurDp} dp",
                                value = settings.bottomBarGlassBlurDp.toFloat(),
                                valueRange = 0f..40f,
                                onValueChange = { settingsRepository.setBottomBarGlassBlurDp(it.roundToInt()) },
                            )
                            SettingsSliderRow(
                                title = texts.blurLyrics,
                                valueLabel = "${settings.lyricsDepthBlurDp} dp",
                                value = settings.lyricsDepthBlurDp.toFloat(),
                                valueRange = 0f..10f,
                                onValueChange = { settingsRepository.setLyricsDepthBlurDp(it.roundToInt()) },
                            )

                            Spacer(Modifier.height(10.dp))
                            FilledTonalButton(
                                onClick = {
                                    if (settings.hapticFeedbackEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    }
                                    settingsRepository.resetBlurSettings()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.RestartAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(texts.blurReset)
                            }
                        }
                    }
                }
            }

            SettingsCategory.LYRICS -> {
                item(key = "section_lyrics", contentType = "section") {
                    SettingsSectionCard(
                        title = texts.lyrTitle,
                        subtitle = texts.lyrSubtitle,
                        icon = Icons.Filled.Lyrics,
                    ) {
                        SettingsSwitchRow(
                            title = texts.lyrAuto,
                            subtitle = texts.lyrAutoSub,
                            checked = settings.autoLoadLyrics,
                            onCheckedChange = settingsRepository::setAutoLoadLyrics,
                        )
                        SettingsSwitchRow(
                            title = texts.lyrWord,
                            subtitle = texts.lyrWordSub,
                            checked = settings.wordByWordHighlight,
                            onCheckedChange = settingsRepository::setWordByWordHighlight,
                        )
                        SettingsSwitchRow(
                            title = texts.lyrGlow,
                            subtitle = texts.lyrGlowSub,
                            checked = settings.lyricsGlowEnabled,
                            onCheckedChange = settingsRepository::setLyricsGlowEnabled,
                        )
                        SettingsSwitchRow(
                            title = texts.lyrBouncy,
                            subtitle = texts.lyrBouncySub,
                            checked = settings.lyricsBouncyPhysics,
                            onCheckedChange = settingsRepository::setLyricsBouncyPhysics,
                        )
                        SettingsSwitchRow(
                            title = texts.lyrScroll,
                            subtitle = texts.lyrScrollSub,
                            checked = settings.autoScrollLyrics,
                            onCheckedChange = settingsRepository::setAutoScrollLyrics,
                        )
                        SettingsSwitchRow(
                            title = texts.lyrTransFeature,
                            subtitle = texts.lyrTransFeatureSub,
                            checked = settings.lyricsTranslationFeatureEnabled,
                            onCheckedChange = settingsRepository::setLyricsTranslationFeatureEnabled,
                        )

                        if (settings.lyricsTranslationFeatureEnabled) {
                            SettingsSwitchRow(
                                title = texts.lyrTransAuto,
                                subtitle = texts.lyrTransAutoSub,
                                checked = settings.lyricsTranslationEnabled,
                                onCheckedChange = settingsRepository::setLyricsTranslationEnabled,
                            )

                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = texts.lyrTargetLang,
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                LyricsTranslationLanguage.entries.forEach { lang ->
                                    SettingsChoiceChip(
                                        selected = settings.lyricsTranslationTargetLang.equals(lang.code, ignoreCase = true),
                                        label = texts.label(lang),
                                        onClick = {
                                            if (settings.hapticFeedbackEnabled) {
                                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                            }
                                            settingsRepository.setLyricsTranslationTargetLang(lang.code)
                                        },
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = texts.lyrFontSize,
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LyricsFontScale.entries.forEach { scale ->
                                SettingsChoiceChip(
                                    selected = settings.lyricsFontScale == scale,
                                    label = texts.label(scale),
                                    onClick = {
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                        }
                                        settingsRepository.setLyricsFontScale(scale)
                                    },
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        val offsetSign = if (settings.lyricsOffsetMs > 0) "+" else ""
                        SettingsSliderRow(
                            title = texts.lyrOffset,
                            valueLabel = "$offsetSign${settings.lyricsOffsetMs} ms",
                            value = settings.lyricsOffsetMs.toFloat(),
                            valueRange = -2000f..2000f,
                            onValueChange = {
                                val snapped = ((it / 50f).roundToInt() * 50).toLong()
                                settingsRepository.setLyricsOffsetMs(snapped)
                            },
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = { settingsRepository.adjustLyricsOffsetMs(-150L) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            ) {
                                FittingLabel("-150 ms")
                            }
                            FilledTonalButton(
                                onClick = { settingsRepository.setLyricsOffsetMs(0L) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            ) {
                                FittingLabel(texts.reset)
                            }
                            FilledTonalButton(
                                onClick = { settingsRepository.adjustLyricsOffsetMs(150L) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            ) {
                                FittingLabel("+150 ms")
                            }
                        }
                    }
                }
            }

            SettingsCategory.GESTURES -> {
                item(key = "section_sensor_gestures", contentType = "section") {
                    SettingsSectionCard(
                        title = texts.gesTitle,
                        subtitle = texts.gesSubtitle,
                        icon = Icons.Filled.ScreenRotation,
                    ) {
                        SettingsSwitchRow(
                            title = texts.gesFlip,
                            subtitle = texts.gesFlipSub,
                            checked = settings.flipToPauseEnabled,
                            onCheckedChange = settingsRepository::setFlipToPauseEnabled,
                        )
                        SettingsSwitchRow(
                            title = texts.gesShake,
                            subtitle = texts.gesShakeSub,
                            checked = settings.shakeToSkipEnabled,
                            onCheckedChange = settingsRepository::setShakeToSkipEnabled,
                        )

                        if (settings.shakeToSkipEnabled) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = texts.gesSensitivity,
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ShakeSensitivity.entries.forEach { sensitivity ->
                                    SettingsChoiceChip(
                                        selected = settings.shakeSensitivity == sensitivity,
                                        label = texts.label(sensitivity),
                                        onClick = {
                                            if (settings.hapticFeedbackEnabled) {
                                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                            }
                                            settingsRepository.setShakeSensitivity(sensitivity)
                                        },
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = texts.subtitle(settings.shakeSensitivity),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            SettingsCategory.PLAYBACK -> {
                item(key = "section_playback", contentType = "section") {
                    SettingsSectionCard(
                        title = texts.pbTitle,
                        subtitle = texts.pbSubtitle,
                        icon = Icons.Filled.Tune,
                    ) {
                        SettingsSwitchRow(
                            title = texts.pbGapless,
                            subtitle = texts.pbGaplessSub,
                            checked = settings.gaplessPlayback,
                            onCheckedChange = settingsRepository::setGaplessPlayback,
                        )
                        SettingsSwitchRow(
                            title = texts.pbWavy,
                            subtitle = texts.pbWavySub,
                            checked = settings.wavyProgressBar,
                            onCheckedChange = settingsRepository::setWavyProgressBar,
                        )
                        SettingsSwitchRow(
                            title = texts.pbCover,
                            subtitle = texts.pbCoverSub,
                            checked = settings.coverSpringAnimation,
                            onCheckedChange = settingsRepository::setCoverSpringAnimation,
                        )
                        SettingsSwitchRow(
                            title = texts.pbExplicit,
                            subtitle = texts.pbExplicitSub,
                            checked = settings.showExplicitBadges,
                            onCheckedChange = settingsRepository::setShowExplicitBadges,
                        )
                        SettingsSwitchRow(
                            title = texts.pbHaptics,
                            subtitle = texts.pbHapticsSub,
                            checked = settings.hapticFeedbackEnabled,
                            onCheckedChange = settingsRepository::setHapticFeedbackEnabled,
                        )

                        Spacer(Modifier.height(10.dp))

                        FilledTonalButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                onOpenEqualizer()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Equalizer,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(texts.pbEqualizer)
                        }

                        if (onOpenMusicAlarm != null) {
                            Spacer(Modifier.height(10.dp))
                            FilledTonalButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    onOpenMusicAlarm()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Alarm,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(texts.alarmButton(musicAlarmSummary))
                            }
                        }

                        BlocklistSettingsButton()

                        Spacer(Modifier.height(14.dp))
                        SettingsSwitchRow(
                            title = texts.pbPodcast,
                            subtitle = texts.pbPodcastSub,
                            checked = settings.podcastNotificationsEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val hasPerm = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!hasPerm) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        return@SettingsSwitchRow
                                    }
                                }
                                settingsRepository.setPodcastNotificationsEnabled(enabled)
                                onTogglePodcastNotifications?.invoke(enabled)
                            },
                        )

                        if (onCheckPodcastsNow != null) {
                            Spacer(Modifier.height(6.dp))
                            FilledTonalButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    onCheckPodcastsNow()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(texts.pbPodcastCheck)
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        SettingsSwitchRow(
                            title = strings.releaseTexts.notifications,
                            subtitle = strings.releaseTexts.notificationsSub,
                            checked = settings.newReleaseNotificationsEnabled,
                            onCheckedChange = { enabled ->
                                val needsPermission = enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    ) != PackageManager.PERMISSION_GRANTED
                                if (needsPermission) {
                                    newReleasePermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    settingsRepository.setNewReleaseNotificationsEnabled(enabled)
                                }
                            },
                        )
                    }
                }
            }

            SettingsCategory.SYSTEM -> {
                item(key = "section_system", contentType = "section") {
                    SettingsSectionCard(
                        title = texts.sysTitle,
                        subtitle = if (isRemoteConnected) {
                            texts.sysConnected
                        } else {
                            texts.sysFallback
                        },
                        icon = Icons.Filled.Sync,
                    ) {
                        // App-Version & GitHub In-App-Update
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text(
                                        text = texts.sysVersion,
                                        style = MaterialTheme.typography.titleSmallEmphasized,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "v$appVersion (Build $buildCode)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                Button(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        onCheckForUpdates()
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SystemUpdate,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(texts.sysCheckUpdate, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        FilledTonalButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                onOpenWhatsNew()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(texts.whatsNew(appVersion))
                        }

                        Spacer(Modifier.height(10.dp))

                        SpotifyLinksSettingsRow()

                        if (!isRemoteConnected) {
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = if (needsRemoteAuthorization) {
                                            texts.sysRemoteRequired
                                        } else {
                                            texts.sysRemoteGrant
                                        },
                                        style = MaterialTheme.typography.titleSmallEmphasized,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    Text(
                                        text = texts.sysRemoteHint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                    )
                                    Button(
                                        onClick = {
                                            if (settings.hapticFeedbackEnabled) {
                                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                            }
                                            onAuthorizeRemote()
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Sync,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(texts.sysRemoteGrant)
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onReconnectRemote,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Sync,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("App Remote")
                            }

                            FilledTonalButton(
                                onClick = onOpenDiagnostics,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BugReport,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(texts.sysDiagnostics)
                            }
                        }

                        if (loginState.end != null) {
                            Spacer(Modifier.height(14.dp))
                            LoginValidityRow(state = loginState, onRenew = onRenewLogin)
                            Spacer(Modifier.height(4.dp))
                        }

                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilledTonalButton(
                                onClick = { showResetConfirm = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.RestartAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(texts.sysResetAll)
                            }

                            Button(
                                onClick = onLogout,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                ),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(strings.logout)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberAppVersionInfo(context: android.content.Context): Pair<String, Long> =
    remember(context) {
        runCatching {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val vName = info.versionName ?: "1.0.0"
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                info.versionCode.toLong()
            }
            vName to vCode
        }.getOrDefault("1.0.0" to 1L)
    }

@Composable
private fun SettingsCategoryRowCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badgeText: String? = null,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = MaterialShapes.Cookie9Sided.toShape(),
                modifier = Modifier.size(46.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    if (!badgeText.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = LocalAppStrings.current.settingsTexts.open,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun SettingsChoiceChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    icon: (@Composable () -> Unit)? = null,
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                icon()
                Spacer(Modifier.width(6.dp))
            } else if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMediumEmphasized,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun SettingsSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(50),
            ) {
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
                )
            }
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
