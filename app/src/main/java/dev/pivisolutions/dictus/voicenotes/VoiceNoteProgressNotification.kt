package dev.pivisolutions.dictus.voicenotes

import android.Manifest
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
 * shows its Live Activity: low importance, silent, removed when the run ends.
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
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.voice_notes_progress_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply { setShowBadge(false) },
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_graphic_eq)
            .setContentTitle(context.getString(R.string.voice_notes_progress_title))
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setSilent(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    override fun hide() {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    private companion object {
        const val CHANNEL_ID = "voice_notes_progress"
        const val NOTIFICATION_ID = 428
    }
}
