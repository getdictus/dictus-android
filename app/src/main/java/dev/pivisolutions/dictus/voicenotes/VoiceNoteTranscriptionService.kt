package dev.pivisolutions.dictus.voicenotes

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * Keeps the process alive while shared voice notes are transcribed (#428). The share screen
 * closes at once, so without it nothing visible holds the process, and Android may reclaim it in
 * the middle of a long note when another keyboard is active.
 *
 * The run itself stays [VoiceNoteProcessor]'s; this service only lasts as long as it does. Its
 * notification is the discreet progress notification ([VoiceNoteProgressNotification]): the
 * equivalent of iOS's background task under its Live Activity, no more.
 *
 * Type dataSync, whose Play policy names local file processing, and whose permission the app
 * already holds for model installs.
 */
@AndroidEntryPoint
class VoiceNoteTranscriptionService : Service() {

    @Inject lateinit var processor: VoiceNoteProcessor

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Within the few seconds Android allows after startForegroundService().
        ServiceCompat.startForeground(
            this,
            VoiceNoteProgressNotification.NOTIFICATION_ID,
            VoiceNoteProgressNotification.build(this),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        val run = processor.kick()
        scope.launch {
            run.join()
            // Only the last start stops the service: a share received meanwhile chained its own run.
            if (stopSelfResult(startId)) Timber.i("Voice note service stopped: run ended")
        }
        // Killed anyway: the queue keeps the note and the next start transcribes it.
        return START_NOT_STICKY
    }

    // Android 15+: dataSync has a daily time budget. A service still running when it runs out
    // must stop, or Android kills the process. Unfinished notes stay in the queue for the next
    // start, as after any kill.
    override fun onTimeout(startId: Int, fgsType: Int) {
        Timber.w("Voice note service stopped: dataSync time limit")
        stopSelf()
    }

    override fun onDestroy() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /**
         * Starts the run in the foreground. Call it while a screen of the app is visible: Android 12+
         * refuses a foreground service started from the background. False when refused; the caller
         * then runs the queue without it.
         */
        fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, VoiceNoteTranscriptionService::class.java))
            true
        } catch (refused: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException is an IllegalStateException.
            Timber.w("Voice note service not started (%s)", refused.javaClass.simpleName)
            false
        }
    }
}
