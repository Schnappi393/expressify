package com.spotify.expressive.domain.playback

/** Kürzester Ausschnitt eines Songs und zugleich kürzeste Schleife auf dem Handy. */
const val MIN_RANGE_MS = 3_000L

/** Auf anderen Geräten kostet jeder Rücksprung Anfragen aus dem Kontingent, deshalb sind Schleifen dort länger. */
const val MIN_LOOP_ELSEWHERE_MS = 15_000L

/** So dicht vor dem echten Ende lohnt sich ein eigener Schluss nicht. */
internal const val MIN_CUT_MS = 1_000L

fun minLoopMs(isOnPhone: Boolean): Long = if (isOnPhone) MIN_RANGE_MS else MIN_LOOP_ELSEWHERE_MS

/** Ausschnitt eines Songs; ohne [endMs] läuft er bis zum echten Ende. */
data class SongRange(val startMs: Long, val endMs: Long? = null) {

    val isWholeSong: Boolean get() = startMs <= 0L && endMs == null

    /** Was davon in einem Song dieser Länge noch gilt. Eine unbekannte Länge (0) ändert nichts. */
    fun fitting(durationMs: Long): SongRange {
        if (durationMs <= 0L) return this
        val end = endMs?.takeIf { it <= durationMs - MIN_CUT_MS }
        val start = startMs.takeIf { it > 0L && (end ?: durationMs) - it >= MIN_RANGE_MS } ?: 0L
        return SongRange(start, end)
    }
}

/** Wiederholt einen Ausschnitt von [uri]. Die [id] unterscheidet eine neu gestartete Schleife von einer verschobenen. */
data class SongLoop(val uri: String, val startMs: Long, val endMs: Long, val id: Long) {
    val lengthMs: Long get() = endMs - startMs
}

/** Ausschnitt beim Bearbeiten. Anfang und Ende bleiben mindestens [MIN_RANGE_MS] auseinander. */
data class RangeDraft(val startMs: Long, val endMs: Long, val durationMs: Long) {

    /** Rückt den Anfang, höchstens bis kurz vor das Ende. */
    fun moveStart(ms: Long): RangeDraft = copy(startMs = ms.coerceIn(0L, (endMs - MIN_RANGE_MS).coerceAtLeast(0L)))

    /** Rückt das Ende, höchstens bis kurz hinter den Anfang. */
    fun moveEnd(ms: Long): RangeDraft =
        copy(endMs = ms.coerceIn((startMs + MIN_RANGE_MS).coerceAtMost(durationMs), durationMs))

    /** Setzt den Anfang auf die gehörte Stelle. Liegt sie hinter dem Ende, reicht der Ausschnitt wieder bis zum Songende. */
    fun startAt(ms: Long): RangeDraft {
        val start = ms.coerceIn(0L, (durationMs - MIN_RANGE_MS).coerceAtLeast(0L))
        return copy(startMs = start, endMs = if (endMs - start >= MIN_RANGE_MS) endMs else durationMs)
    }

    /** Setzt das Ende auf die gehörte Stelle. Liegt sie vor dem Anfang, beginnt der Ausschnitt wieder am Songanfang. */
    fun endAt(ms: Long): RangeDraft {
        val end = ms.coerceIn(MIN_RANGE_MS.coerceAtMost(durationMs), durationMs)
        return copy(endMs = end, startMs = if (end - startMs >= MIN_RANGE_MS) startMs else 0L)
    }

    fun toRange(): SongRange = SongRange(startMs, endMs.takeIf { it <= durationMs - MIN_CUT_MS })

    companion object {
        fun of(range: SongRange?, durationMs: Long): RangeDraft {
            val fitting = range?.fitting(durationMs)
            return RangeDraft(fitting?.startMs ?: 0L, fitting?.endMs ?: durationMs, durationMs)
        }
    }
}

/**
 * Wohin „Zurück“ mitten im Song führt; `null` heißt: zum vorherigen Song. Mit eigenem Start ist dieser der Anfang, außer
 * der Nutzer hört absichtlich davor.
 */
fun restartPositionMs(positionMs: Long, ownStartMs: Long, restartAfterMs: Long): Long? {
    val beginning = if (positionMs >= ownStartMs - 500L) ownStartMs else 0L
    return beginning.takeIf { positionMs - it >= restartAfterMs }
}
