package top.iptv18.streams.mobile.ui

import top.iptv18.streams.brand.Brand
import top.iptv18.streams.brand.logoRes

import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import top.iptv18.streams.core.designsystem.StreamsMotion
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.feature.catalog.RootState
import top.iptv18.streams.feature.catalog.RootViewModel
import top.iptv18.streams.feature.catalog.graphViewModel

object Routes {
    const val HOME = "home"
    const val TABS = "tabs/{tab}"
    fun tabs(tab: Tab) = "tabs/${tab.name}"
    const val ADD = "add"
    const val GUIDE = "guide"
    const val CATCHUP = "catchup"
    const val MYLIST = "mylist"
    const val DOWNLOADS = "downloads"
    const val PARENTAL = "parental"
    const val MULTI = "multi"
    const val MOVIE = "movie/{pid}/{id}"
    const val SERIES = "series/{pid}/{id}"
    fun movie(pid: Long, id: String) = "movie/$pid/${Uri.encode(id)}"
    fun series(pid: Long, id: String) = "series/$pid/${Uri.encode(id)}"
}

@Composable
fun MobileRoot() {
    val root = graphViewModel { RootViewModel(it) }
    val state by root.state.collectAsStateWithLifecycle()
    val background = StreamsThemeExtras.current.surfaces.background

    // Start animation with the logo, name and tagline (each opening of the app; it also covers the loading).
    var intro by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(top.iptv18.streams.feature.catalog.BrandIntro.takePending()) }

    Box(Modifier.fillMaxSize().background(background)) {
        when (val s = state) {
            RootState.Loading -> if (!intro) CircularProgressIndicator(Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.primary)
            RootState.NoPlaylists -> OnboardingScreen(firstRun = true, onDone = {}, onCancel = null)
            is RootState.Ready -> MainNavigation(s, root)
        }
        if (intro) {
            top.iptv18.streams.feature.catalog.BrandIntro(
                logoImage = androidx.compose.ui.res.painterResource(Brand.logoRes),
                name = top.iptv18.streams.brand.Brand.DISPLAY_NAME,
                tagline = top.iptv18.streams.brand.Brand.TAGLINE,
                tv = false,
                onContentGone = { 0L },
                onFinished = { intro = false },
            )
        }
    }
}

@Composable
private fun MainNavigation(state: RootState.Ready, root: RootViewModel) {
    val nav = rememberNavController()
    // A tab asked for while the tabs screen is already open (it keeps its own tab state).
    var tabRequest by remember { mutableStateOf<Tab?>(null) }
    // Landscape (and wide screens): Live TV is the TV guide, laid out like the TV app.
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val liveIsGuide = config.screenWidthDp >= 600 || config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val liveIsGuideNow by androidx.compose.runtime.rememberUpdatedState(liveIsGuide)
    // The guide on screen stands for Live TV (opened as Live TV in landscape), not the TV Guide shortcut: turning
    // the phone back to portrait then returns to Live TV.
    var guideAsLive by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // The player's Settings and Multiview buttons open these screens here (the stream continues in
    // picture-in-picture when it can).
    LaunchedEffect(nav) {
        PlayerHooks.requests.collect { destination ->
            when (destination) {
                PlayerHooks.Destination.SETTINGS ->
                    if (nav.currentDestination?.route == Routes.TABS) tabRequest = Tab.SETTINGS
                    else nav.navigate(Routes.tabs(Tab.SETTINGS)) { launchSingleTop = true }
                PlayerHooks.Destination.MULTIVIEW -> nav.navigate(Routes.MULTI) { launchSingleTop = true }
                PlayerHooks.Destination.DOWNLOADS -> nav.navigate(Routes.DOWNLOADS) { launchSingleTop = true }
                PlayerHooks.Destination.GUIDE -> {
                    guideAsLive = liveIsGuideNow
                    nav.navigate(Routes.GUIDE) { launchSingleTop = true }
                }
                PlayerHooks.Destination.ADD_PLAYLIST -> nav.navigate(Routes.ADD) { launchSingleTop = true }
                PlayerHooks.Destination.SERIES -> PlayerHooks.pendingSeries?.let { (pid, id) -> nav.navigate(Routes.series(pid, id)) }
                PlayerHooks.Destination.SEARCH -> nav.navigate(Routes.tabs(Tab.SEARCH)) { launchSingleTop = true }
                PlayerHooks.Destination.MOVIES -> nav.navigate(Routes.tabs(Tab.MOVIES)) { launchSingleTop = true }
                PlayerHooks.Destination.SHOWS -> nav.navigate(Routes.tabs(Tab.SERIES)) { launchSingleTop = true }
                PlayerHooks.Destination.MYLIST -> nav.navigate(Routes.MYLIST) { launchSingleTop = true }
            }
            PlayerHooks.consumed()
        }
    }
    // Phones open on Home after the app was closed completely (the last channel does not start by itself).
    // Back from the player on a live channel: Live TV opens its group with the channel highlighted.
    LaunchedEffect(nav) {
        PlayerHooks.returnTo.collect { target ->
            if (target != null && target.fresh && liveIsGuideNow) {
                // Landscape: back to the TV guide (it stays on screen when the channel was opened from it).
                if (nav.currentDestination?.route != Routes.GUIDE) {
                    guideAsLive = true
                    nav.navigate(Routes.GUIDE) { launchSingleTop = true }
                }
            } else if (target != null && target.fresh && nav.currentDestination?.route?.startsWith("tabs") != true) {
                tabRequest = Tab.LIVE
                nav.navigate(Routes.tabs(Tab.LIVE)) { launchSingleTop = true }
            } else if (target != null && target.fresh) {
                tabRequest = Tab.LIVE
            }
        }
    }
    // Programme and "watch later" reminders: a pop-up while the app is open.
    val reminderContext = androidx.compose.ui.platform.LocalContext.current
    top.iptv18.streams.core.player.ReminderPopupHost(onWatch = { request ->
        if (request.kind == top.iptv18.streams.core.model.ContentKind.SERIES) nav.navigate(Routes.series(request.playlistId, request.itemId))
        else top.iptv18.streams.core.player.Playback.start(reminderContext, request)
    })
    val routeFor: (HomeDestination) -> String = { destination ->
        if (destination == HomeDestination.LIVE || destination == HomeDestination.GUIDE) guideAsLive = destination == HomeDestination.LIVE && liveIsGuide
        when (destination) {
            HomeDestination.LIVE -> if (liveIsGuide) Routes.GUIDE else Routes.tabs(Tab.LIVE)
            HomeDestination.MOVIES -> Routes.tabs(Tab.MOVIES)
            HomeDestination.SERIES -> Routes.tabs(Tab.SERIES)
            HomeDestination.SEARCH -> Routes.tabs(Tab.SEARCH)
            HomeDestination.SETTINGS -> Routes.tabs(Tab.SETTINGS)
            // Catch-up lives in the guide for now (past programmes marked ⟲); a dedicated screen follows.
            HomeDestination.GUIDE -> Routes.GUIDE
            HomeDestination.CATCH_UP -> Routes.CATCHUP
            HomeDestination.DOWNLOADS -> Routes.DOWNLOADS
            HomeDestination.MULTI -> Routes.MULTI
            HomeDestination.ADD_PLAYLIST -> Routes.ADD
            HomeDestination.MYLIST -> Routes.MYLIST
        }
    }
    NavHost(
        navController = nav,
        startDestination = Routes.HOME,
        // Screens slide and fade with the brand easing instead of the default cross-fade.
        enterTransition = { fadeIn(tween(StreamsMotion.MEDIUM, easing = StreamsMotion.Standard)) + slideInHorizontally(tween(StreamsMotion.MEDIUM, easing = StreamsMotion.Standard)) { it / 6 } },
        exitTransition = { fadeOut(tween(StreamsMotion.FAST)) + scaleOut(tween(StreamsMotion.MEDIUM), targetScale = 0.96f) },
        popEnterTransition = { fadeIn(tween(StreamsMotion.MEDIUM, easing = StreamsMotion.Standard)) + scaleIn(tween(StreamsMotion.MEDIUM, easing = StreamsMotion.Standard), initialScale = 0.96f) },
        popExitTransition = { fadeOut(tween(StreamsMotion.FAST)) + slideOutHorizontally(tween(StreamsMotion.MEDIUM, easing = StreamsMotion.Standard)) { it / 6 } },
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                onOpen = { destination -> nav.navigate(routeFor(destination)) },
                updateBubble = { UpdateBubble(it) },
                onOpenDetails = { item ->
                    val showId = item.parentId
                    if (item.kind == top.iptv18.streams.core.model.ContentKind.EPISODE) {
                        if (showId != null) nav.navigate(Routes.series(item.playlistId, showId))
                    } else {
                        nav.navigate(Routes.movie(item.playlistId, item.itemId))
                    }
                },
            )
        }
        composable(Routes.TABS, arguments = listOf(navArgument("tab") { type = NavType.StringType })) { entry ->
            val initialTab = entry.arguments?.getString("tab")?.let { runCatching { Tab.valueOf(it) }.getOrNull() } ?: Tab.LIVE
            TabsScreen(
                initialTab = initialTab,
                requestedTab = tabRequest,
                onTabRequestHandled = { tabRequest = null },
                onHome = { nav.popBackStack(Routes.HOME, inclusive = false) },
                state = state,
                onRefresh = root::refresh,
                onOpenMovie = { nav.navigate(Routes.movie(it.playlistId, it.id)) },
                onOpenSeries = { nav.navigate(Routes.series(it.playlistId, it.id)) },
                onAddPlaylist = { nav.navigate(Routes.ADD) },
                onOpenGuide = {
                    guideAsLive = false
                    nav.navigate(Routes.GUIDE)
                },
                onLiveAsGuide = {
                    guideAsLive = true
                    nav.navigate(Routes.GUIDE) { popUpTo(Routes.TABS) { inclusive = true }; launchSingleTop = true }
                },
                onOpenParental = { nav.navigate(Routes.PARENTAL) },
                onOpenMulti = { nav.navigate(Routes.MULTI) },
            )
        }
        composable(Routes.GUIDE) {
            // Opened as Live TV in landscape and the phone is now upright: back to portrait Live TV (same group and
            // channel, handed over through LiveSpot).
            if (guideAsLive && !liveIsGuide) {
                LaunchedEffect(Unit) {
                    nav.navigate(Routes.tabs(Tab.LIVE)) { popUpTo(Routes.GUIDE) { inclusive = true }; launchSingleTop = true }
                }
                Box(Modifier.fillMaxSize().background(StreamsThemeExtras.current.surfaces.background))
                return@composable
            }
            // Landscape guide menu: the chosen section replaces the guide (Back then returns to Home).
            GuideScreen(
                onBack = { nav.popBackStack() },
                onOpen = { destination -> nav.navigate(routeFor(destination)) { popUpTo(Routes.GUIDE) { inclusive = true } } },
            )
        }
        composable(Routes.CATCHUP) { CatchUpScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.DOWNLOADS) { DownloadsScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.MULTI) { MultiScreenScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.PARENTAL) { ParentalCategoriesScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.ADD) {
            OnboardingScreen(firstRun = false, onDone = { nav.popBackStack() }, onCancel = { nav.popBackStack() })
        }
        composable(
            Routes.MOVIE,
            arguments = listOf(navArgument("pid") { type = NavType.LongType }, navArgument("id") { type = NavType.StringType }),
        ) { entry ->
            val pid = entry.arguments?.getLong("pid") ?: return@composable
            val id = entry.arguments?.getString("id") ?: return@composable
            MovieDetailsScreen(pid, id, onBack = { nav.popBackStack() })
        }
        composable(
            Routes.SERIES,
            arguments = listOf(navArgument("pid") { type = NavType.LongType }, navArgument("id") { type = NavType.StringType }),
        ) { entry ->
            val pid = entry.arguments?.getLong("pid") ?: return@composable
            val id = entry.arguments?.getString("id") ?: return@composable
            SeriesDetailsScreen(pid, id, onBack = { nav.popBackStack() })
        }
    }
}
