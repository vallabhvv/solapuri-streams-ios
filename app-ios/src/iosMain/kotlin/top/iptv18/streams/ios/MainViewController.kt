package top.iptv18.streams.ios

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.ComposeUIViewController
import org.jetbrains.skia.Image
import platform.Foundation.NSBundle
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIViewController
import top.iptv18.streams.core.data.IosAppGraph
import top.iptv18.streams.core.data.userMessage
import top.iptv18.streams.core.designsystem.AuroraBackground
import top.iptv18.streams.core.designsystem.BrandTokens
import top.iptv18.streams.core.designsystem.StreamsTheme
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.designsystem.bundleBytes
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.SyncState
import kotlinx.coroutines.flow.first
import top.iptv18.streams.core.player.IosPlayerScreen
import top.iptv18.streams.core.player.VideoEngine
import top.iptv18.streams.feature.catalog.BrandIntro

/** Entry point called from Swift (iosApp/iosApp/iOSApp.swift) with the VLC engine. */
fun MainViewController(engine: VideoEngine): UIViewController = ComposeUIViewController { App(engine) }

// shortcut: brand texts repeated from brands/solapuristreams Brand.kt (an Android module); share them with the screens (phase 4).
private const val DISPLAY_NAME = "Solapuri Streams"
private const val TAGLINE = "Your World of Entertainment, One App."

/** Like Android's "SolapuriStreams/<version> (Android; mobile)": honest app name and form factor. */
private fun userAgent(): String {
    val version = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "0"
    return "${DISPLAY_NAME.replace(" ", "")}/$version (iOS; mobile)"
}

/** The value after [name] in the launch arguments (CI: `-demoXtream http://127.0.0.1:8085`). */
private fun launchArgument(name: String): String? {
    val args = NSProcessInfo.processInfo.arguments.map { it.toString() }
    return args.indexOf(name).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
}

@Composable
private fun App(engine: VideoEngine) {
    val graph = remember { IosAppGraph(userAgent()).also { it.onAppStart() } }
    StreamsTheme(BrandTokens.DustyAmethyst) {
        var intro by remember { mutableStateOf(true) }
        var playing by remember { mutableStateOf<PlaybackRequest?>(null) }
        var status by remember { mutableStateOf<String?>(null) }

        // shortcut: test path until the screens move (phase 4): sign in to a test server, import it, play its first channel.
        val demoServer = remember { launchArgument("-demoXtream") }
        LaunchedEffect(demoServer) {
            if (demoServer == null) return@LaunchedEffect
            runCatching {
                status = "Signing in…"
                val id = graph.playlists.addXtream("Demo", demoServer, "demo", "demo").id
                graph.playlists.setActive(id)
                status = "Importing the playlist…"
                graph.sync.start(id).join()
                (graph.sync.state(id).first() as? SyncState.Failed)?.let { failed -> status = "Import failed: ${failed.message}"; return@LaunchedEffect }
                val first = graph.catalog.guideChannels(id, CategoryIds.ALL, includeLocked = true).firstOrNull()
                    ?: run { status = "The playlist has no channels."; return@LaunchedEffect }
                playing = PlaybackRequest(id, ContentKind.LIVE, first.id, contextId = CategoryIds.ALL)
            }.onFailure { status = it.userMessage() }
        }

        // Stacked like MobileRoot: the start animation covers the screen underneath.
        Box(Modifier.fillMaxSize()) {
            val request = playing
            if (request != null) {
                IosPlayerScreen(graph, engine, request, onClose = { playing = null })
            } else {
                AuroraBackground(Modifier.fillMaxSize()) {
                    // shortcut: placeholder home until the phone screens move to shared code (phase 4).
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(DISPLAY_NAME, style = MaterialTheme.typography.headlineMedium)
                        Text(status ?: TAGLINE, style = MaterialTheme.typography.bodyMedium, color = StreamsThemeExtras.current.textSecondary)
                    }
                }
            }
            if (intro) {
                BrandIntro(
                    logoImage = rememberBundleImage("brand_logo", "png"),
                    name = DISPLAY_NAME,
                    tagline = TAGLINE,
                    tv = false,
                    onContentGone = { 0L },
                    onFinished = { intro = false },
                )
            }
        }
    }
}

/** A PNG the app bundles (see iosApp/project.yml), or a transparent box if it is missing. */
@Composable
private fun rememberBundleImage(name: String, type: String): Painter = remember(name) {
    bundleBytes(name, type)?.let { BitmapPainter(Image.makeFromEncoded(it).toComposeImageBitmap()) }
        ?: ColorPainter(androidx.compose.ui.graphics.Color.Transparent)
}
