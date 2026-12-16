package dev.pivisolutions.dictus.core.voicenotes

import java.util.Locale

/**
 * One finished voice note transcript, offered to the keyboard (#428). Port of iOS
 * `VoiceNoteKeyboardDelivery`: a copy of the transcript, not a pointer into the history, so the
 * keyboard reads it whether the history took the note or the queue kept it.
 *
 * @param id the queue's id of the note, also its history row's `voiceNoteId`.
 * @param sharedAt orders the reader's pages, newest first.
 * @param transcribedAt starts the [IDLE_WINDOW_MILLIS] clock of a note never used.
 * @param language the code the note was read in, for the reader's header.
 * @param inHistory the history took the note: « Ouvrir dans Dictus » has a screen to open on.
 */
data class KeyboardVoiceNote(
    val id: String,
    val transcript: String,
    val sharedAt: Long,
    val transcribedAt: Long,
    val language: String?,
    val durationSeconds: Int?,
    val inHistory: Boolean,
) {
    /**
     * When the keyboard stops offering the note: [IDLE_WINDOW_MILLIS] after its last use, or after
     * the transcript when never used. A use dated before the transcript (a clock change) counts as
     * none, as on iOS.
     */
    fun expiresAt(lastUsedAt: Long?): Long = maxOf(transcribedAt, lastUsedAt ?: transcribedAt) + IDLE_WINDOW_MILLIS

    fun isExpired(now: Long, lastUsedAt: Long?): Boolean = now >= expiresAt(lastUsedAt)

    /** `1:42`, the reader header's form; null when unknown. */
    val durationLabel: String?
        get() = durationSeconds?.let { val s = maxOf(0, it); String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60) }

    /** `FR`, or null for automatic detection and an unknown language. */
    val languageBadge: String?
        get() = language?.takeIf { it.isNotEmpty() && it != "auto" }?.uppercase(Locale.ROOT)

    companion object {
        /**
         * 15 minutes after the last use (shown in the reader, inserted), iOS
         * `VoiceNoteKeyboardDelivery.idleWindow`: the text is someone's conversation, and a
         * keyboard that surfaces it much later in an unrelated field would leak it.
         */
        const val IDLE_WINDOW_MILLIS = 15 * 60 * 1000L
    }
}

/**
 * Every delivery and what the keyboard did with it, as a value whose rules a test can hold it to.
 * [KeyboardVoiceNoteStore] persists it. iOS keeps one file per fact because the app and its
 * keyboard are two processes; here the keyboard runs in the app's process, so one value is enough.
 *
 * @param lastUsed the last use of each note, which restarts its window.
 * @param presented the notes the reader has shown: it never opens on its own for them again.
 * @param receipts notes shown or inserted that the app has not marked read yet, with when.
 */
data class KeyboardVoiceNotes(
    val notes: List<KeyboardVoiceNote> = emptyList(),
    val lastUsed: Map<String, Long> = emptyMap(),
    val presented: Set<String> = emptySet(),
    val receipts: Map<String, Long> = emptyMap(),
) {
    /** What the keyboard may offer at [now], newest share first. */
    fun pending(now: Long): List<KeyboardVoiceNote> = notes.filter { !it.isExpired(now, lastUsed[it.id]) }

    /** When the first of the pending notes leaves the keyboard, or null for none. */
    fun nextExpiry(now: Long): Long? = pending(now).minOfOrNull { it.expiresAt(lastUsed[it.id]) }

    fun publish(note: KeyboardVoiceNote): KeyboardVoiceNotes =
        copy(notes = ordered(notes.filter { it.id != note.id } + note))

    /**
     * Takes a note out of the keyboard, with everything recorded about it but its receipt: a note
     * shown then deleted from the reader is still read, and the app clears the receipt itself.
     */
    fun withdraw(id: String): KeyboardVoiceNotes = copy(
        notes = notes.filter { it.id != id },
        lastUsed = lastUsed - id,
        presented = presented - id,
    )

    fun withdrawExpired(now: Long): KeyboardVoiceNotes =
        notes.filter { it.isExpired(now, lastUsed[it.id]) }.fold(this) { all, note -> all.withdraw(note.id) }

    /**
     * A use never moves the clock back, and never brings back a note whose window already ran
     * out: a page left open in the reader past its 15 minutes stays out of the keyboard.
     */
    fun used(id: String, at: Long): KeyboardVoiceNotes {
        val previous = lastUsed[id]
        if ((previous ?: Long.MIN_VALUE) >= at) return this
        if (notes.firstOrNull { it.id == id }?.isExpired(at, previous) == true) return this
        return copy(lastUsed = lastUsed + (id to at))
    }

    fun markPresented(ids: Collection<String>): KeyboardVoiceNotes = copy(presented = presented + ids)

    /** The note was shown or inserted: the app marks it read. The first date wins, as `markOpened`. */
    fun acknowledge(id: String, at: Long): KeyboardVoiceNotes =
        if (id in receipts) this else copy(receipts = receipts + (id to at))

    fun clearReceipt(id: String): KeyboardVoiceNotes = copy(receipts = receipts - id)

    private companion object {
        /** Newest share first, then newest transcript, then id: a total order that never flickers. */
        fun ordered(notes: List<KeyboardVoiceNote>) = notes.sortedWith(
            compareByDescending<KeyboardVoiceNote> { it.sharedAt }.thenByDescending { it.transcribedAt }.thenBy { it.id },
        )
    }
}

/** When the reader opens on its own, iOS `VoiceNoteKeyboardPresentation` (#428). */
object KeyboardVoiceNotePresentation {

    /**
     * At a keyboard appearance, the only moment the reader opens by itself: once per note, never
     * over a dictation, the emoji picker or the panel. A note that lands while the keyboard is on
     * screen never comes through here: it lights ☰, so no tap meant for a key lands on « Insérer ».
     */
    fun opensOnAppearance(
        pending: List<KeyboardVoiceNote>,
        presented: Set<String>,
        dictationOwnsArea: Boolean,
        keysShowing: Boolean,
    ): Boolean = !dictationOwnsArea && keysShowing && pending.any { it.id !in presented }

    /** ☰ glows while the keyboard offers at least one note, shown or not. */
    fun showsMenuHalo(pending: List<KeyboardVoiceNote>): Boolean = pending.isNotEmpty()
}
