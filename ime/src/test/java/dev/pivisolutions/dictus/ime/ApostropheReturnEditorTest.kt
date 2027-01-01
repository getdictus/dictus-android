package dev.pivisolutions.dictus.ime

import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.ime.input.ReturnKeyStyle
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/**
 * Where a tap on Return's top border, under the apostrophe, may become the apostrophe (#443): only
 * in a field that allows suggestions, with nothing selected. Anywhere else Return stays Return.
 *
 * The keyboard service's own screen, French AZERTY, on a real field.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [35],
    application = BilingualWordCaptureTest.TestApplication::class,
    qualifiers = "w393dp-h829dp-440dpi",
)
class ApostropheReturnEditorTest {
    @get:Rule val composeRule = createComposeRule()

    private val application get() = ApplicationProvider.getApplicationContext<BilingualWordCaptureTest.TestApplication>()
    private lateinit var controller: ServiceController<DictusImeService>
    private lateinit var field: EditText
    private var contextReads = 0
    private val actions = mutableListOf<Int>()
    private val keys = mutableListOf<Int>()

    @Before
    fun setUp() {
        runBlocking {
            application.store.edit {
                it[PreferenceKeys.KEYBOARD_LANGUAGE] = "fr"
                it[PreferenceKeys.AUTOCORRECT_ENABLED] = false
                it[PreferenceKeys.SUGGESTIONS_ENABLED] = false
            }
        }
        controller = Robolectric.buildService(DictusImeService::class.java).create()
    }

    @After
    fun tearDown() {
        controller.destroy()
    }

    @Test
    fun `nothing selected in an ordinary field, the border types the apostrophe`() {
        showKeyboard()
        for (word in ELIDED) {
            open(word, MULTI_LINE, EditorInfo.IME_ACTION_NONE)
            tapReturnBorder(EditorInfo.IME_ACTION_NONE)
            assertEquals("$word'", field.text.toString())
        }
    }

    @Test
    fun `text selected after an elided word, the border is Return`() {
        showKeyboard()
        for (word in ELIDED) {
            open(word + "hat", MULTI_LINE, EditorInfo.IME_ACTION_NONE, selectionStart = word.length)
            tapReturnBorder(EditorInfo.IME_ACTION_NONE)
            // The field gets the Enter key and replaces the selection itself.
            assertEquals("text, keys", "${word}hat" to listOf(KeyEvent.KEYCODE_ENTER), field.text.toString() to keys.toList())
        }
    }

    @Test
    fun `a web address, the border is the field's action and its text is not read`() =
        assertFieldAction(InputType.TYPE_TEXT_VARIATION_URI)

    @Test
    fun `a password, the border is the field's action and its text is not read`() =
        assertFieldAction(InputType.TYPE_TEXT_VARIATION_PASSWORD)

    private fun assertFieldAction(variation: Int) {
        showKeyboard()
        for (word in ELIDED) {
            open(word, InputType.TYPE_CLASS_TEXT or variation, EditorInfo.IME_ACTION_GO)
            tapReturnBorder(EditorInfo.IME_ACTION_GO)
            assertEquals(
                "text, field actions, reads of the text before the cursor",
                Triple(word, listOf(EditorInfo.IME_ACTION_GO), 0),
                Triple(field.text.toString(), actions.toList(), contextReads),
            )
        }
    }

    private fun showKeyboard() {
        open("", MULTI_LINE, EditorInfo.IME_ACTION_NONE)
        composeRule.setContent { controller.get().KeyboardContent() }
        composeRule.waitForIdle()
    }

    /** Opens a field that holds [text], selected from [selectionStart] to its end. */
    private fun open(text: String, type: Int, action: Int, selectionStart: Int = text.length) {
        field = EditText(application).apply {
            inputType = type
            setText(text)
            setSelection(selectionStart, text.length)
        }
        val info = EditorInfo().apply {
            inputType = type
            imeOptions = action
            packageName = "test"
            initialSelStart = selectionStart
            initialSelEnd = text.length
        }
        val connection = checkNotNull(field.onCreateInputConnection(EditorInfo()))
        controller.get().onCreateInputMethodInterface().startInput(Recording(connection), info)
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
    }

    /** One tap, with only what it does recorded. [action] is the field's, which names the key. */
    private fun tapReturnBorder(action: Int) {
        actions.clear()
        keys.clear()
        contextReads = 0
        val apostrophe = composeRule.onNodeWithText("'", useUnmergedTree = true).fetchSemanticsNode().parent!!.boundsInRoot
        val returnKey = composeRule
            .onNodeWithContentDescription(ReturnKeyStyle.forEditor(action).label(SupportedLanguage.FRENCH), useUnmergedTree = true)
            .fetchSemanticsNode().parent!!.boundsInRoot
        composeRule.onRoot().performTouchInput {
            down(Offset((maxOf(apostrophe.left, returnKey.left) + apostrophe.right) / 2, returnKey.top + 2))
            up()
        }
        composeRule.waitForIdle()
    }

    private inner class Recording(target: InputConnection) : InputConnectionWrapper(target, false) {
        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? {
            contextReads++
            return super.getTextBeforeCursor(n, flags)
        }

        override fun performEditorAction(editorAction: Int): Boolean {
            actions += editorAction
            return true
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN) keys += event.keyCode
            return true
        }
    }

    private companion object {
        val ELIDED = listOf("c", "l", "qu")
        const val MULTI_LINE = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
    }
}
