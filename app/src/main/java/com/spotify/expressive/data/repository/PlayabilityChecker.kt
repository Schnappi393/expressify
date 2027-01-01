package com.spotify.expressive.data.repository

import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.data.api.model.TrackDto
import com.spotify.expressive.domain.model.PlayabilityCheck
import com.spotify.expressive.domain.model.UnplayableReason
import com.spotify.expressive.domain.model.UnplayableSong
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.ui.i18n.currentAppStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import retrofit2.HttpException
import java.util.Locale

/** Eine geladene Seite. In [items] steht `null` für Einträge, die Spotify selbst nicht mehr kennt. */
internal class PlayabilityPage(
    val items: List<TrackDto?>,
    val total: Int,
    val nextOffset: Int?,
)

/**
 * Prüft eine Liste Seite für Seite. Ob ein Song abspielbar ist, verrät Spotify nur mit einem Land; lehnt es [market] ab,
 * geht es ohne weiter.
 */
internal fun playabilityChecks(
    market: String?,
    pauseMs: Long = 200L,
    loadPage: suspend (offset: Int, market: String?) -> PlayabilityPage,
): Flow<PlayabilityCheck> = flow {
    var acceptedMarket = market
    var check = PlayabilityCheck()
    emit(check)
    var offset: Int? = 0
    while (offset != null) {
        val start = offset
        val page = try {
            if (QuotaManager.isQuotaExceeded) throw UserMessageException(currentAppStrings.errRateLimit)
            try {
                loadPage(start, acceptedMarket)
            } catch (e: HttpException) {
                if (e.code() != 400 || acceptedMarket == null) throw e
                acceptedMarket = null
                loadPage(start, null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(check.copy(isFinished = true, error = e))
            return@flow
        }
        check = check.with(page)
        offset = page.nextOffset
        if (offset != null) {
            emit(check)
            delay(pauseMs)
        }
    }
    emit(check.copy(isFinished = true))
}

internal fun PlayabilityCheck.with(page: PlayabilityPage): PlayabilityCheck {
    val songs = page.items.filterNotNull()
        .filter { !it.isEmpty && !it.isLocalFile && (it.type == "track" || it.type == "episode") }
    val checked = checkedCount + page.items.size
    return copy(
        checkedCount = checked,
        totalCount = maxOf(page.total, checked),
        songCount = songCount + songs.size,
        // Derselbe Song kann mehrfach in der Playlist stehen
        unplayable = (unplayable + songs.mapNotNull { it.toUnplayableSong() }).distinctBy { it.track.uri },
        unknownCount = unknownCount + songs.count { it.isPlayable == null && !it.isUnplayable },
        emptyCount = emptyCount + page.items.count { it.isEmpty },
    )
}

private val TrackDto.isLocalFile: Boolean get() = isLocal || uri?.startsWith("spotify:local:") == true

/** Ohne jede Kennung lässt sich ein Eintrag weder zeigen noch entfernen. */
private val TrackDto?.isEmpty: Boolean get() = this == null || (!isLocal && id == null && uri == null)

/** Aus dem Katalog gelöschte Songs schickt Spotify ohne Titel und Länge, manchmal ohne weitere Angabe. */
private val TrackDto.isDeleted: Boolean get() = name.isBlank() && durationMs == 0L

private val TrackDto.isUnplayable: Boolean
    get() = isPlayable == false || (isPlayable == null && (restrictions != null || isDeleted))

private fun TrackDto.toUnplayableSong(): UnplayableSong? {
    if (!isUnplayable) return null
    val track = toDomain() ?: return null
    // Mit Land kann Spotify ein Ersatz-Exemplar schicken; in der Liste steht dann der Song aus `linked_from`
    val listedUri = linkedFrom?.uri ?: track.uri
    return UnplayableSong(
        track = track.copy(id = listedUri.substringAfterLast(':'), uri = listedUri),
        reason = when (restrictions?.reason) {
            "market" -> UnplayableReason.MARKET
            "product" -> UnplayableReason.PRODUCT
            "explicit" -> UnplayableReason.EXPLICIT
            else -> UnplayableReason.OTHER
        },
    )
}

private val MARKET_CODE = Regex("[A-Z]{2}")

/** Der erste brauchbare Ländercode, sonst `null`. */
internal fun marketCode(vararg candidates: String?): String? = candidates.firstNotNullOfOrNull { candidate ->
    candidate?.trim()?.uppercase(Locale.ROOT)?.takeIf(MARKET_CODE::matches)
}
