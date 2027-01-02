package dev.pivisolutions.dictus.voicenotes

import android.content.Context
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.pivisolutions.dictus.DictusApplication
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import dev.pivisolutions.dictus.core.voicenotes.SharedAudioDecoding
import dev.pivisolutions.dictus.core.voicenotes.SharedAudioFormat
import dev.pivisolutions.dictus.core.voicenotes.VoiceNote
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteFailure
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueueStore
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteState
import dev.pivisolutions.dictus.debug.TranscriptionDebugEntry
import dev.pivisolutions.dictus.debug.TranscriptionDebugMetrics
import dev.pivisolutions.dictus.debug.TranscriptionDebugStore
import dev.pivisolutions.dictus.history.HistoryClearViewModel
import dev.pivisolutions.dictus.history.HistoryViewModel
import dev.pivisolutions.dictus.history.RoomTranscriptionHistoryRepository
import dev.pivisolutions.dictus.history.TranscriptionHistoryDatabase
import dev.pivisolutions.dictus.history.VoiceNoteHistoryLock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import timber.log.Timber
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject

/**
 * #598: a shared voice note whose transcription failed keeps its audio 7 days at most, and
 * « Effacer l'historique » takes it, a retry under way included.
 *
 * The real queue, history, keyboard and debug log on disk, wired as Hilt wires them; only the
 * engine and the clock are fake. The tests marked so failed before #598.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class FailedVoiceNoteRetentionTest {

    @get:Rule val folder = TemporaryFolder()

    private val day = 24 * 3_600_000L
    private val lifetime = 7 * day
    private var now = 1_800_000_000_000L

    private val queueDirectory by lazy { File(folder.root, "voice_notes") }
    private val debugStore by lazy { TranscriptionDebugStore(File(folder.root, TranscriptionDebugStore.FILE_NAME), folder.root) }
    private val keyboard by lazy { KeyboardVoiceNoteStore(queueDirectory, now = { now }) }
    private val historyLock = VoiceNoteHistoryLock()
    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        TranscriptionHistoryDatabase::class.java,
    ).allowMainThreadQueries().build()
    private val repository = RoomTranscriptionHistoryRepository(database.transcriptionHistoryDao())
    private var historyOn = true
    private val recorder = VoiceNoteHistoryRecorder(
        repository,
        preferences = { mutablePreferencesOf(PreferenceKeys.PRO_PAID to true, PreferenceKeys.PRO_HISTORY_ENABLED to historyOn) },
        debugBuild = true,
    )

    /** Stands for the process: cancelled, nothing of a run goes on. */
    private val scope = CoroutineScope(Job() + Dispatchers.Default)

    /** What the engine answers, null for a failure. Invented text only. */
    @Volatile private var answer: suspend () -> String? = { null }
    private val engine = object : VoiceNoteEngine {
        override suspend fun awaitNoDictation() = Unit
        override suspend fun transcribeChunk(samples: FloatArray) =
            answer()?.let { VoiceNoteChunk(it, VoiceNoteReading("tiny", "fr")) }
    }

    /** What `dictus.log` would hold: every line the app logs. */
    private val logged = CopyOnWriteArrayList<String>()
    private val logTree = object : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) { logged += message }
    }

    @Before fun setUp() {
        Timber.plant(logTree)
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @After fun tearDown() {
        Timber.uproot(logTree)
        scope.cancel()
        database.close()
        Dispatchers.resetMain()
    }

    private fun processor(store: VoiceNoteQueueStore, scope: CoroutineScope = this.scope) = VoiceNoteProcessor(
        store, engine, mayTranscribe = { true },
        decode = { FloatArray(SharedAudioDecoding.SAMPLE_RATE) { if (it % 2 == 0) 0.3f else -0.3f } },
        saveToHistory = recorder::save, keyboard = keyboard,
        progress = object : VoiceNoteProgress { override fun show() = Unit; override fun hide() = Unit },
        scope = scope, now = { now }, historyLock = historyLock.mutex,
    )

    /**
     * Built through its `@Inject` constructor with the real stores, by type as Hilt does, so that
     * the same test ran before #598, when the constructor did not ask for the keyboard's store.
     */
    private inline fun <reified T> injected(store: VoiceNoteQueueStore): T {
        val graph = listOf(repository, debugStore, store, keyboard, historyLock)
        val constructor = T::class.java.constructors.single { it.isAnnotationPresent(Inject::class.java) }
        val arguments = constructor.parameterTypes.map { type -> graph.single { type.isInstance(it) } }
        return constructor.newInstance(*arguments.toTypedArray()) as T
    }

    private fun clearRow(store: VoiceNoteQueueStore) = injected<HistoryClearViewModel>(store)

    private fun share(store: VoiceNoteQueueStore, ageMs: Long = 0): VoiceNote {
        val incoming = store.incomingFile().apply { writeText("ogg") }
        val note = VoiceNote(receivedAt = now - ageMs, audioFileName = null, format = SharedAudioFormat.OGG, durationSeconds = 3)
        return store.admit(listOf(incoming to note)).single()
    }

    private fun journalEntry(id: String, timestampMs: Long) = TranscriptionDebugEntry(
        id = id,
        timestampMs = timestampMs,
        raw = TEXT,
        writer = "<KBD>",
        metrics = TranscriptionDebugMetrics(
            detectedLanguage = null,
            languageResolution = null,
            rawCharCount = TEXT.length,
            polishedCharCount = TEXT.length,
            latencyMs = 120,
            sttEngine = "WK",
            sttModelID = "tiny",
            timings = null,
        ),
    )

    private fun journalLines() = File(folder.root, TranscriptionDebugStore.FILE_NAME).readLines()

    private fun audioFiles() = File(queueDirectory, "audio").list().orEmpty().toList()

    /** Waits for work that runs on real dispatchers, then says whether it came. */
    private suspend fun eventually(condition: suspend () -> Boolean): Boolean =
        withTimeoutOrNull(5_000) { while (!condition()) delay(10); true } ?: false

    /** The note and its file: the store publishes the queue just before it deletes the file. */
    private fun isGone(store: VoiceNoteQueueStore, note: VoiceNote): Boolean =
        store.queue.value.note(note.id) == null && !store.audioFile(note)!!.exists()

    private suspend fun assertTextNowhere() {
        assertEquals("history", emptyList<String>(), repository.observeAll().first().map { it.text })
        assertEquals("keyboard", emptyList<String>(), keyboard.state.value.notes.map { it.transcript })
        assertEquals("log", emptyList<String>(), logged.filter { TEXT in it })
        val written = folder.root.walkTopDown().filter { it.isFile }.filter { TEXT in it.readText() }.map { it.name }.toList()
        assertEquals("files holding the text", emptyList<String>(), written)
    }

    // --- Try again ---------------------------------------------------------------------------

    @Test
    fun `a retry that succeeds saves the text and lets the audio go`() = runBlocking {
        val store = VoiceNoteQueueStore(queueDirectory)
        val note = share(store)
        val processor = processor(store)
        processor.kick().join()
        assertEquals(1, audioFiles().size)

        answer = { TEXT }
        processor.retry(store.queue.value.note(note.id)!!)
        processor.kick().join()

        assertNull(store.queue.value.note(note.id))
        assertEquals(emptyList<String>(), audioFiles())
        assertEquals(listOf(TEXT), repository.observeAll().first().map { it.text })
    }

    @Test
    fun `a retry that fails before the 7 days keeps the note, its audio and its date`() = runBlocking {
        val store = VoiceNoteQueueStore(queueDirectory)
        val note = share(store)
        val processor = processor(store)
        processor.kick().join()

        now += lifetime - 60_000
        processor.retry(store.queue.value.note(note.id)!!)
        processor.kick().join()

        val kept = store.queue.value.note(note.id)!!
        assertEquals(VoiceNoteState.Failed(VoiceNoteFailure.TRANSCRIPTION_FAILED), kept.state)
        assertEquals("a retry does not extend the 7 days", note.receivedAt, kept.receivedAt)
        assertEquals(1, audioFiles().size)
    }

    /** Failed before #598: nothing ever takes the note out. */
    @Test
    fun `a retry that fails after the 7 days takes the note and its audio at that moment`() = runBlocking {
        val store = VoiceNoteQueueStore(queueDirectory)
        val note = share(store)
        val processor = processor(store)
        processor.kick().join()

        now += lifetime - 60_000
        // The 7 days end while the new try runs.
        answer = { now += 120_000; null }
        processor.retry(store.queue.value.note(note.id)!!)
        processor.kick().join()

        assertNull(store.queue.value.note(note.id))
        assertEquals(emptyList<String>(), audioFiles())
    }

    @Test
    fun `a process killed during a retry leaves the note waiting, and the next one tries again`() = runBlocking {
        val store = VoiceNoteQueueStore(queueDirectory)
        val note = share(store)
        val process = CoroutineScope(Job() + Dispatchers.Default)
        val processor = processor(store, process)
        processor.kick().join()
        val reading = CompletableDeferred<Unit>()
        answer = { reading.complete(Unit); CompletableDeferred<String>().await() }
        processor.retry(store.queue.value.note(note.id)!!)
        reading.await()
        process.coroutineContext[Job]!!.cancelAndJoin()

        val restarted = VoiceNoteQueueStore(queueDirectory)
        assertEquals(VoiceNoteState.Waiting, restarted.queue.value.note(note.id)!!.state)
        assertEquals(1, audioFiles().size)
        answer = { TEXT }
        processor(restarted).kick().join()
        assertEquals(listOf(TEXT), repository.observeAll().first().map { it.text })
        assertEquals(emptyList<String>(), audioFiles())
    }

    // --- The 7 days --------------------------------------------------------------------------

    /**
     * The app and the keyboard share the process: its start is a start of either. The notes are on
     * disk before the store the app starts with is built, and nothing changes that queue after: only
     * the check at the start can take the old note.
     */
    @Test
    fun `a process start takes the failed notes older than 7 days, and no other`() = runBlocking {
        now = System.currentTimeMillis()
        val before = VoiceNoteQueueStore(queueDirectory)
        val old = share(before, ageMs = lifetime + 60_000)
        val recent = share(before, ageMs = lifetime - 3_600_000)
        val waiting = share(before, ageMs = 30 * day)
        val transcribing = share(before, ageMs = 30 * day)
        before.mutate { it.fail(old.id, VoiceNoteFailure.TRANSCRIPTION_FAILED).fail(recent.id, VoiceNoteFailure.TRANSCRIPTION_FAILED) }
        before.mutate { queue -> queue.update(transcribing.id) { it.copy(state = VoiceNoteState.Transcribing(0.0)) } }

        val app = ApplicationProvider.getApplicationContext<DictusApplication>()
        val store = VoiceNoteQueueStore(queueDirectory)
        assertNotNull("the start has nothing to take", store.queue.value.note(old.id))
        // Hilt injects an application once: this second start keeps the store given here.
        app.voiceNoteQueue = store
        app.onCreate()

        assertTrue("the expired note is still there", eventually { isGone(store, old) })
        for (note in listOf(recent, waiting, transcribing)) {
            assertNotNull(store.queue.value.note(note.id))
            assertTrue(store.audioFile(note)!!.exists())
        }
    }

    /** #597 and #598 clean up at the same start, each its own file. */
    @Test
    fun `a process start takes the expired journal text and the expired failed note, and keeps the recent ones`() = runBlocking {
        now = System.currentTimeMillis()
        val before = VoiceNoteQueueStore(queueDirectory)
        val old = share(before, ageMs = 8 * day)
        val recent = share(before, ageMs = day)
        before.mutate { it.fail(old.id, VoiceNoteFailure.TRANSCRIPTION_FAILED).fail(recent.id, VoiceNoteFailure.TRANSCRIPTION_FAILED) }
        debugStore.append(journalEntry("old", now - 8 * day))
        debugStore.append(journalEntry("recent", now - day))

        val app = ApplicationProvider.getApplicationContext<DictusApplication>()
        val store = VoiceNoteQueueStore(queueDirectory)
        app.voiceNoteQueue = store
        app.transcriptionDebugStore = debugStore
        app.onCreate()

        assertTrue("the expired note is still there", eventually { isGone(store, old) })
        assertTrue("the expired journal text is still there", eventually { journalLines().size == 1 })
        assertTrue("recent" in journalLines().single())
        assertTrue(store.audioFile(store.queue.value.note(recent.id)!!)!!.exists())
    }

    // --- Delete ------------------------------------------------------------------------------

    @Test
    fun `deleting a failed note takes the note and its file, for good`() = runBlocking {
        val store = VoiceNoteQueueStore(queueDirectory)
        val note = share(store)
        processor(store).kick().join()

        assertTrue(store.delete(note.id))

        assertEquals(emptyList<String>(), audioFiles())
        assertNull(VoiceNoteQueueStore(queueDirectory).queue.value.note(note.id))
    }

    @Test
    fun `killed between the note and its file, nothing comes back and the next start takes the file`() = runBlocking {
        val store = VoiceNoteQueueStore(queueDirectory)
        val note = share(store)
        processor(store).kick().join()
        val audio = store.audioFile(note)!!
        val bytes = audio.readBytes()
        assertTrue(store.delete(note.id))
        // What a kill right after the queue write leaves: the note gone, its file still there.
        audio.writeBytes(bytes)

        val restarted = VoiceNoteQueueStore(queueDirectory)
        assertNull(restarted.queue.value.note(note.id))
        assertEquals(emptyList<String>(), audioFiles())
    }

    // --- Clear history -----------------------------------------------------------------------

    /** Failed before #598: the row reads the history and the debug log only. */
    @Test
    fun `the Settings clear row is available while a failed note is kept`() = runBlocking {
        val store = VoiceNoteQueueStore(queueDirectory)
        share(store)
        processor(store).kick().join()
        val row = clearRow(store)
        assertTrue(eventually { row.hasSomethingToDelete.value })
    }

    /** Failed before #598: the failed note has no history row, so the clear does not see it. */
    @Test
    fun `Clear history takes a failed note and its audio, and leaves a note never tried`() = runBlocking {
        val store = VoiceNoteQueueStore(queueDirectory)
        val failed = share(store)
        processor(store).kick().join()
        val waiting = share(store)

        clearRow(store).clear()

        assertTrue("the failed note is still there", eventually { isGone(store, failed) })
        assertNotNull(store.queue.value.note(waiting.id))
        assertTrue(store.audioFile(waiting)!!.exists())
    }

    /** Failed before #598, the defect of dictus-ios#1448: the text comes back after the clear. */
    @Test
    fun `the text of a retry under way at the clear never appears`() = runBlocking {
        val store = VoiceNoteQueueStore(queueDirectory)
        val note = share(store)
        val processor = processor(store)
        processor.kick().join()
        val reading = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        answer = { reading.complete(Unit); finish.await(); TEXT }
        processor.retry(store.queue.value.note(note.id)!!)
        reading.await()

        clearRow(store).clear()
        eventually { store.queue.value.note(note.id) == null }
        finish.complete(Unit)
        processor.kick().join()

        assertTextNowhere()
        assertEquals(emptyList<String>(), audioFiles())
        answer = { TEXT }
        processor(VoiceNoteQueueStore(queueDirectory)).kick().join()
        assertTextNowhere()
    }

    /** Failed before #598. The process died during the retry: the note waits again, and is still a retry. */
    @Test
    fun `a retry cut short by a kill is cleared too`() = runBlocking {
        val first = VoiceNoteQueueStore(queueDirectory)
        val note = share(first)
        processor(first).kick().join()
        first.mutate { it.retry(note.id) }
        first.mutate { queue -> queue.update(note.id) { it.copy(state = VoiceNoteState.Transcribing(0.0)) } }

        val restarted = VoiceNoteQueueStore(queueDirectory)
        clearRow(restarted).clear()
        eventually { restarted.queue.value.note(note.id) == null }
        answer = { TEXT }
        processor(restarted).kick().join()

        assertTextNowhere()
        assertEquals(emptyList<String>(), audioFiles())
    }

    /** #597 and #598 together: one clear empties every place, and the row goes with the last of them. */
    @Test
    fun `Clear history takes the history, the journal, its exported copy, the failed note and the keyboard's text at once`() = runBlocking {
        val store = VoiceNoteQueueStore(queueDirectory)
        transcribed(store)
        answer = { null }
        val failed = share(store)
        processor(store).kick().join()
        debugStore.append(journalEntry("journal", System.currentTimeMillis()))
        File(folder.root, "dictus-polish-debug-20270101-120000.json").writeText(TEXT)
        val row = clearRow(store)
        assertTrue("the row is not available", eventually { row.hasSomethingToDelete.value })

        row.clear()

        assertTrue("something is left to delete", eventually { !row.hasSomethingToDelete.value })
        assertTrue("the failed note is still there", eventually { isGone(store, failed) })
        assertKeyboardOffersNothing()
        assertTextNowhere()
        assertEquals(emptyList<String>(), audioFiles())
        assertEquals("after a restart", emptyList<VoiceNote>(), VoiceNoteQueueStore(queueDirectory).queue.value.notes)
    }

    // --- Clear history and the keyboard ------------------------------------------------------

    /** A shared note transcribed for good: its text is offered to the keyboard for 15 minutes. */
    private suspend fun transcribed(store: VoiceNoteQueueStore) {
        share(store)
        answer = { TEXT }
        processor(store).kick().join()
        assertEquals("offered before the clear", listOf(TEXT), keyboard.pending().map { it.transcript })
    }

    private suspend fun assertKeyboardOffersNothing() {
        // The clear runs on real dispatchers.
        eventually { keyboard.pending().isEmpty() }
        // Another process: what the keyboard reads from the disk. Compared together, so that a
        // failure says both.
        val restarted = KeyboardVoiceNoteStore(queueDirectory, now = { now })
        assertEquals(
            "offered after the clear, then after a restart",
            emptyList<String>() to emptyList<String>(),
            keyboard.pending().map { it.transcript } to restarted.pending().map { it.transcript },
        )
    }

    /** Failed before #598: the row goes, the keyboard goes on offering the text. */
    @Test
    fun `Clear history in Settings takes a transcribed note out of the keyboard, a restart included`() = runBlocking {
        val store = VoiceNoteQueueStore(queueDirectory)
        transcribed(store)

        clearRow(store).clear()

        assertTrue("the history is not empty", eventually { repository.observeAll().first().isEmpty() })
        assertKeyboardOffersNothing()
        assertTextNowhere()
    }

    /** Failed before #598: the History screen's own « Effacer l'historique » does the same. */
    @Test
    fun `Clear history in the History screen takes a transcribed note out of the keyboard too`() = runBlocking {
        val store = VoiceNoteQueueStore(queueDirectory)
        transcribed(store)
        val screen = injected<HistoryViewModel>(store)
        assertTrue(eventually { screen.uiState.value.entries.isNotEmpty() })

        screen.requestClear()
        screen.confirmClear()

        assertTrue("the history is not empty", eventually { repository.observeAll().first().isEmpty() })
        assertKeyboardOffersNothing()
        assertTextNowhere()
    }

    /** Failed before #598. With the history off, the text is in the keyboard and in the queue, with no row to lead to it. */
    @Test
    fun `Clear history takes a note transcribed with the history off out of the keyboard`() = runBlocking {
        historyOn = false
        val store = VoiceNoteQueueStore(queueDirectory)
        transcribed(store)
        assertEquals(emptyList<String>(), repository.observeAll().first().map { it.text })

        clearRow(store).clear()

        assertKeyboardOffersNothing()
        assertTextNowhere()
    }

    /** Failed before #598: without the row, the history off leaves no way to take that text back. */
    @Test
    fun `the Settings clear row is available while the keyboard offers a note the history did not take`() = runBlocking {
        historyOn = false
        val store = VoiceNoteQueueStore(queueDirectory)
        transcribed(store)
        val row = clearRow(store)
        assertTrue("the row is not available", eventually { row.hasSomethingToDelete.value })
    }

    private companion object {
        /** Invented, and unlike anything the files hold otherwise. */
        const val TEXT = "phrase inventée pour le test"
    }
}
