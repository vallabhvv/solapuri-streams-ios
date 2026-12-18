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

@Composable
actual fun rememberToast(): (String) -> Unit {
    val context = LocalContext.current
    return { text -> Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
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