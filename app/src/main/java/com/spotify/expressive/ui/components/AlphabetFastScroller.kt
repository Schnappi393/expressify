package com.spotify.expressive.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Reine, unit-testbare Index- und Scroll-Logik für die seitliche Buchstabenleiste (A–Z / #)
 * sowie den proportionalen Schnell-Scrubber.
 */
object AlphabetIndexHelper {
    val ALPHABET_CHARS: List<Char> = listOf('#') + ('A'..'Z').toList()
    private val DIACRITICS_REGEX = Regex("\\p{Mn}+")

    data class VisibleItemMetric(
        val index: Int,
        val offset: Int,
        val size: Int,
    )

    fun normalizedInitial(raw: String): Char {
        val trimmed = raw.trim().dropWhile { !it.isLetterOrDigit() }
        if (trimmed.isEmpty()) return '#'
        val decomposed = Normalizer.normalize(trimmed.take(1), Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "").uppercase()
        val ch = ascii.firstOrNull() ?: return '#'
        return if (ch in 'A'..'Z') ch else '#'
    }

    fun buildFirstIndexMap(
        labels: List<String>,
        indexOffset: Int = 0,
        gridColumns: Int = 1,
    ): Map<Char, Int> {
        val safeCols = gridColumns.coerceAtLeast(1)
        val map = LinkedHashMap<Char, Int>()
        labels.forEachIndexed { idx, label ->
            val initial = normalizedInitial(label)
            if (initial !in map) {
                map[initial] = indexOffset + (idx / safeCols)
            }
        }
        return map
    }

    fun resolveNearestTargetIndex(
        letter: Char,
        sectionMap: Map<Char, Int>,
        fallbackIndex: Int = 0,
    ): Int {
        if (sectionMap.isEmpty()) return fallbackIndex
        sectionMap[letter]?.let { return it }
        val targetPos = ALPHABET_CHARS.indexOf(letter)
        if (targetPos < 0) return sectionMap.values.firstOrNull() ?: fallbackIndex

        var bestKey: Char? = null
        var bestDistance = Int.MAX_VALUE
        for (key in sectionMap.keys) {
            val pos = ALPHABET_CHARS.indexOf(key)
            if (pos < 0) continue
            val dist = abs(pos - targetPos)
            // Bei gleichem Abstand bevorzugt nach oben (nächstkleinerer Buchstabe) springen
            if (dist < bestDistance || (dist == bestDistance && pos < targetPos)) {
                bestDistance = dist
                bestKey = key
            }
        }
        return bestKey?.let { sectionMap[it] } ?: fallbackIndex
    }

    fun computeScrollFraction(
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        totalItemsCount: Int,
        contentViewportHeight: Int,
        mainAxisItemSpacing: Int,
        canScrollBackward: Boolean,
        canScrollForward: Boolean,
        visibleItems: List<VisibleItemMetric>,
    ): Float {
        if (totalItemsCount <= 0 || visibleItems.isEmpty() || !canScrollBackward) return 0f
        if (!canScrollForward) return 1f

        val firstInfo = visibleItems.firstOrNull { it.index == firstVisibleItemIndex } ?: visibleItems.first()
        val firstStep = (firstInfo.size + mainAxisItemSpacing).coerceAtLeast(1)
        val exactStart = firstVisibleItemIndex +
            (firstVisibleItemScrollOffset.toFloat() / firstStep).coerceIn(0f, 1f)

        val safeViewportHeight = contentViewportHeight.coerceAtLeast(1)
        var visibleSpan = 0f
        for (item in visibleItems) {
            val itemStep = if (item.index < totalItemsCount - 1) {
                item.size + mainAxisItemSpacing
            } else {
                item.size
            }
            val safeStep = itemStep.coerceAtLeast(1)
            val overlap = (minOf(item.offset + safeStep, safeViewportHeight) - maxOf(item.offset, 0))
                .coerceAtLeast(0)
            visibleSpan += (overlap.toFloat() / safeStep).coerceIn(0f, 1f)
        }

        val maxStart = (totalItemsCount.toFloat() - visibleSpan).coerceAtLeast(0.001f)
        return (exactStart / maxStart).coerceIn(0f, 1f)
    }

    fun computeProportionalTarget(
        fraction: Float,
        totalItemsCount: Int,
        visibleSpan: Float,
        avgItemPitchPx: Float,
    ): Pair<Int, Int> {
        val clamped = fraction.coerceIn(0f, 1f)
        if (totalItemsCount <= 1 || clamped <= 0.001f) return 0 to 0
        if (clamped >= 0.999f) return (totalItemsCount - 1) to 0

        val maxStart = (totalItemsCount.toFloat() - visibleSpan.coerceAtLeast(1f)).coerceAtLeast(0f)
        val exactPos = clamped * maxStart
        val idx = exactPos.toInt().coerceIn(0, totalItemsCount - 1)
        val subOffset = ((exactPos - idx) * avgItemPitchPx.coerceAtLeast(1f)).roundToInt().coerceAtLeast(0)
        return idx to subOffset
    }

    /**
     * Streng monotone Pixel-Raum-Berechnung für die Scrollbar-Position, damit der Wechsel
     * zwischen einem großen Header (`index == 0`) und normalen Zeilen (`index >= 1`) nie springt.
     */
    fun computePixelScrollFraction(
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        totalItemsCount: Int,
        contentViewportHeight: Int,
        headerStepPx: Float,
        rowStepPx: Float,
        canScrollBackward: Boolean,
        canScrollForward: Boolean,
    ): Float {
        if (totalItemsCount <= 0 || !canScrollBackward) return 0f
        if (!canScrollForward) return 1f

        val safeHeader = headerStepPx.coerceAtLeast(1f)
        val safeRow = rowStepPx.coerceAtLeast(1f)
        val totalContentPx = if (totalItemsCount == 1) {
            safeHeader
        } else {
            safeHeader + (totalItemsCount - 1) * safeRow
        }
        val maxScrollPx = (totalContentPx - contentViewportHeight.coerceAtLeast(1)).coerceAtLeast(1f)
        val currentScrollPx = if (firstVisibleItemIndex <= 0) {
            firstVisibleItemScrollOffset.toFloat()
        } else {
            safeHeader + (firstVisibleItemIndex - 1) * safeRow + firstVisibleItemScrollOffset.toFloat()
        }
        return (currentScrollPx / maxScrollPx).coerceIn(0f, 1f)
    }

    /**
     * Exakte glatte Umkehrfunktion zu [computePixelScrollFraction] für kontinuierliches Scrubbing.
     */
    fun computePixelScrollTarget(
        fraction: Float,
        totalItemsCount: Int,
        contentViewportHeight: Int,
        headerStepPx: Float,
        rowStepPx: Float,
    ): Pair<Int, Int> {
        val clamped = fraction.coerceIn(0f, 1f)
        if (totalItemsCount <= 1 || clamped <= 0.001f) return 0 to 0
        if (clamped >= 0.999f) return (totalItemsCount - 1) to 0

        val safeHeader = headerStepPx.coerceAtLeast(1f)
        val safeRow = rowStepPx.coerceAtLeast(1f)
        val totalContentPx = safeHeader + (totalItemsCount - 1) * safeRow
        val maxScrollPx = (totalContentPx - contentViewportHeight.coerceAtLeast(1)).coerceAtLeast(1f)
        val targetPx = clamped * maxScrollPx
        return if (targetPx < safeHeader) {
            0 to targetPx.roundToInt().coerceAtLeast(0)
        } else {
            val rem = targetPx - safeHeader
            val idx = (1 + (rem / safeRow).toInt()).coerceIn(1, totalItemsCount - 1)
            val offset = (rem - (idx - 1) * safeRow).roundToInt().coerceAtLeast(0)
            idx to offset
        }
    }
}

@Immutable
private data class ScrollBarMetrics(
    val scrollFraction: Float,
    val totalLayoutItems: Int,
    val contentViewportHeight: Int,
    val headerStepPx: Float,
    val rowStepPx: Float,
)

@Immutable
private data class ScrubCommand(
    val index: Int,
    val offsetPx: Int,
    val animate: Boolean,
)

/**
 * Seitliche Buchstaben- & Schnellscroll-Leiste für lange Playlists (1.000+ Songs) und die Bibliothek.
 * - `alphabetMode = true`: Kompakte vertikale A–Z / #-Leiste mit Wellen-Vergrößerung, Haptik & federnder Cookie-Bubble
 * - `alphabetMode = false`: Proportionaler Schnell-Scrubber mit Bounce-Physik & Positionsanzeige (`#123 / 1200`)
 * - Schützt die rechte Android-Zurück-Geste: erst eindeutige vertikale Ziehbewegung oder ein ruhiger Tap aktiviert das Scrubbing.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AlphabetFastScroller(
    listState: LazyListState,
    itemLabels: List<String> = emptyList(),
    indexOffset: Int,
    alphabetMode: Boolean = false,
    totalItemCount: Int,
    modifier: Modifier = Modifier,
    gridColumns: Int = 1,
) {
    if (totalItemCount <= 0) return

    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val safeGridColumns = gridColumns.coerceAtLeast(1)
    val sectionMap = remember(itemLabels, indexOffset, safeGridColumns) {
        AlphabetIndexHelper.buildFirstIndexMap(
            labels = itemLabels,
            indexOffset = indexOffset,
            gridColumns = safeGridColumns,
        )
    }

    var isDragging by remember { mutableStateOf(false) }
    var tapFlashVisible by remember { mutableStateOf(false) }
    var tapFlashJob by remember { mutableStateOf<Job?>(null) }
    var railHeightPx by remember { mutableFloatStateOf(1f) }
    var touchYPx by remember { mutableFloatStateOf(0f) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var rawEdgeBounce by remember { mutableFloatStateOf(0f) }
    var cachedHeaderStepPx by remember(listState) { mutableFloatStateOf(0f) }
    var cachedRowStepPx by remember(listState) { mutableFloatStateOf(0f) }
    var activeLetter by remember { mutableStateOf<Char?>(null) }
    var activeItemIndex by remember { mutableIntStateOf(0) }

    val isBubbleVisible = isDragging || tapFlashVisible
    val chars = AlphabetIndexHelper.ALPHABET_CHARS
    val scrubCommands = remember { MutableStateFlow<ScrubCommand?>(null) }
    val edgeImpactAnim = remember { Animatable(0f) }

    LaunchedEffect(listState) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val spacing = layout.mainAxisItemSpacing
            val header = layout.visibleItemsInfo.firstOrNull { it.index == 0 }?.let { (it.size + spacing).toFloat() }
            val rows = layout.visibleItemsInfo.filter { it.index > 0 }
            val rowAvg = if (rows.isNotEmpty()) {
                rows.map { (it.size + spacing).toFloat() }.average().toFloat()
            } else {
                null
            }
            header to rowAvg
        }.collect { (header, rowAvg) ->
            if (header != null && header > 0f) cachedHeaderStepPx = header
            if (rowAvg != null && rowAvg > 0f) cachedRowStepPx = rowAvg
        }
    }

    LaunchedEffect(listState) {
        scrubCommands.collectLatest { cmd ->
            if (cmd == null) return@collectLatest
            val safeIndex = cmd.index.coerceAtLeast(0)
            if (cmd.animate && abs(listState.firstVisibleItemIndex - safeIndex) <= 24) {
                listState.animateScrollToItem(safeIndex, cmd.offsetPx)
            } else {
                listState.scrollToItem(safeIndex, cmd.offsetPx)
            }
        }
    }

    val scrollMetrics by remember(listState) {
        derivedStateOf {
            val layout = listState.layoutInfo
            val visibleInfos = layout.visibleItemsInfo
            val totalLayoutItems = layout.totalItemsCount
            val contentViewportHeight = (layout.viewportSize.height - layout.beforeContentPadding - layout.afterContentPadding)
                .coerceAtLeast(1)
            val spacing = layout.mainAxisItemSpacing

            val liveHeader = visibleInfos.firstOrNull { it.index == 0 }
                ?.let { (it.size + spacing).toFloat() }
            val nonHeaderItems = visibleInfos.filter { it.index > 0 }
            val liveRowAvg = if (nonHeaderItems.isNotEmpty()) {
                nonHeaderItems.map { (it.size + spacing).toFloat() }.average().toFloat()
            } else {
                null
            }

            val rowStep = (liveRowAvg ?: cachedRowStepPx.takeIf { it > 0f } ?: liveHeader ?: 1f).coerceAtLeast(1f)
            val headerStep = (liveHeader ?: cachedHeaderStepPx.takeIf { it > 0f } ?: rowStep).coerceAtLeast(1f)

            val fraction = AlphabetIndexHelper.computePixelScrollFraction(
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                totalItemsCount = totalLayoutItems,
                contentViewportHeight = contentViewportHeight,
                headerStepPx = headerStep,
                rowStepPx = rowStep,
                canScrollBackward = listState.canScrollBackward,
                canScrollForward = listState.canScrollForward,
            )

            ScrollBarMetrics(
                scrollFraction = fraction,
                totalLayoutItems = totalLayoutItems,
                contentViewportHeight = contentViewportHeight,
                headerStepPx = headerStep,
                rowStepPx = rowStep,
            )
        }
    }

    // Subtiler Bounce-Impuls an der Kante, wenn normales Scrollen oben oder unten anschlägt
    var previousFraction by remember(listState) { mutableFloatStateOf(scrollMetrics.scrollFraction) }
    LaunchedEffect(scrollMetrics.scrollFraction, isDragging) {
        val current = scrollMetrics.scrollFraction
        if (!isDragging) {
            when {
                current <= 0f && previousFraction > 0.03f -> {
                    edgeImpactAnim.snapTo(-0.55f)
                    edgeImpactAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = 420f,
                        ),
                    )
                }
                current >= 1f && previousFraction < 0.97f -> {
                    edgeImpactAnim.snapTo(0.55f)
                    edgeImpactAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = 420f,
                        ),
                    )
                }
            }
        }
        previousFraction = current
    }

    fun updateRubberBand(yPx: Float) {
        val h = railHeightPx.coerceAtLeast(1f)
        rawEdgeBounce = when {
            yPx < 0f -> {
                val over = -yPx
                -(1f - 1f / (1f + over / 72f))
            }
            yPx > h -> {
                val over = yPx - h
                1f - 1f / (1f + over / 72f)
            }
            else -> 0f
        }
    }

    fun applyScrubAt(yPx: Float, isTap: Boolean) {
        val h = railHeightPx.coerceAtLeast(1f)
        val fraction = (yPx / h).coerceIn(0f, 1f)
        touchYPx = yPx.coerceIn(0f, h)
        dragFraction = fraction
        if (!isTap) {
            updateRubberBand(yPx)
        } else {
            rawEdgeBounce = 0f
        }

        if (alphabetMode) {
            val charIdx = (fraction * (chars.size - 1)).roundToInt().coerceIn(0, chars.lastIndex)
            val letter = chars[charIdx]
            if (isTap || activeLetter != letter) {
                activeLetter = letter
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val targetIndex = AlphabetIndexHelper.resolveNearestTargetIndex(
                    letter = letter,
                    sectionMap = sectionMap,
                    fallbackIndex = indexOffset,
                )
                scrubCommands.value = ScrubCommand(
                    index = targetIndex.coerceAtLeast(0),
                    offsetPx = 0,
                    animate = isTap,
                )
            }
        } else {
            val localIdx = (fraction * (totalItemCount - 1)).roundToInt().coerceIn(0, totalItemCount - 1)
            val changed = activeItemIndex != localIdx
            activeItemIndex = localIdx
            val hapticStep = when {
                totalItemCount <= 15 -> 1
                totalItemCount <= 40 -> 3
                else -> 10
            }
            if (isTap || (changed && (localIdx % hapticStep == 0 || localIdx == 0 || localIdx == totalItemCount - 1))) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            val currentMetrics = scrollMetrics
            val (targetIndex, subOffsetPx) = AlphabetIndexHelper.computePixelScrollTarget(
                fraction = fraction,
                totalItemsCount = currentMetrics.totalLayoutItems.coerceAtLeast(indexOffset + 1),
                contentViewportHeight = currentMetrics.contentViewportHeight,
                headerStepPx = currentMetrics.headerStepPx,
                rowStepPx = currentMetrics.rowStepPx,
            )
            scrubCommands.value = ScrubCommand(
                index = targetIndex,
                offsetPx = subOffsetPx,
                animate = isTap,
            )
        }
    }

    fun handleTapAt(yPx: Float) {
        tapFlashJob?.cancel()
        tapFlashVisible = true
        applyScrubAt(yPx, isTap = true)
        tapFlashJob = scope.launch {
            delay(480L)
            tapFlashVisible = false
        }
    }

    fun handleDragAt(yPx: Float) {
        tapFlashJob?.cancel()
        tapFlashVisible = false
        applyScrubAt(yPx, isTap = false)
    }

    val targetThumbFraction = if (isDragging) dragFraction else scrollMetrics.scrollFraction
    val animatedThumbFraction by animateFloatAsState(
        targetValue = targetThumbFraction,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = if (isDragging) 1200f else 680f,
        ),
        label = "fastScrollerThumbFraction",
    )
    val animatedEdgePull by animateFloatAsState(
        targetValue = if (isDragging) rawEdgeBounce else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = 360f,
        ),
        label = "fastScrollerEdgePull",
    )
    val totalEdgeBounce = (animatedEdgePull + edgeImpactAnim.value).coerceIn(-1f, 1f)
    val animatedBubbleY by animateFloatAsState(
        targetValue = touchYPx,
        animationSpec = spring(
            dampingRatio = 0.66f,
            stiffness = 580f,
        ),
        label = "fastScrollerBubbleY",
    )
    val letterPopScale = remember { Animatable(1f) }
    LaunchedEffect(alphabetMode, activeLetter, isBubbleVisible) {
        val shouldPop = if (alphabetMode) isBubbleVisible && activeLetter != null else isBubbleVisible
        if (shouldPop) {
            letterPopScale.snapTo(0.84f)
            letterPopScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = 520f,
                ),
            )
        }
    }

    val railWidthDp by animateDpAsState(
        targetValue = when {
            alphabetMode && isDragging -> 28.dp
            alphabetMode -> 24.dp
            isDragging -> 22.dp
            else -> 18.dp
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "fastScrollerRailWidth",
    )
    val railColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.90f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (alphabetMode) 0.36f else 0.24f)
        },
        animationSpec = tween(durationMillis = 160),
        label = "fastScrollerRailColor",
    )
    val thumbWidthDp by animateDpAsState(
        targetValue = if (isDragging) 10.dp else 6.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "fastScrollerThumbWidth",
    )
    val thumbHeightDp by animateDpAsState(
        targetValue = if (isDragging) 52.dp else 40.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "fastScrollerThumbHeight",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f)
        },
        animationSpec = tween(durationMillis = 150),
        label = "fastScrollerThumbColor",
    )

    Row(
        modifier = modifier.padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Schwebende federnde Indikator-Bubble links neben der Leiste
        AnimatedVisibility(
            visible = isBubbleVisible,
            enter = fadeIn(animationSpec = tween(durationMillis = 130)) +
                scaleIn(
                    initialScale = 0.52f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = 480f,
                    ),
                ),
            exit = fadeOut(animationSpec = tween(durationMillis = 170)) +
                scaleOut(
                    targetScale = 0.62f,
                    animationSpec = spring(
                        dampingRatio = 0.85f,
                        stiffness = 520f,
                    ),
                ),
            modifier = Modifier
                .offset {
                    val halfRail = railHeightPx / 2f
                    val clampBound = (halfRail * 0.90f).roundToInt().coerceAtLeast(0)
                    val bubbleY = (animatedBubbleY - halfRail)
                        .roundToInt()
                        .coerceIn(-clampBound, clampBound)
                    IntOffset(x = -10, y = bubbleY)
                },
        ) {
            if (alphabetMode) {
                Surface(
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .size(56.dp)
                        .graphicsLayer {
                            val pop = letterPopScale.value
                            scaleX = pop
                            scaleY = pop
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = (activeLetter ?: '#').toString(),
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            fontWeight = FontWeight.Black,
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shadowElevation = 10.dp,
                    modifier = Modifier.graphicsLayer {
                        val pop = letterPopScale.value
                        scaleX = pop
                        scaleY = pop
                    },
                ) {
                    Text(
                        text = "#${activeItemIndex + 1} / $totalItemCount",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }

        // Rechte Touch-Schiene mit Richtungs-Disambiguierung (lässt rechte Zurück-Geste sauber durch)
        Box(
            modifier = Modifier
                .width(railWidthDp)
                .fillMaxHeight()
                .onSizeChanged { railHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .clip(CircleShape)
                .background(railColor)
                .pointerInput(alphabetMode, sectionMap, totalItemCount, indexOffset, safeGridColumns) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        // Bewusst NICHT bei rohem ACTION_DOWN aktivieren, damit rechte Zurück-Gesten nie blockiert werden
                        val downPos = down.position
                        val downId = down.id
                        val slop = viewConfiguration.touchSlop
                        var latchedVertical = false
                        var abortedHorizontal = false
                        var maxTravelSq = 0f

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == downId } ?: break

                                if (change.isConsumed) {
                                    abortedHorizontal = true
                                    break
                                }

                                if (!change.pressed) {
                                    if (!latchedVertical && !abortedHorizontal && maxTravelSq <= slop * slop) {
                                        handleTapAt(downPos.y)
                                    }
                                    break
                                }

                                val dx = change.position.x - downPos.x
                                val dy = change.position.y - downPos.y
                                val distSq = dx * dx + dy * dy
                                if (distSq > maxTravelSq) maxTravelSq = distSq

                                if (!latchedVertical) {
                                    val absDx = abs(dx)
                                    val absDy = abs(dy)
                                    // Horizontale Wischbewegung nach links/innen -> sofort für Android Zurück-Geste freigeben
                                    if ((dx < -slop * 0.45f && absDx > absDy * 0.65f) ||
                                        (absDx > slop * 0.6f && absDx >= absDy * 0.85f)
                                    ) {
                                        abortedHorizontal = true
                                        break
                                    }
                                    if (absDy >= slop * 0.7f && absDy > absDx * 1.35f) {
                                        latchedVertical = true
                                        isDragging = true
                                        change.consume()
                                        handleDragAt(change.position.y)
                                    }
                                } else {
                                    change.consume()
                                    handleDragAt(change.position.y)
                                }
                            }
                        } finally {
                            if (latchedVertical) {
                                isDragging = false
                                rawEdgeBounce = 0f
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (alphabetMode) {
                val activeCharIdx = activeLetter?.let { chars.indexOf(it) } ?: -1
                val waveShiftPx = with(density) { 1.dp.toPx() }
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 6.dp)
                        .graphicsLayer {
                            translationY = totalEdgeBounce * 6.dp.toPx()
                        },
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    chars.forEachIndexed { idx, ch ->
                        val dist = if (isBubbleVisible && activeCharIdx >= 0) abs(idx - activeCharIdx) else 99
                        val isActive = dist == 0
                        val hasEntries = ch in sectionMap
                        val targetScale = when (dist) {
                            0 -> 1.34f
                            1 -> 1.14f
                            else -> 1.0f
                        }
                        val targetShiftX = when (dist) {
                            0 -> -3f * waveShiftPx
                            1 -> -1f * waveShiftPx
                            else -> 0f
                        }
                        val charScale by animateFloatAsState(
                            targetValue = targetScale,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = 560f,
                            ),
                            label = "alphaCharScale_$idx",
                        )
                        val charShiftX by animateFloatAsState(
                            targetValue = targetShiftX,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = 560f,
                            ),
                            label = "alphaCharShift_$idx",
                        )
                        Text(
                            text = ch.toString(),
                            fontSize = 8.sp,
                            lineHeight = 9.sp,
                            fontWeight = if (isActive) FontWeight.Black else if (hasEntries) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                isActive -> MaterialTheme.colorScheme.primary
                                hasEntries -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f)
                            },
                            modifier = Modifier.graphicsLayer {
                                scaleX = charScale
                                scaleY = charScale
                                translationX = charShiftX
                            },
                        )
                    }
                }
            } else {
                val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
                val railInsetPx = with(density) { 4.dp.toPx() }
                val availableTravelPx = (railHeightPx - thumbHeightPx - 2f * railInsetPx).coerceAtLeast(0f)
                val clampedThumbFraction = animatedThumbFraction.coerceIn(0f, 1f)
                val minThumbY = railInsetPx.roundToInt()
                val maxThumbY = (railInsetPx + availableTravelPx).roundToInt().coerceAtLeast(minThumbY)
                val squash = abs(totalEdgeBounce)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset {
                            val thumbY = (railInsetPx + clampedThumbFraction * availableTravelPx)
                                .roundToInt()
                                .coerceIn(minThumbY, maxThumbY)
                            IntOffset(0, thumbY)
                        }
                        .graphicsLayer {
                            transformOrigin = if (totalEdgeBounce < 0f) {
                                TransformOrigin(0.5f, 0f)
                            } else {
                                TransformOrigin(0.5f, 1f)
                            }
                            scaleY = 1f - 0.16f * squash
                            scaleX = 1f + 0.14f * squash
                        }
                        .width(thumbWidthDp)
                        .height(thumbHeightDp)
                        .clip(CircleShape)
                        .background(thumbColor),
                )
            }
        }
    }
}
