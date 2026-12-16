package top.iptv18.streams.tv.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import top.iptv18.streams.core.data.media.MediaJob
import top.iptv18.streams.core.data.media.MediaStatus
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.feature.catalog.Texts

/**
 * Requests only the permissions that storage/notifications need on the device version in use.
 * Android TV devices on Android 10+ save through MediaStore without a storage permission.
 */
@Composable
fun rememberTvSavePermissions(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val storageDenied = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && result[Manifest.permission.WRITE_EXTERNAL_STORAGE] == false
        if (storageDenied) {
            Toast.makeText(context, "Saving needs storage permission.", Toast.LENGTH_LONG).show()
        } else {
            pending?.invoke()
        }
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

/** A focusable TV-safe download control shared by detail and episode screens. */
@Composable
fun TvDownloadButton(job: MediaJob?, onDownload: () -> Unit, modifier: Modifier = Modifier) {
    val extras = StreamsThemeExtras.current
    when {
        job == null || job.status == MediaStatus.FAILED || job.status == MediaStatus.CANCELLED -> Button(
            onClick = onDownload,
            colors = tvButtonColors(),
            border = tvButtonBorder(androidx.compose.foundation.shape.CircleShape),
            scale = tvButtonScale(),
            modifier = modifier.widthIn(min = 132.dp),
        ) { Text(if (job?.status == MediaStatus.FAILED) "Download again" else "Download") }

        job.active -> Column(
            modifier.widthIn(min = 172.dp, max = 260.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                if (job.status == MediaStatus.QUEUED) "Waiting to download…" else "Downloading ${job.progress?.let { "${(it * 100).toInt()}%" } ?: Texts.bytes(job.bytes)}",
                style = MaterialTheme.typography.labelMedium,
                color = extras.textSecondary,
            )
            job.progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth(), color = extras.focusRing) }
                ?: LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = extras.focusRing)
        }

        else -> Text("Saved", style = MaterialTheme.typography.labelMedium, color = extras.focusRing, modifier = modifier)
    }
}
