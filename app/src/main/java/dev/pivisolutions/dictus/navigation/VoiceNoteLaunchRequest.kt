package dev.pivisolutions.dictus.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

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

/**
 * Hands [request]'s note to the History entry this runs in, once: [open] gets it, then the entry
 * forgets it, so a rotation after the note was closed does not open it again. Opening before the
 * History has loaded is [open]'s to defer.
 */
@Composable
internal fun DeliverVoiceNoteRequest(request: VoiceNoteLaunchRequest, open: (String) -> Unit) {
    // Saved with the entry: a rotation before delivery still delivers.
    var requested by rememberSaveable { mutableStateOf(request.take()) }
    LaunchedEffect(requested) {
        requested?.let {
            open(it)
            requested = null
        }
    }
}
