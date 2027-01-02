@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
)

package com.spotify.expressive.ui.library

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.spotify.expressive.data.repository.DuplicateTrackOccurrence
import com.spotify.expressive.data.repository.findPlaylistDuplicates
import com.spotify.expressive.data.repository.sanitizePlaylistDescription
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.data.settings.ThemeMode
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistIndexRepository
import com.spotify.expressive.ui.components.AlphabetFastScroller
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.ExpressiveDropdownMenu
import com.spotify.expressive.ui.components.ExpressiveMenuItem
import com.spotify.expressive.ui.components.ExpressivePlayShuffleSplitButton
import com.spotify.expressive.ui.components.ExpressivePullToRefreshBox
import com.spotify.expressive.ui.components.LibraryToggleButton
import com.spotify.expressive.ui.components.LikedSongsCoverArtwork
import com.spotify.expressive.ui.components.LocalSongCreditsHandler
import com.spotify.expressive.ui.components.MessageSpace
import com.spotify.expressive.ui.components.TrackListSkeleton
import com.spotify.expressive.ui.components.TrackRowItem
import com.spotify.expressive.ui.components.formatTotalDurationGerman
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.components.songMenuEntries
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.theme.AlbumColors
import com.spotify.expressive.ui.theme.AlbumPaletteExtractor
import kotlin.math.roundToInt

/** Weiterer Eintrag im Menü der Playlist-Seite. Er steht dort auch bei den Lieblingssongs. */
@Immutable
data class PlaylistMenuEntry(val text: String, val icon: ImageVector, val onClick: () -> Unit)

/**
 * Detailansicht einer Playlist oder der "Lieblingssongs" (`Liked Songs`):
 * - Großer expressiver Header mit Cover, Titel, Beschreibung und `ExpressivePlayShuffleSplitButton`
 * - Vollständige Track-Liste zum direkten Starten einzelner Songs im Playlist-Kontext
 * - 3-Punkte-Menü (Song-Options-BottomSheet) inkl. "Aus dieser Playlist entfernen" für eigene & kollaborative Playlists
 */
@Composable
fun PlaylistDetailScreen(
    uiState: PlaylistDetailUiState,
    currentPlayingTrackUri: String?,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onPlayAll: (shuffle: Boolean, visibleTracks: List<Track>) -> Unit,
    onPlayTrackAtIndex: (Track, Int, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onSortOptionChange: (PlaylistSortOption) -> Unit,
    onRetry: () -> Unit,
    onAddToPlaylist: ((Track) -> Unit)? = null,
    onRemoveFromPlaylist: ((Track) -> Unit)? = null,
    onAddToQueue: ((Track) -> Unit)? = null,
    onToggleInLibrary: (() -> Unit)? = null,
    onReAuthenticate: (() -> Unit)? = null,
    onSavePlaylistEdits: ((name: String, description: String, newCoverUri: Uri?, onDone: () -> Unit) -> Unit)? = null,
    onClearEditError: (() -> Unit)? = null,
    onRefresh: () -> Unit = onRetry,
    libraryRepository: LibraryRepository? = null,
    onReorderTrack: ((fromIndex: Int, toIndex: Int) -> Unit)? = null,
    onRemoveDuplicates: ((List<DuplicateTrackOccurrence>) -> Unit)? = null,
    onRemoveSelectedTracks: ((List<Track>) -> Unit)? = null,
    onDuplicatePlaylist: (() -> Unit)? = null,
    onMergeWithPlaylist: ((other: Playlist, createNew: Boolean, newName: String, onDone: () -> Unit) -> Unit)? = null,
    onSharePlaylistCard: (() -> Unit)? = null,
    onShowMessage: ((String) -> Unit)? = null,
    showBackButton: Boolean = true,
    playlistIndex: PlaylistIndexRepository? = null,
    extraMenuEntries: List<PlaylistMenuEntry> = emptyList(),
    /** Schwebt über dem Mini-Player, solange nicht ausgewählt oder umsortiert wird. */
    bottomNotice: (@Composable () -> Unit)? = null,
    /** Blendet im Menü aus, was die Playlist verändern würde. */
    isLocked: Boolean = false,
    modifier: Modifier = Modifier,
    /** Hinweis über den Songs, zum Beispiel zu einem Filter. Er erklärt auch eine leere Liste. */
    listNotice: (@Composable () -> Unit)? = null,
    onSelectedTracksAdded: ((List<Track>) -> Unit)? = null,
    /** Höhe der Leiste für die Mehrfachauswahl, sonst 0. Meldungen sollen sie nicht verdecken. */
    onSelectionBarHeightChange: (Dp) -> Unit = {},
    /** Der Knopf zum laufenden Song sitzt auf Höhe der Meldungen und weicht ihnen aus. */
    messageSpace: MessageSpace? = null,
) {
    val strings = LocalAppStrings.current
    val texts = strings.playlistTexts
    val displayTitle = if (uiState.isLikedSongs) strings.likedSongs else uiState.title
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    var selectedTrackForOptions by remember { mutableStateOf<Track?>(null) }
    var showRemoveOwnPlaylistDialog by remember { mutableStateOf(false) }
    var showEditPlaylistSheet by rememberSaveable { mutableStateOf(false) }
    var showDuplicatesSheet by remember { mutableStateOf(false) }
    var showMergeSheet by remember { mutableStateOf(false) }
    var showBatchAddSheet by remember { mutableStateOf(false) }
    var isReorderMode by remember(uiState.playlistId) { mutableStateOf(false) }
    var isSelectionMode by remember(uiState.playlistId) { mutableStateOf(false) }
    var selectedKeys by remember(uiState.playlistId) { mutableStateOf<Set<String>>(emptySet()) }
    var isSearchExpanded by rememberSaveable(uiState.playlistId) { mutableStateOf(false) }
    var searchQuery by rememberSaveable(uiState.playlistId) { mutableStateOf("") }

    var draggingIndex by remember { mutableIntStateOf(-1) }
    var draggingAccumulatedPx by remember { mutableFloatStateOf(0f) }
    val rowStepPx = with(density) { 78.dp.toPx() }

    val duplicates = remember(uiState.originalTracks, uiState.isLikedSongs, uiState.isLoadingMoreTracks) {
        if (uiState.isLikedSongs || uiState.isLoadingMoreTracks) emptyList()
        else findPlaylistDuplicates(uiState.originalTracks)
    }

    val canEnterReorder = !uiState.isLikedSongs &&
        uiState.canModifyPlaylist &&
        uiState.sortOption == PlaylistSortOption.DEFAULT &&
        searchQuery.isBlank() &&
        onReorderTrack != null &&
        uiState.originalTracks.size > 1

    // Verschoben wird nach Plätzen der Anzeige: Mit Sortierung, Suche oder Sperre träfe es den falschen Song
    LaunchedEffect(canEnterReorder) {
        if (!canEnterReorder) isReorderMode = false
    }

    // Das Suchfeld steht ganz oben in der Liste und muss auch nach dem Scrollen sichtbar werden
    LaunchedEffect(isSearchExpanded) {
        if (isSearchExpanded) listState.scrollToItem(0)
    }

    // Beim Einschalten soll der Hinweis zu sehen sein; beim Drehen bleibt die Liste, wo sie ist
    var hadListNotice by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(listNotice != null) {
        val isNew = listNotice != null && !hadListNotice
        hadListNotice = listNotice != null
        if (isNew) listState.animateScrollToItem(0)
    }

    BackHandler(enabled = isSelectionMode || isReorderMode) {
        if (isSelectionMode) {
            isSelectionMode = false
            selectedKeys = emptySet()
        } else if (isReorderMode) {
            isReorderMode = false
        }
    }

    val displayedTracks = remember(uiState.tracks, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            uiState.tracks
        } else {
            uiState.tracks.filter { track ->
                track.name.lowercase().contains(q) ||
                    track.artistLine.lowercase().contains(q) ||
                    track.albumName.lowercase().contains(q)
            }
        }
    }

    val trackItemKeys = remember(displayedTracks) {
        val seenCounts = HashMap<String, Int>(displayedTracks.size)
        displayedTracks.map { track ->
            val baseKey = track.id.ifBlank { track.uri }
            val occurrence = seenCounts.getOrDefault(baseKey, 0)
            seenCounts[baseKey] = occurrence + 1
            "${baseKey}_$occurrence"
        }
    }

    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val isPureOled = LocalAppSettings.current.themeMode == ThemeMode.OLED_BLACK
    val backgroundColor = if (isPureOled) Color.Black else MaterialTheme.colorScheme.background
    val fallbackContainer = MaterialTheme.colorScheme.primaryContainer
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary

    // Dynamische Cover-Farbpalette exakt wie in AlbumScreen (für Lieblingssongs abgestimmt auf das Symbol)
    val paletteKey = if (uiState.isLikedSongs) null else uiState.coverUrl
    val albumPalette by produceState<AlbumColors?>(initialValue = null, key1 = paletteKey) {
        value = if (paletteKey != null) AlbumPaletteExtractor.extract(context, paletteKey) else null
    }
    val targetTopColor = remember(uiState.isLikedSongs, albumPalette, backgroundColor, fallbackContainer, primaryColor, tertiaryColor, isPureOled) {
        when {
            isPureOled -> Color.Black
            uiState.isLikedSongs -> lerp(backgroundColor, lerp(primaryColor, tertiaryColor, 0.35f), 0.50f)
            else -> {
                val accent = albumPalette?.let { lerp(it.darkVibrant, it.vibrant, 0.40f) } ?: fallbackContainer
                lerp(backgroundColor, accent, 0.64f)
            }
        }
    }
    val targetMidColor = remember(uiState.isLikedSongs, albumPalette, backgroundColor, fallbackContainer, isPureOled) {
        when {
            isPureOled -> Color.Black
            uiState.isLikedSongs -> lerp(backgroundColor, fallbackContainer, 0.22f)
            else -> {
                val mid = albumPalette?.let { lerp(it.darkMuted, it.dominant, 0.32f) } ?: fallbackContainer
                lerp(backgroundColor, mid, 0.24f)
            }
        }
    }
    val animatedTopColor by animateColorAsState(
        targetValue = targetTopColor,
        animationSpec = androidx.compose.animation.core.tween(550),
        label = "playlistTopColor",
    )
    val animatedMidColor by animateColorAsState(
        targetValue = targetMidColor,
        animationSpec = androidx.compose.animation.core.tween(550),
        label = "playlistMidColor",
    )

    val collapseDistancePx = with(density) {
        (if (uiState.isLikedSongs) 108.dp else 210.dp).toPx()
    }
    val collapseFraction = remember(collapseDistancePx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / collapseDistancePx).coerceIn(0f, 1f)
        }
    }

    val pinnedBarBgColor = remember(backgroundColor, animatedTopColor, isPureOled) {
        if (isPureOled) Color.Black else lerp(backgroundColor, animatedTopColor, 0.72f)
    }

    val onEditPlaylistAction: (() -> Unit)? = if (!isLocked && !uiState.isLikedSongs && uiState.isOwnPlaylist && onSavePlaylistEdits != null) {
        {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClearEditError?.invoke()
            showEditPlaylistSheet = true
        }
    } else null
    val onStartReorderAction: (() -> Unit)? = if (canEnterReorder) {
        {
            isSelectionMode = false
            selectedKeys = emptySet()
            isReorderMode = !isReorderMode
        }
    } else null
    val onOpenDuplicatesAction: (() -> Unit)? = if (!uiState.isLikedSongs && uiState.canModifyPlaylist && onRemoveDuplicates != null) {
        { showDuplicatesSheet = true }
    } else null
    val onOpenMergeAction: (() -> Unit)? = if (!isLocked && !uiState.isLikedSongs && libraryRepository != null && onMergeWithPlaylist != null) {
        { showMergeSheet = true }
    } else null
    val onLibraryToggleAction: (() -> Unit)? = if (!isLocked && !uiState.isLikedSongs && onToggleInLibrary != null) {
        {
            if (uiState.isInLibrary && uiState.isOwnPlaylist) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                showRemoveOwnPlaylistDialog = true
            } else {
                haptics.performHapticFeedback(
                    if (uiState.isInLibrary) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
                )
                onToggleInLibrary()
            }
        }
    } else null

    val hasDuplicatesBanner = !isReorderMode && !isSelectionMode && uiState.canModifyPlaylist && duplicates.isNotEmpty() && onRemoveDuplicates != null
    val hasPermissionBanner = uiState.errorMessage != null && uiState.isPermissionError
    val trackStartIndex = 1 +
        (if (listNotice != null) 1 else 0) +
        (if (isReorderMode) 1 else 0) +
        (if (hasDuplicatesBanner) 1 else 0) +
        (if (hasPermissionBanner) 1 else 0)

    val isListScrollable by remember(listState) {
        derivedStateOf { listState.canScrollForward || listState.canScrollBackward }
    }
    val showFastScroller = !isReorderMode && !uiState.isLoading && displayedTracks.isNotEmpty() && isListScrollable

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor),
    ) {
        if (!isPureOled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to animatedTopColor,
                            0.28f to animatedMidColor,
                            0.58f to backgroundColor.copy(alpha = 0.96f),
                            1.0f to backgroundColor,
                        ),
                    ),
            )
        }

        ExpressivePullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = statusBarTopPadding + 66.dp,
                    bottom = bottomContentPadding + 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "playlist_header", contentType = "header") {
                    PlaylistHeaderSection(
                        uiState = uiState,
                        collapseFraction = { collapseFraction.value },
                        isSearchExpanded = isSearchExpanded,
                        searchQuery = searchQuery,
                        filteredCount = displayedTracks.size,
                        onSearchQueryChange = { searchQuery = it },
                        onPlay = { onPlayAll(false, displayedTracks) },
                        onShuffle = { onPlayAll(true, displayedTracks) },
                        onEditPlaylist = onEditPlaylistAction,
                        onLibraryToggleClick = onLibraryToggleAction,
                    )
                }

        if (listNotice != null) {
            item(key = "list_notice", contentType = "list_notice") { listNotice() }
        }

        if (isReorderMode) {
            item(key = "reorder_mode_banner", contentType = "reorder_banner") {
                ReorderModeBanner(
                    onDone = { isReorderMode = false },
                )
            }
        }

        if (!isReorderMode && !isSelectionMode && uiState.canModifyPlaylist && duplicates.isNotEmpty() && onRemoveDuplicates != null) {
            item(key = "duplicates_banner", contentType = "duplicates_banner") {
                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        showDuplicatesSheet = true
                    },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = texts.duplicateBanner(duplicates.size),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (uiState.errorMessage != null && uiState.isPermissionError) {
            item(key = "permission_error_banner", contentType = "error_banner") {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = uiState.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (onReAuthenticate != null) {
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onReAuthenticate()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(texts.reconnectPermission)
                            }
                        }
                    }
                }
            }
        }

        when {
            uiState.isLoading && uiState.tracks.isEmpty() -> {
                item(key = "loading_indicator", contentType = "loading") {
                    TrackListSkeleton(
                        count = 8,
                        horizontalPadding = 16.dp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }

            uiState.loadState is PlaylistLoadState.Restricted && uiState.tracks.isEmpty() -> {
                item(key = "restricted_playlist_card", contentType = "restricted") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = MaterialShapes.Cookie9Sided.toShape(),
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.Lock,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = texts.restrictedTitle,
                                        style = MaterialTheme.typography.titleMediumEmphasized,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "Spotify Development Mode",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }

                            Text(
                                text = texts.restrictedBody,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            Button(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onPlayAll(false, displayedTracks)
                                },
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = texts.playAnyway,
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                )
                            }

                            if (onReAuthenticate != null) {
                                FilledTonalButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        onReAuthenticate()
                                    },
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(texts.updatePermission)
                                }
                            }
                        }
                    }
                }
            }

            uiState.errorMessage != null && uiState.tracks.isEmpty() -> {
                item(key = "error_message", contentType = "error") {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = uiState.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Spacer(Modifier.height(10.dp))
                            Button(onClick = onRetry) {
                                Text(texts.reload)
                            }
                        }
                    }
                }
            }

            searchQuery.isNotBlank() && displayedTracks.isEmpty() -> {
                item(key = "empty_search_result", contentType = "empty_search") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = texts.noMatchesFor.fill("query" to searchQuery),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = texts.noMatchesHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { searchQuery = "" }) {
                                Text(texts.resetSearch)
                            }
                        }
                    }
                }
            }

            !uiState.isLoading && uiState.tracks.isEmpty() && searchQuery.isBlank() && listNotice == null -> {
                item(key = "empty_playlist_card", contentType = "empty_playlist") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (uiState.isLikedSongs) {
                                    texts.emptyLikedTitle
                                } else {
                                    texts.emptyPlaylistTitle
                                },
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (uiState.isLikedSongs) {
                                    texts.emptyLikedHint
                                } else {
                                    texts.emptyPlaylistHint
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!uiState.isLikedSongs && uiState.isOwnPlaylist && onSavePlaylistEdits != null) {
                                Spacer(Modifier.height(4.dp))
                                FilledTonalButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        onClearEditError?.invoke()
                                        showEditPlaylistSheet = true
                                    },
                                    shape = RoundedCornerShape(50),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(texts.editDetailsButton)
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                itemsIndexed(
                    items = displayedTracks,
                    key = { index, track ->
                        trackItemKeys.getOrElse(index) { "${track.id}_$index" }
                    },
                    contentType = { _, _ -> "track_item" },
                ) { index, track ->
                    val itemKey = trackItemKeys.getOrElse(index) { "${track.id}_$index" }
                    val isSelected = itemKey in selectedKeys
                    val isDraggingThis = isReorderMode && draggingIndex == index

                    TrackRowItem(
                        track = track,
                        isPlayingThisTrack = track.uri == currentPlayingTrackUri,
                        isLiked = track.id in uiState.likedTrackIds,
                        indexBadge = index + 1,
                        isSelectionMode = isSelectionMode,
                        isSelected = isSelected,
                        onClick = {
                            if (isSelectionMode) {
                                val next = if (isSelected) selectedKeys - itemKey else selectedKeys + itemKey
                                selectedKeys = next
                                if (next.isEmpty()) isSelectionMode = false
                            } else if (!isReorderMode) {
                                onPlayTrackAtIndex(track, index, displayedTracks)
                            }
                        },
                        onLongClick = if (!isReorderMode && !isSelectionMode) {
                            {
                                isSelectionMode = true
                                selectedKeys = setOf(itemKey)
                            }
                        } else null,
                        onLikeToggle = { onToggleLike(track) },
                        onAddToPlaylist = onAddToPlaylist,
                        onOpenMoreOptions = if (!isSelectionMode && !isReorderMode) {
                            { selectedTrackForOptions = it }
                        } else null,
                        swipeEnabled = !isReorderMode && !isSelectionMode,
                        trailingAccessory = if (isReorderMode && onReorderTrack != null) {
                            {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            if (index > 0) {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onReorderTrack(index, index - 1)
                                            }
                                        },
                                        enabled = index > 0,
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.KeyboardArrowUp,
                                            contentDescription = texts.moveUp,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (index < displayedTracks.lastIndex) {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onReorderTrack(index, index + 1)
                                            }
                                        },
                                        enabled = index < displayedTracks.lastIndex,
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.KeyboardArrowDown,
                                            contentDescription = texts.moveDown,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.DragHandle,
                                        contentDescription = texts.move,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(28.dp)
                                            .pointerInput(displayedTracks.size, index) {
                                                detectVerticalDragGestures(
                                                    onDragStart = {
                                                        draggingIndex = index
                                                        draggingAccumulatedPx = 0f
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    },
                                                    onDragEnd = {
                                                        val from = draggingIndex
                                                        val steps = (draggingAccumulatedPx / rowStepPx).roundToInt()
                                                        val target = (from + steps).coerceIn(0, displayedTracks.lastIndex)
                                                        draggingIndex = -1
                                                        draggingAccumulatedPx = 0f
                                                        if (from in displayedTracks.indices && target != from) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                                            onReorderTrack(from, target)
                                                        }
                                                    },
                                                    onDragCancel = {
                                                        draggingIndex = -1
                                                        draggingAccumulatedPx = 0f
                                                    },
                                                    onVerticalDrag = { change, dragAmount ->
                                                        change.consume()
                                                        draggingAccumulatedPx += dragAmount
                                                    },
                                                )
                                            },
                                    )
                                }
                            }
                        } else null,
                        modifier = Modifier
                            .animateItem()
                            .zIndex(if (isDraggingThis) 1f else 0f)
                            .graphicsLayer {
                                if (isDraggingThis) {
                                    translationY = draggingAccumulatedPx
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                    shadowElevation = 12f
                                }
                            }
                            .padding(
                                start = 16.dp,
                                end = if (showFastScroller) 34.dp else 16.dp,
                            ),
                    )
                }

                if (uiState.isLoadingMoreTracks) {
                    item(key = "loading_more_tracks_footer", contentType = "loading_more") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ContainedLoadingIndicator(modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = texts.loadingMoreProgress.fill(
                                    "loaded" to uiState.originalTracks.size,
                                    "total" to maxOf(uiState.totalTrackCount, uiState.originalTracks.size),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
    }

    // Angepinnte, beim Scrollen kollabierende Top-Bar mit Mini-Cover, Titel & Play-Button
    PlaylistCollapsingTopBar(
        uiState = uiState,
        statusBarTopPadding = statusBarTopPadding,
        backgroundColor = pinnedBarBgColor,
        backgroundAlpha = { ((collapseFraction.value - 0.32f) / 0.5f).coerceIn(0f, 1f) },
        titleAlpha = { if (isSearchExpanded) 1f else ((collapseFraction.value - 0.48f) / 0.38f).coerceIn(0f, 1f) },
        showBackButton = showBackButton,
        isSearchExpanded = isSearchExpanded,
        onToggleSearch = {
            isSearchExpanded = !isSearchExpanded
            if (!isSearchExpanded) searchQuery = ""
        },
        onBack = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onBack()
        },
        onPlay = { onPlayAll(false, displayedTracks) },
        onSortOptionChange = onSortOptionChange,
        onRefresh = onRefresh,
        onEditPlaylist = onEditPlaylistAction,
        onStartReorder = onStartReorderAction,
        duplicateCount = if (uiState.canModifyPlaylist) duplicates.size else 0,
        onOpenDuplicates = onOpenDuplicatesAction,
        onDuplicatePlaylist = if (!isLocked && !uiState.isLikedSongs && onDuplicatePlaylist != null) onDuplicatePlaylist else null,
        onOpenMergeSheet = onOpenMergeAction,
        onSharePlaylistCard = if (!uiState.isLikedSongs && onSharePlaylistCard != null) onSharePlaylistCard else null,
        onLibraryToggleClick = onLibraryToggleAction,
        extraMenuEntries = extraMenuEntries,
        modifier = Modifier.align(Alignment.TopCenter),
    )

    // Seitliche Schnellscroll-Leiste mit Song-Zähler für alle scrollbaren Playlists
    if (showFastScroller) {
        AlphabetFastScroller(
            listState = listState,
            itemLabels = emptyList(),
            indexOffset = trackStartIndex,
            alphabetMode = false,
            totalItemCount = displayedTracks.size,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(
                    top = statusBarTopPadding + 92.dp,
                    bottom = bottomContentPadding + 4.dp,
                ),
        )
    }

    val isPlainList = !isSelectionMode && !isReorderMode
    val playingRows = remember(displayedTracks, currentPlayingTrackUri, trackStartIndex, isPlainList) {
        displayedTracks.indices
            .filter { isPlainList && displayedTracks[it].uri == currentPlayingTrackUri }
            .map { it + trackStartIndex }
    }
    val noticeBottom = bottomContentPadding + 10.dp
    var noticeHeightPx by remember { mutableIntStateOf(0) }
    if (bottomNotice != null && isPlainList) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = noticeBottom)
                .onSizeChanged { noticeHeightPx = it.height },
        ) { bottomNotice() }
        DisposableEffect(Unit) { onDispose { noticeHeightPx = 0 } }
    }
    val navigationBarPx = WindowInsets.navigationBars.getBottom(density)
    JumpToPlayingSongButton(
        listState = listState,
        playingRows = playingRows,
        bottomPx = {
            with(density) {
                val resting = navigationBarPx + (messageSpace?.bottom ?: bottomContentPadding).roundToPx()
                val gap = 8.dp.roundToPx()
                maxOf(
                    resting + 4.dp.roundToPx(),
                    messageSpace?.heightPx?.takeIf { it > 0 }?.let { resting + it + gap } ?: 0,
                    noticeHeightPx.takeIf { it > 0 }?.let { noticeBottom.roundToPx() + it + gap } ?: 0,
                )
            }
        },
        modifier = Modifier
            .align(Alignment.BottomEnd)
            // Lässt die Schnellscroll-Leiste frei
            .padding(end = if (showFastScroller) 42.dp else 16.dp),
    )

    var selectionBarHeight by remember { mutableStateOf(0.dp) }
    val reportSelectionBarHeight by rememberUpdatedState(onSelectionBarHeightChange)
    DisposableEffect(isSelectionMode, selectionBarHeight) {
        reportSelectionBarHeight(if (isSelectionMode) selectionBarHeight else 0.dp)
        onDispose { reportSelectionBarHeight(0.dp) }
    }

    // Floating Multi-Select Aktionsleiste am unteren Rand oberhalb von Mini-Player / Navigation
    AnimatedVisibility(
        visible = isSelectionMode,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = bottomContentPadding + 10.dp)
            .onSizeChanged { selectionBarHeight = with(density) { it.height.toDp() } },
        enter = fadeIn() + scaleIn(initialScale = 0.94f),
        exit = fadeOut() + scaleOut(targetScale = 0.94f),
    ) {
        val selectedTracksList = remember(selectedKeys, displayedTracks, trackItemKeys) {
            displayedTracks.filterIndexed { idx, _ ->
                trackItemKeys.getOrElse(idx) { "" } in selectedKeys
            }
        }
        MultiSelectActionBar(
            selectedCount = selectedTracksList.size,
            allSelected = selectedTracksList.size == displayedTracks.size && displayedTracks.isNotEmpty(),
            canRemove = uiState.canModifyPlaylist && onRemoveSelectedTracks != null,
            onToggleSelectAll = {
                selectedKeys = if (selectedTracksList.size == displayedTracks.size) {
                    emptySet()
                } else {
                    trackItemKeys.toSet()
                }
            },
            onAddToQueue = {
                if (onAddToQueue != null) {
                    selectedTracksList.forEach { onAddToQueue(it) }
                    onShowMessage?.invoke(texts.queued(selectedTracksList.size))
                }
                isSelectionMode = false
                selectedKeys = emptySet()
            },
            onAddToPlaylist = {
                if (libraryRepository != null) {
                    showBatchAddSheet = true
                }
            },
            onRemove = {
                val list = selectedTracksList
                isSelectionMode = false
                selectedKeys = emptySet()
                onRemoveSelectedTracks?.invoke(list)
            },
            onClose = {
                isSelectionMode = false
                selectedKeys = emptySet()
            },
        )
    }
    }

    if (showDuplicatesSheet && onRemoveDuplicates != null) {
        PlaylistDuplicatesSheet(
            duplicates = duplicates,
            isBusy = uiState.isBusyManagementAction,
            onRemoveAll = {
                onRemoveDuplicates(duplicates)
                showDuplicatesSheet = false
            },
            onDismiss = { showDuplicatesSheet = false },
        )
    }

    if (showMergeSheet && libraryRepository != null && onMergeWithPlaylist != null) {
        MergePlaylistSheet(
            currentPlaylistId = uiState.playlistId,
            currentPlaylistName = displayTitle,
            canModifyCurrent = uiState.canModifyPlaylist && !uiState.isLikedSongs,
            libraryRepository = libraryRepository,
            isBusy = uiState.isBusyManagementAction,
            onMerge = { other, createNew, newName ->
                onMergeWithPlaylist(other, createNew, newName) {
                    showMergeSheet = false
                }
            },
            onDismiss = { showMergeSheet = false },
        )
    }

    if (showBatchAddSheet && libraryRepository != null) {
        val selectedTracksList = displayedTracks.filterIndexed { idx, _ ->
            trackItemKeys.getOrElse(idx) { "" } in selectedKeys
        }
        BatchAddTracksToPlaylistSheet(
            tracks = selectedTracksList,
            libraryRepository = libraryRepository,
            onAdded = { playlistName, count ->
                isSelectionMode = false
                selectedKeys = emptySet()
                onSelectedTracksAdded?.invoke(selectedTracksList)
                onShowMessage?.invoke(texts.addedTo(count, playlistName))
            },
            onError = { msg -> onShowMessage?.invoke(msg) },
            onDismiss = { showBatchAddSheet = false },
            playlistIndex = playlistIndex,
        )
    }

    if (showEditPlaylistSheet && onSavePlaylistEdits != null) {
        EditPlaylistBottomSheet(
            initialName = displayTitle,
            initialDescription = uiState.description,
            currentCoverUrl = uiState.coverUrl,
            currentLocalCoverUri = uiState.localCoverPreviewUri,
            isSaving = uiState.isEditingPlaylist,
            savingStatusText = uiState.editSavingStatus,
            errorMessage = uiState.editErrorMessage,
            isCoverPermissionError = uiState.isEditCoverPermissionError,
            onDismiss = {
                showEditPlaylistSheet = false
                onClearEditError?.invoke()
            },
            onSave = { newName, newDescription, newCoverUri ->
                onSavePlaylistEdits(newName, newDescription, newCoverUri) {
                    showEditPlaylistSheet = false
                }
            },
            onReAuthenticateForCover = onReAuthenticate,
        )
    }

    if (showRemoveOwnPlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveOwnPlaylistDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = {
                Text(
                    text = texts.removeOwnTitle,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = texts.removeOwnMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        showRemoveOwnPlaylistDialog = false
                        onToggleInLibrary?.invoke()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    shape = RoundedCornerShape(50),
                ) {
                    Text(texts.remove)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRemoveOwnPlaylistDialog = false },
                ) {
                    Text(strings.cancel)
                }
            },
        )
    }

    selectedTrackForOptions?.let { track ->
        val isLiked = track.id in uiState.likedTrackIds
        val sheetState = rememberExpandedModalSheetState()

        ModalBottomSheet(
            properties = expressiveSheetProperties(),
            onDismissRequest = { selectedTrackForOptions = null },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Header: Song Cover + Titel + Künstler
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArtworkImage(
                        imageUrl = track.imageUrl,
                        contentDescription = track.name,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(56.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.name,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = buildString {
                                append(track.artistLine)
                                if (track.albumName.isNotBlank()) {
                                    append(" • ")
                                    append(track.albumName)
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Option 1: Jetzt abspielen
                PlaylistTrackOptionRow(
                    icon = Icons.Rounded.PlayArrow,
                    title = texts.playNowTitle,
                    subtitle = texts.playNowSubtitle,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        val idx = displayedTracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                        selectedTrackForOptions = null
                        onPlayTrackAtIndex(track, idx, displayedTracks)
                    },
                )

                // Option 2: Zur Warteschlange hinzufügen
                if (onAddToQueue != null) {
                    PlaylistTrackOptionRow(
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        title = strings.addToQueue,
                        subtitle = texts.playNextSubtitle,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            selectedTrackForOptions = null
                            onAddToQueue(track)
                        },
                    )
                }

                // Option 3: Zu Playlist hinzufügen
                if (onAddToPlaylist != null) {
                    PlaylistTrackOptionRow(
                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        title = strings.addToPlaylist,
                        subtitle = texts.saveElsewhereSubtitle,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            selectedTrackForOptions = null
                            onAddToPlaylist(track)
                        },
                    )
                }

                // Option 4: Zu Lieblingssongs hinzufügen / entfernen (falls nicht schon in Lieblingssongs-Ansicht)
                if (!uiState.isLikedSongs) {
                    PlaylistTrackOptionRow(
                        icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        title = if (isLiked) texts.removeFromLiked else texts.addToLiked,
                        subtitle = if (isLiked) texts.removeFromLibrary else texts.saveToLiked,
                        iconTint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            selectedTrackForOptions = null
                            onToggleLike(track)
                        },
                    )
                }

                // Gemeinsame Song-Aktionen: Künstler, Album, Playlists mit diesem Song
                songMenuEntries(track).forEach { entry ->
                    PlaylistTrackOptionRow(
                        icon = entry.icon,
                        title = entry.text,
                        subtitle = entry.hint,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            selectedTrackForOptions = null
                            entry.onClick()
                        },
                    )
                }

                // Option 4b: Song-Credits & Hintergrund-Infos
                val songCreditsHandler = LocalSongCreditsHandler.current
                if (songCreditsHandler != null) {
                    PlaylistTrackOptionRow(
                        icon = Icons.Rounded.Info,
                        title = strings.songCredits,
                        subtitle = texts.creditsSubtitle,
                        iconTint = MaterialTheme.colorScheme.primary,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            selectedTrackForOptions = null
                            songCreditsHandler(track)
                        },
                    )
                }

                // Option 5: Aus dieser Playlist entfernen (für Eigentümer, kollaborative Playlists & Lieblingssongs)
                if (uiState.canModifyPlaylist && onRemoveFromPlaylist != null) {
                    PlaylistTrackOptionRow(
                        icon = Icons.Rounded.DeleteOutline,
                        title = texts.removeFromThisPlaylist,
                        subtitle = if (uiState.isLikedSongs) {
                            texts.removesFromLiked.fill("track" to track.name)
                        } else {
                            texts.removesFromPlaylist.fill("track" to track.name, "playlist" to displayTitle)
                        },
                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                        contentColor = MaterialTheme.colorScheme.error,
                        iconTint = MaterialTheme.colorScheme.error,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Reject)
                            selectedTrackForOptions = null
                            onRemoveFromPlaylist(track)
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun PlaylistTrackOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    iconTint: Color = MaterialTheme.colorScheme.primary,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = iconTint,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = contentColor,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PlaylistCollapsingTopBar(
    uiState: PlaylistDetailUiState,
    statusBarTopPadding: Dp,
    backgroundColor: Color,
    backgroundAlpha: () -> Float,
    titleAlpha: () -> Float,
    showBackButton: Boolean,
    isSearchExpanded: Boolean,
    onToggleSearch: () -> Unit,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onSortOptionChange: (PlaylistSortOption) -> Unit,
    onRefresh: () -> Unit,
    onEditPlaylist: (() -> Unit)?,
    onStartReorder: (() -> Unit)?,
    duplicateCount: Int,
    onOpenDuplicates: (() -> Unit)?,
    onDuplicatePlaylist: (() -> Unit)?,
    onOpenMergeSheet: (() -> Unit)?,
    onSharePlaylistCard: (() -> Unit)?,
    onLibraryToggleClick: (() -> Unit)?,
    extraMenuEntries: List<PlaylistMenuEntry>,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val texts = strings.playlistTexts
    val displayTitle = if (uiState.isLikedSongs) strings.likedSongs else uiState.title
    val haptics = LocalHapticFeedback.current
    val currentTitleAlpha by rememberUpdatedState(titleAlpha)
    val isTitleVisible by remember { derivedStateOf { currentTitleAlpha() > 0.05f } }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var playlistMenuExpanded by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind { drawRect(backgroundColor.copy(alpha = backgroundAlpha() * 0.96f)) }
            .padding(
                top = statusBarTopPadding + 10.dp,
                bottom = 8.dp,
                start = 16.dp,
                end = 16.dp,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showBackButton) {
                FilledTonalIconButton(
                    onClick = onBack,
                    shapes = IconButtonDefaults.shapes(
                        shape = CircleShape,
                        pressedShape = RoundedCornerShape(12.dp),
                    ),
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = strings.back,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Kompakter Header-Titel + Mini-Cover, der beim Scrollen weich einblendet
            Row(
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer { alpha = titleAlpha() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isTitleVisible) {
                    if (uiState.isLikedSongs) {
                        LikedSongsCoverArtwork(
                            shape = RoundedCornerShape(8.dp),
                            iconSize = 17.dp,
                            modifier = Modifier.size(30.dp),
                        )
                    } else {
                        ArtworkImage(
                            imageUrl = uiState.coverUrl,
                            contentDescription = null,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalIconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onPlay()
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = texts.playAction,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (uiState.tracks.isNotEmpty()) {
                FilledTonalIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onToggleSearch()
                    },
                    shapes = IconButtonDefaults.shapes(
                        shape = if (isSearchExpanded) RoundedCornerShape(14.dp) else CircleShape,
                        pressedShape = RoundedCornerShape(12.dp),
                    ),
                    colors = if (isSearchExpanded) {
                        IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        IconButtonDefaults.filledTonalIconButtonColors()
                    },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = if (isSearchExpanded) Icons.Filled.Clear else Icons.Filled.Search,
                        contentDescription = if (isSearchExpanded) texts.closeSearch else texts.searchInPlaylist,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Box {
                    FilledTonalIconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            sortMenuExpanded = true
                        },
                        shapes = IconButtonDefaults.shapes(
                            shape = CircleShape,
                            pressedShape = RoundedCornerShape(12.dp),
                        ),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                            contentDescription = texts.sortWith.fill("option" to texts.sortShortLabel(uiState.sortOption)),
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    ExpressiveDropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                    ) {
                        PlaylistSortOption.entries.forEach { option ->
                            val selected = option == uiState.sortOption
                            ExpressiveMenuItem(
                                text = texts.sortLabel(option),
                                selected = selected,
                                showTrailingCheck = true,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    sortMenuExpanded = false
                                    onSortOptionChange(option)
                                },
                            )
                        }
                    }
                }
            }

            if (extraMenuEntries.isNotEmpty() || onEditPlaylist != null || onStartReorder != null || onOpenDuplicates != null || onDuplicatePlaylist != null || onOpenMergeSheet != null || onSharePlaylistCard != null || onLibraryToggleClick != null) {
                Box {
                    FilledTonalIconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            playlistMenuExpanded = true
                        },
                        shapes = IconButtonDefaults.shapes(
                            shape = CircleShape,
                            pressedShape = RoundedCornerShape(12.dp),
                        ),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = texts.playlistOptions,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    ExpressiveDropdownMenu(
                        expanded = playlistMenuExpanded,
                        onDismissRequest = { playlistMenuExpanded = false },
                    ) {
                        if (onEditPlaylist != null) {
                            ExpressiveMenuItem(
                                text = texts.editPlaylist,
                                icon = Icons.Rounded.Edit,
                                highlighted = true,
                                onClick = {
                                    playlistMenuExpanded = false
                                    onEditPlaylist()
                                },
                            )
                        }
                        if (onStartReorder != null) {
                            ExpressiveMenuItem(
                                text = texts.reorderSongs,
                                icon = Icons.Rounded.SwapVert,
                                onClick = {
                                    playlistMenuExpanded = false
                                    onStartReorder()
                                },
                            )
                        }
                        if (onOpenDuplicates != null) {
                            ExpressiveMenuItem(
                                text = if (duplicateCount > 0) {
                                    texts.findDuplicatesCount.fill("count" to duplicateCount)
                                } else {
                                    texts.findDuplicates
                                },
                                icon = Icons.Rounded.DeleteSweep,
                                onClick = {
                                    playlistMenuExpanded = false
                                    onOpenDuplicates()
                                },
                            )
                        }
                        if (onDuplicatePlaylist != null) {
                            ExpressiveMenuItem(
                                text = texts.duplicatePlaylist,
                                icon = Icons.Rounded.ContentCopy,
                                onClick = {
                                    playlistMenuExpanded = false
                                    onDuplicatePlaylist()
                                },
                            )
                        }
                        if (onOpenMergeSheet != null) {
                            ExpressiveMenuItem(
                                text = texts.mergeWithPlaylist,
                                icon = Icons.AutoMirrored.Rounded.MergeType,
                                onClick = {
                                    playlistMenuExpanded = false
                                    onOpenMergeSheet()
                                },
                            )
                        }
                        extraMenuEntries.forEach { entry ->
                            ExpressiveMenuItem(
                                text = entry.text,
                                icon = entry.icon,
                                onClick = {
                                    playlistMenuExpanded = false
                                    entry.onClick()
                                },
                            )
                        }
                        if (onSharePlaylistCard != null) {
                            ExpressiveMenuItem(
                                text = texts.shareAsCard,
                                icon = Icons.Rounded.Share,
                                onClick = {
                                    playlistMenuExpanded = false
                                    onSharePlaylistCard()
                                },
                            )
                        }
                        if (onLibraryToggleClick != null) {
                            ExpressiveMenuItem(
                                text = if (uiState.isInLibrary) {
                                    texts.removeFromLibraryMenu
                                } else {
                                    texts.addToLibrary
                                },
                                icon = if (uiState.isInLibrary) {
                                    Icons.Rounded.DeleteOutline
                                } else {
                                    Icons.Rounded.AddCircleOutline
                                },
                                destructive = uiState.isInLibrary,
                                onClick = {
                                    playlistMenuExpanded = false
                                    onLibraryToggleClick()
                                },
                            )
                        }
                        ExpressiveMenuItem(
                            text = texts.refresh,
                            icon = Icons.Rounded.Refresh,
                            onClick = {
                                playlistMenuExpanded = false
                                onRefresh()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistHeaderSection(
    uiState: PlaylistDetailUiState,
    collapseFraction: () -> Float,
    isSearchExpanded: Boolean,
    searchQuery: String,
    filteredCount: Int,
    onSearchQueryChange: (String) -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onEditPlaylist: (() -> Unit)? = null,
    onLibraryToggleClick: (() -> Unit)? = null,
) {
    val strings = LocalAppStrings.current
    val texts = strings.playlistTexts
    val displayTitle = if (uiState.isLikedSongs) strings.likedSongs else uiState.title
    val haptics = LocalHapticFeedback.current

    val cleanDescription = remember(uiState.description) {
        uiState.description.sanitizePlaylistDescription()
    }
    val durationText = remember(uiState.originalTracks) {
        formatTotalDurationGerman(uiState.totalDurationMs)
    }
    val loadedCount = uiState.originalTracks.size
    val expectedTotal = maxOf(uiState.totalTrackCount, loadedCount)
    val metadataLine = remember(loadedCount, expectedTotal, durationText, uiState.isLoadingMoreTracks, texts) {
        buildString {
            if (uiState.isLoadingMoreTracks && expectedTotal > loadedCount) {
                append("$loadedCount/${texts.songCount(expectedTotal)}")
            } else {
                append(texts.songCount(loadedCount))
            }
            if (durationText.isNotEmpty()) {
                append(" • ")
                if (uiState.isLoadingMoreTracks) {
                    append(texts.approxDuration.fill("duration" to durationText))
                } else {
                    append(durationText)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        // Einklappbare Echtzeit-Suchleiste für Playlist & Lieblingssongs (inkl. Trefferanzahl & Clear-Button)
        AnimatedVisibility(visible = isSearchExpanded) {
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = {
                        Text(
                            text = if (uiState.isLikedSongs) {
                                texts.searchLikedPlaceholder
                            } else {
                                texts.searchPlaylistPlaceholder
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    onSearchQueryChange("")
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Clear,
                                    contentDescription = texts.clearSearch,
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.Transparent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
                if (searchQuery.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = texts.filteredOfTotal.fill("filtered" to filteredCount, "total" to uiState.tracks.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }

        // Bei der Suche weicht das Cover, damit die Treffer über der Tastatur zu sehen sind
        if (isSearchExpanded) return@Column

        if (uiState.isLikedSongs) {
            // Kompakter horizontaler Header für Lieblingssongs (mehr Platz für die Songliste)
            val compactCoverShape = RoundedCornerShape(20.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .graphicsLayer {
                        translationY = collapseFraction() * 10.dp.toPx()
                        alpha = (1f - 0.85f * collapseFraction()).coerceIn(0f, 1f)
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LikedSongsCoverArtwork(
                    shape = compactCoverShape,
                    iconSize = 36.dp,
                    modifier = Modifier
                        .size(72.dp)
                        .shadow(12.dp, compactCoverShape),
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.headlineMediumEmphasized,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (metadataLine.isNotEmpty()) {
                        Text(
                            text = metadataLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (uiState.isLoadingMoreTracks) {
                        Text(
                            text = texts.loadingMore,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            ExpressivePlayShuffleSplitButton(
                onPlayClick = onPlay,
                onShuffleClick = onShuffle,
                playLabel = texts.playAction,
            )

            Spacer(Modifier.height(4.dp))
        } else {
            // Zentriertes Hero-Cover (wie AlbumScreen) mit sanfter Collapse-Parallaxe
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .graphicsLayer {
                        val s = 1f - 0.16f * collapseFraction()
                        scaleX = s
                        scaleY = s
                        translationY = collapseFraction() * 18.dp.toPx()
                        alpha = (1f - 0.85f * collapseFraction()).coerceIn(0f, 1f)
                    },
                contentAlignment = Alignment.Center,
            ) {
                val coverShape = RoundedCornerShape(26.dp)
                Box(
                    modifier = Modifier
                        .size(208.dp)
                        .then(
                            if (onEditPlaylist != null) {
                                Modifier
                                    .clip(coverShape)
                                    .clickable { onEditPlaylist() }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    when {
                        uiState.localCoverPreviewUri != null -> {
                            AsyncImage(
                                model = uiState.localCoverPreviewUri,
                                contentDescription = displayTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .shadow(22.dp, coverShape)
                                    .clip(coverShape),
                            )
                        }

                        else -> {
                            ArtworkImage(
                                imageUrl = uiState.coverUrl,
                                contentDescription = displayTitle,
                                shape = coverShape,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .shadow(22.dp, coverShape),
                            )
                        }
                    }

                    if (onEditPlaylist != null) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                                .size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = texts.editCoverAndPlaylist,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(50),
            ) {
                Text(
                    text = "PLAYLIST",
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = displayTitle,
                style = MaterialTheme.typography.headlineMediumEmphasized,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
            )

            // Bereinigte Beschreibung komplett ausblenden, falls leer (niemals "null" und kein Leerraum)
            if (cleanDescription.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = cleanDescription,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(6.dp))

            val ownerAndMeta = buildString {
                if (!uiState.ownerName.isNullOrBlank()) {
                    append(texts.byOwner.fill("owner" to uiState.ownerName))
                    if (metadataLine.isNotEmpty()) append(" • ")
                }
                append(metadataLine)
            }
            if (ownerAndMeta.isNotEmpty()) {
                Text(
                    text = ownerAndMeta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (uiState.isLoadingMoreTracks) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = texts.loadingMore,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Spacer(Modifier.height(16.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                ExpressivePlayShuffleSplitButton(
                    onPlayClick = onPlay,
                    onShuffleClick = onShuffle,
                    playLabel = if (onLibraryToggleClick != null) texts.playAction else texts.playPlaylist,
                )

                if (onLibraryToggleClick != null) {
                    LibraryToggleButton(
                        isSaved = uiState.isInLibrary,
                        label = if (uiState.isInLibrary) texts.inLibrary else texts.addToLibrary,
                        addDescription = texts.addToLibrary,
                        removeDescription = texts.removeFromLibraryMenu,
                        onClick = onLibraryToggleClick,
                        enabled = !uiState.isLibraryToggleBusy,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
        }
    }
}
