package dev.pivisolutions.dictus.whisper

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.TimeUnit

class WhisperContextTest {

    @Test
    fun `failed model load does not leave a whisper-native thread behind`() = runBlocking {
        val before = Thread.getAllStackTraces().keys

        // No libwhisper on the JVM: the load throws a LinkageError, like a device without the library.
        repeat(3) {
            try {
                WhisperContext.createFromFile("/missing/ggml-tiny.bin")
                fail("load without the native library should throw")
            } catch (expected: LinkageError) {
            }
        }

        // Only the threads these loads started. With assertions on, as under Gradle,
        // kotlinx.coroutines runs in debug mode and renames a thread to "whisper-native
        // @coroutine#1" while it runs a coroutine, until just after the caller has resumed (#514).
        val started = Thread.getAllStackTraces().keys.filter {
            it !in before && (it.name == THREAD_NAME || it.name.startsWith("$THREAD_NAME @"))
        }

        // join returns as soon as each thread ends. The bound only stops a real leak, an idle
        // executor thread that never ends, from hanging the build; it runs on nanoTime.
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(LEAK_BOUND_MS)
        started.forEach { it.join(maxOf(1L, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()))) }
        val leaked = started.filter { it.isAlive }
        assertTrue("whisper-native threads still alive: ${leaked.map { it.name }}", leaked.isEmpty())
    }

    private companion object {
        const val THREAD_NAME = "whisper-native"
        // A closed executor's thread ends within milliseconds, 8 ms at most under a load of 14
        // on 16 cores (#514); a thread left running never does.
        const val LEAK_BOUND_MS = 30_000L
    }
}
