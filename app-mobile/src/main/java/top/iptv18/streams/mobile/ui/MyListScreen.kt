package top.iptv18.streams.mobile.ui

import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.Movie
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.Series
import top.iptv18.streams.core.player.Playback
import top.iptv18.streams.feature.catalog.MyListViewModel
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.graphViewModel

/** My list (phone): favourite channels and the movies and shows added to My list, from every playlist. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyListScreen(onBack: () -> Unit, onOpenMovie: (Movie) -> Unit, onOpenSeries: (Series) -> Unit) {
    val vm = graphViewModel { MyListViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var channelMenu by remember { mutableStateOf<Channel?>(null) }
    var vodMenu by remember { mutableStateOf<Pair<ContentKind, Triple<Long, String, String>>?>(null) }
    val play: (Channel) -> Unit = { c -> Playback.start(context, PlaybackRequest(c.playlistId, ContentKind.LIVE, c.id, contextId = CategoryIds.FAVORITES)) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My list") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
            )
        },
    ) { padding ->
        when {
            state.loading -> Unit
            state.isEmpty -> EmptyMessage("Your list is empty", "Long-press a channel, movie or show and choose Add to My list.", Modifier.padding(padding))
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
                if (state.channels.isNotEmpty()) {
                    item { SectionTitle("Channels") }
                    items(state.channels, key = { "c${it.playlistId}/${it.id}" }) { c ->
                        Row(
                            Modifier.fillMaxWidth().combinedClickable(onClick = { play(c) }, onLongClick = { channelMenu = c }).padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LogoBadge(c.logo, c.name, 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(c.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (state.movies.isNotEmpty()) {
                    item { SectionTitle("Movies") }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.movies, key = { "m${it.playlistId}/${it.id}" }) { m ->
                                Column(Modifier.width(112.dp)) {
                                    PosterCard(m.name, m.poster, Texts.rating(m.rating), false, onLongClick = { vodMenu = ContentKind.MOVIE to Triple(m.playlistId, m.id, m.name) }) { onOpenMovie(m) }
                                }
                            }
                        }
                    }
                }
                if (state.series.isNotEmpty()) {
                    item { SectionTitle("Series") }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.series, key = { "s${it.playlistId}/${it.id}" }) { s ->
                                Column(Modifier.width(112.dp)) {
                                    PosterCard(s.name, s.cover, s.genre, false, onLongClick = { vodMenu = ContentKind.SERIES to Triple(s.playlistId, s.id, s.name) }) { onOpenSeries(s) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    channelMenu?.let { c -> ChannelOptionsSheet(c, onWatch = { play(c) }, onDismiss = { channelMenu = null }) }
    vodMenu?.let { (kind, item) -> VodOptionsSheet(item.first, item.second, item.third, kind, onDismiss = { vodMenu = null }) }
}