package dev.pivisolutions.dictus.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueueStore
import dev.pivisolutions.dictus.debug.TranscriptionDebugStore
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import timber.log.Timber

data class HistoryUiState(
    val isLoading: Boolean = true,
    val entries: List<TranscriptionHistoryEntry> = emptyList(),
    val pendingDeleteId: Long? = null,
    val isClearPending: Boolean = false,
    val selectedEntryId: Long? = null,
    val failure: HistoryFailure? = null,
)

enum class HistoryFailure { LOAD, DELETE }

/**
 * @param withdrawFromKeyboard takes a deleted voice note out of the keyboard too, iOS
 *   `HistoryView.delete` (#428).
 * @param forgetVoiceNotes takes deleted voice notes out of the queue before their rows go, false
 *   when the queue could not be written ([VoiceNoteQueueStore.forget], #544).
 * @param clearVoiceNotes the same for « Effacer l'historique », which takes more ([HistoryDeletion], #598).
 * @param clearKeyboard empties the keyboard's voice notes, false when it could not be written.
 * @param lock shared with the voice note processor's save ([VoiceNoteHistoryLock], #544).
 */
@HiltViewModel
class HistoryViewModel(
    private val repository: TranscriptionHistoryRepository,
    private val debugStore: TranscriptionDebugStore,
    private val io: CoroutineDispatcher,
    private val withdrawFromKeyboard: (voiceNoteId: String) -> Unit = {},
    forgetVoiceNotes: (voiceNoteIds: List<String>) -> Boolean = { true },
    lock: Mutex = Mutex(),
    clearVoiceNotes: (voiceNoteIds: List<String>) -> Boolean = forgetVoiceNotes,
    clearKeyboard: () -> Boolean = { true },
) : ViewModel() {

    @Inject constructor(
        repository: TranscriptionHistoryRepository,
        debugStore: TranscriptionDebugStore,
        keyboardVoiceNotes: KeyboardVoiceNoteStore,
        voiceNoteQueue: VoiceNoteQueueStore,
        historyLock: VoiceNoteHistoryLock,
    ) : this(
        repository, debugStore, Dispatchers.IO, { keyboardVoiceNotes.withdraw(it) }, voiceNoteQueue::forget, historyLock.mutex,
        voiceNoteQueue::forgetWithHistory, keyboardVoiceNotes::clear,
    )

    private val deletion = HistoryDeletion(repository, forgetVoiceNotes, withdrawFromKeyboard, clearVoiceNotes, clearKeyboard, lock, io)

    // A voice note to open once the history has loaded: « Ouvrir dans Dictus » from the keyboard.
    private var pendingVoiceNoteId: String? = null

    private val _uiState = MutableStateFlow(HistoryUiState())
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                repository.observeAll().collect { entries ->
                    val selectedEntryId = _uiState.value.selectedEntryId
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        // Insertion order, newest first: the DAO's order and the cap's.
                        entries = entries.sortedByDescending { it.id },
                        selectedEntryId = selectedEntryId?.takeIf { selectedId ->
                            entries.any { it.id == selectedId }
                        },
                        failure = null,
                    )
                    pendingVoiceNoteId?.let(::openVoiceNote)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                Timber.e("Transcription history load failed")
                _uiState.value = _uiState.value.copy(isLoading = false, failure = HistoryFailure.LOAD)
            }
        }
    }

    fun requestDelete(id: Long) {
        if (_uiState.value.entries.any { it.id == id }) {
            _uiState.value = _uiState.value.copy(pendingDeleteId = id)
        }
    }

    fun openDetail(id: Long) {
        val entry = _uiState.value.entries.firstOrNull { it.id == id } ?: return
        _uiState.value = _uiState.value.copy(selectedEntryId = id)
        // Opening a voice note here is reading it (iOS `VoiceNoteResultView`, #429).
        if (entry.isUnreadVoiceNote) {
            viewModelScope.launch {
                try {
                    repository.markOpened(id, System.currentTimeMillis())
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    Timber.e("Voice note read mark failed")
                }
            }
        }
    }

    /** Opens the history row of a shared voice note, now or as soon as the history has loaded. */
    fun openVoiceNote(voiceNoteId: String) {
        val entry = _uiState.value.entries.firstOrNull { it.voiceNoteId == voiceNoteId }
        pendingVoiceNoteId = if (entry == null && _uiState.value.isLoading) voiceNoteId else null
        entry?.let { openDetail(it.id) }
    }

    fun closeDetail() {
        _uiState.value = _uiState.value.copy(selectedEntryId = null)
    }

    fun cancelDelete() {
        _uiState.value = _uiState.value.copy(pendingDeleteId = null)
    }

    fun confirmDelete() {
        val id = _uiState.value.pendingDeleteId ?: return
        val voiceNoteId = _uiState.value.entries.firstOrNull { it.id == id }?.voiceNoteId
        _uiState.value = _uiState.value.copy(pendingDeleteId = null)
        viewModelScope.launch {
            try {
                if (!deletion.delete(id, voiceNoteId)) {
                    _uiState.value = _uiState.value.copy(failure = HistoryFailure.DELETE)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                Timber.e("Transcription history deletion failed")
                _uiState.value = _uiState.value.copy(failure = HistoryFailure.DELETE)
            }
        }
    }

    fun requestClear() {
        if (_uiState.value.entries.isNotEmpty()) {
            _uiState.value = _uiState.value.copy(isClearPending = true)
        }
    }

    fun cancelClear() {
        _uiState.value = _uiState.value.copy(isClearPending = false)
    }

    fun confirmClear() {
        if (!_uiState.value.isClearPending) return
        _uiState.value = _uiState.value.copy(isClearPending = false)
        viewModelScope.launch {
            try {
                // Same sentence as Settings' row, so the same two stores (iOS `ClearHistory.run`, #906).
                // The queue cannot be written: nothing is deleted, or a voice note would come back.
                if (!deletion.clear()) {
                    _uiState.value = _uiState.value.copy(failure = HistoryFailure.DELETE)
                    return@launch
                }
                withContext(io) { debugStore.clear() }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                Timber.e("Transcription history clear failed")
                // Same generic, dismissible message as a single deletion.
                _uiState.value = _uiState.value.copy(failure = HistoryFailure.DELETE)
            }
        }
    }

    fun consumeFailure() {
        if (_uiState.value.failure == HistoryFailure.DELETE) {
            _uiState.value = _uiState.value.copy(failure = null)
        }
    }
}
