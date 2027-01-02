package dev.pivisolutions.dictus.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueueStore
import dev.pivisolutions.dictus.debug.TranscriptionDebugStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

/**
 * Settings' « Effacer l'historique » row (#202), iOS `SettingsView.clearHistoryRow` and
 * `ClearHistory` (#906): how many transcriptions are saved, whether there is anything to delete,
 * and the call that deletes it.
 *
 * WHY the debug log too: the confirmation promises that every transcription saved on this device
 * is deleted. The history is one store; [TranscriptionDebugStore] (#295) is the other, keeping the
 * dictated text of every dictation for 7 days, Pro or not. Emptying only the history left that
 * sentence false.
 *
 * And the voice notes (#598): the failed ones and their audio, and the texts the keyboard offers.
 *
 * @param hasVoiceNotes whether a clear would take a voice note no history row leads to.
 */
@HiltViewModel
class HistoryClearViewModel(
    private val repository: TranscriptionHistoryRepository,
    private val debugStore: TranscriptionDebugStore,
    private val io: CoroutineDispatcher,
    forgetVoiceNotes: (voiceNoteIds: List<String>) -> Boolean = { true },
    lock: Mutex = Mutex(),
    clearKeyboard: () -> Boolean = { true },
    hasVoiceNotes: Flow<Boolean> = flowOf(false),
) : ViewModel() {

    @Inject constructor(
        repository: TranscriptionHistoryRepository,
        debugStore: TranscriptionDebugStore,
        voiceNoteQueue: VoiceNoteQueueStore,
        keyboardVoiceNotes: KeyboardVoiceNoteStore,
        historyLock: VoiceNoteHistoryLock,
    ) : this(
        repository, debugStore, Dispatchers.IO, voiceNoteQueue::forgetWithHistory, historyLock.mutex, keyboardVoiceNotes::clear,
        // A text past its 15 minutes counts while it is on disk: the clear removes it too.
        hasVoiceNotes = combine(voiceNoteQueue.queue, keyboardVoiceNotes.state) { queue, keyboard ->
            keyboard.notes.isNotEmpty() || queue.notes.any { it.goesWithHistory }
        },
    )

    private val deletion =
        HistoryDeletion(repository, forgetVoiceNotes, withdrawFromKeyboard = {}, forgetVoiceNotes, clearKeyboard, lock, io)

    // The History screen's generic error, shown by Settings as a toast, then consumed.
    private val _failure = MutableStateFlow<HistoryFailure?>(null)
    val failure: StateFlow<HistoryFailure?> = _failure.asStateFlow()

    fun consumeFailure() {
        _failure.value = null
    }

    val count: StateFlow<Int> = repository.observeAll()
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    // Nothing publishes a change to the log file, so it is read again by [refresh], as iOS reads
    // the journal when Settings appears and when the app comes back to the foreground.
    private val debugLogHasText = MutableStateFlow(false)

    /**
     * iOS `ClearHistory.hasSomethingToDelete`: the row stays while either store holds something (for
     * the debug log, its exported copy too), so a user without Pro, who has no history but a debug
     * log, still has a way to clear it. The same for a failed voice note or a text the keyboard
     * offers (#598).
     */
    val hasSomethingToDelete: StateFlow<Boolean> = combine(count, debugLogHasText, hasVoiceNotes) { count, log, voiceNotes ->
        count > 0 || log || voiceNotes
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { debugLogHasText.value = withContext(io) { debugStore.hasStoredText() } }
    }

    /**
     * iOS `ClearHistory.run`: empties the history, the debug log and the voice notes ([HistoryDeletion.clear]).
     *
     * The voice notes among the rows leave the queue first (#544), or the next run would save them
     * again. When the queue cannot be written (storage full), nothing is deleted, the debug log
     * included, and [failure] tells Settings to say so.
     */
    fun clear() {
        viewModelScope.launch {
            if (!deletion.clear()) {
                Timber.w("History not cleared: voice note queue write failed")
                _failure.value = HistoryFailure.DELETE
                return@launch
            }
            withContext(io) { debugStore.clear() }
            debugLogHasText.value = false
        }
    }
}
