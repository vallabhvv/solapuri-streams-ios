package top.iptv18.streams.mobile.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.iptv18.streams.core.data.PickedFile
import top.iptv18.streams.feature.catalog.MediaViewModel
import top.iptv18.streams.feature.catalog.sharedViewModel

/** A short on-screen message (Android: Toast). */
@Composable
expect fun rememberToast(): (String) -> Unit

/** Times as the device shows them (Android: the system 12/24-hour setting). */
fun interface TimeText {
    fun format(epochMs: Long): String
}

@Composable
expect fun rememberTimeFormat(): TimeText

/** Asks for what saving files needs (Android: notification/storage permissions), then runs the block. */
@Composable
expect fun rememberSavePermissions(): (() -> Unit) -> Unit

/** Downloads and recordings (one per screen, as before). */
@Composable
fun mediaViewModel(): MediaViewModel = sharedViewModel(key = "media") { MediaViewModel(it) }
/** Shows the view model's last message (download started, or why it could not) as a toast. */
@Composable
fun MediaMessages(vm: MediaViewModel) {
    val toast = rememberToast()
    val message by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) {
        message?.let {
            toast(it)
            vm.clearMessage()
        }
    }
}

/** A date in the device's language, Android DateFormat [pattern] such as "EEE, d MMM" (iOS: the same fields, localised). */
expect fun formatLocalDate(epochMs: Long, pattern: String): String

/** True when [epochMs] is on today's date in the device's time zone. */
expect fun isToday(epochMs: Long): Boolean

/** Hour of the day 0-23 in the device's time zone. */
expect fun hourOfDay(epochMs: Long): Int

/** Opens a web address in the browser (Android: openWebsite, with its "no browser" message). */
@Composable
expect fun rememberOpenUrl(): (String) -> Unit

/** Lets the user pick a playlist file; [onPicked] gets it and its display name. Returns "open the picker". */
@Composable
expect fun rememberFilePicker(onPicked: (PickedFile, String?) -> Unit): () -> Unit