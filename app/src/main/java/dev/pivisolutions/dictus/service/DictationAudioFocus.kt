package dev.pivisolutions.dictus.service

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import timber.log.Timber

/** Platform side of [DictationAudioFocus]: one focus request and its abandon. */
interface AudioFocusBackend {
    /** Request the `AudioManager.AUDIOFOCUS_*` [gain]; true when Android granted it. */
    fun request(gain: Int): Boolean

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
    fun acquire(gain: Int): Boolean {
        if (!held) held = backend.request(gain)
        return held
    }

    /** Abandon the focus if this capture holds it. Safe to call more than once. */
    fun release() {
        if (!held) return
        held = false
        backend.abandon()
        Timber.d("Dictation audio focus given back")
    }
}

internal class AndroidAudioFocusBackend(private val audioManager: AudioManager) : AudioFocusBackend {

    private var focusRequest: AudioFocusRequest? = null

    private fun buildRequest(gain: Int) = AudioFocusRequest.Builder(gain)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        // A call or another app taking the focus mid-dictation: logged only, the capture goes on.
        .setOnAudioFocusChangeListener { change -> Timber.d("Dictation audio focus changed: %d", change) }
        .build()

    override fun request(gain: Int): Boolean = runCatching {
        val request = buildRequest(gain).also { focusRequest = it }
        audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }.onFailure {
        Timber.w("Dictation audio focus request failed; other audio left as is")
    }.getOrDefault(false)

    override fun abandon() {
        val request = focusRequest ?: return
        focusRequest = null
        runCatching { audioManager.abandonAudioFocusRequest(request) }
            .onFailure { Timber.w("Dictation audio focus abandon failed") }
    }
}
