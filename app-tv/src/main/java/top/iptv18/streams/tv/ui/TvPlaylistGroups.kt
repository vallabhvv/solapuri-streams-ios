package top.iptv18.streams.tv.ui

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.feature.catalog.PlaylistGroups

/** One row of the groups list: "All favourites", a playlist name, or a group of a playlist. */
private sealed interface GroupRow {
    val key: String
    data object Common : GroupRow { override val key = "common" }
    data class Header(val groups: PlaylistGroups, val expanded: Boolean) : GroupRow { override val key = "p${groups.playlist.id}" }
    data class Group(val playlistId: Long, val id: String, val name: String, val locked: Boolean) : GroupRow { override val key = "g$playlistId/$id" }
}

/**
 * Groups of every playlist: "All favourites" (every playlist's favourites) on top, then each playlist by name.
 * OK on a playlist name expands or collapses its groups (the playlist in use starts expanded); OK or Right on a group
 * opens it; Left goes to the menu. [focus] goes to the group in use.
 */
@Composable
internal fun TvPlaylistGroupList(
    playlists: List<PlaylistGroups>,
    activePlaylistId: Long?,
    selected: String,
    focus: FocusRequester,
    onOpen: (playlistId: Long, categoryId: String) -> Unit,
    modifier: Modifier = Modifier,
    /** Moving onto a group of the playlist in use (the guide shows it as the highlight settles). */
    onFocusGroup: (playlistId: Long, categoryId: String) -> Unit = { _, _ -> },
    onLeft: (() -> Unit)? = null,
) {
    val extras = StreamsThemeExtras.current
    val expanded = remember { mutableStateMapOf<Long, Boolean>() }
    val rows = buildList {
        add(GroupRow.Common)
        playlists.forEach { p ->
            val open = expanded[p.playlist.id] ?: (p.playlist.id == activePlaylistId)
            add(GroupRow.Header(p, open))
            if (open) p.groups.forEach { g -> add(GroupRow.Group(p.playlist.id, g.id, g.name, g.locked)) }
        }
    }
    val selectedIndex = rows.indexOfFirst {
        (selected == CategoryIds.ALL_FAVORITES && it is GroupRow.Common) ||
            (it is GroupRow.Group && it.playlistId == activePlaylistId && it.id == selected)
    }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 4).coerceAtLeast(0))
    LazyColumn(modifier.width(224.dp).fillMaxHeight(), state = listState, contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 18.dp, bottom = 18.dp)) {
        items(rows, key = { it.key }) { row ->
            val index = rows.indexOf(row)
            val focusMod = if (index == selectedIndex) Modifier.focusRequester(focus) else Modifier
            // Expanding / collapsing a playlist: its groups fade in and slide into place (and out again).
            Box(Modifier.animateItem(fadeInSpec = tween(200), placementSpec = tween(220), fadeOutSpec = tween(150))) {
            when (row) {
                is GroupRow.Common -> GroupEntry(
                    "★  All favourites", inUse = selected == CategoryIds.ALL_FAVORITES, indent = false, bold = true, modifier = focusMod,
                    onFocus = { activePlaylistId?.let { onFocusGroup(it, CategoryIds.ALL_FAVORITES) } },
                    onOpen = { activePlaylistId?.let { onOpen(it, CategoryIds.ALL_FAVORITES) } },
                    onLeft = onLeft,
                )
                is GroupRow.Header -> androidx.compose.foundation.layout.Column {
                    Spacer(Modifier.height(6.dp))
                    GroupEntry(
                        (if (row.expanded) "▾  " else "▸  ") + row.groups.playlist.name,
                        inUse = false, indent = false, bold = true, muted = row.groups.playlist.id != activePlaylistId, modifier = focusMod,
                        onFocus = {},
                        onOpen = { expanded[row.groups.playlist.id] = !row.expanded },
                        rightOpens = false,
                        onLeft = onLeft,
                    )
                }
                is GroupRow.Group -> GroupEntry(
                    (if (row.locked) "🔒 " else "") + row.name,
                    inUse = row.playlistId == activePlaylistId && row.id == selected, indent = true, modifier = focusMod,
                    onFocus = { if (row.playlistId == activePlaylistId) onFocusGroup(row.playlistId, row.id) },
                    onOpen = { onOpen(row.playlistId, row.id) },
                    onLeft = onLeft,
                )
            }
            }
        }
    }
}

@Composable
private fun GroupEntry(
    text: String,
    inUse: Boolean,
    indent: Boolean,
    modifier: Modifier,
    onFocus: () -> Unit,
    onOpen: () -> Unit,
    onLeft: (() -> Unit)?,
    bold: Boolean = false,
    muted: Boolean = false,
    rightOpens: Boolean = true,
) {
    val extras = StreamsThemeExtras.current
    TvRowSurface(
        onClick = onOpen,
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .onKeyEvent { e ->
                val down = e.nativeKeyEvent.action == KeyEvent.ACTION_DOWN
                when {
                    down && rightOpens && e.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT -> { onOpen(); true }
                    down && onLeft != null && e.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT -> { onLeft(); true }
                    else -> false
                }
            },
        // Group in use: 14 % tint with accent text; focused: primary fill, focus outline, slight scale.
        colors = tvRowColors(selected = inUse, content = when { inUse -> extras.accentText; muted -> extras.textMuted; bold -> extras.text; else -> extras.textSecondary }),
    ) {
        Row(Modifier.fillMaxSize().padding(start = if (indent) 20.dp else 12.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold || inUse) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
