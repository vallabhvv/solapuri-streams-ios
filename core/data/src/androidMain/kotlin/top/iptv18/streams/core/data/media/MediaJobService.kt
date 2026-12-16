package top.iptv18.streams.core.data.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import top.iptv18.streams.core.data.R
import top.iptv18.streams.core.data.appGraph

/**
 * Keeps the app running while downloads or recordings are active, with a notification showing their progress.
 * Stops itself when nothing is left to do.
 */
class MediaJobService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel(this)
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, build(this, "Preparing…", null, 0),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        val media = appGraph.media
        scope.launch {
            // Give a just-started job a moment to appear as active.
            delay(1_500)
            media.jobs.collect { jobs ->
                val active = jobs.filter { it.active }
                if (active.isEmpty()) {
                    // Wait a little in case the next queued job is about to start.
                    delay(2_000)
                    if (media.jobs.first().none { it.active }) stopSelf()
                    return@collect
                }
                val recordings = active.filter { it.kind == MediaKind.RECORDING }
                val downloads = active.filter { it.kind != MediaKind.RECORDING }
                val title = listOfNotNull(
                    recordings.takeIf { it.isNotEmpty() }?.let { if (it.size == 1) "Recording ${it[0].subtitle ?: it[0].title}" else "Recording ${it.size} channels" },
                    downloads.takeIf { it.isNotEmpty() }?.let { if (it.size == 1) "Downloading ${it[0].title}" else "Downloading ${it.size} videos" },
                ).joinToString(" · ")
                val current = downloads.firstOrNull { it.status == MediaStatus.RUNNING }
                val text = when {
                    current != null -> current.progress?.let { "${(it * 100).toInt()}% · ${size(current.bytes)}" } ?: size(current.bytes)
                    recordings.isNotEmpty() -> "${size(recordings.sumOf { it.bytes })} saved to Download/${MediaStorage.ROOT}"
                    else -> "Waiting…"
                }
                val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, build(this@MediaJobService, title, text, current?.progress?.let { (it * 100).toInt() } ?: -1))
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "media_jobs"
        private const val NOTIFICATION_ID = 4101

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, MediaJobService::class.java)) }
        }

        private fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Downloads and recordings", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Progress of downloads and live recordings"
                    setShowBadge(false)
                },
            )
        }

        private fun build(context: Context, title: String, text: String?, percent: Int): Notification {
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_media)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(open)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .apply { if (percent >= 0) setProgress(100, percent, false) }
                .build()
        }

        private fun size(bytes: Long): String = when {
            bytes >= 1L shl 30 -> "%.2f GB".format(bytes / (1L shl 30).toDouble())
            bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
            else -> "${bytes / 1024} KB"
        }
    }
}
