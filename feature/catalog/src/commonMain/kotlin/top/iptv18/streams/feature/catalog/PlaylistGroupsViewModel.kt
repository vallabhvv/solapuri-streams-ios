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
import kotlinx.coroutines.flow.stateIn
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.data.Opt
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.Playlist

/** One playlist in the groups list: its name and its groups (its own Favourites first). */
data class PlaylistGroups(val playlist: Playlist, val groups: List<CategoryItem>)

/**
 * The groups of every playlist (enabled ones), for groups lists that browse all playlists: TV guide, Movies and
 * Shows. Each playlist lists All, its own Favourites (and My list / Recent for movies and shows), then its groups.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistGroupsViewModel(private val graph: StreamsGraph, private val kind: ContentKind) : ViewModel() {

    private val enabledPlaylists = combine(graph.playlists.playlists, graph.options.options) { all, o ->
        all.filter { o.playlistEnabled(it.id) }
    }.distinctUntilChanged()

    val playlists: StateFlow<List<PlaylistGroups>> = enabledPlaylists.flatMapLatest { list ->
        if (list.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(list.map { p -> groupsOf(p) }) { it.toList() }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun groupsOf(p: Playlist) = combine(
        graph.catalog.categories(p.id, kind),
        graph.parental.lockedKeys(p.id).map { keys -> keys.filter { it.startsWith("${kind.name}:") }.map { it.substringAfter(':') }.toSet() },
        graph.options.options,
    ) { categories, locked, o ->
        val virtual = when (kind) {
            ContentKind.LIVE -> listOfNotNull(
                CategoryItem(CategoryIds.ALL, "All channels").takeIf { o.bool(Opt.SHOW_ALL_GROUP) },
                CategoryItem(CategoryIds.FAVORITES, "Favourites").takeIf { o.bool(Opt.SHOW_FAVORITES_GROUP) },
            )
            else -> listOfNotNull(
                CategoryItem(CategoryIds.ALL, "All").takeIf { o.bool(Opt.SHOW_ALL_GROUP) },
                CategoryItem(CategoryIds.FAVORITES, "Favourites").takeIf { o.bool(Opt.SHOW_FAVORITES_GROUP) },
                CategoryItem(CategoryIds.MYLIST, "My list"),
                CategoryItem(CategoryIds.RECENT, "Continue watching").takeIf { o.bool(Opt.SHOW_RECENT_GROUP) },
            )
        }
        PlaylistGroups(p, virtual + categories.map { CategoryItem(it.id, it.name, it.id in locked) })
    }
}
