package com.spotify.expressive.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.spotify.expressive.data.blocklist.blockCandidate
import com.spotify.expressive.data.blocklist.withArtists
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.albumId
import com.spotify.expressive.domain.model.songId
import com.spotify.expressive.ui.blocklist.LocalBlocklist
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.blocklistTexts
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.fill

/** Aktionen, die jedes Song-Menü der App gleich anbietet; bereitgestellt im MainScaffold. */
@Immutable
class SongMenuHandler(
    val onOpenArtist: (Track, SongMenuPage, List<PlayerArtistRef>) -> Unit,
    val onOpenAlbum: (Track) -> Unit,
    val onFindInPlaylists: ((Track) -> Unit)? = null,
    /** Sperrt den Song oder einen seiner Künstler bzw. hebt das wieder auf. */
    val onToggleBlocked: ((Track, List<PlayerArtistRef>) -> Unit)? = null,
) {
    /** Für Menüs in einem Sheet: schließt es zuerst, damit es die geöffnete Seite nicht verdeckt. */
    fun closingFirst(close: () -> Unit) = SongMenuHandler(
        onOpenArtist = { track, page, artists ->
            close()
            onOpenArtist(track, page, artists)
        },
        onOpenAlbum = { track ->
            close()
            onOpenAlbum(track)
        },
        onFindInPlaylists = onFindInPlaylists?.let { find ->
            { track ->
                close()
                find(track)
            }
        },
        onToggleBlocked = onToggleBlocked?.let { toggle ->
            { track, artists ->
                close()
                toggle(track, artists)
            }
        },
    )
}

val LocalSongMenuHandler = staticCompositionLocalOf<SongMenuHandler?> { null }

@Immutable
class SongMenuEntry(
    val text: String,
    val hint: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

/**
 * Gemeinsame Einträge aller Song-Menüs. Neue Aktionen für Songs gehören hierher, dann erscheinen sie überall.
 *
 * @param page Album- oder Künstlerseite, auf der das Menü erscheint.
 * @param knownArtists bereits bekannte Künstler mit ID; ohne sie werden sie erst beim Antippen geladen.
 */
@Composable
fun songMenuEntries(
    track: Track,
    page: SongMenuPage = SongMenuPage(),
    knownArtists: List<PlayerArtistRef> = emptyList(),
): List<SongMenuEntry> {
    val handler = LocalSongMenuHandler.current ?: return emptyList()
    val texts = LocalAppStrings.current.featureTexts
    val blockTexts = LocalAppStrings.current.blocklistTexts
    val blocklist = LocalBlocklist.current
    val blockedBy = remember(track, knownArtists, blocklist) {
        blocklist.entriesFor(track.withArtists(knownArtists).blockCandidate())
    }
    return remember(track, knownArtists, handler, page, texts, blockTexts, blockedBy) {
        buildList {
            if (page.offersArtist(track)) {
                add(
                    SongMenuEntry(
                        text = texts.goToArtist,
                        hint = track.artistLine.ifBlank { texts.goToArtistHint },
                        icon = Icons.Rounded.Person,
                        onClick = { handler.onOpenArtist(track, page, knownArtists) },
                    ),
                )
            }
            if (page.offersAlbum(track)) {
                add(
                    SongMenuEntry(
                        text = texts.goToAlbum,
                        // Ohne bekanntes Album steht im Namen mitunter etwas anderes, z. B. die Playlist
                        hint = track.albumName.takeIf { it.isNotBlank() && track.albumId != null } ?: texts.goToAlbumHint,
                        icon = Icons.Rounded.Album,
                        onClick = { handler.onOpenAlbum(track) },
                    ),
                )
            }
            if (handler.onFindInPlaylists != null && track.songId != null) {
                add(
                    SongMenuEntry(
                        text = texts.findInPlaylists,
                        hint = texts.findInPlaylistsHint,
                        icon = Icons.Rounded.LibraryMusic,
                        onClick = { handler.onFindInPlaylists(track) },
                    ),
                )
            }
            if (handler.onToggleBlocked != null && track.songId != null) {
                val isBlocked = blockedBy.isNotEmpty()
                add(
                    SongMenuEntry(
                        text = if (isBlocked) blockTexts.playAgain else blockTexts.block,
                        hint = if (isBlocked) {
                            blockTexts.blockedHint.fill("name" to blockedBy.joinToString { it.name })
                        } else {
                            blockTexts.blockHint
                        },
                        icon = if (isBlocked) Icons.Rounded.PlayCircle else Icons.Rounded.Block,
                        onClick = { handler.onToggleBlocked(track, knownArtists) },
                    ),
                )
            }
        }
    }
}

/** Die gemeinsamen Einträge als Zeilen eines [ExpressiveDropdownMenu]. */
@Composable
fun SongMenuItems(
    track: Track,
    onClose: () -> Unit,
    page: SongMenuPage = SongMenuPage(),
    knownArtists: List<PlayerArtistRef> = emptyList(),
) {
    val haptics = LocalHapticFeedback.current
    val hapticsEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    songMenuEntries(track, page, knownArtists).forEach { entry ->
        ExpressiveMenuItem(
            text = entry.text,
            icon = entry.icon,
            onClick = {
                if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClose()
                entry.onClick()
            },
        )
    }
}
