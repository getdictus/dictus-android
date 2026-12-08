package dev.pivisolutions.dictus.ime.input

/**
 * Whether a finished keyboard dictation may be typed into the editor in front of the keyboard
 * now, or must wait for the « Coller la transcription » pill (#439).
 *
 * Port of iOS `KeyboardPolishCoordinator` (develop 4a34f34, l. 307-321): the text goes only into
 * the field the dictation started in, with the keyboard still in front of it. The transcription
 * runs for seconds after the stop, and by the time it answers the user may have left the field,
 * switched app or closed the keyboard; typing it into whatever editor is focused then puts a
 * dictation in a field the user never dictated into, the iOS #881 bug. Android typed it there,
 * or lost it from the keyboard when no editor was bound.
 *
 * Only with the debug switch on (`PreferenceKeys.DEBUG_PASTE_TRANSCRIPTION`). Off, every
 * dictation is typed as before.
 */
object DictationDelivery {

    sealed interface Decision {
        /** Type it now, as before. */
        data object Insert : Decision

        /** Never type it on its own: offer it as the pill. */
        data class Offer(val reason: Reason) : Decision
    }

    /** iOS `polishInsertionRefused reason=`, in the keyboard's log. */
    enum class Reason(val logName: String) {
        /** No editor is bound: the field was left and none took its place. */
        NO_EDITOR("no-editor"),

        /** The keyboard is hidden, iOS `off-screen`. */
        OFF_SCREEN("off-screen"),

        /** Another field, or the same one focused again, iOS `different-document`. */
        DIFFERENT_FIELD("different-field"),
    }

    /**
     * @param editorSessionAtStart the keyboard's editor session when the mic was tapped.
     * @param editorSession the session now; a new focus starts a new one, a restart does not.
     */
    fun decide(
        enabled: Boolean,
        hasEditor: Boolean,
        isKeyboardShown: Boolean,
        editorSessionAtStart: Int,
        editorSession: Int,
    ): Decision = when {
        !enabled -> Decision.Insert
        !hasEditor -> Decision.Offer(Reason.NO_EDITOR)
        !isKeyboardShown -> Decision.Offer(Reason.OFF_SCREEN)
        editorSession != editorSessionAtStart -> Decision.Offer(Reason.DIFFERENT_FIELD)
        else -> Decision.Insert
    }
}
