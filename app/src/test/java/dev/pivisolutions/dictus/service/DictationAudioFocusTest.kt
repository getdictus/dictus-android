package dev.pivisolutions.dictus.service

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DictationAudioFocusTest {

    @Test
    fun `a capture requests the focus once and abandons it once`() {
        val backend = FakeAudioFocusBackend(grants = true)
        val focus = DictationAudioFocus(backend)

        assertTrue(focus.acquire())
        assertTrue(focus.acquire())
        focus.release()
        focus.release()

        assertEquals(listOf("request", "abandon"), backend.calls)
    }

    @Test
    fun `a denied request leaves nothing to abandon`() {
        val backend = FakeAudioFocusBackend(grants = false)
        val focus = DictationAudioFocus(backend)

        assertFalse(focus.acquire())
        focus.release()

        assertEquals(listOf("request"), backend.calls)
    }

    @Test
    fun `a release with no capture started does nothing`() {
        val backend = FakeAudioFocusBackend(grants = true)

        DictationAudioFocus(backend).release()

        assertEquals(emptyList<String>(), backend.calls)
    }

    @Test
    fun `the next capture requests the focus again`() {
        val backend = FakeAudioFocusBackend(grants = true)
        val focus = DictationAudioFocus(backend)

        focus.acquire()
        focus.release()
        focus.acquire()

        assertEquals(listOf("request", "abandon", "request"), backend.calls)
    }

    @Test
    fun `the focus is back when the capture hands over its samples, before any transcription`() {
        // Pierre, 2026-12-09: music comes back at the end of the capture, not of the transcription.
        // The service transcribes the samples stop() returns, so the abandon must already be done.
        val backend = FakeAudioFocusBackend(grants = true)
        val focus = DictationAudioFocus(backend)
        val capture = AudioCaptureManager(audioFocus = focus)
        focus.acquire()

        capture.stop()

        assertEquals(listOf("request", "abandon"), backend.calls)
    }

    @Test
    fun `a cancelled capture gives the focus back`() {
        val backend = FakeAudioFocusBackend(grants = true)
        val focus = DictationAudioFocus(backend)
        val capture = AudioCaptureManager(audioFocus = focus)
        focus.acquire()

        capture.cancel()

        assertEquals(listOf("request", "abandon"), backend.calls)
    }

    @Test
    fun `the switch is off when unset`() {
        assertFalse(DictationAudioFocus.isEnabled(debuggable = true, prefs = emptyPreferences()))
    }

    @Test
    fun `the switch acts in a debuggable build only`() {
        val on = preferencesOf(PreferenceKeys.DEBUG_DICTATION_AUDIO_FOCUS to true)

        assertTrue(DictationAudioFocus.isEnabled(debuggable = true, prefs = on))
        assertFalse(DictationAudioFocus.isEnabled(debuggable = false, prefs = on))
    }

    private class FakeAudioFocusBackend(private val grants: Boolean) : AudioFocusBackend {
        val calls = mutableListOf<String>()

        override fun request(): Boolean {
            calls += "request"
            return grants
        }

        override fun abandon() {
            calls += "abandon"
        }
    }
}
