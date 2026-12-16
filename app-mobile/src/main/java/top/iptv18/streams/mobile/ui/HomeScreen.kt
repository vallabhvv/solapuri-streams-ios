package top.iptv18.streams.mobile.ui

import android.content.res.Configuration
import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import top.iptv18.streams.brand.Brand
import top.iptv18.streams.core.designsystem.AuroraBackground
import top.iptv18.streams.core.designsystem.LiveBadge
import top.iptv18.streams.core.designsystem.ProgressLine
import top.iptv18.streams.core.designsystem.StreamsDimens
import top.iptv18.streams.core.designsystem.StreamsLineIcons
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.designsystem.controlTween
import top.iptv18.streams.core.designsystem.pressScale
import top.iptv18.streams.core.designsystem.staggeredEnter
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.ContinueItem
import top.iptv18.streams.core.model.SyncState
import top.iptv18.streams.core.player.Playback
import top.iptv18.streams.feature.catalog.DashboardViewModel
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.graphViewModel
import java.util.Calendar
import java.util.Date

/** Where a dashboard tile leads. */
enum class HomeDestination { LIVE, MOVIES, SERIES, GUIDE, CATCH_UP, MULTI, SEARCH, SETTINGS, ADD_PLAYLIST, DOWNLOADS, MYLIST }

/**
 * Phone/tablet home: brand header (tap the playlist name to switch playlists), greeting with the time and date,
 * Live TV / Movies / Series tiles, quick-access shortcuts and "Continue watching". Portrait adds the bottom bar
 * (the same destinations as the tabs); landscape puts the tiles and the shortcuts on one row each.
 */
@Composable
fun HomeScreen(onOpen: (HomeDestination) -> Unit, onOpenDetails: (ContinueItem) -> Unit = {}) {
    val vm = graphViewModel(key = "home") { DashboardViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showPlaylists by remember { mutableStateOf(false) }
    // Long press on a "Continue watching" poster: the same options as in Movies / Series, plus Resume and Remove.
    var continueMenu by remember { mutableStateOf<ContinueItem?>(null) }
    val config = LocalConfiguration.current
    val wide = config.screenWidthDp >= 600 || config.orientation == Configuration.ORIENTATION_LANDSCAPE
    val extras = StreamsThemeExtras.current

    AuroraBackground(Modifier.fillMaxSize(), art = DashboardArt.backgroundPhone) {
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .then(if (wide) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier)
                    .padding(horizontal = if (wide) StreamsDimens.Space24 else StreamsDimens.ScreenMargin, vertical = StreamsDimens.Space12),
                verticalArrangement = Arrangement.spacedBy(StreamsDimens.Space16),
            ) {
                HomeHeader(
                    playlistName = state.playlist?.name,
                    expiresAt = state.playlist?.expiresAt,
                    wide = wide,
                    onPlaylists = { showPlaylists = true },
                    onSettings = { onOpen(HomeDestination.SETTINGS) },
                    onSearch = { onOpen(HomeDestination.SEARCH) },
                    modifier = Modifier.staggeredEnter(0),
                )
                if (state.sync is SyncState.Running) {
                    Column(Modifier.staggeredEnter(1)) {
                        Text(Texts.sync(state.sync), style = MaterialTheme.typography.bodySmall, color = extras.textSecondary)
                        LinearProgressIndicator(
                            Modifier.fillMaxWidth().padding(top = 6.dp).height(StreamsDimens.ProgressHeight).clip(CircleShape),
                            color = extras.primary,
                            trackColor = extras.surfaces.containerHigh,
                        )
                    }
                }

                val counts = state.counts
                val liveTile: @Composable (Modifier) -> Unit = { m ->
                    ContentTile(
                        title = "Live TV",
                        subtitle = counts?.let { Texts.plural(it.channels, "channel") },
                        icon = StreamsLineIcons.Tv,
                        live = true,
                        large = true,
                        onClick = { onOpen(HomeDestination.LIVE) },
                        modifier = m.staggeredEnter(2),
                    )
                }
                if (!wide) liveTile(Modifier.fillMaxWidth().height(160.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(StreamsDimens.CardGap), modifier = if (wide) Modifier.height(150.dp) else Modifier) {
                    if (wide) liveTile(Modifier.weight(1.4f).fillMaxHeight())
                    ContentTile(
                        title = "Movies",
                        subtitle = counts?.let { Texts.plural(it.movies, "movie") },
                        icon = StreamsLineIcons.Film,
                        onClick = { onOpen(HomeDestination.MOVIES) },
                        modifier = Modifier.weight(1f).then(if (wide) Modifier.fillMaxHeight() else Modifier.height(112.dp)).staggeredEnter(3),
                    )
                    ContentTile(
                        title = "Series",
                        subtitle = counts?.let { "${Texts.count(it.series)} series" },
                        icon = StreamsLineIcons.Library,
                        onClick = { onOpen(HomeDestination.SERIES) },
                        modifier = Modifier.weight(1f).then(if (wide) Modifier.fillMaxHeight() else Modifier.height(112.dp)).staggeredEnter(4),
                    )
                }

                if (!wide) SectionTitle("Quick access", Modifier.staggeredEnter(5))
                val quick = listOf(
                    QuickAction("TV Guide", StreamsLineIcons.Calendar, HomeDestination.GUIDE),
                    QuickAction("Catch-up", StreamsLineIcons.History, HomeDestination.CATCH_UP),
                    QuickAction("Multi-screen", StreamsLineIcons.Grid, HomeDestination.MULTI),
                    // Search is also in the header, so this tile opens Downloads (downloads and recordings).
                    QuickAction("Downloads", StreamsLineIcons.Download, HomeDestination.DOWNLOADS),
                    QuickAction("My list", StreamsLineIcons.Heart, HomeDestination.MYLIST),
                    QuickAction("Playlists", StreamsLineIcons.Playlist, null),
                    QuickAction("Settings", StreamsLineIcons.Settings, HomeDestination.SETTINGS),
                )
                if (wide) {
                    // Landscape: one row of seven tiles.
                    Row(horizontalArrangement = Arrangement.spacedBy(StreamsDimens.CardGap)) {
                        quick.forEachIndexed { i, a ->
                            QuickTileWide(a.label, a.icon, { if (a.destination == null) showPlaylists = true else onOpen(a.destination) }, Modifier.weight(1f).staggeredEnter(5 + i))
                        }
                    }
                } else {
                    quick.chunked(4).forEachIndexed { row, actions ->
                        Row(Modifier.fillMaxWidth()) {
                            actions.forEachIndexed { col, a ->
                                QuickTile(
                                    label = a.label,
                                    icon = a.icon,
                                    onClick = { if (a.destination == null) showPlaylists = true else onOpen(a.destination) },
                                    modifier = Modifier.weight(1f).staggeredEnter(6 + row * 4 + col),
                                )
                            }
                            repeat(4 - actions.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }

                if (state.continueWatching.isNotEmpty()) {
                    SectionTitle("Continue watching", Modifier.staggeredEnter(12))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(StreamsDimens.CardGap),
                        contentPadding = PaddingValues(end = 8.dp),
                        modifier = Modifier.staggeredEnter(13),
                    ) {
                        items(state.continueWatching, key = { "${it.kind}:${it.itemId}" }) { item ->
                            ContinueCard(item, onLongClick = { continueMenu = item }) { Playback.start(context, vm.requestFor(item)) }
                        }
                    }
                }
                Spacer(Modifier.height(if (wide) 72.dp else 16.dp)) // room for the update bubble
            }
            // Portrait: the bottom bar leads to the same places as the tabs (no tab is selected on Home).
            if (!wide) {
                val dest = listOf(HomeDestination.LIVE, HomeDestination.MOVIES, HomeDestination.SERIES, HomeDestination.SEARCH, HomeDestination.SETTINGS)
                StreamsNavigationBar(
                    items = Tab.entries.map { NavItem(it.label, it.icon) },
                    selected = -1,
                    onSelect = { onOpen(dest[it]) },
                )
            }
        }
        UpdateBubble(
            Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(end = 16.dp, bottom = if (wide) 16.dp else StreamsDimens.BottomNavHeight + 16.dp),
        )
    }

    if (showPlaylists) {
        PlaylistSheet(
            names = state.playlists.map { it.id to it.name },
            activeId = state.playlist?.id,
            onPick = { id ->
                vm.switchTo(id)
                showPlaylists = false
            },
            onAdd = {
                showPlaylists = false
                onOpen(HomeDestination.ADD_PLAYLIST)
            },
            onDismiss = { showPlaylists = false },
        )
    }
    continueMenu?.let { item ->
        val episode = item.kind == ContentKind.EPISODE
        // Episodes: favourites, My list and Remove act on the show.
        val showId = if (episode) item.parentId else null
        VodOptionsSheet(
            playlistId = item.playlistId,
            id = showId ?: item.itemId,
            title = item.title,
            kind = if (episode && showId != null) ContentKind.SERIES else ContentKind.MOVIE,
            onDismiss = { continueMenu = null },
            continueWatching = true,
            episodeId = if (episode) item.itemId else null,
            leading = listOfNotNull(
                PhoneMenuItem("Resume", StreamsLineIcons.Play) { Playback.start(context, vm.requestFor(item)) },
                if (!episode || showId != null) PhoneMenuItem(if (episode) "Show details" else "Movie details", StreamsLineIcons.Info) { onOpenDetails(item) } else null,
            ),
        )
    }
}

private data class QuickAction(val label: String, val icon: ImageVector, val destination: HomeDestination?)

@Composable
private fun HomeHeader(
    playlistName: String?,
    expiresAt: Long?,
    wide: Boolean,
    onPlaylists: () -> Unit,
    onSettings: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = StreamsThemeExtras.current
    val now = rememberNow()
    val context = LocalContext.current
    val timeFormat = remember { DateFormat.getTimeFormat(context) }
    val timeLine = timeFormat.format(Date(now)) + "  ·  " + DateFormat.format("EEE, d MMM", now)
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(Brand.logoRes), contentDescription = null, modifier = Modifier.size(if (wide) 44.dp else 48.dp).clip(CircleShape))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                // Landscape: the greeting takes the brand line's place (as in the design); the brand stays as the logo.
                Text(if (wide) greeting(now) else Brand.DISPLAY_NAME, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // The playlist in use: tap to switch playlists (same sheet as the Playlists shortcut).
                Row(
                    Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onPlaylists).padding(end = 4.dp, top = 1.dp, bottom = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(playlistName ?: "Playlists", style = MaterialTheme.typography.bodyMedium, color = extras.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(StreamsLineIcons.ChevronDown, contentDescription = "Playlists", tint = extras.textSecondary, modifier = Modifier.padding(start = 4.dp).size(16.dp))
                }
            }
            HeaderButton(StreamsLineIcons.Search, "Search", onSearch)
            HeaderButton(StreamsLineIcons.Settings, "Settings", onSettings)
        }
        if (!wide) {
            Spacer(Modifier.height(StreamsDimens.Space24))
            Text(greeting(now), style = MaterialTheme.typography.displaySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = if (wide) 6.dp else 4.dp)) {
            Text(timeLine, style = MaterialTheme.typography.bodyLarge, color = extras.textSecondary, maxLines = 1)
            if (expiresAt != null) {
                Spacer(Modifier.width(10.dp))
                Text(
                    "Active until ${Texts.date(expiresAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = extras.accentText,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(extras.selected)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun HeaderButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = description, tint = StreamsThemeExtras.current.text, modifier = Modifier.size(StreamsDimens.IconBar))
    }
}

/** Card tile (surface, radius 12): a faint line icon on the right, the title and count bottom-left. */
@Composable
private fun ContentTile(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    live: Boolean = false,
    large: Boolean = false,
) {
    val extras = StreamsThemeExtras.current
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(StreamsDimens.RadiusCard)
    Box(
        modifier
            .pressScale(interaction)
            .clip(shape)
            .background(extras.surfaces.container)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = extras.text.copy(alpha = 0.07f),
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp).size(if (large) 96.dp else 64.dp),
        )
        if (live) LiveBadge("Live", Modifier.align(Alignment.TopStart).padding(14.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 14.dp, end = if (large) 64.dp else 12.dp)) {
            Text(title, style = if (large) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge, maxLines = 1)
            Text(subtitle ?: " ", style = MaterialTheme.typography.bodyMedium, color = extras.textSecondary, maxLines = 1)
        }
        if (large) {
            Box(
                Modifier.align(Alignment.BottomEnd).padding(14.dp).size(40.dp).clip(CircleShape).background(extras.surfaces.containerMid),
                contentAlignment = Alignment.Center,
            ) { Icon(StreamsLineIcons.ChevronRight, contentDescription = null, tint = extras.text, modifier = Modifier.size(20.dp)) }
        }
    }
}

/** Shortcut: an outlined rounded square with the icon in accent text, the label under it. */
@Composable
private fun QuickTile(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val extras = StreamsThemeExtras.current
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier
            .pressScale(interaction)
            .clip(RoundedCornerShape(StreamsDimens.RadiusCard))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(extras.surfaces.container)
                .border(1.dp, extras.divider, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = extras.accentText, modifier = Modifier.size(StreamsDimens.IconBar))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = extras.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Landscape shortcut: an outlined card with the icon above the label. */
@Composable
private fun QuickTileWide(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val extras = StreamsThemeExtras.current
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(StreamsDimens.RadiusCard)
    Column(
        modifier
            .pressScale(interaction)
            .clip(shape)
            .background(extras.surfaces.container)
            .border(1.dp, extras.divider, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 18.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = extras.accentText, modifier = Modifier.size(StreamsDimens.IconBar))
        Spacer(Modifier.height(10.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = extras.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier.padding(top = 8.dp))
}

/** Poster with a play mark and a progress line for the "Continue watching" row. */
@Composable
private fun ContinueCard(item: ContinueItem, onLongClick: () -> Unit, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        Modifier
            .width(112.dp)
            .pressScale(interaction)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(StreamsDimens.PosterAspect).clip(RoundedCornerShape(StreamsDimens.RadiusPoster))) {
            Artwork(item.image, item.title, Modifier.fillMaxSize())
            Box(
                Modifier.align(Alignment.Center).size(40.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(StreamsLineIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            item.fraction?.let { f -> ProgressLine(f, Modifier.align(Alignment.BottomStart)) }
        }
        Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistSheet(
    names: List<Pair<Long, String>>,
    activeId: Long?,
    onPick: (Long) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit,
) {
    val extras = StreamsThemeExtras.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    StreamsBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 16.dp)) {
            Text("Playlists", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            names.forEach { (id, name) ->
                val active = id == activeId
                val bg by animateColorAsState(if (active) extras.surfaces.containerMid else Color.Transparent, controlTween(), label = "plBg")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .clip(RoundedCornerShape(StreamsDimens.RadiusCard))
                        .background(bg)
                        .clickable { onPick(id) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(if (active) extras.primary else extras.surfaces.containerMid),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = if (active) extras.onPrimary else extras.text)
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (active) Icon(StreamsLineIcons.Check, contentDescription = "In use", tint = extras.accentText, modifier = Modifier.size(22.dp))
                }
            }
            Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().height(1.dp).background(extras.divider))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .clip(RoundedCornerShape(StreamsDimens.RadiusCard))
                    .clickable(onClick = onAdd)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val ring = extras.textMuted
                Box(
                    Modifier.size(44.dp).dashedCircle(ring),
                    contentAlignment = Alignment.Center,
                ) { Icon(StreamsLineIcons.Plus, contentDescription = null, tint = extras.accentText, modifier = Modifier.size(20.dp)) }
                Spacer(Modifier.width(14.dp))
                Text("Add playlist", style = MaterialTheme.typography.bodyLarge, color = extras.accentText)
            }
        }
    }
}

/** Dashed circular outline (the "add" affordance). */
private fun Modifier.dashedCircle(color: Color): Modifier = this.then(
    Modifier.drawBehind {
        drawCircle(
            color = color,
            radius = size.minDimension / 2 - 1.dp.toPx(),
            style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
        )
    },
)

/** Current time, refreshed every 15 seconds (enough for an hh:mm clock). */
@Composable
private fun rememberNow(): Long {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

private fun greeting(now: Long): String = when (Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}
