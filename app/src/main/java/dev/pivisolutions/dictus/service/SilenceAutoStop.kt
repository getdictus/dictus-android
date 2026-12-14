package dev.pivisolutions.dictus.service

import androidx.datastore.preferences.core.Preferences
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import kotlin.math.sqrt

/**
 * Decides when a dictation stops by itself after the user stops talking (#485).
 *
 * iOS develop has no such feature: it is an Android addition decided by Pierre, behind the
 * user setting [PreferenceKeys.SILENCE_AUTO_STOP], off by default. Once speech has been heard,
 * [SILENCE_TO_STOP_MS] of continuous silence ends the dictation as the ✓ does.
 *
 * WHY a noise floor and not only a fixed threshold: steady background noise (a fan, a street)
 * above a fixed level would pass for speech and keep the dictation open forever. The floor
 * follows the quietest audio at once and rises slowly toward louder non-speech audio
 * ([NOISE_FLOOR_RISE_MS]), so a steady noise becomes the floor within seconds. A chunk is speech
 * only when it is both above [SPEECH_MIN_RMS] and [SPEECH_OVER_NOISE] times louder than the floor.
 *
 * WHY speech holds the floor: a voice that raised the floor would end up rejecting itself and stop
 * a long sentence early. During speech the floor does not move, for up to [SPEECH_HOLDS_FLOOR_MS]
 * in a row; past that, uninterrupted "speech" is a steady noise that started after the dictation
 * (real speech has breaths), and the floor rises again, so the dictation still ends.
 *
 * WHY the opening is judged again: the first chunk sets the floor, so noise already there when the
 * dictation starts is never speech. But a word said right at the tap would set the floor at its own
 * level. The levels read from the start are kept until the floor first falls (the first pause), then
 * judged against that lower floor: speech among them counts as heard.
 *
 * WHY [SPEECH_MIN_MS]: a click or a tap on the phone is one loud chunk; a word, even a short one,
 * lasts longer. Speech is heard once that many ms in a row are speech.
 *
 * Fed by the capture loop, one call per read chunk (~85 ms), on one thread. Pure Kotlin so it is
 * unit-testable.
 */
class SilenceAutoStop {

    private var noiseFloor = -1f
    private var speechRunMs = 0L
    private var speechHeard = false
    private var silenceMs = 0L
    private var fired = false

    // The levels and lengths read from the start, until the floor first falls (see the class doc).
    private val opening = ArrayList<Pair<Float, Long>>()
    private var openingMs = 0L
    private var openingJudged = false

    /**
     * Feeds one chunk of [count] samples in [-1, 1] at [RecordingDurationPolicy.SAMPLE_RATE_HZ].
     * True exactly once: when the dictation must stop.
     */
    fun push(samples: FloatArray, count: Int = samples.size): Boolean {
        if (count <= 0) return false
        return onChunk(rms(samples, count), count * 1_000L / RecordingDurationPolicy.SAMPLE_RATE_HZ)
    }

    /** Feeds one chunk by its RMS level and length. True exactly once: when the dictation must stop. */
    fun onChunk(rms: Float, durationMs: Long): Boolean {
        if (fired || durationMs <= 0) return false
        val speech = isSpeech(rms)
        val floorFell = noiseFloor >= 0f && rms < noiseFloor
        if (speech) speechRunMs += durationMs else speechRunMs = 0L
        updateNoiseFloor(rms, durationMs, holdsFloor = speech && speechRunMs <= SPEECH_HOLDS_FLOOR_MS)
        judgeOpening(rms, durationMs, floorFell)

        if (speech) {
            silenceMs = 0L
            if (speechRunMs >= SPEECH_MIN_MS) speechHeard = true
        } else if (speechHeard) {
            silenceMs += durationMs
        }
        if (speechHeard && silenceMs >= SILENCE_TO_STOP_MS) {
            fired = true
            return true
        }
        return false
    }

    // Judged against the floor before this chunk moves it.
    private fun isSpeech(rms: Float): Boolean =
        noiseFloor >= 0f && rms >= SPEECH_MIN_RMS && rms >= noiseFloor * SPEECH_OVER_NOISE

    private fun updateNoiseFloor(rms: Float, durationMs: Long, holdsFloor: Boolean) {
        noiseFloor = when {
            // The first chunk sets the floor: noise already there when the dictation starts is never speech.
            noiseFloor < 0f -> rms
            rms <= noiseFloor -> rms
            holdsFloor -> noiseFloor
            else -> noiseFloor + (rms - noiseFloor) * (durationMs.toFloat() / NOISE_FLOOR_RISE_MS).coerceAtMost(1f)
        }.coerceAtLeast(NOISE_FLOOR_MIN_RMS)
    }

    /**
     * Keeps the opening's levels until the floor first falls, then looks among them for
     * [SPEECH_MIN_MS] in a row of speech against the new floor.
     */
    private fun judgeOpening(rms: Float, durationMs: Long, floorFell: Boolean) {
        if (openingJudged) return
        if (floorFell) {
            openingJudged = true
            var runMs = 0L
            for ((level, ms) in opening) {
                runMs = if (level >= SPEECH_MIN_RMS && level >= noiseFloor * SPEECH_OVER_NOISE) runMs + ms else 0L
                if (runMs >= SPEECH_MIN_MS) speechHeard = true
            }
            opening.clear()
            return
        }
        opening += rms to durationMs
        openingMs += durationMs
        // A floor that has not fallen by then is a steady noise from the start, never speech.
        if (openingMs >= OPENING_MAX_MS) {
            openingJudged = true
            opening.clear()
        }
    }

    companion object {
        /** Continuous silence after speech that stops the dictation (Pierre, 14/12: about 2 s). */
        const val SILENCE_TO_STOP_MS = 2_000L

        /** Below this RMS (about -42 dBFS) a chunk is never speech, whatever the floor. */
        const val SPEECH_MIN_RMS = 0.008f

        /** A chunk is speech when its RMS is this many times the noise floor (about +9.5 dB). */
        const val SPEECH_OVER_NOISE = 3f

        /** Speech in a row before the dictation counts as having heard speech: two read chunks. */
        const val SPEECH_MIN_MS = 150L

        /** Time constant of the floor's rise toward louder non-speech audio; it falls to quieter audio at once. */
        const val NOISE_FLOOR_RISE_MS = 20_000L

        /**
         * Speech in a row for which the floor does not move. Past it, the "speech" is a steady noise that
         * started after the dictation, and the floor rises toward it.
         */
        const val SPEECH_HOLDS_FLOOR_MS = 20_000L

        /** How long the opening's levels are kept for a second judgement (see the class doc). */
        const val OPENING_MAX_MS = 10_000L

        /** The floor never goes below this, so digital silence does not make any sound pass for speech. */
        const val NOISE_FLOOR_MIN_RMS = 0.0005f

        /** The user setting: off when unset. */
        fun isEnabled(prefs: Preferences): Boolean = prefs[PreferenceKeys.SILENCE_AUTO_STOP] == true

        fun rms(samples: FloatArray, count: Int = samples.size): Float {
            if (count <= 0) return 0f
            var sumSquares = 0.0
            for (i in 0 until count) sumSquares += samples[i] * samples[i]
            return sqrt(sumSquares / count).toFloat()
        }
    }
}
