package top.iptv18.streams.feature.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.Movie
import top.iptv18.streams.core.model.Series

data class MyListState(
    val loading: Boolean = true,
    val channels: List<Channel> = emptyList(),
    val movies: List<Movie> = emptyList(),
    val series: List<Series> = emptyList(),
) {
    val isEmpty: Boolean get() = channels.isEmpty() && movies.isEmpty() && series.isEmpty()
}

/** My list: favourite channels, and the movies and shows added to My list (updates as items are added). */
@OptIn(ExperimentalCoroutinesApi::class)
class MyListViewModel(private val graph: StreamsGraph) : ViewModel() {
    // Every playlist's favourite channels and My list movies and shows ("common" list).
    val state: StateFlow<MyListState> = graph.parental.includeLocked
        .flatMapLatest { include ->
            combine(
                graph.catalog.allListChannels(include),
                graph.catalog.allListMovies(include),
                graph.catalog.allListSeries(include),
            ) { c, m, s -> MyListState(false, c, m, s) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MyListState())
}