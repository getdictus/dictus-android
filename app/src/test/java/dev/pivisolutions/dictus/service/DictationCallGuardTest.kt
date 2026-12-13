package dev.pivisolutions.dictus.service

import android.media.AudioManager
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.service.DictationSource
import dev.pivisolutions.dictus.core.service.DictationState
import dev.pivisolutions.dictus.service.DictationCallGuard.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DictationCallGuardTest {

    private val minimum = RecordingDurationPolicy.MINIMUM_SAMPLE_COUNT
    private val recording = DictationState.Recording(DictationSource.KEYBOARD)

    @Test
    fun `a call during a recording stops it and transcribes what was captured`() {
        assertEquals(Decision.TRANSCRIBE_CAPTURED, DictationCallGuard.decide(true, recording, minimum * 4))
    }

    @Test
    fun `a clip of exactly the minimum is transcribed`() {
        assertEquals(Decision.TRANSCRIBE_CAPTURED, DictationCallGuard.decide(true, recording, minimum))
    }

    @Test
    fun `a recording too short for a transcription ends on the no words notice`() {
        assertEquals(Decision.DISCARD_TOO_SHORT, DictationCallGuard.decide(true, recording, minimum - 1))
        assertEquals(Decision.DISCARD_TOO_SHORT, DictationCallGuard.decide(true, recording, 0))
    }

    @Test
    fun `an app recording gets the same decision`() {
        val app = DictationState.Recording(DictationSource.APP)

        assertEquals(Decision.TRANSCRIBE_CAPTURED, DictationCallGuard.decide(true, app, minimum))
    }

    @Test
    fun `a call during a transcription lets it finish`() {
        assertEquals(Decision.LET_TRANSCRIPTION_FINISH, DictationCallGuard.decide(true, DictationState.Transcribing, 0))
    }

    @Test
    fun `a call with no dictation stops nothing`() {
        assertEquals(Decision.NOTHING_TO_STOP, DictationCallGuard.decide(true, DictationState.Idle, 0))
    }

    @Test
    fun `with the switch off a call changes nothing`() {
        assertEquals(Decision.IGNORE, DictationCallGuard.decide(false, recording, minimum * 4))
        assertEquals(Decision.IGNORE, DictationCallGuard.decide(false, recording, 0))
        assertEquals(Decision.IGNORE, DictationCallGuard.decide(false, DictationState.Transcribing, 0))
    }

    @Test
    fun `ringing, carrier and VoIP calls hold the microphone`() {
        assertTrue(DictationCallGuard.isCallMode(AudioManager.MODE_RINGTONE))
        assertTrue(DictationCallGuard.isCallMode(AudioManager.MODE_IN_CALL))
        assertTrue(DictationCallGuard.isCallMode(AudioManager.MODE_IN_COMMUNICATION))
        assertFalse(DictationCallGuard.isCallMode(AudioManager.MODE_NORMAL))
        assertFalse(DictationCallGuard.isCallMode(AudioManager.MODE_INVALID))
        assertFalse(DictationCallGuard.isCallMode(AudioManager.MODE_CURRENT))
    }

    @Test
    fun `a start during a call is refused only with the switch on`() {
        assertTrue(DictationCallGuard.refusesStart(enabled = true, audioMode = AudioManager.MODE_IN_CALL))
        assertFalse(DictationCallGuard.refusesStart(enabled = false, audioMode = AudioManager.MODE_IN_CALL))
        assertFalse(DictationCallGuard.refusesStart(enabled = true, audioMode = AudioManager.MODE_NORMAL))
    }

    @Test
    fun `the switch is off when unset`() {
        assertFalse(DictationCallGuard.isEnabled(debuggable = true, prefs = emptyPreferences()))
    }

    @Test
    fun `the switch acts in a debuggable build only`() {
        val on = preferencesOf(PreferenceKeys.DEBUG_DICTATION_CALL_GUARD to true)

        assertTrue(DictationCallGuard.isEnabled(debuggable = true, prefs = on))
        assertFalse(DictationCallGuard.isEnabled(debuggable = false, prefs = on))
    }
}
