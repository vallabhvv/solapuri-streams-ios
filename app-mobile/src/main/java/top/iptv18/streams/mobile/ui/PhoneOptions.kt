package top.iptv18.streams.mobile.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import android.widget.Toast
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import top.iptv18.streams.core.designsystem.StreamsIcons
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.Programme
import top.iptv18.streams.feature.catalog.LocalAppGraph
import top.iptv18.streams.feature.catalog.MediaViewModel
import top.iptv18.streams.feature.catalog.PlaylistGroups
import top.iptv18.streams.feature.catalog.graphViewModel
import java.util.Date

/** One row of a long-press options sheet. */
internal data class PhoneMenuItem(val label: String, val icon: ImageVector? = null, val keepOpen: Boolean = false, val onClick: () -> Unit)

/** Long-press options on the phone: a compact sheet from the bottom with a title and a few rows. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhoneOptionsSheet(title: String, subtitle: String?, items: List<PhoneMenuItem>, onDismiss: () -> Unit) {
    val extras = StreamsThemeExtras.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = extras.surfaces.containerMid) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp))
            subtitle?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = extras.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp)) }
            HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 4.dp), color = Color.White.copy(alpha = 0.08f))
            items.forEach { item ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (!item.keepOpen) onDismiss()
                            item.onClick()
                        }
                        .padding(horizontal = 20.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item.icon != null) Icon(item.icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = extras.textSecondary) else Spacer(Modifier.size(20.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(item.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * Long press on a movie or show (any playlist): favourites, My list, a reminder to watch later, Download.
 * [continueWatching]: the item is in "Continue watching" (Home row or that category), which adds "Remove from
 * Continue watching". [episodeId]: a Home row episode (Download saves that episode). [leading]: rows shown first.
 */
@Composable
internal fun VodOptionsSheet(
    playlistId: Long,
    id: String,
    title: String,
    kind: ContentKind,
    onDismiss: () -> Unit,
    continueWatching: Boolean = false,
    episodeId: String? = null,
    leading: List<PhoneMenuItem> = emptyList(),
) {
    val context = LocalContext.current
    val graph = LocalAppGraph.current
    val scope = rememberCoroutineScope()
    val media = graphViewModel(key = "media") { MediaViewModel(it) }
    val save = rememberSavePermissions()
    val favourites by remember(playlistId, kind) { graph.catalog.favoriteIds(playlistId, kind) }.collectAsStateWithLifecycle(emptySet())
    val list by remember(playlistId, kind) { graph.catalog.listIds(playlistId, kind) }.collectAsStateWithLifecycle(emptySet())
    var remind by remember { mutableStateOf(false) }
    val toast = { text: String -> Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
    val movie = kind == ContentKind.MOVIE
    if (!remind) {
        PhoneOptionsSheet(
            title, if (movie) "Movie" else "Show",
            leading + listOfNotNull(
                PhoneMenuItem(if (id in favourites) "Remove from favourites" else "Add to favourites", if (id in favourites) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder) {
                    scope.launch { graph.catalog.toggleFavorite(playlistId, kind, id) }
                    toast(if (id in favourites) "Removed from favourites" else "Added to favourites")
                },
                PhoneMenuItem(if (id in list) "Remove from My list" else "Add to My list", Icons.AutoMirrored.Filled.List) {
                    scope.launch { graph.catalog.toggleList(playlistId, kind, id) }
                    toast(if (id in list) "Removed from My list" else "Added to My list")
                },
                PhoneMenuItem("Set reminder", Icons.Filled.Notifications, keepOpen = true) { remind = true },
                if (episodeId != null) {
                    PhoneMenuItem("Download episode", StreamsIcons.Download) {
                        save { media.downloadEpisode(playlistId, episodeId) }
                        toast("Downloading to Download/Solapuri/Series")
                    }
                } else {
                    PhoneMenuItem(if (movie) "Download" else "Download all episodes", StreamsIcons.Download) {
                        save { if (movie) media.downloadMovie(playlistId, id) else media.downloadSeries(playlistId, id) }
                        toast(if (movie) "Downloading to Download/Solapuri/Movie" else "Downloading the episodes to Download/Solapuri/Series")
                    }
                },
                if (continueWatching) {
                    PhoneMenuItem("Remove from Continue watching", StreamsIcons.Delete) {
                        graph.appScope.launch { graph.catalog.removeFromContinue(playlistId, kind, id) }
                        toast("Removed from Continue watching")
                    }
                } else {
                    null
                },
            ),
            onDismiss,
        )
    } else {
        PhoneOptionsSheet(
            "Remind me to watch", title,
            listOf(15, 30, 60, 120, 180, 360).map { minutes ->
                val label = if (minutes < 60) "In $minutes minutes" else "In ${minutes / 60} hour" + if (minutes >= 120) "s" else ""
                PhoneMenuItem(label, Icons.Filled.Notifications) {
                    val at = System.currentTimeMillis() + minutes * 60_000L
                    scope.launch { graph.reminders.set(playlistId, "${kind.name}:$id", if (movie) "Movies" else "Shows", title, at, 0) }
                    toast("Reminder set for ${android.text.format.DateFormat.getTimeFormat(context).format(Date(at))}")
                }
            },
            onDismiss,
        )
    }
}

/** Long press on a channel: Watch, Record until the programme ends, a reminder for the next programme, My list. */
@Composable
internal fun ChannelOptionsSheet(channel: Channel, onWatch: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val graph = LocalAppGraph.current
    val scope = rememberCoroutineScope()
    val media = graphViewModel(key = "media") { MediaViewModel(it) }
    val save = rememberSavePermissions()
    val timeFormat = remember { android.text.format.DateFormat.getTimeFormat(context) }
    val favourites by remember(channel.playlistId) { graph.catalog.favoriteIds(channel.playlistId, ContentKind.LIVE) }.collectAsStateWithLifecycle(emptySet())
    var programmes by remember { mutableStateOf<List<Programme>>(emptyList()) }
    var remindFor by remember { mutableStateOf<Programme?>(null) }
    LaunchedEffect(channel.id) {
        val key = channel.epgChannelId ?: return@LaunchedEffect
        val now = System.currentTimeMillis()
        programmes = runCatching { graph.epg.schedule(channel.playlistId, key, now - 60_000L, now + 12 * 3_600_000L) }.getOrDefault(emptyList())
    }
    val now = System.currentTimeMillis()
    val current = programmes.firstOrNull { it.startMs <= now && it.stopMs > now }
    val next = programmes.filter { it.startMs > now }.minByOrNull { it.startMs }
    val r = remindFor
    if (r != null) {
        PhoneOptionsSheet(
            "Remind me", "${r.title} · ${timeFormat.format(Date(r.startMs))}",
            listOf(0, 1, 2, 5, 10, 15, 30, 60).filter { it == 0 || r.startMs - it * 60_000L > now }.map { m ->
                PhoneMenuItem(if (m == 0) "When it starts" else "$m min before", Icons.Filled.Notifications) {
                    scope.launch { graph.reminders.set(channel.playlistId, channel.id, channel.name, r.title, r.startMs, m) }
                    Toast.makeText(context, "Reminder set for ${timeFormat.format(Date(r.startMs - m * 60_000L))}", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss,
        )
        return
    }
    val stopAt = current?.stopMs ?: (now + 60 * 60_000L)
    PhoneOptionsSheet(
        channel.name,
        current?.let { "${it.title} · ${timeFormat.format(Date(it.startMs))}–${timeFormat.format(Date(it.stopMs))}" },
        buildList {
            add(PhoneMenuItem("Watch", Icons.Filled.PlayArrow, onClick = onWatch))
            add(PhoneMenuItem("Record until ${timeFormat.format(Date(stopAt))}", StreamsIcons.Download) {
                save { media.recordLive(channel.playlistId, channel.id, stopAt, current?.title) }
                Toast.makeText(context, "Recording to Download/Solapuri/Recordings", Toast.LENGTH_SHORT).show()
            })
            if (next != null) add(PhoneMenuItem("Set reminder · ${timeFormat.format(Date(next.startMs))} ${next.title}", Icons.Filled.Notifications, keepOpen = true) { remindFor = next })
            add(PhoneMenuItem(if (channel.id in favourites) "Remove from My list" else "Add to My list", if (channel.id in favourites) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder) {
                scope.launch { graph.catalog.toggleFavorite(channel.playlistId, ContentKind.LIVE, channel.id) }
            })
        },
        onDismiss,
    )
}

/**
 * Phone category list with every playlist: "All favourites" on top, then each playlist by name; tapping a name
 * expands or collapses its groups (the playlist in use starts expanded).
 */
@Composable
internal fun PlaylistCategoryColumn(
    groups: List<PlaylistGroups>,
    activePlaylistId: Long?,
    selected: String,
    onSelect: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
    /** Landscape phones: short rows, smaller text, names aligned to the left. */
    compact: Boolean = false,
    /** Kept by the caller, so the list returns to the same place after a group was opened. */
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    val extras = StreamsThemeExtras.current
    val expanded = remember { mutableStateMapOf<Long, Boolean>() }
    val rows = buildList<Triple<String, Long?, Any>> {
        add(Triple("common", activePlaylistId, "★  All favourites"))
        groups.forEach { g ->
            val open = expanded[g.playlist.id] ?: (g.playlist.id == activePlaylistId)
            add(Triple("p${g.playlist.id}", g.playlist.id, g to open))
            if (open) g.groups.forEach { c -> add(Triple("g${g.playlist.id}/${c.id}", g.playlist.id, c)) }
        }
    }
    LazyColumn(modifier.background(extras.surfaces.background), state = listState, contentPadding = PaddingValues(vertical = 8.dp)) {
        items(rows, key = { it.first }) { (key, pid, value) ->
            val rowModifier = Modifier.animateItem(fadeInSpec = tween(200), placementSpec = tween(220), fadeOutSpec = tween(150))
            when (value) {
                is String -> TreeRow(
                    "All favourites", selected = selected == CategoryIds.ALL_FAVORITES, modifier = rowModifier, compact = compact,
                    leading = { Icon(top.iptv18.streams.core.designsystem.StreamsLineIcons.Star, contentDescription = null, modifier = Modifier.size(if (compact) 16.dp else 20.dp)) },
                ) { pid?.let { onSelect(it, CategoryIds.ALL_FAVORITES) } }
                is Pair<*, *> -> {
                    val g = value.first as PlaylistGroups
                    val open = value.second as Boolean
                    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 0f else -90f, top.iptv18.streams.core.designsystem.controlTween(), label = "chevron")
                    TreeRow(
                        g.playlist.name, selected = false, bold = true, muted = g.playlist.id != activePlaylistId, modifier = rowModifier, compact = compact,
                        leading = {
                            Icon(
                                top.iptv18.streams.core.designsystem.StreamsLineIcons.ChevronDown, contentDescription = if (open) "Collapse" else "Expand",
                                modifier = Modifier.size(if (compact) 16.dp else 20.dp).graphicsLayer { rotationZ = turn },
                            )
                        },
                    ) { expanded[g.playlist.id] = !open }
                }
                is top.iptv18.streams.feature.catalog.CategoryItem -> TreeRow(
                    (if (value.locked) "🔒 " else "") + value.name,
                    selected = pid == activePlaylistId && value.id == selected,
                    indent = true,
                    modifier = rowModifier,
                    compact = compact,
                ) { pid?.let { onSelect(it, value.id) } }
            }
        }
    }
}

/**
 * One row of the groups tree: 52 high; playlists bold with a turning chevron; groups indented to the playlist name.
 * Selected: 14 % primary tint (inset 8, radius 10) with accent text; the change fades.
 */
@Composable
private fun TreeRow(
    text: String,
    selected: Boolean,
    modifier: Modifier,
    bold: Boolean = false,
    muted: Boolean = false,
    indent: Boolean = false,
    compact: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val extras = StreamsThemeExtras.current
    val bg by androidx.compose.animation.animateColorAsState(if (selected) extras.selected else Color.Transparent, top.iptv18.streams.core.designsystem.controlTween(), label = "treeBg")
    val fg by androidx.compose.animation.animateColorAsState(
        when { selected -> extras.accentText; muted -> extras.textSecondary; else -> extras.text }, top.iptv18.streams.core.designsystem.controlTween(), label = "treeFg",
    )
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 6.dp else 8.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(if (compact) top.iptv18.streams.core.designsystem.StreamsDimens.RadiusPoster else top.iptv18.streams.core.designsystem.StreamsDimens.RadiusControl))
            .background(bg)
            .clickable(onClick = onClick)
            .heightIn(min = if (compact) 36.dp else top.iptv18.streams.core.designsystem.StreamsDimens.RowHeight)
            .padding(start = if (compact) 6.dp else 8.dp, end = if (compact) 8.dp else 12.dp, top = if (compact) 4.dp else 6.dp, bottom = if (compact) 4.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Every row keeps a 24 dp leading slot, so playlist names and their groups line up.
        Box(Modifier.width(if (compact) 16.dp else 24.dp), contentAlignment = Alignment.Center) {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides (if (selected) extras.accentText else extras.textSecondary)) {
                leading?.invoke()
            }
        }
        Spacer(Modifier.width(if (compact) 8.dp else if (indent) 18.dp else 14.dp))
        Text(
            text,
            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected || bold) FontWeight.SemiBold else FontWeight.Normal,
            color = fg,
            maxLines = if (compact) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}