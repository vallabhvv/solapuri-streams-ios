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
