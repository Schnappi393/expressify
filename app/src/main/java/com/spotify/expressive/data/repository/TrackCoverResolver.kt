package com.spotify.expressive.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Serializable
private data class OEmbedTrackDto(
    @SerialName("thumbnail_url") val thumbnailUrl: String? = null,
)

/**
 * Löst für Songs aus Drittanbieter-Playlists oder Artist-Embeds (`spotify:track:<id>`)
 * das individuelle Song-/Album-Cover über den öffentlichen `oembed`-Endpunkt von Spotify auf
 * und hält die URLs im RAM-Cache.
 */
object TrackCoverResolver {

    private val cache = ConcurrentHashMap<String, String>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun getCached(imageOrTrackUri: String?): String? {
        if (imageOrTrackUri.isNullOrBlank()) return null
        if (!imageOrTrackUri.startsWith("spotify:track:")) return imageOrTrackUri
        val trackId = imageOrTrackUri.substringAfterLast(':')
        return cache[trackId]
    }

    /** Übernimmt eine früher aufgelöste Bildadresse, etwa für den letzten Song beim App-Start. */
    fun remember(imageOrTrackUri: String, imageUrl: String) {
        if (imageOrTrackUri.startsWith("spotify:track:") && imageUrl.startsWith("http")) {
            cache.putIfAbsent(imageOrTrackUri.substringAfterLast(':'), imageUrl)
        }
    }

    suspend fun resolve(imageOrTrackUri: String?): String? {
        if (imageOrTrackUri.isNullOrBlank()) return null
        if (!imageOrTrackUri.startsWith("spotify:track:")) return imageOrTrackUri
        val trackId = imageOrTrackUri.substringAfterLast(':').takeIf { it.isNotBlank() } ?: return null
        cache[trackId]?.let { return it }

        return withContext(Dispatchers.IO) {
            cache[trackId]?.let { return@withContext it }
            runCatching {
                val request = Request.Builder()
                    .url("https://open.spotify.com/oembed?url=https://open.spotify.com/track/$trackId")
                    .header("User-Agent", "Mozilla/5.0")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@runCatching null
                    val body = response.body?.string() ?: return@runCatching null
                    val dto = json.decodeFromString<OEmbedTrackDto>(body)
                    dto.thumbnailUrl?.takeIf { it.isNotBlank() }?.also { url ->
                        cache[trackId] = url
                    }
                }
            }.getOrNull()
        }
    }

    suspend fun preloadBatch(trackIds: List<String>) = coroutineScope {
        trackIds
            .filter { it.isNotBlank() && !cache.containsKey(it) }
            .map { id -> async(Dispatchers.IO) { resolve("spotify:track:$id") } }
            .awaitAll()
    }
}
