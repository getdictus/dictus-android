package dev.pivisolutions.dictus.service

import android.media.AudioDeviceInfo
import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioInputRoutingTest {

    private val phoneMic = AudioInputDescriptor(id = 20, type = AudioDeviceInfo.TYPE_BUILTIN_MIC)
    private val bluetoothSco = AudioInputDescriptor(id = 10, type = AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
    private val bluetoothLe = AudioInputDescriptor(id = 11, type = AudioDeviceInfo.TYPE_BLE_HEADSET)
    private val wiredHeadset = AudioInputDescriptor(id = 30, type = AudioDeviceInfo.TYPE_WIRED_HEADSET)
    private val usbHeadset = AudioInputDescriptor(id = 31, type = AudioDeviceInfo.TYPE_USB_HEADSET)

    @Test
    fun `the phone microphone and ducking are chosen whatever is connected`() {
        val scenarios = mapOf(
            "no headset" to listOf(phoneMic),
            "bluetooth earbuds" to listOf(bluetoothSco, phoneMic),
            "bluetooth LE earbuds" to listOf(bluetoothLe, phoneMic),
            "wired headset" to listOf(wiredHeadset, phoneMic),
            "usb headset" to listOf(usbHeadset, phoneMic),
            "bluetooth and wired" to listOf(bluetoothSco, wiredHeadset, phoneMic),
        )

        scenarios.forEach { (name, inputs) ->
            assertEquals(
                name,
                DictationAudioRoute(
                    inputDeviceId = phoneMic.id,
                    focusGain = AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
                ),
                dictationAudioRoute(inputs),
            )
        }
    }

    @Test
    fun `without a phone microphone Android picks the input and music still ducks`() {
        val expected = DictationAudioRoute(
            inputDeviceId = null,
            focusGain = AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
        )

        assertEquals(expected, dictationAudioRoute(listOf(bluetoothSco, wiredHeadset)))
        assertEquals(expected, dictationAudioRoute(emptyList()))
    }

    @Test
    fun `the recorder is asked for the chosen microphone`() {
        val backend = FakeAudioInputRouteBackend()

        val result = requestInput(backend, dictationAudioRoute(listOf(bluetoothSco, phoneMic)))

        assertEquals(AudioInputRouteResult.BuiltInMicPreferenceAccepted, result)
        assertEquals(listOf(phoneMic.id), backend.preferredDeviceIds)
    }

    @Test
    fun `the recorder is asked for nothing when no microphone is chosen`() {
        val backend = FakeAudioInputRouteBackend()

        val result = requestInput(backend, dictationAudioRoute(listOf(bluetoothSco)))

        assertEquals(AudioInputRouteResult.NoBuiltInMic, result)
        assertEquals(emptyList<Int>(), backend.preferredDeviceIds)
    }

    @Test
    fun `a refused preference is reported and leaves Android's routing`() {
        val backend = FakeAudioInputRouteBackend(acceptsPreference = false)

        val result = requestInput(backend, dictationAudioRoute(listOf(phoneMic)))

        assertEquals(AudioInputRouteResult.PreferenceRejected, result)
    }

    private class FakeAudioInputRouteBackend(
        private val acceptsPreference: Boolean = true,
    ) : AudioInputRouteBackend {
        val preferredDeviceIds = mutableListOf<Int>()

        override fun availableInputs(): List<AudioInputDescriptor> = emptyList()

        override fun preferInput(deviceId: Int): Boolean {
            preferredDeviceIds += deviceId
            return acceptsPreference
        }
    }
}
