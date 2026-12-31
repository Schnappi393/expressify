package com.spotify.expressive.widget

import com.spotify.expressive.ui.i18n.deviceTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.AppStrings
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import com.spotify.expressive.SpotifyApplication
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.spotify.expressive.ui.theme.ExpressiveDynamicTheme
import kotlin.math.roundToInt

class WidgetConfigActivity : ComponentActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        // Default to CANCELED if user backs out before saving
        val cancelIntent = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(Activity.RESULT_CANCELED, cancelIntent)

        val initialConfig = WidgetConfigStore.getConfig(this, appWidgetId)
        val widgetFormat = WidgetConfigStore.detectFormat(this, appWidgetId)
        val snapshot = WidgetConfigStore.getSnapshot(this)

        val settingsFlow = (application as SpotifyApplication).container.settingsRepository.settings

        setContent {
            val appSettings by settingsFlow.collectAsStateWithLifecycle()
            ExpressiveDynamicTheme(coverUrl = snapshot.imageUrl, settings = appSettings) {
                val appStrings = remember(appSettings.appLanguage) { AppStrings.forLanguage(appSettings.appLanguage) }
                SideEffect { currentAppStrings = appStrings }
                CompositionLocalProvider(LocalAppStrings provides appStrings) {
                    WidgetConfigScreen(
                        appWidgetId = appWidgetId,
                        format = widgetFormat,
                        initialConfig = initialConfig,
                        snapshot = snapshot,
                        onCancel = { finish() },
                        onSave = { finalConfig ->
                            WidgetConfigStore.saveConfig(this, finalConfig)
                            SpotifyWidgetUpdater.refreshSingleWidgetAsync(this, appWidgetId)
                            val resultValue = Intent().putExtra(
                                AppWidgetManager.EXTRA_APPWIDGET_ID,
                                appWidgetId
                            )
                            setResult(Activity.RESULT_OK, resultValue)
                            finish()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WidgetConfigScreen(
    appWidgetId: Int,
    format: WidgetFormat,
    initialConfig: WidgetInstanceConfig,
    snapshot: WidgetPlaybackSnapshot,
    onCancel: () -> Unit,
    onSave: (WidgetInstanceConfig) -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val texts = strings.deviceTexts
    var colorSource by remember { mutableStateOf(initialConfig.colorSource) }
    var shapeStyle by remember { mutableStateOf(initialConfig.shapeStyle) }
    var backgroundOpacity by remember { mutableFloatStateOf(initialConfig.backgroundOpacity) }
    var showLikeButton by remember { mutableStateOf(initialConfig.showLikeButton) }
    var showShuffleButton by remember { mutableStateOf(initialConfig.showShuffleButton) }
    var showPodcastSeekButtons by remember { mutableStateOf(initialConfig.showPodcastSeekButtons) }
    var coverBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(snapshot.imageUrl) {
        coverBitmap = SpotifyWidgetUpdater.loadCoverBitmapForPreview(snapshot.imageUrl)
    }

    val liveConfig = WidgetInstanceConfig(
        appWidgetId = appWidgetId,
        colorSource = colorSource,
        shapeStyle = shapeStyle,
        backgroundOpacity = backgroundOpacity,
        showLikeButton = showLikeButton,
        showShuffleButton = showShuffleButton,
        showPodcastSeekButtons = showPodcastSeekButtons
    )

    val resolvedColors = remember(liveConfig, coverBitmap) {
        SpotifyWidgetRenderer.resolveColors(context, liveConfig, coverBitmap)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top App Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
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
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Widgets,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Column {
                        Text(
                            text = texts.widgetConfigure,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = texts.formatName(format),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                FilledTonalIconButton(onClick = onCancel) {
                    Icon(Icons.Rounded.Close, contentDescription = strings.cancel)
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Live Preview Card
                item {
                    WidgetLivePreviewCard(
                        format = format,
                        config = liveConfig,
                        snapshot = snapshot,
                        palette = resolvedColors
                    )
                }

                // Section 1: Color Source
                item {
                    SectionCard(
                        title = texts.widgetColorSource,
                        subtitle = texts.widgetColorSourceSub
                    ) {
                        WidgetColorSource.entries.forEach { option ->
                            val selected = colorSource == option
                            SelectableOptionRow(
                                title = texts.title(option),
                                subtitle = texts.subtitle(option),
                                selected = selected,
                                onClick = { colorSource = option }
                            )
                        }
                    }
                }

                // Section 2: Shape Style
                item {
                    SectionCard(
                        title = texts.widgetShape,
                        subtitle = texts.widgetShapeSub
                    ) {
                        WidgetShapeStyle.entries.forEach { option ->
                            val selected = shapeStyle == option
                            SelectableOptionRow(
                                title = texts.title(option),
                                subtitle = texts.subtitle(option),
                                selected = selected,
                                onClick = { shapeStyle = option }
                            )
                        }
                    }
                }

                // Section 3: Background Opacity
                item {
                    SectionCard(
                        title = texts.widgetTransparency,
                        subtitle = texts.widgetTransparencySub
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = texts.widgetOpacity,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "${(backgroundOpacity * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Slider(
                            value = backgroundOpacity,
                            onValueChange = { backgroundOpacity = it },
                            valueRange = 0f..1f
                        )
                    }
                }

                // Section 4: Extra Buttons
                item {
                    SectionCard(
                        title = texts.widgetButtons,
                        subtitle = texts.widgetButtonsSub
                    ) {
                        ToggleOptionRow(
                            icon = Icons.Rounded.Favorite,
                            title = texts.widgetLike,
                            subtitle = texts.widgetLikeSub,
                            checked = showLikeButton,
                            onCheckedChange = { showLikeButton = it }
                        )
                        ToggleOptionRow(
                            icon = Icons.Rounded.Shuffle,
                            title = texts.widgetShuffle,
                            subtitle = texts.widgetShuffleSub,
                            checked = showShuffleButton,
                            onCheckedChange = { showShuffleButton = it }
                        )
                        ToggleOptionRow(
                            icon = Icons.Rounded.Forward30,
                            title = texts.widgetSeek,
                            subtitle = texts.widgetSeekSub,
                            checked = showPodcastSeekButtons,
                            onCheckedChange = { showPodcastSeekButtons = it }
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(8.dp)) }
            }

            // Bottom Save Bar
            Surface(
                tonalElevation = 4.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = { onSave(liveConfig) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = texts.widgetSave,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WidgetLivePreviewCard(
    format: WidgetFormat,
    config: WidgetInstanceConfig,
    snapshot: WidgetPlaybackSnapshot,
    palette: SpotifyWidgetRenderer.WidgetPaletteColors
) {
    val bgPrimary = Color(palette.surfacePrimary).copy(alpha = config.backgroundOpacity)
    val bgSecondary = Color(palette.surfaceSecondary).copy(alpha = config.backgroundOpacity)
    val accent = Color(palette.accentColor)
    val onAccent = Color(palette.onAccentColor)
    val textPrimary = Color(palette.textPrimary)
    val textSecondary = Color(palette.textSecondary)

    val outerShape = when (config.shapeStyle) {
        WidgetShapeStyle.ROUND_VINYL -> RoundedCornerShape(22.dp)
        WidgetShapeStyle.EXPRESSIVE_SQUIRCLE -> RoundedCornerShape(16.dp)
        WidgetShapeStyle.SHARP_EDGES -> RoundedCornerShape(6.dp)
    }

    val coverShape = when {
        config.shapeStyle == WidgetShapeStyle.ROUND_VINYL || format == WidgetFormat.TURNTABLE_VINYL -> CircleShape
        config.shapeStyle == WidgetShapeStyle.SHARP_EDGES -> RoundedCornerShape(6.dp)
        else -> RoundedCornerShape(10.dp)
    }

    val playButtonShape = when (config.shapeStyle) {
        WidgetShapeStyle.ROUND_VINYL -> CircleShape
        WidgetShapeStyle.EXPRESSIVE_SQUIRCLE -> MaterialShapes.Cookie9Sided.toShape()
        WidgetShapeStyle.SHARP_EDGES -> RoundedCornerShape(10.dp)
    }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.16f),
                            MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    )
                )
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = LocalAppStrings.current.deviceTexts.widgetPreview,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = LocalAppStrings.current.deviceTexts.formatName(format),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Simulated Home Screen Widget Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(outerShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(bgPrimary, bgSecondary)
                        )
                    )
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (format == WidgetFormat.COMPACT_PILL) 48.dp else 64.dp)
                                .clip(coverShape)
                                .background(accent.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!snapshot.imageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = snapshot.imageUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Palette,
                                    contentDescription = null,
                                    tint = accent
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            if (format == WidgetFormat.EXPANDED_QUEUE) {
                                Text(
                                    text = "● ${LocalAppStrings.current.deviceTexts.widgetDevice(snapshot.activeDeviceName).uppercase()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = snapshot.title.ifBlank { "Expressify" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = LocalAppStrings.current.deviceTexts.widgetArtist(snapshot.artist, snapshot.trackId.isNotBlank()),
                                style = MaterialTheme.typography.bodySmall,
                                color = textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (config.showLikeButton) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Surface(
                            shape = playButtonShape,
                            color = accent,
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (snapshot.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = onAccent
                                )
                            }
                        }
                    }

                    if (format == WidgetFormat.PLAYER_CARD || format == WidgetFormat.EXPANDED_QUEUE) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (config.showShuffleButton) {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = null,
                                tint = textPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 12.dp)
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.75f))
                            )
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = null,
                                tint = textPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                            if (config.showPodcastSeekButtons) {
                                Text(
                                    text = "+15s",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = textPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            content()
        }
    }
}

@Composable
private fun SelectableOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        label = "optColor"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            Color.Transparent
        },
        label = "optBorder"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.5.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selected) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
