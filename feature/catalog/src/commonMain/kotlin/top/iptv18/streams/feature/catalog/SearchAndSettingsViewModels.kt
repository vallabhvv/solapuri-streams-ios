package top.iptv18.streams.feature.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.data.PinResult
import top.iptv18.streams.core.data.RestoreResult
import top.iptv18.streams.core.data.SearchResults
import top.iptv18.streams.core.data.userMessage
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.EpgState
import top.iptv18.streams.core.model.GuideSource
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.PlayerMode
import top.iptv18.streams.core.model.Playlist
import top.iptv18.streams.core.model.StreamFormat
import top.iptv18.streams.core.model.SyncState

/** Search results: [results] for the playlist in use (phone), [byPlaylist] for every playlist (TV pills). */
data class SearchState(
    val query: String = "",
    val searching: Boolean = false,
    val results: SearchResults? = null,
    val byPlaylist: List<Pair<Playlist, SearchResults>> = emptyList(),
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(private val graph: StreamsGraph) : ViewModel() {
    private val query = MutableStateFlow("")
    val queryText: StateFlow<String> = query.asStateFlow()

    val state: StateFlow<SearchState> = combine(query.debounce(300), graph.playlists.activePlaylist, graph.playlists.playlists, graph.parental.includeLocked) { q, p, all, include ->
        SearchParams(q, p, all, include)
    }.mapLatest { (q, playlist, all, include) ->
        if (playlist == null || q.trim().length < 2) {
            SearchState(query = q)
        } else {
            val o = graph.options.options.value
            // Every enabled playlist, the one in use first.
            val playlists = (listOf(playlist) + all.filter { it.id != playlist.id }).filter { o.playlistEnabled(it.id) || it.id == playlist.id }
            val byPlaylist = kotlinx.coroutines.coroutineScope {
                playlists.map { p -> async { p to searchIn(p.id, q, include) } }.map { it.await() }
            }.filter { !it.second.isEmpty }
            SearchState(query = q, results = byPlaylist.firstOrNull { it.first.id == playlist.id }?.second ?: SearchResults(emptyList(), emptyList(), emptyList()), byPlaylist = byPlaylist)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchState())

    private data class SearchParams(val q: String, val playlist: Playlist?, val all: List<Playlist>, val include: Boolean)

    private suspend fun searchIn(playlistId: Long, q: String, include: Boolean): SearchResults {
        val found = graph.catalog.search(playlistId, q, include)
        // Settings › Other › Search › Show favorite channels first.
        return if (graph.options.options.value.bool(top.iptv18.streams.core.data.Opt.SEARCH_FAVORITES_FIRST)) {
            val favourites = graph.catalog.favoriteIds(playlistId, ContentKind.LIVE).first()
            found.copy(channels = found.channels.sortedBy { it.id !in favourites })
        } else {
            found
        }
    }

    fun setQuery(value: String) {
        query.value = value
    }

    fun playRequest(channel: Channel) = PlaybackRequest(channel.playlistId, ContentKind.LIVE, channel.id)
}

data class PlaylistRow(val playlist: Playlist, val active: Boolean, val sync: SyncState, val epg: EpgState)

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModel(private val graph: StreamsGraph) : ViewModel() {

    val rows: StateFlow<List<PlaylistRow>> = combine(
        graph.playlists.playlists,
        graph.playlists.activePlaylist,
        graph.sync.states,
        graph.epg.states,
    ) { all, active, syncStates, epgStates ->
        all.map { PlaylistRow(it, it.id == active?.id, syncStates[it.id] ?: SyncState.Idle, epgStates[it.id] ?: EpgState.Idle) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val activeId: StateFlow<Long?> = graph.playlists.activePlaylist.map { it?.id }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Guide sources of the active playlist. */
    val guideSources: StateFlow<List<GuideSource>> = activeId.flatMapLatest { pid ->
        if (pid == null) flowOf(emptyList()) else graph.epg.sources(pid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playerMode: StateFlow<PlayerMode> = graph.settings.playerMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlayerMode.BUILT_IN)

    private val _message = MutableStateFlow<String?>(null)
    /** One-off feedback (guide link added, backup restored, errors). */
    val message: StateFlow<String?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }

    fun setActive(id: Long) = viewModelScope.launch { graph.playlists.setActive(id) }

    fun refresh(id: Long) {
        graph.sync.start(id)
    }

    fun refreshGuide(id: Long) {
        graph.epg.start(id)
    }

    fun delete(id: Long) = viewModelScope.launch {
        graph.sync.cancel(id)
        graph.playlists.delete(id)
    }

    fun setLiveFormat(id: Long, format: StreamFormat) = viewModelScope.launch { graph.playlists.setLiveFormat(id, format) }

    fun setPlayerMode(mode: PlayerMode) = viewModelScope.launch { graph.settings.setPlayerMode(mode) }

    fun addGuideSource(url: String) = viewModelScope.launch {
        val pid = activeId.value ?: return@launch
        try {
            graph.epg.addCustomSource(pid, url)
            _message.value = "Guide link added. Updating the guide…"
            graph.epg.start(pid)
        } catch (e: Exception) {
            _message.value = e.userMessage()
        }
    }

    fun removeGuideSource(id: Long) = viewModelScope.launch { graph.epg.removeSource(id) }

    // --- backup ----------------------------------------------------------------------------------

    suspend fun exportBackup(includeLogins: Boolean, appLabel: String): String = graph.backup.export(includeLogins, appLabel)

    fun restoreBackup(text: String) = viewModelScope.launch {
        try {
            val result: RestoreResult = graph.backup.restore(text)
            result.createdPlaylistIds.forEach { graph.sync.start(it) }
            _message.value = buildString {
                append("Restored: ${result.createdPlaylistIds.size} new playlist(s), ${result.matchedPlaylists} matched, ")
                append("${result.favorites} favourites, ${result.progress} watch positions, ${result.locks} locked categories.")
                if (result.skipped.isNotEmpty()) append(" Skipped: ${result.skipped.joinToString("; ")}.")
            }
        } catch (e: Exception) {
            _message.value = e.userMessage()
        }
    }

    fun reportError(e: Throwable) {
        _message.value = e.userMessage()
    }

    fun report(text: String) {
        _message.value = text
    }
}

/** A lockable category row in parental settings. */
data class LockableCategory(val kind: ContentKind, val id: String, val name: String, val locked: Boolean)

@OptIn(ExperimentalCoroutinesApi::class)
class ParentalViewModel(private val graph: StreamsGraph) : ViewModel() {

    val pinSet: StateFlow<Boolean> = graph.parental.pinSet.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val unlocked: StateFlow<Boolean> = graph.parental.unlocked

    private val activeId = graph.playlists.activePlaylist.map { it?.id }

    /** All categories of the active playlist with their lock state (live, then movies, then series). */
    val categories: StateFlow<List<LockableCategory>> = activeId.flatMapLatest { pid ->
        if (pid == null) {
            flowOf(emptyList())
        } else {
            combine(
                graph.catalog.allCategories(pid, ContentKind.LIVE),
                graph.catalog.allCategories(pid, ContentKind.MOVIE),
                graph.catalog.allCategories(pid, ContentKind.SERIES),
                graph.parental.lockedKeys(pid),
            ) { live, movies, series, locked ->
                (live + movies + series).map { c -> LockableCategory(c.kind, c.id, c.name, "${c.kind.name}:${c.id}" in locked) }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    suspend fun setPin(current: String?, newPin: String): PinResult = graph.parental.setPin(current, newPin)
    suspend fun clearPin(current: String): PinResult = graph.parental.clearPin(current)
    suspend fun unlock(pin: String): PinResult = graph.parental.unlock(pin)
    fun lockNow() = graph.parental.lock()

    fun toggle(category: LockableCategory) = viewModelScope.launch {
        val pid = activeId.first() ?: return@launch
        graph.parental.setLocked(pid, category.kind, category.id, !category.locked)
    }
}
