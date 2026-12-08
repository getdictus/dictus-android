package dev.pivisolutions.dictus.ime.input

import android.text.InputType
import android.view.inputmethod.EditorInfo
import dev.pivisolutions.dictus.ime.input.EditorPolicyTracker.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorPolicyTrackerTest {

    private val prose = InputType.TYPE_CLASS_TEXT or
        InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
        InputType.TYPE_TEXT_FLAG_MULTI_LINE
    private val proseOff = prose or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

    private fun tracker(keep: Boolean = true) = EditorPolicyTracker().apply { keepFocusPolicy = keep }

    private fun EditorPolicyTracker.focus(inputType: Int, imeOptions: Int = 0) =
        resolve(inputType, imeOptions, restarting = false, packageName = HOST, fieldId = FIELD)

    private fun EditorPolicyTracker.restart(
        inputType: Int,
        imeOptions: Int = 0,
        packageName: String = HOST,
        fieldId: Int = FIELD,
    ) = resolve(inputType, imeOptions, restarting = true, packageName = packageName, fieldId = fieldId)

    @Test
    fun `a host that turns suggestions off after a paste keeps autocorrect on`() {
        val tracker = tracker()
        assertTrue(tracker.focus(prose).policy.suggestionEligible)

        val afterPaste = tracker.restart(proseOff)

        assertTrue(afterPaste.policy.suggestionEligible)
        assertEquals(Decision.KEPT, afterPaste.decision)
    }

    @Test
    fun `the hold lasts for the rest of the message`() {
        val tracker = tracker()
        tracker.focus(prose)
        repeat(3) { assertTrue(tracker.restart(proseOff).policy.suggestionEligible) }
    }

    @Test
    fun `the host turning suggestions back on is adopted and a later switch is kept again`() {
        val tracker = tracker()
        tracker.focus(prose)
        tracker.restart(proseOff)

        assertEquals(Decision.ADOPTED, tracker.restart(prose).decision)
        assertEquals(Decision.KEPT, tracker.restart(proseOff).decision)
    }

    @Test
    fun `a field without suggestions from focus stays off`() {
        val tracker = tracker()
        assertFalse(tracker.focus(proseOff).policy.suggestionEligible)
        assertFalse(tracker.restart(proseOff).policy.suggestionEligible)
    }

    @Test
    fun `a switch to a password address or search field is honoured`() {
        listOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_FILTER,
        ).forEach { variation ->
            val tracker = tracker()
            tracker.focus(prose)
            val reading = tracker.restart(prose or variation)
            assertFalse("variation=$variation", reading.policy.suggestionEligible)
            assertEquals(Decision.ADOPTED, reading.decision)
        }
    }

    @Test
    fun `a switch to another class is honoured`() {
        val tracker = tracker()
        tracker.focus(prose)
        assertFalse(tracker.restart(InputType.TYPE_CLASS_NUMBER).policy.suggestionEligible)
    }

    @Test
    fun `an incognito switch mid-field is honoured while autocorrect is kept`() {
        val tracker = tracker()
        tracker.focus(prose)

        val reading = tracker.restart(proseOff, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)

        assertTrue(reading.policy.suggestionEligible)
        assertFalse(reading.policy.personalizedLearningAllowed)
    }

    @Test
    fun `a new field starts from its own focus reading`() {
        val tracker = tracker()
        tracker.focus(prose)

        val next = tracker.focus(proseOff)

        assertFalse(next.policy.suggestionEligible)
        assertEquals(Decision.FOCUS, next.decision)
    }

    @Test
    fun `a restart into another field or app is a focus reading`() {
        listOf(
            tracker().also { it.focus(prose) }.restart(proseOff, fieldId = FIELD + 1),
            tracker().also { it.focus(prose) }.restart(proseOff, packageName = "other.app"),
            tracker().also { it.focus(prose); it.reset() }.restart(proseOff),
        ).forEach { reading ->
            assertFalse(reading.policy.suggestionEligible)
            assertEquals(Decision.FOCUS, reading.decision)
        }
    }

    @Test
    fun `switch off every reading is the policy develop gave`() {
        val tracker = tracker(keep = false)
        tracker.focus(prose)

        val afterPaste = tracker.restart(proseOff)

        assertFalse(afterPaste.policy.suggestionEligible)
        assertEquals(Decision.ADOPTED, afterPaste.decision)
    }

    /**
     * "No extra word corrected": autocorrect, suggestions and prediction only ever see the
     * eligibility. Over every focus then restart pair of a grid of input types, the tracker gives
     * develop's policy for each reading, switch off; switch on it differs only on a mid-field
     * downgrade, where it keeps the focus reading's own policy.
     */
    @Test
    fun `the tracker changes develop's policy only on a mid-field downgrade`() {
        var differing = 0
        var downgrades = 0
        for (keep in listOf(false, true)) {
            for (focus in GRID) for (restart in GRID) for (imeOptions in IME_OPTIONS) {
                val tracker = tracker(keep)
                assertEquals(
                    EditorEligibilityPolicy.resolve(focus, imeOptions),
                    tracker.focus(focus, imeOptions).policy,
                )
                val reading = tracker.restart(restart, imeOptions).policy
                val develop = EditorEligibilityPolicy.resolve(restart, imeOptions)
                val downgrade = keep && EditorPolicyTracker.isMidFieldDowngrade(focus, restart)
                if (downgrade) {
                    downgrades++
                    assertEquals(EditorEligibilityPolicy.resolve(focus, imeOptions), reading)
                } else {
                    assertEquals("focus=$focus restart=$restart keep=$keep", develop, reading)
                }
                if (reading != develop) differing++
            }
        }
        assertTrue(downgrades > 0)
        assertEquals(downgrades, differing)
    }

    private companion object {
        const val HOST = "com.discord"
        const val FIELD = 42

        val IME_OPTIONS = listOf(0, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)

        private val FLAGS = listOf(
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            InputType.TYPE_TEXT_FLAG_AUTO_CORRECT,
            InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE,
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            InputType.TYPE_TEXT_FLAG_MULTI_LINE,
        )

        /** Every text variation with every subset of [FLAGS], and the other classes. */
        val GRID: List<Int> = buildList {
            val subsets = (0 until (1 shl FLAGS.size)).map { mask ->
                FLAGS.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.fold(0, Int::or)
            }
            for (variation in 0..0xE0 step 0x10) for (flags in subsets) {
                add(InputType.TYPE_CLASS_TEXT or variation or flags)
            }
            add(InputType.TYPE_NULL)
            add(InputType.TYPE_CLASS_NUMBER)
            add(InputType.TYPE_CLASS_PHONE)
            add(InputType.TYPE_CLASS_DATETIME)
        }
    }
}
