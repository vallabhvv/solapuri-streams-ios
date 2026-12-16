package top.iptv18.streams.core.player

import androidx.compose.runtime.Composable
import top.iptv18.streams.core.data.EpgRepository
import top.iptv18.streams.core.model.PlaybackRequest

/** Times as the device shows them (Android: the system's 12/24-hour setting). */
internal fun interface ClockFormat {
    fun format(epochMs: Long): String
}

@Composable
internal expect fun rememberClockFormat(): ClockFormat

/** "Wed 16 Dec" in the device's language (day titles in the programme list). */
internal expect fun dayLabel(epochMs: Long): String

/** Opens an app screen from the player (Android: brings the main screen to the front). */
@Composable
internal expect fun rememberOpenApp(): (PlayerHooks.Destination) -> Unit

@Composable
internal expect fun rememberPlayerEpg(): EpgRepository

/** Programme reminders set in the guide, shown over the player (Android). */
@Composable
internal expect fun PlayerReminderPopups(onWatch: (PlaybackRequest) -> Unit)

/** "1:02:03" or "2:03" (as PlayerActivity.formatTime). */
internal fun formatPlayTime(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    fun two(v: Long) = v.toString().padStart(2, '0')
    return if (h > 0) "$h:${two(m)}:${two(s)}" else "$m:${two(s)}"
}
/** Screen size in dp (Android: the configuration's screenWidthDp / screenHeightDp). */
@Composable
internal expect fun screenWidthDp(): Int

@Composable
internal expect fun screenHeightDp(): Int
