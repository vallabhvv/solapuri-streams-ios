package top.iptv18.streams.feature.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.iptv18.streams.core.data.PinResult
import top.iptv18.streams.core.data.userMessage
import top.iptv18.streams.core.model.Category
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.Movie
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.Programme
import top.iptv18.streams.core.model.Series


import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.data.nowMs
import kotlin.concurrent.Volatile

/**
 * Shared browsing logic for Live TV, Movies and Series: virtual categories (All, Favourites, Recently watched)
 * followed by the provider's categories, and a paged item list for the selected category.
 * Parental control: locked categories are hidden from All/Favourites/Recent and need the PIN to open.
 */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class BrowseViewModel<T : Any>(protected val graph: StreamsGraph, val kind: ContentKind) : ViewModel() {

    val playlistId: StateFlow<Long?> = graph.playlists.activePlaylist
        .map { it?.id }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The playlist in use (its groups are expanded in the groups list). */
    val activePlaylistId: StateFlow<Long?> get() = playlistId

    private val _selected = MutableStateFlow(CategoryIds.ALL)
    val selectedCategory: StateFlow<String> = _selected.asStateFlow()

    /** True when locked content may be shown (no PIN set, or unlocked this session). */
    val includeLocked: StateFlow<Boolean> = graph.parental.includeLocked
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val lockedIds: StateFlow<Set<String>> = playlistId.flatMapLatest { pid ->
        if (pid == null) flowOf(emptySet()) else graph.parental.lockedKeys(pid)
    }.map { keys -> keys.filter { it.startsWith("${kind.name}:") }.map { it.substringAfter(':') }.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val categories: StateFlow<List<CategoryItem>> = combine(
        playlistId.filterNotNull().flatMapLatest { pid -> graph.catalog.categories(pid, kind) },
        lockedIds,
        graph.options.options,
    ) { list, locked, o -> virtualCategories(o) + list.map { it.toItem(it.id in locked) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), virtualCategories(graph.options.options.value))

    /** The selected category is locked and the session is not unlocked: show the PIN prompt instead of items. */
    val selectedIsLocked: StateFlow<Boolean> = combine(_selected, lockedIds, includeLocked) { cat, locked, include ->
        cat in locked && !include
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val items: Flow<PagingData<T>> = combine(playlistId, _selected, includeLocked, selectedIsLocked) { pid, cat, include, blocked ->
        Quad(pid, cat, include, blocked)
    }.distinctUntilChanged()
        .flatMapLatest { (pid, cat, include, blocked) ->
            when {
                pid == null -> emptyFlow()
                blocked -> flowOf(PagingData.empty())
                else -> page(pid, cat, include)
            }
        }
        .cachedIn(viewModelScope)

    val favoriteIds: StateFlow<Set<String>> = playlistId.flatMapLatest { pid ->
        if (pid == null) flowOf(emptySet()) else graph.catalog.favoriteIds(pid, kind)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    init {
        // Category ids belong to one playlist: start from "All" whenever the active playlist changes.
        viewModelScope.launch {
            playlistId.filterNotNull().drop(1).collect {
                val chosen = pendingCategory
                pendingCategory = null
                if (chosen != null) _selected.value = chosen else if (_selected.value != CategoryIds.ALL_FAVORITES) _selected.value = CategoryIds.ALL
            }
        }
    }

    fun select(categoryId: String) {
        _selected.value = categoryId
    }

    @Volatile
    private var pendingCategory: String? = null

    /** A group of any playlist (groups list with every playlist): another playlist becomes the one in use. */
    fun selectIn(playlistId: Long, categoryId: String) {
        if (playlistId == this.playlistId.value || categoryId == CategoryIds.ALL_FAVORITES) {
            select(categoryId)
            return
        }
        viewModelScope.launch {
            // A screen created just now (for example after the player closes) may not know the playlist in use yet:
            // wait for it, so the group is not lost.
            val current = this@BrowseViewModel.playlistId.filterNotNull().first()
            if (current == playlistId) {
                select(categoryId)
            } else {
                pendingCategory = categoryId
                graph.playlists.setActive(playlistId)
            }
        }
    }

    fun toggleFavorite(itemId: String) {
        val pid = playlistId.value ?: return
        viewModelScope.launch { graph.catalog.toggleFavorite(pid, kind, itemId) }
    }

    /** Movies / shows: "My list" (separate from favourites). */
    val listIds: StateFlow<Set<String>> = playlistId.flatMapLatest { pid ->
        if (pid == null) flowOf(emptySet()) else graph.catalog.listIds(pid, kind)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun toggleList(itemId: String) {
        val pid = playlistId.value ?: return
        viewModelScope.launch { graph.catalog.toggleList(pid, kind, itemId) }
    }

    /** Reminder to watch a movie or show [minutes] from now (a pop-up then offers to watch it). */
    fun remind(itemId: String, title: String, minutes: Int) {
        val pid = playlistId.value ?: return
        viewModelScope.launch {
            val at = nowMs() + minutes * 60_000L
            graph.reminders.set(pid, "${kind.name}:$itemId", if (kind == ContentKind.MOVIE) "Movies" else "Shows", title, at, 0)
        }
    }

    suspend fun unlock(pin: String): PinResult = graph.parental.unlock(pin)

    protected abstract fun page(playlistId: Long, categoryId: String, includeLocked: Boolean): Flow<PagingData<T>>

    /** Settings › Appearance › Groups: "All", "Favorites" and "Recent" can each be hidden. */
    private fun virtualCategories(o: top.iptv18.streams.core.data.AppOptions) = listOfNotNull(
        CategoryItem(CategoryIds.ALL, "All").takeIf { o.bool(top.iptv18.streams.core.data.Opt.SHOW_ALL_GROUP) },
        CategoryItem(CategoryIds.FAVORITES, "Favourites").takeIf { o.bool(top.iptv18.streams.core.data.Opt.SHOW_FAVORITES_GROUP) },
        CategoryItem(CategoryIds.MYLIST, "My list").takeIf { kind != ContentKind.LIVE },
        CategoryItem(CategoryIds.RECENT, if (kind == ContentKind.LIVE) "Recently watched" else "Continue watching")
            .takeIf { o.bool(top.iptv18.streams.core.data.Opt.SHOW_RECENT_GROUP) },
    )

    private fun Category.toItem(locked: Boolean) = CategoryItem(id, name, locked)

    private data class Quad(val pid: Long?, val cat: String, val include: Boolean, val blocked: Boolean)
}

@OptIn(ExperimentalCoroutinesApi::class)
class MoviesViewModel(graph: StreamsGraph) : BrowseViewModel<Movie>(graph, ContentKind.MOVIE) {
    override fun page(playlistId: Long, categoryId: String, includeLocked: Boolean) =
        graph.catalog.movies(playlistId, categoryId, includeLocked)

    /** "Recently added" carousel above the grid. */
    val featured: StateFlow<List<Movie>> = combine(playlistId, includeLocked) { pid, include -> pid to include }
        .flatMapLatest { (pid, include) -> if (pid == null) flowOf(emptyList()) else graph.catalog.latestMovies(pid, include) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@OptIn(ExperimentalCoroutinesApi::class)
class SeriesViewModel(graph: StreamsGraph) : BrowseViewModel<Series>(graph, ContentKind.SERIES) {
    override fun page(playlistId: Long, categoryId: String, includeLocked: Boolean) =
        graph.catalog.series(playlistId, categoryId, includeLocked)

    /** "Top rated" carousel above the grid. */
    val featured: StateFlow<List<Series>> = combine(playlistId, includeLocked) { pid, include -> pid to include }
        .flatMapLatest { (pid, include) -> if (pid == null) flowOf(emptyList()) else graph.catalog.topRatedSeries(pid, include) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}
