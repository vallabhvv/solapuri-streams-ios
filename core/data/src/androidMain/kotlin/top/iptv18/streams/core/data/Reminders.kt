package top.iptv18.streams.core.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import top.iptv18.streams.core.database.ReminderEntity
import top.iptv18.streams.core.database.StreamsDatabase
import java.util.concurrent.TimeUnit

/** A due reminder, shown as a pop-up in the app (or a notification when the app is not on screen). */
data class Reminder(
    val playlistId: Long,
    val channelId: String,
    val channelName: String,
    val title: String,
    val startMs: Long,
    val remindAtMs: Long,
)

/**
 * TV guide › long press › Set reminder. A reminder fires [minutesBefore] the programme starts: while the app is on
 * screen it shows a pop-up (Watch / Dismiss); otherwise a notification that opens the channel.
 */
class ReminderRepository(private val context: Context, private val db: StreamsDatabase) : ReminderScheduler {

    /** "channelId@startMs" of every reminder of a playlist (the guide marks those programmes). */
    override fun keys(playlistId: Long): Flow<Set<String>> =
        db.reminders().observe(playlistId).map { list -> list.mapTo(HashSet()) { key(it.channelId, it.startMs) } }

    override suspend fun set(playlistId: Long, channelId: String, channelName: String, title: String, startMs: Long, minutesBefore: Int) {
        val at = (startMs - minutesBefore * 60_000L).coerceAtLeast(System.currentTimeMillis())
        db.reminders().upsert(ReminderEntity(playlistId, channelId, startMs, title, channelName, at))
        val work = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay((at - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("pid" to playlistId, "cid" to channelId, "start" to startMs))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(workName(playlistId, channelId, startMs), ExistingWorkPolicy.REPLACE, work)
        _changed.value += 1
    }

    override suspend fun remove(playlistId: Long, channelId: String, startMs: Long) {
        db.reminders().delete(playlistId, channelId, startMs)
        WorkManager.getInstance(context).cancelUniqueWork(workName(playlistId, channelId, startMs))
        _changed.value += 1
    }

    /** Takes the reminders that are due now (each is shown once). */
    suspend fun takeDue(now: Long = System.currentTimeMillis()): List<Reminder> {
        db.reminders().deleteOlderThan(now - 6 * 3_600_000L)
        return db.reminders().due(now).map { r ->
            remove(r.playlistId, r.channelId, r.startMs)
            Reminder(r.playlistId, r.channelId, r.channelName, r.title, r.startMs, r.remindAtMs)
        }
    }

    private val _changed = MutableStateFlow(0)
    /** Bumped when reminders are added or removed (pop-up hosts look again). */
    val changed: StateFlow<Int> = _changed.asStateFlow()

    companion object {
        fun key(channelId: String, startMs: Long) = "$channelId@$startMs"
        private fun workName(pid: Long, cid: String, start: Long) = "reminder-$pid-$cid-$start"

        /** Extras of the notification's intent: the app opens and plays this channel. */
        const val EXTRA_PLAY_PLAYLIST = "top.iptv18.streams.PLAY_PLAYLIST"
        const val EXTRA_PLAY_CHANNEL = "top.iptv18.streams.PLAY_CHANNEL"
    }
}

/** Fires one reminder. While the app is on screen its pop-up shows it instead (and removes it first). */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = applicationContext.appGraph
        if (graph.appVisible.value) return Result.success()
        val pid = inputData.getLong("pid", -1)
        val cid = inputData.getString("cid") ?: return Result.success()
        val start = inputData.getLong("start", 0)
        val r = graph.database.reminders().get(pid, cid, start) ?: return Result.success()
        graph.reminders.remove(pid, cid, start)
        notify(applicationContext, r)
        // Settings › Other › Reminders › Wake up from sleep mode: open the app on the channel.
        if (graph.options.load().bool(Opt.REMIND_WAKE)) {
            openIntent(applicationContext, r)?.let { runCatching { applicationContext.startActivity(it) } }
        }
        return Result.success()
    }

    private fun openIntent(c: Context, r: ReminderEntity): Intent? =
        c.packageManager.getLaunchIntentForPackage(c.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            putExtra(ReminderRepository.EXTRA_PLAY_PLAYLIST, r.playlistId)
            putExtra(ReminderRepository.EXTRA_PLAY_CHANNEL, r.channelId)
        }

    private fun notify(c: Context, r: ReminderEntity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Programme reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Reminders you set in the TV guide"
                },
            )
        }
        val open = openIntent(c, r)?.let { PendingIntent.getActivity(c, r.hashCode(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val time = android.text.format.DateFormat.getTimeFormat(c).format(java.util.Date(r.startMs))
        val notification = NotificationCompat.Builder(c, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_media)
            .setContentTitle(r.title)
            .setContentText("$time · ${r.channelName}")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(c).notify(r.hashCode(), notification) }
    }

    private companion object {
        const val CHANNEL_ID = "reminders"
    }
}
