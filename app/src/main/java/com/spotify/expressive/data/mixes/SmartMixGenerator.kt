package com.spotify.expressive.data.mixes

import androidx.compose.runtime.Immutable
import com.spotify.expressive.domain.model.Track
import java.util.Locale

enum class SmartMixType {
    FORGOTTEN_FAVORITES,
    DECADE_MIX,
    ARTIST_MIX,
}

@Immutable
data class SmartMix(
    val id: String,
    val type: SmartMixType,
    val tracks: List<Track>,
    val coverUrls: List<String>,
    val accentColorHex: Long,
    /** Nur bei [SmartMixType.DECADE_MIX]. Titel und Beschreibung entstehen erst bei der Anzeige in der App-Sprache. */
    val decade: Int? = null,
    /** Nur bei [SmartMixType.ARTIST_MIX]. */
    val artistName: String? = null,
)

/**
 * Erzeugt lokale, sofort spielbare Smart Mixes ausschließlich aus der eigenen Bibliothek
 * (Lieblingssongs, Top-Tracks und kürzlich gehört) – ohne veraltete Spotify-Endpunkte.
 */
object SmartMixGenerator {

    private const val MIN_TRACKS_PER_MIX = 3

    fun generateMixes(
        likedTracks: List<Track>,
        topTracks: List<Track>,
        recentTracks: List<Track>,
        maxTracksPerMix: Int = 30,
    ): List<SmartMix> {
        val mixes = mutableListOf<SmartMix>()
        val recentUris = recentTracks.map { it.uri }.toSet()
        val recentIds = recentTracks.map { it.id }.toSet()
        val topTenIds = topTracks.take(10).map { it.id }.toSet()

        // 1. Vergessene Lieblinge: gelikte Songs, die länger nicht gehört wurden
        val forgotten = likedTracks
            .filter { it.uri !in recentUris && it.id !in recentIds && it.id !in topTenIds }
            .distinctBy { it.uri.ifBlank { it.id } }
            .sortedWith(
                compareBy<Track> { it.addedAt.isNullOrBlank() }
                    .thenBy { it.addedAt.orEmpty() },
            )
            .take(maxTracksPerMix)

        if (forgotten.size >= MIN_TRACKS_PER_MIX) {
            mixes.add(
                SmartMix(
                    id = "smart_mix_forgotten",
                    type = SmartMixType.FORGOTTEN_FAVORITES,
                    tracks = forgotten,
                    coverUrls = forgotten.mapNotNull { it.imageUrl }.distinct().take(4),
                    accentColorHex = 0xFF7C4DFF,
                ),
            )
        }

        // Kombiniertes eindeutiges Track-Pool für Jahrzehnte- und Künstler-Mixes
        val combinedPool = (likedTracks + topTracks + recentTracks)
            .filter { it.name.isNotBlank() && it.uri.startsWith("spotify:track:") }
            .distinctBy { it.uri }

        // 2. Jahrzehnte-Mixes (maximal 2 stärkste Dekaden)
        val byDecade = combinedPool
            .mapNotNull { track ->
                val year = track.releaseYear?.toIntOrNull()
                    ?.takeIf { it in 1950..2035 }
                    ?: return@mapNotNull null
                val decade = (year / 10) * 10
                decade to track
            }
            .groupBy(keySelector = { it.first }, valueTransform = { it.second })
            .filterValues { it.size >= MIN_TRACKS_PER_MIX }
            .entries
            .sortedByDescending { it.value.size }
            .take(2)

        val decadeColors = listOf(0xFFFF6E40, 0xFF00B8D4)
        byDecade.forEachIndexed { idx, (decade, decadeTracks) ->
            val selected = decadeTracks.take(maxTracksPerMix)
            mixes.add(
                SmartMix(
                    id = "smart_mix_decade_$decade",
                    type = SmartMixType.DECADE_MIX,
                    decade = decade,
                    tracks = selected,
                    coverUrls = selected.mapNotNull { it.imageUrl }.distinct().take(4),
                    accentColorHex = decadeColors.getOrElse(idx) { 0xFF26A69A },
                ),
            )
        }

        // 3. Künstler-Mixes (gewichtet nach Top-Tracks 2× + Lieblingssongs 1×)
        val artistScores = mutableMapOf<String, Int>()
        val artistDisplayNames = mutableMapOf<String, String>()
        topTracks.forEach { track ->
            track.artists.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
                val key = raw.lowercase(Locale.ROOT)
                artistScores[key] = (artistScores[key] ?: 0) + 2
                artistDisplayNames.putIfAbsent(key, raw)
            }
        }
        likedTracks.forEach { track ->
            track.artists.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
                val key = raw.lowercase(Locale.ROOT)
                artistScores[key] = (artistScores[key] ?: 0) + 1
                artistDisplayNames.putIfAbsent(key, raw)
            }
        }

        val topArtistMixes = artistScores.entries
            .sortedByDescending { it.value }
            .mapNotNull { (key, _) ->
                val artistTracks = combinedPool.filter { track ->
                    track.artists.any { it.trim().equals(key, ignoreCase = true) }
                }
                if (artistTracks.size >= MIN_TRACKS_PER_MIX) {
                    (artistDisplayNames[key] ?: key) to artistTracks.take(maxTracksPerMix)
                } else {
                    null
                }
            }
            .take(2)

        val artistColors = listOf(0xFF1ED760, 0xFFFF4081)
        topArtistMixes.forEachIndexed { idx, (artistName, artistTracks) ->
            mixes.add(
                SmartMix(
                    id = "smart_mix_artist_${artistName.lowercase(Locale.ROOT).replace(' ', '_')}",
                    type = SmartMixType.ARTIST_MIX,
                    artistName = artistName,
                    tracks = artistTracks,
                    coverUrls = artistTracks.mapNotNull { it.imageUrl }.distinct().take(4),
                    accentColorHex = artistColors.getOrElse(idx) { 0xFF1ED760 },
                ),
            )
        }

        return mixes
    }
}
