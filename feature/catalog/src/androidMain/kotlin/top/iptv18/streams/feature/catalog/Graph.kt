package top.iptv18.streams.feature.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import top.iptv18.streams.core.data.AppGraph

/** Provided once at the activity root so screens can create ViewModels without a DI framework. */
val LocalAppGraph = staticCompositionLocalOf<AppGraph> { error("LocalAppGraph not provided") }

/** Creates (or returns the existing) ViewModel for this screen, wired from the app graph. */
@Composable
inline fun <reified VM : ViewModel> graphViewModel(key: String? = null, crossinline create: (AppGraph) -> VM): VM {
    val graph = LocalAppGraph.current
    return viewModel(key = key) { create(graph) }
}
