package top.iptv18.streams.tv.ui

import top.iptv18.streams.brand.Brand
import top.iptv18.streams.brand.logoRes

import androidx.compose.ui.layout.layout
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import top.iptv18.streams.core.designsystem.StreamsIcons
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.Movie
import top.iptv18.streams.core.model.Series
import top.iptv18.streams.core.model.SyncState
import top.iptv18.streams.feature.catalog.BrowseViewModel
import top.iptv18.streams.feature.catalog.CategoryItem
import top.iptv18.streams.feature.catalog.MoviesViewModel
import top.iptv18.streams.feature.catalog.PinDialog
import top.iptv18.streams.feature.catalog.RootState
import top.iptv18.streams.feature.catalog.SeriesViewModel
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.graphViewModel

/** Sections of the left menu, top to bottom (Settings sits at the bottom). Multi-screen opens from the player only. */
enum class TvSection(val label: String, val inMenu: Boolean = true) {
    SEARCH("Search"), LIVE("TV"), MOVIES("Movies"), SERIES("Shows"), DOWNLOADS("Recordings"), MYLIST("My list"),
    MULTI("Multi-screen", inMenu = false), SETTINGS("Settings"),
}

/**
 * Focused fill used across the TV browse screens: the brand purple (Solapuri Streams' own colours), or the accent /
 * white chosen in Settings › Appearance › Color theme.
 */
internal val TvFocusFill: Color @Composable get() = if (top.iptv18.streams.feature.catalog.LocalSelectionWhite.current) Color.White else MaterialTheme.colorScheme.primary
internal val TvFocusText: Color @Composable get() = if (top.iptv18.streams.feature.catalog.LocalSelectionWhite.current) Color.Black else MaterialTheme.colorScheme.onPrimary

/**
 * TV main screen: a slim icon rail (labels appear while it has focus), then the section. TV opens on the guide.
 * The update bubble floats over every section.
 */
@Composable
fun TvHomeScreen(
    initialSection: TvSection,
    state: RootState.Ready,
    onRefresh: () -> Unit,
    onOpenMovie: (Movie) -> Unit,
    onOpenSeries: (Series) -> Unit,
    onAddPlaylist: () -> Unit,
    requestedSection: TvSection? = null,
    onSectionRequestHandled: () -> Unit = {},
) {
    var section by rememberSaveable { mutableStateOf(initialSection) }
    // Settings opens over the section that was on screen (the guide keeps its preview playing behind the panel).
    var underlay by rememberSaveable { mutableStateOf(if (initialSection == TvSection.SETTINGS) TvSection.LIVE else initialSection) }
    LaunchedEffect(section) { if (section != TvSection.SETTINGS) underlay = section }
    val settingsOpen = section == TvSection.SETTINGS
    val shown = if (settingsOpen) underlay else section
    LaunchedEffect(requestedSection) {
        if (requestedSection != null) {
            section = requestedSection
            onSectionRequestHandled()
        }
    }
    val movies = graphViewModel { MoviesViewModel(it) }
    val series = graphViewModel { SeriesViewModel(it) }
    // "Downloading…", "Recording…" and errors from the long-press menus, as a short message.
    val media = graphViewModel(key = "media") { top.iptv18.streams.feature.catalog.MediaViewModel(it) }
    val mediaMessage by media.message.collectAsStateWithLifecycle()
    val toastContext = LocalContext.current
    LaunchedEffect(mediaMessage) {
        mediaMessage?.let {
            android.widget.Toast.makeText(toastContext, it, android.widget.Toast.LENGTH_SHORT).show()
            media.clearMessage()
        }
    }

    val guide = shown == TvSection.LIVE && !state.needsFirstSync
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    // Back on the main menu: "Press back again to close the app"; a second Back within 2.5 s closes it.
    var exitArmed by remember { mutableStateOf(false) }
    LaunchedEffect(exitArmed) {
        if (exitArmed) {
            delay(2_500)
            exitArmed = false
        }
    }
    // Settings › General › Confirm exit by second press of Back (off: Back on the menu closes at once).
    val graph = top.iptv18.streams.feature.catalog.LocalAppGraph.current
    val backAtMenu: () -> Unit = {
        if (exitArmed || !graph.options.options.value.confirmExit) context.findActivity()?.finish() else exitArmed = true
    }

    // Outside the guide: Back from a section goes to the menu; Back on the menu asks to close the app.
    // (Screens with their own Back step, like an open Movies group, handle Back first.)
    val railFocus = remember { FocusRequester() }
    var railHasFocus by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = !guide && !settingsOpen) {
        if (railHasFocus) backAtMenu() else runCatching { railFocus.requestFocus() }
    }
    // Choosing a section in the menu moves the focus into it (not left in the menu).
    val selectSection: (TvSection) -> Unit = { s ->
        section = s
        exitArmed = false
    }
    val sectionChanges = remember { intArrayOf(0) }
    LaunchedEffect(section) {
        if (sectionChanges[0]++ == 0 || guide || settingsOpen) return@LaunchedEffect
        delay(150)
        runCatching { railFocus.requestFocus() }
        delay(40)
        focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Right)
    }

    Box(Modifier.fillMaxSize()) {
        if (guide) {
            // TV and My list: the guide fills the screen; groups and menu slide in over it with Back.
            Box(Modifier.fillMaxSize().enterAnimation(shown, fromX = 0.dp, durationMs = 220)) {
                TvGuideScreen(shown, state.playlist.name, onSelectSection = selectSection, onBackAtMenu = backAtMenu, active = !settingsOpen)
            }
        } else {
            val railWidth = remember { RailWidth() }
            Row(Modifier.fillMaxSize()) {
                TvRail(selected = section, sync = state.sync, focus = railFocus, onHasFocus = { railHasFocus = it }, onSelect = selectSection, width = railWidth)
                // Each section fades and slides in a little when chosen. It moves aside while the menu opens (drawn
                // shifted, not re-laid out, so posters and lists are not measured again on every animation frame).
                Box(Modifier.weight(1f).fillMaxHeight().besideRail(railWidth).enterAnimation(shown)) {
                    if (state.needsFirstSync) {
                        TvEmpty(
                            if (state.sync is SyncState.Failed) "The playlist could not be imported" else "Importing your playlist…",
                            Texts.sync(state.sync).ifEmpty { null },
                        )
                    } else {
                        when (shown) {
                            TvSection.LIVE, TvSection.SETTINGS -> Unit
                            TvSection.MYLIST -> TvMyListScreen(onOpenMovie, onOpenSeries)
                            TvSection.MOVIES -> TvMovieBrowse(movies, onOpenMovie)
                            TvSection.SERIES -> TvSeriesBrowse(series, onOpenSeries)
                            TvSection.DOWNLOADS -> Box(Modifier.padding(20.dp)) { TvDownloadsScreen() }
                            TvSection.MULTI -> Box(Modifier.padding(20.dp)) { TvMultiScreen() }
                            TvSection.SEARCH -> Box(Modifier.padding(20.dp)) { TvSearchScreen(onOpenMovie, onOpenSeries) }
                        }
                    }
                }
            }
        }
        if (settingsOpen) {
            TvSettingsPanel(onAddPlaylist, onClose = { section = underlay })
        }
        // Outside the guide, closing Settings returns to the menu (the guide restores its own focus).
        val settingsWasOpen = remember { booleanArrayOf(false) }
        LaunchedEffect(settingsOpen) {
            if (!settingsOpen && settingsWasOpen[0] && !guide) {
                delay(80)
                runCatching { railFocus.requestFocus() }
            }
            settingsWasOpen[0] = settingsOpen
        }
        TvUpdateBubble(Modifier.align(Alignment.BottomEnd).padding(end = 28.dp, bottom = 20.dp))
        AnimatedVisibility(exitArmed, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp), enter = fadeIn(), exit = fadeOut()) {
            Text(
                "Press back again to close the app",
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

private fun android.content.Context.findActivity(): android.app.Activity? {
    var c: android.content.Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return null
}

/** Icon rail with labels; outside the guide it shows only icons until it has focus. */
@Composable
internal fun TvRail(
    selected: TvSection,
    sync: SyncState? = null,
    expandedAlways: Boolean = false,
    focus: FocusRequester? = null,
    onRight: (() -> Unit)? = null,
    onHasFocus: (Boolean) -> Unit = {},
    width: RailWidth? = null,
    onSelect: (TvSection) -> Unit,
) {
    val extras = StreamsThemeExtras.current
    var hasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(hasFocus) { onHasFocus(hasFocus) }
    val focused = expandedAlways || hasFocus
    val animated = animateDpAsState(if (focused) TV_RAIL_EXPANDED else TV_RAIL_COLLAPSED, tween(200, easing = top.iptv18.streams.core.designsystem.StreamsMotion.Standard), label = "rail")
    width?.state = animated
    Column(
        Modifier
            // Takes the collapsed width in the layout and draws its opened part over the space to its right, which
            // the content beside it gives up by moving (see besideRail): only the rail is laid out while it opens.
            .zIndex(1f)
            .layout { measurable, constraints ->
                val drawn = animated.value.roundToPx()
                val placeable = measurable.measure(constraints.copy(minWidth = drawn, maxWidth = drawn))
                layout(TV_RAIL_COLLAPSED.roundToPx().coerceAtMost(drawn), placeable.height) { placeable.place(0, 0) }
            }
            .fillMaxHeight()
            .background(extras.surfaces.container)
            .onFocusChanged { hasFocus = it.hasFocus }
            .onKeyEvent { e ->
                // Right from the menu goes to the groups (in the guide).
                if (onRight != null && e.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT && e.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) {
                    onRight()
                    true
                } else {
                    false
                }
            }
            .padding(horizontal = 12.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.height(44.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(Brand.logoRes), contentDescription = Brand.DISPLAY_NAME, modifier = Modifier.size(36.dp).clip(CircleShape))
            if (focused) {
                Spacer(Modifier.width(10.dp))
                Text(Brand.DISPLAY_NAME, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Clip)
            }
        }
        Spacer(Modifier.height(18.dp))
        TvSection.entries.filter { it.inMenu && it != TvSection.SETTINGS }.forEach { item ->
            TvRailItem(item, item == selected, focused, if (item == selected) focus else null) { onSelect(item) }
        }
        Spacer(Modifier.weight(1f))
        if (focused && sync is SyncState.Running) {
            Text(Texts.sync(sync), style = MaterialTheme.typography.labelSmall, color = extras.textMuted, maxLines = 2, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
        }
        TvRailItem(TvSection.SETTINGS, selected == TvSection.SETTINGS, focused) { onSelect(TvSection.SETTINGS) }
    }
}

@Composable
private fun TvRailItem(item: TvSection, selected: Boolean, expanded: Boolean, focus: FocusRequester? = null, onClick: () -> Unit) {
    val extras = StreamsThemeExtras.current
    val icon: ImageVector = when (item) {
        TvSection.SEARCH -> top.iptv18.streams.core.designsystem.StreamsLineIcons.Search
        TvSection.LIVE -> top.iptv18.streams.core.designsystem.StreamsLineIcons.Tv
        TvSection.MOVIES -> top.iptv18.streams.core.designsystem.StreamsLineIcons.Film
        TvSection.SERIES -> top.iptv18.streams.core.designsystem.StreamsLineIcons.Library
        TvSection.DOWNLOADS -> top.iptv18.streams.core.designsystem.StreamsLineIcons.Download
        TvSection.MYLIST -> top.iptv18.streams.core.designsystem.StreamsLineIcons.Heart
        TvSection.MULTI -> top.iptv18.streams.core.designsystem.StreamsLineIcons.Grid
        TvSection.SETTINGS -> top.iptv18.streams.core.designsystem.StreamsLineIcons.Settings
    }
    // Selected section: 14 % tint with accent text; focused: primary fill, focus outline, slight scale.
    TvRowSurface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(44.dp).then(if (focus != null) Modifier.focusRequester(focus) else Modifier),
        colors = tvRowColors(selected = selected, content = if (selected) extras.accentText else extras.textSecondary),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = item.label, modifier = Modifier.size(22.dp))
            if (expanded) {
                Spacer(Modifier.width(14.dp))
                Text(item.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Clip)
            }
        }
    }
}

/**
 * Groups list shared by TV, Movies and Shows: compact rows, a thin accent bar on the group in use, and a light fill
 * on the focused one. [focus] goes to the group in use.
 */
@Composable
internal fun TvGroupList(
    categories: List<CategoryItem>,
    selected: String,
    focus: FocusRequester,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    header: String? = null,
    onFocusGroup: (String) -> Unit = {},
    onLeft: (() -> Unit)? = null,
) {
    val extras = StreamsThemeExtras.current
    // Opens scrolled to the group in use, so it is on screen and takes the highlight.
    val selectedIndex = categories.indexOfFirst { it.id == selected }.coerceAtLeast(0) + if (header != null) 1 else 0
    val listState = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 4).coerceAtLeast(0))
    LazyColumn(modifier.width(224.dp).fillMaxHeight(), state = listState, contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 18.dp, bottom = 18.dp)) {
        header?.let {
            item(key = "header") {
                Text(it, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp, bottom = 10.dp))
            }
        }
        items(categories, key = { it.id }) { c ->
            val inUse = c.id == selected
            TvRowSurface(
                onClick = { onOpen(c.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .then(if (inUse) Modifier.focusRequester(focus) else Modifier)
                    .onFocusChanged { if (it.isFocused) onFocusGroup(c.id) }
                    .onKeyEvent { e ->
                        // Right moves into the content, like OK.
                        val down = e.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN
                        when {
                            down && e.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { onOpen(c.id); true }
                            // Left from the groups opens the main menu (in the guide).
                            down && onLeft != null && e.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { onLeft(); true }
                            else -> false
                        }
                    },
                colors = tvRowColors(selected = inUse, content = if (inUse) extras.accentText else extras.textSecondary),
            ) {
                Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (c.locked) "🔒 " else "") + c.name,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Shown in place of a locked category's content. */
@Composable
fun TvLocked(onUnlock: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("🔒 This group is locked", style = MaterialTheme.typography.titleMedium)
        Text("Enter the parental PIN to view it.", color = StreamsThemeExtras.current.textSecondary)
        androidx.tv.material3.Button(onClick = onUnlock, colors = tvButtonColors()) { Text("Enter PIN") }
    }
}

/** The main menu's animated width, for what sits beside it ([besideRail]). */
internal class RailWidth {
    var state: androidx.compose.runtime.State<androidx.compose.ui.unit.Dp>? = null
}

/** Moves this content right by as much as the menu beside it has opened (drawing only, no new layout). */
internal fun Modifier.besideRail(rail: RailWidth): Modifier = graphicsLayer {
    translationX = ((rail.state?.value ?: TV_RAIL_COLLAPSED) - TV_RAIL_COLLAPSED).toPx()
}

/** Main menu widths: icons only, and with labels (also used by the guide to slide beside it). */
internal val TV_RAIL_COLLAPSED = 72.dp
internal val TV_RAIL_EXPANDED = 212.dp
