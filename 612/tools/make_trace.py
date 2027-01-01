"""Applies the temporary #609 trace to a develop checkout. Never pushed in the PR."""
import re
B = 'ime/src/main/java/dev/pivisolutions/dictus/ime/'
def sub(path, pairs):
    s = open(path, encoding='utf-8').read()
    for a, b in pairs:
        assert s.count(a) == 1, (path, s.count(a), a)
        s = s.replace(a, b)
    open(path, 'w', encoding='utf-8').write(s)
open(B + 'T609.kt', 'w').write('''package dev.pivisolutions.dictus.ime

import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.Window

/** Temporary trace of #609. Times in ms since boot, the clock of the touch events. */
object T609 {
    fun log(what: String) { Log.i("T609", "%.2f %s".format(java.util.Locale.ROOT, SystemClock.elapsedRealtimeNanos() / 1e6 - offset, what)) }
    private val offset = SystemClock.elapsedRealtimeNanos() / 1e6 - System.nanoTime() / 1e6

    fun watch(window: Window) {
        val inner = window.callback
        window.callback = object : Window.Callback by inner {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked != MotionEvent.ACTION_MOVE) {
                    log("window ${MotionEvent.actionToString(event.action)} at=${event.eventTime} x=${event.x.toInt()} y=${event.y.toInt()}")
                }
                return inner.dispatchTouchEvent(event)
            }
        }
        var begun = 0L
        var what = ""
        Looper.getMainLooper().setMessageLogging { line ->
            if (line.startsWith(">")) { begun = System.nanoTime(); what = line } else {
                val ms = (System.nanoTime() - begun) / 1e6
                if (ms > 8) log("busy %.1f ms: ".format(java.util.Locale.ROOT, ms) + what.removePrefix(">>>>> Dispatching to ").take(140))
            }
        }
    }
}
''')
sub(B + 'LifecycleInputMethodService.kt', [('        // Set the IME window background to transparent so', '        window?.window?.let(T609::watch)\n        // Set the IME window background to transparent so')])
sub(B + 'ui/KeyButton.kt', [
    ('''                while (isActive) {
                    awaitPointerEventScope {
                        // Wait for finger down
''', '''                while (isActive) {
                    T609.log("key ${currentOutput.value} listens")
                    awaitPointerEventScope {
                        // Wait for finger down
'''),
    ('''                        previewLabel = currentDisplayLabel.value
                        isPressed = true
''', '''                        T609.log("key ${currentOutput.value} starts")
                        previewLabel = currentDisplayLabel.value
                        isPressed = true
'''),
    ('''                            (apostrophe ?: onPressAtDown)()
''', '''                            (apostrophe ?: onPressAtDown)()
                            T609.log("key ${currentOutput.value} typed")
'''),
    ('''    Box(
        modifier = modifier
            .height(with(density) { keyCell.heightPx.toDp() })
''', '''    Box(
        modifier = modifier
            // Beside the gesture, on the same touches, in one scope that never ends.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press && event.changes.any { it.changedToDown() }) T609.log("key ${currentOutput.value} receives the press")
                    }
                }
            }
            .height(with(density) { keyCell.heightPx.toDp() })
'''),
    ('import kotlinx.coroutines.isActive\n', 'import kotlinx.coroutines.isActive\nimport dev.pivisolutions.dictus.ime.T609\n'),
])
