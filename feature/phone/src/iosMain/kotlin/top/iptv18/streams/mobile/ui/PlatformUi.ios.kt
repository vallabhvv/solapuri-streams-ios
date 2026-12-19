package top.iptv18.streams.mobile.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import platform.Foundation.NSDate
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.launch
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject
import top.iptv18.streams.core.data.IosPickedFile
import top.iptv18.streams.core.data.PickedFile
import top.iptv18.streams.core.data.update.AppRelease
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSLocale
import platform.Foundation.currentLocale
import platform.Foundation.dateWithTimeIntervalSince1970

/** The message on screen now (shown by [ToastHost] at the iOS app's root). */
private val toastMessage = MutableStateFlow<String?>(null)

// shortcut: one display time (2.5 s) for short and long messages on iOS; add a duration if owners ask.
@Composable
actual fun rememberToast(long: Boolean): (String) -> Unit = { toastMessage.value = it }

/** Android-style toast for iOS: a short message at the bottom, gone after 2.5 s. */
@Composable
fun ToastHost() {
    val text by toastMessage.collectAsState()
    LaunchedEffect(text) {
        if (text != null) {
            delay(2_500)
            toastMessage.value = null
        }
    }
    Box(Modifier.fillMaxSize().padding(bottom = 96.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(text != null, enter = fadeIn(), exit = fadeOut()) {
            Text(
                text.orEmpty(),
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xE6202024)).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
actual fun rememberTimeFormat(): TimeText = remember {
    val formatter = NSDateFormatter().apply {
        dateStyle = NSDateFormatterNoStyle
        timeStyle = NSDateFormatterShortStyle
        locale = NSLocale.currentLocale
    }
    TimeText { formatter.stringFromDate(NSDate.dateWithTimeIntervalSince1970(it / 1000.0)) }
}

/** iOS needs no permission to save into the app's own storage. */
@Composable
actual fun rememberSavePermissions(): (() -> Unit) -> Unit = { block -> block() }
private fun nsDate(ms: Long) = NSDate.dateWithTimeIntervalSince1970(ms / 1000.0)

actual fun formatLocalDate(epochMs: Long, pattern: String): String = NSDateFormatter().apply {
    locale = NSLocale.currentLocale
    setLocalizedDateFormatFromTemplate(pattern.filter { it.isLetter() }) // a template lists fields only
}.stringFromDate(nsDate(epochMs))

actual fun isToday(epochMs: Long): Boolean = platform.Foundation.NSCalendar.currentCalendar.isDateInToday(nsDate(epochMs))

actual fun hourOfDay(epochMs: Long): Int =
    platform.Foundation.NSCalendar.currentCalendar.component(platform.Foundation.NSCalendarUnitHour, nsDate(epochMs)).toInt()

@Composable
actual fun rememberOpenUrl(): (String) -> Unit = { url ->
    platform.Foundation.NSURL.URLWithString(url)?.let { platform.UIKit.UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any>(), null) }
}

/** Shows a Files picker over the app's top screen. */
private fun present(controller: UIViewController) {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (top?.presentedViewController != null) top = top.presentedViewController
    top?.presentViewController(controller, animated = true, completion = null)
}

/** Delegate kept alive by the composable that uses it; [onPicked] gets the first chosen file. */
private class PickerDelegate : NSObject(), UIDocumentPickerDelegateProtocol {
    var onPicked: (NSURL) -> Unit = {}

    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.let(onPicked)
    }
}

/**
 * The Files app picker. It hands over the app's own copy of the file (asCopy), so no security-scoped access is
 * needed; the copy's path goes to the playlist store, which copies it into Application Support.
 */
@Composable
actual fun rememberFilePicker(onPicked: (PickedFile, String?) -> Unit): () -> Unit {
    val delegate = remember { PickerDelegate() }
    delegate.onPicked = { url -> url.path?.let { onPicked(IosPickedFile(it), url.lastPathComponent) } }
    return {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = true)
        picker.delegate = delegate
        present(picker)
    }
}

actual fun fileStamp(epochMs: Long): String = NSDateFormatter().apply {
    locale = NSLocale(localeIdentifier = "en_US_POSIX")
    dateFormat = "yyyyMMdd-HHmm"
}.stringFromDate(nsDate(epochMs))

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Composable
actual fun rememberSaveTextFile(mimeType: String, produce: suspend () -> String, onDone: (Throwable?) -> Unit): (fileName: String) -> Unit {
    val scope = rememberCoroutineScope()
    val delegate = remember { PickerDelegate() }
    val latestProduce by rememberUpdatedState(produce)
    val latestDone by rememberUpdatedState(onDone)
    delegate.onPicked = { latestDone(null) }
    return { name ->
        scope.launch {
            try {
                // Written to a temporary file first; Files then copies it where the user chooses.
                val path = NSTemporaryDirectory() + name
                val saved = NSString.create(string = latestProduce()).writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
                if (!saved) error("Cannot write file")
                val picker = UIDocumentPickerViewController(forExportingURLs = listOf(NSURL.fileURLWithPath(path)), asCopy = true)
                picker.delegate = delegate
                present(picker)
            } catch (e: Exception) {
                latestDone(e)
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberOpenTextFile(onText: suspend (String) -> Unit, onError: (Throwable) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val delegate = remember { PickerDelegate() }
    val latestText by rememberUpdatedState(onText)
    val latestError by rememberUpdatedState(onError)
    delegate.onPicked = { url ->
        scope.launch {
            try {
                val text = url.path?.let { NSString.stringWithContentsOfFile(it, NSUTF8StringEncoding, null) } ?: error("Cannot read file")
                latestText(text)
            } catch (e: Exception) {
                latestError(e)
            }
        }
    }
    return {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = true)
        picker.delegate = delegate
        present(picker)
    }
}

/** iOS apps are updated by the App Store: Settings shows no update entry here (AppUpdates.enabled is false). */
@Composable
actual fun rememberInstallUpdate(): (AppRelease) -> Unit = {}
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun LivePreviewVideo(vm: top.iptv18.streams.feature.catalog.LiveViewModel, modifier: Modifier) {
    val engine by vm.engine.collectAsState()
    val e = engine ?: return
    // Not interactive: taps go to the Compose preview box (full screen) above it.
    androidx.compose.ui.viewinterop.UIKitView(
        factory = { e.view },
        modifier = modifier,
        properties = androidx.compose.ui.viewinterop.UIKitInteropProperties(interactionMode = null),
    )
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun MultiSlotVideo(vm: top.iptv18.streams.feature.catalog.MultiScreenViewModel, slot: Int, modifier: Modifier) {
    val e = vm.engine(slot) ?: return
    androidx.compose.ui.viewinterop.UIKitView(
        factory = { e.view },
        modifier = modifier,
        properties = androidx.compose.ui.viewinterop.UIKitInteropProperties(interactionMode = null),
    )
}

@Composable
actual fun KeepScreenOn() {
    androidx.compose.runtime.DisposableEffect(Unit) {
        UIApplication.sharedApplication.idleTimerDisabled = true
        onDispose { UIApplication.sharedApplication.idleTimerDisabled = false }
    }
}

@Composable
actual fun rememberPlayFrom(): (top.iptv18.streams.core.model.PlaybackRequest, androidx.compose.ui.geometry.Rect?) -> Unit {
    val play = top.iptv18.streams.feature.catalog.LocalPlay.current
    return { request, _ -> play(request) }
}

/** iOS keeps the screen through a turn; "rotating" = the orientation now differs from when this screen opened. */
@Composable
actual fun rememberRotating(): () -> Boolean {
    val size = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val landscape = size.width > size.height
    val opened = remember { landscape }
    val now by rememberUpdatedState(landscape)
    return { now != opened }
}

// shortcut: iOS apps cannot record a stream in the background at a set time, so the guide hides "Schedule recording".
@Composable
actual fun rememberScheduleRecording(): ((top.iptv18.streams.core.model.Channel, top.iptv18.streams.core.model.Programme) -> Unit)? = null