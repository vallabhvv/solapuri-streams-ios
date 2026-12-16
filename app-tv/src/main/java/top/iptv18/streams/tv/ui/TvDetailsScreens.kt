package top.iptv18.streams.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import top.iptv18.streams.core.data.media.MediaKind
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.designsystem.staggeredEnter
import top.iptv18.streams.core.player.Playback
import top.iptv18.streams.core.player.PlayerActivity
import top.iptv18.streams.feature.catalog.MediaViewModel
import top.iptv18.streams.feature.catalog.MovieDetailsViewModel
import top.iptv18.streams.feature.catalog.SeriesDetailsViewModel
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.graphViewModel

/** Full-screen backdrop, darkened from the left (text side) and the bottom. */
@Composable
private fun TvDetailsBackdrop(image: String?, title: String) {
    val extras = StreamsThemeExtras.current
    val decodeSize = remember { androidx.compose.ui.unit.IntSize(640, 360) }
    Box(Modifier.fillMaxSize()) {
        TvArtwork(image, title, Modifier.fillMaxSize(), backdrop = true, decodeSize = decodeSize)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to extras.surfaces.background, 0.45f to extras.surfaces.background.copy(alpha = 0.88f), 1f to Color.Transparent)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to extras.surfaces.background)))
    }
}

/** Poster beside the title and info chips. */
@Composable
private fun TvTitleBlock(poster: String?, title: String, chips: List<String>, genre: String?) {
    val extras = StreamsThemeExtras.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val posterSize = remember(density) { with(density) { androidx.compose.ui.unit.IntSize(132.dp.roundToPx(), 198.dp.roundToPx()) } }
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.staggeredEnter(0)) {
        TvArtwork(
            poster,
            title,
            Modifier.width(132.dp).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.medium).border(1.dp, Color.White.copy(alpha = 0.18f), MaterialTheme.shapes.medium),
            decodeSize = posterSize,
        )
        Spacer(Modifier.width(22.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // The full name: long names use a smaller size and up to three lines instead of being cut.
            Text(
                title,
                style = if (title.length > 28) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.ExtraBold,
                maxLines = if (title.length > 28) 4 else 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (chips.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    chips.forEach { chip ->
                        Text(
                            chip,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(MaterialTheme.shapes.small).background(extras.surfaces.containerMid).padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            genre?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = extras.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun tvPrimaryButtonColors() = ButtonDefaults.colors(
    containerColor = MaterialTheme.colorScheme.primary,
    contentColor = MaterialTheme.colorScheme.onPrimary,
    focusedContainerColor = MaterialTheme.colorScheme.primary,
    focusedContentColor = MaterialTheme.colorScheme.onPrimary,
)

@Composable
private fun tvFocusBorder() = ButtonDefaults.border(focusedBorder = Border(BorderStroke(3.dp, StreamsThemeExtras.current.focusRing)))

@Composable
fun TvMovieDetailsScreen(playlistId: Long, movieId: String) {
    val vm = graphViewModel(key = "movie-$playlistId-$movieId") { MovieDetailsViewModel(it, playlistId, movieId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val favorite by vm.isFavorite.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val media = graphViewModel(key = "media") { MediaViewModel(it) }
    val jobs by media.jobs.collectAsStateWithLifecycle()
    val saveWithPermission = rememberTvSavePermissions()
    val extras = StreamsThemeExtras.current
    val context = LocalContext.current
    val playFocus = remember { FocusRequester() }
    val d = state.details

    Box(Modifier.fillMaxSize()) {
        TvDetailsBackdrop(d?.backdrop ?: d?.movie?.poster, d?.movie?.name ?: "")
        Column(
            Modifier.fillMaxWidth(0.62f).padding(start = 58.dp, top = 56.dp, end = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (d == null) {
                Text(if (state.loading) "Loading…" else state.error ?: "Movie not found.", style = MaterialTheme.typography.titleLarge)
                return@Column
            }
            LaunchedEffect(Unit) { runCatching { playFocus.requestFocus() } }
            TvTitleBlock(d.movie.poster, d.movie.name, listOfNotNull(d.releaseDate?.take(4), Texts.duration(d.durationSecs), Texts.rating(d.movie.rating)), d.genre)
            val resume = progress?.takeIf { it.positionMs > 10_000 && !it.isFinished }
            val download = media.jobFor(jobs, MediaKind.MOVIE, movieId)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.staggeredEnter(1)) {
                Button(
                    onClick = { Playback.start(context, vm.playRequest()) },
                    colors = tvPrimaryButtonColors(),
                    border = tvFocusBorder(),
                    modifier = Modifier.focusRequester(playFocus),
                ) { Text(if (resume != null) "▶  Resume ${PlayerActivity.formatTime(resume.positionMs)}" else "▶  Play") }
                OutlinedButton(onClick = vm::toggleFavorite) { Text(if (favorite) "♥  Favourite" else "♡  Add to favourites") }
                TvDownloadButton(download, onDownload = { saveWithPermission { media.downloadMovie(playlistId, movieId) } })
            }
            if (resume != null) {
                Box(Modifier.width(320.dp).height(4.dp).clip(MaterialTheme.shapes.extraSmall).background(Color.White.copy(alpha = 0.15f))) {
                    Box(Modifier.fillMaxWidth(resume.fraction).height(4.dp).background(extras.accentGradient))
                }
            }
            Column(Modifier.staggeredEnter(2), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                d.plot?.let { Text(it, style = MaterialTheme.typography.bodyLarge, maxLines = 5, overflow = TextOverflow.Ellipsis) }
                d.director?.let { Text("Director: $it", style = MaterialTheme.typography.bodySmall, color = extras.textSecondary, maxLines = 1) }
                d.cast?.let { Text("Cast: $it", style = MaterialTheme.typography.bodySmall, color = extras.textSecondary, maxLines = 2) }
            }
        }
    }
}

@Composable
fun TvSeriesDetailsScreen(playlistId: Long, seriesId: String) {
    val vm = graphViewModel(key = "series-$playlistId-$seriesId") { SeriesDetailsViewModel(it, playlistId, seriesId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val favorite by vm.isFavorite.collectAsStateWithLifecycle()
    val media = graphViewModel(key = "media") { MediaViewModel(it) }
    val jobs by media.jobs.collectAsStateWithLifecycle()
    val saveWithPermission = rememberTvSavePermissions()
    val extras = StreamsThemeExtras.current
    val context = LocalContext.current
    val series = state.details?.series
    val playFocus = remember { FocusRequester() }

    Box(Modifier.fillMaxSize()) {
        TvDetailsBackdrop(state.extras?.backdrop ?: series?.cover, series?.name ?: "")
        Row(Modifier.fillMaxSize().padding(start = 58.dp, top = 44.dp, end = 40.dp)) {
            Column(Modifier.weight(0.95f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                TvTitleBlock(
                    series?.cover,
                    series?.name ?: "Loading…",
                    listOfNotNull(series?.releaseDate?.take(4), Texts.rating(series?.rating), state.details?.seasons?.size?.takeIf { it > 0 }?.let { Texts.plural(it, "season") }),
                    state.extras?.genre ?: series?.genre,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.staggeredEnter(1)) {
                    state.nextUp?.let { next ->
                        LaunchedEffect(Unit) { runCatching { playFocus.requestFocus() } }
                        Button(
                            onClick = { Playback.start(context, vm.playRequest(next)) },
                            colors = tvPrimaryButtonColors(),
                            border = tvFocusBorder(),
                            modifier = Modifier.focusRequester(playFocus),
                        ) { Text("▶  ${if (state.progress.isEmpty()) "Play" else "Continue"} S${next.season} E${next.number}") }
                    }
                    OutlinedButton(onClick = vm::toggleFavorite) { Text(if (favorite) "♥  Favourite" else "♡  Add to favourites") }
                }
                (state.extras?.plot ?: series?.plot)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.staggeredEnter(2)) }
                if (state.refreshing) Text("Loading episodes…", color = extras.textSecondary)
                state.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = vm::reload) { Text("Retry") }
                }
            }
            Spacer(Modifier.width(32.dp))
            Column(Modifier.weight(1.05f).staggeredEnter(3)) {
                val seasons = state.details?.seasons.orEmpty()
                if (seasons.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                        items(seasons) { season ->
                            TvToggle("Season $season", selected = season == state.season, onClick = { vm.selectSeason(season) })
                        }
                    }
                }
                val density = androidx.compose.ui.platform.LocalDensity.current
                val episodeSize = remember(density) { with(density) { androidx.compose.ui.unit.IntSize(128.dp.roundToPx(), 72.dp.roundToPx()) } }
                val episodeFallback = series?.cover ?: state.extras?.backdrop
                LaunchedEffect(state.episodesInSeason) {
                    val loader = coil3.SingletonImageLoader.get(context)
                    state.episodesInSeason.take(14).mapNotNull { it.image }.filter { it.isNotBlank() }.forEach { url ->
                        loader.enqueue(coil3.request.ImageRequest.Builder(context).data(url).size(episodeSize.width, episodeSize.height).build())
                    }
                }
                LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                    items(state.episodesInSeason, key = { it.id }) { episode ->
                        val p = state.progress[episode.id]
                        val download = media.jobFor(jobs, MediaKind.EPISODE, episode.id)
                        val isNext = episode.id == state.nextUp?.id
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ListItem(
                                selected = isNext,
                                onClick = { Playback.start(context, vm.playRequest(episode)) },
                                modifier = Modifier.weight(1f),
                                overlineContent = { Text("EPISODE ${episode.number}" + if (isNext) "  ·  UP NEXT" else "", color = if (isNext) extras.focusRing else extras.textMuted) },
                                headlineContent = { Text(episode.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    val parts = listOfNotNull(
                                        Texts.duration(episode.durationSecs),
                                        p?.takeIf { it.durationMs > 0 }?.let { if (it.isFinished) "Watched" else "${(it.fraction * 100).toInt()}% watched" },
                                    )
                                    if (parts.isNotEmpty()) Text(parts.joinToString(" · "), color = extras.textSecondary)
                                },
                                leadingContent = {
                                    Box(Modifier.width(128.dp).aspectRatio(16f / 9f).clip(MaterialTheme.shapes.small)) {
                                        TvArtwork(episode.image, episode.title, Modifier.fillMaxSize(), decodeSize = episodeSize, fallbackUrl = episodeFallback)
                                        if (p != null && p.durationMs > 0) {
                                            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.Black.copy(alpha = 0.5f))) {
                                                Box(Modifier.fillMaxWidth(p.fraction).height(3.dp).background(extras.accentGradient))
                                            }
                                        }
                                    }
                                },
                                colors = tvListColors(),
                            )
                            TvDownloadButton(download, onDownload = { saveWithPermission { media.downloadEpisode(playlistId, episode.id) } })
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
