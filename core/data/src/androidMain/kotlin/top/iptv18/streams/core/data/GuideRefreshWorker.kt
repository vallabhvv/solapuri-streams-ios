package top.iptv18.streams.core.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import top.iptv18.streams.core.model.EpgState
import java.util.concurrent.TimeUnit

/** Refreshes the active playlist's TV guide every 12 hours while connected. */
class GuideRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = applicationContext.appGraph
        val playlist = graph.playlists.activePlaylist.first() ?: return Result.success()
        graph.epg.importNow(playlist.id)
        return when (graph.epg.state(playlist.id).first()) {
            is EpgState.Failed -> if (runAttemptCount < 2) Result.retry() else Result.success()
            else -> Result.success()
        }
    }

    companion object {
        private const val NAME = "guide-refresh"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<GuideRefreshWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay(1, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
