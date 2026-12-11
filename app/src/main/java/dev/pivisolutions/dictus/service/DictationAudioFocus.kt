package dev.pivisolutions.dictus.service

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.datastore.preferences.core.Preferences
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import timber.log.Timber

/** Platform side of [DictationAudioFocus]: one focus request and its abandon. */
interface AudioFocusBackend {
    /** True when Android granted the focus. */
    fun request(): Boolean

    fun abandon()
}

/**
 * Lowers other apps' audio while a dictation records, and gives it back when the capture ends (#25).
 *
 * iOS records under `.playAndRecord` with `.duckOthers` (`UnifiedAudioEngine.configureAudioSession`),
 * so music keeps playing, quieter, under a dictation. Android's equivalent is transient focus that
 * allows ducking: Android lowers a player that leaves ducking to the system, and an app that would
 * rather pause (a podcast) pauses and resumes once the focus is abandoned.
 *
 * WHY only while recording: iOS keeps its session active through the warm window, up to 10 min after
 * a dictation, and other apps stay ducked all that time. That is dictus-ios #809, a bug, not a
 * behaviour to port. Android keeps no warm session, so the focus follows the capture.
 *
 * Holding focus moves no route and opens no MediaSession: output stays where Android put it, and
 * media keys stay with the player.
 */
class DictationAudioFocus(private val backend: AudioFocusBackend) {
    private var held = false

    /** Request the focus once per capture; true while it is held. */
    fun acquire(): Boolean {
        if (!held) held = backend.request()
        return held
    }

    /** Abandon the focus if this capture holds it. Safe to call more than once. */
    fun release() {
        if (!held) return
        held = false
        backend.abandon()
    }

    companion object {
        /**
         * The debug switch [PreferenceKeys.DEBUG_DICTATION_AUDIO_FOCUS]: off when unset, and off in a
         * build that is not debuggable, until Pierre has tried it with Bluetooth earphones.
         */
        fun isEnabled(debuggable: Boolean, prefs: Preferences): Boolean =
            debuggable && prefs[PreferenceKeys.DEBUG_DICTATION_AUDIO_FOCUS] == true
    }
}

internal class AndroidAudioFocusBackend(private val audioManager: AudioManager) : AudioFocusBackend {

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        // A call or another app taking the focus mid-dictation: logged only, the capture goes on.
        .setOnAudioFocusChangeListener { change -> Timber.d("Dictation audio focus changed: %d", change) }
        .build()

    override fun request(): Boolean = runCatching {
        audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }.onFailure {
        Timber.w("Dictation audio focus request failed; other audio left as is")
    }.getOrDefault(false)

    override fun abandon() {
        runCatching { audioManager.abandonAudioFocusRequest(focusRequest) }
            .onFailure { Timber.w("Dictation audio focus abandon failed") }
    }
}
