@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.search.EARLIEST_SEARCH_YEAR
import com.spotify.expressive.domain.search.SearchFilters
import com.spotify.expressive.domain.search.YearRange
import com.spotify.expressive.domain.search.findGenres
import com.spotify.expressive.domain.search.parseYearRange
import com.spotify.expressive.domain.search.resolveGenre
import com.spotify.expressive.domain.search.searchDecades
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.searchTexts
import java.time.LocalDate

/** Knöpfe „Jahr“ und „Genre“. Ein gewählter Filter zeigt seinen Wert und bekommt daneben ein Kreuz zum Entfernen. */
@Composable
internal fun SearchFilterButtons(
    filters: SearchFilters,
    onSetYears: (YearRange?) -> Unit,
    onSetGenre: (String?) -> Unit,
) {
    val texts = LocalAppStrings.current.searchTexts
    val currentYear = remember { LocalDate.now().year }
    var isYearSheetOpen by rememberSaveable { mutableStateOf(false) }
    var isGenreSheetOpen by rememberSaveable { mutableStateOf(false) }

    FilterButton(
        name = texts.filterYear,
        value = filters.years?.let { texts.yearsLabel(it, currentYear) },
        removeDescription = texts.removeYear,
        onOpen = { isYearSheetOpen = true },
        onRemove = { onSetYears(null) },
    )
    FilterButton(
        name = texts.filterGenre,
        value = filters.genre?.let(texts::genreLabel),
        removeDescription = texts.removeGenre,
        onOpen = { isGenreSheetOpen = true },
        onRemove = { onSetGenre(null) },
    )

    if (isYearSheetOpen) {
        YearFilterSheet(
            selected = filters.years,
            currentYear = currentYear,
            onSelect = {
                isYearSheetOpen = false
                onSetYears(it)
            },
            onDismiss = { isYearSheetOpen = false },
        )
    }
    if (isGenreSheetOpen) {
        GenreFilterSheet(
            selected = filters.genre,
            onSelect = {
                isGenreSheetOpen = false
                onSetGenre(it)
            },
            onDismiss = { isGenreSheetOpen = false },
        )
    }
}

@Composable
private fun FilterButton(
    name: String,
    value: String?,
    removeDescription: String,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val tap = rememberTap()
    if (value == null) {
        FilterChip(
            selected = false,
            onClick = { tap(onOpen) },
            label = { Text(name) },
            trailingIcon = {
                Icon(imageVector = Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            shape = RoundedCornerShape(50),
        )
        return
    }
    val colors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )
    SplitButtonLayout(
        leadingButton = {
            SplitButtonDefaults.LeadingButton(
                onClick = { tap(onOpen) },
                colors = colors,
                modifier = Modifier.semantics { contentDescription = "$name: $value" },
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp),
                )
            }
        },
        trailingButton = {
            SplitButtonDefaults.TrailingButton(onClick = { tap(onRemove) }, colors = colors) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = removeDescription,
                    modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize),
                )
            }
        },
    )
}

@Composable
private fun YearFilterSheet(
    selected: YearRange?,
    currentYear: Int,
    onSelect: (YearRange?) -> Unit,
    onDismiss: () -> Unit,
) {
    val texts = LocalAppStrings.current.searchTexts
    val tap = rememberTap()
    val decades = remember(currentYear) { searchDecades(currentYear) }
    val ownRange = selected?.takeIf { it !in decades }
    var from by rememberSaveable { mutableStateOf(ownRange?.from?.toString().orEmpty()) }
    var to by rememberSaveable { mutableStateOf(ownRange?.to?.toString().orEmpty()) }
    val typed = parseYearRange(from, to, currentYear)

    FilterSheet(
        icon = Icons.Filled.DateRange,
        shape = MaterialShapes.Cookie9Sided.toShape(),
        title = texts.yearTitle,
        subtitle = texts.yearSubtitle,
        isActive = selected != null,
        onRemove = { onSelect(null) },
        onDismiss = onDismiss,
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            decades.forEach { decade ->
                ChoiceChip(
                    label = texts.yearsLabel(decade, currentYear),
                    isSelected = decade == selected,
                    onClick = { onSelect(decade) },
                )
            }
        }
        Text(
            text = texts.ownRange,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            YearField(label = texts.yearFrom, value = from, onChange = { from = it }, imeAction = ImeAction.Next, modifier = Modifier.weight(1f))
            YearField(
                label = texts.yearTo,
                value = to,
                onChange = { to = it },
                imeAction = ImeAction.Done,
                onDone = { typed?.let(onSelect) },
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = texts.yearLimits.fill("min" to EARLIEST_SEARCH_YEAR, "max" to currentYear),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Der Knopf nennt, was wirklich gilt, auch wenn Jahre vertauscht oder zu weit weg waren
        Button(
            onClick = { typed?.let { tap { onSelect(it) } } },
            enabled = typed != null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(typed?.let { texts.applyYears.fill("years" to texts.yearsLabel(it, currentYear)) } ?: texts.apply)
        }
    }
}

@Composable
private fun YearField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    imeAction: ImeAction,
    modifier: Modifier = Modifier,
    onDone: () -> Unit = {},
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input -> onChange(input.filter { it in '0'..'9' }.take(4)) },
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(20.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier,
    )
}

@Composable
private fun GenreFilterSheet(
    selected: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val texts = LocalAppStrings.current.searchTexts
    var input by rememberSaveable { mutableStateOf("") }
    val found = remember(input, texts) { findGenres(input, texts::genreName) }
    val meant = remember(input, texts) { resolveGenre(input, texts::genreName) }

    FilterSheet(
        icon = Icons.Filled.LibraryMusic,
        shape = MaterialShapes.Clover4Leaf.toShape(),
        title = texts.genreTitle,
        subtitle = texts.genreSubtitle,
        isActive = selected != null,
        onRemove = { onSelect(null) },
        onDismiss = onDismiss,
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text(texts.genreField) },
            leadingIcon = { Icon(imageVector = Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { meant?.let(onSelect) }),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Steht das Genre nicht in der Liste, gilt die Eingabe selbst
            if (meant != null && found.none { it.spotifyName == meant }) {
                ChoiceChip(label = texts.useGenre.fill("genre" to meant), isSelected = meant == selected, onClick = { onSelect(meant) })
            }
            found.forEach { genre ->
                ChoiceChip(
                    label = texts.genreName(genre),
                    isSelected = genre.spotifyName == selected,
                    onClick = { onSelect(genre.spotifyName) },
                )
            }
        }
    }
}

@Composable
private fun ChoiceChip(label: String, isSelected: Boolean, onClick: () -> Unit) {
    val tap = rememberTap()
    FilterChip(
        selected = isSelected,
        onClick = { tap(onClick) },
        label = { Text(label) },
        leadingIcon = if (isSelected) {
            { Icon(imageVector = Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
        } else {
            null
        },
        shape = RoundedCornerShape(50),
    )
}

@Composable
private fun FilterSheet(
    icon: ImageVector,
    shape: Shape,
    title: String,
    subtitle: String,
    isActive: Boolean,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tap = rememberTap()
    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedModalSheetState(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(shape = shape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(46.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            content()
            if (isActive) {
                TextButton(onClick = { tap(onRemove) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(LocalAppStrings.current.searchTexts.removeFilter)
                }
            }
        }
    }
}

/** Führt eine Aktion mit kurzer Vibration aus, sofern die eingeschaltet ist. */
@Composable
internal fun rememberTap(type: HapticFeedbackType = HapticFeedbackType.ContextClick): (() -> Unit) -> Unit {
    val haptics = LocalHapticFeedback.current
    val isEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    return { action ->
        if (isEnabled) haptics.performHapticFeedback(type)
        action()
    }
}
