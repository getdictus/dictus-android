package dev.pivisolutions.dictus.core.voicenotes

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.UUID

/** The queue on disk and its audio copies (#204). Robolectric for `org.json`. */
@RunWith(RobolectricTestRunner::class)
class VoiceNoteQueueStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun arrival(store: VoiceNoteQueueStore, at: Long): Pair<File, VoiceNote> {
        val incoming = store.incomingFile().apply { writeText("audio $at") }
        return incoming to VoiceNote(receivedAt = at, audioFileName = null, format = SharedAudioFormat.OGG, durationSeconds = 3)
    }

    @Test
    fun `admitted notes and their audio survive a restart, a transcript survives as written`() {
        val store = VoiceNoteQueueStore(folder.root)
        val note = store.admit(listOf(arrival(store, 1))).single()
        assertTrue(store.audioFile(note)!!.exists())
        store.mutate { it.complete(note.id, "Bonjour à tous") }

        val reopened = VoiceNoteQueueStore(folder.root)
        val stored = reopened.queue.value.notes.single()
        assertEquals("Bonjour à tous", stored.transcript)
        assertEquals(VoiceNoteState.Done, stored.state)
        assertEquals(3, stored.durationSeconds)
        // The transcript is in: the copy is gone.
        assertEquals(0, File(folder.root, "audio").listFiles()!!.size)
    }

    @Test
    fun `a note cut short by the process waits again on the next start`() {
        val store = VoiceNoteQueueStore(folder.root)
        val note = store.admit(listOf(arrival(store, 1))).single()
        store.mutate { queue -> queue.update(note.id) { it.copy(state = VoiceNoteState.Transcribing(0.4)) } }
        assertFalse(store.delete(note.id))

        assertEquals(VoiceNoteState.Waiting, VoiceNoteQueueStore(folder.root).queue.value.notes.single().state)
    }

    @Test
    fun `a copy left in incoming by a crash is deleted, an unreadable queue is empty`() {
        val store = VoiceNoteQueueStore(folder.root)
        val (orphan, _) = arrival(store, 1)
        File(folder.root, "queue.json").writeText("{not json")

        val reopened = VoiceNoteQueueStore(folder.root)
        assertFalse(orphan.exists())
        assertTrue(reopened.queue.value.notes.isEmpty())
    }

    @Test
    fun `deleting a note deletes its audio`() {
        val store = VoiceNoteQueueStore(folder.root)
        val note = store.admit(listOf(arrival(store, 1))).single()
        assertTrue(store.delete(note.id))
        assertFalse(store.audioFile(note)!!.exists())
    }

    @Test
    fun `audio no note refers to is deleted when the store opens`() {
        val store = VoiceNoteQueueStore(folder.root)
        val note = store.admit(listOf(arrival(store, 1))).single()
        val orphan = File(folder.root, "audio/left-by-a-crash.ogg").apply { writeText("x") }

        VoiceNoteQueueStore(folder.root)
        assertFalse(orphan.exists())
        assertTrue(store.audioFile(note)!!.exists())
    }

    // --- A retried note keeps why it failed (#598) ---------------------------------------------

    @Test
    fun `the failure a note was put back from survives a restart, and goes with the new try`() {
        val store = VoiceNoteQueueStore(folder.root)
        val note = store.admit(listOf(arrival(store, 1))).single()
        store.mutate { it.fail(note.id, VoiceNoteFailure.TRANSCRIPTION_FAILED).retry(note.id) }

        val reopened = VoiceNoteQueueStore(folder.root)
        assertEquals(reopened.queue.value, store.queue.value)
        assertEquals(VoiceNoteFailure.TRANSCRIPTION_FAILED, reopened.queue.value.note(note.id)!!.retriedAfter)

        reopened.mutate { it.complete(note.id, "Bonjour") }
        assertEquals(null, VoiceNoteQueueStore(folder.root).queue.value.note(note.id)!!.retriedAfter)
    }

    /**
     * Going back to the previous version must not lose a retried note. [readAsBefore] is the reader
     * of develop at 8edb891f, copied: it knows neither `retriedAfter` nor a failure on a waiting note.
     */
    @Test
    fun `the previous version's reader takes the file, a retried note as a plain waiting one`() {
        val store = VoiceNoteQueueStore(folder.root)
        val retried = store.admit(listOf(arrival(store, 1))).single()
        val failed = store.admit(listOf(arrival(store, 2))).single()
        val running = store.admit(listOf(arrival(store, 3))).single()
        store.mutate { queue ->
            listOf(retried, failed, running).fold(queue) { all, it -> all.fail(it.id, VoiceNoteFailure.TRANSCRIPTION_FAILED) }
                .retry(retried.id).retry(running.id)
                .update(running.id) { it.copy(state = VoiceNoteState.Transcribing(0.5)) }
        }
        val json = File(folder.root, "queue.json").readText()

        assertEquals(store.queue.value.notes.map { it.copy(retriedAfter = null) }, readAsBefore(json))
        // No key the previous version does not write.
        val keys = JSONArray(json).let { all -> (0 until all.length()).flatMapTo(HashSet()) { all.getJSONObject(it).keys().asSequence() } }
        assertEquals(
            setOf("id", "receivedAt", "audioFileName", "format", "durationSeconds", "state", "progress", "failure", "transcript"),
            keys,
        )
    }

    private fun readAsBefore(json: String): List<VoiceNote> {
        val array = JSONArray(json)
        fun JSONObject.optStringOrNull(name: String): String? = if (isNull(name)) null else optString(name)
        return VoiceNoteQueue().add(
            (0 until array.length()).mapNotNull { index ->
                val item = array.getJSONObject(index)
                val format = SharedAudioFormat.entries.firstOrNull { it.name == item.optString("format") }
                    ?: return@mapNotNull null
                VoiceNote(
                    id = UUID.fromString(item.getString("id")),
                    receivedAt = item.getLong("receivedAt"),
                    audioFileName = item.optStringOrNull("audioFileName"),
                    format = format,
                    durationSeconds = if (item.isNull("durationSeconds")) null else item.getInt("durationSeconds"),
                    state = when (item.optString("state")) {
                        "transcribing" -> VoiceNoteState.Transcribing(item.optDouble("progress", 0.0))
                        "done" -> VoiceNoteState.Done
                        "failed" -> VoiceNoteState.Failed(VoiceNoteFailure.fromName(item.optStringOrNull("failure")))
                        else -> VoiceNoteState.Waiting
                    },
                    transcript = item.optStringOrNull("transcript"),
                )
            },
        ).notes
    }
}
