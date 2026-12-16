package dev.pivisolutions.dictus.voicenotes

import android.app.Application
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The transcription of a shared note outlives the share screen (#428). */
@RunWith(RobolectricTestRunner::class)
class VoiceNoteTranscriptionServiceTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `runs in the foreground under the progress notification, and stops when the run ends`() {
        val controller = Robolectric.buildService(VoiceNoteTranscriptionService::class.java).create().startCommand(0, 1)
        val service = shadowOf(controller.get())

        assertEquals(VoiceNoteProgressNotification.NOTIFICATION_ID, service.lastForegroundNotificationId)
        val notification = service.lastForegroundNotification
        assertNotNull(notification)
        assertEquals(VoiceNoteProgressNotification.CHANNEL_ID, notification.channelId)

        // The queue is empty: the run ends at once, and the service with it.
        val deadline = System.currentTimeMillis() + 5_000
        while (!service.isStoppedBySelf && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue(service.isStoppedBySelf)

        controller.destroy()
        assertTrue(service.isForegroundStopped)
        assertTrue(service.notificationShouldRemoved)
    }

    @Test
    fun `out of its dataSync time it stops, the queue keeping what is left`() {
        // Not started: no run can end and stop it, only the timeout.
        val controller = Robolectric.buildService(VoiceNoteTranscriptionService::class.java).create()
        val service = shadowOf(controller.get())

        controller.get().onTimeout(1, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

        assertTrue(service.isStoppedBySelf)
        controller.destroy()
    }

    @Test
    fun `the share starts it as a foreground service`() {
        assertTrue(VoiceNoteTranscriptionService.start(context))

        val started = shadowOf(context).nextStartedService
        assertEquals(VoiceNoteTranscriptionService::class.java.name, started.component?.className)
    }

    @Test
    fun `a refused start says so, and the caller runs the queue without it`() {
        val refusing = object : ContextWrapper(context) {
            override fun startForegroundService(service: Intent?) = throw IllegalStateException("not allowed from the background")
        }

        assertFalse(VoiceNoteTranscriptionService.start(refusing))
    }
}
