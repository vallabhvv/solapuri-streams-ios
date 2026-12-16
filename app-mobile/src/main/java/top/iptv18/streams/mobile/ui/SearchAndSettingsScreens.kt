package top.iptv18.streams.mobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.Movie
import top.iptv18.streams.core.model.Series
import top.iptv18.streams.core.player.Playback
import top.iptv18.streams.feature.catalog.SearchViewModel
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.graphViewModel

@Composable
fun SearchScreen(onOpenMovie: (Movie) -> Unit, onOpenSeries: (Series) -> Unit) {
    val vm = graphViewModel { SearchViewModel(it) }
    val query by vm.queryText.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val extras = StreamsThemeExtras.current
    val context = LocalContext.current
    val results = state.results

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = vm::setQuery,
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            placeholder = { Text("Channels, movies, series") },
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        )
        var channelMenu by remember { mutableStateOf<top.iptv18.streams.core.model.Channel?>(null) }
        var vodMenu by remember { mutableStateOf<Pair<top.iptv18.streams.core.model.ContentKind, Triple<Long, String, String>>?>(null) }
        when {
            query.trim().length < 2 -> EmptyMessage("Search your playlists", "Type at least 2 letters.")
            results == null -> Unit
            state.byPlaylist.isEmpty() -> EmptyMessage("No results for \"${query.trim()}\"")
            else -> {
                // Each section: a chip per playlist that has results in it; the chosen playlist's results below.
                val all = state.byPlaylist
                val channelLists = all.filter { it.second.channels.isNotEmpty() }
                val movieLists = all.filter { it.second.movies.isNotEmpty() }
                val seriesLists = all.filter { it.second.series.isNotEmpty() }
                var channelPick by remember(state.query) { mutableStateOf<Long?>(null) }
                var moviePick by remember(state.query) { mutableStateOf<Long?>(null) }
                var seriesPick by remember(state.query) { mutableStateOf<Long?>(null) }
                val channels = (channelLists.firstOrNull { it.first.id == channelPick } ?: channelLists.firstOrNull())?.second?.channels.orEmpty()
                val movies = (movieLists.firstOrNull { it.first.id == moviePick } ?: movieLists.firstOrNull())?.second?.movies.orEmpty()
                val series = (seriesLists.firstOrNull { it.first.id == seriesPick } ?: seriesLists.firstOrNull())?.second?.series.orEmpty()
                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (channels.isNotEmpty()) {
                        item { SectionTitle("Channels") }
                        item { PlaylistChips(channelLists.map { it.first }, channelPick ?: channelLists.first().first.id) { channelPick = it } }
                        items(channels, key = { "c${it.playlistId}/${it.id}" }) { channel ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(onClick = { Playback.start(context, vm.playRequest(channel)) }, onLongClick = { channelMenu = channel })
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LogoBadge(channel.logo, channel.name, 40.dp)
                                Spacer(Modifier.width(12.dp))
                                Text(channel.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (movies.isNotEmpty()) {
                        item { SectionTitle("Movies") }
                        item { PlaylistChips(movieLists.map { it.first }, moviePick ?: movieLists.first().first.id) { moviePick = it } }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(movies, key = { "m${it.playlistId}/${it.id}" }) { movie ->
                                    Column(Modifier.width(112.dp)) {
                                        PosterCard(movie.name, movie.poster, Texts.rating(movie.rating), false, onLongClick = { vodMenu = top.iptv18.streams.core.model.ContentKind.MOVIE to Triple(movie.playlistId, movie.id, movie.name) }) { onOpenMovie(movie) }
                                    }
                                }
                            }
                        }
                    }
                    if (series.isNotEmpty()) {
                        item { SectionTitle("Series") }
                        item { PlaylistChips(seriesLists.map { it.first }, seriesPick ?: seriesLists.first().first.id) { seriesPick = it } }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(series, key = { "s${it.playlistId}/${it.id}" }) { s ->
                                    Column(Modifier.width(112.dp)) {
                                        PosterCard(s.name, s.cover, s.genre, false, onLongClick = { vodMenu = top.iptv18.streams.core.model.ContentKind.SERIES to Triple(s.playlistId, s.id, s.name) }) { onOpenSeries(s) }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Text(
                            "Showing up to 40 results per section and playlist. Long-press for options. Locked categories are hidden until unlocked.",
                            style = MaterialTheme.typography.labelSmall,
                            color = extras.textMuted,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }
        channelMenu?.let { c -> ChannelOptionsSheet(c, onWatch = { Playback.start(context, vm.playRequest(c)) }, onDismiss = { channelMenu = null }) }
        vodMenu?.let { (kind, item) -> VodOptionsSheet(item.first, item.second, item.third, kind, onDismiss = { vodMenu = null }) }
    }
}

/** One chip per playlist with results (search across playlists). */
@Composable
private fun PlaylistChips(playlists: List<top.iptv18.streams.core.model.Playlist>, selected: Long, onPick: (Long) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
        items(playlists, key = { it.id }) { p ->
            androidx.compose.material3.FilterChip(selected = p.id == selected, onClick = { onPick(p.id) }, label = { Text(p.name) })
        }
    }
}
@Composable
internal fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp))
}
