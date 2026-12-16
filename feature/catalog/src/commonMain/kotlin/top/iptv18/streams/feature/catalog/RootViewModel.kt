package top.iptv18.streams.feature.catalog

import top.iptv18.streams.core.data.nowMs
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.model.Playlist
import top.iptv18.streams.core.model.SyncState

sealed interface RootState {
    data object Loading : RootState
    data object NoPlaylists : RootState
    data class Ready(val playlist: Playlist, val playlists: List<Playlist>, val sync: SyncState) : RootState {
        /** True until the first successful sync: screens show the sync progress instead of empty lists. */
        val needsFirstSync: Boolean get() = playlist.lastSyncedAt == null
    }
}

/** Decides between onboarding and the main screens, and keeps the active playlist's sync state. */
@OptIn(ExperimentalCoroutinesApi::class)
class RootViewModel(private val graph: StreamsGraph) : ViewModel() {

    val state: StateFlow<RootState> = combine(graph.playlists.playlists, graph.playlists.activePlaylist) { all, active ->
        all to active
    }.flatMapLatest { (all, active) ->
        if (active == null) {
            flowOf(RootState.NoPlaylists)
        } else {
            graph.sync.state(active.id).map { sync -> RootState.Ready(active, all, sync) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RootState.Loading)

    init {
        // Resume a first sync that was interrupted (e.g. the app was closed while importing).
        viewModelScope.launch {
            state.collect { s ->
                if (s is RootState.Ready && s.needsFirstSync && s.sync is SyncState.Idle) graph.sync.start(s.playlist.id)
                else updateIfStale()
            }
        }
        // Long sessions (a TV left on): check again every half hour.
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(30 * 60_000L)
                updateIfStale()
            }
        }
    }

    private var lastAutoUpdate = 0L
    private var lastAutoGuide = 0L
    private var startChecksDone = false

    /**
     * Automatic updates (Settings › Playlists › Update options, Settings › EPG): a playlist older than its interval
     * (24 hours by default, mandatory) is updated; "Update on app start" updates once when the app opens; the TV
     * guide is refreshed when older than its interval. At most one automatic try per hour each.
     */
    private fun updateIfStale() {
        val s = state.value as? RootState.Ready ?: return
        if (s.needsFirstSync) return
        val o = graph.options.options.value
        val pid = s.playlist.id
        val now = nowMs()
        if (!startChecksDone) {
            startChecksDone = true
            if (o.updateOnStart(pid) && o.playlistEnabled(pid) && s.sync !is SyncState.Running) {
                lastAutoUpdate = now
                graph.sync.start(pid)
            }
            if (o.epgUpdateOnStart) {
                lastAutoGuide = now
                graph.epg.start(pid)
            }
        }
        val last = s.playlist.lastSyncedAt ?: return
        if (o.playlistEnabled(pid) && s.sync !is SyncState.Running && now - last >= o.updateHours(pid) * HOUR && now - lastAutoUpdate >= HOUR) {
            lastAutoUpdate = now // a failed update is not retried in a loop
            graph.sync.start(pid)
        }
        updateOtherPlaylists(s, now)
        if (now - lastAutoGuide >= HOUR) {
            viewModelScope.launch {
                val imported = graph.epg.sources(pid).first().mapNotNull { it.lastImportedAt }.maxOrNull()
                if (imported != null && now - imported >= o.epgUpdateHours * HOUR) {
                    lastAutoGuide = now
                    graph.epg.start(pid)
                }
            }
        }
    }

    private val lastOtherUpdate = HashMap<Long, Long>()
    private var othersRunning = false

    /**
     * Every playlist can be browsed (groups list, All favourites, search), so the others are imported and kept up to
     * date too: never imported, or older than their update interval. One at a time, after the playlist in use.
     */
    private fun updateOtherPlaylists(s: RootState.Ready, now: Long) {
        if (othersRunning) return
        val o = graph.options.options.value
        val due = s.playlists.filter { p ->
            p.id != s.playlist.id && o.playlistEnabled(p.id) &&
                (p.lastSyncedAt == null || now - p.lastSyncedAt!! >= o.updateHours(p.id) * HOUR) &&
                now - (lastOtherUpdate[p.id] ?: 0L) >= HOUR
        }
        if (due.isEmpty()) return
        othersRunning = true
        viewModelScope.launch {
            try {
                // Let the playlist in use finish first.
                while (graph.sync.states.value[s.playlist.id] is SyncState.Running) kotlinx.coroutines.delay(5_000)
                due.forEach { p ->
                    lastOtherUpdate[p.id] = nowMs()
                    graph.sync.start(p.id).join()
                }
            } finally {
                othersRunning = false
            }
        }
    }

    private companion object {
        const val HOUR = 3_600_000L
    }

    fun refresh() {
        (state.value as? RootState.Ready)?.let { graph.sync.start(it.playlist.id) }
    }

    fun switchTo(playlistId: Long) {
        viewModelScope.launch { graph.playlists.setActive(playlistId) }
    }
}
