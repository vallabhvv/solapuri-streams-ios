package top.iptv18.streams.mobile.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
actual fun rememberToast(long: Boolean): (String) -> Unit {
    val context = LocalContext.current
    return { text -> Toast.makeText(context, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show() }
}

@Composable
actual fun rememberTimeFormat(): TimeText {
    val context = LocalContext.current
    return remember(context) {
        val format = android.text.format.DateFormat.getTimeFormat(context)
        TimeText { format.format(java.util.Date(it)) }
    }
}

/**
 * Returns an action that asks for what saving needs (the progress notification on Android 13+, storage on
 * Android 9 and older) and then runs [block]. Saving works without the notification permission too.
 */
@Composable
actual fun rememberSavePermissions(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val storageDenied = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && result[Manifest.permission.WRITE_EXTERNAL_STORAGE] == false
        if (storageDenied) Toast.makeText(context, "Saving needs the storage permission.", Toast.LENGTH_LONG).show() else pending?.invoke()
        pending = null
    }
    return { block ->
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isEmpty()) block() else {
            pending = block
            launcher.launch(wanted.toTypedArray())
        }
    }
}

actual fun formatLocalDate(epochMs: Long, pattern: String): String = android.text.format.DateFormat.format(pattern, epochMs).toString()

actual fun isToday(epochMs: Long): Boolean = android.text.format.DateUtils.isToday(epochMs)

actual fun hourOfDay(epochMs: Long): Int = java.util.Calendar.getInstance().apply { timeInMillis = epochMs }.get(java.util.Calendar.HOUR_OF_DAY)

@Composable
actual fun rememberOpenUrl(): (String) -> Unit {
    val context = LocalContext.current
    return { url -> top.iptv18.streams.feature.catalog.openWebsite(context, url) }
}

@Composable
actual fun rememberFilePicker(onPicked: (top.iptv18.streams.core.data.PickedFile, String?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: android.net.Uri? ->
        if (uri != null) {
            val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
            onPicked(uri, name)
        }
    }
    return { picker.launch(arrayOf("*/*")) }
}

actual fun fileStamp(epochMs: Long): String = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date(epochMs))

@Composable
actual fun rememberSaveTextFile(mimeType: String, produce: suspend () -> String, onDone: (Throwable?) -> Unit): (fileName: String) -> Unit {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val latestProduce by androidx.compose.runtime.rememberUpdatedState(produce)
    val latestDone by androidx.compose.runtime.rememberUpdatedState(onDone)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mimeType)) { uri ->
        if (uri != null) scope.launch {
            try {
                val text = latestProduce()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } ?: error("Cannot write file")
                }
                latestDone(null)
            } catch (e: Exception) {
                latestDone(e)
            }
        }
    }
    return { name -> launcher.launch(name) }
}

@Composable
actual fun rememberOpenTextFile(onText: suspend (String) -> Unit, onError: (Throwable) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val latestText by androidx.compose.runtime.rememberUpdatedState(onText)
    val latestError by androidx.compose.runtime.rememberUpdatedState(onError)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("Cannot read file")
                }
                latestText(text)
            } catch (e: Exception) {
                latestError(e)
            }
        }
    }
    return { launcher.launch(arrayOf("application/json", "text/plain", "*/*")) }
}

@Composable
actual fun rememberInstallUpdate(): (top.iptv18.streams.core.data.update.AppRelease) -> Unit {
    val context = LocalContext.current
    val vm = top.iptv18.streams.feature.catalog.graphViewModel(key = "update") { top.iptv18.streams.feature.catalog.UpdateViewModel(it) }
    return { release -> vm.update(context, release) }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
actual fun LivePreviewVideo(vm: top.iptv18.streams.feature.catalog.LiveViewModel, modifier: androidx.compose.ui.Modifier) {
    val player by vm.previewPlayer.collectAsStateWithLifecycle()
    val p = player ?: return
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { ctx ->
            androidx.media3.ui.PlayerView(ctx).apply {
                useController = false
                resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setKeepContentOnPlayerReset(true) // kept across hand-overs; PictureGuard blanks it when another channel starts
                isClickable = false
                isFocusable = false
            }
        },
        update = { if (it.player !== p) top.iptv18.streams.core.player.PictureGuard.setPlayer(it, p) },
        onRelease = { top.iptv18.streams.core.player.PictureGuard.setPlayer(it, null) },
        modifier = modifier,
    )
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
actual fun MultiSlotVideo(vm: top.iptv18.streams.feature.catalog.MultiScreenViewModel, slot: Int, modifier: androidx.compose.ui.Modifier) {
    val player = vm.player(slot) ?: return
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { ctx ->
            androidx.media3.ui.PlayerView(ctx).apply {
                useController = false
                resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                isClickable = false
                isFocusable = false
            }
        },
        update = { it.player = player },
        onRelease = { it.player = null },
        modifier = modifier,
    )
}

@Composable
actual fun KeepScreenOn() {
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
actual fun rememberPlayFrom(): (top.iptv18.streams.core.model.PlaybackRequest, androidx.compose.ui.geometry.Rect?) -> Unit {
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    return { request, b ->
        val rect = b?.let { android.graphics.Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }
        top.iptv18.streams.core.player.Playback.start(context, request, view, rect)
    }
}

@Composable
actual fun rememberRotating(): () -> Boolean {
    val activity = androidx.activity.compose.LocalActivity.current
    return { activity?.isChangingConfigurations == true }
}

@Composable
actual fun rememberScheduleRecording(): ((top.iptv18.streams.core.model.Channel, top.iptv18.streams.core.model.Programme) -> Unit)? {
    val context = LocalContext.current
    val graph = top.iptv18.streams.feature.catalog.LocalStreamsGraph.current
    return { channel, programme ->
        top.iptv18.streams.core.data.ScheduledRecording.schedule(context, channel.playlistId, channel.id, programme.title, programme.startMs, programme.stopMs, graph.options.options.value)
    }
}