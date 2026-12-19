package top.iptv18.streams.mobile.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.iptv18.streams.core.data.PickedFile
import top.iptv18.streams.feature.catalog.MediaViewModel
import top.iptv18.streams.feature.catalog.sharedViewModel

/** An on-screen message (Android: Toast, LENGTH_LONG when [long]). */
@Composable
expect fun rememberToast(long: Boolean = false): (String) -> Unit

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

/** "20261218-1930": the local time for file names, always with Latin digits. */
expect fun fileStamp(epochMs: Long): String

/**
 * Lets the user choose where to save a text file (Android: the system "save as" screen; iOS: Files), writes [produce]'s
 * text there and reports the result to [onDone] (null when saved). Returns "ask, suggesting this file name".
 */
@Composable
expect fun rememberSaveTextFile(mimeType: String, produce: suspend () -> String, onDone: (Throwable?) -> Unit): (fileName: String) -> Unit

/** Lets the user pick a text file and passes its text to [onText]; errors go to [onError]. Returns "open the picker". */
@Composable
expect fun rememberOpenTextFile(onText: suspend (String) -> Unit, onError: (Throwable) -> Unit): () -> Unit

/** Downloads and installs an app update (Android direct builds; iOS apps are updated by the App Store). */
@Composable
expect fun rememberInstallUpdate(): (top.iptv18.streams.core.data.update.AppRelease) -> Unit

/** The live preview's picture (Android: ExoPlayer in a PlayerView; iOS: the VLC engine's view). Nothing until it plays. */
@Composable
expect fun LivePreviewVideo(vm: top.iptv18.streams.feature.catalog.LiveViewModel, modifier: androidx.compose.ui.Modifier)

/** A multi-screen window's picture. */
@Composable
expect fun MultiSlotVideo(vm: top.iptv18.streams.feature.catalog.MultiScreenViewModel, slot: Int, modifier: androidx.compose.ui.Modifier)

/** Keeps the display on while this is on screen. */
@Composable
expect fun KeepScreenOn()

/** Starts the player; Android lets it grow out of [bounds] (the preview's window coordinates) when given. */
@Composable
expect fun rememberPlayFrom(): (top.iptv18.streams.core.model.PlaybackRequest, androidx.compose.ui.geometry.Rect?) -> Unit

/** True while the screen is being rebuilt for a turn of the phone (Android: a configuration change). */
@Composable
expect fun rememberRotating(): () -> Boolean

/** Records a future programme when it airs (Android); null where the app cannot record in the background (iOS). */
@Composable
expect fun rememberScheduleRecording(): ((top.iptv18.streams.core.model.Channel, top.iptv18.streams.core.model.Programme) -> Unit)?