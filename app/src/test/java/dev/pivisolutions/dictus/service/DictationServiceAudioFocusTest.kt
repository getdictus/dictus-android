package dev.pivisolutions.dictus.service

import android.Manifest
import android.app.Application
import android.content.Intent
import android.media.AudioManager
import android.media.AudioRecord
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.pivisolutions.dictus.core.service.DictationSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowAudioRecord

/** The real service, with no preference set: what a user's music goes through (#25). */
@RunWith(RobolectricTestRunner::class)
class DictationServiceAudioFocusTest {

    private lateinit var controller: ServiceController<DictationService>
    private val service get() = controller.get()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val audioManager = app.getSystemService(AudioManager::class.java)

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        ShadowAudioRecord.setSourceProvider { record ->
            object : ShadowAudioRecord.AudioRecordSource {
                override fun readInFloatArray(audioData: FloatArray, offsetInFloats: Int, sizeInFloats: Int, isBlocking: Boolean): Int {
                    if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) return AudioRecord.ERROR_INVALID_OPERATION
                    Thread.sleep(10)
                    return sizeInFloats
                }
            }
        }
        controller = Robolectric.buildService(DictationService::class.java).create()
    }

    @After
    fun tearDown() {
        controller.destroy()
        ShadowAudioRecord.clearSource()
    }

    @Test
    fun `a keyboard dictation ducks other apps and gives the focus back when it is cancelled`() =
        ducksUntilTheEnd(DictationSource.KEYBOARD) { service.cancelRecording() }

    @Test
    fun `an app dictation ducks other apps and gives the focus back when it stops`() =
        ducksUntilTheEnd(DictationSource.APP) { service.stopRecording() }

    private fun ducksUntilTheEnd(source: DictationSource, end: () -> Unit) {
        assertTrue(service.startRecording(source))
        controller.withIntent(Intent(DictationService.ACTION_START)).startCommand(0, 1)
        shadowOf(Looper.getMainLooper()).idle()

        val request = shadowOf(audioManager).lastAudioFocusRequest.audioFocusRequest
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, request.focusGain)
        assertNull(shadowOf(audioManager).lastAbandonedAudioFocusRequest)

        end()

        assertSame(request, shadowOf(audioManager).lastAbandonedAudioFocusRequest)
        assertEquals(AudioManager.MODE_NORMAL, audioManager.mode)
        assertFalse(audioManager.isBluetoothScoOn)
    }
}
