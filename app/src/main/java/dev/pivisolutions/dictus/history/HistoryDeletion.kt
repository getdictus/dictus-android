package dev.pivisolutions.dictus.history

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The one lock between History deletions and the voice note processor's save (#544).
 *
 * WHY: a voice note lives in two stores, the queue file and Room. The processor checks the note is
 * still queued, saves its row, drops it from the queue and offers it to the keyboard; a deletion
 * takes it out of the queue, deletes the row and withdraws it from the keyboard. Interleaved, a
 * deletion can land between the check and the save, and the note comes back. Holding this lock
 * makes each of the two sequences whole. Decoding and transcription stay outside it.
 */
@Singleton
class VoiceNoteHistoryLock @Inject constructor() {
    val mutex = Mutex()
}

/**
 * Deletes History rows without letting a voice note among them come back (#544): its queue copy
 * goes first, under [lock], and the rows stay when the queue cannot be written.
 *
 * @param forgetVoiceNotes `VoiceNoteQueueStore.forget`: false when the queue could not be written.
 * @param withdrawFromKeyboard takes a deleted voice note out of the keyboard, iOS `HistoryView.delete`.
 * @param clearVoiceNotes `VoiceNoteQueueStore.forgetWithHistory`: with the rows' notes, the failed
 *   ones and their audio, and the texts the history did not take (#598). False as above.
 * @param clearKeyboard `KeyboardVoiceNoteStore.clear`: false when it could not be written.
 */
class HistoryDeletion(
    private val repository: TranscriptionHistoryRepository,
    private val forgetVoiceNotes: (voiceNoteIds: List<String>) -> Boolean,
    private val withdrawFromKeyboard: (voiceNoteId: String) -> Unit,
    private val clearVoiceNotes: (voiceNoteIds: List<String>) -> Boolean,
    private val clearKeyboard: () -> Boolean,
    private val lock: Mutex,
    private val io: CoroutineDispatcher,
) {
    /** False when nothing was deleted: the queue could not be written, or the row was gone. */
    suspend fun delete(id: Long, voiceNoteId: String?): Boolean = lock.withLock {
        if (voiceNoteId != null && !withContext(io) { forgetVoiceNotes(listOf(voiceNoteId)) }) return@withLock false
        if (!repository.deleteById(id)) return@withLock false
        if (voiceNoteId != null) withContext(io) { withdrawFromKeyboard(voiceNoteId) }
        true
    }

    /**
     * Empties History, and with it the voice notes the user can no longer reach: see
     * [clearVoiceNotes], and every text the keyboard still offers (#598). The rows are read from
     * Room inside the lock, not from a list on screen, so a voice note saved a moment ago is among
     * those taken out of the queue. False when the queue or the keyboard's notes could not be
     * written: the rows then stay, and the user can try again.
     */
    suspend fun clear(): Boolean = lock.withLock {
        val voiceNoteIds = repository.observeAll().first().mapNotNull { it.voiceNoteId }
        if (!withContext(io) { clearVoiceNotes(voiceNoteIds) && clearKeyboard() }) return@withLock false
        repository.clear()
        true
    }
}
