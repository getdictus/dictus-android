package dev.pivisolutions.dictus.voicenotes

/**
 * The dictation engine as the voice note queue sees it (#204). An interface so the processor's
 * rules can be tested without a service or a model.
 */
interface VoiceNoteEngine {

    /** Suspends while a dictation runs: a voice note never starts a chunk under one, as on iOS. */
    suspend fun awaitNoDictation()

    /** The chunk's spoken text, empty for silence, or null when the engine could not transcribe it. */
    suspend fun transcribeChunk(samples: FloatArray): VoiceNoteChunk?
}

/** What a chunk said, and the model and language that read it (#429). */
data class VoiceNoteChunk(val text: String, val readWith: VoiceNoteReading)

/**
 * The model and language a chunk was read with, iOS `DictationCoordinator.transcribeVoiceNoteChunk`'s
 * `policy`: the history records the engine that read the note, not the settings when it is saved.
 */
data class VoiceNoteReading(val modelKey: String, val language: String)
