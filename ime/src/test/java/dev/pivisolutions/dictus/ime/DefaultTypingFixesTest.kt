package dev.pivisolutions.dictus.ime

import android.content.pm.ApplicationInfo
import android.os.Looper
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.datastore.preferences.core.booleanPreferencesKey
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
 * The typing fixes of #443 reach every installation, debuggable or not, whatever an older version
 * stored for the debug switch they had (`debug_ios_typing_fixes`): nothing reads it any more.
 *
 * The keyboard service's own screen types into a real field, French AZERTY: an overlapping e, r, t
 * roll, then, after « c », a tap at the top of Return under the apostrophe.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [35],
    application = BilingualWordCaptureTest.TestApplication::class,
    qualifiers = "w393dp-h829dp-440dpi",
)
class DefaultTypingFixesTest {
    @get:Rule val composeRule = createComposeRule()

    private val application get() = ApplicationProvider.getApplicationContext<BilingualWordCaptureTest.TestApplication>()
    private lateinit var field: EditText
    private lateinit var controller: ServiceController<DictusImeService>

    @Before
    fun setUp() {
        controller = Robolectric.buildService(DictusImeService::class.java)
    }

    @After
    fun tearDown() {
        controller.destroy()
    }

    @Test
    fun `a debug build that never wrote the old switch`() = assertFixed(stored = null, debuggable = true)

    @Test
    fun `a debug build with the old switch off`() = assertFixed(stored = false, debuggable = true)

    @Test
    fun `a debug build with the old switch on`() = assertFixed(stored = true, debuggable = true)

    @Test
    fun `a release that never wrote the old switch`() = assertFixed(stored = null, debuggable = false)

    @Test
    fun `a release with the old switch off`() = assertFixed(stored = false, debuggable = false)

    @Test
    fun `a release with the old switch on`() = assertFixed(stored = true, debuggable = false)

    private fun assertFixed(stored: Boolean?, debuggable: Boolean) {
        runBlocking {
            application.store.edit {
                it[PreferenceKeys.KEYBOARD_LANGUAGE] = "fr"
                it[PreferenceKeys.AUTOCORRECT_ENABLED] = false
                it[PreferenceKeys.SUGGESTIONS_ENABLED] = false
                if (stored != null) it[booleanPreferencesKey("debug_ios_typing_fixes")] = stored
            }
        }
        val service = controller.get()
        service.applicationInfo.apply {
            flags = if (debuggable) flags or ApplicationInfo.FLAG_DEBUGGABLE else flags and ApplicationInfo.FLAG_DEBUGGABLE.inv()
        }
        controller.create()
        openField(service)
        composeRule.setContent { service.KeyboardContent() }
        composeRule.waitForIdle()

        val (e, r, t) = listOf("e", "r", "t").map(::centre)
        composeRule.onRoot().performTouchInput {
            down(0, e)
            down(1, r)
            up(0)
            down(0, t)
            up(1)
            up(0)
        }
        composeRule.waitForIdle()
        assertEquals("the roll", "ert", field.text.toString().lowercase())

        openField(service)
        tap(centre("c"))
        val apostrophe = composeRule.onNodeWithText("'", useUnmergedTree = true).fetchSemanticsNode().parent!!.boundsInRoot
        val returnKey = composeRule
            .onNodeWithContentDescription(ReturnKeyStyle.NEWLINE.label(SupportedLanguage.FRENCH), useUnmergedTree = true)
            .fetchSemanticsNode().parent!!.boundsInRoot
        tap(Offset((maxOf(apostrophe.left, returnKey.left) + apostrophe.right) / 2, returnKey.top + 2))
        assertEquals("the apostrophe", "c'", field.text.toString().lowercase())
    }

    private fun centre(letter: String): Offset =
        composeRule.onNodeWithText(letter, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center

    private fun tap(point: Offset) {
        composeRule.onRoot().performTouchInput {
            down(point)
            up()
        }
        composeRule.waitForIdle()
    }

    private fun openField(service: DictusImeService) {
        field = EditText(application).apply { inputType = MULTI_LINE }
        val info = EditorInfo().apply {
            inputType = MULTI_LINE
            packageName = "test"
            initialSelStart = 0
            initialSelEnd = 0
        }
        service.onCreateInputMethodInterface().startInput(checkNotNull(field.onCreateInputConnection(EditorInfo())), info)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private companion object {
        const val MULTI_LINE = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
    }
}
