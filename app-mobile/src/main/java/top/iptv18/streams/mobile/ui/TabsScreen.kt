package top.iptv18.streams.mobile.ui

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.designsystem.StreamsIcons
import top.iptv18.streams.core.model.Movie
import top.iptv18.streams.core.model.Series
import top.iptv18.streams.core.model.SyncState
import top.iptv18.streams.feature.catalog.LiveViewModel
import top.iptv18.streams.feature.catalog.MoviesViewModel
import top.iptv18.streams.feature.catalog.RootState
import top.iptv18.streams.feature.catalog.SeriesViewModel
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.graphViewModel

enum class Tab(val label: String, val icon: ImageVector) {
    LIVE("Live TV", top.iptv18.streams.core.designsystem.StreamsLineIcons.Tv),
    MOVIES("Movies", top.iptv18.streams.core.designsystem.StreamsLineIcons.Film),
    SERIES("Series", top.iptv18.streams.core.designsystem.StreamsLineIcons.Library),
    SEARCH("Search", top.iptv18.streams.core.designsystem.StreamsLineIcons.Search),
    SETTINGS("Settings", top.iptv18.streams.core.designsystem.StreamsLineIcons.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabsScreen(
    initialTab: Tab,
    onHome: () -> Unit,
    state: RootState.Ready,
    onRefresh: () -> Unit,
    onOpenMovie: (Movie) -> Unit,
    onOpenSeries: (Series) -> Unit,
    onAddPlaylist: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenParental: () -> Unit,
    onOpenMulti: () -> Unit,
    requestedTab: Tab? = null,
    onTabRequestHandled: () -> Unit = {},
    /** Landscape and wide screens: Live TV opens as the TV guide instead. */
    onLiveAsGuide: () -> Unit = {},
) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            tab = requestedTab
            onTabRequestHandled()
        }
    }
    val extras = StreamsThemeExtras.current
    // ViewModels live as long as the tabs destination, so switching tabs keeps scroll and category.
    val live = graphViewModel { LiveViewModel(it) }
    val movies = graphViewModel { MoviesViewModel(it) }
    val series = graphViewModel { SeriesViewModel(it) }
    // Side rail in landscape and on wide screens (tablets), where a bottom bar would waste scarce height.
    val config = LocalConfiguration.current
    val useRail = config.screenWidthDp >= 600 || config.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Landscape and wide screens: Live TV is the TV guide (laid out like the TV app), so the guide replaces this screen.
    if (useRail && tab == Tab.LIVE && !state.needsFirstSync) {
        LaunchedEffect(Unit) { onLiveAsGuide() }
        Box(Modifier.fillMaxSize().background(extras.surfaces.background))
        return
    }
    Row(Modifier.fillMaxSize().background(extras.surfaces.background)) {
        if (useRail) {
            // The rail runs the full height beside the top bar, which leaves the content more room.
            StreamsNavigationRail(
                items = Tab.entries.map { NavItem(it.label, it.icon) },
                selected = tab.ordinal,
                onSelect = { tab = Tab.entries[it] },
                modifier = Modifier.background(extras.surfaces.container).windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing.only(androidx.compose.foundation.layout.WindowInsetsSides.Start + androidx.compose.foundation.layout.WindowInsetsSides.Vertical)),
            )
        }
        TabsScaffold(state, tab, useRail, live, movies, series, onRefresh, onOpenMovie, onOpenSeries, onAddPlaylist, onOpenGuide, onOpenParental, onOpenMulti, onSelectTab = { tab = it }, onHome = onHome, modifier = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabsScaffold(
    state: RootState.Ready,
    tab: Tab,
    useRail: Boolean,
    live: LiveViewModel,
    movies: MoviesViewModel,
    series: SeriesViewModel,
    onRefresh: () -> Unit,
    onOpenMovie: (Movie) -> Unit,
    onOpenSeries: (Series) -> Unit,
    onAddPlaylist: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenParental: () -> Unit,
    onOpenMulti: () -> Unit,
    onSelectTab: (Tab) -> Unit,
    onHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = StreamsThemeExtras.current
    Scaffold(
        modifier = modifier,
        containerColor = extras.surfaces.background,
        topBar = {
            StreamsTopBar(
                title = tab.label,
                subtitle = state.playlist.name,
                navigationIcon = top.iptv18.streams.core.designsystem.StreamsLineIcons.Home,
                navigationDescription = "Home",
                onNavigation = onHome,
                // Landscape phones: Movies and Series get a slimmer bar so more posters fit.
                dense = useRail && LocalConfiguration.current.screenHeightDp < 500 && (tab == Tab.MOVIES || tab == Tab.SERIES),
                modifier = Modifier.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBars),
            ) {
                // Same actions as before; the refresh button fades instead of jumping while a sync runs.
                if (tab == Tab.LIVE) {
                    BarIconButton(top.iptv18.streams.core.designsystem.StreamsLineIcons.Grid, "Multi-screen", onOpenMulti)
                    BarIconButton(top.iptv18.streams.core.designsystem.StreamsLineIcons.Calendar, "TV Guide", onOpenGuide)
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.sync !is SyncState.Running,
                    enter = androidx.compose.animation.fadeIn(),
                    exit = androidx.compose.animation.fadeOut(),
                ) {
                    BarIconButton(top.iptv18.streams.core.designsystem.StreamsLineIcons.Refresh, "Update playlist", onRefresh)
                }
            }
        },
        bottomBar = {
            if (!useRail) {
                StreamsNavigationBar(
                    items = Tab.entries.map { NavItem(it.label, it.icon) },
                    selected = tab.ordinal,
                    onSelect = { onSelectTab(Tab.entries[it]) },
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            TabContent(state, tab, live, movies, series, onRefresh, onOpenMovie, onOpenSeries, onAddPlaylist, onOpenParental)
        }
    }
}

@Composable
private fun TabContent(
    state: RootState.Ready,
    tab: Tab,
    live: LiveViewModel,
    movies: MoviesViewModel,
    series: SeriesViewModel,
    onRefresh: () -> Unit,
    onOpenMovie: (Movie) -> Unit,
    onOpenSeries: (Series) -> Unit,
    onAddPlaylist: () -> Unit,
    onOpenParental: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        SyncBanner(state.sync, onRetry = onRefresh)
        if (state.needsFirstSync && tab != Tab.SETTINGS) {
            EmptyMessage(
                title = if (state.sync is SyncState.Failed) "The playlist could not be imported" else "Importing your playlist…",
                body = Texts.sync(state.sync).ifEmpty { null },
            )
            return@Column
        }
        when (tab) {
            Tab.LIVE -> LiveScreen(live)
            Tab.MOVIES -> MoviesScreen(movies, onOpenMovie)
            Tab.SERIES -> SeriesScreen(series, onOpenSeries)
            Tab.SEARCH -> SearchScreen(onOpenMovie, onOpenSeries)
            Tab.SETTINGS -> SettingsScreen(onAddPlaylist, onOpenParental)
        }
    }
}
