package top.iptv18.streams.feature.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.model.PlaybackRequest

/** The app graph for shared screens (Android: the AppGraph, also provided as LocalAppGraph; iOS: IosAppGraph). */
val LocalStreamsGraph = staticCompositionLocalOf<StreamsGraph> { error("LocalStreamsGraph not provided") }

/** Starts full-screen playback (Android: PlayerActivity through Playback.start; iOS: the VLC player). */
val LocalPlay = staticCompositionLocalOf<(PlaybackRequest) -> Unit> { error("LocalPlay not provided") }

/** Like graphViewModel, for view models that need only the shared graph (same view model store and keys). */
@Composable
inline fun <reified VM : ViewModel> sharedViewModel(key: String? = null, crossinline create: (StreamsGraph) -> VM): VM {
    val graph = LocalStreamsGraph.current
    return viewModel(key = key) { create(graph) }
}
/** A TV (Android TV, Fire TV; DeviceKind on Android). Never on iPhone/iPad. */
@Composable
expect fun isTvDevice(): Boolean

/** The app's version (Android: BuildConfig of the app module; iOS: the bundle's version). */
data class AppVersion(val name: String, val code: Long)

val LocalAppVersion = staticCompositionLocalOf { AppVersion("", 0) }
