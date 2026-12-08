package dev.pivisolutions.dictus.ime.ui

import dev.pivisolutions.dictus.ime.input.AutocorrectUndoOffer
import dev.pivisolutions.dictus.ime.input.DictationNotice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Priority of the toolbar's centre slot, as iOS `ToolbarCentreSlot.resolve` (#139). */
class ToolbarCentreSlotTest {

    private val notices = listOf(null) + DictationNotice.Message.entries
    private val flags = listOf(false, true)

    private fun forEveryCombination(check: (DictationNotice.Message?, Boolean, Boolean, Boolean, Boolean) -> Unit) {
        for (notice in notices) for (app in flags) for (undo in flags) for (suggestions in flags) for (paste in flags) {
            check(notice, app, undo, suggestions, paste)
        }
    }

    @Test
    fun `every combination resolves by the iOS order, error then app dictation then undo then suggestions then paste`() {
        forEveryCombination { notice, app, undo, suggestions, paste ->
            val expected = when {
                notice != null -> ToolbarCentreSlot.Error(notice)
                app -> ToolbarCentreSlot.AppDictationInProgress
                undo -> ToolbarCentreSlot.DictationUndo
                suggestions -> ToolbarCentreSlot.Suggestions
                paste -> ToolbarCentreSlot.Paste
                else -> ToolbarCentreSlot.Empty
            }
            assertEquals(
                "notice=$notice app=$app undo=$undo suggestions=$suggestions paste=$paste",
                expected,
                ToolbarCentreSlot.resolve(
                    notice = notice,
                    appDictationInProgress = app,
                    offersDictationUndo = undo,
                    hasSuggestions = suggestions,
                    offersPaste = paste,
                ),
            )
        }
    }

    // iOS testSuggestionsOutrankPaste: mid-word the user is typing, not pasting.
    @Test
    fun `suggestions outrank paste`() {
        assertEquals(
            ToolbarCentreSlot.Suggestions,
            ToolbarCentreSlot.resolve(null, false, offersDictationUndo = false, hasSuggestions = true, offersPaste = true),
        )
    }

    // iOS testUndoOutranksPaste.
    @Test
    fun `undo outranks paste`() {
        assertEquals(
            ToolbarCentreSlot.DictationUndo,
            ToolbarCentreSlot.resolve(null, false, offersDictationUndo = true, hasSuggestions = false, offersPaste = true),
        )
    }

    // iOS testPasteOutranksEveryIdleOccupant: here the idle bar is only the empty one.
    @Test
    fun `paste outranks the empty bar`() {
        assertEquals(
            ToolbarCentreSlot.Paste,
            ToolbarCentreSlot.resolve(null, false, offersDictationUndo = false, hasSuggestions = false, offersPaste = true),
        )
    }

    // With the setting off the flag is always false, and the bar resolves as before #420.
    @Test
    fun `without paste the bar resolves as it did before`() {
        forEveryCombination { notice, app, undo, suggestions, _ ->
            assertEquals(
                ToolbarCentreSlot.resolve(notice, app, undo, suggestions),
                ToolbarCentreSlot.resolve(notice, app, undo, suggestions, offersPaste = false),
            )
        }
    }

    @Test
    fun `an error hides the app dictation notice, the undo and the suggestions`() {
        assertEquals(
            ToolbarCentreSlot.Error(DictationNotice.Message.Failed),
            ToolbarCentreSlot.resolve(
                DictationNotice.Message.Failed,
                appDictationInProgress = true,
                offersDictationUndo = true,
                hasSuggestions = true,
            ),
        )
    }

    // D2 (iOS dev): the #248 notice takes iOS recoveredTranscription's rung, below the error.
    @Test
    fun `the app dictation notice hides the undo and the suggestions`() {
        assertEquals(
            ToolbarCentreSlot.AppDictationInProgress,
            ToolbarCentreSlot.resolve(
                notice = null,
                appDictationInProgress = true,
                offersDictationUndo = true,
                hasSuggestions = true,
            ),
        )
    }

    @Test
    fun `undo hides the suggestions`() {
        assertEquals(
            ToolbarCentreSlot.DictationUndo,
            ToolbarCentreSlot.resolve(
                notice = null,
                appDictationInProgress = false,
                offersDictationUndo = true,
                hasSuggestions = true,
            ),
        )
    }

    @Test
    fun `the menu yields to every occupant but paste and the empty slot`() {
        DictationNotice.Message.entries.forEach {
            assertTrue(ToolbarCentreSlot.Error(it).evictsHamburger)
        }
        assertTrue(ToolbarCentreSlot.AppDictationInProgress.evictsHamburger)
        assertTrue(ToolbarCentreSlot.DictationUndo.evictsHamburger)
        assertTrue(ToolbarCentreSlot.Suggestions.evictsHamburger)
        assertFalse(ToolbarCentreSlot.Paste.evictsHamburger)
        assertFalse(ToolbarCentreSlot.Empty.evictsHamburger)
    }

    @Test
    fun `the menu shows only on an empty bar or beside paste, for every combination`() {
        forEveryCombination { notice, app, undo, suggestions, paste ->
            val slot = ToolbarCentreSlot.resolve(notice, app, undo, suggestions, paste)
            assertEquals(
                "notice=$notice app=$app undo=$undo suggestions=$suggestions paste=$paste",
                notice == null && !app && !undo && !suggestions,
                !slot.evictsHamburger,
            )
        }
    }

    @Test
    fun `a typed word without any suggestion leaves the bar empty, as iOS`() {
        assertFalse(ToolbarCentreSlot.hasSuggestions(emptyList()))
        assertTrue(ToolbarCentreSlot.hasSuggestions(listOf("bonjour")))
    }

    @Test
    fun `a word whose completions are still looked up keeps the row`() {
        assertTrue(ToolbarCentreSlot.hasSuggestions(emptyList(), pendingWord = "Bonj"))
        assertFalse(ToolbarCentreSlot.hasSuggestions(emptyList(), pendingWord = ""))
    }

    @Test
    fun `only a pending completion of a typed word counts, never a prediction`() {
        val completion = SuggestionPresentationMode.COMPLETION
        val prediction = SuggestionPresentationMode.PREDICTION
        assertEquals("Bonj", ToolbarCentreSlot.pendingWord(true, completion, "Bonj"))
        assertEquals("", ToolbarCentreSlot.pendingWord(false, completion, "Bonj"))
        assertEquals("", ToolbarCentreSlot.pendingWord(true, prediction, "Bonj"))
    }

    // #276: the undo chip sits in the suggestion row, so it alone fills the slot, suggestions off
    // included (decided by Pierre: it is the only way left to revert a correction).
    @Test
    fun `the autocorrect undo chip alone counts as a suggestion`() {
        assertTrue(ToolbarCentreSlot.hasSuggestions(emptyList(), AutocorrectUndoOffer("helo", 1)))
    }

    // --- « Coller la transcription » (#439, iOS `ToolbarCentreSlot.resolve` l. 178-182) ---

    @Test
    fun `the paste transcription pill comes after the error and the app dictation, before everything else`() {
        forEveryCombination { notice, app, undo, suggestions, paste ->
            val expected = when {
                notice != null -> ToolbarCentreSlot.Error(notice)
                app -> ToolbarCentreSlot.AppDictationInProgress
                else -> ToolbarCentreSlot.PasteTranscription
            }
            assertEquals(
                "notice=$notice app=$app undo=$undo suggestions=$suggestions paste=$paste",
                expected,
                ToolbarCentreSlot.resolve(notice, app, undo, suggestions, paste, offersPasteTranscription = true),
            )
        }
    }

    @Test
    fun `the paste transcription pill takes the menu's place, as iOS`() {
        assertTrue(ToolbarCentreSlot.PasteTranscription.evictsHamburger)
    }
}
