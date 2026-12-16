package top.iptv18.streams.feature.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.data.CatalogRepository
import top.iptv18.streams.core.data.userMessage
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.Episode
import top.iptv18.streams.core.model.MovieDetails
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.SeriesDetails
import top.iptv18.streams.core.model.WatchProgress

data class MovieDetailsState(
    val loading: Boolean = true,
    val details: MovieDetails? = null,
    val error: String? = null,
)

class MovieDetailsViewModel(private val graph: StreamsGraph, val playlistId: Long, val movieId: String) : ViewModel() {
    private val _state = MutableStateFlow(MovieDetailsState())
    val state: StateFlow<MovieDetailsState> = _state.asStateFlow()

    val isFavorite: StateFlow<Boolean> = graph.catalog.isFavorite(playlistId, ContentKind.MOVIE, movieId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val progress: StateFlow<WatchProgress?> = graph.catalog.progress(playlistId, ContentKind.MOVIE, movieId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val details = graph.catalog.movieDetails(playlistId, movieId)
                _state.value = MovieDetailsState(loading = false, details = details, error = if (details == null) "Movie not found." else null)
                // Play starts at once: the stream link is ready before the button is pressed (Stalker portals).
                if (details != null) launch { runCatching { graph.playback.prefetch(playRequest()) } }
            } catch (e: Exception) {
                _state.value = MovieDetailsState(loading = false, error = e.userMessage())
            }
        }
    }

    fun toggleFavorite() {
        viewModelScope.launch { graph.catalog.toggleFavorite(playlistId, ContentKind.MOVIE, movieId) }
    }

    fun playRequest() = PlaybackRequest(playlistId, ContentKind.MOVIE, movieId)
}

data class SeriesDetailsState(
    val details: SeriesDetails? = null,
    val extras: CatalogRepository.SeriesExtras? = null,
    val refreshing: Boolean = true,
    val error: String? = null,
    val selectedSeason: Int? = null,
    val progress: Map<String, WatchProgress> = emptyMap(),
) {
    val season: Int? get() = selectedSeason ?: details?.seasons?.firstOrNull()
    val episodesInSeason: List<Episode> get() = details?.episodes?.filter { it.season == season }.orEmpty()

    /** Next episode to watch: the most recently watched one if unfinished, otherwise the one after it. */
    val nextUp: Episode?
        get() {
            val episodes = details?.episodes.orEmpty()
            if (episodes.isEmpty()) return null
            val last = progress.values.maxByOrNull { it.updatedAt } ?: return episodes.first()
            val index = episodes.indexOfFirst { it.id == last.itemId }
            if (index < 0) return episodes.first()
            return if (last.isFinished) episodes.getOrNull(index + 1) ?: episodes[index] else episodes[index]
        }
}

class SeriesDetailsViewModel(private val graph: StreamsGraph, val playlistId: Long, val seriesId: String) : ViewModel() {
    private val season = MutableStateFlow<Int?>(null)
    private val refresh = MutableStateFlow(RefreshState())

    private data class RefreshState(val refreshing: Boolean = true, val error: String? = null, val extras: CatalogRepository.SeriesExtras? = null)

    val state: StateFlow<SeriesDetailsState> = combine(
        graph.catalog.seriesDetails(playlistId, seriesId),
        graph.catalog.episodeProgress(playlistId, seriesId),
        season,
        refresh,
    ) { details, progress, selected, r ->
        SeriesDetailsState(
            details = details,
            extras = r.extras,
            refreshing = r.refreshing,
            error = r.error,
            selectedSeason = selected,
            progress = progress,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SeriesDetailsState())

    val isFavorite: StateFlow<Boolean> = graph.catalog.isFavorite(playlistId, ContentKind.SERIES, seriesId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    init {
        reload()
    }

    fun reload() {
        refresh.update { it.copy(refreshing = true, error = null) }
        viewModelScope.launch {
            try {
                val extras = graph.catalog.refreshSeries(playlistId, seriesId)
                refresh.value = RefreshState(refreshing = false, extras = extras)
            } catch (e: Exception) {
                refresh.value = RefreshState(refreshing = false, error = e.userMessage())
            }
        }
    }

    fun selectSeason(value: Int) {
        season.value = value
    }

    fun toggleFavorite() {
        viewModelScope.launch { graph.catalog.toggleFavorite(playlistId, ContentKind.SERIES, seriesId) }
    }

    fun playRequest(episode: Episode) = PlaybackRequest(playlistId, ContentKind.EPISODE, episode.id, contextId = seriesId)
}
