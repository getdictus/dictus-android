package dev.pivisolutions.dictus.ime.ui

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.input.AutoCapSignal
import dev.pivisolutions.dictus.ime.spatial.LocalSwipeTyping
import dev.pivisolutions.dictus.ime.spatial.SwipeTyping
import dev.pivisolutions.dictus.ime.spatial.TypingModel
import java.io.File
import java.time.Duration
import java.util.concurrent.Executor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSystemClock

/**
 * The automatic capital of a field's first letter, on the whole [KeyboardScreen], with fingers as
 * quick as the main thread is slow. Hosted in a plain ComposeView, as [KeyButtonQuickRepeatTest]: a
 * compose test rule runs every pending composition and effect at once and hides a late one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h829dp-440dpi")
class FirstLetterCapitalTest {
    private val committed = StringBuilder()
    private var signal by mutableStateOf(AutoCapSignal(shouldCapitalize = false, sequence = 0))
    private var allCapitals = false
    private val previewsShifted = mutableListOf<Boolean>()
    private var swipes: SwipeTyping? by mutableStateOf(null)
    private lateinit var scenario: ActivityScenario<ComponentActivity>
    private lateinit var composeView: ComposeView

    @Before
    fun setUp() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        // Frames by the clock. Otherwise they come without end, and no time passes, while a preview is
        // up: Compose's Popup asks for one after the other.
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS))
        ShadowChoreographer.setPaused(true)
        scenario.onActivity { activity ->
            composeView = ComposeView(activity).apply {
                setContent {
                    CompositionLocalProvider(LocalSwipeTyping provides swipes) {
                        DictusTheme {
                            KeyboardScreen(
                                // As the service: the decision follows every letter, in the same call.
                                onCommitText = {
                                    committed.append(it)
                                    decide(shouldCapitalize = allCapitals)
                                },
                                onDeleteBackward = {},
                                onSendReturn = {},
                                onSwipedWord = { _, shifted, _ ->
                                    committed.append(if (shifted) "<Word>" else "<word>")
                                    decide(shouldCapitalize = allCapitals)
                                },
                                autoCapSignal = signal,
                                latestAutoCapSignal = { signal },
                            )
                        }
                    }
                }
            }
            activity.setContentView(composeView)
        }
        idle()
    }

    @After
    fun tearDown() = scenario.close()

    @Test
    fun `the first letter is a capital once shift is shown`() {
        showCapitals()
        tap("b")
        assertTyped("B")
    }

    @Test
    fun `the first letter is a capital when the finger lands right after the field was emptied`() {
        decide(shouldCapitalize = true)
        tap("b")
        assertTyped("B")
    }

    @Test
    fun `only the first letter is a capital when the second finger lands before the first lifts`() {
        showCapitals()
        roll("bo")
        assertTyped("Bo")
    }

    @Test
    fun `only the first letter is a capital when the second finger lands before the keys are redrawn`() {
        showCapitals()
        tap("b")
        tap("o")
        tap("n")
        assertTyped("Bon")
    }

    @Test
    fun `a late decision does not give the second letter a capital`() {
        decide(shouldCapitalize = true)
        down(0, centre("b"))
        // Decided again on the same empty field, and not composed before the next finger.
        decide(shouldCapitalize = true)
        down(1, centre("o"))
        idle()
        up(0)
        up(1)
        tap("n")
        assertTyped("Bon")
    }

    @Test
    fun `a field all in capitals keeps every letter a capital, two thumbs or one`() {
        allCapitals = true
        showCapitals()
        roll("bon")
        tap("j")
        tap("o")
        assertTyped("BONJO")
    }

    @Test
    fun `caps lock keeps every letter a capital, two thumbs or one`() {
        tapShift()
        tapShift()
        idle()
        roll("bon")
        tap("j")
        tap("o")
        assertTyped("BONJO")
    }

    @Test
    fun `a tapped shift serves one letter, two thumbs or one`() {
        tapShift()
        idle()
        roll("bon")
        tap("j")
        assertTyped("Bonj")
    }

    @Test
    fun `a finger that slid off its key types its letter and keeps the capital`() {
        showCapitals()
        val n = centre("n")
        down(0, centre("b"))
        move(0, n)
        idle()
        up(0)
        idle()
        tap("o")
        assertTyped("Bo")
    }

    @Test
    fun `a cancelled touch gives the capital to one letter only`() {
        showCapitals()
        down(0, centre("b"))
        idle()
        cancel()
        idle()
        tap("o")
        assertTyped("Bo")
    }

    @Test
    fun `a touch cancelled under two fingers gives the capital to one letter only`() {
        showCapitals()
        down(0, centre("b"))
        down(1, centre("o"))
        idle()
        cancel()
        idle()
        tap("n")
        assertTyped("Bon")
    }

    @Test
    fun `a swipe that reads nothing hands the capital to the next letter`() {
        turnSwipesOn()
        showCapitals()
        swipeNoWord(0, "b")
        up(0)
        idle()
        tap("o")
        idle()
        tap("n")
        assertTyped("On")
    }

    @Test
    fun `a swipe that reads nothing hands the capital to the letter already held`() {
        turnSwipesOn()
        showCapitals()
        swipeNoWord(0, "b")
        down(1, centre("o"))
        idle()
        up(0)
        up(1)
        idle()
        tap("n")
        assertTyped("On")
    }

    @Test
    fun `a word swiped first takes the capital, and the next letter does not`() {
        turnSwipesOn()
        showCapitals()
        swipeAWord(0)
        up(0)
        tap("o")
        assertTyped("<Word>o")
        assertEquals("the words shown during the swipe", setOf(true), previewsShifted.toSet())
    }

    @Test
    fun `a word swiped right after the first letter takes no second capital`() {
        turnSwipesOn()
        showCapitals()
        tap("b")
        swipeAWord(0)
        up(0)
        assertTyped("B<word>")
        assertEquals("the words shown during the swipe", setOf(false), previewsShifted.toSet())
    }

    @Test
    fun `a word swiped while the first letter is held takes no second capital`() {
        turnSwipesOn()
        showCapitals()
        down(0, centre("b"))
        idle()
        swipeAWord(1)
        up(1)
        up(0)
        assertTyped("B<word>")
        assertEquals("the words shown during the swipe", setOf(false), previewsShifted.toSet())
    }

    private fun turnSwipesOn() {
        val inline = Executor { it.run() }
        swipes = SwipeTyping(
            openModel = { TypingModel.file(File("src/main/assets/spatial/$it.hextm"), it) },
            background = inline,
            main = inline,
        ).apply {
            language = { "fr" }
            allowsSwipes = { true }
            contextBefore = { null }
            onPreview = { _, shifted, _ -> previewsShifted += shifted }
        }
        idle()
    }

    /** m-e-r-c-i, and no frame drawn meanwhile: the clock moves, the main thread is busy. */
    private fun swipeAWord(finger: Int) {
        val path = "merci".map { centre(it.toString()) }
        down(finger, path.first())
        for (key in 1..path.lastIndex) {
            for (step in 1..3) {
                ShadowSystemClock.advanceBy(Duration.ofMillis(10))
                move(finger, path[key - 1] + (path[key] - path[key - 1]) * (step / 3f))
            }
        }
    }

    /** Back and forth over a whole row, far longer a path than any word's: it reads as nothing. */
    private fun swipeNoWord(finger: Int, letter: String) {
        val ends = listOf(centre("a"), centre("p"))
        down(finger, centre(letter))
        for (sweep in 1..40) {
            idle(millis = 15)
            move(finger, ends[sweep % 2])
        }
    }

    private fun decide(shouldCapitalize: Boolean) {
        signal = AutoCapSignal(
            shouldCapitalize,
            signal.sequence + 1,
            everyLetter = allCapitals,
        )
    }

    private fun showCapitals() {
        decide(shouldCapitalize = true)
        idle()
    }

    private fun assertTyped(text: String) {
        idle()
        assertEquals(text, committed.toString())
    }

    /** One finger, and no frame drawn between its landing and its lift, nor after. */
    private fun tap(letter: String) {
        down(0, centre(letter))
        up(0)
    }

    /** Each finger lands before the one before it lifts. */
    private fun roll(text: String) {
        text.forEachIndexed { index, letter ->
            down(index % 2, centre(letter.toString()))
            idle()
            if (index > 0) up((index - 1) % 2)
            idle()
        }
        up(text.lastIndex % 2)
        idle()
    }

    /** Shift is an icon: the key at the left edge of the last letter row. */
    private fun tapShift() {
        down(0, Offset(20f, centre("w").y))
        up(0)
    }

    private fun centre(letter: String): Offset {
        val root = (0 until composeView.childCount).map { composeView.getChildAt(it) }.filterIsInstance<RootForTest>().single()
        return root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false).single { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.equals(letter, ignoreCase = true) } == true
        }.boundsInRoot.center
    }

    private val fingers = sortedMapOf<Int, Offset>()
    private var downTime = 0L

    private fun down(finger: Int, at: Offset) {
        fingers[finger] = at
        if (fingers.size == 1) {
            downTime = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN)
        } else {
            send(MotionEvent.ACTION_POINTER_DOWN, finger)
        }
    }

    private fun move(finger: Int, to: Offset) {
        fingers[finger] = to
        send(MotionEvent.ACTION_MOVE)
    }

    private fun up(finger: Int) {
        if (fingers.size == 1) send(MotionEvent.ACTION_UP) else send(MotionEvent.ACTION_POINTER_UP, finger)
        fingers.remove(finger)
    }

    private fun cancel() {
        send(MotionEvent.ACTION_CANCEL)
        fingers.clear()
    }

    private fun send(action: Int, finger: Int? = null) {
        val ids = fingers.keys.toList()
        val index = finger?.let(ids::indexOf) ?: 0
        val properties = Array(ids.size) { i ->
            MotionEvent.PointerProperties().apply { id = ids[i]; toolType = MotionEvent.TOOL_TYPE_FINGER }
        }
        val coords = Array(ids.size) { i ->
            MotionEvent.PointerCoords().apply { x = fingers.getValue(ids[i]).x; y = fingers.getValue(ids[i]).y; pressure = 1f; size = 1f }
        }
        val event = MotionEvent.obtain(
            downTime, SystemClock.uptimeMillis(), action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            ids.size, properties, coords, 0, 0, 1f, 1f, 0, 0, 0, 0,
        )
        composeView.dispatchTouchEvent(event)
        event.recycle()
    }

    /** In steps of one frame: in a single one the clock jumps, and one frame at most is drawn. */
    private fun idle(millis: Long = 112) = repeat((millis / FRAME_MS).toInt().coerceAtLeast(1)) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME_MS))
    }

    private companion object {
        const val FRAME_MS = 16L
    }
}
