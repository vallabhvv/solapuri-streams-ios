package top.iptv18.streams.core.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/**
 * TV guide › long press › Schedule recording: records a programme that has not started, from
 * Settings › Other › Recording › "start before" minutes until "stop after" minutes past its end.
 */
object ScheduledRecording {
    fun schedule(context: Context, playlistId: Long, channelId: String, title: String, startMs: Long, endMs: Long, options: AppOptions) {
        val begin = startMs - options.int(Opt.RECORD_BEFORE) * 60_000L
        val stop = endMs + options.int(Opt.RECORD_AFTER) * 60_000L
        val work = OneTimeWorkRequestBuilder<ScheduledRecordWorker>()
            .setInitialDelay((begin - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("pid" to playlistId, "cid" to channelId, "title" to title, "stop" to stop))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(name(playlistId, channelId, startMs), ExistingWorkPolicy.REPLACE, work)
    }

    fun cancel(context: Context, playlistId: Long, channelId: String, startMs: Long) {
        WorkManager.getInstance(context).cancelUniqueWork(name(playlistId, channelId, startMs))
    }

    private fun name(pid: Long, cid: String, start: Long) = "record-$pid-$cid-$start"
}

class ScheduledRecordWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val pid = inputData.getLong("pid", -1)
        val cid = inputData.getString("cid") ?: return Result.success()
        val stop = inputData.getLong("stop", 0)
        if (pid < 0 || stop <= System.currentTimeMillis()) return Result.success()
        runCatching { applicationContext.appGraph.media.record(pid, cid, stop, inputData.getString("title")) }
        return Result.success()
    }
}
