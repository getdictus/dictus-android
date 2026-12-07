package dev.pivisolutions.dictus.ime.spatial

import java.io.File
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bar's preview while a finger swipes (#432), after iOS `SwipeTypingController.schedulePreview`
 * (getdictus/dictus-ios develop 48acfa2c, DictusKeyboard/TouchHandling/SwipeTypingController.swift:309-329,
 * #948), which iOS does not test: at most one decode every 70 ms, one at a time, off the main
 * thread, and none shown once the finger has lifted. The two executors are queues run by hand.
 */
class SwipePreviewTest {
    private class Queue : Executor {
        val tasks = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) {
            tasks.addLast(command)
        }
        fun runAll() {
            while (tasks.isNotEmpty()) tasks.removeFirst().run()
        }
    }

    private val keys = SpatialDecoderTest.grid(SpatialDecoderTest.qwerty)
    private val decoder = SwipeDecoder(TypingModel.file(File("src/main/assets/spatial/en.hextm"), "en"))
    private val background = Queue()
    private val main = Queue()
    private val previews = ArrayList<List<String>>()
    private var began = 0
    private var dropped = 0
    private val typing = SwipeTyping({ error("opened through the stroke") }, background, main).apply {
        onSwipeBegan = { began++ }
        onPreview = { readings, _, _ -> previews.add(readings) }
        onDropped = { dropped++ }
    }

    /** A stroke from t through h to e, one point every 20 ms along the key centres. */
    private val path: List<KeyPoint> = run {
        val stops = "the".map { keys.centres.getValue(it) }
        stops.zipWithNext().flatMap { (a, b) -> (0 until 6).map { KeyPoint(a.x + (b.x - a.x) * it / 6, a.y + (b.y - a.y) * it / 6) } } + stops.last()
    }

    private fun stroke() = SwipeTyping.Stroke("t", keys, decoder, trail = null, owner = typing)

    @Test
    fun `a swipe asks for a preview once, until it comes back, then not before 70 ms`() {
        val stroke = stroke()
        var t = 1_000L
        var i = 0
        while (!stroke.isSwipe) { stroke.add(path[i++], t); t += 20 }
        val start = t - 20
        assertEquals("the touch became a swipe once", 1, began)
        assertEquals("its first preview is asked at once", 1, background.tasks.size)
        stroke.add(path[i++], start + 20)
        stroke.add(path[i++], start + 40)
        assertEquals("one decode in flight, not one per sample", 1, background.tasks.size)
        background.runAll()
        main.runAll()
        assertEquals("shown once back on the main thread", 1, previews.size)
        stroke.add(path[i++], start + 60)
        assertTrue("60 ms after the last one asked: none yet", background.tasks.isEmpty())
        stroke.add(path[i], start + 70)
        assertEquals("70 ms on: the next one", 1, background.tasks.size)
    }

    @Test
    fun `a preview that comes back after the lift is not shown`() {
        val stroke = stroke()
        var t = 1_000L
        for (point in path) { stroke.add(point, t); t += 20 }
        background.runAll()
        val end = typing.end(stroke)
        main.runAll()
        assertTrue(end is SwipeTyping.End.Word)
        assertEquals("the lift's word goes in, the late preview does not", emptyList<List<String>>(), previews)
        assertEquals(0, dropped)
    }

    @Test
    fun `a cancelled swipe gives the bar back and shows no late preview`() {
        val stroke = stroke()
        var t = 1_000L
        for (point in path) { stroke.add(point, t); t += 20 }
        stroke.cancel()
        background.runAll()
        main.runAll()
        assertEquals(1, dropped)
        assertEquals(emptyList<List<String>>(), previews)
    }

    @Test
    fun `a touch that never becomes a swipe decodes nothing`() {
        val stroke = stroke()
        val start = keys.centres.getValue('t')
        stroke.add(start, 1_000)
        stroke.add(KeyPoint(start.x + keys.pitchX / 2, start.y), 1_100)
        stroke.add(KeyPoint(start.x + keys.pitchX, start.y), 1_200)
        assertEquals(0, began)
        assertTrue(background.tasks.isEmpty())
    }
}
