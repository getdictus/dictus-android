package dev.pivisolutions.dictus.voicenotes

import androidx.datastore.preferences.core.Preferences
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.premium.HistoryAvailability
import dev.pivisolutions.dictus.core.voicenotes.VoiceNote
import dev.pivisolutions.dictus.history.TranscriptionHistoryEntry
import dev.pivisolutions.dictus.history.TranscriptionHistoryRepository
import dev.pivisolutions.dictus.history.TranscriptionSource
import dev.pivisolutions.dictus.model.ModelCatalog
import dev.pivisolutions.dictus.service.DictationLanguage
import kotlinx.coroutines.CancellationException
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
    /** True when the history took the note, which then leaves the queue, as on iOS. */
    suspend fun save(note: VoiceNote, transcript: String, durationMillis: Long): Boolean {
        val prefs = preferences()
        if (!isOn(prefs, debugBuild) || !HistoryAvailability.isEntitled(prefs, debugBuild)) return false
        // The model and language the chunks were read with, as DictationService records them.
        val modelKey = prefs[PreferenceKeys.ACTIVE_MODEL] ?: ModelCatalog.DEFAULT_KEY
        return try {
            repository.insert(
                TranscriptionHistoryEntry(
                    text = transcript,
                    requestedLanguage = DictationLanguage.engineLanguage(prefs),
                    durationMillis = durationMillis,
                    modelKey = modelKey,
                    provider = ModelCatalog.findByKey(modelKey)?.provider?.name ?: "UNKNOWN",
                    createdAtEpochMillis = note.receivedAt,
                    source = TranscriptionSource.SHARED_FILE,
                ),
            )
            true
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            // The note keeps its transcript in the queue. Never log the entity: it holds the text.
            Timber.e("Voice note history write failed (%s)", failure::class.java.simpleName)
            false
        }
    }

    companion object {
        fun isOn(preferences: Preferences, debugBuild: Boolean): Boolean =
            debugBuild && preferences[PreferenceKeys.DEBUG_VOICE_NOTES_IN_HISTORY] == true
    }
}
