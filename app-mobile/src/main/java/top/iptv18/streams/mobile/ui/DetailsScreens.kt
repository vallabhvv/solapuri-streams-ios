package top.iptv18.streams.mobile.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.iptv18.streams.core.data.media.MediaKind
import top.iptv18.streams.core.designsystem.StreamsMotion
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.designsystem.pressScale
import top.iptv18.streams.core.designsystem.staggeredEnter
import top.iptv18.streams.core.model.Episode
import top.iptv18.streams.core.model.WatchProgress
import top.iptv18.streams.core.player.Playback
import top.iptv18.streams.core.player.PlayerActivity
import top.iptv18.streams.feature.catalog.MovieDetailsViewModel
import top.iptv18.streams.feature.catalog.SeriesDetailsViewModel
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.graphViewModel

@Composable
fun MovieDetailsScreen(playlistId: Long, movieId: String, onBack: () -> Unit) {
    val vm = graphViewModel(key = "movie-$playlistId-$movieId") { MovieDetailsViewModel(it, playlistId, movieId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val favorite by vm.isFavorite.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val details = state.details
    val media = mediaViewModel()
    val jobs by media.jobs.collectAsStateWithLifecycle()
    val askCancel = remember { mutableStateOf<top.iptv18.streams.core.data.media.MediaJob?>(null) }
    val askDelete = remember { mutableStateOf<top.iptv18.streams.core.data.media.MediaJob?>(null) }
    DownloadDialogs(media, askCancel, askDelete)
    val withPermissions = rememberSavePermissions()
    MediaMessages(media)
    val landscape = isLandscape()
    val listState = rememberLazyListState()

    DetailsSurface {
        when {
            state.loading && details == null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.primary)
            details == null -> Box(Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(top = 56.dp)) { EmptyMessage(state.error ?: "Movie not found.") }
            else -> {
                val chips = listOfNotNull(details.releaseDate?.take(4), Texts.duration(details.durationSecs), Texts.rating(details.movie.rating))
                val actions: @Composable ColumnScope.() -> Unit = {
                    ResumeButton(progress) { Playback.start(context, vm.playRequest()) }
                    val job = media.jobFor(jobs, MediaKind.MOVIE, movieId)
                    DownloadButton(
                        job = job,
                        onDownload = { withPermissions { media.downloadMovie(playlistId, movieId) } },
                        modifier = Modifier.fillMaxWidth(),
                        onCancel = { askCancel.value = job },
                        onDelete = { askDelete.value = job },
                    )
                }
                val aboutText: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        details.plot?.let { ExpandableText(it) }
                        details.director?.let { Credit("Director", it) }
                        details.cast?.let { Credit("Cast", it) }
                    }
                }
                val about: LazyListScope.() -> Unit = { item { aboutText() } }
                if (landscape) {
                    LandscapeDetails(details.backdrop ?: details.movie.poster, details.movie.poster, details.movie.name, chips, details.genre, actions, about)
                } else {
                    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
                        item { DetailsHeader(details.backdrop ?: details.movie.poster, details.movie.poster, details.movie.name, chips, details.genre) }
                        item {
                            Column(Modifier.padding(horizontal = 20.dp).staggeredEnter(2), verticalArrangement = Arrangement.spacedBy(14.dp)) { actions() }
                        }
                        item { Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp)) { aboutText() } }
                    }
                }
            }
        }
        if (!landscape) StatusBarScrim(listState)
        FloatingTopBar(favorite = favorite, showFavorite = details != null, onBack = onBack, onToggleFavorite = vm::toggleFavorite)
    }
}

@Composable
fun SeriesDetailsScreen(playlistId: Long, seriesId: String, onBack: () -> Unit) {
    val vm = graphViewModel(key = "series-$playlistId-$seriesId") { SeriesDetailsViewModel(it, playlistId, seriesId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val favorite by vm.isFavorite.collectAsStateWithLifecycle()
    val extras = StreamsThemeExtras.current
    val context = LocalContext.current
    val series = state.details?.series
    val media = mediaViewModel()
    val jobs by media.jobs.collectAsStateWithLifecycle()
    val askCancel = remember { mutableStateOf<top.iptv18.streams.core.data.media.MediaJob?>(null) }
    val askDelete = remember { mutableStateOf<top.iptv18.streams.core.data.media.MediaJob?>(null) }
    DownloadDialogs(media, askCancel, askDelete)
    val withPermissions = rememberSavePermissions()
    MediaMessages(media)
    val landscape = isLandscape()
    val listState = rememberLazyListState()
    val chips = listOfNotNull(series?.releaseDate?.take(4), Texts.rating(series?.rating), state.details?.seasons?.size?.takeIf { it > 0 }?.let { Texts.plural(it, "season") })

    val actions: @Composable ColumnScope.() -> Unit = {
        state.nextUp?.let { next ->
            val started = state.progress.isNotEmpty()
            GradientButton(
                text = "▶  ${if (started) "Continue" else "Play"}  S${next.season} · E${next.number}",
                onClick = { Playback.start(context, vm.playRequest(next)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        (state.extras?.plot ?: series?.plot)?.let { ExpandableText(it) }
        if (state.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth(), color = extras.focusRing)
        state.error?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onClick = vm::reload) { Text("Retry") }
            }
        }
    }
    val epDensity = androidx.compose.ui.platform.LocalDensity.current
    val epThumbPx = remember(epDensity) { with(epDensity) { androidx.compose.ui.unit.IntSize(136.dp.roundToPx(), 77.dp.roundToPx()) } }
    androidx.compose.runtime.LaunchedEffect(state.episodesInSeason) {
        val loader = coil3.SingletonImageLoader.get(context)
        state.episodesInSeason.take(12).mapNotNull { it.image }.filter { it.isNotBlank() }.forEach { url ->
            loader.enqueue(coil3.request.ImageRequest.Builder(context).data(url).size(epThumbPx.width, epThumbPx.height).build())
        }
    }
    // Seasons and episodes: below the header in portrait, the right-hand column in landscape.
    val episodes: LazyListScope.() -> Unit = {
        val seasons = state.details?.seasons.orEmpty()
        if (seasons.size > 1) {
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = if (landscape) 0.dp else 20.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(seasons) { season ->
                        val selected = season == state.season
                        Text(
                            "Season $season",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) Color.White else extras.textSecondary,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) extras.primaryGradient else Brush.linearGradient(listOf(extras.surfaces.containerMid, extras.surfaces.containerMid)))
                                .clickable { vm.selectSeason(season) }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        } else {
            item { Spacer(Modifier.height(12.dp)) }
        }
        if (!state.refreshing && state.episodesInSeason.isEmpty()) {
            item { EmptyMessage("No episodes found", "Try again later or update the playlist.") }
        }
        val episodeFallback = series?.cover ?: state.extras?.backdrop
        items(state.episodesInSeason, key = { it.id }) { episode ->
            EpisodeCard(
                episode,
                state.progress[episode.id],
                isNext = episode.id == state.nextUp?.id,
                fallbackImage = episodeFallback,
                trailing = {
                    val job = media.jobFor(jobs, MediaKind.EPISODE, episode.id)
                    DownloadIcon(
                        job,
                        onDownload = { withPermissions { media.downloadEpisode(playlistId, episode.id) } },
                        onCancel = { askCancel.value = job },
                        onDelete = { askDelete.value = job },
                    )
                },
            ) { Playback.start(context, vm.playRequest(episode)) }
        }
    }

    DetailsSurface {
        if (landscape) {
            LandscapeDetails(state.extras?.backdrop ?: series?.cover, series?.cover, series?.name ?: "", chips, state.extras?.genre ?: series?.genre, actions, episodes)
        } else {
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
                item { DetailsHeader(state.extras?.backdrop ?: series?.cover, series?.cover, series?.name ?: "", chips, state.extras?.genre ?: series?.genre) }
                item {
                    Column(Modifier.padding(horizontal = 20.dp).staggeredEnter(2), verticalArrangement = Arrangement.spacedBy(14.dp)) { actions() }
                }
                episodes()
            }
        }
        if (!landscape) StatusBarScrim(listState)
        FloatingTopBar(favorite = favorite, showFavorite = series != null, onBack = onBack, onToggleFavorite = vm::toggleFavorite)
    }
}

@Composable
private fun isLandscape(): Boolean {
    val c = LocalConfiguration.current
    return c.screenWidthDp > c.screenHeightDp && c.screenHeightDp < 600
}

/**
 * Landscape (phones): the backdrop fills the screen behind two columns. Left: poster, title, details and the main
 * buttons, always in view. Right: the description, or the seasons and episodes, scrolling on their own.
 */
@Composable
private fun LandscapeDetails(
    backdrop: String?,
    poster: String?,
    title: String,
    chips: List<String>,
    genre: String?,
    actions: @Composable ColumnScope.() -> Unit,
    content: LazyListScope.() -> Unit,
) {
    val extras = StreamsThemeExtras.current
    Box(Modifier.fillMaxSize()) {
        Artwork(backdrop, title, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(0f to extras.surfaces.background.copy(alpha = 0.97f), 0.55f to extras.surfaces.background.copy(alpha = 0.90f), 1f to extras.surfaces.background.copy(alpha = 0.80f)),
            ),
        )
        Row(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 52.dp, start = 12.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(
                Modifier.weight(0.42f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 16.dp).staggeredEnter(1),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Artwork(
                        poster,
                        title,
                        Modifier.width(84.dp).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.medium).border(1.dp, Color.White.copy(alpha = 0.18f), MaterialTheme.shapes.medium),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        if (chips.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { chips.forEach { MetaChip(it) } }
                        }
                        genre?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = extras.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
                actions()
            }
            LazyColumn(Modifier.weight(0.58f).fillMaxHeight().staggeredEnter(2), contentPadding = PaddingValues(bottom = 24.dp), content = content)
        }
    }
}

/** Behind the status bar: fades in once the page scrolls, so text never runs under the clock and icons. */
@Composable
private fun BoxScope.StatusBarScrim(listState: androidx.compose.foundation.lazy.LazyListState) {
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 80 } }
    val alpha by animateFloatAsState(if (scrolled) 1f else 0f, tween(220), label = "statusScrim")
    Box(
        Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .graphicsLayer { this.alpha = alpha }
            .background(StreamsThemeExtras.current.surfaces.background),
    )
}

/** Page background that also sets the text colour (there is no Scaffold or Surface above the details pages). */
@Composable
private fun DetailsSurface(content: @Composable BoxScope.() -> Unit) {
    val extras = StreamsThemeExtras.current
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Box(Modifier.fillMaxSize().background(extras.surfaces.background), content = content)
    }
}

/** Back and favourite buttons floating over the backdrop, on translucent circles so they stay readable. */
@Composable
private fun FloatingTopBar(favorite: Boolean, showFavorite: Boolean, onBack: () -> Unit, onToggleFavorite: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.40f))) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
        Spacer(Modifier.weight(1f))
        if (showFavorite) {
            IconButton(onClick = onToggleFavorite, modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.40f))) {
                Icon(
                    if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (favorite) "Remove from favourites" else "Add to favourites",
                    tint = if (favorite) MaterialTheme.colorScheme.primary else Color.White,
                )
            }
        }
    }
}

/**
 * Backdrop that fades into the page, with the poster and title overlapping its lower edge. The backdrop height is
 * capped so the Play button stays on screen in landscape.
 */
@Composable
private fun DetailsHeader(backdrop: String?, poster: String?, title: String, chips: List<String>, genre: String?) {
    val extras = StreamsThemeExtras.current
    Column {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val height = min(maxWidth * 0.62f, 300.dp)
            Box(Modifier.fillMaxWidth().height(height)) {
                Artwork(backdrop, title, Modifier.fillMaxSize())
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.35f), 0.35f to Color.Transparent, 1f to extras.surfaces.background),
                    ),
                )
            }
        }
        Row(
            Modifier.pullUp(64.dp).padding(horizontal = 20.dp).staggeredEnter(1),
            verticalAlignment = Alignment.Bottom,
        ) {
            Artwork(
                poster,
                title,
                Modifier
                    .width(112.dp)
                    .aspectRatio(2f / 3f)
                    .clip(MaterialTheme.shapes.medium)
                    .border(1.dp, Color.White.copy(alpha = 0.18f), MaterialTheme.shapes.medium),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f).padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (chips.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        chips.forEach { MetaChip(it) }
                    }
                }
                genre?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = extras.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Draws the element [amount] higher and gives that space back, so it overlaps whatever is above it. */
private fun Modifier.pullUp(amount: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val shift = amount.roundToPx()
    layout(placeable.width, (placeable.height - shift).coerceAtLeast(0)) { placeable.place(0, -shift) }
}

@Composable
private fun MetaChip(text: String) {
    val extras = StreamsThemeExtras.current
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .background(extras.surfaces.containerMid)
            .border(1.dp, Color.White.copy(alpha = 0.10f), MaterialTheme.shapes.small)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

/** Plot shortened to four lines; tap to expand or collapse with a smooth size change. */
@Composable
private fun ExpandableText(text: String) {
    val extras = StreamsThemeExtras.current
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.animateContentSize(tween(StreamsMotion.MEDIUM, easing = StreamsMotion.Standard)).clickable { expanded = !expanded }) {
        Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
        if (text.length > 180) {
            Text(if (expanded) "Show less" else "Show more", style = MaterialTheme.typography.labelLarge, color = extras.focusRing, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun Credit(label: String, value: String) {
    val extras = StreamsThemeExtras.current
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = extras.textMuted)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = extras.textSecondary)
    }
}

@Composable
private fun ResumeButton(progress: WatchProgress?, onPlay: () -> Unit) {
    val resume = progress?.takeIf { it.positionMs > 10_000 && !it.isFinished }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GradientButton(
            text = if (resume != null) "▶  Resume from ${PlayerActivity.formatTime(resume.positionMs)}" else "▶  Play",
            onClick = onPlay,
            modifier = Modifier.fillMaxWidth(),
        )
        if (resume != null) ProgressBar(resume.fraction, Modifier.fillMaxWidth())
    }
}

/** Episode card: 16:9 still with play badge and progress, number, title, duration and a short plot. */
@Composable
private fun EpisodeCard(
    episode: Episode,
    progress: WatchProgress?,
    isNext: Boolean,
    fallbackImage: String? = null,
    trailing: @Composable () -> Unit = {},
    onClick: () -> Unit,
) {
    val extras = StreamsThemeExtras.current
    val interaction = remember { MutableInteractionSource() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val thumbSize = remember(density) { with(density) { androidx.compose.ui.unit.IntSize(136.dp.roundToPx(), 77.dp.roundToPx()) } }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .pressScale(interaction, 0.98f)
            .clip(MaterialTheme.shapes.large)
            .background(if (isNext) extras.surfaces.containerMid else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(136.dp).aspectRatio(16f / 9f).clip(MaterialTheme.shapes.medium)) {
            Artwork(episode.image, episode.title, Modifier.fillMaxSize(), decodeSize = thumbSize, fallbackUrl = fallbackImage)
            Box(Modifier.align(Alignment.Center).size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            if (progress != null && progress.durationMs > 0) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.Black.copy(alpha = 0.5f))) {
                    Box(Modifier.fillMaxWidth(progress.fraction).height(3.dp).background(extras.accentGradient))
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "EPISODE ${episode.number}" + (if (isNext) "  ·  UP NEXT" else ""),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (isNext) extras.focusRing else extras.textMuted,
            )
            Text(episode.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Texts.duration(episode.durationSecs)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = extras.textSecondary) }
            episode.plot?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = extras.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        trailing()
    }
}
