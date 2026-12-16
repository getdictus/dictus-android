package dev.pivisolutions.dictus.voicenotes

import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueueStore
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteState
import dev.pivisolutions.dictus.history.TranscriptionHistoryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject

/**
 * Turns what the keyboard did with a voice note into « read » in the history (#428), iOS
 * `VoiceNoteKeyboardReceipts`: a note shown in the reader or inserted is read, the same mark
 * opening it in the history gives. The keyboard cannot write the history (the `ime` module does
 * not see it), so it leaves a receipt in [KeyboardVoiceNoteStore], applied here.
 *
 * A note the history did not take (history off, or no Pro) stays in the queue, done, until it is
 * read here: it then leaves `queue.json`, as iOS `VoiceNoteKeyboardReceipts.apply` removes it
 * (lines 33-37), its transcript delivered to a user who keeps none. Its audio was already deleted
 * when its transcript was saved (`VoiceNoteQueue.complete`); the store's sweep removes any left.
 * The note stays in the keyboard for the rest of its 15 minutes: only the receipt is spent.
 */
class KeyboardVoiceNoteReceipts @Inject constructor(
    private val keyboard: KeyboardVoiceNoteStore,
    private val history: TranscriptionHistoryRepository,
    private val queue: VoiceNoteQueueStore,
) {
    /**
     * Applies every receipt as it arrives, for the life of the process. A receipt that failed is
     * tried again on every change of the keyboard's notes (a page shown, an arrival), as iOS
     * reconciles on every way into the app: not only when a new receipt lands.
     */
    suspend fun run() {
        keyboard.state.map { it.receipts }.collect { apply(it) }
    }

    internal suspend fun apply(receipts: Map<String, Long>) {
        if (receipts.isEmpty()) return
        try {
            val rows = history.observeAll().first()
            for ((id, at) in receipts) {
                val row = rows.firstOrNull { it.voiceNoteId == id }
                if (row != null) {
                    history.markOpened(row.id, at)
                } else if (!dropFromQueue(id)) {
                    // Kept, and tried again at the next change: the queue could not be written.
                    continue
                }
                keyboard.clearReceipt(id)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            // The receipts stay and are tried again at the next change of the keyboard's notes. Never log a row.
            Timber.e("Keyboard voice note receipts failed (%s)", failure::class.java.simpleName)
        }
    }

    /** A finished note leaves the queue; false only when the queue could not be written. */
    private fun dropFromQueue(id: String): Boolean {
        val noteId = runCatching { UUID.fromString(id) }.getOrNull() ?: return true
        if (queue.queue.value.note(noteId)?.state != VoiceNoteState.Done) return true
        return queue.mutate { it.remove(noteId) }.also { removed ->
            Timber.i("Voice note read in the keyboard: id=%s, leftQueue=%b", id.take(8), removed)
        }
    }
}
