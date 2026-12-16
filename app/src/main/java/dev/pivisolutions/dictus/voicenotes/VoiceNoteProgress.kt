package dev.pivisolutions.dictus.voicenotes

/**
 * What the user sees while a shared voice note is transcribed (#428), where iOS has its Live
 * Activity. An interface so the processor's promise, hidden when the run ends however it ends, is
 * tested without a notification manager.
 */
interface VoiceNoteProgress {
    fun show()
    fun hide()
}
