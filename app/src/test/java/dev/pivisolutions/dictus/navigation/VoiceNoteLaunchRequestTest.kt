package dev.pivisolutions.dictus.navigation

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** « Ouvrir dans Dictus » opens its note in the first History only (#428). */
class VoiceNoteLaunchRequestTest {

    private val saverScope = SaverScope { true }

    @Test
    fun `the first History gets the note, a later visit gets the list`() {
        val request = VoiceNoteLaunchRequest("note-a")

        assertEquals("note-a", request.take())
        assertNull(request.take())
    }

    @Test
    fun `a rotation after the note was handed out does not hand it out again`() {
        val request = VoiceNoteLaunchRequest("note-a")
        request.take()

        val saved = with(VoiceNoteLaunchRequest.Saver) { saverScope.save(request) }!!
        assertNull(VoiceNoteLaunchRequest.Saver.restore(saved)!!.take())
    }

    @Test
    fun `a rotation before the History opened keeps the request`() {
        val saved = with(VoiceNoteLaunchRequest.Saver) { saverScope.save(VoiceNoteLaunchRequest("note-a")) }!!

        assertEquals("note-a", VoiceNoteLaunchRequest.Saver.restore(saved)!!.take())
    }
}
