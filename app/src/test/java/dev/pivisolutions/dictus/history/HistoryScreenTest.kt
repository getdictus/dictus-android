package dev.pivisolutions.dictus.history

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.navigation.swipeBack
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HistoryScreenTest {
    @get:Rule val composeRule = createComposeRule()
    private var previousLocale: Locale = Locale.getDefault()

    @Before fun setUp() {
        previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After fun tearDown() = Locale.setDefault(previousLocale)

    @Test
    fun `loading is not briefly presented as empty`() {
        composeRule.setContent {
            DictusTheme { HistoryScreen(HistoryUiState(), {}, {}, {}, {}) }
        }
        composeRule.onNodeWithTag("history_loading").assertIsDisplayed()
        composeRule.onNodeWithTag("history_empty").assertDoesNotExist()
    }

    @Test
    fun `swipe down from loading invokes back`() {
        assertNonListStateSwipeInvokesBack(HistoryUiState(), "history_loading")
    }

    @Test
    fun `empty and list states create only their intended content`() {
        composeRule.setContent {
            DictusTheme {
                HistoryScreen(HistoryUiState(isLoading = false), {}, {}, {}, {})
            }
        }
        composeRule.onNodeWithTag("history_empty").assertIsDisplayed()
        composeRule.onNodeWithTag("history_list").assertDoesNotExist()
    }

    @Test
    fun `swipe down from empty invokes back`() {
        assertNonListStateSwipeInvokesBack(
            HistoryUiState(isLoading = false),
            "history_empty",
        )
    }

    @Test
    fun `load failure is generic and is not presented as empty`() {
        composeRule.setContent {
            DictusTheme {
                HistoryScreen(
                    HistoryUiState(isLoading = false, failure = HistoryFailure.LOAD),
                    {}, {}, {}, {},
                )
            }
        }
        composeRule.onNodeWithTag("history_error").assertIsDisplayed()
        composeRule.onNodeWithTag("history_empty").assertDoesNotExist()
    }

    @Test
    fun `swipe down from load failure invokes back`() {
        assertNonListStateSwipeInvokesBack(
            HistoryUiState(isLoading = false, failure = HistoryFailure.LOAD),
            "history_error",
        )
    }

    @Test
    fun `list scroll remains available and only an unconsumed pull at top invokes back`() {
        var backCalls = 0
        var deleteRequests = 0
        val entries = (1L..30L).map { entry(it, "preview $it") }
        composeRule.setContent {
            DictusTheme {
                HistoryScreen(
                    state = HistoryUiState(isLoading = false, entries = entries),
                    onBack = { backCalls++ },
                    onRequestDelete = { deleteRequests++ },
                    onCancelDelete = {},
                    onConfirmDelete = {},
                )
            }
        }

        composeRule.onNodeWithTag("history_list").performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_card_1").assertDoesNotExist()
        assertEquals(0, backCalls)
        assertEquals(0, deleteRequests)

        composeRule.onNodeWithTag("history_list").performScrollToIndex(0)
        composeRule.onNodeWithTag("history_list").performTouchInput { swipeDown() }
        composeRule.waitForIdle()
        assertEquals(1, backCalls)
        assertEquals(0, deleteRequests)
    }

    @Test
    fun `card shows requested automatic duration and accessible confirmed deletion`() {
        var requestedId: Long? = null
        var confirmed = 0
        val entry = entry(42, "A private preview which is deliberately long enough to occupy two lines")
        var state by mutableStateOf(HistoryUiState(isLoading = false, entries = listOf(entry)))
        composeRule.setContent {
            DictusTheme {
                HistoryScreen(
                    state = state,
                    onBack = {},
                    onRequestDelete = { requestedId = it },
                    onCancelDelete = {},
                    onConfirmDelete = { confirmed++ },
                )
            }
        }

        composeRule.onNodeWithTag("history_card_42").assertExists()
        composeRule.onNodeWithText("Automatic", substring = true).assertExists()
        composeRule.onNodeWithText("12 seconds", substring = true).assertExists()
        composeRule.onNodeWithContentDescription("Delete transcription").performClick()
        assertEquals(42L, requestedId)

        composeRule.runOnIdle { state = state.copy(pendingDeleteId = 42) }
        composeRule.onNodeWithText("Delete this transcription?").assertExists()
        composeRule.onNodeWithText("Delete", useUnmergedTree = true).performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun `cancel confirmation does not delete`() {
        var cancelled = 0
        var confirmed = 0
        composeRule.setContent {
            DictusTheme {
                HistoryScreen(
                    HistoryUiState(isLoading = false, entries = listOf(entry(7, "preview")), pendingDeleteId = 7),
                    {}, {}, { cancelled++ }, { confirmed++ },
                )
            }
        }
        composeRule.onNodeWithText("Cancel").performClick()
        assertEquals(1, cancelled)
        assertEquals(0, confirmed)
    }

    @Test
    fun `a back swipe on the detail returns to the list once released, not when cancelled`() {
        var backs = 0
        var state by mutableStateOf(
            HistoryUiState(isLoading = false, entries = listOf(entry(9, "Synthetic text")), selectedEntryId = 9),
        )
        lateinit var dispatcher: OnBackPressedDispatcher
        composeRule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            DictusTheme {
                HistoryScreen(
                    state = state,
                    onBack = { backs++ },
                    onOpenDetail = {},
                    onCloseDetail = { state = state.copy(selectedEntryId = null) },
                    onCopy = {},
                    onShare = {},
                    onRequestDelete = {},
                    onCancelDelete = {},
                    onConfirmDelete = {},
                )
            }
        }

        composeRule.runOnUiThread { dispatcher.swipeBack(cancel = true) }
        composeRule.onNodeWithTag("history_detail").assertIsDisplayed()

        composeRule.runOnUiThread { dispatcher.swipeBack() }
        composeRule.onNodeWithTag("history_list").assertIsDisplayed()
        // The detail's handler took the swipe: History itself stays open.
        assertEquals(0, backs)
    }

    @Test
    fun `card opens full detail and explicit copy share use exact text`() {
        val fullText = "Synthetic complete transcription that is longer than its two-line card preview."
        var openedId: Long? = null
        var copied: String? = null
        var shared: String? = null
        var state by mutableStateOf(HistoryUiState(isLoading = false, entries = listOf(entry(9, fullText))))
        composeRule.setContent {
            DictusTheme {
                HistoryScreen(
                    state = state,
                    onBack = {},
                    onOpenDetail = { openedId = it },
                    onCloseDetail = { state = state.copy(selectedEntryId = null) },
                    onCopy = { copied = it },
                    onShare = { shared = it },
                    onRequestDelete = {},
                    onCancelDelete = {},
                    onConfirmDelete = {},
                )
            }
        }

        composeRule.onNodeWithTag("history_card_9").performClick()
        assertEquals(9L, openedId)
        composeRule.runOnIdle { state = state.copy(selectedEntryId = 9) }

        composeRule.onNodeWithTag("history_detail").assertIsDisplayed()
        composeRule.onNodeWithText(fullText).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Copy transcription").performClick()
        composeRule.onNodeWithText("Transcription copied").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Share transcription").performClick()
        composeRule.onNodeWithContentDescription("Delete transcription").assertDoesNotExist()
        assertEquals(fullText, copied)
        assertEquals(fullText, shared)

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_list").assertIsDisplayed()
    }

    @Test
    fun `missing selected entry fails closed to list`() {
        composeRule.setContent {
            DictusTheme {
                HistoryScreen(
                    state = HistoryUiState(
                        isLoading = false,
                        entries = listOf(entry(1, "available")),
                        selectedEntryId = 999,
                    ),
                    onBack = {},
                    onRequestDelete = {},
                    onCancelDelete = {},
                    onConfirmDelete = {},
                )
            }
        }

        composeRule.onNodeWithTag("history_detail").assertDoesNotExist()
        composeRule.onNodeWithTag("history_list").assertIsDisplayed()
    }

    @Test
    fun `search filters ignoring accents and case and shows no results with the query`() {
        val entries = listOf(entry(1, "Rendez-vous à l'École"), entry(2, "Liste de courses"))
        composeRule.setContent {
            DictusTheme { HistoryScreen(HistoryUiState(isLoading = false, entries = entries), {}, {}, {}, {}) }
        }

        composeRule.onNodeWithTag("history_search").performTextInput("ecole")
        composeRule.onNodeWithTag("history_card_1").assertIsDisplayed()
        composeRule.onNodeWithTag("history_card_2").assertDoesNotExist()

        composeRule.onNodeWithTag("history_search").performTextInput("xyz")
        composeRule.onNodeWithTag("history_no_results").assertIsDisplayed()
        composeRule.onNodeWithText("No results").assertIsDisplayed()
        composeRule.onNodeWithText("No transcription contains \u201cecolexyz\u201d.").assertIsDisplayed()
        composeRule.onNodeWithTag("history_search").assertIsDisplayed()
    }

    @Test
    fun `search and clear are absent over an empty history`() {
        composeRule.setContent {
            DictusTheme { HistoryScreen(HistoryUiState(isLoading = false), {}, {}, {}, {}) }
        }
        composeRule.onNodeWithTag("history_search").assertDoesNotExist()
        composeRule.onNodeWithTag("history_clear").assertDoesNotExist()
    }

    @Test
    fun `clear history asks for confirmation and only delete all confirms`() {
        var requested = 0
        var cancelled = 0
        var confirmed = 0
        var state by mutableStateOf(HistoryUiState(isLoading = false, entries = listOf(entry(1, "preview"))))
        composeRule.setContent {
            DictusTheme {
                HistoryScreen(
                    state = state,
                    onBack = {},
                    onRequestDelete = {},
                    onCancelDelete = {},
                    onConfirmDelete = {},
                    onRequestClear = { requested++ },
                    onCancelClear = { cancelled++ },
                    onConfirmClear = { confirmed++ },
                )
            }
        }

        composeRule.onNodeWithText("Clear history").performClick()
        assertEquals(1, requested)
        composeRule.runOnIdle { state = state.copy(isClearPending = true) }
        composeRule.onNodeWithText("Clear history?").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Every transcription saved on this device and the voice notes whose transcription failed will be deleted. This cannot be undone.",
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        assertEquals(1, cancelled)
        assertEquals(0, confirmed)

        composeRule.onNodeWithText("Delete all").performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun `opened from the hub, the History switch sits on top and locks the list when off`() {
        var switchedTo: Boolean? = null
        var isOn by mutableStateOf(true)
        val state = HistoryUiState(isLoading = false, entries = listOf(entry(1, "Bonjour")))
        composeRule.setContent {
            DictusTheme {
                HistoryScreen(
                    state, {}, {}, {}, {},
                    historySwitch = isOn,
                    onHistorySwitchChange = { switchedTo = it; isOn = it },
                )
            }
        }
        composeRule.onNodeWithTag("history_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("history_search").assertIsDisplayed()

        composeRule.onNodeWithTag("history_switch").performClick()
        assertEquals(false, switchedTo)
        composeRule.onNodeWithText("History is off", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("history_search").assertDoesNotExist()
        composeRule.onNodeWithTag("history_clear").assertDoesNotExist()
        // The saved entries stay, dimmed: nothing was deleted.
        composeRule.onNodeWithText("Bonjour").assertExists()
    }

    @Test
    fun `opened from Home, the screen has no switch`() {
        val state = HistoryUiState(isLoading = false, entries = listOf(entry(1, "Bonjour")))
        composeRule.setContent { DictusTheme { HistoryScreen(state, {}, {}, {}, {}) } }
        composeRule.onNodeWithTag("history_switch").assertDoesNotExist()
        composeRule.onNodeWithTag("history_search").assertIsDisplayed()
    }

    @Test
    fun `a voice note row carries the waveform, a dictation row does not, and search finds it`() {
        val voiceNote = entry(2, "Message vocal synthétique").copy(source = TranscriptionSource.SHARED_FILE)
        val state = HistoryUiState(isLoading = false, entries = listOf(voiceNote, entry(1, "Dictée synthétique")))
        composeRule.setContent { DictusTheme { HistoryScreen(state, {}, {}, {}, {}) } }

        // The icon sits inside the clickable card, whose semantics merge it: read the unmerged tree.
        composeRule.onNode(hasContentDescription("Voice note") and hasTestTag("history_voice_note_2"), useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("history_voice_note_1", useUnmergedTree = true).assertDoesNotExist()

        composeRule.onNodeWithTag("history_search").performTextInput("vocal")
        composeRule.onNodeWithTag("history_card_2").assertIsDisplayed()
        composeRule.onNodeWithTag("history_card_1").assertDoesNotExist()
    }

    @Test
    fun `a selected voice note opens on its transcript card, not the dictation detail`() {
        val voiceNote = entry(2, "Message vocal synthétique").copy(source = TranscriptionSource.SHARED_FILE)
        val state = HistoryUiState(isLoading = false, entries = listOf(voiceNote), selectedEntryId = 2)
        composeRule.setContent { DictusTheme { HistoryScreen(state, {}, {}, {}, {}) } }

        composeRule.onNodeWithTag("voice_note_result").assertIsDisplayed()
        composeRule.onNodeWithText("Message vocal synthétique").assertIsDisplayed()
        composeRule.onNodeWithTag("history_detail").assertDoesNotExist()
    }

    // #311 row 5: the pull down closes History on release, on distance or velocity.

    @Test
    fun `list - a pull held past 96 dp closes only when the finger lifts`() {
        assertPullHeldPastThresholdClosesOnRelease(listState(), "history_list")
    }

    @Test
    fun `empty - a pull held past 96 dp closes only when the finger lifts`() {
        assertPullHeldPastThresholdClosesOnRelease(HistoryUiState(isLoading = false), "history_empty")
    }

    @Test
    fun `list - a fast short flick closes`() {
        assertEquals(1, backCallsAfter(listState(), "history_list") { flickDown() })
    }

    @Test
    fun `empty - a fast short flick closes`() {
        assertEquals(1, backCallsAfter(HistoryUiState(isLoading = false), "history_empty") { flickDown() })
    }

    @Test
    fun `list - a slow short pull does not close`() {
        assertEquals(0, backCallsAfter(listState(), "history_list") { slowShortPull() })
    }

    @Test
    fun `error - a slow short pull does not close`() {
        val state = HistoryUiState(isLoading = false, failure = HistoryFailure.LOAD)
        assertEquals(0, backCallsAfter(state, "history_error") { slowShortPull() })
    }

    @Test
    fun `list - a cancelled touch past 96 dp does not close`() {
        assertEquals(0, backCallsAfter(listState(), "history_list") { pullThenCancel() })
    }

    @Test
    fun `empty - a cancelled touch past 96 dp does not close`() {
        assertEquals(0, backCallsAfter(HistoryUiState(isLoading = false), "history_empty") { pullThenCancel() })
    }

    /** 200 dp down, then the system cancels the touch (no finger lift). */
    private fun TouchInjectionScope.pullThenCancel() {
        down(Offset(centerX, top + 20.dp.toPx()))
        repeat(20) { moveBy(Offset(0f, 10.dp.toPx())) }
        cancel()
    }

    private fun listState() = HistoryUiState(isLoading = false, entries = (1L..30L).map { entry(it, "preview $it") })

    /** 45 dp down in 24 ms, then lifted: about 1900 dp/s, well short of 96 dp. */
    private fun TouchInjectionScope.flickDown() {
        down(center)
        repeat(3) { moveBy(Offset(0f, 15.dp.toPx()), delayMillis = 8) }
        up()
    }

    /** 60 dp down in 240 ms (250 dp/s), held still, then lifted. */
    private fun TouchInjectionScope.slowShortPull() {
        down(center)
        repeat(15) { moveBy(Offset(0f, 4.dp.toPx())) }
        advanceEventTime(300)
        up()
    }

    private fun backCallsAfter(state: HistoryUiState, tag: String, gesture: TouchInjectionScope.() -> Unit): Int {
        var backCalls = 0
        composeRule.setContent { DictusTheme { HistoryScreen(state, { backCalls++ }, {}, {}, {}) } }
        composeRule.onNodeWithTag(tag).performTouchInput(gesture)
        composeRule.waitForIdle()
        return backCalls
    }

    private fun assertPullHeldPastThresholdClosesOnRelease(state: HistoryUiState, tag: String) {
        var backCalls = 0
        composeRule.setContent { DictusTheme { HistoryScreen(state, { backCalls++ }, {}, {}, {}) } }

        // 200 dp down, slowly, and the finger stays on the screen.
        composeRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(centerX, top + 20.dp.toPx()))
            repeat(20) { moveBy(Offset(0f, 10.dp.toPx())) }
            advanceEventTime(300)
        }
        composeRule.waitForIdle()
        assertEquals(0, backCalls)

        composeRule.onNodeWithTag(tag).performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(1, backCalls)
    }

    private fun entry(id: Long, text: String) = TranscriptionHistoryEntry(
        id = id,
        text = text,
        requestedLanguage = "auto",
        durationMillis = 12_000,
        modelKey = "model",
        provider = "provider",
        createdAtEpochMillis = 1_700_000_000_000,
    )

    private fun assertNonListStateSwipeInvokesBack(state: HistoryUiState, tag: String) {
        var backCalls = 0
        composeRule.setContent {
            DictusTheme {
                HistoryScreen(state, { backCalls++ }, {}, {}, {})
            }
        }

        composeRule.onNodeWithTag(tag).performTouchInput { swipeDown() }
        composeRule.waitForIdle()

        assertEquals(1, backCalls)
    }
}
