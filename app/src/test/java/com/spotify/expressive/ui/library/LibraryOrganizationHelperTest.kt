package com.spotify.expressive.ui.library

import com.spotify.expressive.data.settings.LibraryFolder
import com.spotify.expressive.domain.model.Playlist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryOrganizationHelperTest {

    private fun pl(id: String, name: String, tracks: Int = 10, owner: String = "User") = Playlist(
        id = id,
        uri = "spotify:playlist:$id",
        name = name,
        description = "",
        imageUrl = null,
        ownerId = "u1",
        ownerName = owner,
        trackCount = tracks,
    )

    @Test
    fun pinnedPlaylistsAppearFirstInPinOrder() {
        val all = listOf(pl("1", "Zebra"), pl("2", "Alpha"), pl("3", "Middle"))
        val org = LibraryOrganizationHelper.organizePlaylists(
            allPlaylists = all,
            sortOption = LibraryPlaylistSortOption.NAME_ASC,
            lastPlayedTimestamps = emptyMap(),
            pinnedIds = listOf("3", "1"),
            folders = emptyList(),
            activeFolderId = null,
            query = "",
        )
        assertEquals(listOf("3", "1"), org.pinnedPlaylists.map { it.id })
        assertEquals(listOf("2"), org.regularPlaylists.map { it.id })
        assertEquals(listOf("3", "1", "2"), org.orderedPlaylists.map { it.id })
    }

    @Test
    fun foldersHideAssignedPlaylistsOnRootButSearchFindsThem() {
        val all = listOf(pl("1", "Gym Pump"), pl("2", "Chill"), pl("3", "Run Hits"))
        val folders = listOf(LibraryFolder(id = "f1", name = "Sport", playlistIds = listOf("1", "3")))

        val root = LibraryOrganizationHelper.organizePlaylists(
            allPlaylists = all,
            sortOption = LibraryPlaylistSortOption.DEFAULT,
            lastPlayedTimestamps = emptyMap(),
            pinnedIds = emptyList(),
            folders = folders,
            activeFolderId = null,
            query = "",
        )
        assertEquals(listOf("f1"), root.visibleFolders.map { it.id })
        assertEquals(listOf("2"), root.regularPlaylists.map { it.id })

        val insideFolder = LibraryOrganizationHelper.organizePlaylists(
            allPlaylists = all,
            sortOption = LibraryPlaylistSortOption.NAME_ASC,
            lastPlayedTimestamps = emptyMap(),
            pinnedIds = emptyList(),
            folders = folders,
            activeFolderId = "f1",
            query = "",
        )
        assertTrue(insideFolder.visibleFolders.isEmpty())
        assertEquals(listOf("1", "3"), insideFolder.orderedPlaylists.map { it.id })

        val search = LibraryOrganizationHelper.organizePlaylists(
            allPlaylists = all,
            sortOption = LibraryPlaylistSortOption.DEFAULT,
            lastPlayedTimestamps = emptyMap(),
            pinnedIds = emptyList(),
            folders = folders,
            activeFolderId = null,
            query = "gym",
        )
        assertEquals(listOf("1"), search.orderedPlaylists.map { it.id })
        assertEquals("f1", search.playlistFolderMap["1"]?.id)
    }

    @Test
    fun mostPlayedSortsByPlayCountThenLastPlayedThenIndexKeepingPinnedFirst() {
        val all = listOf(
            pl("p1", "Never Played A"),
            pl("p2", "Played Twice Older"),
            pl("p3", "Played Five Times"),
            pl("p4", "Played Twice Newer"),
            pl("p5", "Pinned Never Played"),
            pl("p6", "Never Played B"),
        )
        val org = LibraryOrganizationHelper.organizePlaylists(
            allPlaylists = all,
            sortOption = LibraryPlaylistSortOption.MOST_PLAYED,
            lastPlayedTimestamps = mapOf(
                "p2" to 1_000L,
                "p4" to 5_000L,
                "p3" to 2_000L,
            ),
            playCounts = mapOf(
                "p2" to 2L,
                "p4" to 2L,
                "p3" to 5L,
            ),
            pinnedIds = listOf("p5"),
            folders = emptyList(),
            activeFolderId = null,
            query = "",
        )

        assertEquals(listOf("p5"), org.pinnedPlaylists.map { it.id })
        assertEquals(listOf("p3", "p4", "p2", "p1", "p6"), org.regularPlaylists.map { it.id })
        assertEquals(listOf("p5", "p3", "p4", "p2", "p1", "p6"), org.orderedPlaylists.map { it.id })
    }

    @Test
    fun wholeFolderPlaysInTheOrderTheOpenFolderShows() {
        val all = listOf(pl("p1", "D"), pl("p2", "C"), pl("p3", "B"), pl("p4", "A"), pl("p5", "E"))
        val folder = LibraryFolder(id = "f", name = "Sport", playlistIds = listOf("p1", "p5", "p3", "p4", "weg"))
        LibraryPlaylistSortOption.entries.forEach { option ->
            val shown = LibraryOrganizationHelper.organizePlaylists(
                allPlaylists = all,
                sortOption = option,
                lastPlayedTimestamps = emptyMap(),
                pinnedIds = listOf("p5", "p2", "p3"),
                folders = listOf(folder),
                activeFolderId = "f",
                query = "",
            ).orderedPlaylists
            val played = LibraryOrganizationHelper.folderPlaylists(
                folder = folder,
                sortedPlaylists = LibraryOrganizationHelper.sortPlaylists(all, option, emptyMap()),
                pinnedIds = listOf("p5", "p2", "p3"),
            )
            assertEquals(option.name, shown, played)
            assertEquals(listOf("p5", "p3"), played.take(2).map { it.id })
        }
    }
}
