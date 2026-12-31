package com.spotify.expressive.data.lyrics

import android.util.Base64
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Multi-Provider Lyrics Repository mit **LRCLIB** (`https://lrclib.net/docs`) als striktem Standard-Provider:
 * 1. **Standard-Provider: LRCLIB** (`/api/get` & `/api/search`) – wird immer zuerst abgefragt.
 * 2. **Fallback-Kette (nur wenn LRCLIB keinen Treffer liefert)**:
 *    - **NetEase Cloud Music** (`music.163.com` – unterstützt natives Wort-für-Wort `yrc` & Synced `lrc`)
 *    - **KuGou Lyrics** (`lyrics.kugou.com` – Synced `lrc`)
 *    - **Lyrics.ovh** (`api.lyrics.ovh` – Plain-Text-Fallback)
 */
class LrcLibRepository {

    private val cache = ConcurrentHashMap<String, LyricsUiState.Loaded>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    suspend fun getLyrics(
        trackUri: String,
        trackName: String,
        artistName: String,
        albumName: String,
        durationMs: Long,
    ): LyricsUiState = withContext(Dispatchers.IO) {
        if (trackName.isBlank()) return@withContext LyricsUiState.NotFound()
        cache[trackUri]?.let { return@withContext it }

        val primaryArtist = artistName.substringBefore(",").trim()
        val cleanedTitle = cleanTrackTitle(trackName)
        val durationSec = (durationMs / 1000.0).roundToInt().takeIf { it > 0 }

        try {
            // =========================================================================
            // 1. STANDARD-PROVIDER: LRCLIB (immer zuerst!)
            // =========================================================================
            val lrcLibResult = fetchFromLrcLib(
                trackUri = trackUri,
                trackName = trackName,
                cleanedTitle = cleanedTitle,
                primaryArtist = primaryArtist,
                albumName = albumName,
                durationSec = durationSec,
                durationMs = durationMs,
            )
            if (lrcLibResult != null) {
                if (lrcLibResult is LyricsUiState.Loaded) {
                    cache[trackUri] = lrcLibResult
                }
                return@withContext lrcLibResult
            }

            DiagnosticsLogger.logInfo(
                category = LogCategory.HTTP,
                message = "LRCLIB ohne Treffer für '$cleanedTitle' ($primaryArtist) – prüfe Fallback-Provider…",
            )

            // =========================================================================
            // 2. FALLBACK-PROVIDER 1: NetEase Cloud Music (YRC Wort-für-Wort / Synced LRC)
            // =========================================================================
            fetchFromNetEase(
                trackUri = trackUri,
                cleanedTitle = cleanedTitle,
                primaryArtist = primaryArtist,
                durationMs = durationMs,
            )?.let { result ->
                val loaded = result as? LyricsUiState.Loaded ?: return@withContext result
                cache[trackUri] = loaded
                DiagnosticsLogger.logInfo(
                    category = LogCategory.HTTP,
                    message = "Fallback-Lyrics über NetEase Cloud geladen für '$cleanedTitle' (${loaded.lines.size} Zeilen)",
                )
                return@withContext loaded
            }

            // =========================================================================
            // 3. FALLBACK-PROVIDER 2: KuGou Lyrics (Synced LRC)
            // =========================================================================
            fetchFromKuGou(
                trackUri = trackUri,
                cleanedTitle = cleanedTitle,
                primaryArtist = primaryArtist,
                durationMs = durationMs,
            )?.let { result ->
                val loaded = result as? LyricsUiState.Loaded ?: return@withContext result
                cache[trackUri] = loaded
                DiagnosticsLogger.logInfo(
                    category = LogCategory.HTTP,
                    message = "Fallback-Lyrics über KuGou geladen für '$cleanedTitle' (${loaded.lines.size} Zeilen)",
                )
                return@withContext loaded
            }

            // =========================================================================
            // 4. FALLBACK-PROVIDER 3: Lyrics.ovh (Plain Lyrics)
            // =========================================================================
            fetchFromLyricsOvh(
                trackUri = trackUri,
                cleanedTitle = cleanedTitle,
                primaryArtist = primaryArtist,
                durationMs = durationMs,
            )?.let { loaded ->
                cache[trackUri] = loaded
                DiagnosticsLogger.logInfo(
                    category = LogCategory.HTTP,
                    message = "Fallback-Lyrics über Lyrics.ovh geladen für '$cleanedTitle' (${loaded.lines.size} Zeilen)",
                )
                return@withContext loaded
            }

            LyricsUiState.NotFound()
        } catch (e: Exception) {
            LyricsUiState.NotFound(loadFailed = true)
        }
    }

    private fun fetchFromLrcLib(
        trackUri: String,
        trackName: String,
        cleanedTitle: String,
        primaryArtist: String,
        albumName: String,
        durationSec: Int?,
        durationMs: Long,
    ): LyricsUiState? {
        val directMatch = if (durationSec != null && primaryArtist.isNotBlank()) {
            fetchDirect(
                trackName = trackName,
                artistName = primaryArtist,
                albumName = albumName,
                durationSec = durationSec,
            )
        } else {
            null
        }

        val searchMatch = if (
            directMatch == null ||
            (directMatch.syncedLyrics.isNullOrBlank() && !directMatch.instrumental) ||
            (durationSec != null && directMatch.duration != null && abs(directMatch.duration - durationSec) > 2.5)
        ) {
            searchBestMatch(
                trackName = cleanedTitle,
                artistName = primaryArtist,
                durationSec = durationSec,
            ) ?: searchBestMatchQuery(
                query = "$cleanedTitle $primaryArtist".trim(),
                targetTitle = cleanedTitle,
                targetArtist = primaryArtist,
                durationSec = durationSec,
            )
        } else {
            null
        }

        val best = when {
            directMatch?.syncedLyrics?.isNotBlank() == true -> directMatch
            searchMatch?.syncedLyrics?.isNotBlank() == true -> searchMatch
            directMatch != null -> directMatch
            else -> searchMatch
        } ?: return null

        if (best.instrumental) {
            return LyricsUiState.Instrumental
        }

        val syncedRaw = best.syncedLyrics?.takeIf { it.isNotBlank() }
        if (syncedRaw != null) {
            val (lines, isEnhanced) = parseSyncedLrc(syncedRaw, durationMs)
            if (lines.isNotEmpty()) {
                DiagnosticsLogger.logInfo(
                    category = LogCategory.HTTP,
                    message = "LRCLIB Synced Lyrics geladen für '$trackName' (${lines.size} Zeilen)",
                )
                return LyricsUiState.Loaded(
                    trackUri = trackUri,
                    isSynced = true,
                    isEnhancedWordSynced = isEnhanced,
                    lines = lines,
                    sourceLabel = "LRCLIB",
                )
            }
        }

        val plainRaw = best.plainLyrics?.takeIf { it.isNotBlank() }
        if (plainRaw != null) {
            val lines = parsePlainLyrics(plainRaw, durationMs)
            if (lines.isNotEmpty()) {
                return LyricsUiState.Loaded(
                    trackUri = trackUri,
                    isSynced = false,
                    isEnhancedWordSynced = false,
                    lines = lines,
                    sourceLabel = "LRCLIB",
                )
            }
        }

        return null
    }

    /**
     * Fallback-Provider 1: NetEase Cloud Music (`music.163.com`).
     * Unterstützt sowohl Wort-für-Wort `yrc` als auch zeilensynchronisiertes `lrc`.
     */
    private fun fetchFromNetEase(
        trackUri: String,
        cleanedTitle: String,
        primaryArtist: String,
        durationMs: Long,
    ): LyricsUiState? = runCatching {
        val query = "$cleanedTitle $primaryArtist".trim()
        val formBody = FormBody.Builder()
            .add("s", query)
            .add("type", "1")
            .add("offset", "0")
            .add("total", "true")
            .add("limit", "6")
            .build()

        val searchReq = Request.Builder()
            .url("https://music.163.com/api/search/get")
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://music.163.com")
            .post(formBody)
            .build()

        val songs = client.newCall(searchReq).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body?.string() ?: return@runCatching null
            json.decodeFromString<NetEaseSearchResponseDto>(body).result?.songs.orEmpty()
        }.filter { song -> LyricsMatch.matches(cleanedTitle, primaryArtist, song.name, song.artists.map { it.name }) }
        if (songs.isEmpty()) return@runCatching null

        val bestSong = if (durationMs > 0L) {
            songs.minByOrNull { song ->
                val d = song.duration ?: durationMs
                abs(d - durationMs)
            } ?: songs.first()
        } else {
            songs.first()
        }

        val lyricUrl = "https://music.163.com/api/song/lyric".toHttpUrl().newBuilder()
            .addQueryParameter("os", "pc")
            .addQueryParameter("id", bestSong.id.toString())
            .addQueryParameter("lv", "-1")
            .addQueryParameter("kv", "-1")
            .addQueryParameter("tv", "-1")
            .addQueryParameter("yv", "-1")
            .build()

        val lyricReq = Request.Builder()
            .url(lyricUrl)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://music.163.com")
            .get()
            .build()

        val lyricDto = client.newCall(lyricReq).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body?.string() ?: return@runCatching null
            json.decodeFromString<NetEaseLyricResponseDto>(body)
        }

        if (lyricDto.noLyric) return@runCatching null

        // 1. Prüfe natives Wort-für-Wort YRC-Format: [startMs,durMs](wordStartMs,wordDurMs,0)Wort
        val yrcRaw = lyricDto.yrc?.lyric?.takeIf { it.isNotBlank() }
        if (yrcRaw != null) {
            val yrcLines = parseNetEaseYrc(yrcRaw)
            val yrcTexts = yrcLines.map { it.text }
            if (LyricsMatch.isInstrumentalNote(yrcTexts)) return@runCatching LyricsUiState.Instrumental
            if (LyricsMatch.isMissingNote(yrcTexts)) return@runCatching null
            if (yrcLines.isNotEmpty()) {
                return@runCatching LyricsUiState.Loaded(
                    trackUri = trackUri,
                    isSynced = true,
                    isEnhancedWordSynced = true,
                    lines = yrcLines,
                    sourceLabel = "NetEase Cloud",
                )
            }
        }

        // 2. Prüfe Standard Synced LRC
        val lrcRaw = lyricDto.lrc?.lyric?.takeIf { it.isNotBlank() } ?: return@runCatching null
        val (lines, isEnhanced) = parseSyncedLrc(lrcRaw, durationMs)
        val filteredLines = lines.filterNot { isCreditMetadataLine(it.text) }
        if (filteredLines.isEmpty()) return@runCatching null
        val texts = filteredLines.map { it.text }
        if (LyricsMatch.isInstrumentalNote(texts)) return@runCatching LyricsUiState.Instrumental
        if (LyricsMatch.isMissingNote(texts)) return@runCatching null

        LyricsUiState.Loaded(
            trackUri = trackUri,
            isSynced = true,
            isEnhancedWordSynced = isEnhanced,
            lines = filteredLines,
            sourceLabel = "NetEase Cloud",
        )
    }.getOrNull()

    /**
     * Fallback-Provider 2: KuGou Lyrics (`lyrics.kugou.com`).
     */
    private fun fetchFromKuGou(
        trackUri: String,
        cleanedTitle: String,
        primaryArtist: String,
        durationMs: Long,
    ): LyricsUiState? = runCatching {
        val keyword = if (primaryArtist.isNotBlank()) "$primaryArtist - $cleanedTitle" else cleanedTitle
        val searchUrl = "https://lyrics.kugou.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("ver", "1")
            .addQueryParameter("man", "yes")
            .addQueryParameter("client", "pc")
            .addQueryParameter("keyword", keyword)
            .apply {
                if (durationMs > 0L) addQueryParameter("duration", durationMs.toString())
            }
            .addQueryParameter("hash", "")
            .build()

        val searchReq = Request.Builder()
            .url(searchUrl)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        val candidates = client.newCall(searchReq).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body?.string() ?: return@runCatching null
            json.decodeFromString<KuGouSearchResponseDto>(body).candidates
        }
        val bestCandidate = candidates.firstOrNull {
            it.id.isNotBlank() && it.accessKey.isNotBlank() &&
                LyricsMatch.matches(cleanedTitle, primaryArtist, it.song, listOf(it.singer))
        } ?: return@runCatching null

        val downloadUrl = "https://lyrics.kugou.com/download".toHttpUrl().newBuilder()
            .addQueryParameter("ver", "1")
            .addQueryParameter("client", "pc")
            .addQueryParameter("id", bestCandidate.id)
            .addQueryParameter("accesskey", bestCandidate.accessKey)
            .addQueryParameter("fmt", "lrc")
            .addQueryParameter("charset", "utf8")
            .build()

        val downloadReq = Request.Builder()
            .url(downloadUrl)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        val encodedContent = client.newCall(downloadReq).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body?.string() ?: return@runCatching null
            json.decodeFromString<KuGouDownloadResponseDto>(body).content
        }?.takeIf { it.isNotBlank() } ?: return@runCatching null

        val decodedLrc = String(Base64.decode(encodedContent, Base64.DEFAULT), Charsets.UTF_8)
        val (lines, isEnhanced) = parseSyncedLrc(decodedLrc, durationMs)
        val filteredLines = lines.filterNot { isCreditMetadataLine(it.text) }
        if (filteredLines.isEmpty()) return@runCatching null
        val texts = filteredLines.map { it.text }
        if (LyricsMatch.isInstrumentalNote(texts)) return@runCatching LyricsUiState.Instrumental
        if (LyricsMatch.isMissingNote(texts)) return@runCatching null

        LyricsUiState.Loaded(
            trackUri = trackUri,
            isSynced = true,
            isEnhancedWordSynced = isEnhanced,
            lines = filteredLines,
            sourceLabel = "KuGou Lyrics",
        )
    }.getOrNull()

    /**
     * Fallback-Provider 3: Lyrics.ovh (`api.lyrics.ovh`).
     */
    private fun fetchFromLyricsOvh(
        trackUri: String,
        cleanedTitle: String,
        primaryArtist: String,
        durationMs: Long,
    ): LyricsUiState.Loaded? = runCatching {
        if (primaryArtist.isBlank()) return@runCatching null
        val encodedArtist = URLEncoder.encode(primaryArtist, "UTF-8").replace("+", "%20")
        val encodedTitle = URLEncoder.encode(cleanedTitle, "UTF-8").replace("+", "%20")
        val url = "https://api.lyrics.ovh/v1/$encodedArtist/$encodedTitle"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        val rawLyrics = client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body?.string() ?: return@runCatching null
            json.decodeFromString<LyricsOvhResponseDto>(body).lyrics
        }?.takeIf { it.isNotBlank() } ?: return@runCatching null

        val cleanedPlain = rawLyrics
            .replace(Regex("""^Paroles de la chanson.*?\n""", RegexOption.IGNORE_CASE), "")
            .trim()
        val lines = parsePlainLyrics(cleanedPlain, durationMs)
        if (lines.isEmpty()) return@runCatching null

        LyricsUiState.Loaded(
            trackUri = trackUri,
            isSynced = false,
            isEnhancedWordSynced = false,
            lines = lines,
            sourceLabel = "Lyrics.ovh",
        )
    }.getOrNull()

    private fun fetchDirect(
        trackName: String,
        artistName: String,
        albumName: String,
        durationSec: Int,
    ): LrcLibResponseDto? = runCatching {
        val url = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", trackName)
            .addQueryParameter("artist_name", artistName)
            .apply {
                if (albumName.isNotBlank()) addQueryParameter("album_name", albumName)
            }
            .addQueryParameter("duration", durationSec.toString())
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body?.string() ?: return@runCatching null
            json.decodeFromString<LrcLibResponseDto>(body)
        }
    }.getOrNull()

    private fun searchBestMatch(
        trackName: String,
        artistName: String,
        durationSec: Int?,
    ): LrcLibResponseDto? = runCatching {
        val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", trackName)
            .apply {
                if (artistName.isNotBlank()) addQueryParameter("artist_name", artistName)
            }
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body?.string() ?: return@runCatching null
            val list = json.decodeFromString<List<LrcLibResponseDto>>(body)
            pickBestCandidate(
                candidates = list,
                targetTitle = trackName,
                targetArtist = artistName,
                durationSec = durationSec,
            )
        }
    }.getOrNull()

    private fun searchBestMatchQuery(
        query: String,
        targetTitle: String,
        targetArtist: String,
        durationSec: Int?,
    ): LrcLibResponseDto? = runCatching {
        val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body?.string() ?: return@runCatching null
            val list = json.decodeFromString<List<LrcLibResponseDto>>(body)
            pickBestCandidate(
                candidates = list,
                targetTitle = targetTitle,
                targetArtist = targetArtist,
                durationSec = durationSec,
            )
        }
    }.getOrNull()

    private fun pickBestCandidate(
        candidates: List<LrcLibResponseDto>,
        targetTitle: String,
        targetArtist: String,
        durationSec: Int?,
    ): LrcLibResponseDto? {
        if (candidates.isEmpty()) return null
        val withSynced = candidates.filter { !it.syncedLyrics.isNullOrBlank() }
        val pool = withSynced.ifEmpty { candidates }
        val normTitle = targetTitle.lowercase().trim()
        val normArtist = targetArtist.lowercase().trim()

        return pool.maxByOrNull { dto ->
            var score = 0.0
            val synced = dto.syncedLyrics.orEmpty()
            if (synced.isNotBlank()) {
                score += 100.0
                if (WORD_TAG_REGEX.containsMatchIn(synced)) {
                    score += 45.0 // Bevorzuge Enhanced LRC mit echten Wort-Zeitstempeln
                }
            }
            val dtoTitle = (dto.trackName ?: dto.name).orEmpty().lowercase().trim()
            if (dtoTitle == normTitle) {
                score += 35.0
            } else if (normTitle.isNotEmpty() && dtoTitle.contains(normTitle)) {
                score += 18.0
            }
            val dtoArtist = dto.artistName.orEmpty().lowercase().trim()
            if (normArtist.isNotEmpty() && (dtoArtist == normArtist || dtoArtist.contains(normArtist) || normArtist.contains(dtoArtist))) {
                score += 30.0
            }
            if (durationSec != null && dto.duration != null) {
                val diffSec = abs(dto.duration - durationSec.toDouble())
                when {
                    diffSec <= 1.2 -> score += 60.0 - (diffSec * 8.0)
                    diffSec <= 3.5 -> score += 35.0 - (diffSec * 6.0)
                    diffSec <= 8.0 -> score -= diffSec * 4.0
                    else -> score -= 80.0 + diffSec * 5.0
                }
            }
            score
        }
    }

    private fun cleanTrackTitle(raw: String): String =
        raw.replace(Regex("""\s*\((feat\.|ft\.|with|prod\.)[^)]*\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*-\s*(Remastered|Single|Radio Edit|Live).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { raw }

    private fun isCreditMetadataLine(text: String): Boolean {
        val trimmed = text.trim()
        return trimmed.startsWith("作词") ||
            trimmed.startsWith("作曲") ||
            trimmed.startsWith("编曲") ||
            trimmed.startsWith("制作人") ||
            trimmed.startsWith("混音")
    }

    /**
     * Parst NetEase YRC Wort-für-Wort-Zeilen wie:
     * `[12450,3210](12450,310,0)Was (12760,420,0)wäre (13180,600,0)wenn`
     */
    private fun parseNetEaseYrc(rawYrc: String): List<LyricsLine> {
        val result = mutableListOf<LyricsLine>()
        for (rawLine in rawYrc.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("{")) continue // JSON-Header-Zeile überspringen
            val headerMatch = YRC_LINE_HEADER_REGEX.find(trimmed) ?: continue
            val lineStartMs = headerMatch.groupValues[1].toLongOrNull() ?: continue
            val lineDurationMs = headerMatch.groupValues[2].toLongOrNull() ?: 2_500L
            val lineEndMs = lineStartMs + lineDurationMs.coerceAtLeast(300L)

            val content = trimmed.substring(headerMatch.range.last + 1)
            val wordMatches = YRC_WORD_REGEX.findAll(content).toList()
            if (wordMatches.isEmpty()) continue

            val words = mutableListOf<LyricsWord>()
            for (m in wordMatches) {
                val wStart = m.groupValues[1].toLongOrNull() ?: lineStartMs
                val wDur = m.groupValues[2].toLongOrNull() ?: 200L
                val wText = m.groupValues[3].trim()
                if (wText.isNotEmpty()) {
                    words += LyricsWord(
                        text = wText,
                        startMs = wStart,
                        endMs = (wStart + wDur.coerceAtLeast(60L)).coerceAtMost(lineEndMs + 400L),
                    )
                }
            }
            val fullText = words.joinToString(" ") { it.text }.trim()
            if (fullText.isNotBlank() && !isCreditMetadataLine(fullText)) {
                result += LyricsLine(
                    startMs = lineStartMs,
                    endMs = lineEndMs,
                    text = fullText,
                    words = words,
                )
            }
        }
        return enrichForAmll(result, isEnhancedWordSynced = true)
    }

    private fun parseSyncedLrc(rawLrc: String, totalDurationMs: Long): Pair<List<LyricsLine>, Boolean> {
        data class RawEntry(val startMs: Long, val rawContent: String)

        var lrcHeaderOffsetMs = 0L
        val entries = mutableListOf<RawEntry>()
        for (line in rawLrc.lines()) {
            val trimmed = line.trim()
            val offsetMatch = LRC_OFFSET_TAG_REGEX.find(trimmed)
            if (offsetMatch != null) {
                lrcHeaderOffsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
                continue
            }
            val allLeadingTags = ALL_LINE_TIMESTAMPS_REGEX.findAll(trimmed).toList()
            if (allLeadingTags.isEmpty()) continue
            val contentStartIdx = allLeadingTags.last().range.last + 1
            val content = trimmed.substring(contentStartIdx).trim()
            for (match in allLeadingTags) {
                val rawStartMs = parseTimestampMs(
                    minutes = match.groupValues[1],
                    seconds = match.groupValues[2],
                    fraction = match.groupValues[3],
                )
                val adjustedStartMs = (rawStartMs - lrcHeaderOffsetMs).coerceAtLeast(0L)
                entries += RawEntry(startMs = adjustedStartMs, rawContent = content)
            }
        }

        if (entries.isEmpty()) return emptyList<LyricsLine>() to false
        entries.sortBy { it.startMs }

        var anyEnhanced = false
        val result = entries.mapIndexedNotNull { index, entry ->
            val nextStartMs = entries.getOrNull(index + 1)?.startMs
                ?: totalDurationMs.takeIf { it > entry.startMs }
                ?: (entry.startMs + 4_000L)
            val lineEndMs = nextStartMs.coerceAtLeast(entry.startMs + 400L)

            val enhancedWords = parseEnhancedWords(entry.rawContent, entry.startMs, lineEndMs, lrcHeaderOffsetMs)
            if (enhancedWords != null) {
                anyEnhanced = true
                val cleanText = enhancedWords.joinToString(" ") { it.text }
                if (cleanText.isBlank()) return@mapIndexedNotNull null
                LyricsLine(
                    startMs = entry.startMs,
                    endMs = lineEndMs,
                    text = cleanText,
                    words = enhancedWords,
                )
            } else {
                val cleanText = entry.rawContent.replace(WORD_TAG_REGEX, "").trim()
                if (cleanText.isBlank()) return@mapIndexedNotNull null
                val words = interpolateWords(
                    text = cleanText,
                    lineStartMs = entry.startMs,
                    lineEndMs = lineEndMs,
                )
                LyricsLine(
                    startMs = entry.startMs,
                    endMs = lineEndMs,
                    text = cleanText,
                    words = words,
                )
            }
        }

        return enrichForAmll(result, isEnhancedWordSynced = anyEnhanced) to anyEnhanced
    }

    /**
     * Reichert geparste Lyrics-Zeilen nach dem `amll-dev/applemusic-like-lyrics`-Vorbild an:
     * 1. Duet-Erkennung (`v2:`, `[v2]`, `Duet:`, `[Duet]` -> rechtsbündige Darstellung).
     * 2. Background-Vocals / Adlibs (`(Yeah, yeah)` oder `[skrrt]` am Zeilenende, Zeilenanfang oder als eigene Klammerzeile)
     *    inklusive vollständiger Wort-für-Wort-Synchronisation (`bgWords`).
     * 3. Inline-Interlude-Punkte (`InterludeDots`), sobald vor einer Zeile eine Instrumentalpause >= 4.000ms liegt.
     */
    private fun enrichForAmll(
        rawLines: List<LyricsLine>,
        isEnhancedWordSynced: Boolean = false,
    ): List<LyricsLine> {
        if (rawLines.isEmpty()) return emptyList()
        var currentSingerIsDuet = false

        val normalized = rawLines.map { line ->
            var text = line.text.trim()
            var isDuet = false

            when {
                DUET_V2_PREFIX_REGEX.containsMatchIn(text) -> {
                    currentSingerIsDuet = true
                    isDuet = true
                    text = text.replaceFirst(DUET_V2_PREFIX_REGEX, "").trim()
                }
                DUET_V1_PREFIX_REGEX.containsMatchIn(text) -> {
                    currentSingerIsDuet = false
                    isDuet = false
                    text = text.replaceFirst(DUET_V1_PREFIX_REGEX, "").trim()
                }
                else -> {
                    isDuet = currentSingerIsDuet
                }
            }

            val isFullBgLine = text.length > 2 &&
                ((text.startsWith("(") && text.endsWith(")") && text.indexOf(')', 1) == text.lastIndex) ||
                    (text.startsWith("[") && text.endsWith("]") && text.indexOf(']', 1) == text.lastIndex))

            var mainText = text
            var bgText: String? = null
            var filteredWords = line.words
            var bgWords = emptyList<LyricsWord>()

            if (!isFullBgLine) {
                val trailingBgMatch = TRAILING_BG_VOCAL_REGEX.find(text)
                if (trailingBgMatch != null) {
                    val candidateMain = text.substring(0, trailingBgMatch.range.first).trim()
                    val candidateBg = trailingBgMatch.value.trim()
                    if (candidateMain.length >= 2 && candidateBg.length in 3..58) {
                        mainText = candidateMain
                        bgText = candidateBg
                        val mainWordCount = candidateMain.split(Regex("\\s+")).count { it.isNotBlank() }
                        if (isEnhancedWordSynced && mainWordCount in 1 until line.words.size) {
                            filteredWords = line.words.take(mainWordCount)
                            bgWords = line.words.drop(mainWordCount)
                        } else {
                            // Berechne präzise Wort-Zeitstempel für Hauptzeile + Adlib-Subzeile (mit natürlicher Überlappung)
                            val lineSpan = (line.endMs - line.startMs).coerceAtLeast(500L)
                            val mainEndMs = (line.startMs + (lineSpan * 0.72f).toLong()).coerceAtMost(line.endMs - 180L)
                            val adlibStartMs = (mainEndMs - (lineSpan * 0.10f).toLong()).coerceAtLeast(line.startMs + 180L)
                            val adlibEndMs = (line.endMs - 80L).coerceAtLeast(adlibStartMs + 260L)
                            filteredWords = interpolateWords(
                                text = candidateMain,
                                lineStartMs = line.startMs,
                                lineEndMs = mainEndMs,
                            )
                            bgWords = interpolateWords(
                                text = candidateBg,
                                lineStartMs = adlibStartMs,
                                lineEndMs = adlibEndMs,
                            )
                        }
                    }
                }
            } else {
                // Ganze Adlib-Zeile (z.B. "(Yeah, yeah, oh)"): sicherstellen, dass jedes Wort synchronisiert ist
                if (filteredWords.size <= 1 && text.contains(" ")) {
                    filteredWords = interpolateWords(
                        text = text,
                        lineStartMs = line.startMs,
                        lineEndMs = line.endMs,
                    )
                }
            }

            val lastWordEnd = maxOf(
                filteredWords.lastOrNull()?.endMs ?: 0L,
                bgWords.lastOrNull()?.endMs ?: 0L,
            ).takeIf { it > 0L } ?: line.endMs
            val clampedEndMs = line.endMs.coerceAtMost(lastWordEnd + 500L).coerceAtLeast(line.startMs + 350L)

            line.copy(
                text = mainText.ifBlank { line.text },
                endMs = clampedEndMs,
                words = filteredWords,
                isBg = isFullBgLine,
                isDuet = isDuet,
                bgText = bgText,
                bgWords = bgWords,
            )
        }

        return normalized.mapIndexed { index, line ->
            val prevVocalEndMs = if (index == 0) {
                0L
            } else {
                normalized[index - 1].endMs
            }
            val gapMs = line.startMs - prevVocalEndMs
            if (gapMs >= AMLL_INTERLUDE_MIN_GAP_MS) {
                line.copy(
                    interludeStartMs = prevVocalEndMs,
                    interludeEndMs = line.startMs,
                )
            } else {
                line
            }
        }
    }

    /**
     * Parst Enhanced-LRC-Wortmarken wie `<00:12.34> Wort1 <00:12.80> Wort2`.
     */
    private fun parseEnhancedWords(
        rawContent: String,
        lineStartMs: Long,
        lineEndMs: Long,
        lrcHeaderOffsetMs: Long = 0L,
    ): List<LyricsWord>? {
        val matches = WORD_TAG_REGEX.findAll(rawContent).toList()
        if (matches.size < 2) return null

        val rawWords = mutableListOf<Pair<Long, String>>()
        for (i in matches.indices) {
            val m = matches[i]
            val rawStart = parseTimestampMs(m.groupValues[1], m.groupValues[2], m.groupValues[3])
            val start = (rawStart - lrcHeaderOffsetMs).coerceAtLeast(0L)
            val textStart = m.range.last + 1
            val textEnd = matches.getOrNull(i + 1)?.range?.first ?: rawContent.length
            val wordText = rawContent.substring(textStart, textEnd).trim()
            if (wordText.isNotEmpty()) {
                rawWords += start.coerceAtLeast(lineStartMs) to wordText
            }
        }
        if (rawWords.isEmpty()) return null

        return rawWords.mapIndexed { idx, (start, text) ->
            val end = rawWords.getOrNull(idx + 1)?.first
                ?.coerceAtLeast(start + 75L)
                ?: lineEndMs.coerceAtLeast(start + 180L)
            LyricsWord(text = text, startMs = start, endMs = end)
        }
    }

    /**
     * Berechnet für jede Zeile exakte Wort-für-Wort-Zeitstempel anhand der Silbenanzahl (Vokalgruppen),
     * Zeichenlänge, Klammer-Adlibs und Satzzeichen-Pausen innerhalb des aktiven Gesangsfensters der Zeile.
     */
    private fun interpolateWords(
        text: String,
        lineStartMs: Long,
        lineEndMs: Long,
    ): List<LyricsWord> {
        val tokens = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()

        val rawSpan = (lineEndMs - lineStartMs).coerceAtLeast(320L)
        if (tokens.size == 1) {
            val singleEnd = (lineStartMs + (rawSpan * 0.90f).toLong().coerceIn(260L, 2_400L)).coerceAtMost(lineEndMs)
            return listOf(LyricsWord(text = tokens.first(), startMs = lineStartMs, endMs = singleEnd))
        }

        var totalSyllables = 0
        val weights = tokens.map { token ->
            val cleanChars = token.trim('(', ')', '[', ']', '"', '\'', ',', '.', '!', '?', ';', ':')
            val syllables = SYLLABLE_VOWEL_REGEX.findAll(cleanChars).count().coerceAtLeast(1)
            totalSyllables += syllables

            val charWeight = cleanChars.length.coerceIn(2, 11) * 0.45f
            val syllableWeight = syllables * 1.65f
            val longVowelBonus = if (LONG_VOWEL_REGEX.containsMatchIn(cleanChars)) 0.65f else 0f
            val punctuationPause = when {
                token.endsWith(",") || token.endsWith(";") || token.endsWith(")") || token.endsWith("]") -> 1.15f
                token.endsWith(".") || token.endsWith("!") || token.endsWith("?") || token.endsWith("…") -> 1.65f
                token.endsWith("-") || token.endsWith("—") -> 0.85f
                else -> 0f
            }
            (syllableWeight + charWeight + longVowelBonus + punctuationPause).coerceAtLeast(1.0f)
        }

        // Natürliches Gesangsfenster:
        // - Keine künstliche 4,8s-Obergrenze mehr bei langen Rap-/Pop-Zeilen (bis zu 10,5s erlaubt)
        // - Gleichzeitig Schutz vor zu langsamem Ziehen vor langen Instrumentalpausen anhand der Silbenanzahl
        val maxNaturalVocalMs = (totalSyllables * 390L + 650L).coerceIn(1_400L, 10_500L)
        val activeVocalSpan = minOf((rawSpan * 0.93f).toLong(), maxNaturalVocalMs).coerceAtLeast(320L)
        val totalWeight = weights.sum().coerceAtLeast(1f)

        var cursorMs = lineStartMs
        return tokens.mapIndexed { idx, token ->
            val share = (activeVocalSpan * (weights[idx] / totalWeight)).toLong().coerceAtLeast(55L)
            val start = cursorMs
            val end = if (idx == tokens.lastIndex) {
                (lineStartMs + activeVocalSpan).coerceAtLeast(start + 75L).coerceAtMost(lineEndMs)
            } else {
                (start + share).coerceAtMost(lineEndMs)
            }
            cursorMs = end
            LyricsWord(text = token, startMs = start, endMs = end)
        }
    }

    private fun parsePlainLyrics(plain: String, totalDurationMs: Long): List<LyricsLine> {
        val nonBlank = plain.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (nonBlank.isEmpty()) return emptyList()
        val step = (totalDurationMs.takeIf { it > 0 } ?: 180_000L) / nonBlank.size.coerceAtLeast(1)
        return nonBlank.mapIndexed { idx, line ->
            val start = idx * step
            val end = (idx + 1) * step
            LyricsLine(
                startMs = start,
                endMs = end,
                text = line,
                words = line.split(Regex("\\s+")).filter { it.isNotBlank() }.map {
                    LyricsWord(text = it, startMs = start, endMs = end)
                },
            )
        }
    }

    private fun parseTimestampMs(minutes: String, seconds: String, fraction: String): Long {
        val min = minutes.toLongOrNull() ?: 0L
        val sec = seconds.toLongOrNull() ?: 0L
        val ms = when (fraction.length) {
            1 -> (fraction.toLongOrNull() ?: 0L) * 100L
            2 -> (fraction.toLongOrNull() ?: 0L) * 10L
            3 -> fraction.toLongOrNull() ?: 0L
            else -> fraction.take(3).toLongOrNull() ?: 0L
        }
        return (min * 60_000L) + (sec * 1_000L) + ms
    }

    private companion object {
        const val USER_AGENT = "Expressify/1.0 (https://github.com/Schnappi393/expressify)"
        const val AMLL_INTERLUDE_MIN_GAP_MS = 4_000L
        val LRC_OFFSET_TAG_REGEX = Regex("""^\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
        val ALL_LINE_TIMESTAMPS_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
        val WORD_TAG_REGEX = Regex("""[<\[](
            \d{1,3}):(\d{2})(?:[.:](\d{1,3}))?[>\]]""".replace("\n", "").replace(" ", ""))
        val YRC_LINE_HEADER_REGEX = Regex("""^\[(\d+),(\d+)]""")
        val YRC_WORD_REGEX = Regex("""\((\d+),(\d+),\d+\)([^(]+)""")
        val DUET_V1_PREFIX_REGEX = Regex("""^(?:\[?v1:?]?|\[?vocal\s*1:?]?|\[?m:?]?|\[?1:?]?)\s*""", RegexOption.IGNORE_CASE)
        val DUET_V2_PREFIX_REGEX = Regex("""^(?:\[?v2:?]?|\[?vocal\s*2:?]?|\[?duet:?]?|\[?f:?]?|\[?2:?]?)\s*""", RegexOption.IGNORE_CASE)
        val TRAILING_BG_VOCAL_REGEX = Regex("""\s+(?:\([^()]{2,56}\)|\[[^\[\]]{2,56}])$""")
        val SYLLABLE_VOWEL_REGEX = Regex("""[aeiouyäöüAEIOUYÄÖÜ]+""")
        val LONG_VOWEL_REGEX = Regex("""(?:aa|ee|ii|oo|uu|ah|eh|oh|uh|ie|ei|au|eu|äu|oooh|yeah|woah)""", RegexOption.IGNORE_CASE)
    }
}
