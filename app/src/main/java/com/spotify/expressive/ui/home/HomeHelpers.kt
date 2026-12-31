package com.spotify.expressive.ui.home

import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.currentAppStrings

enum class DayPeriod {
    MORNING,
    MIDDAY,
    AFTERNOON,
    EVENING,
    NIGHT,
}

data class TimeOfDayGreetingInfo(
    val greeting: String,
    val subtitle: String,
    val period: DayPeriod,
)

/**
 * Tageszeitabhängige Begrüßung mit passendem Untertitel für den HomeScreen.
 */
fun computeTimeOfDayGreeting(
    hourOfDay: Int,
    strings: AppStrings = currentAppStrings,
): TimeOfDayGreetingInfo = when (hourOfDay.coerceIn(0, 23)) {
    in 5..10 -> TimeOfDayGreetingInfo(
        greeting = strings.greetingMorning,
        subtitle = strings.greetingMorningSub,
        period = DayPeriod.MORNING,
    )

    in 11..13 -> TimeOfDayGreetingInfo(
        greeting = strings.greetingMidday,
        subtitle = strings.greetingMiddaySub,
        period = DayPeriod.MIDDAY,
    )

    in 14..17 -> TimeOfDayGreetingInfo(
        greeting = strings.greetingAfternoon,
        subtitle = strings.greetingAfternoonSub,
        period = DayPeriod.AFTERNOON,
    )

    in 18..21 -> TimeOfDayGreetingInfo(
        greeting = strings.greetingEvening,
        subtitle = strings.greetingEveningSub,
        period = DayPeriod.EVENING,
    )

    else -> TimeOfDayGreetingInfo(
        greeting = strings.greetingNight,
        subtitle = strings.greetingNightSub,
        period = DayPeriod.NIGHT,
    )
}

sealed interface ContinueListeningItem {
    val sortTimestampMs: Long
    val stableKey: String

    data class PlaylistItem(
        val playlist: Playlist,
        override val sortTimestampMs: Long,
    ) : ContinueListeningItem {
        override val stableKey: String = "cont_pl_${playlist.id}"
    }

    data class EpisodeItem(
        val episode: PodcastEpisode,
        override val sortTimestampMs: Long,
    ) : ContinueListeningItem {
        override val stableKey: String = "cont_ep_${episode.uri.ifBlank { episode.id }}"
    }
}

/**
 * Kombiniert zuletzt gehörte Playlists und angefangene Podcast-Folgen zu einer gemeinsamen
 * "Weiterhören"-Reihe, sortiert nach Aktualität und gefiltert nach dem aktiven Home-Tab.
 */
fun buildContinueListeningItems(
    recentPlaylists: List<Playlist>,
    playlistTimestamps: Map<String, Long>,
    podcastEpisodes: List<PodcastEpisode>,
    selectedTab: HomeFilterTab,
): List<ContinueListeningItem> {
    val includeMusic = selectedTab == HomeFilterTab.ALL || selectedTab == HomeFilterTab.MUSIC
    val includePodcasts = selectedTab == HomeFilterTab.ALL || selectedTab == HomeFilterTab.PODCASTS

    val result = mutableListOf<ContinueListeningItem>()

    if (includeMusic) {
        val playedPlaylists = recentPlaylists
            .filter { (playlistTimestamps[it.id] ?: 0L) > 0L }
            .sortedByDescending { playlistTimestamps[it.id] ?: 0L }
            .take(4)

        val pickedPlaylists = if (playedPlaylists.isNotEmpty()) {
            playedPlaylists
        } else {
            recentPlaylists.take(2)
        }

        pickedPlaylists.forEachIndexed { idx, playlist ->
            val ts = playlistTimestamps[playlist.id] ?: (pickedPlaylists.size - idx).toLong()
            result.add(ContinueListeningItem.PlaylistItem(playlist = playlist, sortTimestampMs = ts))
        }
    }

    if (includePodcasts) {
        podcastEpisodes
            .distinctBy { it.uri.ifBlank { it.id } }
            .take(6)
            .forEachIndexed { idx, episode ->
                // Angefangene Folgen vor gespeicherten Folgen ohne Fortschritt einordnen
                val baseTs = if (episode.resumePositionMs > 0L) {
                    1_000_000L + episode.resumePositionMs
                } else {
                    (6 - idx).toLong()
                }
                result.add(ContinueListeningItem.EpisodeItem(episode = episode, sortTimestampMs = baseTs))
            }
    }

    return result.sortedByDescending { it.sortTimestampMs }
}
