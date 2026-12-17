package top.iptv18.streams.tv.ui

import top.iptv18.streams.brand.Brand
import top.iptv18.streams.brand.logoRes

import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import top.iptv18.streams.core.player.Playback
import top.iptv18.streams.feature.catalog.LocalAppGraph
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import top.iptv18.streams.core.player.PlayerHooks
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.tv.material3.Text
import top.iptv18.streams.core.designsystem.StreamsMotion
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.feature.catalog.RootState
import top.iptv18.streams.feature.catalog.RootViewModel
import top.iptv18.streams.feature.catalog.graphViewModel

private object TvRoutes {
    const val HOME = "browse/{section}"
    fun browse(section: TvSection) = "browse/${section.name}"
    const val ADD = "add"
    const val MOVIE = "movie/{pid}/{id}"
    const val SERIES = "series/{pid}/{id}"
    fun movie(pid: Long, id: String) = "movie/$pid/${Uri.encode(id)}"
    fun series(pid: Long, id: String) = "series/$pid/${Uri.encode(id)}"
}

/** Space kept free at the left and right screen edges on TV (overscan). */
internal val TV_SAFE_INSET = 20.dp

@Composable
fun TvRoot() {
    val root = graphViewModel { RootViewModel(it) }
    val state by root.state.collectAsStateWithLifecycle()
    // Start animation (each opening of the app): it covers the loading, while the last channel opens in the
    // background; the channel then starts full screen as the animation leaves.
    var intro by rememberSaveable { mutableStateOf(top.iptv18.streams.feature.catalog.BrandIntro.takePending()) }
    val introScope = androidx.compose.runtime.rememberCoroutineScope()
    val lastChannel = remember { IntroChannel() }
    val introContext = LocalContext.current
    Box(Modifier.fillMaxSize()) {
    // TV safe area: many TVs crop 2.5–5% of each edge (overscan), so every screen keeps its content a little in from
    // the left and right edges (the background still fills the screen).
    Box(Modifier.fillMaxSize().background(StreamsThemeExtras.current.surfaces.background).padding(horizontal = TV_SAFE_INSET)) {
        when (val s = state) {
            RootState.Loading -> Text("Loading…", modifier = Modifier.align(Alignment.Center))
            RootState.NoPlaylists -> TvOnboardingScreen(firstRun = true, onDone = {}, onCancel = null)
            is RootState.Ready -> {
                val nav = rememberNavController()
                // A section asked for while the main screen is open (it keeps its own section state).
                var sectionRequest by remember { mutableStateOf<TvSection?>(null) }
                // The player's Settings / Multiview / guide buttons open those sections here.
                LaunchedEffect(nav) {
                    PlayerHooks.requests.collect { destination ->
                        val section = when (destination) {
                            PlayerHooks.Destination.SETTINGS -> TvSection.SETTINGS
                            PlayerHooks.Destination.MULTIVIEW -> TvSection.MULTI
                            PlayerHooks.Destination.DOWNLOADS -> TvSection.DOWNLOADS
                            PlayerHooks.Destination.GUIDE, PlayerHooks.Destination.ADD_PLAYLIST -> TvSection.LIVE
                            PlayerHooks.Destination.SERIES -> null
                            PlayerHooks.Destination.SEARCH -> TvSection.SEARCH
                            PlayerHooks.Destination.MOVIES -> TvSection.MOVIES
                            PlayerHooks.Destination.SHOWS -> TvSection.SERIES
                            PlayerHooks.Destination.MYLIST -> TvSection.MYLIST
                        }
                        if (nav.currentDestination?.route != TvRoutes.HOME) nav.popBackStack(TvRoutes.HOME, inclusive = false)
                        if (section != null) sectionRequest = section
                        if (destination == PlayerHooks.Destination.ADD_PLAYLIST) nav.navigate(TvRoutes.ADD)
                        if (destination == PlayerHooks.Destination.SERIES) PlayerHooks.pendingSeries?.let { (pid, id) -> nav.navigate(TvRoutes.series(pid, id)) }
                        PlayerHooks.consumed()
                    }
                }
                // On launch, play the last watched channel full screen (Back then shows the guide).
                // Settings › General › Turn on last channel on app start.
                val context = LocalContext.current
                val graph = LocalAppGraph.current

                LaunchedEffect(s.playlist.id, s.needsFirstSync) {
                    // Every opening of the app (a new main screen), not only the first since the device started.
                    if (top.iptv18.streams.core.player.LastChannelStart.done || s.needsFirstSync) return@LaunchedEffect
                    top.iptv18.streams.core.player.LastChannelStart.done = true
                    if (intro) {
                        // The start animation is on screen: open the channel now, show it when the animation ends.
                        lastChannel.job = introScope.launch {
                            val p = top.iptv18.streams.core.player.LastChannelStart.prepare(context)
                            if (lastChannel.abandoned) p?.release() else lastChannel.prepared = p
                        }
                    } else {
                        top.iptv18.streams.core.player.LastChannelStart.start(context)
                    }
                }                // Programme reminders set in the guide.
                top.iptv18.streams.core.player.ReminderPopupHost(onWatch = { request ->
                    if (request.kind == top.iptv18.streams.core.model.ContentKind.SERIES) nav.navigate(TvRoutes.series(request.playlistId, request.itemId))
                    else Playback.start(context, request)
                })
                NavHost(
                    navController = nav,
                    // TV opens straight on the guide.
                    startDestination = TvRoutes.HOME,
                    enterTransition = { fadeIn(tween(140, easing = StreamsMotion.Standard)) },
                    exitTransition = { fadeOut(tween(110)) },
                    popEnterTransition = { fadeIn(tween(140, easing = StreamsMotion.Standard)) },
                    popExitTransition = { fadeOut(tween(110)) },
                ) {
                    composable(
                        TvRoutes.HOME,
                        arguments = listOf(navArgument("section") { type = NavType.StringType; defaultValue = TvSection.LIVE.name }),
                    ) { e ->
                        val section = e.arguments?.getString("section")?.let { runCatching { TvSection.valueOf(it) }.getOrNull() } ?: TvSection.LIVE
                        TvHomeScreen(
                            initialSection = section,
                            requestedSection = sectionRequest,
                            onSectionRequestHandled = { sectionRequest = null },
                            state = s,
                            onRefresh = root::refresh,
                            onOpenMovie = { nav.navigate(TvRoutes.movie(it.playlistId, it.id)) },
                            onOpenSeries = { nav.navigate(TvRoutes.series(it.playlistId, it.id)) },
                            onAddPlaylist = { nav.navigate(TvRoutes.ADD) },
                        )
                    }
                    composable(TvRoutes.ADD) {
                        TvOnboardingScreen(firstRun = false, onDone = { nav.popBackStack() }, onCancel = { nav.popBackStack() })
                    }
                    composable(
                        TvRoutes.MOVIE,
                        arguments = listOf(navArgument("pid") { type = NavType.LongType }, navArgument("id") { type = NavType.StringType }),
                    ) { e ->
                        TvMovieDetailsScreen(e.arguments!!.getLong("pid"), e.arguments!!.getString("id")!!)
                    }
                    composable(
                        TvRoutes.SERIES,
                        arguments = listOf(navArgument("pid") { type = NavType.LongType }, navArgument("id") { type = NavType.StringType }),
                    ) { e ->
                        TvSeriesDetailsScreen(e.arguments!!.getLong("pid"), e.arguments!!.getString("id")!!)
                    }
                }
            }
        }
    }
    if (intro) {
        top.iptv18.streams.feature.catalog.BrandIntro(
            logoImage = androidx.compose.ui.res.painterResource(Brand.logoRes),
            name = top.iptv18.streams.brand.Brand.DISPLAY_NAME,
            tagline = top.iptv18.streams.brand.Brand.TAGLINE,
            tv = true,
            onContentGone = {
                // The animation has left: the last channel starts full screen (its stream is already open), and the
                // background stays until the player covers it.
                lastChannel.abandoned = true
                val prepared = lastChannel.prepared
                lastChannel.prepared = null
                val stillOpening = lastChannel.job?.isActive == true
                when {
                    // Something else is already playing full screen (for example a tapped reminder).
                    top.iptv18.streams.core.player.PlayerHandoff.fullPlayerOpen.value -> {
                        prepared?.release()
                        lastChannel.job?.cancel()
                        0L
                    }
                    prepared != null -> {
                        top.iptv18.streams.core.player.LastChannelStart.play(introContext, prepared)
                        900L
                    }
                    stillOpening -> {
                        // A slow provider: start it the usual way (the player shows its own progress).
                        lastChannel.job?.cancel()
                        introScope.launch { top.iptv18.streams.core.player.LastChannelStart.start(introContext) }
                        900L
                    }
                    else -> 0L
                }
            },
            onFinished = { intro = false },
        )
    }
    }
}

/** The last channel being opened during the start animation (see [TvRoot]). Main thread only. */
private class IntroChannel {
    var job: kotlinx.coroutines.Job? = null
    var prepared: top.iptv18.streams.core.player.LastChannelStart.Prepared? = null
    /** The animation has ended: a channel that finishes opening now is closed again. */
    var abandoned = false
}
