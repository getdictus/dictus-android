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
 * follows the quietest audio at once and rises slowly ([NOISE_FLOOR_RISE_MS]), so a steady noise
 * becomes the floor within seconds while the dips between words keep it low during speech.
 * A chunk is speech only when it is both above [SPEECH_MIN_RMS] and [SPEECH_OVER_NOISE] times
 * louder than the floor.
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
        updateNoiseFloor(rms, durationMs)

        if (speech) {
            speechRunMs += durationMs
            silenceMs = 0L
            if (speechRunMs >= SPEECH_MIN_MS) speechHeard = true
        } else {
            speechRunMs = 0L
            if (speechHeard) silenceMs += durationMs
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

    private fun updateNoiseFloor(rms: Float, durationMs: Long) {
        noiseFloor = when {
            // The first chunk sets the floor: noise already there when the dictation starts is never speech.
            noiseFloor < 0f -> rms
            rms <= noiseFloor -> rms
            else -> noiseFloor + (rms - noiseFloor) * (durationMs.toFloat() / NOISE_FLOOR_RISE_MS).coerceAtMost(1f)
        }.coerceAtLeast(NOISE_FLOOR_MIN_RMS)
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

        /**
         * Time constant of the floor's rise toward louder audio; it falls to quieter audio at once. Slow,
         * so that even several seconds of speech without a pause never rise it to the voice's level.
         */
        const val NOISE_FLOOR_RISE_MS = 20_000L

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
