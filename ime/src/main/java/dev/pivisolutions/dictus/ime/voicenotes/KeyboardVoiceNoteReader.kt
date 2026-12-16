package dev.pivisolutions.dictus.ime.voicenotes

import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNote
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNotePresentation
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * The shared voice note transcripts waiting in the keyboard (#428): the ☰ halo, the reader and
 * its actions. Port of iOS `KeyboardVoiceNoteState`.
 *
 * The truth is [store]: the keyboard runs in the app's process, so a note the app publishes reaches
 * [start]'s collector at once, with no polling. The reader is a snapshot taken when it opens; a note
 * that lands while it is open is appended as a last page, so the page under the user's eyes stays.
 *
 * It never inserts on its own. Showing a page or inserting it is a use (the note stays 15 more
 * minutes) and a read (a receipt the app turns into « read » in the history).
 *
 * Main thread only: the service's scope and its composition.
 */
class KeyboardVoiceNoteReader(
    private val store: KeyboardVoiceNoteStore,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** The reader's pages while it is open; empty when its last page was deleted. */
    data class Reader(val pages: List<KeyboardVoiceNote>)

    private val _waiting = MutableStateFlow<List<KeyboardVoiceNote>>(emptyList())

    /** What the keyboard may offer, newest share first. ☰ glows while it is not empty. */
    val waiting: StateFlow<List<KeyboardVoiceNote>> = _waiting.asStateFlow()

    private val _reader = MutableStateFlow<Reader?>(null)
    val reader: StateFlow<Reader?> = _reader.asStateFlow()

    private val _arrivals = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** A note landed while the keyboard was on screen: one light haptic, never the reader. */
    val arrivals: SharedFlow<Unit> = _arrivals.asSharedFlow()

    /** Set by the service: an arrival buzzes only on a keyboard the user is looking at. */
    var isKeyboardVisible = false

    // Ids already announced, or already waiting when the keyboard appeared: one haptic per arrival.
    private val announced = HashSet<String>()

    // Ids inserted since the reader last opened: one opening never writes the same text twice.
    private val insertedThisOpening = HashSet<String>()

    private var expiryRefresh: Job? = null

    val showsMenuHalo: Boolean get() = KeyboardVoiceNotePresentation.showsMenuHalo(_waiting.value)

    /** Follows the store for the life of the keyboard. */
    fun start(): Job = scope.launch { store.state.collect { notesChanged() } }

    /**
     * The keyboard came on screen: a reader left open closes, then the reader opens by itself for a
     * note it has never shown, once, unless a dictation, the emoji picker or the panel holds the area.
     */
    fun keyboardShown(dictationOwnsArea: Boolean, keysShowing: Boolean) {
        if (_reader.value != null) close("reappeared")
        reload()
        // Waiting when the keyboard appears is not an arrival under the user's thumb.
        announced.addAll(_waiting.value.map { it.id })
        if (_waiting.value.isEmpty()) return
        val opens = KeyboardVoiceNotePresentation.opensOnAppearance(
            _waiting.value, store.state.value.presented, dictationOwnsArea, keysShowing,
        )
        log("appearanceDecision", "waiting=${_waiting.value.size} dictation=$dictationOwnsArea keys=$keysShowing open=$opens")
        if (opens) open("appearance")
    }

    /** A tap on ☰ while it glows. */
    fun openFromTap() = open("menuTap")

    private fun open(source: String) {
        if (_reader.value != null) return
        reload()
        insertedThisOpening.clear()
        val pages = _waiting.value
        _reader.value = Reader(pages)
        // Shown, so it never opens on its own for these notes again.
        store.markPresented(pages.map { it.id })
        pages.firstOrNull()?.let { pageShown(it.id) }
        log("readerOpened", "source=$source pages=${pages.size}")
    }

    /** ✕, a dictation taking the area, the keyboard hiding. The notes stay waiting. */
    fun close(reason: String) {
        if (_reader.value == null) return
        _reader.value = null
        log("readerClosed", "reason=$reason waiting=${_waiting.value.size}")
    }

    /**
     * The reader put this page on screen: a use, and a read. Only the page actually shown, and only
     * while the note is still offered: a page whose 15 minutes ran out while the reader sat open is
     * neither renewed nor read.
     */
    fun pageShown(id: String) {
        if (_reader.value?.pages?.any { it.id == id } != true) return
        reload()
        if (_waiting.value.none { it.id == id }) {
            log("pageIgnored", "id=${id.take(8)} reason=expired")
            return
        }
        store.noteUsed(id)
        store.acknowledge(id)
        log("pageShown", "id=${id.take(8)}")
    }

    /**
     * « Insérer »: hands the page's transcript to [write], once per opening, then gives the keys
     * back. The note stays for another passage. A note whose window ran out while the reader sat
     * open is refused: the reader is a snapshot, the store says whether the text may still be offered.
     */
    fun insert(id: String, write: (String) -> Boolean) {
        val page = _reader.value?.pages?.firstOrNull { it.id == id }
        if (page == null || id in insertedThisOpening) return
        reload()
        if (_waiting.value.none { it.id == id }) {
            close("expired")
            return
        }
        if (!write(page.transcript)) {
            log("insertIgnored", "id=${id.take(8)} reason=notWritten")
            return
        }
        insertedThisOpening.add(id)
        store.acknowledge(id)
        store.noteUsed(id)
        log("inserted", "id=${id.take(8)} chars=${page.transcript.length}")
        close("inserted")
    }

    /**
     * 🗑: out of the keyboard only, no confirmation (the note stays in the app). The reader stays
     * open on the next page, or on its empty state after the last one.
     */
    fun deleteFromKeyboard(id: String) {
        val reader = _reader.value ?: return
        if (reader.pages.none { it.id == id }) return
        store.withdraw(id)
        _reader.value = Reader(reader.pages.filter { it.id != id })
        reload()
        log("deletedFromKeyboard", "id=${id.take(8)} pagesLeft=${reader.pages.size - 1}")
    }

    /** « Ouvrir dans Dictus »: the reader closes first, the trip out of the keyboard ends the task. */
    fun openInDictus(id: String) {
        log("openInDictus", "id=${id.take(8)}")
        close("openInDictus")
    }

    /**
     * The store changed: a new note rings ☰ and joins an open reader as its last page. Not a reader
     * left open behind a hidden keyboard: nobody sees that page, and the next appearance closes that
     * reader, then opens a new one for the note it has never shown.
     */
    private fun notesChanged() {
        reload()
        val fresh = _waiting.value.filter { it.id !in announced }
        if (fresh.isEmpty()) return
        announced.addAll(fresh.map { it.id })
        _reader.value?.takeIf { isKeyboardVisible }?.let { reader ->
            val shown = reader.pages.mapTo(HashSet()) { it.id }
            val pages = reader.pages + fresh.filter { it.id !in shown }
            _reader.value = Reader(pages)
            store.markPresented(fresh.map { it.id })
            // It replaced the empty state, so it is the page on screen.
            if (reader.pages.isEmpty()) pageShown(pages.first().id)
        }
        log("arrived", "count=${fresh.size} visible=$isKeyboardVisible readerOpen=${_reader.value != null}")
        if (isKeyboardVisible) _arrivals.tryEmit(Unit)
    }

    private fun reload() {
        val state = store.state.value
        val pending = state.pending(now())
        if (pending != _waiting.value) _waiting.value = pending
        // Rereads a second past the first expiry, so the halo does not outlive the last note.
        expiryRefresh?.cancel()
        expiryRefresh = state.nextExpiry(now())?.let { expiry ->
            scope.launch {
                delay(expiry - now() + 1_000)
                reload()
            }
        }
    }

    /** Ids and counts only, never a transcript. */
    private fun log(action: String, details: String) = Timber.d("Keyboard voice notes: %s %s", action, details)
}
