package top.iptv18.streams.core.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import top.iptv18.streams.core.database.ReminderEntity
import top.iptv18.streams.core.database.StreamsDatabase

/**
 * Reminders on iOS, stored like Android's (the guide marks them). While the app is open the pop-up shows them; when
 * it is not, a local notification (iOS shows none while the app is in front, so there is no double alert there).
 */
class IosReminders(private val db: StreamsDatabase) : ReminderScheduler {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    override fun keys(playlistId: Long): Flow<Set<String>> =
        db.reminders().observe(playlistId).map { list -> list.mapTo(HashSet()) { "${it.channelId}@${it.startMs}" } }

    override suspend fun set(playlistId: Long, channelId: String, channelName: String, title: String, startMs: Long, minutesBefore: Int) {
        val at = (startMs - minutesBefore * 60_000L).coerceAtLeast(nowMs())
        db.reminders().upsert(ReminderEntity(playlistId, channelId, startMs, title, channelName, at))
        notifyAt(id(playlistId, channelId, startMs), title, "${time(startMs)} · $channelName", at)
    }

    override suspend fun remove(playlistId: Long, channelId: String, startMs: Long) {
        db.reminders().delete(playlistId, channelId, startMs)
        center.removePendingNotificationRequestsWithIdentifiers(listOf(id(playlistId, channelId, startMs)))
    }

    override suspend fun takeDue(now: Long): List<Reminder> {
        db.reminders().deleteOlderThan(now - 6 * 3_600_000L)
        return db.reminders().due(now).map { r ->
            remove(r.playlistId, r.channelId, r.startMs)
            Reminder(r.playlistId, r.channelId, r.channelName, r.title, r.startMs, r.remindAtMs)
        }
    }

    /** Asks for permission the first time (iOS shows its own dialog once), then schedules the alert. */
    private fun notifyAt(id: String, title: String, body: String, atMs: Long) {
        center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { granted, _ ->
            if (!granted) return@requestAuthorizationWithOptions
            val content = UNMutableNotificationContent().apply {
                setTitle(title)
                setBody(body)
                setSound(UNNotificationSound.defaultSound)
            }
            val seconds = ((atMs - nowMs()) / 1000.0).coerceAtLeast(1.0)
            val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(seconds, repeats = false)
            center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(id, content, trigger), withCompletionHandler = null)
        }
    }

    private fun id(playlistId: Long, channelId: String, startMs: Long) = "reminder-$playlistId-$channelId-$startMs"

    private fun time(epochMs: Long): String = NSDateFormatter().apply {
        dateStyle = NSDateFormatterNoStyle
        timeStyle = NSDateFormatterShortStyle
    }.stringFromDate(NSDate.dateWithTimeIntervalSince1970(epochMs / 1000.0))
}
