package com.spotify.expressive.domain.playback

import kotlin.math.abs

/** Gemerkte Einstellung eines Podcasts. */
data class ShowRule(val speed: Float, val introMs: Long)

const val MAX_INTRO_MS = 300_000L
const val INTRO_STEP_MS = 5_000L

/** Tempostufen zur Auswahl. */
val PODCAST_SPEEDS: List<Float> = listOf(0.5f, 0.8f, 1.0f, 1.2f, 1.5f, 1.8f, 2.0f, 2.5f, 3.0f, 3.5f)

/** Rundet auf eine ganze Stufe des Reglers „Intro überspringen“. */
fun introStep(ms: Long): Long = ((ms + INTRO_STEP_MS / 2) / INTRO_STEP_MS * INTRO_STEP_MS).coerceIn(0L, MAX_INTRO_MS)

/**
 * Spotify kennt nur ein Tempo für alle Podcasts. [general] galt, bevor ein Podcast sein eigenes bekam, [applied] ist das
 * zuletzt dafür gesetzte.
 */
data class SpeedMemory(val general: Float, val applied: Float)

/** [setTo] ist `null`, wenn das Tempo schon stimmt. */
data class SpeedDecision(val setTo: Float?, val memory: SpeedMemory?)

/** Entscheidet einmal je Folge, welches Tempo gelten soll. Reine Logik, aufgerufen nur bei Wiedergabe auf dem Handy. */
class PodcastSpeedKeeper {
    private var episodeUri: String? = null
    private var speedAtStart = 1f
    private var decidedFor: Float? = null

    /** Die Folge läuft woanders oder gar nicht mehr; kommt sie zurück, zählt sie als neu. */
    @Synchronized
    fun forget() {
        episodeUri = null
    }

    /** [ruleSpeed] ist das gemerkte Tempo des Podcasts. Liefert `null`, wenn sich seit der letzten Entscheidung nichts geändert hat. */
    @Synchronized
    fun decide(uri: String, ruleSpeed: Float?, currentSpeed: Float, memory: SpeedMemory?): SpeedDecision? {
        val isNew = uri != episodeUri
        if (!isNew && ruleSpeed == decidedFor) return null
        if (isNew) speedAtStart = currentSpeed
        episodeUri = uri
        decidedFor = ruleSpeed
        return when {
            ruleSpeed != null -> {
                val general = when {
                    memory == null -> speedAtStart
                    // Ein Tempo, das nicht von hier stammt, hat der Nutzer inzwischen selbst gewählt
                    isNew && !isSamePodcastSpeed(currentSpeed, memory.applied) -> currentSpeed
                    else -> memory.general
                }
                SpeedDecision(ruleSpeed.takeUnless { isSamePodcastSpeed(it, currentSpeed) }, SpeedMemory(general, ruleSpeed))
            }
            // Wird die Einstellung mitten in der Folge gelöscht, bleibt sie bis zu deren Ende beim gewohnten Tempo
            !isNew || memory == null -> null
            isSamePodcastSpeed(currentSpeed, memory.applied) ->
                SpeedDecision(memory.general.takeUnless { isSamePodcastSpeed(it, currentSpeed) }, null)
            else -> SpeedDecision(null, null)
        }
    }
}

/** Spotify nimmt nur wenige Stufen an: Aus 1,8 wird dort 2,0. Beides ist deshalb dasselbe Tempo. */
internal fun isSamePodcastSpeed(a: Float, b: Float): Boolean = abs(a - b) < 0.05f || spotifyStep(a) == spotifyStep(b)

private fun spotifyStep(speed: Float): Int = when {
    speed <= 0.65f -> 50
    speed <= 0.9f -> 80
    speed <= 1.1f -> 100
    speed <= 1.35f -> 120
    speed <= 1.75f -> 150
    speed <= 2.5f -> 200
    else -> 300
}
