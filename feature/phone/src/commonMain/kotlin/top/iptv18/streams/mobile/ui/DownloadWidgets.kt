package top.iptv18.streams.mobile.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.iptv18.streams.core.data.media.MediaJob
import top.iptv18.streams.core.data.media.MediaKind
import top.iptv18.streams.core.data.media.MediaStatus
import top.iptv18.streams.core.designsystem.StreamsIcons
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.feature.catalog.MediaViewModel
import top.iptv18.streams.feature.catalog.Texts

/** Asks before cancelling a download ([cancel]) and how to delete a finished one ([delete]: keep in gallery or not). */
@Composable
fun DownloadDialogs(vm: top.iptv18.streams.feature.catalog.MediaViewModel, cancel: androidx.compose.runtime.MutableState<MediaJob?>, delete: androidx.compose.runtime.MutableState<MediaJob?>) {
    cancel.value?.let { job ->
        AlertDialog(
            onDismissRequest = { cancel.value = null },
            title = { Text("Cancel download?") },
            text = { Text("\"${job.title}\" stops downloading and the part saved so far is removed.") },
            confirmButton = { TextButton(onClick = { vm.cancel(job.id); cancel.value = null }) { Text("Cancel download") } },
            dismissButton = { TextButton(onClick = { cancel.value = null }) { Text("Keep downloading") } },
        )
    }
    delete.value?.let { job ->
        val done = job.status == MediaStatus.DONE
        AlertDialog(
            onDismissRequest = { delete.value = null },
            title = { Text("Delete \"${job.title}\"?") },
            text = { Text(if (done) "Keep the video in the gallery (Download/Solapuri) and only remove it from the app, or delete the video from the device too?" else "The entry is removed.") },
            confirmButton = {
                TextButton(onClick = { vm.remove(job.id, deleteFile = true); delete.value = null }) { Text(if (done) "Delete from gallery too" else "Delete") }
            },
            dismissButton = {
                Row {
                    if (done) TextButton(onClick = { vm.remove(job.id, deleteFile = false); delete.value = null }) { Text("Keep in gallery") }
                    TextButton(onClick = { delete.value = null }) { Text("Cancel") }
                }
            },
        )
    }
}

/** Download button for a movie: Download, progress while saving (with Cancel), or Downloaded (with Delete). */
@Composable
fun DownloadButton(job: MediaJob?, onDownload: () -> Unit, modifier: Modifier = Modifier, onCancel: (() -> Unit)? = null, onDelete: (() -> Unit)? = null) {
    val extras = StreamsThemeExtras.current
    when {
        job == null || job.status == MediaStatus.FAILED || job.status == MediaStatus.CANCELLED ->
            OutlinedButton(onClick = onDownload, modifier = modifier) {
                Icon(StreamsIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (job?.status == MediaStatus.FAILED) "Download again" else "Download")
            }
        job.active -> Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (job.status == MediaStatus.QUEUED) "Waiting to download…" else "Downloading… ${job.progress?.let { "${(it * 100).toInt()}%" } ?: Texts.bytes(job.bytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = extras.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                if (onCancel != null) TextButton(onClick = onCancel) { Text("Cancel") }
            }
            val p = job.progress
            if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth(), color = extras.focusRing)
            else LinearProgressIndicator(Modifier.fillMaxWidth(), color = extras.focusRing)
        }
        else -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = extras.focusRing, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Downloaded · ${job.location}", style = MaterialTheme.typography.bodySmall, color = extras.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete") }
        }
    }
}

/** Small round download control for list rows (episodes, catch-up programmes). */
@Composable
fun DownloadIcon(job: MediaJob?, onCancel: (() -> Unit)? = null, onDelete: (() -> Unit)? = null, onDownload: () -> Unit) {
    val extras = StreamsThemeExtras.current
    // Tapping the progress asks to cancel; tapping the tick asks to delete.
    val tap = when {
        job != null && job.active -> onCancel
        job != null && job.status == MediaStatus.DONE -> onDelete
        else -> null
    }
    Box(Modifier.size(40.dp).then(if (tap != null) Modifier.clip(CircleShape).clickable(onClick = tap) else Modifier), contentAlignment = Alignment.Center) {
        when {
            job != null && job.active -> {
                val p = job.progress
                if (p != null) CircularProgressIndicator(progress = { p }, modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp, color = extras.focusRing)
                else CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp, color = extras.focusRing)
            }
            job != null && job.status == MediaStatus.DONE -> Icon(Icons.Filled.Check, contentDescription = "Downloaded", tint = extras.focusRing, modifier = Modifier.size(20.dp))
            else -> IconButton(onClick = onDownload) {
                Icon(StreamsIcons.Download, contentDescription = "Download", tint = extras.textSecondary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

