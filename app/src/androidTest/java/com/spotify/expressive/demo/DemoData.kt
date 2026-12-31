package com.spotify.expressive.demo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.ProfileType
import com.spotify.expressive.domain.model.RecentPlayEntry
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.UserProfile
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Frei erfundene Beispieldaten inklusive schwieriger Fälle (sehr lange Namen, Emojis, fehlende Cover, andere Schriften). */
class DemoData(context: Context) {

    private val coverDir = File(context.cacheDir, "demo_covers").apply { mkdirs() }

    private val covers: List<String> = COVER_COLORS.mapIndexed { index, (top, bottom) ->
        val file = File(coverDir, "cover_$index.png")
        if (!file.exists()) {
            val bitmap = Bitmap.createBitmap(COVER_SIZE, COVER_SIZE, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val size = COVER_SIZE.toFloat()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, size, size, Color.parseColor(top), Color.parseColor(bottom), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, size, size, paint)
            paint.shader = null
            paint.color = Color.argb(70, 255, 255, 255)
            canvas.drawCircle(size * (0.25f + 0.07f * index), size * 0.62f, size * 0.24f, paint)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        "file://${file.absolutePath}"
    }

    private fun cover(index: Int): String? = if (index % 13 == 12) null else covers[index % covers.size]

    val user = UserProfile(id = USER_ID, displayName = "Demo Nutzer", imageUrl = covers[2], product = "premium", country = "DE")

    val artists: List<FollowedProfile> = ARTIST_NAMES.mapIndexed { i, name ->
        FollowedProfile(
            id = "artist$i",
            uri = "spotify:artist:artist$i",
            name = name,
            subtitle = "Künstler",
            imageUrl = cover(i + 3),
            type = ProfileType.ARTIST,
            followersCount = 1_234_567 / (i + 1),
            genres = listOf(GENRES[i % GENRES.size], GENRES[(i + 2) % GENRES.size]),
            popularity = 90 - i * 4,
        )
    }

    val tracks: List<Track> = List(TRACK_COUNT) { i ->
        val artistIndex = i % artists.size
        Track(
            id = "track$i",
            uri = "spotify:track:track$i",
            name = if (i < TRACK_NAMES.size) TRACK_NAMES[i] else "${TRACK_NAMES[i % TRACK_NAMES.size]} ${i / TRACK_NAMES.size + 1}",
            artists = if (i % 5 == 1) {
                listOf(artists[artistIndex].name, artists[(artistIndex + 1) % artists.size].name)
            } else {
                listOf(artists[artistIndex].name)
            },
            albumName = ALBUM_NAMES[i % ALBUM_NAMES.size],
            albumUri = "spotify:album:album${i % ALBUM_NAMES.size}",
            imageUrl = cover(i),
            durationMs = 95_000L + (i * 17_377L) % 260_000L,
            explicit = i % 4 == 0,
            addedAt = Instant.now().minus(i * 3L, ChronoUnit.DAYS).toString(),
            popularity = 95 - i % 60,
            releaseYear = (2026 - i % 30).toString(),
        )
    }

    val albums: List<Album> = ALBUM_NAMES.mapIndexed { i, name ->
        Album(
            id = "album$i",
            uri = "spotify:album:album$i",
            name = name,
            artists = listOf(artists[i % artists.size].name),
            imageUrl = cover(i),
            releaseYear = (2026 - i).toString(),
            totalTracks = if (i % 3 == 1) 1 else 12,
            albumType = if (i % 3 == 1) "single" else "album",
            releaseDate = "${2026 - i}-0${i % 9 + 1}-15",
        )
    }

    val playlists: List<Playlist> = PLAYLIST_NAMES.mapIndexed { i, name ->
        val own = i % 3 != 2
        Playlist(
            id = "playlist$i",
            uri = "spotify:playlist:playlist$i",
            name = name,
            description = if (i % 2 == 0) "Beispielbeschreibung mit etwas mehr Text, damit man den Umbruch sieht." else "",
            imageUrl = cover(i + 5),
            ownerName = if (own) user.displayName else "Spotify",
            trackCount = tracksOf("playlist$i").size,
            ownerId = if (own) USER_ID else "spotify",
            isPublic = i % 2 == 0,
            snapshotId = "snapshot$i",
        )
    }

    val shows: List<PodcastShow> = SHOW_NAMES.mapIndexed { i, name ->
        PodcastShow(
            id = "show$i",
            uri = "spotify:show:show$i",
            name = name,
            publisher = "Beispiel Studio ${i + 1}",
            description = "Ein erfundener Podcast über Musik, Technik und den Alltag dazwischen.",
            htmlDescription = null,
            imageUrl = cover(i + 7),
            totalEpisodes = EPISODES_PER_SHOW,
            mediaType = "audio",
            isFollowed = i < 3,
        )
    }

    val episodes: List<PodcastEpisode> = shows.flatMapIndexed { s, show ->
        List(EPISODES_PER_SHOW) { e ->
            val duration = 1_500_000L + e * 600_000L
            PodcastEpisode(
                id = "episode${s}_$e",
                uri = "spotify:episode:episode${s}_$e",
                name = if (e == 1) "Folge ${e + 1}: Ein ausgesprochen langer Folgentitel, der garantiert in keine einzelne Zeile passt" else "Folge ${e + 1}: Beispielthema",
                description = "(00:00) Begrüßung (03:20) Hauptteil (18:45) Fragen aus der Community. Mehr unter https://example.com",
                htmlDescription = null,
                durationMs = duration,
                releaseDate = Instant.now().minus(e * 7L + s, ChronoUnit.DAYS).toString().take(10),
                imageUrl = show.imageUrl,
                fullyPlayed = e == 3,
                resumePositionMs = if (e == 0) duration / 3 else 0L,
                showId = show.id,
                showName = show.name,
                isSaved = e == 2,
            )
        }
    }

    /** Gerät, das die simulierte Spotify-Schnittstelle gerade als aktiv meldet. */
    @Volatile
    var reportedDeviceId = "phone"

    val devices = listOf(
        PlaybackDevice(id = "phone", name = "Dieses Handy", type = "Smartphone", isActive = true, volumePercent = 60),
        PlaybackDevice(id = "speaker", name = "Wohnzimmer Lautsprecher mit sehr langem Namen", type = "Speaker", isActive = false, volumePercent = 35),
        PlaybackDevice(id = "tv", name = "Fernseher", type = "TV", isActive = false, volumePercent = null, supportsVolume = false),
        PlaybackDevice(id = "console", name = "Spielkonsole", type = "GameConsole", isActive = false, volumePercent = null, isRestricted = true),
    )

    val recentPlays: List<RecentPlayEntry> = tracks.take(40).mapIndexed { i, track ->
        RecentPlayEntry(track = track, playedAtIso = Instant.now().minus(i * 97L + 4L, ChronoUnit.MINUTES).toString())
    }

    fun tracksOf(playlistId: String): List<Track> {
        val index = playlistId.removePrefix("playlist").toIntOrNull() ?: return emptyList()
        return when (index) {
            EMPTY_PLAYLIST_INDEX -> emptyList()
            0 -> tracks + tracks.take(3) // enthält drei Duplikate
            else -> tracks.drop(index * 7).take(25 + index)
        }
    }

    companion object {
        const val USER_ID = "demo-user"
        private const val COVER_SIZE = 480
        private const val TRACK_COUNT = 160
        private const val EPISODES_PER_SHOW = 6
        private const val EMPTY_PLAYLIST_INDEX = 4

        private val COVER_COLORS = listOf(
            "#FF5F6D" to "#4A00E0", "#0F2027" to "#2C7744", "#FDC830" to "#F37335", "#FFFFFF" to "#B9C6D2",
            "#1A1A1A" to "#434343", "#00C9FF" to "#92FE9D", "#EB3349" to "#F45C43", "#654EA3" to "#EAAFC8",
        )
        private val ARTIST_NAMES = listOf(
            "Nordlicht Kollektiv", "Mira Sol", "The Paper Lanterns", "DJ Föhnwelle", "Ällä & die Überflieger",
            "東京ノイズ", "Los Relojes Rotos", "Kilometer 48", "Orchester der außergewöhnlich langen Künstlernamen e. V.", "K",
        )
        private val GENRES = listOf("indie pop", "deutschrap", "synthwave", "j-rock", "neoklassik", "latin", "techno")
        private val TRACK_NAMES = listOf(
            "Mitternacht am Kanal", "Paper Boats", "Ein wirklich sehr langer Songtitel, der über den Rand hinausläuft (Extended Club Version) [Remastered]",
            "夜明けの電車", "Glühwürmchen", "Sólo una vez más", "404", "Kopfsteinpflaster – Live in Köln", "A", "Sommer 🌞 ohne Ende", "Fernweh", "Static Bloom",
        )
        private val ALBUM_NAMES = listOf(
            "Zwischen den Gleisen", "Paper Boats", "Donaudampfschifffahrtsgesellschaftslieder Vol. 2", "夜の地図", "Rückenwind",
            "Static Bloom (Deluxe Anniversary Edition mit Bonusmaterial)", "K", "Kaltfront", "Sólo", "Archiv 1998–2004",
        )
        private val PLAYLIST_NAMES = listOf(
            "Mein großer Mix", "Roadtrip 🚗", "Fokus & Ruhe", "Sport", "Leere Playlist", "Songs, die ich seit Jahren sortieren wollte und nie dazu gekommen bin",
            "Küchenparty", "Regen", "90er", "Neu entdeckt", "ü30", "Zug nach Süden",
        )
        private val SHOW_NAMES = listOf("Tonspur", "Der sehr ausführliche Technik-Podcast für lange Autofahrten", "Kurz & Klar", "Studio Nord")
    }
}
