package top.iptv18.streams.core.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import top.iptv18.streams.core.database.ReminderEntity
import top.iptv18.streams.core.database.StreamsDatabase

/**
 * Reminders on iOS, stored like Android's (the guide marks them).
 * shortcut: no alert yet; phase 5 adds a local notification at the reminder time.
 */
class IosReminders(private val db: StreamsDatabase) : ReminderScheduler {
    override fun keys(playlistId: Long): Flow<Set<String>> =
        db.reminders().observe(playlistId).map { list -> list.mapTo(HashSet()) { "${it.channelId}@${it.startMs}" } }

    override suspend fun set(playlistId: Long, channelId: String, channelName: String, title: String, startMs: Long, minutesBefore: Int) {
        val at = (startMs - minutesBefore * 60_000L).coerceAtLeast(nowMs())
        db.reminders().upsert(ReminderEntity(playlistId, channelId, startMs, title, channelName, at))
    }

    override suspend fun remove(playlistId: Long, channelId: String, startMs: Long) {
        db.reminders().delete(playlistId, channelId, startMs)
    }
}