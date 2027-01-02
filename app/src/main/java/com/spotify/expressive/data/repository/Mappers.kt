package com.spotify.expressive.data.repository

import androidx.core.text.HtmlCompat
import com.spotify.expressive.data.api.model.AlbumDto
import com.spotify.expressive.data.api.model.ArtistDto
import com.spotify.expressive.data.api.model.DeviceDto
import com.spotify.expressive.data.api.model.EpisodeDto
import com.spotify.expressive.data.api.model.EpisodeSimplifiedDto
import com.spotify.expressive.data.api.model.ImageDto
import com.spotify.expressive.data.api.model.PlaylistDto
import com.spotify.expressive.data.api.model.ShowDto
import com.spotify.expressive.data.api.model.ShowSimplifiedDto
import com.spotify.expressive.data.api.model.TrackDto
import com.spotify.expressive.data.api.model.UserProfileDto
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.model.ProfileType
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.UserProfile
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playlistActionTexts

/** Wählt das Bild, das [targetPx] am nächsten kommt (Spotify liefert 640/300/64 px). */
internal fun List<ImageDto>?.bestUrl(targetPx: Int = 640): String? {
    if (this.isNullOrEmpty()) return null
    return minByOrNull { image ->
        val size = image.width ?: image.height ?: targetPx
        kotlin.math.abs(size - targetPx)
    }?.url ?: first().url
}

internal fun TrackDto.toDomain(addedAt: String? = null): Track? {
    val trackId = id ?: uri?.substringAfterLast(':') ?: return null
    val trackUri = uri ?: "spotify:track:$trackId"
    val rawYear = (album?.releaseDate ?: releaseDate)?.take(4)
    val validYear = rawYear?.takeIf { it.length == 4 && it.all(Char::isDigit) }
    val namedArtists = artists.filter { it.name.isNotBlank() }
    return Track(
        id = trackId,
        uri = trackUri,
        name = name,
        artists = namedArtists.map { it.name }.ifEmpty {
            listOfNotNull(show?.name?.takeIf { it.isNotBlank() })
        },
        albumName = album?.name?.ifBlank { null } ?: show?.name.orEmpty(),
        albumUri = album?.uri ?: show?.uri,
        imageUrl = album?.images.bestUrl() ?: images.bestUrl() ?: show?.images.bestUrl(),
        durationMs = durationMs,
        explicit = explicit,
        addedAt = addedAt,
        popularity = popularity,
        releaseYear = validYear,
        artistIds = namedArtists.map { it.id ?: it.uri?.substringAfterLast(':').orEmpty() },
    )
}

/**
 * Ergänzt einen ohne Albumangaben gelieferten Song aus [found]: am liebsten aus dem Song selbst, sonst aus einer
 * gleichnamigen Fassung. Die steht oft auf einem anderen Album, deshalb kommt [Track.albumUri] nur vom Song selbst.
 */
internal fun Track.completedFrom(found: List<Track>): Track {
    val same = found.firstOrNull { it.id == id }
    val match = same ?: found.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return this
    return copy(
        albumName = match.albumName.ifBlank { albumName },
        albumUri = same?.albumUri,
        imageUrl = match.imageUrl ?: imageUrl,
        durationMs = if (durationMs > 0L) durationMs else match.durationMs,
        explicit = explicit || match.explicit,
    )
}

internal fun ArtistDto.toFollowedProfile(): FollowedProfile? {
    val artistId = id ?: uri?.substringAfterLast(':') ?: return null
    if (name.isBlank()) return null
    return FollowedProfile(
        id = artistId,
        uri = uri ?: "spotify:artist:$artistId",
        name = name,
        subtitle = genres.take(2).joinToString(" • ").ifBlank { currentAppStrings.playlistActionTexts.artist },
        imageUrl = images.bestUrl(300),
        type = ProfileType.ARTIST,
        followersCount = followers?.total,
        genres = genres,
        popularity = popularity,
    )
}

internal fun AlbumDto.toDomain(): Album? {
    val albumUri = uri ?: return null
    val resolvedType = (albumGroup ?: albumType ?: "album").lowercase()
    return Album(
        id = id ?: albumUri.substringAfterLast(':'),
        uri = albumUri,
        name = name,
        artists = artists.map { it.name },
        imageUrl = images.bestUrl(),
        releaseYear = releaseDate?.take(4),
        totalTracks = totalTracks,
        albumType = resolvedType,
        releaseDate = releaseDate,
    )
}

private val HTML_TAG_REGEX = Regex("<[^>]*>")
private val NUMERIC_HEX_ENTITY_REGEX = Regex("&#x([0-9a-fA-F]+);")
private val NUMERIC_DEC_ENTITY_REGEX = Regex("&#(\\d+);")

private fun decodeHtmlFallback(raw: String): String {
    var text = raw.replace(HTML_TAG_REGEX, "")
    text = text
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&#x27;", "'", ignoreCase = true)
    text = NUMERIC_HEX_ENTITY_REGEX.replace(text) { m ->
        m.groupValues[1].toIntOrNull(16)?.let { code -> runCatching { String(Character.toChars(code)) }.getOrNull() } ?: m.value
    }
    text = NUMERIC_DEC_ENTITY_REGEX.replace(text) { m ->
        m.groupValues[1].toIntOrNull()?.let { code -> runCatching { String(Character.toChars(code)) }.getOrNull() } ?: m.value
    }
    return text
}

/**
 * Bereinigt Playlist-Beschreibungen zuverlässig:
 * - Entfernt Whitespace und wörtliche `"null"`-Strings (case-insensitiv)
 * - Dekodiert HTML-Entities (z. B. `&amp;`, `&#x27;`, `&quot;`) und entfernt HTML-Tags
 * - Enthält einen reinen Kotlin-Fallback für JVM-Unit-Tests ohne Android-Framework
 * - Liefert immer einen leeren String `""`, wenn keine echte Beschreibung vorhanden ist.
 */
fun String?.sanitizePlaylistDescription(): String {
    val trimmed = this?.trim() ?: return ""
    if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return ""
    val decoded = runCatching {
        HtmlCompat.fromHtml(trimmed, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
    }.getOrElse {
        decodeHtmlFallback(trimmed)
    }.trim()
    return decoded.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) } ?: ""
}

internal fun PlaylistDto.toDomain(): Playlist = Playlist(
    id = id,
    uri = uri.ifBlank { "spotify:playlist:$id" },
    name = name,
    description = description.sanitizePlaylistDescription().ifEmpty { null },
    imageUrl = images.bestUrl(),
    ownerName = owner?.displayName,
    trackCount = trackTotal,
    ownerId = owner?.id,
    collaborative = collaborative,
    isPublic = isPublic,
    snapshotId = snapshotId,
)

internal fun UserProfileDto.toDomain(): UserProfile = UserProfile(
    id = id,
    displayName = displayName?.takeIf { it.isNotBlank() } ?: id,
    imageUrl = images.bestUrl(300),
    product = product,
    country = country,
)

internal fun DeviceDto.toDomain(): PlaybackDevice? {
    val deviceId = id ?: return null
    return PlaybackDevice(
        id = deviceId,
        name = name,
        type = type,
        isActive = isActive,
        volumePercent = volumePercent,
        isRestricted = isRestricted,
        supportsVolume = supportsVolume,
        isPrivateSession = isPrivateSession,
    )
}

internal fun ShowSimplifiedDto.toDomain(isFollowed: Boolean = false): PodcastShow {
    val showId = id ?: uri?.substringAfterLast(':').orEmpty()
    return PodcastShow(
        id = showId,
        uri = uri ?: "spotify:show:$showId",
        name = name,
        publisher = publisher.orEmpty(),
        description = description
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { HtmlCompat.fromHtml(it, HtmlCompat.FROM_HTML_MODE_COMPACT).toString() }.getOrDefault(it) },
        htmlDescription = htmlDescription ?: description,
        imageUrl = images.bestUrl(),
        totalEpisodes = totalEpisodes ?: 0,
        mediaType = mediaType,
        isFollowed = isFollowed,
    )
}

internal fun ShowDto.toDomain(isFollowed: Boolean = false): PodcastShow {
    val showId = id ?: uri?.substringAfterLast(':').orEmpty()
    return PodcastShow(
        id = showId,
        uri = uri ?: "spotify:show:$showId",
        name = name,
        publisher = publisher.orEmpty(),
        description = description
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { HtmlCompat.fromHtml(it, HtmlCompat.FROM_HTML_MODE_COMPACT).toString() }.getOrDefault(it) },
        htmlDescription = htmlDescription ?: description,
        imageUrl = images.bestUrl(),
        totalEpisodes = totalEpisodes,
        mediaType = mediaType,
        isFollowed = isFollowed,
    )
}

internal fun EpisodeSimplifiedDto.toDomain(
    showId: String? = null,
    showName: String? = null,
    isSaved: Boolean = false,
): PodcastEpisode {
    val epId = id ?: uri?.substringAfterLast(':').orEmpty()
    return PodcastEpisode(
        id = epId,
        uri = uri ?: "spotify:episode:$epId",
        name = name,
        description = description
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { HtmlCompat.fromHtml(it, HtmlCompat.FROM_HTML_MODE_COMPACT).toString() }.getOrDefault(it) },
        htmlDescription = htmlDescription ?: description,
        durationMs = durationMs ?: 0L,
        releaseDate = releaseDate,
        imageUrl = images.bestUrl(),
        explicit = explicit,
        fullyPlayed = resumePoint?.fullyPlayed == true,
        resumePositionMs = resumePoint?.resumePositionMs ?: 0L,
        showId = showId,
        showName = showName,
        isSaved = isSaved,
    )
}

internal fun EpisodeDto.toDomain(isSaved: Boolean = false): PodcastEpisode {
    val epId = id ?: uri?.substringAfterLast(':').orEmpty()
    return PodcastEpisode(
        id = epId,
        uri = uri ?: "spotify:episode:$epId",
        name = name,
        description = description
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { HtmlCompat.fromHtml(it, HtmlCompat.FROM_HTML_MODE_COMPACT).toString() }.getOrDefault(it) },
        htmlDescription = htmlDescription ?: description,
        durationMs = durationMs ?: 0L,
        releaseDate = releaseDate,
        imageUrl = images.bestUrl() ?: show?.images.bestUrl(),
        explicit = explicit,
        fullyPlayed = resumePoint?.fullyPlayed == true,
        resumePositionMs = resumePoint?.resumePositionMs ?: 0L,
        showId = show?.id,
        showName = show?.name,
        isSaved = isSaved,
    )
}
