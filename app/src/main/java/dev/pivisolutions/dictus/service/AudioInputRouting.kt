package dev.pivisolutions.dictus.service

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecord
import timber.log.Timber

/** Privacy-safe input metadata used by the deterministic routing policy. */
internal data class AudioInputDescriptor(
    val id: Int,
    val type: Int,
)

/** Recorder-specific bridge around Android's audio-device APIs. */
internal interface AudioInputRouteBackend {
    fun availableInputs(): List<AudioInputDescriptor>

    fun preferInput(deviceId: Int): Boolean
}

internal enum class AudioInputRouteResult {
    BuiltInMicPreferenceAccepted,
    NoBuiltInMic,
    PreferenceRejected,
}

/**
 * What one dictation asks Android for (#25).
 *
 * @property inputDeviceId the microphone to record from; null leaves the choice to Android.
 * @property focusGain the `AudioManager.AUDIOFOCUS_*` gain to request while recording.
 */
internal data class DictationAudioRoute(
    val inputDeviceId: Int?,
    val focusGain: Int,
)

/**
 * The route of a dictation, given the connected [inputs]. It depends on nothing else.
 *
 * The phone's microphone is chosen whatever is connected. Recording from Bluetooth earphones needs
 * SCO, which drops their music to call quality and hands their buttons to the call (dictus-ios #85).
 * A wired headset's microphone is skipped too, unlike iOS Automatic: the text must not depend on the
 * accessory (Pierre, 2026-12-09, #494).
 *
 * Other apps are asked to play quieter, not to stop: iOS `.duckOthers`.
 */
internal fun dictationAudioRoute(inputs: List<AudioInputDescriptor>) = DictationAudioRoute(
    inputDeviceId = inputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }?.id,
    focusGain = AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
)

/**
 * Asks [backend] for the microphone of [route]. The preference belongs to the recorder and goes away
 * with it, so there is nothing to restore after the dictation.
 */
internal fun requestInput(backend: AudioInputRouteBackend, route: DictationAudioRoute): AudioInputRouteResult = when {
    route.inputDeviceId == null -> AudioInputRouteResult.NoBuiltInMic
    backend.preferInput(route.inputDeviceId) -> AudioInputRouteResult.BuiltInMicPreferenceAccepted
    else -> AudioInputRouteResult.PreferenceRejected
}

internal class AndroidAudioInputRouteBackend(
    private val audioManager: AudioManager,
    private val recorder: AudioRecord,
) : AudioInputRouteBackend {

    override fun availableInputs(): List<AudioInputDescriptor> = runCatching {
        audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .filter(AudioDeviceInfo::isSource)
            .map { device -> AudioInputDescriptor(id = device.id, type = device.type) }
    }.onFailure {
        Timber.w("Unable to enumerate audio inputs; using platform routing")
    }.getOrDefault(emptyList())

    override fun preferInput(deviceId: Int): Boolean = runCatching {
        val device = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .firstOrNull { candidate -> candidate.isSource && candidate.id == deviceId }
            ?: return false
        recorder.setPreferredDevice(device)
    }.onFailure {
        Timber.w("Built-in microphone preference rejected; using platform routing")
    }.getOrDefault(false)
}
