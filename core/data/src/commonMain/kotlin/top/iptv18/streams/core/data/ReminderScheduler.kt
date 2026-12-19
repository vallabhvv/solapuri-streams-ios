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

    /** Takes the reminders that are due now (each is shown once). */
    suspend fun takeDue(now: Long = nowMs()): List<Reminder>
}

/** A due reminder, shown as a pop-up in the app (or a notification when the app is not on screen). */
data class Reminder(
    val playlistId: Long,
    val channelId: String,
    val channelName: String,
    val title: String,
    val startMs: Long,
    val remindAtMs: Long,
)