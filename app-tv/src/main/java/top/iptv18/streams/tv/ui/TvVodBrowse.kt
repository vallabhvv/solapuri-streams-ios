package top.iptv18.streams.tv.ui

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.Icons
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.collectLatest
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.Movie
import top.iptv18.streams.core.model.MovieDetails
import top.iptv18.streams.core.model.Series
import top.iptv18.streams.feature.catalog.BrowseViewModel
import top.iptv18.streams.feature.catalog.LocalAppGraph
import top.iptv18.streams.feature.catalog.MoviesViewModel
import top.iptv18.streams.feature.catalog.PinDialog
import top.iptv18.streams.feature.catalog.SeriesViewModel
import top.iptv18.streams.feature.catalog.Texts

/** How long the details area waits for a held key to stop before following the focused poster. */
private const val VOD_DETAILS_SETTLE_MS = 150L

/** What the details area shows for the focused poster. */
private data class VodInfo(
    val title: String,
    val meta: String?,
    val cast: String? = null,
    val director: String? = null,
    val plot: String? = null,
    val backdrop: String? = null,
)

/** Movies: groups list, then the group's posters in one row with the focused movie's details above. */
@Composable
fun TvMovieBrowse(vm: MoviesViewModel, onOpen: (Movie) -> Unit) {
    val paged = vm.items.collectAsLazyPagingItems()
    val graph = LocalAppGraph.current
    val info = remember { mutableStateOf<VodInfo?>(null) }
    val focusedMovie = remember { mutableStateOf<Movie?>(null) }
    // Details already fetched in this visit show at once when the poster is focused again.
    val cache = remember { HashMap<String, MovieDetails>() }
    // Details (plot, cast, backdrop) come from the provider: fetched once the highlight settles briefly.
    LaunchedEffect(focusedMovie.value?.id) {
        val m = focusedMovie.value ?: return@LaunchedEffect
        val d: MovieDetails = cache[m.id] ?: run {
            info.value = VodInfo(m.name, Texts.rating(m.rating))
            delay(160)
            runCatching { graph.catalog.movieDetails(m.playlistId, m.id) }.getOrNull()?.also { cache[m.id] = it }
        } ?: return@LaunchedEffect
        info.value = VodInfo(
            title = m.name,
            meta = listOfNotNull(d.releaseDate?.take(4), Texts.duration(d.durationSecs), Texts.rating(m.rating), d.genre).joinToString("  ·  ").ifEmpty { null },
            cast = d.cast,
            director = d.director,
            plot = d.plot,
            backdrop = d.backdrop ?: m.poster,
        )
    }
    var menu by remember { mutableStateOf<Pair<Movie, androidx.compose.ui.geometry.Rect?>?>(null) }
    TvVodBrowse(vm, paged, info, posterUrl = { it.poster }) { index, focus, decodeSize ->
        val m = paged[index]
        TvPosterTile(
            title = m?.name ?: "",
            image = m?.poster,
            badge = m?.rating?.takeIf { it > 0 }?.let { String.format(java.util.Locale.US, "%.1f", it) },
            decodeSize = decodeSize,
            modifier = focus,
            onFocus = { if (m != null) focusedMovie.value = m },
            onClick = { if (m != null) onOpen(m) },
            onLongClick = { bounds -> if (m != null) menu = m to bounds },
        )
    }
    val group by vm.selectedCategory.collectAsStateWithLifecycle()
    menu?.let { (m, anchor) ->
        VodOptionsMenu(m.playlistId, m.id, m.name, top.iptv18.streams.core.model.ContentKind.MOVIE, anchor, onDismiss = { menu = null }, continueWatching = group == top.iptv18.streams.core.model.CategoryIds.RECENT) { media ->
            media.downloadMovie(m.playlistId, m.id)
        }
    }
}

/** Shows: same layout; the details come from the playlist (no extra request). */
@Composable
fun TvSeriesBrowse(vm: SeriesViewModel, onOpen: (Series) -> Unit) {
    val paged = vm.items.collectAsLazyPagingItems()
    val info = remember { mutableStateOf<VodInfo?>(null) }
    var menu by remember { mutableStateOf<Pair<Series, androidx.compose.ui.geometry.Rect?>?>(null) }
    TvVodBrowse(vm, paged, info, posterUrl = { it.cover }) { index, focus, decodeSize ->
        val s = paged[index]
        TvPosterTile(
            title = s?.name ?: "",
            image = s?.cover,
            badge = s?.rating?.takeIf { it > 0 }?.let { String.format(java.util.Locale.US, "%.1f", it) },
            decodeSize = decodeSize,
            modifier = focus,
            onFocus = {
                if (s != null) {
                    info.value = VodInfo(
                        title = s.name,
                        meta = listOfNotNull(s.releaseDate?.take(4), Texts.rating(s.rating), s.genre).joinToString("  ·  ").ifEmpty { null },
                        plot = s.plot,
                        backdrop = s.cover,
                    )
                }
            },
            onClick = { if (s != null) onOpen(s) },
            onLongClick = { bounds -> if (s != null) menu = s to bounds },
        )
    }
    val group by vm.selectedCategory.collectAsStateWithLifecycle()
    menu?.let { (s, anchor) ->
        VodOptionsMenu(s.playlistId, s.id, s.name, top.iptv18.streams.core.model.ContentKind.SERIES, anchor, onDismiss = { menu = null }, continueWatching = group == top.iptv18.streams.core.model.CategoryIds.RECENT) { media ->
            media.downloadSeries(s.playlistId, s.id)
        }
    }
}

/**
 * Long press on a movie or show: a compact menu beside the poster with favourites, My list, a reminder to watch it
 * later and Download (a show downloads all its episodes, one after another).
 */
@Composable
internal fun VodOptionsMenu(
    playlistId: Long,
    id: String,
    title: String,
    kind: top.iptv18.streams.core.model.ContentKind,
    anchor: androidx.compose.ui.geometry.Rect?,
    onDismiss: () -> Unit,
    /** The item is shown in "Continue watching": adds "Remove from Continue watching". */
    continueWatching: Boolean = false,
    download: (top.iptv18.streams.feature.catalog.MediaViewModel) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // The item's own playlist (search and All favourites show items of every playlist).
    val graph = LocalAppGraph.current
    val scope = rememberCoroutineScope()
    val favourites by remember(playlistId, kind) { graph.catalog.favoriteIds(playlistId, kind) }.collectAsStateWithLifecycle(emptySet())
    val list by remember(playlistId, kind) { graph.catalog.listIds(playlistId, kind) }.collectAsStateWithLifecycle(emptySet())
    val media = top.iptv18.streams.feature.catalog.graphViewModel(key = "media") { top.iptv18.streams.feature.catalog.MediaViewModel(it) }
    val saveWithPermission = rememberTvSavePermissions()
    var remind by remember { mutableStateOf(false) }
    val toast = { text: String -> android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show() }
    if (!remind) {
        TvOptionsMenu(
            title = title,
            subtitle = if (kind == top.iptv18.streams.core.model.ContentKind.MOVIE) "Movie" else "Show",
            anchor = anchor,
            onDismiss = onDismiss,
            items = listOfNotNull(
                TvMenuItem(if (id in favourites) "Remove from favourites" else "Add to favourites", if (id in favourites) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder) {
                    scope.launch { graph.catalog.toggleFavorite(playlistId, kind, id) }
                    toast(if (id in favourites) "Removed from favourites" else "Added to favourites")
                },
                TvMenuItem(if (id in list) "Remove from My list" else "Add to My list", Icons.AutoMirrored.Filled.List) {
                    scope.launch { graph.catalog.toggleList(playlistId, kind, id) }
                    toast(if (id in list) "Removed from My list" else "Added to My list")
                },
                TvMenuItem("Set reminder", Icons.Filled.Notifications, keepOpen = true) { remind = true },
                TvMenuItem(if (kind == top.iptv18.streams.core.model.ContentKind.MOVIE) "Download" else "Download all episodes", top.iptv18.streams.core.designsystem.StreamsIcons.Download) {
                    saveWithPermission { download(media) }
                },
                if (continueWatching) {
                    TvMenuItem("Remove from Continue watching", top.iptv18.streams.core.designsystem.StreamsIcons.Delete) {
                        graph.appScope.launch { graph.catalog.removeFromContinue(playlistId, kind, id) }
                        toast("Removed from Continue watching")
                    }
                } else {
                    null
                },
            ),
        )
    } else {
        // Remind me to watch it later: a pop-up then offers to play it.
        TvOptionsMenu(
            title = "Remind me to watch",
            subtitle = title,
            anchor = anchor,
            onDismiss = onDismiss,
            items = listOf(15, 30, 60, 120, 180, 360).map { minutes ->
                val label = if (minutes < 60) "In $minutes minutes" else "In ${minutes / 60} hour" + if (minutes >= 120) "s" else ""
                TvMenuItem(label, Icons.Filled.Notifications) {
                    scope.launch { graph.reminders.set(playlistId, "${kind.name}:$id", if (kind == top.iptv18.streams.core.model.ContentKind.MOVIE) "Movies" else "Shows", title, System.currentTimeMillis() + minutes * 60_000L, 0) }
                    val at = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(System.currentTimeMillis() + minutes * 60_000L))
                    toast("Reminder set for $at")
                }
            },
        )
    }
}

/**
 * Shared Movies / Shows layout: the groups list (moving onto a group loads it); Right or OK moves into the poster
 * row and hides the list (Back brings it back). Above the row: backdrop and details of the focused poster.
 */
@Composable
private fun <T : Any> TvVodBrowse(
    vm: BrowseViewModel<T>,
    paged: LazyPagingItems<T>,
    info: MutableState<VodInfo?>,
    posterUrl: (T) -> String?,
    tile: @Composable (index: Int, focus: Modifier, decodeSize: androidx.compose.ui.unit.IntSize) -> Unit,
) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val selected by vm.selectedCategory.collectAsStateWithLifecycle()
    val groupsVm = top.iptv18.streams.feature.catalog.graphViewModel(key = "tv-groups-${vm.kind.name}") { top.iptv18.streams.feature.catalog.PlaylistGroupsViewModel(it, vm.kind) }
    val allGroups by groupsVm.playlists.collectAsStateWithLifecycle()
    val activePlaylistId by vm.activePlaylistId.collectAsStateWithLifecycle()
    val locked by vm.selectedIsLocked.collectAsStateWithLifecycle()
    var entered by rememberSaveable { mutableStateOf(false) }
    var askPin by remember { mutableStateOf(false) }
    val groupFocus = remember { FocusRequester() }
    val rowFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val groupJob = remember { arrayOfNulls<Job>(1) }
    val position = remember { mutableIntStateOf(0) }
    val tileDecodeSize = posterDecodeSize()
    val extras = StreamsThemeExtras.current

    // The details area follows the focused poster at once, or once a held key stops (no backdrop or plot layout on
    // every step, which made fast scrolling stutter on slow TV sticks).
    val shown = remember { mutableStateOf(info.value) }
    LaunchedEffect(info) {
        var lastChange = 0L
        androidx.compose.runtime.snapshotFlow { info.value }.collectLatest { value ->
            val t = android.os.SystemClock.uptimeMillis()
            val burst = t - lastChange < VOD_DETAILS_SETTLE_MS
            lastChange = t
            if (burst) delay(VOD_DETAILS_SETTLE_MS)
            shown.value = value
        }
    }

    androidx.activity.compose.BackHandler(enabled = entered) { entered = false }
    LaunchedEffect(entered) {
        delay(80)
        runCatching { if (entered) rowFocus.requestFocus() else groupFocus.requestFocus() }
    }

    Row(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = !entered, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
            // Every playlist: "All favourites", then each playlist's groups (OK on its name expands it).
            TvPlaylistGroupList(
                playlists = allGroups,
                activePlaylistId = activePlaylistId,
                selected = selected,
                focus = groupFocus,
                onFocusGroup = { pid, id ->
                    groupJob[0]?.cancel()
                    groupJob[0] = scope.launch {
                        delay(150)
                        vm.selectIn(pid, id)
                    }
                },
                onOpen = { pid, id ->
                    vm.selectIn(pid, id)
                    entered = true
                },
            )
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            // Details of the focused title on top; below it a grid of posters scrolling vertically.
            val detailsHeight = maxHeight * 0.36f
            Column(Modifier.fillMaxSize()) {
                VodDetails(shown, Modifier.fillMaxWidth().height(detailsHeight).graphicsLayer())
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 24.dp, top = 8.dp, bottom = 6.dp)) {
                    Text(if (selected == top.iptv18.streams.core.model.CategoryIds.ALL_FAVORITES) "All favourites" else categories.firstOrNull { it.id == selected }?.name ?: "", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1)
                    if (paged.itemCount > 0) PositionBadge(position, paged.itemCount)
                }
                when {
                    locked -> TvLocked(onUnlock = { askPin = true })
                    paged.itemCount == 0 && paged.loadState.refresh !is LoadState.Loading -> Text("Nothing in this group", color = extras.textMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 16.dp))
                    else -> {
                        val gridState = remember(selected) { LazyGridState() }
                        PrefetchPosters(paged, gridState, tileDecodeSize, posterUrl)
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(96.dp),
                            state = gridState,
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(start = 16.dp, end = 24.dp, top = 4.dp, bottom = 24.dp),
                        ) {
                            items(
                                count = paged.itemCount,
                                key = paged.itemKey { (it as? Movie)?.id ?: (it as? Series)?.id ?: it.hashCode() },
                                contentType = { "poster" },
                            ) { index ->
                                val focus = Modifier
                                    .then(if (index == 0) Modifier.focusRequester(rowFocus) else Modifier)
                                    .onFocusChanged { if (it.isFocused) position.intValue = index }
                                tile(index, focus, tileDecodeSize)
                            }
                        }
                    }
                }
            }
        }
    }
    if (askPin) PinDialog(title = "Parental control", onDismiss = { askPin = false }, onSubmit = { vm.unlock(it) })
}

@Composable
private fun PositionBadge(position: androidx.compose.runtime.State<Int>, total: Int) {
    Text("${position.value + 1} / $total", style = MaterialTheme.typography.labelMedium, color = StreamsThemeExtras.current.textMuted)
}

@Composable
private fun VodDetails(info: MutableState<VodInfo?>, modifier: Modifier) {
    val extras = StreamsThemeExtras.current
    // The area keeps its height while nothing is focused, so the group title and grid below never jump or clip.
    val i = info.value ?: run { Box(modifier); return }
    val backdropSize = remember { androidx.compose.ui.unit.IntSize(640, 360) }
    Box(modifier) {
        // Backdrop on the right, fading into the background on the left and bottom.
        Box(Modifier.align(Alignment.TopEnd).fillMaxHeight().fillMaxWidth(0.62f)) {
            TvArtwork(i.backdrop, i.title, Modifier.fillMaxSize(), backdrop = true, decodeSize = backdropSize)
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to extras.surfaces.background, 0.45f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to extras.surfaces.background)))
        }
        Column(Modifier.fillMaxWidth(0.5f).padding(start = 18.dp, top = 22.dp)) {
            Text(i.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            i.meta?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.labelMedium, color = extras.textSecondary, maxLines = 1)
            }
            i.cast?.let {
                Spacer(Modifier.height(8.dp))
                Text("Cast  $it", style = MaterialTheme.typography.labelMedium, color = extras.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            i.director?.let { Text("Director  $it", style = MaterialTheme.typography.labelMedium, color = extras.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            i.plot?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = extras.textSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Prefetches posters ahead of the current scroll position at the exact tile decode size so fast scrolling
 * never waits behind off-screen items.
 */
@Composable
private fun <T : Any> PrefetchPosters(
    paged: LazyPagingItems<T>,
    gridState: LazyGridState,
    decodeSize: androidx.compose.ui.unit.IntSize,
    poster: (T) -> String?,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val firstVisible by remember { androidx.compose.runtime.derivedStateOf { gridState.firstVisibleItemIndex } }
    LaunchedEffect(firstVisible, paged.itemCount) {
        if (paged.itemCount == 0) return@LaunchedEffect
        delay(60)
        val loader = coil3.SingletonImageLoader.get(context)
        val items = paged.itemSnapshotList.items
        val from = (firstVisible + 10).coerceAtMost(items.size)
        val to = (from + 18).coerceAtMost(items.size)
        for (i in from until to) {
            val url = poster(items[i]) ?: continue
            if (url.isNotBlank()) {
                loader.enqueue(coil3.request.ImageRequest.Builder(context).data(url).size(decodeSize.width, decodeSize.height).build())
            }
        }
    }
}

/** Posters are decoded at one size (tiles and the prefetch alike), so a prefetched poster is not decoded again. */
@Composable
private fun posterDecodeSize(): androidx.compose.ui.unit.IntSize {
    val density = androidx.compose.ui.platform.LocalDensity.current
    return remember(density) { with(density) { androidx.compose.ui.unit.IntSize(112.dp.roundToPx(), 140.dp.roundToPx()) } }
}

/** Light poster tile: image, title under it, light border when focused; OK opens, held OK = favourite. */
@Composable
private fun TvPosterTile(
    title: String,
    image: String?,
    badge: String?,
    decodeSize: androidx.compose.ui.unit.IntSize,
    modifier: Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: (androidx.compose.ui.geometry.Rect?) -> Unit,
) {
    val extras = StreamsThemeExtras.current
    var focused by remember { mutableStateOf(false) }
    val longFired = remember { booleanArrayOf(false) }
    val coords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    Column(
        modifier
            .fillMaxWidth()
            .onPlaced { coords[0] = it }
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .onKeyEvent { e ->
                val k = e.nativeKeyEvent
                if (k.keyCode != KeyEvent.KEYCODE_DPAD_CENTER && k.keyCode != KeyEvent.KEYCODE_ENTER) return@onKeyEvent false
                // A new press starts clean (the release of a long press goes to the menu that opened).
                if (k.action == KeyEvent.ACTION_DOWN && k.repeatCount == 0) longFired[0] = false
                if (k.action == KeyEvent.ACTION_DOWN && k.repeatCount > 0 && !longFired[0]) {
                    longFired[0] = true
                    onLongClick(coords[0]?.takeIf { it.isAttached }?.boundsInWindow())
                } else if (k.action == KeyEvent.ACTION_UP) {
                    if (!longFired[0]) onClick()
                    longFired[0] = false
                }
                true
            }
            .focusable(),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(5.dp))
                .then(if (focused) Modifier.border(2.dp, TvFocusFill, RoundedCornerShape(5.dp)) else Modifier),
        ) {
            TvArtwork(image, title, Modifier.fillMaxSize(), decodeSize = decodeSize)
            badge?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = top.iptv18.streams.core.designsystem.StreamsPalette.onPrimary,
                    modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).clip(RoundedCornerShape(3.dp)).background(top.iptv18.streams.core.designsystem.StreamsPalette.primary).padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.labelSmall, color = if (focused) Color.White else extras.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.tvTitleMarquee(focused))
    }
}
