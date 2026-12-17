package top.iptv18.streams.core.data

import kotlinx.coroutines.flow.Flow

/**
 * Programme and watch-later reminders. Android: ReminderRepository (WorkManager, pop-up or notification);
 * iOS: IosReminders. Keys are "channelId@startMs".
 */
interface ReminderScheduler {
    fun keys(playlistId: Long): Flow<Set<String>>
    suspend fun set(playlistId: Long, channelId: String, channelName: String, title: String, startMs: Long, minutesBefore: Int)
    suspend fun remove(playlistId: Long, channelId: String, startMs: Long)
}