package dev.pivisolutions.dictus.voicenotes

import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import dev.pivisolutions.dictus.history.TranscriptionHistoryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import timber.log.Timber
import javax.inject.Inject

/**
 * Turns what the keyboard did with a voice note into « read » in the history (#428), iOS
 * `VoiceNoteKeyboardReceipts`: a note shown in the reader or inserted is read, the same mark
 * opening it in the history gives. The keyboard cannot write the history (the `ime` module does
 * not see it), so it leaves a receipt in [KeyboardVoiceNoteStore], applied here.
 *
 * A note the history did not take (the queue kept it) has no read state on Android: its receipt
 * is dropped. iOS also removes it from the queue then; that would delete stored notes, so it is
 * not done here.
 */
class KeyboardVoiceNoteReceipts @Inject constructor(
    private val keyboard: KeyboardVoiceNoteStore,
    private val history: TranscriptionHistoryRepository,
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
                rows.firstOrNull { it.voiceNoteId == id }?.let { history.markOpened(it.id, at) }
                keyboard.clearReceipt(id)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            // The receipts stay and are tried again at the next change of the keyboard's notes. Never log a row.
            Timber.e("Keyboard voice note receipts failed (%s)", failure::class.java.simpleName)
        }
    }
}
