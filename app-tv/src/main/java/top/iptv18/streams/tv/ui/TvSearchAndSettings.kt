package top.iptv18.streams.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Notifications
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import top.iptv18.streams.brand.Brand
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.Movie
import top.iptv18.streams.core.model.PlaylistType
import top.iptv18.streams.core.model.Series
import top.iptv18.streams.core.model.StreamFormat
import top.iptv18.streams.core.model.SyncState
import top.iptv18.streams.core.player.OpenSourceNotices
import top.iptv18.streams.core.player.Playback
import top.iptv18.streams.feature.catalog.SearchViewModel
import top.iptv18.streams.feature.catalog.SettingsViewModel
import top.iptv18.streams.feature.catalog.ParentalViewModel
import top.iptv18.streams.feature.catalog.PinDialog
import top.iptv18.streams.feature.catalog.PinSetupDialog
import top.iptv18.streams.feature.catalog.PinSetupMode
import top.iptv18.streams.core.model.EpgState
import top.iptv18.streams.core.model.PlayerMode
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import android.widget.Toast
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.graphViewModel
import top.iptv18.streams.tv.BuildConfig

@Composable
fun TvSearchScreen(onOpenMovie: (Movie) -> Unit, onOpenSeries: (Series) -> Unit) {
    val vm = graphViewModel { SearchViewModel(it) }
    val query by vm.queryText.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val extras = StreamsThemeExtras.current
    val results = state.results
    val prefs = remember { context.getSharedPreferences("tv_search", android.content.Context.MODE_PRIVATE) }
    var history by remember { mutableStateOf(prefs.getString("history", "").orEmpty().split('\n').filter { it.isNotBlank() }) }
    // Remember what was searched (most recent first, 12 at most) when a result is opened or Search is pressed.
    // Settings › Other › Search › Show search history.
    val showHistory = top.iptv18.streams.feature.catalog.LocalAppGraph.current.options.options.collectAsStateWithLifecycle().value
        .bool(top.iptv18.streams.core.data.Opt.SEARCH_HISTORY)
    val saveSearch: () -> Unit = {
        val q = query.trim()
        if (q.length >= 2 && showHistory) {
            history = (listOf(q) + history.filterNot { it.equals(q, ignoreCase = true) }).take(12)
            prefs.edit().putString("history", history.joinToString("\n")).apply()
        }
    }

    // Long press on a result: the same options as in Movies, Shows and the TV guide.
    val moviesVm = top.iptv18.streams.feature.catalog.graphViewModel { top.iptv18.streams.feature.catalog.MoviesViewModel(it) }
    val seriesVm = top.iptv18.streams.feature.catalog.graphViewModel { top.iptv18.streams.feature.catalog.SeriesViewModel(it) }
    var movieMenu by remember { mutableStateOf<Pair<Movie, androidx.compose.ui.geometry.Rect?>?>(null) }
    var seriesMenu by remember { mutableStateOf<Pair<Series, androidx.compose.ui.geometry.Rect?>?>(null) }
    var channelMenu by remember { mutableStateOf<Pair<top.iptv18.streams.core.model.Channel, androidx.compose.ui.geometry.Rect?>?>(null) }
    // Opening Search highlights the search box (not the buttons below it).
    val boxFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(320)
        runCatching { boxFocus.requestFocus() }
    }    // After choosing a history word (or the keyboard's Search key) the highlight goes to the first result.
    var focusFirst by remember { mutableStateOf(false) }
    val firstResult = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(focusFirst, state.results, state.query) {
        val r = state.results
        if (!focusFirst || state.query.trim() != query.trim() || r == null) return@LaunchedEffect
        kotlinx.coroutines.delay(120)
        if (state.byPlaylist.isNotEmpty()) runCatching { firstResult.requestFocus() } else runCatching { boxFocus.requestFocus() }
        focusFirst = false
    }
    // Settings › Other › Search › Stay on search screen when switching channels.
    val graphForSearch = top.iptv18.streams.feature.catalog.LocalAppGraph.current
    val playFromSearch: (top.iptv18.streams.core.model.Channel) -> Unit = { c ->
        top.iptv18.streams.core.player.PlayerHooks.returnToCaller = graphForSearch.options.options.value.bool(top.iptv18.streams.core.data.Opt.SEARCH_STAY)
        Playback.start(context, vm.playRequest(c))
    }
    // Voice search (when the device has a speech recogniser): the words become the search.
    val voiceIntent = remember {
        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Say a movie, show or channel")
    }
    val voiceAvailable = remember { context.packageManager.queryIntentActivities(voiceIntent, 0).isNotEmpty() }
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
        val words = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!words.isNullOrBlank()) {
            focusFirst = true
            vm.setQuery(words)
        }
    }
    // Settings › Other › Search › Prefer voice search: Search opens listening.
    LaunchedEffect(Unit) {
        if (voiceAvailable && graphForSearch.options.options.value.bool(top.iptv18.streams.core.data.Opt.SEARCH_VOICE)) {
            kotlinx.coroutines.delay(400)
            runCatching { voice.launch(voiceIntent) }
        }
    }


    Column(Modifier.fillMaxSize()) {
        // Only a finished search is remembered: the keyboard's Search key, or opening a result.
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
        val boxShape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
        if (voiceAvailable) {
            androidx.tv.material3.IconButton(onClick = { runCatching { voice.launch(voiceIntent) } }, modifier = Modifier.padding(end = 10.dp)) {
                androidx.tv.material3.Icon(top.iptv18.streams.core.designsystem.StreamsLineIcons.Mic, contentDescription = "Voice search", modifier = Modifier.size(22.dp))
            }
        }
        TvEditable(Modifier.fillMaxWidth(0.6f).focusRequester(boxFocus), shape = boxShape) { fieldModifier ->
            OutlinedTextField(
                value = query,
                onValueChange = vm::setQuery,
                singleLine = true,
                shape = boxShape,
                placeholder = { androidx.compose.material3.Text("Search movies, shows and channels", color = extras.textMuted) },
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.14f),
                    focusedBorderColor = extras.focusRing,
                    unfocusedContainerColor = extras.surfaces.containerLow,
                    focusedContainerColor = extras.surfaces.containerLow,
                ),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                    // Search key: remember the word, close the keyboard and move down to the results.
                    saveSearch()
                    keyboard?.hide()
                    focusFirst = true
                }),
                modifier = fieldModifier.fillMaxWidth(),
            )
        }
        }
        Spacer(Modifier.height(14.dp))
        when {
            query.trim().length < 2 -> if (history.isEmpty() || !showHistory) {
                TvEmpty("Search your playlist", "Press OK on the box above and type at least 2 letters.")
            } else {
                // Recent searches, like a set-top box: OK searches again.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Search history", style = MaterialTheme.typography.labelLarge, color = extras.textMuted, modifier = Modifier.weight(1f))
                    androidx.tv.material3.Button(onClick = { history = emptyList(); prefs.edit().remove("history").apply() }, colors = tvButtonColors(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)) { Text("Clear") }
                }
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.lazy.grid.LazyVerticalGrid(columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(2), modifier = Modifier.fillMaxWidth(0.6f)) {
                    items(history.size) { i ->
                        // Only the words searched before; OK searches them again.
                        ListItem(selected = false, onClick = { focusFirst = true; vm.setQuery(history[i]) }, headlineContent = { Text(history[i], style = MaterialTheme.typography.bodyMedium, maxLines = 1) }, colors = tvListColors())
                    }
                }
            }
            results == null -> Unit
            state.byPlaylist.isEmpty() -> TvEmpty("No results for \"${query.trim()}\"")
            // Movies first, then shows, then live channels; each with a pill per playlist that has results.
            else -> {
                val all = state.byPlaylist
                val moviePlaylists = all.filter { it.second.movies.isNotEmpty() }
                val seriesPlaylists = all.filter { it.second.series.isNotEmpty() }
                val channelPlaylists = all.filter { it.second.channels.isNotEmpty() }
                var moviePick by remember(state.query) { mutableStateOf<Long?>(null) }
                var seriesPick by remember(state.query) { mutableStateOf<Long?>(null) }
                var channelPick by remember(state.query) { mutableStateOf<Long?>(null) }
                val movies = (moviePlaylists.firstOrNull { it.first.id == moviePick } ?: moviePlaylists.firstOrNull())?.second?.movies.orEmpty()
                val series = (seriesPlaylists.firstOrNull { it.first.id == seriesPick } ?: seriesPlaylists.firstOrNull())?.second?.series.orEmpty()
                val channels = (channelPlaylists.firstOrNull { it.first.id == channelPick } ?: channelPlaylists.firstOrNull())?.second?.channels.orEmpty()
                LazyColumn(contentPadding = PaddingValues(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (movies.isNotEmpty()) {
                        item { SearchPills("Movies", moviePlaylists.map { it.first }, moviePick ?: moviePlaylists.first().first.id) { moviePick = it } }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                                items(movies, key = { "m${it.playlistId}/${it.id}" }) { m ->
                                    val coords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
                                    val first = m.id == movies.first().id
                                    TvPosterCard(
                                        m.name, m.poster, Texts.rating(m.rating), false,
                                        onClick = { saveSearch(); onOpenMovie(m) },
                                        onLongClick = { movieMenu = m to coords[0]?.takeIf { it.isAttached }?.boundsInWindow() },
                                        modifier = Modifier.width(96.dp).onGloballyPositioned { coords[0] = it }.then(if (first) Modifier.focusRequester(firstResult) else Modifier),
                                    )
                                }
                            }
                        }
                    }
                    if (series.isNotEmpty()) {
                        item { SearchPills("Shows", seriesPlaylists.map { it.first }, seriesPick ?: seriesPlaylists.first().first.id) { seriesPick = it } }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                                items(series, key = { "s${it.playlistId}/${it.id}" }) { s ->
                                    val coords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
                                    val first = movies.isEmpty() && s.id == series.first().id
                                    TvPosterCard(
                                        s.name, s.cover, s.genre, false,
                                        onClick = { saveSearch(); onOpenSeries(s) },
                                        onLongClick = { seriesMenu = s to coords[0]?.takeIf { it.isAttached }?.boundsInWindow() },
                                        modifier = Modifier.width(96.dp).onGloballyPositioned { coords[0] = it }.then(if (first) Modifier.focusRequester(firstResult) else Modifier),
                                    )
                                }
                            }
                        }
                    }
                    if (channels.isNotEmpty()) {
                        item { SearchPills("Channels", channelPlaylists.map { it.first }, channelPick ?: channelPlaylists.first().first.id) { channelPick = it } }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                                items(channels, key = { "c${it.playlistId}/${it.id}" }) { c ->
                                    val coords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
                                    val first = movies.isEmpty() && series.isEmpty() && c.id == channels.first().id
                                    Card(
                                        onClick = { saveSearch(); playFromSearch(c) },
                                        onLongClick = { channelMenu = c to coords[0]?.takeIf { it.isAttached }?.boundsInWindow() },
                                        modifier = Modifier.width(120.dp).height(76.dp).onGloballyPositioned { coords[0] = it }.then(if (first) Modifier.focusRequester(firstResult) else Modifier),
                                        colors = CardDefaults.colors(containerColor = extras.surfaces.containerLow, focusedContainerColor = extras.surfaces.containerHigh),
                                        scale = CardDefaults.scale(focusedScale = 1.04f),
                                    ) {
                                        Column(Modifier.padding(8.dp)) {
                                            TvLogo(c.logo, c.name, 30.dp)
                                            Spacer(Modifier.height(4.dp))
                                            Text(c.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    movieMenu?.let { (m, anchor) ->
        VodOptionsMenu(m.playlistId, m.id, m.name, top.iptv18.streams.core.model.ContentKind.MOVIE, anchor, onDismiss = { movieMenu = null }) { media -> media.downloadMovie(m.playlistId, m.id) }
    }
    seriesMenu?.let { (s, anchor) ->
        VodOptionsMenu(s.playlistId, s.id, s.name, top.iptv18.streams.core.model.ContentKind.SERIES, anchor, onDismiss = { seriesMenu = null }) { media -> media.downloadSeries(s.playlistId, s.id) }
    }
    channelMenu?.let { (c, anchor) -> ChannelOptionsMenu(c, anchor, onWatch = { saveSearch(); playFromSearch(c) }, onDismiss = { channelMenu = null }) }
}


/**
 * Long press on a channel outside the guide (search): Watch, Record until the programme ends, Set reminder for the
 * next programme, My list — the guide's own options for one channel.
 */
@Composable
internal fun ChannelOptionsMenu(channel: top.iptv18.streams.core.model.Channel, anchor: androidx.compose.ui.geometry.Rect?, onWatch: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val graph = top.iptv18.streams.feature.catalog.LocalAppGraph.current
    val media = top.iptv18.streams.feature.catalog.graphViewModel(key = "media") { top.iptv18.streams.feature.catalog.MediaViewModel(it) }
    val saveWithPermission = rememberTvSavePermissions()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val timeFormat = remember { android.text.format.DateFormat.getTimeFormat(context) }
    val favourites by remember(channel.playlistId) { graph.catalog.favoriteIds(channel.playlistId, top.iptv18.streams.core.model.ContentKind.LIVE) }.collectAsStateWithLifecycle(emptySet())
    var programmes by remember { mutableStateOf<List<top.iptv18.streams.core.model.Programme>>(emptyList()) }
    var remindFor by remember { mutableStateOf<top.iptv18.streams.core.model.Programme?>(null) }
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
        TvOptionsMenu(
            title = "Remind me",
            subtitle = "${r.title} · ${timeFormat.format(java.util.Date(r.startMs))}",
            items = listOf(0, 1, 2, 5, 10, 15, 30, 60).filter { it == 0 || r.startMs - it * 60_000L > now }.map { m ->
                TvMenuItem(if (m == 0) "When it starts" else "$m min before", androidx.compose.material.icons.Icons.Filled.Notifications) {
                    scope.launch { graph.reminders.set(channel.playlistId, channel.id, channel.name, r.title, r.startMs, m) }
                    Toast.makeText(context, "Reminder set for ${timeFormat.format(java.util.Date(r.startMs - m * 60_000L))}", Toast.LENGTH_SHORT).show()
                }
            },
            anchor = anchor,
            onDismiss = onDismiss,
        )
        return
    }
    val stopAt = current?.stopMs ?: (now + 60 * 60_000L)
    TvOptionsMenu(
        title = channel.name,
        subtitle = current?.let { "${it.title} · ${timeFormat.format(java.util.Date(it.startMs))}–${timeFormat.format(java.util.Date(it.stopMs))}" },
        items = buildList {
            add(TvMenuItem("Watch", androidx.compose.material.icons.Icons.Filled.PlayArrow, onClick = onWatch))
            add(TvMenuItem("Record until ${timeFormat.format(java.util.Date(stopAt))}", dot = top.iptv18.streams.core.designsystem.StreamsPalette.live) {
                saveWithPermission { media.recordLive(channel.playlistId, channel.id, stopAt, current?.title) }
            })
            if (next != null) add(TvMenuItem("Set reminder · ${timeFormat.format(java.util.Date(next.startMs))} ${next.title}", androidx.compose.material.icons.Icons.Filled.Notifications, keepOpen = true) { remindFor = next })
            add(TvMenuItem(if (channel.id in favourites) "Remove from My list" else "Add to My list", if (channel.id in favourites) androidx.compose.material.icons.Icons.Filled.Favorite else androidx.compose.material.icons.Icons.Filled.FavoriteBorder) {
                scope.launch { graph.catalog.toggleFavorite(channel.playlistId, top.iptv18.streams.core.model.ContentKind.LIVE, channel.id) }
            })
        },
        anchor = anchor,
        onDismiss = onDismiss,
    )
}
/**
 * A results section title with one pill per playlist that has results in it (search across playlists). Moving onto
 * a pill (or OK) shows that playlist's results.
 */
@Composable
private fun SearchPills(title: String, playlists: List<top.iptv18.streams.core.model.Playlist>, selected: Long, onPick: (Long) -> Unit) {
    val extras = StreamsThemeExtras.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, modifier = Modifier.width(96.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            items(playlists, key = { it.id }) { p ->
                val on = p.id == selected
                androidx.tv.material3.Surface(
                    onClick = { onPick(p.id) },
                    modifier = Modifier.height(30.dp).onFocusChanged { if (it.isFocused) onPick(p.id) },
                    shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(androidx.compose.foundation.shape.RoundedCornerShape(50)),
                    colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
                        containerColor = if (on) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f) else extras.surfaces.containerHigh,
                        contentColor = if (on) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White,
                        focusedContainerColor = TvFocusFill,
                        focusedContentColor = TvFocusText,
                    ),
                    border = androidx.tv.material3.ClickableSurfaceDefaults.border(
                        focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(2.dp, extras.focusRing), shape = androidx.compose.foundation.shape.RoundedCornerShape(50)),
                    ),
                    scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                ) {
                    Box(Modifier.padding(horizontal = 14.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Text(p.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        }
    }
}