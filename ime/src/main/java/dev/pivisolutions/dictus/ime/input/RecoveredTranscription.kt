package dev.pivisolutions.dictus.ime.input

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The text of the last keyboard dictation that could not be typed, offered as the « Coller la
 * transcription » pill for [PASTE_WINDOW_MS] (#439).
 *
 * Port of iOS `RecoveredTranscriptionChannel` (develop 4a34f34): `note` (l. 34-41), `clear`
 * (l. 50-54), `pasteWindow` and `pasteable` (l. 70-77), `remainingPasteTime` (l. 81-87).
 *
 * WHY in memory and not in the DataStore: iOS keeps it in the App Group because the keyboard
 * extension is killed at will and DictusApp reads it back. Here the keyboard and its pill live in
 * the same process, and writing a dictation to disk would outlive the private-field rule of
 * [ImeTranscriptionRetentionSession]. A keyboard process killed in the window loses the pill;
 * Home's « Dernière transcription » card still has the text, as on iOS past the window.
 *
 * This class never logs and never exposes the text except through [take].
 */
class RecoveredTranscription(private val clock: () -> Long = System::currentTimeMillis) {

    private var text: String? = null
    private var storedAt = 0L

    private val _isOffered = MutableStateFlow(false)

    /** Whether the pill shows. Re-read with [refresh] once [remainingMs] has passed. */
    val isOffered: StateFlow<Boolean> = _isOffered.asStateFlow()

    /** Keeps [dictation] for the pill, replacing any older one. An empty text is not kept. */
    fun store(dictation: String) {
        if (dictation.isEmpty()) return
        text = dictation
        storedAt = clock()
        refresh()
    }

    /** Milliseconds until the pill expires, null when nothing is waiting; negative once expired. */
    fun remainingMs(): Long? = text?.let { storedAt + PASTE_WINDOW_MS - clock() }

    /**
     * The text to paste, dropped at once so a second tap before the redraw finds nothing (iOS
     * `pasteRecoveredTranscription`, l. 27-37). Null when nothing is waiting or it expired.
     */
    fun take(): String? {
        val remaining = remainingMs()
        val pasteable = text?.takeIf { remaining != null && remaining > 0 }
        if (pasteable != null) clear() else refresh()
        return pasteable
    }

    /** Drops the waiting text: a new dictation is the user moving on (iOS l. 14-19). */
    fun clear() {
        text = null
        storedAt = 0L
        refresh()
    }

    /**
     * Re-reads the window. An expired text is dropped: iOS keeps it for DictusApp's card, which
     * here has its own copy.
     */
    fun refresh() {
        val remaining = remainingMs()
        if (remaining != null && remaining <= 0) {
            text = null
            storedAt = 0L
        }
        _isOffered.value = remaining != null && remaining > 0
    }

    companion object {
        /** iOS `pasteWindow`: ten minutes, Hex's figure, a choice rather than a measurement. */
        const val PASTE_WINDOW_MS = 10 * 60 * 1000L
    }
}
