package dev.pivisolutions.dictus.debug

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What a dictation does to the transcription debug log (#597): its entry is written before its text is
 * delivered, and the expired ones are dropped once the take is over.
 *
 * WHY the entry is waited for: once the text is on screen the user can clear the journal, and an entry
 * written after that would bring the deleted text back. It also keeps the dictations in order.
 *
 * WHY the purge is apart and not waited for: every confirmed take purges, also one that writes no entry (too short,
 * no model, engine failure, cancelled). It reads the 7 days kept, and the user's text must not wait for
 * that. Late, it can only remove.
 *
 * @param purgeScope must outlive the caller, or a purge could be dropped with it.
 */
class TranscriptionDebugRecorder(
    private val store: TranscriptionDebugStore,
    private val purgeScope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /** Returns once [entry] is in the file. Throws when it cannot be written. */
    suspend fun record(entry: TranscriptionDebugEntry) = withContext(io) { store.append(entry) }

    /** Called once at the end of every confirmed take, whatever its outcome. Returns at once. */
    fun takeEnded() {
        purgeScope.launch(io) { store.purgeExpired() }
    }
}
