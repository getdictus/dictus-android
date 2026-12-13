package dev.pivisolutions.dictus.service

import android.media.AudioManager
import androidx.datastore.preferences.core.Preferences
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.service.DictationState

/**
 * What a phone call does to a dictation (#523), after iOS develop 9aaac5d3.
 *
 * iOS refuses a start while a call holds the microphone (`UnifiedAudioEngine.refuseIfACallHoldsTheMicrophone`)
 * and, when a call interrupts a dictation, applies `InterruptedDictationPolicy`: a recording stops as if the
 * user had tapped stop and what was captured is transcribed, a transcription already running finishes, and
 * the recording is never resumed after the call. This is the same rule, testable without a phone.
 *
 * WHY the audio mode and no telephony API: `AudioManager.getMode()` needs no permission, and it covers what
 * holds the microphone, a ringing or live carrier call and a VoIP call (`MODE_IN_COMMUNICATION`), as
 * CallKit does on iOS. `TelephonyManager` would need `READ_PHONE_STATE` and sees carrier calls only.
 */
object DictationCallGuard {

    /** The answer to a call that arrives during a dictation. The name is the log token. */
    enum class Decision {
        /** The switch is off: the call changes nothing, as before #523. */
        IGNORE,

        /** Stop as the user's ✓ would, and transcribe what was captured. */
        TRANSCRIBE_CAPTURED,

        /** Too little was captured: the same ✓ stop, which ends on the « no words » notice. */
        DISCARD_TOO_SHORT,

        /** The audio is already collected; the transcription does not need the microphone. */
        LET_TRANSCRIPTION_FINISH,

        /** No dictation is running. */
        NOTHING_TO_STOP,
    }

    /**
     * The debug switch [PreferenceKeys.DEBUG_DICTATION_CALL_GUARD]: off when unset, and off in a build
     * that is not debuggable, until Pierre has tried it with a real call.
     */
    fun isEnabled(debuggable: Boolean, prefs: Preferences): Boolean =
        debuggable && prefs[PreferenceKeys.DEBUG_DICTATION_CALL_GUARD] == true

    /**
     * True for an audio mode in which a call holds the microphone: ringing, in a carrier call, in a VoIP
     * call, screening or redirecting one. Every mode above [AudioManager.MODE_NORMAL] is one of those;
     * below it are only the `INVALID` and `CURRENT` markers.
     */
    fun isCallMode(audioMode: Int): Boolean = audioMode > AudioManager.MODE_NORMAL

    /** True when a start must be refused, with iOS's sentence. */
    fun refusesStart(enabled: Boolean, audioMode: Int): Boolean = enabled && isCallMode(audioMode)

    /**
     * The decision for a dictation in [state] when a call arrives.
     *
     * WHY the recording is ended, never paused: restarting the microphone after a call, behind the user's
     * back, is the one thing worse than losing the audio (iOS `InterruptedDictationPolicy`).
     *
     * @param capturedSamples the samples the capture holds; a clip of exactly the minimum is transcribed.
     */
    fun decide(enabled: Boolean, state: DictationState, capturedSamples: Int): Decision {
        if (!enabled) return Decision.IGNORE
        return when (state) {
            is DictationState.Recording ->
                if (RecordingDurationPolicy.canTranscribe(capturedSamples)) {
                    Decision.TRANSCRIBE_CAPTURED
                } else {
                    Decision.DISCARD_TOO_SHORT
                }
            DictationState.Transcribing -> Decision.LET_TRANSCRIPTION_FINISH
            DictationState.Idle -> Decision.NOTHING_TO_STOP
        }
    }
}
