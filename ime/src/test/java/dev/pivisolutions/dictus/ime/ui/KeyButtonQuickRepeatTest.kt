package dev.pivisolutions.dictus.ime.ui

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.test.core.app.ActivityScenario
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.model.KeyDefinition
import dev.pivisolutions.dictus.ime.model.KeyType
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * #609: two quick taps on one key type it twice, « journee » and not « journe », also when the
 * second finger-down is delivered before the key's coroutine has run again, as on a busy main thread.
 *
 * Hosted in a plain ComposeView, as [KeyButtonDeleteRepeatTest]: the gesture then runs on the
 * production AndroidUiDispatcher, which resumes it in a later turn of the main looper. A compose
 * test rule resumes it at once and hides the loss.
 */
@RunWith(RobolectricTestRunner::class)
class KeyButtonQuickRepeatTest {
    private var typed = 0
    private var pressesAtKey = 0
    private var keyBounds = Rect.Zero
    private lateinit var scenario: ActivityScenario<ComponentActivity>
    private lateinit var composeView: ComposeView

    @Before
    fun setUp() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
    }

    @After
    fun tearDown() {
        scenario.close()
    }

    @Test
    fun `two taps on a letter type it twice`() =
        assertTwoTapsTypeTwice(KeyDefinition(label = "e", output = "e", type = KeyType.CHARACTER))

    @Test
    fun `two taps on space type it twice`() =
        assertTwoTapsTypeTwice(KeyDefinition(label = "espace", output = " ", type = KeyType.SPACE))

    private fun assertTwoTapsTypeTwice(key: KeyDefinition) {
        show(key)

        // Both taps within one turn of the main thread.
        repeat(2) {
            touch(MotionEvent.ACTION_DOWN)
            touch(MotionEvent.ACTION_UP)
        }
        idle()
        assertEquals("finger-downs that reached the key, times typed", 2 to 2, pressesAtKey to typed)
    }

    private fun show(key: KeyDefinition) {
        scenario.onActivity { activity ->
            composeView = ComposeView(activity).apply {
                setContent {
                    DictusTheme {
                        KeyButton(
                            key = key,
                            isShifted = false,
                            onPress = { typed++ },
                            modifier = Modifier
                                .onGloballyPositioned { keyBounds = it.boundsInRoot() }
                                // Beside the key's own gesture, on the same touches: what arrives there.
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            if (awaitPointerEvent().type == PointerEventType.Press) pressesAtKey++
                                        }
                                    }
                                },
                        )
                    }
                }
            }
            activity.setContentView(composeView)
        }
        idle()
        check(!keyBounds.isEmpty) { "the key was not laid out" }
    }

    private fun touch(action: Int) {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, keyBounds.center.x, keyBounds.center.y, 0)
        composeView.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
}
