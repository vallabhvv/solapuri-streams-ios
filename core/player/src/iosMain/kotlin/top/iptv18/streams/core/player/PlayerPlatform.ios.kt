package top.iptv18.streams.core.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSLocale
import platform.Foundation.currentLocale
import platform.Foundation.dateWithTimeIntervalSince1970
import top.iptv18.streams.core.data.EpgRepository
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.model.PlaybackRequest

/** The app graph for the iOS player overlay (set by the iOS player screen). */
val LocalPlayerGraph = staticCompositionLocalOf<StreamsGraph> { error("LocalPlayerGraph not provided") }

private fun date(epochMs: Long) = NSDate.dateWithTimeIntervalSince1970(epochMs / 1000.0)

/** iOS follows the device's 12/24-hour setting through the short time style. */
@Composable
internal actual fun rememberClockFormat(): ClockFormat = remember {
    val formatter = NSDateFormatter().apply {
        dateStyle = NSDateFormatterNoStyle
        timeStyle = NSDateFormatterShortStyle
        locale = NSLocale.currentLocale
    }
    ClockFormat { formatter.stringFromDate(date(it)) }
}

internal actual fun dayLabel(epochMs: Long): String = NSDateFormatter().apply {
    locale = NSLocale.currentLocale
    setLocalizedDateFormatFromTemplate("EEE d MMM")
}.stringFromDate(date(epochMs))

/** The iOS navigation collects [PlayerHooks.requests]. */
@Composable
internal actual fun rememberOpenApp(): (PlayerHooks.Destination) -> Unit = { PlayerHooks.request(it) }

@Composable
internal actual fun rememberPlayerEpg(): EpgRepository = LocalPlayerGraph.current.epg

@Composable
internal actual fun PlayerReminderPopups(onWatch: (PlaybackRequest) -> Unit) = ReminderPopupHost(onWatch)

@Composable
internal actual fun rememberReminderGraph(): StreamsGraph = LocalPlayerGraph.current
@Composable
internal actual fun screenWidthDp(): Int = with(androidx.compose.ui.platform.LocalDensity.current) { androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width.toDp().value.toInt() }

@Composable
internal actual fun screenHeightDp(): Int = with(androidx.compose.ui.platform.LocalDensity.current) { androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toDp().value.toInt() }
