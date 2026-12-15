package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.language.KeyboardLayout
import dev.pivisolutions.dictus.ime.language.KeyboardPanelRow
import dev.pivisolutions.dictus.ime.language.KeyboardPanelState
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The keyboard panel (#191) and the bar around it, iOS `KeyboardPanelView` and `ToolbarView.panelBar`. */
@RunWith(RobolectricTestRunner::class)
class KeyboardPanelUiTest {
    @get:Rule val composeRule = createComposeRule()

    // Switch off: ☰ is develop's, a tap cycles and nothing opens.
    @Test fun `with the panel off a tap on the menu cycles the language`() {
        var cycles = 0
        var toggles = 0
        setBar(panelEnabled = false, onCycle = { cycles++ }, onToggle = { toggles++ })

        composeRule.onNodeWithContentDescription("Keyboard menu").performClick()

        composeRule.runOnIdle {
            assertEquals(1, cycles)
            assertEquals(0, toggles)
        }
    }

    @Test fun `with the panel on a tap on the menu opens it instead of cycling`() {
        var cycles = 0
        var toggles = 0
        setBar(panelEnabled = true, onCycle = { cycles++ }, onToggle = { toggles++ })

        composeRule.onNodeWithContentDescription("Keyboard menu").performClick()

        composeRule.runOnIdle {
            assertEquals(0, cycles)
            assertEquals(1, toggles)
        }
    }

    // #486: with the panel on, TalkBack's activation opens it too, and its hold still opens Réglages.
    @Test fun `with the panel on TalkBack's actions never cycle the language`() {
        var cycles = 0
        var toggles = 0
        var settings = 0
        setBar(panelEnabled = true, onCycle = { cycles++ }, onToggle = { toggles++ }, onSettings = { settings++ })

        val menu = composeRule.onNodeWithContentDescription("Keyboard menu")
        menu.performSemanticsAction(SemanticsActions.OnClick)
        menu.performSemanticsAction(SemanticsActions.OnLongClick)

        composeRule.runOnIdle {
            assertEquals(0, cycles)
            assertEquals(1, toggles)
            assertEquals(1, settings)
        }
    }

    // iOS panelBar: ✕ where ☰ was, the gear, no mic and no centre slot.
    @Test fun `the open panel's bar has close and the gear, and no mic`() {
        var toggles = 0
        var settings = 0
        composeRule.setContent {
            DictusTheme {
                KeyboardToolbar(
                    onCycleLanguage = {},
                    onOpenSettings = { settings++ },
                    keyboardPanelEnabled = true,
                    isPanelOpen = true,
                    onPanelToggle = { toggles++ },
                    suggestions = listOf("bonjour"),
                    currentWord = "bonj",
                )
            }
        }

        composeRule.onNodeWithContentDescription("Microphone").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Keyboard menu").assertDoesNotExist()
        composeRule.onNodeWithText("bonjour").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Close menu").performClick()
        composeRule.onNodeWithContentDescription("Open Dictus").performClick()
        composeRule.runOnIdle {
            assertEquals(1, toggles)
            assertEquals(1, settings)
        }
    }

    @Config(qualifiers = "fr")
    @Test fun `the panel speaks iOS's French`() {
        composeRule.setContent {
            DictusTheme {
                KeyboardToolbar(onCycleLanguage = {}, onOpenSettings = {}, isPanelOpen = true)
                KeyboardPanel(state = PANEL, onSelectLanguage = {}, onSelectLayout = { _, _ -> })
            }
        }

        composeRule.onNodeWithContentDescription("Fermer le menu").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Ouvrir Dictus").assertIsDisplayed()
        composeRule.onNodeWithText("LANGUE DU CLAVIER").assertIsDisplayed()
        composeRule.onNodeWithText("DISPOSITION").assertIsDisplayed()
    }

    @Test fun `the active language is checked and each row shows its layout`() {
        composeRule.setContent {
            DictusTheme { KeyboardPanel(state = PANEL, onSelectLanguage = {}, onSelectLayout = { _, _ -> }) }
        }

        composeRule.onNodeWithText("KEYBOARD LANGUAGE").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Français").assertIsSelected()
        composeRule.onNodeWithContentDescription("English").assertIsNotSelected()
        composeRule.onNodeWithContentDescription("Français, AZERTY").assertIsSelected()
        composeRule.onNodeWithContentDescription("Français, QWERTY").assertIsNotSelected()
        composeRule.onNodeWithContentDescription("Deutsch, QWERTZ").assertIsSelected()
    }

    // Neither choice closes the panel: the caller writes it and the panel redraws from the store.
    @Test fun `a row picks its language and a pill picks that row's layout`() {
        val languages = mutableListOf<SupportedLanguage>()
        val layouts = mutableListOf<Pair<KeyboardLayout, SupportedLanguage>>()
        var state by mutableStateOf(PANEL)
        composeRule.setContent {
            DictusTheme {
                KeyboardPanel(
                    state = state,
                    onSelectLanguage = { language ->
                        languages += language
                        state = KeyboardPanelState(state.rows.map { it.copy(isActive = it.language == language) })
                    },
                    onSelectLayout = { layout, language -> layouts += layout to language },
                )
            }
        }

        composeRule.onNodeWithContentDescription("Deutsch").performClick()
        composeRule.onNodeWithContentDescription("English, AZERTY").performClick()

        composeRule.onNodeWithContentDescription("Deutsch").assertIsSelected()
        composeRule.onNodeWithContentDescription("Français").assertIsNotSelected()
        composeRule.runOnIdle {
            assertEquals(listOf(SupportedLanguage.GERMAN), languages)
            assertEquals(listOf(KeyboardLayout.AZERTY to SupportedLanguage.ENGLISH), layouts)
        }
    }

    private fun setBar(panelEnabled: Boolean, onCycle: () -> Unit, onToggle: () -> Unit, onSettings: () -> Unit = {}) {
        composeRule.setContent {
            DictusTheme {
                KeyboardToolbar(
                    onCycleLanguage = onCycle,
                    onOpenSettings = onSettings,
                    keyboardPanelEnabled = panelEnabled,
                    onPanelToggle = onToggle,
                )
            }
        }
    }

    private companion object {
        val PANEL = KeyboardPanelState(
            listOf(
                KeyboardPanelRow(SupportedLanguage.FRENCH, KeyboardLayout.AZERTY, isActive = true),
                KeyboardPanelRow(SupportedLanguage.ENGLISH, KeyboardLayout.QWERTY, isActive = false),
                KeyboardPanelRow(SupportedLanguage.SPANISH, KeyboardLayout.QWERTY, isActive = false),
                KeyboardPanelRow(SupportedLanguage.GERMAN, KeyboardLayout.QWERTZ, isActive = false),
            ),
        )
    }
}
