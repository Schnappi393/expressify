package com.spotify.expressive.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.playback.INTRO_STEP_MS
import com.spotify.expressive.domain.playback.MAX_INTRO_MS
import com.spotify.expressive.domain.playback.MIN_RANGE_MS
import com.spotify.expressive.domain.playback.PODCAST_SPEEDS
import com.spotify.expressive.domain.playback.RangeDraft
import com.spotify.expressive.domain.playback.ShowRule
import com.spotify.expressive.domain.playback.SongLoop
import com.spotify.expressive.domain.playback.SongRange
import com.spotify.expressive.domain.playback.introStep
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.formatDuration
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playbackRuleTexts
import com.spotify.expressive.ui.song.SongSheetHeader
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

/** In kürzeren Titeln gibt es nichts auszuwählen. */
internal const val MIN_SONG_FOR_RANGE_MS = 2L * MIN_RANGE_MS

private const val FINE_STEP_MS = 1_000L

/** „Stelle im Song“: Ausschnitt wählen, ihn jetzt wiederholen oder für diesen Song merken. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SongSpotSheet(
    track: Track,
    durationMs: Long,
    livePositionMsFlow: StateFlow<Long>,
    state: PlaybackRulesUiState,
    /** Kürzeste Schleife auf dem Gerät, das gerade spielt. */
    minLoopMs: Long,
    actions: PlaybackRulesActions,
    onDismiss: () -> Unit,
) {
    val texts = LocalAppStrings.current.playbackRuleTexts
    val saved = state.songs[track.uri]
    val loop = state.loop?.takeIf { it.uri == track.uri }
    var draft by remember(track.uri) {
        mutableStateOf(RangeDraft.of(loop?.let { SongRange(it.startMs, it.endMs) } ?: saved, durationMs))
    }
    // Eine laufende Schleife zieht mit, sobald der Griff losgelassen ist
    fun apply(changed: RangeDraft) {
        draft = changed
        if (loop != null) actions.startLoop(track.uri, changed)
    }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedModalSheetState(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SongSheetHeader(track = track, label = texts.songSpot)
            RangeSlider(
                value = draft.startMs.toFloat()..draft.endMs.toFloat(),
                onValueChange = { range ->
                    val start = range.start.toLong()
                    draft = if (abs(start - draft.startMs) > 1L) draft.moveStart(start) else draft.moveEnd(range.endInclusive.toLong())
                },
                onValueChangeFinished = { apply(draft) },
                valueRange = 0f..draft.durationMs.toFloat(),
            )
            RangeEdge(
                label = texts.start,
                ms = draft.startMs,
                useCurrentLabel = texts.useCurrentAsStart,
                onStep = { apply(draft.moveStart(draft.startMs + it)) },
                onUseCurrent = { apply(draft.startAt(livePositionMsFlow.value)) },
            )
            RangeEdge(
                label = texts.end,
                ms = draft.endMs,
                useCurrentLabel = texts.useCurrentAsEnd,
                onStep = { apply(draft.moveEnd(draft.endMs + it)) },
                onUseCurrent = { apply(draft.endAt(livePositionMsFlow.value)) },
            )
            val isLongEnough = draft.endMs - draft.startMs >= minLoopMs
            RuleSwitch(
                title = texts.loop,
                subtitle = if (isLongEnough) texts.loopSub else texts.loopTooShort.fill("seconds" to minLoopMs / 1_000L),
                checked = loop != null,
                enabled = loop != null || isLongEnough,
                onCheckedChange = { if (it) actions.startLoop(track.uri, draft) else actions.stopLoop() },
            )
            RememberRange(
                draft = draft.toRange(),
                saved = saved,
                onSave = { actions.saveSong(track.uri, draft.toRange()) },
                onReset = {
                    actions.saveSong(track.uri, null)
                    if (loop == null) draft = RangeDraft.of(null, draft.durationMs)
                },
            )
        }
    }
}

@Composable
private fun RangeEdge(label: String, ms: Long, useCurrentLabel: String, onStep: (Long) -> Unit, onUseCurrent: () -> Unit) {
    val texts = LocalAppStrings.current.playbackRuleTexts
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            FilledTonalIconButton(onClick = { onStep(-FINE_STEP_MS) }) {
                Icon(Icons.Rounded.Remove, contentDescription = texts.secondEarlier.fill("edge" to label))
            }
            Text(
                text = formatDuration(ms),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            FilledTonalIconButton(onClick = { onStep(FINE_STEP_MS) }) {
                Icon(Icons.Rounded.Add, contentDescription = texts.secondLater.fill("edge" to label))
            }
        }
        TextButton(onClick = onUseCurrent, modifier = Modifier.align(Alignment.End)) { Text(useCurrentLabel) }
    }
}

@Composable
private fun RememberRange(draft: SongRange, saved: SongRange?, onSave: () -> Unit, onReset: () -> Unit) {
    val texts = LocalAppStrings.current.playbackRuleTexts
    val isSaved = saved != null && saved == draft
    Text(
        text = texts.rememberSongSub,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalButton(onClick = onSave, enabled = !isSaved && !draft.isWholeSong, modifier = Modifier.weight(1f)) {
            if (isSaved) Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
            Text(if (isSaved) texts.remembered else texts.rememberSong)
        }
        if (saved != null) TextButton(onClick = onReset) { Text(texts.reset) }
    }
}

@Composable
private fun RuleSwitch(title: String, subtitle: String, checked: Boolean, enabled: Boolean = true, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** Anzeige einer laufenden Schleife; Antippen beendet sie. */
@Composable
internal fun LoopChip(loop: SongLoop, onStop: () -> Unit, modifier: Modifier = Modifier) {
    val stopLabel = LocalAppStrings.current.playbackRuleTexts.stopLoop
    Surface(
        onClick = onStop,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.semantics { onClick(label = stopLabel, action = null) },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Rounded.Loop, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(
                text = "${formatDuration(loop.startMs)} – ${formatDuration(loop.endMs)}",
                style = MaterialTheme.typography.labelMedium,
            )
            Icon(Icons.Rounded.Close, contentDescription = stopLabel, modifier = Modifier.size(16.dp))
        }
    }
}

/** „Für diesen Podcast merken“ mit Tempo und Intro-Sprung, auf der Podcast-Seite und im Tempo-Blatt des Players. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ShowRuleSection(
    rule: ShowRule?,
    speedForNewRule: Float,
    onSave: (ShowRule?) -> Unit,
    modifier: Modifier = Modifier,
    /** Im Tempo-Blatt steht die Auswahl schon darunter. */
    showsSpeeds: Boolean = false,
    livePositionMsFlow: StateFlow<Long>? = null,
) {
    val texts = LocalAppStrings.current.playbackRuleTexts
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            RuleSwitch(
                title = texts.rememberShow,
                subtitle = texts.rememberShowSub,
                checked = rule != null,
                onCheckedChange = { onSave(if (it) ShowRule(speedForNewRule, introMs = 0L) else null) },
            )
            if (rule == null) return@Column
            if (showsSpeeds) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PODCAST_SPEEDS.forEach { speed ->
                        FilterChip(
                            selected = abs(speed - rule.speed) < 0.05f,
                            onClick = { onSave(rule.copy(speed = speed)) },
                            label = { Text("${speed}x") },
                        )
                    }
                }
            }
            IntroSlider(rule, onSave, livePositionMsFlow)
        }
    }
}

@Composable
private fun IntroSlider(rule: ShowRule, onSave: (ShowRule?) -> Unit, livePositionMsFlow: StateFlow<Long>?) {
    val texts = LocalAppStrings.current.playbackRuleTexts
    var introMs by remember(rule.introMs) { mutableFloatStateOf(rule.introMs.toFloat()) }
    val shownMs = introStep(introMs.toLong())
    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = texts.skipIntro, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(
            text = if (shownMs == 0L) texts.skipIntroOff else formatDuration(shownMs),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    Slider(
        value = introMs,
        onValueChange = { introMs = it },
        onValueChangeFinished = { onSave(rule.copy(introMs = shownMs)) },
        valueRange = 0f..MAX_INTRO_MS.toFloat(),
        steps = (MAX_INTRO_MS / INTRO_STEP_MS).toInt() - 1,
        modifier = Modifier.semantics { contentDescription = texts.skipIntro },
    )
    if (livePositionMsFlow != null) {
        val livePositionMs = livePositionMsFlow.collectAsStateWithLifecycle()
        val isInReach by remember { derivedStateOf { livePositionMs.value in 1L..MAX_INTRO_MS } }
        TextButton(onClick = { onSave(rule.copy(introMs = introStep(livePositionMs.value))) }, enabled = isInReach) {
            Text(texts.useCurrentAsIntro)
        }
    }
}
