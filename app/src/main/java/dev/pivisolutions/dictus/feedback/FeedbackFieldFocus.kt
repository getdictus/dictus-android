package dev.pivisolutions.dictus.feedback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo

/**
 * Which field of the feedback form has the focus, kept across a rotation, a fold or an unfold
 * (#527).
 *
 * WHY: the activity is rebuilt on those changes. The typed text lives in the activity-scoped
 * view model and comes back, but Compose does not save the focus, so the field came back
 * unfocused and the keyboard closed. The focused field's tag is saved with the screen's state
 * and asked for again once the rebuilt window has the focus.
 */
internal class FeedbackFieldFocus(private val saved: MutableState<String?>) {

    private val requesters = mutableMapOf<String, FocusRequester>()

    // The field focused in this composition. Not saved: it tells a real loss of focus from the
    // unfocused state every field reports when it is first composed, which must not wipe the
    // tag just restored.
    private var focusedNow: String? = null

    /** Tag of the field to focus again after the screen is rebuilt, if any. */
    val savedTag: String? get() = saved.value

    fun modifier(tag: String): Modifier = Modifier
        .focusRequester(requesters.getOrPut(tag) { FocusRequester() })
        .onFocusChanged { onFocusChanged(tag, it.isFocused) }

    fun onFocusChanged(tag: String, isFocused: Boolean) {
        if (isFocused) {
            focusedNow = tag
            saved.value = tag
        } else if (focusedNow == tag) {
            focusedNow = null
            saved.value = null
        }
    }

    /** Focuses the saved field again, unless it already has the focus. True if it asked. */
    fun restore(): Boolean {
        val tag = saved.value ?: return false
        if (focusedNow == tag) return false
        val requester = requesters[tag] ?: return false
        requester.requestFocus()
        return true
    }

    /** Forgets the field, so leaving the form and coming back does not reopen the keyboard. */
    fun forget() {
        saved.value = null
    }
}

@Composable
internal fun rememberFeedbackFieldFocus(): FeedbackFieldFocus {
    val saved = rememberSaveable { mutableStateOf<String?>(null) }
    return remember(saved) { FeedbackFieldFocus(saved) }
}

/**
 * Gives the focus back to the saved field and opens the keyboard, as « Essayez maintenant »
 * does (`OnboardingTestRecordingScreen`). [enabled] is false while the fields are not on screen.
 *
 * WHY WAIT FOR THE WINDOW FOCUS (#379): a show request made before the rebuilt window has the
 * focus is dropped by the system, and the field is left focused with no keyboard.
 */
@Composable
internal fun RestoreFeedbackFieldFocus(focus: FeedbackFieldFocus, enabled: Boolean) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(isWindowFocused, enabled) {
        if (isWindowFocused && enabled && focus.restore()) keyboardController?.show()
    }
}
