@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.cover

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spotify.expressive.domain.model.CoverBackground
import com.spotify.expressive.domain.model.CoverContent
import com.spotify.expressive.domain.model.CoverDesign
import com.spotify.expressive.domain.model.CoverPalette
import com.spotify.expressive.domain.model.CoverShape
import com.spotify.expressive.domain.model.CoverSymbol
import com.spotify.expressive.domain.model.CoverTextPosition
import com.spotify.expressive.ui.components.ConfirmDialog
import com.spotify.expressive.ui.components.rememberActionFeedback
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.coverDesignerTexts
import com.spotify.expressive.ui.i18n.support

/** So lang darf auch der Name einer Playlist höchstens sein. */
private const val MAX_TEXT_LENGTH = 100

/**
 * Ganzseitiger Cover-Gestalter über dem Bearbeiten-Blatt.
 *
 * @param sessionKey bleibt gleich, solange das Blatt offen ist; wer den Gestalter noch einmal öffnet, macht dort weiter.
 * @param onApplied bekommt die fertige Bilddatei. Hochgeladen wird sie erst mit „Speichern“.
 */
@Composable
internal fun CoverDesignerScreen(
    sessionKey: String,
    playlistName: String,
    onApplied: (Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    val texts = LocalAppStrings.current.coverDesignerTexts
    val viewModel: CoverDesignerViewModel = viewModel(
        key = "cover_designer_$sessionKey",
        factory = CoverDesignerViewModel.factory(LocalContext.current, playlistName),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var isAskingToDiscard by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.result) {
        state.result?.let {
            viewModel.onResultHandled()
            onApplied(it)
        }
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.onPhotoPicked(uri)
    }

    fun close() {
        when {
            state.isSaving -> Unit
            state.hasChanges -> isAskingToDiscard = true
            else -> onDismiss()
        }
    }

    Dialog(
        onDismissRequest = ::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        SystemBarIconsMatchTheme()
        var backProgress by remember { mutableFloatStateOf(0f) }
        PredictiveBackHandler(enabled = !state.isSaving) { events ->
            try {
                events.collect { backProgress = it.progress }
                close()
            } finally {
                backProgress = 0f
            }
        }
        CoverDesignerContent(
            state = state,
            onChange = viewModel::onDesignChange,
            onShuffle = viewModel::onShuffle,
            onPickPhoto = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onApply = viewModel::onApply,
            onClose = ::close,
            modifier = Modifier.graphicsLayer {
                val scale = 1f - 0.08f * backProgress
                scaleX = scale
                scaleY = scale
                shape = RoundedCornerShape(32.dp)
                clip = backProgress > 0f
            },
        )
        if (isAskingToDiscard) {
            ConfirmDialog(
                title = texts.discardTitle,
                message = texts.discardText,
                confirmLabel = texts.discard,
                onConfirm = {
                    viewModel.onDiscard()
                    onDismiss()
                },
                onDismiss = { isAskingToDiscard = false },
            )
        }
    }
}

/** Ein Dialog hat ein eigenes Fenster; ohne Angabe wären Uhrzeit und Akku im dunklen Design unlesbar. */
@Composable
private fun SystemBarIconsMatchTheme() {
    val view = LocalView.current
    val isLight = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = isLight
            isAppearanceLightNavigationBars = isLight
        }
    }
}

@Composable
internal fun CoverDesignerContent(
    state: CoverDesignerUiState,
    onChange: ((CoverDesign) -> CoverDesign) -> Unit,
    onShuffle: () -> Unit,
    onPickPhoto: () -> Unit,
    onApply: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxSize()) {
        BoxWithConstraints {
            // Gemessen ohne Tastatur, sonst würde beim Tippen die Anordnung wechseln
            val isSideBySide = maxWidth >= 600.dp || maxWidth > maxHeight
            Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Header(onClose = onClose)
                if (isSideBySide) {
                    Row(modifier = Modifier.weight(1f).padding(start = 24.dp)) {
                        CoverPreview(state, Modifier.weight(1f).fillMaxHeight().padding(bottom = 24.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Controls(state.design, onChange, onPickPhoto, Modifier.weight(1f))
                            BottomBar(state, onShuffle, onApply)
                        }
                    }
                } else {
                    CoverPreview(state, Modifier.weight(0.42f).fillMaxWidth().padding(horizontal = 20.dp))
                    Controls(state.design, onChange, onPickPhoto, Modifier.weight(0.58f).padding(top = 8.dp))
                    BottomBar(state, onShuffle, onApply)
                }
            }
        }
    }
}

@Composable
private fun Header(onClose: () -> Unit) {
    val strings = LocalAppStrings.current
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(imageVector = Icons.Rounded.Close, contentDescription = strings.support.close)
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = strings.coverDesignerTexts.title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
    }
}

@Composable
private fun CoverPreview(state: CoverDesignerUiState, modifier: Modifier = Modifier) {
    val description = LocalAppStrings.current.coverDesignerTexts.preview
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        CoverImage(
            design = state.design,
            photo = state.photo,
            modifier = Modifier
                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                .clip(RoundedCornerShape(28.dp))
                .semantics {
                    contentDescription = description
                    role = Role.Image
                },
        )
        if (state.isLoadingPhoto) ContainedLoadingIndicator()
    }
}

@Composable
private fun CoverImage(design: CoverDesign, photo: Bitmap?, modifier: Modifier = Modifier) {
    val font = remember { systemCoverFont() }
    val painter = remember(design, photo) { CoverPainter(design, photo, font) }
    Canvas(modifier) { drawIntoCanvas { painter.draw(it.nativeCanvas, size.width) } }
}

@Composable
private fun BottomBar(state: CoverDesignerUiState, onShuffle: () -> Unit, onApply: () -> Unit) {
    // Beim Tippen zählt jede Zeile über der Tastatur
    val isTyping = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    if (isTyping && state.problem == null) return
    val texts = LocalAppStrings.current.coverDesignerTexts
    val feedback = rememberActionFeedback()
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.problem != null) {
            Text(
                text = state.problem,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(
                onClick = { feedback(HapticFeedbackType.ContextClick, onShuffle) },
                shapes = ButtonDefaults.shapes(),
                enabled = !state.isSaving,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) {
                ButtonLabel(Icons.Rounded.Casino, texts.shuffle)
            }
            Button(
                onClick = { feedback(HapticFeedbackType.Confirm, onApply) },
                shapes = ButtonDefaults.shapes(),
                enabled = !state.isSaving && !state.isLoadingPhoto,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) {
                ButtonLabel(Icons.Rounded.Check, texts.apply)
            }
        }
    }
}

@Composable
private fun Controls(
    design: CoverDesign,
    onChange: ((CoverDesign) -> CoverDesign) -> Unit,
    onPickPhoto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.coverDesignerTexts
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Section(texts.colors) {
            ChoiceRow(CoverPalette.entries, design.palette, texts::nameOf, { onChange { design -> design.copy(palette = it) } }) { palette ->
                Box(
                    modifier = Modifier.fillMaxSize().background(Color(palette.background)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(26.dp).background(Color(palette.shape), CircleShape))
                }
            }
        }
        Section(texts.background) {
            ChoiceRow(
                choices = CoverBackground.entries,
                selected = design.background,
                label = texts::nameOf,
                onSelect = { onChange { design -> design.copy(background = it) } },
                isLabelVisible = true,
            ) { background ->
                CoverImage(
                    design = remember(design.palette, background) {
                        CoverDesign(palette = design.palette, background = background, shape = CoverShape.NONE, content = CoverContent.NONE)
                    },
                    photo = null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Section(texts.shape) {
            ChoiceRow(CoverShape.entries, design.shape, texts::nameOf, { onChange { design -> design.copy(shape = it) } }) { shape ->
                val polygon = shape.polygon
                if (polygon == null) {
                    Icon(imageVector = Icons.Rounded.Block, contentDescription = null)
                } else {
                    Box(Modifier.size(32.dp).background(MaterialTheme.colorScheme.onSurface, polygon.toShape()))
                }
            }
            val hasSize = design.shape != CoverShape.NONE || design.content == CoverContent.SYMBOL || design.content == CoverContent.EMOJI
            if (hasSize) {
                Row(modifier = Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(text = texts.size, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.clearAndSetSemantics { })
                    Spacer(Modifier.width(16.dp))
                    Slider(
                        value = design.shapeSize,
                        onValueChange = { size -> onChange { it.copy(shapeSize = size) } },
                        modifier = Modifier.weight(1f).semantics { contentDescription = texts.size },
                    )
                }
            }
        }
        Section(texts.content) {
            ChipRow(
                choices = CoverContent.entries,
                selected = design.content,
                label = texts::nameOf,
                onSelect = { content ->
                    if (content == CoverContent.PHOTO && design.photoFile == null) onPickPhoto() else onChange { it.copy(content = content) }
                },
            )
            when (design.content) {
                CoverContent.NONE -> Unit
                CoverContent.SYMBOL -> ChoiceRow(
                    choices = CoverSymbol.entries,
                    selected = design.symbol,
                    label = texts::nameOf,
                    onSelect = { onChange { design -> design.copy(symbol = it) } },
                ) { symbol ->
                    Icon(imageVector = symbol.icon, contentDescription = null)
                }
                CoverContent.EMOJI -> EmojiField(design.emoji, onEmojiChange = { emoji -> onChange { it.copy(emoji = emoji) } })
                CoverContent.PHOTO -> FilledTonalButton(
                    onClick = onPickPhoto,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.padding(horizontal = 20.dp).heightIn(min = 48.dp),
                ) {
                    ButtonLabel(Icons.Rounded.PhotoCamera, texts.otherPhoto)
                }
            }
        }
        Section(texts.text) {
            TextControls(design, onChange)
        }
    }
}

@Composable
private fun TextControls(design: CoverDesign, onChange: ((CoverDesign) -> CoverDesign) -> Unit) {
    val texts = LocalAppStrings.current.coverDesignerTexts
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = design.isTextShown, role = Role.Switch, onValueChange = { isShown -> onChange { it.copy(isTextShown = isShown) } })
            .heightIn(min = 52.dp)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = texts.showText, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = design.isTextShown, onCheckedChange = null)
    }
    if (!design.isTextShown) return
    // Das Feld führt den Text selbst, damit beim schnellen Tippen kein Zeichen verloren geht
    var text by rememberSaveable { mutableStateOf(design.text) }
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            if (input.length <= maxOf(MAX_TEXT_LENGTH, text.length)) {
                text = input
                onChange { it.copy(text = input) }
            }
        },
        label = { Text(texts.textLabel) },
        maxLines = 3,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
    )
    ChipRow(
        choices = CoverTextPosition.entries,
        selected = design.textPosition,
        label = texts::nameOf,
        onSelect = { position -> onChange { it.copy(textPosition = position) } },
    )
}

/** Behält immer nur das zuletzt getippte Zeichen; so lässt sich ein Emoji ohne Löschen austauschen. */
@Composable
private fun EmojiField(emoji: String, onEmojiChange: (String) -> Unit) {
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(emoji, TextRange(emoji.length))) }
    OutlinedTextField(
        value = field,
        onValueChange = { input ->
            if (input.text == field.text) {
                field = input
            } else {
                val character = lastCharacterOf(input.text)
                field = TextFieldValue(character, TextRange(character.length))
                onEmojiChange(character)
            }
        },
        label = { Text(LocalAppStrings.current.coverDesignerTexts.emojiLabel) },
        singleLine = true,
        textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.padding(horizontal = 20.dp).width(140.dp),
    )
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() },
        )
        content()
    }
}

/** Waagerecht blätterbare Kacheln, von denen genau eine gewählt ist. */
@Composable
private fun <T> ChoiceRow(
    choices: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    isLabelVisible: Boolean = false,
    tile: @Composable BoxScope.(T) -> Unit,
) {
    val feedback = rememberActionFeedback()
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        choices.forEach { choice ->
            val isSelected = choice == selected
            val name = label(choice)
            val corner by animateDpAsState(
                targetValue = if (isSelected) 18.dp else 28.dp,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "corner",
            )
            val shape = RoundedCornerShape(corner)
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .selectable(selected = isSelected, role = Role.RadioButton) {
                        feedback(HapticFeedbackType.SegmentTick) { onSelect(choice) }
                    }
                    .semantics { contentDescription = name },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .border(
                            width = if (isSelected) 3.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            shape = shape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    tile(choice)
                }
                if (isLabelVisible) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp).padding(bottom = 2.dp).clearAndSetSemantics { },
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> ChipRow(choices: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    val feedback = rememberActionFeedback()
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        choices.forEach { choice ->
            FilterChip(
                selected = choice == selected,
                onClick = { feedback(HapticFeedbackType.SegmentTick) { onSelect(choice) } },
                label = { Text(label(choice)) },
            )
        }
    }
}
