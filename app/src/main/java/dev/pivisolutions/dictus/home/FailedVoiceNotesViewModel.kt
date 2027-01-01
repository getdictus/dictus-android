package dev.pivisolutions.dictus.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.pivisolutions.dictus.core.premium.ProFeature
import dev.pivisolutions.dictus.core.premium.ProFeatureSwitches
import dev.pivisolutions.dictus.core.voicenotes.VoiceNote
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueueStore
import dev.pivisolutions.dictus.voicenotes.VoiceNoteProcessor
import dev.pivisolutions.dictus.voicenotes.VoiceNoteTranscriptionService
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * Home's card of the voice notes that failed and whose audio is kept (#598).
 *
 * @param mayTranscribe Pro and the Voice notes switch on: without both a retry would only leave the
 *   note waiting, so « Réessayer » is not offered. « Supprimer » always is.
 * @param startRun keeps the process alive during the retry, as a share does; the retry goes on
 *   without it when Android refuses.
 */
@HiltViewModel
class FailedVoiceNotesViewModel(
    private val queue: VoiceNoteQueueStore,
    private val processor: VoiceNoteProcessor,
    mayTranscribe: Flow<Boolean>,
    private val startRun: () -> Unit,
    private val io: CoroutineDispatcher,
) : ViewModel() {

    @Inject constructor(
        queue: VoiceNoteQueueStore,
        processor: VoiceNoteProcessor,
        switches: ProFeatureSwitches,
        @ApplicationContext context: Context,
    ) : this(
        queue, processor, switches.isAvailable(ProFeature.VOICE_NOTES),
        startRun = { VoiceNoteTranscriptionService.start(context) }, Dispatchers.IO,
    )

    val notes: StateFlow<List<VoiceNote>> = queue.queue
        .map { queue -> queue.notes.filter { it.isFailedWithAudio } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val canRetry: StateFlow<Boolean> = mayTranscribe.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun retry(note: VoiceNote) {
        viewModelScope.launch(io) {
            processor.retry(note)
            startRun()
        }
    }

    /** Takes the note and its audio away: one write of the queue, whose sweep deletes the file. */
    fun delete(id: UUID) {
        viewModelScope.launch(io) { queue.delete(id) }
    }
}
