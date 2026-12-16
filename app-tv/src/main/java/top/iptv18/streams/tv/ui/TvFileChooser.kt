package top.iptv18.streams.tv.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import java.io.File

/**
 * Picks an .m3u file with the remote. Most TV devices have no system document browser, so storage is browsed
 * in the app (internal storage, Downloads, USB drives, and the app's own folder, which is always readable);
 * the system picker is offered too for devices that have one.
 */
@Composable
fun TvFileChooser(onPicked: (Uri, String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val extras = StreamsThemeExtras.current
    val appFolder = remember { context.getExternalFilesDir(null)?.let { File(it, "playlists").apply { mkdirs() } } }
    val roots = remember { storageRoots(context, appFolder) }
    var root by remember { mutableStateOf<File?>(null) }
    var dir by remember { mutableStateOf<File?>(null) }
    var entries by remember { mutableStateOf<List<File>?>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var permissionTick by remember { mutableIntStateOf(0) }

    // Android 13+: .m3u files are indexed as audio playlists, so the music-and-audio permission makes other apps'
    // .m3u files visible; older versions use the storage permission.
    val storagePermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    fun granted() = ContextCompat.checkSelfPermission(context, storagePermission) == PackageManager.PERMISSION_GRANTED
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) message = "Storage access was not allowed. Use the app folder or the system file picker."
        permissionTick++
    }
    val systemPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "playlist.m3u"
            onPicked(uri, name)
        }
    }

    fun open(target: File?, newRoot: File? = root) {
        message = null
        if (target != null && newRoot != appFolder && !granted()) {
            permission.launch(storagePermission)
        }
        root = newRoot
        dir = target
    }

    LaunchedEffect(dir, permissionTick) {
        val d = dir
        entries = if (d == null) emptyList() else withContext(Dispatchers.IO) {
            d.listFiles()?.filter { f -> !f.name.startsWith(".") && (f.isDirectory || f.extension.lowercase() in PLAYLIST_EXTENSIONS) }
                ?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
        }
    }

    BackHandler {
        val d = dir
        when {
            d == null -> onDismiss()
            d == root -> open(null, null)
            else -> open(d.parentFile)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.fillMaxHeight().width(460.dp).background(extras.surfaces.containerLow, RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Choose a playlist file", style = MaterialTheme.typography.titleLarge)
            Text(
                dir?.absolutePath ?: "Files ending in .m3u, .m3u8 or .txt",
                style = MaterialTheme.typography.bodySmall, color = extras.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            val first = remember(dir, entries) { FocusRequester() }
            LaunchedEffect(dir, entries) { runCatching { first.requestFocus() } }
            LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (dir == null) {
                    items(roots, key = { it.second.absolutePath }) { (label, file) ->
                        val isFirst = roots.first().second == file
                        ListItem(
                            selected = false,
                            onClick = { open(file, file) },
                            headlineContent = { Text(label) },
                            supportingContent = {
                                Text(
                                    if (file == appFolder) "Copy .m3u files here over USB or the network" else file.absolutePath,
                                    color = extras.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            },
                            colors = tvListColors(),
                            modifier = if (isFirst) Modifier.focusRequester(first) else Modifier,
                        )
                    }
                    item(key = "system") {
                        ListItem(
                            selected = false,
                            onClick = {
                                try {
                                    systemPicker.launch(arrayOf("*/*"))
                                } catch (e: ActivityNotFoundException) {
                                    message = "This device has no system file picker."
                                }
                            },
                            headlineContent = { Text("System file picker") },
                            supportingContent = { Text("Cloud drives and other apps, if the device has a picker", color = extras.textSecondary) },
                            colors = tvListColors(),
                        )
                    }
                } else {
                    val list = entries
                    if (list == null || list.isEmpty()) {
                        item(key = "empty") {
                            ListItem(
                                selected = false,
                                onClick = { open(if (dir == root) null else dir?.parentFile, if (dir == root) null else root) },
                                headlineContent = { Text(if (list == null) "This folder can't be read on this device" else "No playlist files here") },
                                supportingContent = {
                                    Text(
                                        if (list == null) "Try the system file picker, or copy the file to the app folder" else "Press OK to go back",
                                        color = extras.textSecondary,
                                    )
                                },
                                colors = tvListColors(),
                                modifier = Modifier.focusRequester(first),
                            )
                        }
                    } else {
                        items(list, key = { it.absolutePath }) { f ->
                            ListItem(
                                selected = false,
                                onClick = { if (f.isDirectory) open(f) else onPicked(Uri.fromFile(f), f.name) },
                                headlineContent = { Text(if (f.isDirectory) "📁  ${f.name}" else f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = if (f.isDirectory) null else ({ Text(sizeText(f.length()), color = extras.textSecondary) }),
                                colors = tvListColors(),
                                modifier = if (f == list.first()) Modifier.focusRequester(first) else Modifier,
                            )
                        }
                    }
                }
            }
            Text("Back goes up one folder", style = MaterialTheme.typography.labelSmall, color = extras.textMuted)
        }
    }
}

private val PLAYLIST_EXTENSIONS = setOf("m3u", "m3u8", "txt")

private fun sizeText(bytes: Long): String = when {
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes bytes"
}

private fun storageRoots(context: android.content.Context, appFolder: File?): List<Pair<String, File>> = buildList {
    @Suppress("DEPRECATION")
    val primary = Environment.getExternalStorageDirectory()
    add("Internal storage" to primary)
    @Suppress("DEPRECATION")
    add("Downloads" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
    // USB drives and SD cards: the volume root above each app-specific folder.
    context.getExternalFilesDirs(null).drop(1).filterNotNull().forEachIndexed { i, f ->
        val volume = File(f.absolutePath.substringBefore("/Android/"))
        add((if (i == 0) "USB / SD card" else "USB / SD card ${i + 1}") to volume)
    }
    appFolder?.let { add("App folder" to it) }
}
