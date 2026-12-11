package dev.pivisolutions.dictus.voicenotes

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.pivisolutions.dictus.BuildConfig
import dev.pivisolutions.dictus.core.premium.ProFeature
import dev.pivisolutions.dictus.core.premium.ProFeatureSwitches
import dev.pivisolutions.dictus.core.voicenotes.VoiceNote
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueue
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueueStore
import dev.pivisolutions.dictus.history.TranscriptionHistoryEntry
import dev.pivisolutions.dictus.history.TranscriptionHistoryRepository
import dev.pivisolutions.dictus.history.TranscriptionSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * « Messages vocaux » (#204): the queue, the feature's switch, and the actions on a note.
 *
 * With [VoiceNoteHistoryRecorder.isOn] (#429), a note the history took is no longer in the queue:
 * this screen shows it from the history until it has been read, iOS `VoiceNoteStackView`, and a
 * read note lives in the history only.
 */
@HiltViewModel
class VoiceNotesViewModel(
    private val store: VoiceNoteQueueStore,
    private val processor: VoiceNoteProcessor,
    private val switches: ProFeatureSwitches,
    private val history: TranscriptionHistoryRepository,
    dataStore: DataStore<Preferences>,
    debugBuild: Boolean,
    private val nowMillis: () -> Long,
) : ViewModel() {

    @Inject constructor(
        store: VoiceNoteQueueStore,
        processor: VoiceNoteProcessor,
        switches: ProFeatureSwitches,
        history: TranscriptionHistoryRepository,
        dataStore: DataStore<Preferences>,
    ) : this(store, processor, switches, history, dataStore, BuildConfig.DEBUG, System::currentTimeMillis)

    val queue: StateFlow<VoiceNoteQueue> = store.queue

    val inHistory: StateFlow<Boolean> = dataStore.data
        .map { VoiceNoteHistoryRecorder.isOn(it, debugBuild) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    // Ids shown since the screen opened: a note read here stays on screen until it closes, as
    // iOS keeps a read card in the open stack, rather than vanishing under the user's finger.
    private val presented = HashSet<Long>()

    // Read marks being written. A mark that fails leaves its row unread, and the next emission of
    // the history writes it again: what is read is the row's state, not this screen's memory.
    private val marking = HashSet<Long>()

    /**
     * Voice notes in the history not yet read, newest first. Showing one is reading it, as iOS's
     * card marks its note opened once its result is on screen. Deleted from the history (its row,
     * « Effacer l'historique »), a note leaves this screen too.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val historyNotes: StateFlow<List<TranscriptionHistoryEntry>> = inHistory
        .flatMapLatest { on ->
            // Off, the history is not even read: the screen is the queue alone, as before #429.
            if (!on) flowOf(emptyList()) else history.observeAll().map { entries ->
                entries.filter {
                    it.source == TranscriptionSource.SHARED_FILE && (it.openedAtEpochMillis == null || it.id in presented)
                }
            }
        }
        .onEach { notes ->
            for (note in notes) {
                presented.add(note.id)
                if (note.openedAtEpochMillis == null && marking.add(note.id)) markRead(note.id)
            }
        }
        .catch { failure ->
            // The queue's notes still show; never log the failure itself, it may quote a row.
            Timber.e("Voice notes from history failed to load (%s)", failure::class.java.simpleName)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val switchOn: StateFlow<Boolean> = switches.values
        .map { it.getValue(ProFeature.VOICE_NOTES) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Pro and the switch on: waiting notes run only then, as on iOS. */
    val isAvailable: StateFlow<Boolean> = switches.isAvailable(ProFeature.VOICE_NOTES)
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        // A queue left waiting (process killed, Pro back, switch back on) resumes when the
        // screen opens, as iOS resumes when the app comes forward.
        viewModelScope.launch { isAvailable.collect { if (it) processor.kick() } }
    }

    fun setSwitch(isOn: Boolean) {
        viewModelScope.launch { switches.set(ProFeature.VOICE_NOTES, isOn) }
    }

    fun retry(note: VoiceNote) = processor.retry(note)

    fun delete(note: VoiceNote) {
        store.delete(note.id)
    }

    fun deleteFromHistory(entry: TranscriptionHistoryEntry) = writeHistory("delete") { history.deleteById(entry.id) }

    private fun markRead(id: Long) = writeHistory("read mark", done = { marking.remove(id) }) {
        history.markOpened(id, nowMillis())
    }

    private fun writeHistory(what: String, done: () -> Unit = {}, write: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                write()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                Timber.e("Voice note history %s failed (%s)", what, failure::class.java.simpleName)
            } finally {
                done()
            }
        }
    }
}
