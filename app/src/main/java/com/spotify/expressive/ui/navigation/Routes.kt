package com.spotify.expressive.ui.navigation

import kotlinx.serialization.Serializable

/** Typsichere Navigation-Compose-Routen für die gesamte Single-Activity-App. */
@Serializable
data object HomeRoute

@Serializable
data object SearchRoute

@Serializable
data object LibraryRoute

@Serializable
data class PlaylistDetailRoute(
    val playlistId: String,
    val initialName: String = "",
    val initialCoverUrl: String? = null,
) {
    val isLikedSongs: Boolean get() = playlistId == LIKED_SONGS_ID

    companion object {
        const val LIKED_SONGS_ID = "__liked_songs__"
    }
}

@Serializable
data class ProfileDetailRoute(
    val profileId: String,
    val profileType: String,
    val initialName: String = "",
    val initialSubtitle: String = "",
    val initialImageUrl: String? = null,
)

@Serializable
data class PodcastShowRoute(
    val showId: String,
    val initialName: String = "",
    val initialCoverUrl: String? = null,
)

@Serializable
data class AlbumDetailRoute(
    val albumId: String,
    val initialName: String = "",
    val initialArtist: String = "",
    val initialCoverUrl: String? = null,
)

@Serializable
data class ArtistDiscographyRoute(
    val artistId: String,
    val artistName: String = "",
    val artistImageUrl: String? = null,
)

@Serializable
data object SavedEpisodesRoute

/** Playlist aus eingefügtem Text oder einer Datei. */
@Serializable
data object PlaylistImportRoute

@Serializable
data object SettingsRoute

@Serializable
data class SettingsCategoryRoute(
    val categoryId: String,
)

@Serializable
data object DesignStudioRoute

@Serializable
data object StatsRoute

enum class TopLevelDestination(val route: Any) {
    HOME(HomeRoute),
    SEARCH(SearchRoute),
    LIBRARY(LibraryRoute),
    STATS(StatsRoute),
}
