package dev.pivisolutions.dictus.voicenotes

import androidx.datastore.preferences.core.Preferences
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.premium.HistoryAvailability
import dev.pivisolutions.dictus.core.voicenotes.VoiceNote
import dev.pivisolutions.dictus.history.TranscriptionHistoryEntry
import dev.pivisolutions.dictus.history.TranscriptionHistoryRepository
import dev.pivisolutions.dictus.history.TranscriptionSource
import dev.pivisolutions.dictus.model.ModelCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import timber.log.Timber

/**
 * Saves a transcribed voice note in the history (#429), as iOS `VoiceNoteProcessor.transcribe`
 * appends a `TranscriptionRecord(source: .sharedFile)` dated when the note was shared.
 *
 * Only with [PreferenceKeys.DEBUG_VOICE_NOTES_IN_HISTORY] on, and only when the history is
 * available (Pro and its switch on), the gate of iOS `TranscriptionHistoryStore.append`.
 * Otherwise the note stays in the queue, done, as before.
 */
class VoiceNoteHistoryRecorder(
    private val repository: TranscriptionHistoryRepository,
    private val preferences: suspend () -> Preferences,
    private val debugBuild: Boolean,
) {
    /**
     * The row the history holds for the note, or null when the history did not take it. A note
     * taken leaves the queue, as on iOS. A note already there (its queue write failed after the
     * save, and it was transcribed again) is not saved twice: its first row is returned, so the
     * keyboard offers the text the history shows.
     *
     * @param readWith the model and language that read the note, not the settings now: they may
     *   have changed while it was read.
     */
    suspend fun save(note: VoiceNote, transcript: String, durationMillis: Long, readWith: VoiceNoteReading): TranscriptionHistoryEntry? {
        val voiceNoteId = note.id.toString()
        return try {
            // Inside the try: an unreadable preferences file keeps the note in the queue, as any
            // other history failure does.
            val prefs = preferences()
            if (!isOn(prefs, debugBuild) || !HistoryAvailability.isEntitled(prefs, debugBuild)) return null
            // At most 200 rows, and one run at a time: no other save can slip in between.
            repository.observeAll().first().firstOrNull { it.voiceNoteId == voiceNoteId }?.let { existing ->
                Timber.i("Voice note already in history: id=%s", voiceNoteId.take(8))
                return existing
            }
            val entry = TranscriptionHistoryEntry(
                text = transcript,
                requestedLanguage = readWith.language,
                durationMillis = durationMillis,
                modelKey = readWith.modelKey,
                provider = ModelCatalog.findByKey(readWith.modelKey)?.provider?.name ?: "UNKNOWN",
                createdAtEpochMillis = note.receivedAt,
                source = TranscriptionSource.SHARED_FILE,
                voiceNoteId = voiceNoteId,
            )
            entry.copy(id = repository.insert(entry))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            // The note keeps its transcript in the queue. Never log the entity: it holds the text.
            Timber.e("Voice note history write failed (%s)", failure::class.java.simpleName)
            null
        }
    }

    companion object {
        fun isOn(preferences: Preferences, debugBuild: Boolean): Boolean =
            debugBuild && preferences[PreferenceKeys.DEBUG_VOICE_NOTES_IN_HISTORY] == true
    }
}
