package dev.pivisolutions.dictus.voicenotes

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.pivisolutions.dictus.R

/**
 * A discreet ongoing notification while shared voice notes are transcribed (#428), where iOS
 * shows its Live Activity: low importance, silent, removed when the run ends. The same notification
 * is [VoiceNoteTranscriptionService]'s while it keeps the process alive.
 *
 * Without the notification permission (Android 13+, refused), nothing shows and the transcription
 * runs all the same.
 */
class VoiceNoteProgressNotification(private val context: Context) : VoiceNoteProgress {

    override fun show() {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, build(context))
    }

    override fun hide() {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    companion object {
        const val CHANNEL_ID = "voice_notes_progress"
        const val NOTIFICATION_ID = 428

        fun build(context: Context): Notification {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.voice_notes_progress_channel),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { setShowBadge(false) },
            )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_graphic_eq)
                .setContentTitle(context.getString(R.string.voice_notes_progress_title))
                .setProgress(0, 0, true)
                .setOngoing(true)
                .setSilent(true)
                // Shown at once: Android 12+ may hold a service's notification back 10 s otherwise.
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }
    }
}
