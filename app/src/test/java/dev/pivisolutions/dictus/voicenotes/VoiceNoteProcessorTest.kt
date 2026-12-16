package dev.pivisolutions.dictus.voicenotes

import android.content.Context
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNote
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import dev.pivisolutions.dictus.core.voicenotes.SharedAudioDecoding
import dev.pivisolutions.dictus.core.voicenotes.SharedAudioFormat
import dev.pivisolutions.dictus.core.voicenotes.VoiceNote
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteDecodeException
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteFailure
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueueStore
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteState
import dev.pivisolutions.dictus.history.RoomTranscriptionHistoryRepository
import dev.pivisolutions.dictus.history.TranscriptionHistoryDatabase
import dev.pivisolutions.dictus.history.TranscriptionHistoryEntry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** The queue's run, iOS `VoiceNoteProcessor.transcribe` (#204), against a fake engine. */
@RunWith(RobolectricTestRunner::class)
class VoiceNoteProcessorTest {

    @get:Rule
    val folder = TemporaryFolder()

    // Apart from the queue's folder, which some tests make read-only.
    @get:Rule
    val keyboardFolder = TemporaryFolder()

    private val keyboard by lazy { KeyboardVoiceNoteStore(keyboardFolder.root, now = { 5_000 }) }

    /** What the notification saw, in order. */
    private val progress = mutableListOf<String>()
    private val notification = object : VoiceNoteProgress {
        override fun show() { progress += "show" }
        override fun hide() { progress += "hide" }
    }

    private val rate = SharedAudioDecoding.SAMPLE_RATE
    private val chunks = mutableListOf<Int>()
    private var answers: (Int) -> String? = { "partie ${it + 1}" }
    private var readings: (Int) -> VoiceNoteReading = { VoiceNoteReading("small-q5_1", "fr") }

    private val engine = object : VoiceNoteEngine {
        override suspend fun awaitNoDictation() = Unit
        override suspend fun transcribeChunk(samples: FloatArray): VoiceNoteChunk? {
            chunks += samples.size
            val index = chunks.size - 1
            return answers(index)?.let { VoiceNoteChunk(it, readings(index)) }
        }
    }

    private fun TestScope.processor(
        store: VoiceNoteQueueStore,
        entitled: Boolean = true,
        decode: (File) -> FloatArray = { FloatArray(100 * rate) { if (it % 2 == 0) 0.3f else -0.3f } },
        saveToHistory: suspend (VoiceNote, String, Long, VoiceNoteReading) -> TranscriptionHistoryEntry? = { _, _, _, _ -> null },
    ) = VoiceNoteProcessor(
        store, engine, mayTranscribe = { entitled }, decode = decode, saveToHistory = saveToHistory,
        keyboard = keyboard, progress = notification, scope = this, now = { 5_000 },
    )

    /** The row a history that takes the note would hold. */
    private fun row(note: VoiceNote, text: String, millis: Long, readWith: VoiceNoteReading) = TranscriptionHistoryEntry(
        id = 1, text = text, requestedLanguage = readWith.language, durationMillis = millis, modelKey = readWith.modelKey,
        provider = "WHISPER", createdAtEpochMillis = note.receivedAt, voiceNoteId = note.id.toString(),
    )

    private fun storeWithOneNote(): Pair<VoiceNoteQueueStore, VoiceNote> {
        val store = VoiceNoteQueueStore(folder.root)
        val incoming = store.incomingFile().apply { writeText("ogg") }
        val note = store.admit(listOf(incoming to VoiceNote(receivedAt = 1, audioFileName = null, format = SharedAudioFormat.OGG))).single()
        return store to note
    }

    @Test
    fun `a 100 s note goes through in chunks, joined with a space`() = runTest {
        val (store, note) = storeWithOneNote()
        processor(store).kick().join()

        // Cut just before 45 s and 90 s (a steady signal has no quieter place), then the 10 s tail.
        assertEquals(3, chunks.size)
        assertEquals(100 * rate, chunks.sum())
        val done = store.queue.value.note(note.id)!!
        assertEquals(VoiceNoteState.Done, done.state)
        assertEquals("partie 1 partie 2 partie 3", done.transcript)
        assertEquals(100, done.durationSeconds)
    }

    @Test
    fun `a finished note is offered to the keyboard with its facts, once it is durable`() = runTest {
        val (store, note) = storeWithOneNote()
        processor(store, saveToHistory = ::row).kick().join()

        assertEquals(
            listOf(
                KeyboardVoiceNote(
                    id = note.id.toString(), transcript = "partie 1 partie 2 partie 3", sharedAt = 1, transcribedAt = 5_000,
                    language = "fr", durationSeconds = 100, inHistory = true,
                ),
            ),
            keyboard.pending(),
        )
    }

    @Test
    fun `a note the queue keeps reaches the keyboard too, a failed one does not`() = runTest {
        val (store, note) = storeWithOneNote()
        processor(store).kick().join()
        assertEquals(listOf(note.id.toString() to false), keyboard.pending().map { it.id to it.inHistory })

        val (other, failed) = storeWithOneNote()
        answers = { "" }
        processor(other).kick().join()
        assertTrue(keyboard.pending().none { it.id == failed.id.toString() })
    }

    @Test
    fun `the notification shows during the run and is removed when it succeeds`() = runTest {
        val (store, _) = storeWithOneNote()
        processor(store).kick().join()
        assertEquals(listOf("show", "hide"), progress)
    }

    @Test
    fun `the notification is removed when the note fails`() = runTest {
        val (store, note) = storeWithOneNote()
        answers = { null }
        processor(store).kick().join()
        assertEquals(VoiceNoteState.Failed(VoiceNoteFailure.TRANSCRIPTION_FAILED), store.queue.value.note(note.id)!!.state)
        assertEquals(listOf("show", "hide"), progress)
    }

    @Test
    fun `the notification is removed when the run is cancelled`() = runTest {
        val (store, _) = storeWithOneNote()
        val stuck = CompletableDeferred<Unit>()
        val blocking = object : VoiceNoteEngine {
            override suspend fun awaitNoDictation() = stuck.await()
            override suspend fun transcribeChunk(samples: FloatArray): VoiceNoteChunk? = null
        }
        val run = VoiceNoteProcessor(
            store, blocking, mayTranscribe = { true }, decode = { FloatArray(rate) }, saveToHistory = { _, _, _, _ -> null },
            keyboard = keyboard, progress = notification, scope = this,
        ).kick()
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("show"), progress)

        run.cancel()
        run.join()
        assertEquals(listOf("show", "hide"), progress)
    }

    @Test
    fun `no notification when nothing can be transcribed`() = runTest {
        val (store, _) = storeWithOneNote()
        processor(store, entitled = false).kick().join()
        processor(VoiceNoteQueueStore(keyboardFolder.newFolder())).kick().join()
        assertEquals(emptyList<String>(), progress)
    }

    @Test
    fun `the keyboard offers the text the history holds, a row kept from an earlier pass included`() = runTest {
        val (store, note) = storeWithOneNote()
        // The first pass's row, read in English by another model, before its queue write failed.
        processor(store, saveToHistory = { n, _, millis, _ -> row(n, "premier passage", millis, VoiceNoteReading("tiny", "en")) })
            .kick().join()

        val offered = keyboard.state.value.notes.single()
        assertEquals("premier passage", offered.transcript)
        assertEquals("en", offered.language)
    }

    @Test
    fun `a note the history takes leaves the queue with its audio`() = runTest {
        val (store, note) = storeWithOneNote()
        val saved = mutableListOf<Triple<VoiceNote, String, Long>>()
        processor(store, saveToHistory = { n, text, millis, r -> saved += Triple(n, text, millis); row(n, text, millis, r) }).kick().join()

        assertEquals(listOf(Triple(note.id, "partie 1 partie 2 partie 3", 100_000L)), saved.map { Triple(it.first.id, it.second, it.third) })
        assertNull(store.queue.value.note(note.id))
        assertFalse(store.audioFile(note)!!.exists())
    }

    @Test
    fun `a note the history does not take stays in the queue, done, as before`() = runTest {
        val (store, note) = storeWithOneNote()
        processor(store, saveToHistory = { _, _, _, _ -> null }).kick().join()

        val done = store.queue.value.note(note.id)!!
        assertEquals(VoiceNoteState.Done, done.state)
        assertEquals("partie 1 partie 2 partie 3", done.transcript)
    }

    @Test
    fun `a silent chunk is skipped, a silent note has no words`() = runTest {
        val (store, note) = storeWithOneNote()
        answers = { "" }
        processor(store).kick().join()
        assertEquals(VoiceNoteState.Failed(VoiceNoteFailure.NO_SPEECH), store.queue.value.note(note.id)!!.state)
    }

    @Test
    fun `an engine failure keeps the audio for a retry, which then succeeds`() = runTest {
        val (store, note) = storeWithOneNote()
        answers = { null }
        val processor = processor(store)
        processor.kick().join()
        val failed = store.queue.value.note(note.id)!!
        assertEquals(VoiceNoteState.Failed(VoiceNoteFailure.TRANSCRIPTION_FAILED), failed.state)
        assertNotNull(store.audioFile(failed))

        answers = { "ok" }
        processor.retry(failed)
        processor.kick().join()
        assertEquals(VoiceNoteState.Done, store.queue.value.note(note.id)!!.state)
    }

    @Test
    fun `a decode refusal names the failure`() = runTest {
        val (store, note) = storeWithOneNote()
        processor(store, decode = { throw VoiceNoteDecodeException.TooLong(700) }).kick().join()
        assertEquals(VoiceNoteState.Failed(VoiceNoteFailure.TOO_LONG), store.queue.value.note(note.id)!!.state)
    }

    @Test
    fun `without the entitlement the note keeps waiting`() = runTest {
        val (store, note) = storeWithOneNote()
        processor(store, entitled = false).kick().join()
        assertEquals(VoiceNoteState.Waiting, store.queue.value.note(note.id)!!.state)
        assertEquals(emptyList<Int>(), chunks)
    }

    @Test
    fun `a note left transcribing by a run whose write failed waits again at the next run`() = runTest {
        val (store, note) = storeWithOneNote()
        store.mutate { queue -> queue.update(note.id) { it.copy(state = VoiceNoteState.Transcribing(0.5)) } }
        processor(store).kick().join()
        assertEquals(VoiceNoteState.Done, store.queue.value.note(note.id)!!.state)
    }

    @Test
    fun `when the queue cannot be written the run stops instead of looping on the same note`() = runTest {
        val (store, note) = storeWithOneNote()
        folder.root.setWritable(false)
        try {
            processor(store).kick().join()
        } finally {
            folder.root.setWritable(true)
        }
        assertEquals(VoiceNoteState.Waiting, store.queue.value.note(note.id)!!.state)
        assertEquals(emptyList<Int>(), chunks)
    }

    @Test
    fun `the history gets the model and language of the chunk that read last, as iOS keeps its policy`() = runTest {
        val (store, _) = storeWithOneNote()
        // The language switched to English while the second chunk was read.
        readings = { if (it == 0) VoiceNoteReading("small-q5_1", "fr") else VoiceNoteReading("small-q5_1", "en") }
        val read = mutableListOf<VoiceNoteReading>()
        processor(store, saveToHistory = { n, text, millis, readWith -> read += readWith; row(n, text, millis, readWith) }).kick().join()

        assertEquals(listOf(VoiceNoteReading("small-q5_1", "en")), read)
    }

    @Test
    fun `a length just under a half second reads the same in the queue and in the history`() = runTest {
        val (store, note) = storeWithOneNote()
        // 39 992 samples: 2.4995 s, which the queue shows as 2 s.
        val millis = mutableListOf<Long>()
        processor(
            store,
            decode = { FloatArray(39_992) { if (it % 2 == 0) 0.3f else -0.3f } },
            saveToHistory = { _, _, m, _ -> millis += m; null },
        ).kick().join()

        assertEquals(2, store.queue.value.note(note.id)!!.durationSeconds)
        assertEquals(listOf(2_499L), millis)
        val entry = TranscriptionHistoryEntry(
            text = "t", requestedLanguage = "fr", durationMillis = millis.single(), modelKey = "small-q5_1",
            provider = "WHISPER", createdAtEpochMillis = 0,
        )
        assertEquals(2, entry.durationSeconds)
    }

    @Test
    fun `a note the history took whose queue write failed is transcribed again and still has one history row`() = runTest {
        val (store, note) = storeWithOneNote()
        val database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            TranscriptionHistoryDatabase::class.java,
        ).allowMainThreadQueries().build()
        try {
            val repository = RoomTranscriptionHistoryRepository(database.transcriptionHistoryDao())
            val prefs = mutablePreferencesOf(
                PreferenceKeys.PRO_PAID to true,
                PreferenceKeys.PRO_HISTORY_ENABLED to true,
            )
            val recorder = VoiceNoteHistoryRecorder(repository, preferences = { prefs }, debugBuild = true)
            var failQueueOnce = true
            val save: suspend (VoiceNote, String, Long, VoiceNoteReading) -> TranscriptionHistoryEntry? = { n, text, millis, readWith ->
                recorder.save(n, text, millis, readWith).also {
                    // Storage full right after the history took it: the queue cannot drop the note.
                    if (failQueueOnce) folder.root.setWritable(false)
                }
            }
            try {
                processor(store, saveToHistory = save).kick().join()
            } finally {
                folder.root.setWritable(true)
            }
            failQueueOnce = false
            assertNotNull(store.queue.value.note(note.id))
            assertTrue(store.audioFile(note)!!.exists())

            // The retry reads the kept audio: a file deleted too early fails it here.
            processor(store, saveToHistory = save, decode = { file ->
                check(file.exists()) { "audio deleted before recovery" }
                FloatArray(100 * rate) { if (it % 2 == 0) 0.3f else -0.3f }
            }).kick().join()

            assertNull(store.queue.value.note(note.id))
            val rows = repository.observeAll().first()
            assertEquals(listOf(note.id.toString()), rows.map { it.voiceNoteId })
        } finally {
            database.close()
        }
    }
}
