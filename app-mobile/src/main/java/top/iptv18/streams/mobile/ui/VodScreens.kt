package top.iptv18.streams.mobile.ui

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import kotlinx.coroutines.delay
import top.iptv18.streams.core.designsystem.StreamsMotion
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.designsystem.pressScale
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.Movie
import top.iptv18.streams.core.model.Series
import top.iptv18.streams.feature.catalog.BrowseViewModel
import top.iptv18.streams.feature.catalog.MoviesViewModel
import top.iptv18.streams.feature.catalog.PinDialog
import top.iptv18.streams.feature.catalog.SeriesViewModel
import top.iptv18.streams.feature.catalog.Texts
import kotlin.math.absoluteValue

/** One poster tile's data, shared by movies and series. */
private data class VodTile(val id: String, val title: String, val image: String?, val badge: String?, val meta: String?)

private fun Movie.tile() = VodTile(id, name, poster, Texts.rating(rating), null)
private fun Series.tile() = VodTile(id, name, cover, Texts.rating(rating), genre)

@Composable
fun MoviesScreen(vm: MoviesViewModel, onOpen: (Movie) -> Unit) {
    val featured by vm.featured.collectAsStateWithLifecycle()
    val items = vm.items.collectAsLazyPagingItems()
    VodBrowse(
        vm = vm,
        what = "movies",
        featuredLabel = "Recently added",
        featured = featured.map { it.tile() },
        onFeatured = { id -> featured.firstOrNull { it.id == id }?.let(onOpen) },
        items = items,
        tile = { it.tile() },
        onOpen = onOpen,
        playlistOf = { it.playlistId },
    )
}

@Composable
fun SeriesScreen(vm: SeriesViewModel, onOpen: (Series) -> Unit) {
    val featured by vm.featured.collectAsStateWithLifecycle()
    val items = vm.items.collectAsLazyPagingItems()
    VodBrowse(
        vm = vm,
        what = "series",
        featuredLabel = "Top rated",
        featured = featured.map { it.tile() },
        onFeatured = { id -> featured.firstOrNull { it.id == id }?.let(onOpen) },
        items = items,
        tile = { it.tile() },
        onOpen = onOpen,
        playlistOf = { it.playlistId },
    )
}

/**
 * Movies/Series browser: featured carousel (in "All"), category chips (portrait) or a category column
 * (landscape, tablets), and a poster grid.
 */
@Composable
private fun <T : Any> VodBrowse(
    vm: BrowseViewModel<T>,
    what: String,
    featuredLabel: String,
    featured: List<VodTile>,
    onFeatured: (String) -> Unit,
    items: LazyPagingItems<T>,
    tile: (T) -> VodTile,
    onOpen: (T) -> Unit,
    playlistOf: (T) -> Long,
) {
    val selected by vm.selectedCategory.collectAsStateWithLifecycle()
    val locked by vm.selectedIsLocked.collectAsStateWithLifecycle()
    val favorites by vm.favoriteIds.collectAsStateWithLifecycle()
    var askPin by remember { mutableStateOf(false) }
    // Every playlist's groups (All favourites on top; tap a playlist name to expand it).
    val groupsVm = top.iptv18.streams.feature.catalog.graphViewModel(key = "phone-groups-${vm.kind.name}") { top.iptv18.streams.feature.catalog.PlaylistGroupsViewModel(it, vm.kind) }
    val allGroups by groupsVm.playlists.collectAsStateWithLifecycle()
    val activeId by vm.activePlaylistId.collectAsStateWithLifecycle()
    // Long press on a poster: favourites, My list, reminder, download (for the item's own playlist).
    var menu by remember { mutableStateOf<Triple<Long, String, String>?>(null) }
    val config = LocalConfiguration.current
    val wide = config.screenWidthDp >= 600 || config.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Landscape phones: posters sized so two full rows always fit (eight or more in view).
    val phoneLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE && config.screenHeightDp < 500

    val grid: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier) {
            when {
                locked -> LockedContent(onUnlock = { askPin = true })
                items.itemCount == 0 && items.loadState.refresh !is LoadState.Loading ->
                    EmptyMessage(emptyTitle(selected, what), emptyBody(selected))
                else -> {
                    // Fresh scroll state per category: otherwise the grid keeps the previous first item by key.
                    // Saved, so coming back from a movie or show returns to the same place in the list.
                    val gridState = androidx.compose.runtime.saveable.rememberSaveable(selected, saver = LazyGridState.Saver) { LazyGridState() }
                    // The carousel often arrives after the first posters; the grid would stay anchored on the
                    // first poster and hide it above the top edge. Scroll up to it unless the user has scrolled.
                    val showFeatured = selected == CategoryIds.ALL && featured.isNotEmpty() && !wide
                    LaunchedEffect(showFeatured) {
                        if (showFeatured && gridState.firstVisibleItemIndex <= 1) gridState.scrollToItem(0)
                    }
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                    val columns = if (phoneLandscape) {
                        // Two rows of poster + one-line title in the height; as many columns as that poster width allows.
                        val posterHeight = (maxHeight - 4.dp - 10.dp - 22.dp * 2) / 2
                        val posterWidth = posterHeight * (2f / 3f)
                        val count = kotlin.math.ceil(((maxWidth - 24.dp + 8.dp) / (posterWidth + 8.dp)).toDouble()).toInt()
                        GridCells.Fixed(count.coerceAtLeast(4))
                    } else {
                        GridCells.Adaptive(if (wide) 124.dp else 108.dp)
                    }
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    val posterDecodeSize = remember(density) { with(density) { androidx.compose.ui.unit.IntSize(130.dp.roundToPx(), 195.dp.roundToPx()) } }
                    LazyVerticalGrid(
                        columns = columns,
                        state = gridState,
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(if (phoneLandscape) 8.dp else 10.dp),
                        verticalArrangement = Arrangement.spacedBy(if (phoneLandscape) 10.dp else 14.dp),
                    ) {
                        if (showFeatured) {
                            item(key = "featured", span = { GridItemSpan(maxLineSpan) }) {
                                FeaturedCarousel(featuredLabel, featured, onFeatured)
                            }
                        }
                        items(count = items.itemCount, key = items.itemKey { tile(it).id }, contentType = { "poster" }) { index ->
                            val item = items[index] ?: return@items
                            val t = tile(item)
                            VodPosterCard(t, t.id in favorites, compact = phoneLandscape, decodeSize = posterDecodeSize, onLongClick = { menu = Triple(playlistOf(item), t.id, t.title) }) { onOpen(item) }
                        }
                    }
                    }
                }
            }
        }
    }

    // Categories first; picking one hides the list so the posters get the room (Back brings it back).
    CategoryBrowser(allGroups, activeId, selected, vm::selectIn, wide = wide) { contentModifier -> grid(contentModifier) }
    if (askPin) PinDialog(title = "Parental control", onDismiss = { askPin = false }, onSubmit = { vm.unlock(it) })
    menu?.let { (pid, id, title) -> VodOptionsSheet(pid, id, title, vm.kind, onDismiss = { menu = null }, continueWatching = selected == CategoryIds.RECENT) }
}

/**
 * Swipeable featured carousel: blurred poster backdrop, title and poster, auto-advancing every 5 s.
 * Neighbouring pages shrink and fade slightly as they slide (depth effect).
 */
@Composable
private fun FeaturedCarousel(label: String, tiles: List<VodTile>, onOpen: (String) -> Unit) {
    val extras = StreamsThemeExtras.current
    val pager = rememberPagerState { tiles.size }
    LaunchedEffect(tiles.size) {
        while (tiles.size > 1) {
            delay(5_000)
            if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.currentPage + 1) % tiles.size, animationSpec = tween(StreamsMotion.SLOW, easing = StreamsMotion.Standard))
        }
    }
    Column(Modifier.padding(bottom = 6.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        HorizontalPager(state = pager, pageSpacing = 12.dp, modifier = Modifier.fillMaxWidth().height(196.dp)) { page ->
            val t = tiles[page]
            val offset = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = 1f - 0.08f * offset
                        scaleX = s
                        scaleY = s
                        alpha = 1f - 0.35f * offset
                    }
                    .pressScale(interaction, 0.98f)
                    .clip(MaterialTheme.shapes.extraLarge)
                    .border(1.dp, Color.White.copy(alpha = 0.12f), MaterialTheme.shapes.extraLarge)
                    .clickable(interactionSource = interaction, indication = null) { onOpen(t.id) },
            ) {
                Artwork(t.image, t.title, Modifier.fillMaxSize().blur(28.dp))
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(extras.surfaces.background.copy(alpha = 0.92f), extras.surfaces.background.copy(alpha = 0.35f)))))
                Row(Modifier.fillMaxSize().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        listOfNotNull(t.badge, t.meta).joinToString("  ·  ").takeIf { it.isNotEmpty() }?.let {
                            Text(it, style = MaterialTheme.typography.labelLarge, color = extras.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                        }
                        Text(
                            "View details",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            modifier = Modifier.padding(top = 14.dp).clip(CircleShape).background(extras.primaryGradient).padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Artwork(t.image, t.title, Modifier.fillMaxHeight().aspectRatio(2f / 3f).clip(MaterialTheme.shapes.medium))
                }
            }
        }
        // Page dots; the current one stretches.
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.Center) {
            repeat(tiles.size) { i ->
                val active = i == pager.currentPage
                val w by animateFloatAsState(if (active) 18f else 6f, tween(StreamsMotion.MEDIUM, easing = StreamsMotion.Standard), label = "dot")
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .size(width = w.dp, height = 6.dp)
                        .clip(CircleShape)
                        .background(if (active) extras.focusRing else Color.White.copy(alpha = 0.25f)),
                )
            }
        }
    }
}

/** Poster with rating and favourite badges, a title underneath and a press animation. */
@Composable
private fun VodPosterCard(
    tile: VodTile,
    favorite: Boolean,
    compact: Boolean = false,
    decodeSize: androidx.compose.ui.unit.IntSize? = null,
    onLongClick: () -> Unit = {},
    onClick: () -> Unit,
) {
    val extras = StreamsThemeExtras.current
    val interaction = remember { MutableInteractionSource() }
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier
            .pressScale(interaction)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(shape)
                .border(1.dp, Color.White.copy(alpha = 0.10f), shape),
        ) {
            Artwork(tile.image, tile.title, Modifier.fillMaxSize(), decodeSize = decodeSize)
            // Soft shade at the bottom so the poster sits on the dark background.
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(48.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)))))
            tile.badge?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
            if (favorite) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Favorite, contentDescription = "Favourite", tint = Color.White, modifier = Modifier.size(13.dp)) }
            }
        }
        Text(
            tile.title,
            style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
            maxLines = if (compact) 1 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = if (compact) 4.dp else 6.dp, start = 2.dp, end = 2.dp),
        )
        // Landscape phones keep one line under the poster (the rating stays on the poster).
        if (!compact) tile.meta?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = extras.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp)) }
    }
}
