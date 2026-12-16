package top.iptv18.streams.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.tv.material3.LocalContentColor
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import top.iptv18.streams.core.data.media.MediaJob
import top.iptv18.streams.core.data.media.MediaKind
import top.iptv18.streams.core.data.media.MediaStatus
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.player.Playback
import top.iptv18.streams.feature.catalog.MediaViewModel
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.graphViewModel

/**
 * The TV counterpart to the phone's Downloads page.  Files remain in the same MediaStore folders:
 * Download/Solapuri/Recordings, Movie, Series and Catch-Up.
 */
@Composable
fun TvDownloadsScreen() {
    val vm = graphViewModel(key = "media") { MediaViewModel(it) }
    val jobs by vm.jobs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val extras = StreamsThemeExtras.current
    var folder by remember { mutableStateOf<TvMediaFolder?>(null) }
    val visible = jobs.filter { it.status != MediaStatus.CANCELLED }

    // End margin: the focused row (which grows a little) stays clear of the screen edge.
    Column(Modifier.fillMaxSize().background(extras.surfaces.background).padding(end = 48.dp)) {
        Text(
            folder?.label ?: "Downloads",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
        )
        Text(
            folder?.let { "Download/Solapuri/${it.diskName}" } ?: "Recordings and saved videos on this device",
            style = MaterialTheme.typography.bodySmall,
            color = extras.textSecondary,
            modifier = Modifier.padding(bottom = 18.dp),
        )
        if (folder == null) {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(TvMediaFolder.entries, key = { it.name }) { item ->
                    val inFolder = visible.filter { it.kind == item.kind }
                    var focused by remember { mutableStateOf(false) }
                    ListItem(
                        selected = false,
                        onClick = { folder = item },
                        modifier = Modifier.onFocusChanged { focused = it.isFocused },
                        headlineContent = { Text(item.label) },
                        supportingContent = {
                            val saved = inFolder.filter { it.status == MediaStatus.DONE }
                            val active = inFolder.filter { it.active }
                            Text(
                                when {
                                    active.isNotEmpty() && item.kind == MediaKind.RECORDING -> "Recording now · ${Texts.bytes(active.sumOf { it.bytes })}"
                                    active.isNotEmpty() -> "${active.size} downloading"
                                    saved.isNotEmpty() -> "${saved.size} saved · ${Texts.bytes(saved.sumOf { it.bytes })}"
                                    else -> item.emptyHint
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                // On the focused (brand-filled) row: the row's own text colour, so it stays readable.
                                color = if (focused) LocalContentColor.current.copy(alpha = 0.8f) else extras.textSecondary,
                            )
                        },
                        trailingContent = {
                            val rec = item.kind == MediaKind.RECORDING && inFolder.any { it.active }
                            Text(if (rec) "REC" else "Open", color = when { rec -> top.iptv18.streams.core.designsystem.StreamsPalette.live; focused -> LocalContentColor.current; else -> extras.focusRing })
                        },
                        colors = tvListColors(),
                    )
                }
            }
        } else {
            val currentFolder = folder!!
            val inFolder = visible.filter { it.kind == currentFolder.kind }
            Button(onClick = { folder = null }, colors = tvButtonColors(), modifier = Modifier.padding(bottom = 12.dp)) { Text("Back to folders") }
            if (inFolder.isEmpty()) {
                TvEmpty("Nothing saved here", currentFolder.emptyHint)
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(inFolder, key = { it.id }) { job ->
                        TvMediaJobRow(
                            job = job,
                            onPlay = { job.playRequest()?.let { Playback.start(context, it) } },
                            onStop = { vm.stopRecording(job.id) },
                            onCancel = { vm.cancel(job.id) },
                            onRetry = { vm.retry(job.id) },
                            onDelete = { vm.remove(job.id, deleteFile = true) },
                        )
                    }
                }
            }
        }
    }
}

private enum class TvMediaFolder(val label: String, val diskName: String, val kind: MediaKind, val emptyHint: String) {
    RECORDINGS("Recordings", "Recordings", MediaKind.RECORDING, "Start a live channel, open Player options, then choose Record."),
    MOVIES("Movies", "Movie", MediaKind.MOVIE, "Choose Download from a movie details page."),
    SERIES("Series", "Series", MediaKind.EPISODE, "Choose Download beside an episode."),
    CATCH_UP("Catch-Up", "Catch-Up", MediaKind.CATCHUP, "Choose Download in the player for a catch-up programme."),
}

/**
 * One saved or running item. The row itself is the only thing to focus (buttons inside a row cannot be reached with
 * the remote): OK plays a saved video; on a running download or recording, or a failed one, OK opens a small menu
 * (Cancel / Stop / Retry / Remove). Holding OK on a saved video offers Play and Delete.
 */
@Composable
private fun TvMediaJobRow(job: MediaJob, onPlay: () -> Unit, onStop: () -> Unit, onCancel: () -> Unit, onRetry: () -> Unit, onDelete: () -> Unit) {
    val extras = StreamsThemeExtras.current
    var menu by remember { mutableStateOf(false) }
    val coords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val recording = job.kind == MediaKind.RECORDING
    var focused by remember { mutableStateOf(false) }
    ListItem(
        selected = false,
        onClick = { if (job.status == MediaStatus.DONE) onPlay() else menu = true },
        onLongClick = { menu = true },
        modifier = Modifier.onGloballyPositioned { coords[0] = it }.onFocusChanged { focused = it.isFocused },
        headlineContent = { Text(job.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                listOfNotNull(job.subtitle, tvJobStatus(job)).joinToString(" · "),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = when {
                    job.status == MediaStatus.FAILED -> MaterialTheme.colorScheme.error
                    focused -> LocalContentColor.current.copy(alpha = 0.8f)
                    else -> extras.textSecondary
                },
            )
        },
        trailingContent = {
            val (label, color) = when {
                job.status == MediaStatus.DONE -> "Play" to extras.focusRing
                recording && job.active -> "OK to stop" to top.iptv18.streams.core.designsystem.StreamsPalette.live
                job.active -> "OK to cancel" to extras.textSecondary
                job.status == MediaStatus.FAILED -> "OK for options" to extras.textSecondary
                else -> "" to extras.textSecondary
            }
            Text(label, color = if (focused && color != top.iptv18.streams.core.designsystem.StreamsPalette.live) LocalContentColor.current else color, style = MaterialTheme.typography.labelMedium)
        },
        colors = tvListColors(),
    )
    if (menu) {
        val items = buildList {
            when {
                job.status == MediaStatus.DONE -> {
                    add(TvMenuItem("Play", androidx.compose.material.icons.Icons.Filled.PlayArrow, onClick = onPlay))
                    add(TvMenuItem("Delete", top.iptv18.streams.core.designsystem.StreamsIcons.Delete, danger = true, onClick = onDelete))
                }
                recording && job.active -> add(TvMenuItem("Stop recording", top.iptv18.streams.core.designsystem.StreamsIcons.Stop, danger = true, onClick = onStop))
                job.active -> add(TvMenuItem("Cancel download", androidx.compose.material.icons.Icons.Filled.Close, danger = true, onClick = onCancel))
                else -> {
                    if (job.status == MediaStatus.FAILED && !recording) add(TvMenuItem("Retry", androidx.compose.material.icons.Icons.Filled.Refresh, onClick = onRetry))
                    add(TvMenuItem("Remove", top.iptv18.streams.core.designsystem.StreamsIcons.Delete, danger = true, onClick = onDelete))
                }
            }
        }
        TvOptionsMenu(job.title, tvJobStatus(job), items, coords[0]?.takeIf { it.isAttached }?.boundsInWindow(), onDismiss = { menu = false })
    }
}
private fun tvJobStatus(job: MediaJob): String = when (job.status) {
    MediaStatus.QUEUED -> "Waiting to download…"
    MediaStatus.RUNNING -> if (job.kind == MediaKind.RECORDING) "Recording · ${Texts.bytes(job.bytes)}" else "Downloading ${job.progress?.let { "${(it * 100).toInt()}%" } ?: Texts.bytes(job.bytes)}"
    MediaStatus.DONE -> "Saved · ${Texts.bytes(job.bytes)}"
    MediaStatus.FAILED -> job.error ?: "Failed"
    MediaStatus.CANCELLED -> "Cancelled"
}
