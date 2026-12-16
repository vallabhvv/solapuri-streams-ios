package top.iptv18.streams.feature.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.ContinueItem
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.Playlist
import top.iptv18.streams.core.model.SyncState

/** Catalogue sizes shown on the big home tiles; null until counted. */
data class CatalogCounts(val channels: Int, val movies: Int, val series: Int)

data class DashboardState(
    val playlist: Playlist? = null,
    val playlists: List<Playlist> = emptyList(),
    val counts: CatalogCounts? = null,
    val continueWatching: List<ContinueItem> = emptyList(),
    val sync: SyncState = SyncState.Idle,
)

/** Home dashboard (phone and TV): active playlist, catalogue counts, continue-watching row. */
@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(private val graph: StreamsGraph) : ViewModel() {

    private val active = graph.playlists.activePlaylist
    private val activeId = active.map { it?.id }.distinctUntilChanged()

    private val sync = activeId.flatMapLatest { id -> if (id == null) flowOf(SyncState.Idle) else graph.sync.state(id) }

    /** Recounted whenever the playlist changes or a sync finishes. */
    private val counts = combine(activeId, sync.map { it is SyncState.Running }.distinctUntilChanged()) { id, running -> id to running }
        .mapLatest { (id, running) ->
            if (id == null || running) null else graph.catalog.counts(id).let { (c, m, s) -> CatalogCounts(c, m, s) }
        }

    private val continueWatching = combine(activeId, graph.parental.includeLocked) { id, include -> id to include }
        .flatMapLatest { (id, include) -> if (id == null) flowOf(emptyList()) else graph.catalog.continueWatching(id, include) }

    val state: StateFlow<DashboardState> = combine(active, graph.playlists.playlists, counts, continueWatching, sync) { p, all, c, cw, s ->
        DashboardState(p, all, c, cw, s)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardState())

    fun switchTo(playlistId: Long) {
        viewModelScope.launch { graph.playlists.setActive(playlistId) }
    }

    /** The request that resumes a continue-watching item (episodes keep their series for auto-next). */
    fun requestFor(item: ContinueItem): PlaybackRequest =
        PlaybackRequest(item.playlistId, item.kind, item.itemId, contextId = if (item.kind == ContentKind.EPISODE) item.parentId else null)
}
