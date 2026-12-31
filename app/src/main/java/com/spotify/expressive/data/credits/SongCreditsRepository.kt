package com.spotify.expressive.data.credits

import android.util.LruCache
import androidx.compose.runtime.Immutable
import com.spotify.expressive.data.SpotifyConfig
import com.spotify.expressive.data.api.SpotifyApiService
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.releaseDateText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale

// ---------------------------------------------------------------------------------------------
// MusicBrainz & Wikipedia DTOs (R8-geschützt über com.spotify.expressive.data.credits.**)
// ---------------------------------------------------------------------------------------------

@Immutable
@Serializable
data class MusicBrainzSearchResponse(
    @SerialName("recordings") val recordings: List<MusicBrainzRecordingSummary> = emptyList(),
)

@Immutable
@Serializable
data class MusicBrainzRecordingSummary(
    @SerialName("id") val id: String = "",
    @SerialName("title") val title: String? = null,
    @SerialName("score") val score: Int? = null,
)

@Immutable
@Serializable
data class MusicBrainzRecordingDetail(
    @SerialName("id") val id: String = "",
    @SerialName("title") val title: String? = null,
    @SerialName("relations") val relations: List<MusicBrainzRelation> = emptyList(),
)

@Immutable
@Serializable
data class MusicBrainzRelation(
    @SerialName("type") val type: String? = null,
    @SerialName("artist") val artist: MusicBrainzArtistRef? = null,
    @SerialName("work") val work: MusicBrainzWorkRef? = null,
    @SerialName("attributes") val attributes: List<String> = emptyList(),
)

@Immutable
@Serializable
data class MusicBrainzArtistRef(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String? = null,
)

@Immutable
@Serializable
data class MusicBrainzWorkRef(
    @SerialName("id") val id: String? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("relations") val relations: List<MusicBrainzRelation> = emptyList(),
)

@Immutable
@Serializable
data class WikipediaSummaryDto(
    @SerialName("title") val title: String? = null,
    @SerialName("description") val description: String? = null,
    @SerialName("extract") val extract: String? = null,
    @SerialName("type") val type: String? = null,
    @SerialName("content_urls") val contentUrls: WikipediaContentUrlsDto? = null,
)

@Immutable
@Serializable
data class WikipediaContentUrlsDto(
    @SerialName("desktop") val desktop: WikipediaUrlDto? = null,
    @SerialName("mobile") val mobile: WikipediaUrlDto? = null,
)

@Immutable
@Serializable
data class WikipediaUrlDto(
    @SerialName("page") val page: String? = null,
)

// ---------------------------------------------------------------------------------------------
// Domain-Modell für SongCreditsBottomSheet
// ---------------------------------------------------------------------------------------------

@Immutable
data class SongCreditsInfo(
    val trackId: String,
    val title: String,
    val artists: List<String>,
    val albumName: String,
    val coverUrl: String?,
    // Spotify Release-Daten
    val label: String? = null,
    val releaseDate: String? = null,
    val copyrights: List<String> = emptyList(),
    val popularity: Int? = null,
    val isrc: String? = null,
    val spotifyLoaded: Boolean = false,
    // MusicBrainz Credits
    val performers: List<String> = emptyList(),
    val producers: List<String> = emptyList(),
    val songwriters: List<String> = emptyList(),
    val engineering: List<String> = emptyList(),
    val musicians: List<String> = emptyList(),
    val musicBrainzLoaded: Boolean = false,
    // Wikipedia Hintergrund-Infos
    val wikiTitle: String? = null,
    val wikiExtract: String? = null,
    val wikiUrl: String? = null,
    val wikiLanguage: String? = null,
    val wikiSubjectLabel: String? = null,
    val wikipediaLoaded: Boolean = false,
) {
    val isFullyLoaded: Boolean get() = spotifyLoaded && musicBrainzLoaded && wikipediaLoaded
    val hasAnyCredits: Boolean
        get() = performers.isNotEmpty() || producers.isNotEmpty() || songwriters.isNotEmpty() ||
            engineering.isNotEmpty() || musicians.isNotEmpty()
    val hasReleaseDetails: Boolean
        get() = !label.isNullOrBlank() || !releaseDate.isNullOrBlank() ||
            copyrights.isNotEmpty() || !isrc.isNullOrBlank() || popularity != null
}

private data class MusicBrainzCreditsBundle(
    val producers: List<String> = emptyList(),
    val songwriters: List<String> = emptyList(),
    val engineering: List<String> = emptyList(),
    val musicians: List<String> = emptyList(),
)

private data class WikipediaBackgroundBundle(
    val title: String? = null,
    val extract: String? = null,
    val url: String? = null,
    val language: String? = null,
    val subjectLabel: String? = null,
)

/**
 * Aggregiert kostenlose, schlüsselfreie Song-Credits & Hintergrund-Infos aus:
 * 1. Spotify Web API (`GET v1/tracks/{id}` & `GET v1/albums/{id}`)
 * 2. MusicBrainz Web API (`recording` per ISRC oder Titel+Künstler + `artist-rels`/`work-rels`)
 * 3. Wikipedia REST API (Wikipedia der App-Sprache mit automatischem `en.wikipedia.org`-Fallback)
 *
 * Speichert geladene Ergebnisse im In-Memory-[LruCache], um das MusicBrainz-Rate-Limit zu schonen.
 */
class SongCreditsRepository(
    private val spotifyApi: SpotifyApiService,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {
    private val cache = LruCache<String, SongCreditsInfo>(60)

    fun observeCredits(track: Track): Flow<SongCreditsInfo> = channelFlow {
        val trackKey = track.id.ifBlank { track.uri.ifBlank { "${track.name}_${track.artistLine}" } }
        // Rollen, Datum und Wikipedia-Text sind sprachabhängig
        val cacheKey = "${currentAppStrings.language.code}|$trackKey"
        val cached = synchronized(cache) { cache.get(cacheKey) }
        if (cached != null && cached.isFullyLoaded) {
            send(cached)
            return@channelFlow
        }

        val initialArtists = track.artists
            .flatMap { it.split(",") }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        var current = SongCreditsInfo(
            trackId = track.id,
            title = track.name,
            artists = initialArtists,
            albumName = track.albumName,
            coverUrl = track.imageUrl,
            performers = initialArtists,
        )
        send(current)

        // Stufe 1: Spotify Track- & Album-Metadaten (erscheinen sofort im Sheet)
        val spotifyResolved = withContext(Dispatchers.IO) { fetchSpotifyMetadata(track) }
        current = current.copy(
            artists = spotifyResolved.artists.ifEmpty { current.artists },
            performers = spotifyResolved.artists.ifEmpty { current.performers },
            albumName = spotifyResolved.albumName.ifBlank { current.albumName },
            coverUrl = spotifyResolved.coverUrl ?: current.coverUrl,
            label = spotifyResolved.label,
            releaseDate = spotifyResolved.releaseDate,
            copyrights = spotifyResolved.copyrights,
            popularity = spotifyResolved.popularity,
            isrc = spotifyResolved.isrc,
            spotifyLoaded = true,
        )
        send(current)

        // Stufe 2: MusicBrainz & Wikipedia parallel im Hintergrund nachladen
        val lock = Any()
        coroutineScope {
            val mbJob = launch(Dispatchers.IO) {
                val mb = runCatching {
                    fetchMusicBrainzCredits(
                        isrc = current.isrc,
                        title = current.title,
                        primaryArtist = current.artists.firstOrNull().orEmpty(),
                    )
                }.onFailure { err ->
                    DiagnosticsLogger.logInfo(
                        LogCategory.HTTP,
                        "MusicBrainz-Credits nicht verfügbar: ${err.message}",
                    )
                }.getOrDefault(MusicBrainzCreditsBundle())

                val updated = synchronized(lock) {
                    current = current.copy(
                        producers = mb.producers,
                        songwriters = mb.songwriters,
                        engineering = mb.engineering,
                        musicians = mb.musicians,
                        musicBrainzLoaded = true,
                    )
                    current
                }
                send(updated)
            }

            val wikiJob = launch(Dispatchers.IO) {
                val wiki = runCatching {
                    fetchWikipediaBackground(
                        title = current.title,
                        album = current.albumName,
                        primaryArtist = current.artists.firstOrNull().orEmpty(),
                    )
                }.onFailure { err ->
                    DiagnosticsLogger.logInfo(
                        LogCategory.HTTP,
                        "Wikipedia-Hintergrund nicht verfügbar: ${err.message}",
                    )
                }.getOrDefault(WikipediaBackgroundBundle())

                val updated = synchronized(lock) {
                    current = current.copy(
                        wikiTitle = wiki.title,
                        wikiExtract = wiki.extract,
                        wikiUrl = wiki.url,
                        wikiLanguage = wiki.language,
                        wikiSubjectLabel = wiki.subjectLabel,
                        wikipediaLoaded = true,
                    )
                    current
                }
                send(updated)
            }

            mbJob.join()
            wikiJob.join()
        }

        if (current.isFullyLoaded) {
            synchronized(cache) {
                cache.put(cacheKey, current)
            }
        }
    }

    private data class SpotifyMetaResult(
        val artists: List<String> = emptyList(),
        val albumName: String = "",
        val coverUrl: String? = null,
        val label: String? = null,
        val releaseDate: String? = null,
        val copyrights: List<String> = emptyList(),
        val popularity: Int? = null,
        val isrc: String? = null,
    )

    private suspend fun fetchSpotifyMetadata(track: Track): SpotifyMetaResult {
        val trackId = track.id.takeIf { it.isNotBlank() && !it.contains(":") }
            ?: SpotifyConfig.idFromUri(track.uri)
        val trackDto = trackId?.let { id ->
            runCatching { spotifyApi.getTrack(id) }.getOrNull()
        }

        val albumId = trackDto?.album?.id?.takeIf { it.isNotBlank() }
            ?: SpotifyConfig.idFromUri(trackDto?.album?.uri ?: track.albumUri)
        val albumDto = albumId?.let { id ->
            runCatching { spotifyApi.getAlbum(id) }.getOrNull()
        }

        val resolvedArtists = trackDto?.artists
            ?.map { it.name.trim() }
            ?.filter { it.isNotBlank() }
            ?.distinct()
            .orEmpty()
        val rawDate = albumDto?.releaseDate ?: trackDto?.album?.releaseDate
        val formattedDate = currentAppStrings.releaseDateText(rawDate).ifBlank { null }
        val copyrights = albumDto?.copyrights
            ?.map { it.text.trim() }
            ?.filter { it.isNotBlank() }
            ?.distinct()
            .orEmpty()
        val coverUrl = albumDto?.images?.firstOrNull()?.url
            ?: trackDto?.album?.images?.firstOrNull()?.url
            ?: track.imageUrl

        return SpotifyMetaResult(
            artists = resolvedArtists,
            albumName = albumDto?.name?.ifBlank { null } ?: trackDto?.album?.name.orEmpty(),
            coverUrl = coverUrl,
            label = albumDto?.label?.takeIf { it.isNotBlank() },
            releaseDate = formattedDate,
            copyrights = copyrights,
            popularity = trackDto?.popularity ?: albumDto?.popularity,
            isrc = trackDto?.externalIds?.isrc?.takeIf { it.isNotBlank() },
        )
    }

    private suspend fun fetchMusicBrainzCredits(
        isrc: String?,
        title: String,
        primaryArtist: String,
    ): MusicBrainzCreditsBundle {
        var recordingId: String? = null

        // 1. Bevorzugt exakte Suche über ISRC
        if (!isrc.isNullOrBlank()) {
            val encodedIsrc = urlEncode(isrc.trim())
            val isrcUrl = "https://musicbrainz.org/ws/2/recording?query=isrc:$encodedIsrc&fmt=json&limit=3"
            val searchBody = executeHttpGet(isrcUrl, MUSICBRAINZ_USER_AGENT)
            if (!searchBody.isNullOrBlank()) {
                val parsed = runCatching { json.decodeFromString<MusicBrainzSearchResponse>(searchBody) }.getOrNull()
                recordingId = parsed?.recordings?.firstOrNull { it.id.isNotBlank() }?.id
            }
        }

        // 2. Fallback: Suche über bereinigten Songtitel + Künstler
        if (recordingId == null && title.isNotBlank()) {
            if (!isrc.isNullOrBlank()) delay(1_100L) // MusicBrainz 1 req/s Rate-Limit einhalten
            val cleanTitle = cleanTitleForSearch(title)
            val cleanArtist = primaryArtist.trim()
            val luceneQuery = buildString {
                append("recording:\"")
                append(escapeLucene(cleanTitle))
                append("\"")
                if (cleanArtist.isNotBlank()) {
                    append(" AND artist:\"")
                    append(escapeLucene(cleanArtist))
                    append("\"")
                }
            }
            val searchUrl = "https://musicbrainz.org/ws/2/recording?query=${urlEncode(luceneQuery)}&fmt=json&limit=3"
            val searchBody = executeHttpGet(searchUrl, MUSICBRAINZ_USER_AGENT)
            if (!searchBody.isNullOrBlank()) {
                val parsed = runCatching { json.decodeFromString<MusicBrainzSearchResponse>(searchBody) }.getOrNull()
                recordingId = parsed?.recordings
                    ?.filter { it.id.isNotBlank() && (it.score ?: 100) >= 65 }
                    ?.firstOrNull()
                    ?.id
            }
        }

        val mbid = recordingId ?: return MusicBrainzCreditsBundle()

        // MusicBrainz-Rate-Limit (max 1 Req/Sek) respektieren
        delay(1_100L)
        val detailUrl = "https://musicbrainz.org/ws/2/recording/$mbid?inc=artist-rels+work-rels+work-level-rels&fmt=json"
        val detailBody = executeHttpGet(detailUrl, MUSICBRAINZ_USER_AGENT)
            ?: return MusicBrainzCreditsBundle()
        val detail = runCatching { json.decodeFromString<MusicBrainzRecordingDetail>(detailBody) }.getOrNull()
            ?: return MusicBrainzCreditsBundle()

        val producers = LinkedHashSet<String>()
        val songwriters = LinkedHashSet<String>()
        val engineering = LinkedHashSet<String>()
        val musicians = LinkedHashSet<String>()

        fun processRelations(relations: List<MusicBrainzRelation>) {
            for (rel in relations) {
                val nestedWorkRels = rel.work?.relations.orEmpty()
                if (nestedWorkRels.isNotEmpty()) {
                    processRelations(nestedWorkRels)
                }
                val artistName = rel.artist?.name?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                val roleType = rel.type?.trim()?.lowercase(Locale.ROOT).orEmpty()
                val attrs = rel.attributes.map { it.trim() }.filter { it.isNotBlank() }
                val attrSuffix = if (attrs.isNotEmpty()) " (${attrs.joinToString(", ")})" else ""

                when {
                    roleType.contains("producer") -> producers.add(artistName)
                    roleType.contains("composer") ||
                        roleType.contains("lyricist") ||
                        roleType.contains("writer") ||
                        roleType.contains("librettist") ||
                        roleType.contains("arranger") -> songwriters.add(artistName)
                    roleType.contains("mix") ||
                        roleType.contains("master") ||
                        roleType.contains("engineer") ||
                        roleType.contains("recording") ||
                        roleType.contains("editor") ||
                        roleType.contains("programming") -> {
                        val roleLabel = when {
                            roleType.contains("master") -> currentAppStrings.playerTexts.roleMastering
                            roleType.contains("mix") -> currentAppStrings.playerTexts.roleMix
                            roleType.contains("programming") -> currentAppStrings.playerTexts.roleProgramming
                            roleType.contains("recording") -> currentAppStrings.playerTexts.roleRecording
                            else -> currentAppStrings.playerTexts.roleAudioEngineering
                        }
                        engineering.add("$artistName ($roleLabel)")
                    }
                    roleType.contains("instrument") ||
                        roleType.contains("vocal") ||
                        roleType.contains("performer") ||
                        roleType.contains("orchestra") ||
                        roleType.contains("conductor") -> {
                        musicians.add("$artistName$attrSuffix")
                    }
                }
            }
        }

        processRelations(detail.relations)

        return MusicBrainzCreditsBundle(
            producers = producers.toList(),
            songwriters = songwriters.toList(),
            engineering = engineering.toList(),
            musicians = musicians.toList(),
        )
    }

    private fun fetchWikipediaBackground(
        title: String,
        album: String,
        primaryArtist: String,
    ): WikipediaBackgroundBundle {
        val cleanSong = cleanTitleForSearch(title)
        val cleanAlbum = cleanTitleForSearch(album)
        val cleanArtist = primaryArtist.trim()

        data class Candidate(
            val queryTitle: String,
            val lang: String,
            val subjectLabel: String,
            val requireMusicKeywords: Boolean,
        )

        // Zuerst die Wikipedia der App-Sprache, Englisch als Rückfall
        val texts = currentAppStrings.playerTexts
        val languages = listOf(currentAppStrings.language.code, "en").distinct()
        val candidates = buildList {
            if (cleanSong.isNotBlank()) {
                languages.forEach { lang ->
                    add(Candidate("$cleanSong (${wikiSongSuffix(lang)})", lang, texts.aboutSong, false))
                }
            }
            if (cleanAlbum.isNotBlank() && !cleanAlbum.equals(cleanSong, ignoreCase = true)) {
                languages.forEach { lang ->
                    add(Candidate("$cleanAlbum (${wikiAlbumSuffix(lang)})", lang, texts.aboutAlbum, false))
                }
            }
            if (cleanArtist.isNotBlank()) {
                languages.forEach { lang -> add(Candidate(cleanArtist, lang, texts.aboutArtist, false)) }
            }
            if (cleanSong.isNotBlank()) {
                languages.forEach { lang -> add(Candidate(cleanSong, lang, texts.aboutSong, true)) }
            }
        }

        for (candidate in candidates) {
            val encodedPath = encodeWikiPathSegment(candidate.queryTitle)
            val url = "https://${candidate.lang}.wikipedia.org/api/rest_v1/page/summary/$encodedPath"
            val body = executeHttpGet(url, WIKIPEDIA_USER_AGENT) ?: continue
            val dto = runCatching { json.decodeFromString<WikipediaSummaryDto>(body) }.getOrNull() ?: continue
            if (dto.type.equals("disambiguation", ignoreCase = true)) continue
            val extract = dto.extract?.trim()?.takeIf { it.length >= 60 } ?: continue
            if (candidate.requireMusicKeywords && !looksLikeMusicArticle(dto.description, extract, cleanArtist)) {
                continue
            }
            val pageUrl = dto.contentUrls?.mobile?.page
                ?: dto.contentUrls?.desktop?.page
                ?: "https://${candidate.lang}.wikipedia.org/wiki/$encodedPath"
            return WikipediaBackgroundBundle(
                title = dto.title ?: candidate.queryTitle,
                extract = extract,
                url = pageUrl,
                language = candidate.lang.uppercase(Locale.ROOT),
                subjectLabel = candidate.subjectLabel,
            )
        }

        return WikipediaBackgroundBundle()
    }

    private fun wikiSongSuffix(lang: String): String = when (lang) {
        "de" -> "Lied"
        "es" -> "canción"
        "fr" -> "chanson"
        "pt" -> "canção"
        "it" -> "singolo"
        else -> "song"
    }

    private fun wikiAlbumSuffix(lang: String): String = when (lang) {
        "de" -> "Album"
        "es", "pt" -> "álbum"
        else -> "album"
    }

    private fun looksLikeMusicArticle(description: String?, extract: String, artist: String): Boolean {
        val hay = "${description.orEmpty()} $extract".lowercase(Locale.ROOT)
        if (artist.isNotBlank() && hay.contains(artist.lowercase(Locale.ROOT))) return true
        return listOf("song", "lied", "single", "album", "musiker", "band", "rapper", "singer", "track", "music",
            "canción", "álbum", "cantante", "grupo", "chanson", "chanteu", "groupe", "canção", "cantor", "brano", "singolo", "gruppo")
            .any { hay.contains(it) }
    }

    private fun executeHttpGet(url: String, userAgent: String): String? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .build()
        okHttpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            resp.body?.string()
        }
    }.getOrNull()

    private fun cleanTitleForSearch(raw: String): String = raw
        .replace(Regex("""\s*\((?:feat\.|ft\.|with|remaster|deluxe|radio edit|explicit|clean|bonus|live)[^)]*\)""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*-\s*(?:remaster|deluxe|single version|radio edit|live|acoustic).*$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*\[[^\]]*\]"""), "")
        .trim()

    private fun escapeLucene(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun encodeWikiPathSegment(title: String): String =
        urlEncode(title.trim().replace(' ', '_'))

    private companion object {
        const val MUSICBRAINZ_USER_AGENT = "Expressify/1.4 (android-client; https://github.com/Schnappi393/expressify)"
        const val WIKIPEDIA_USER_AGENT = "Expressify/1.4 (android-client; https://github.com/Schnappi393/expressify)"
    }
}
