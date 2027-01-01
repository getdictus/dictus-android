package dev.pivisolutions.dictus.voicenotes

import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNote
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import dev.pivisolutions.dictus.core.voicenotes.SharedAudioDecoding
import dev.pivisolutions.dictus.core.voicenotes.VoiceNote
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteChunker
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteDecodeException
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteFailure
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueueStore
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteState
import dev.pivisolutions.dictus.history.TranscriptionHistoryEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.File
import kotlin.math.roundToInt

/**
 * Runs the voice note queue: decode, transcribe chunk by chunk, keep the text, offer it to the
 * keyboard. Port of iOS `VoiceNoteProcessor` (#204, keyboard delivery #428), without its Smart Mode
 * summary, which Android has no engine for. The Live Activity is an ongoing notification ([progress]).
 *
 * One run at a time, oldest note first. Each note asks the gate again, as iOS does: Pro can end
 * while a queue runs, and the waiting notes then stay waiting until it is back.
 *
 * The run lives in the app's process scope: it keeps going when the screen that started it
 * closes, and stops with the process. A note cut short goes back to waiting on the next start
 * (`VoiceNoteQueue.recoverInterrupted`).
 *
 * @param mayTranscribe Pro and the Voice notes switch on, read before each note.
 * @param decode a file to 16 kHz mono samples, [dev.pivisolutions.dictus.core.voicenotes.SharedAudioDecoder]
 *   in the app; blocking, so it is called on [scope]'s dispatcher, which is not the main one.
 * @param saveToHistory a finished note, its transcript, its length in milliseconds and what read its
 *   last chunk; the history's row when it took it, else null ([VoiceNoteHistoryRecorder], #429).
 * @param keyboard where a finished transcript is offered to the keyboard (#428).
 * @param progress shown while a note is transcribed, hidden when the run ends, however it ends.
 * @param historyLock shared with History deletions ([dev.pivisolutions.dictus.history.VoiceNoteHistoryLock], #544).
 */
class VoiceNoteProcessor(
    private val store: VoiceNoteQueueStore,
    private val engine: VoiceNoteEngine,
    private val mayTranscribe: suspend () -> Boolean,
    private val decode: (File) -> FloatArray,
    private val saveToHistory: suspend (VoiceNote, String, Long, VoiceNoteReading) -> TranscriptionHistoryEntry?,
    private val keyboard: KeyboardVoiceNoteStore,
    private val progress: VoiceNoteProgress,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    private val historyLock: Mutex = Mutex(),
) {
    private var run: Job? = null

    /**
     * Runs the queue after any run in progress. Safe to call on every arrival and every retry.
     *
     * WHY chained rather than skipped while a run is active: that run may be past its last look
     * at the queue, and a note added then would wait for the next arrival. A second pass that
     * finds nothing costs one read.
     */
    @Synchronized
    fun kick(): Job {
        val previous = run
        return scope.launch {
            previous?.join()
            drain()
        }.also { run = it }
    }

    fun retry(note: VoiceNote) {
        store.mutate { it.retry(note.id) }
        kick()
    }

    private suspend fun drain() {
        // Runs are chained, so no other run is transcribing now: a note still marked as being
        // transcribed was left so by a run whose last write failed, and waits again.
        store.mutate { it.recoverInterrupted() }
        var shown = false
        try {
            while (true) {
                val note = store.queue.value.next ?: return
                if (!mayTranscribe()) {
                    Timber.i("Voice notes paused: not entitled, waiting=%d", store.queue.value.notes.count { it.state == VoiceNoteState.Waiting })
                    return
                }
                if (!shown) progress.show().also { shown = true }
                // Stops at the first write that fails (storage full): going on would pick the same
                // note again and again.
                if (!transcribe(note)) return
            }
        } finally {
            // Success, failure or cancellation: the notification never outlives the run.
            if (shown) progress.hide()
        }
    }

    /** False when the queue could not be written, which ends the run. */
    private suspend fun transcribe(note: VoiceNote): Boolean {
        val startedAt = System.nanoTime()
        if (!store.mutate { queue -> queue.update(note.id) { it.copy(state = VoiceNoteState.Transcribing(0.0)) } }) {
            Timber.w("Voice note not claimed: queue write failed, id=%s", note.id.toString().take(8))
            return false
        }
        val file = store.audioFile(note) ?: return fail(note, VoiceNoteFailure.UNREADABLE, "audio missing")

        val samples = try {
            decode(file)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (e: VoiceNoteDecodeException) {
            return fail(note, failure(e), e.message ?: "decode")
        } catch (e: Exception) {
            return fail(note, VoiceNoteFailure.UNREADABLE, e.javaClass.simpleName)
        }
        val seconds = samples.size.toDouble() / SharedAudioDecoding.SAMPLE_RATE
        store.mutate { queue -> queue.update(note.id) { it.copy(durationSeconds = seconds.roundToInt()) } }

        val ranges = VoiceNoteChunker.ranges(samples)
        // Lengths and counts only: a voice note is someone else's words.
        Timber.i("Voice note started: id=%s, seconds=%d, chunks=%d", note.id.toString().take(8), seconds.roundToInt(), ranges.size)
        val parts = ArrayList<String>()
        // iOS keeps the policy of the chunk that read last (`policy = chunkResult.policy`).
        var readWith: VoiceNoteReading? = null
        for ((index, range) in ranges.withIndex()) {
            engine.awaitNoDictation()
            val chunk = try {
                engine.transcribeChunk(samples.copyOfRange(range.first, range.last + 1))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (e: Exception) {
                null
            } ?: return fail(note, VoiceNoteFailure.TRANSCRIPTION_FAILED, "chunk ${index + 1}/${ranges.size}")
            // A chunk of silence inside a note is not a failure of the note.
            if (chunk.text.isNotEmpty()) parts.add(chunk.text)
            readWith = chunk.readWith
            val progress = (index + 1).toDouble() / ranges.size
            store.mutate { queue -> queue.update(note.id) { it.copy(state = VoiceNoteState.Transcribing(progress)) } }
        }

        val transcript = parts.joinToString(" ")
        if (transcript.isEmpty() || readWith == null) return fail(note, VoiceNoteFailure.NO_SPEECH, "empty transcript")
        // Kept by the history: the note leaves the queue, iOS `VoiceNoteQueue.complete(savedToHistory:)`,
        // so deleting it there leaves no second copy here.
        // Truncated, not rounded: the card rounds it to seconds, and two roundings would read
        // 2.4995 s as 3 s in the history where the queue said 2 s.
        val millis = samples.size * 1000L / SharedAudioDecoding.SAMPLE_RATE
        // Check, save, drop from the queue and offer to the keyboard as one step, under the lock
        // History deletions take (#544): a deletion cannot land in between and bring the note back.
        return historyLock.withLock {
            // Its history row was deleted meanwhile, which took it out of the queue: saving it now
            // would bring the deleted note back.
            if (store.queue.value.note(note.id) == null) {
                Timber.i("Voice note deleted while transcribed: id=%s", note.id.toString().take(8))
                return@withLock true
            }
            val row = saveToHistory(note, transcript, millis, readWith)
            val saved = row != null
            if (!store.mutate { if (saved) it.remove(note.id) else it.complete(note.id, transcript) }) {
                // The note goes back to waiting on the next run, its audio kept: transcribed again
                // rather than lost. A note the history already took finds its row there and adds none.
                Timber.w("Voice note transcript not saved: queue write failed, id=%s", note.id.toString().take(8))
                return@withLock false
            }
            // Persist first, signal second, as iOS: the transcript is durable in the history or the
            // queue before the keyboard can show it. The history's text when it has the note: a row
            // kept from an earlier pass wins over this one.
            val offered = keyboard.publish(
                KeyboardVoiceNote(
                    id = note.id.toString(),
                    transcript = row?.text ?: transcript,
                    sharedAt = note.receivedAt,
                    transcribedAt = now(),
                    language = row?.requestedLanguage ?: readWith.language,
                    durationSeconds = seconds.roundToInt(),
                    inHistory = saved,
                ),
            )
            Timber.i(
                "Voice note finished: id=%s, chars=%d, savedToHistory=%b, offeredToKeyboard=%b, elapsedMs=%d",
                note.id.toString().take(8), transcript.length, saved, offered, (System.nanoTime() - startedAt) / 1_000_000,
            )
            true
        }
    }

    private fun fail(note: VoiceNote, failure: VoiceNoteFailure, detail: String): Boolean {
        Timber.w("Voice note failed: id=%s, failure=%s, detail=%s", note.id.toString().take(8), failure, detail)
        // A retry can end past the 7 days its note had: it goes now, in the same write (#598).
        return store.mutate { it.fail(note.id, failure).withoutExpired(now()) }
    }

    private fun failure(error: VoiceNoteDecodeException): VoiceNoteFailure = when (error) {
        is VoiceNoteDecodeException.TooLong -> VoiceNoteFailure.TOO_LONG
        is VoiceNoteDecodeException.Empty -> VoiceNoteFailure.NO_SPEECH
        is VoiceNoteDecodeException.NoAudioTrack -> VoiceNoteFailure.UNSUPPORTED_FORMAT
        is VoiceNoteDecodeException.Unreadable -> VoiceNoteFailure.UNREADABLE
    }
}
