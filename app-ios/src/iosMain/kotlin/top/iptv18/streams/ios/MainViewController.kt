package top.iptv18.streams.ios

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import platform.Foundation.NSBundle
import platform.Foundation.NSLog
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIViewController
import top.iptv18.streams.brand.Brand
import top.iptv18.streams.brand.brandLogo
import top.iptv18.streams.core.data.IosAppGraph
import top.iptv18.streams.core.data.userMessage
import top.iptv18.streams.core.designsystem.AuroraBackground
import top.iptv18.streams.core.designsystem.StreamsTheme
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.feature.catalog.UserTheme
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.SyncState
import top.iptv18.streams.core.player.IosPlayerScreen
import top.iptv18.streams.core.player.VideoEngine
import top.iptv18.streams.feature.catalog.AppVersion
import top.iptv18.streams.feature.catalog.BrandIntro
import top.iptv18.streams.feature.catalog.LocalAppVersion
import top.iptv18.streams.feature.catalog.LocalPlay
import top.iptv18.streams.feature.catalog.LocalStreamsGraph
import top.iptv18.streams.feature.catalog.RootState
import top.iptv18.streams.feature.catalog.RootViewModel
import top.iptv18.streams.feature.catalog.sharedViewModel
import top.iptv18.streams.mobile.ui.HomeScreen
import top.iptv18.streams.mobile.ui.OnboardingScreen
import top.iptv18.streams.mobile.ui.ToastHost

/** Entry point called from Swift (iosApp/iosApp/iOSApp.swift) with the VLC engine. */
fun MainViewController(engine: VideoEngine): UIViewController = ComposeUIViewController { App(engine) }

/** Like Android's "SolapuriStreams/<version> (Android; mobile)": honest app name and form factor. */
private fun userAgent(): String {
    val version = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "0"
    return "${Brand.DISPLAY_NAME.replace(" ", "")}/$version (iOS; mobile)"
}

/** CFBundleShortVersionString and CFBundleVersion (iosApp/project.yml). */
private fun appVersion(): AppVersion {
    val info = NSBundle.mainBundle
    val name = info.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "0"
    val code = (info.objectForInfoDictionaryKey("CFBundleVersion") as? String)?.toLongOrNull() ?: 0
    return AppVersion(name, code)
}

/** The value after [name] in the launch arguments (CI: `-demoXtream http://127.0.0.1:8085`). */
private fun launchArgument(name: String): String? {
    val args = NSProcessInfo.processInfo.arguments.map { it.toString() }
    return args.indexOf(name).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
}

@Composable
private fun App(engine: VideoEngine) {
    val graph = remember { IosAppGraph(userAgent()).also { it.onAppStart() } }
    var playing by remember { mutableStateOf<PlaybackRequest?>(null) }
    // Same order as Android's MainActivity: graph first, then the user's colours and font size, then the theme.
    CompositionLocalProvider(LocalStreamsGraph provides graph, LocalPlay provides { playing = it }, LocalAppVersion provides appVersion()) {
        UserTheme(Brand.tokens) { tokens, fontScale ->
        StreamsTheme(tokens = tokens, fontScale = fontScale) {
            var intro by remember { mutableStateOf(true) }
            val root = sharedViewModel { RootViewModel(it) }
            val state by root.state.collectAsStateWithLifecycle()

            // CI test path: sign in to the mock server, import it, show Home, then play its first channel.
            val demoServer = remember { launchArgument("-demoXtream") }
            LaunchedEffect(demoServer) {
                if (demoServer == null) return@LaunchedEffect
                runCatching {
                    val id = graph.playlists.addXtream("Demo", demoServer, "demo", "demo").id
                    graph.playlists.setActive(id)
                    graph.sync.start(id).join()
                    (graph.sync.state(id).first() as? SyncState.Failed)?.let { NSLog("Demo import failed: %@", it.message); return@LaunchedEffect }
                    val first = graph.catalog.guideChannels(id, CategoryIds.ALL, includeLocked = true).firstOrNull()
                        ?: run { NSLog("Demo playlist has no channels"); return@LaunchedEffect }
                    delay(8_000) // time for the recording to show Home
                    playing = PlaybackRequest(id, ContentKind.LIVE, first.id, contextId = CategoryIds.ALL)
                }.onFailure { NSLog("Demo failed: %@", it.userMessage()) }
            }

            // Like MobileRoot: theme background behind every screen; the start animation covers the screen underneath.
            Box(Modifier.fillMaxSize().background(StreamsThemeExtras.current.surfaces.background)) {
                val request = playing
                when {
                    request != null -> IosPlayerScreen(graph, engine, request, onClose = { playing = null })
                    state is RootState.NoPlaylists -> OnboardingScreen(firstRun = true, onDone = {}, onCancel = null)
                    // shortcut: Home's tiles do nothing yet; navigation to the other screens comes next (phase 4).
                    state is RootState.Ready -> HomeScreen(onOpen = {})
                    else -> AuroraBackground(Modifier.fillMaxSize()) {}
                }
                ToastHost()
                if (intro) {
                    BrandIntro(
                        logoImage = brandLogo(),
                        name = Brand.DISPLAY_NAME,
                        tagline = Brand.TAGLINE,
                        tv = false,
                        onContentGone = { 0L },
                        onFinished = { intro = false },
                    )
                }
            }
        }
        }
    }
}