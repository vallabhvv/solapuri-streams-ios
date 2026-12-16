package top.iptv18.streams.core.data.media

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import top.iptv18.streams.core.data.R

/**
 * Pop-up notifications when a recording is saved or a download completes (or fails). Tapping one opens the
 * app's Downloads screen.
 */
object MediaNotifier {
    /** Intent extra the main activity reads to open a screen; [OPEN_DOWNLOADS] opens Downloads. */
    const val EXTRA_OPEN = "top.iptv18.streams.OPEN"
    const val OPEN_DOWNLOADS = "downloads"

    private const val CHANNEL_ID = "media_done"

    fun finished(context: Context, job: MediaJob, ok: Boolean) {
        createChannel(context)
        val recording = job.kind == MediaKind.RECORDING
        val title = when {
            ok && recording -> "Recording saved"
            ok -> "Download complete"
            recording -> "Recording stopped"
            else -> "Download failed"
        }
        val text = if (ok) "${job.title} · ${job.location}" else "${job.title} · ${job.error ?: "Something went wrong."}"
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            putExtra(EXTRA_OPEN, OPEN_DOWNLOADS)
        }?.let {
            PendingIntent.getActivity(context, job.id.toInt(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_media)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        // Without the notification permission this shows nothing; saving works either way.
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_BASE + job.id.toInt(), notification) }
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Saved recordings and downloads", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Tells you when a recording is saved or a download finishes"
            },
        )
    }

    private const val NOTIFICATION_BASE = 5000
}
