package com.spotify.expressive.data.lyrics

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class LrcLibResponseDto(
    @SerialName("id") val id: Long? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("trackName") val trackName: String? = null,
    @SerialName("artistName") val artistName: String? = null,
    @SerialName("albumName") val albumName: String? = null,
    @SerialName("duration") val duration: Double? = null,
    @SerialName("instrumental") val instrumental: Boolean = false,
    @SerialName("plainLyrics") val plainLyrics: String? = null,
    @SerialName("syncedLyrics") val syncedLyrics: String? = null,
)

@Serializable
data class NetEaseSearchResponseDto(
    @SerialName("result") val result: NetEaseSearchResultDto? = null,
)

@Serializable
data class NetEaseSearchResultDto(
    @SerialName("songs") val songs: List<NetEaseSongDto> = emptyList(),
)

@Serializable
data class NetEaseSongDto(
    @SerialName("id") val id: Long,
    @SerialName("name") val name: String = "",
    @SerialName("duration") val duration: Long? = null,
    @SerialName("artists") val artists: List<NetEaseArtistDto> = emptyList(),
)

@Serializable
data class NetEaseArtistDto(
    @SerialName("name") val name: String = "",
)

@Serializable
data class NetEaseLyricResponseDto(
    @SerialName("nolyric") val noLyric: Boolean = false,
    @SerialName("uncollected") val uncollected: Boolean = false,
    @SerialName("lrc") val lrc: NetEaseLyricItemDto? = null,
    @SerialName("yrc") val yrc: NetEaseLyricItemDto? = null,
    @SerialName("klyric") val klyric: NetEaseLyricItemDto? = null,
)

@Serializable
data class NetEaseLyricItemDto(
    @SerialName("lyric") val lyric: String? = null,
)

@Serializable
data class KuGouSearchResponseDto(
    @SerialName("candidates") val candidates: List<KuGouCandidateDto> = emptyList(),
)

@Serializable
data class KuGouCandidateDto(
    @SerialName("id") val id: String = "",
    @SerialName("accesskey") val accessKey: String = "",
    @SerialName("song") val song: String = "",
    @SerialName("singer") val singer: String = "",
    @SerialName("duration") val duration: Long? = null,
)

@Serializable
data class KuGouDownloadResponseDto(
    @SerialName("content") val content: String? = null,
)

@Serializable
data class LyricsOvhResponseDto(
    @SerialName("lyrics") val lyrics: String? = null,
)

@Immutable
data class LyricsWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

@Immutable
data class LyricsLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<LyricsWord>,
    val isBg: Boolean = false,
    val isDuet: Boolean = false,
    val bgText: String? = null,
    val bgWords: List<LyricsWord> = emptyList(),
    val interludeStartMs: Long = 0L,
    val interludeEndMs: Long = 0L,
)

@Immutable
sealed interface LyricsUiState {
    @Immutable
    data object Idle : LyricsUiState
    @Immutable
    data object Loading : LyricsUiState
    @Immutable
    data object Instrumental : LyricsUiState
    @Immutable
    data class NotFound(val loadFailed: Boolean = false) : LyricsUiState
    @Immutable
    data class Loaded(
        val trackUri: String,
        val isSynced: Boolean,
        val isEnhancedWordSynced: Boolean,
        val lines: List<LyricsLine>,
        val sourceLabel: String = "LRCLIB",
    ) : LyricsUiState
}
