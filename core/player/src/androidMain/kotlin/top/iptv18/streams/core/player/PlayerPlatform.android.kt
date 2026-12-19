package top.iptv18.streams.core.player

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import top.iptv18.streams.core.data.EpgRepository
import top.iptv18.streams.core.data.appGraph
import top.iptv18.streams.core.model.PlaybackRequest

@Composable
internal actual fun rememberClockFormat(): ClockFormat {
    val context = LocalContext.current
    return remember {
        val format = android.text.format.DateFormat.getTimeFormat(context)
        ClockFormat { format.format(java.util.Date(it)) }
    }
}

internal actual fun dayLabel(epochMs: Long): String = android.text.format.DateFormat.format("EEE d MMM", epochMs).toString()

@Composable
internal actual fun rememberOpenApp(): (PlayerHooks.Destination) -> Unit {
    val context = LocalContext.current
    return { PlayerHooks.open(context, it) }
}

@Composable
internal actual fun rememberPlayerEpg(): EpgRepository = LocalContext.current.appGraph.epg

@Composable
internal actual fun PlayerReminderPopups(onWatch: (PlaybackRequest) -> Unit) = ReminderPopupHost(onWatch)

/** The Cast button (a MediaRouteButton view) for the overlay's top bar. */
internal fun castSlot(view: View?): (@Composable () -> Unit)? = view?.let { v ->
    { AndroidView(factory = { v.also { (it.parent as? ViewGroup)?.removeView(it) } }, modifier = Modifier.size(40.dp)) }
}

/** Opens a screen of the app from the player: asks the app's navigation and brings its main screen to the front. */
internal fun PlayerHooks.open(context: android.content.Context, destination: PlayerHooks.Destination) {
    request(destination)
    context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        ?.let { runCatching { context.startActivity(it) } }
}
@Composable
internal actual fun screenWidthDp(): Int = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp

@Composable
internal actual fun screenHeightDp(): Int = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp

@Composable
internal actual fun rememberReminderGraph(): top.iptv18.streams.core.data.StreamsGraph {
    val context = LocalContext.current
    return remember { context.appGraph }
}
