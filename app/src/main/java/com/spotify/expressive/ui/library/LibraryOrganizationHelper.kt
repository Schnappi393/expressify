package com.spotify.expressive.ui.library

import com.spotify.expressive.data.settings.LibraryFolder
import com.spotify.expressive.domain.model.Playlist
import java.util.Locale

data class OrganizedLibraryPlaylists(
    val visibleFolders: List<LibraryFolder>,
    val pinnedPlaylists: List<Playlist>,
    val regularPlaylists: List<Playlist>,
    val orderedPlaylists: List<Playlist>,
    val playlistFolderMap: Map<String, LibraryFolder>,
)

/**
 * Reine, unit-testbare Organisationslogik für Playlists in der Bibliothek:
 * - Filterung per Schnellsuche (Name, Ersteller, Beschreibung)
 * - Lokale Ordner (Hauptebene blendet eingeordnete Playlists aus, außer bei aktiver Suche)
 * - Angeheftete Playlists stehen stets zuerst (in der Reihenfolge des Anheftens)
 * - Stabile Sortierung gemäß ausgewählter [LibraryPlaylistSortOption]
 */
object LibraryOrganizationHelper {

    fun sortPlaylists(
        playlists: List<Playlist>,
        option: LibraryPlaylistSortOption,
        lastPlayedTimestamps: Map<String, Long>,
        playCounts: Map<String, Long> = emptyMap(),
    ): List<Playlist> {
        if (playlists.isEmpty()) return emptyList()
        val indexed = playlists.withIndex().toList()
        val sorted = when (option) {
            LibraryPlaylistSortOption.DEFAULT -> indexed
            LibraryPlaylistSortOption.RECENTLY_PLAYED -> indexed.sortedWith(
                compareByDescending<IndexedValue<Playlist>> { lastPlayedTimestamps[it.value.id] ?: 0L }
                    .thenBy { it.index },
            )

            LibraryPlaylistSortOption.MOST_PLAYED -> indexed.sortedWith(
                compareByDescending<IndexedValue<Playlist>> { playCounts[it.value.id] ?: 0L }
                    .thenByDescending { lastPlayedTimestamps[it.value.id] ?: 0L }
                    .thenBy { it.index },
            )

            LibraryPlaylistSortOption.NAME_ASC -> indexed.sortedWith(
                compareBy<IndexedValue<Playlist>> { nameSortKey(it.value.name) }
                    .thenBy { it.index },
            )

            LibraryPlaylistSortOption.NAME_DESC -> indexed.sortedWith(
                compareByDescending<IndexedValue<Playlist>> { nameSortKey(it.value.name) }
                    .thenBy { it.index },
            )

            LibraryPlaylistSortOption.TRACK_COUNT_DESC -> indexed.sortedWith(
                compareByDescending<IndexedValue<Playlist>> { it.value.trackCount }
                    .thenBy { nameSortKey(it.value.name) },
            )

            LibraryPlaylistSortOption.OWNER_ASC -> indexed.sortedWith(
                compareBy<IndexedValue<Playlist>> { nameSortKey(it.value.ownerName.orEmpty()) }
                    .thenBy { nameSortKey(it.value.name) },
            )
        }
        return sorted.map { it.value }
    }

    /** Alle Playlists eines Ordners so gereiht, wie der geöffnete Ordner sie zeigt. [sortedPlaylists] ist schon sortiert. */
    fun folderPlaylists(
        folder: LibraryFolder,
        sortedPlaylists: List<Playlist>,
        pinnedIds: List<String>,
    ): List<Playlist> {
        val memberIds = folder.playlistIds.toSet()
        val pinnedIndexMap = pinnedIds.withIndex().associate { it.value to it.index }
        val (pinned, regular) = sortedPlaylists.filter { it.id in memberIds }.partition { it.id in pinnedIndexMap }
        return pinned.sortedBy { pinnedIndexMap.getValue(it.id) } + regular
    }

    fun organizePlaylists(
        allPlaylists: List<Playlist>,
        sortOption: LibraryPlaylistSortOption,
        lastPlayedTimestamps: Map<String, Long>,
        pinnedIds: List<String>,
        folders: List<LibraryFolder>,
        activeFolderId: String?,
        query: String,
        playCounts: Map<String, Long> = emptyMap(),
    ): OrganizedLibraryPlaylists {
        val folderMap = HashMap<String, LibraryFolder>()
        folders.forEach { folder ->
            folder.playlistIds.forEach { pid ->
                folderMap[pid] = folder
            }
        }

        val normalizedQuery = query.trim().lowercase(Locale.ROOT)
        val isSearching = normalizedQuery.isNotEmpty()
        val activeFolder = activeFolderId?.let { id -> folders.firstOrNull { it.id == id } }

        val visibleFolders = if (activeFolder == null) {
            if (isSearching) {
                folders.filter { it.name.lowercase(Locale.ROOT).contains(normalizedQuery) }
            } else {
                folders
            }
        } else {
            emptyList()
        }

        val scopedPlaylists = when {
            activeFolder != null -> {
                val memberIds = activeFolder.playlistIds.toSet()
                allPlaylists.filter { it.id in memberIds }
            }

            isSearching -> allPlaylists

            else -> allPlaylists.filter { it.id !in folderMap }
        }

        val filteredPlaylists = if (isSearching) {
            scopedPlaylists.filter { playlist ->
                playlist.name.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                    playlist.ownerName.orEmpty().lowercase(Locale.ROOT).contains(normalizedQuery) ||
                    playlist.description.orEmpty().lowercase(Locale.ROOT).contains(normalizedQuery)
            }
        } else {
            scopedPlaylists
        }

        val pinnedIndexMap = pinnedIds.withIndex().associate { it.value to it.index }
        val (pinnedRaw, regularRaw) = filteredPlaylists.partition { it.id in pinnedIndexMap }

        val pinnedSorted = pinnedRaw.sortedBy { pinnedIndexMap[it.id] ?: Int.MAX_VALUE }
        val regularSorted = sortPlaylists(regularRaw, sortOption, lastPlayedTimestamps, playCounts)

        return OrganizedLibraryPlaylists(
            visibleFolders = visibleFolders,
            pinnedPlaylists = pinnedSorted,
            regularPlaylists = regularSorted,
            orderedPlaylists = pinnedSorted + regularSorted,
            playlistFolderMap = folderMap,
        )
    }
}
