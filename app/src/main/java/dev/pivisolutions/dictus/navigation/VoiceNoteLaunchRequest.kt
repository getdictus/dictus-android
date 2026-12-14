package dev.pivisolutions.dictus.navigation

import androidx.compose.runtime.saveable.Saver

/**
 * The note the keyboard's « Ouvrir dans Dictus » asked for (#428), handed to the first History
 * screen only: a later visit to the History shows its list, not that note again.
 *
 * Saved with the screen, so a rotation does not hand it out a second time.
 */
class VoiceNoteLaunchRequest(private var voiceNoteId: String?) {

    /** The requested note the first time, null after. */
    fun take(): String? = voiceNoteId.also { voiceNoteId = null }

    companion object {
        // "" once taken: a null save would restore the activity's original request.
        val Saver: Saver<VoiceNoteLaunchRequest, String> = Saver(
            save = { it.voiceNoteId.orEmpty() },
            restore = { VoiceNoteLaunchRequest(it.ifEmpty { null }) },
        )
    }
}
