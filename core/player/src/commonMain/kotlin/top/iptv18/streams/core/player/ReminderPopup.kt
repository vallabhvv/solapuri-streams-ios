package top.iptv18.streams.core.player

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import top.iptv18.streams.core.data.Opt
import top.iptv18.streams.core.data.Reminder
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlaybackRequest

/**
 * Shows due programme reminders as a pop-up (Watch / Dismiss) on the screen in front: the main screen or the
 * player. Only the screen that is resumed looks, so a reminder appears once. Settings › Other › Reminders sets the
 * pop-up timeout and what happens when it runs out.
 */
@Composable
fun ReminderPopupHost(onWatch: (PlaybackRequest) -> Unit) {
    val graph = rememberReminderGraph()
    val clock = rememberClockFormat()
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var showing by remember { mutableStateOf<Reminder?>(null) }
    val queue = remember { ArrayDeque<Reminder>() }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                if (showing == null) {
                    queue.addAll(runCatching { graph.reminders.takeDue() }.getOrDefault(emptyList()))
                    showing = queue.removeFirstOrNull()
                }
                delay(10_000)
            }
        }
    }
    val r = showing ?: return
    // Movies and shows are saved as "MOVIE:<id>" / "SERIES:<id>" (Remind me to watch); everything else is a channel.
    val vodKind = when {
        r.channelId.startsWith("MOVIE:") -> ContentKind.MOVIE
        r.channelId.startsWith("SERIES:") -> ContentKind.SERIES
        else -> null
    }
    val request = PlaybackRequest(r.playlistId, vodKind ?: ContentKind.LIVE, if (vodKind != null) r.channelId.substringAfter(':') else r.channelId)
    val close = { showing = queue.removeFirstOrNull() }
    LaunchedEffect(r) {
        val o = graph.options.options.value
        val timeout = o.int(Opt.REMIND_TIMEOUT)
        if (timeout <= 0) return@LaunchedEffect
        delay(timeout * 1_000L)
        if (o.string(Opt.REMIND_ACTION) == "WATCH") onWatch(request)
        close()
    }
    val time = clock.format(r.startMs)
    val started = r.startMs <= top.iptv18.streams.core.data.nowMs()
    AlertDialog(
        onDismissRequest = close,
        title = { Text(r.title) },
        text = { Text(if (vodKind != null) "Time to watch · ${r.channelName}" else (if (started) "Started at $time" else "Starts at $time") + " on ${r.channelName}") },
        confirmButton = { TextButton(onClick = { onWatch(request); close() }) { Text("Watch") } },
        dismissButton = { TextButton(onClick = close) { Text("Dismiss") } },
    )
}

/** The graph whose reminders are due (Android: the app's graph; iOS: the one the app provides as [LocalPlayerGraph]). */
@Composable
internal expect fun rememberReminderGraph(): top.iptv18.streams.core.data.StreamsGraph
