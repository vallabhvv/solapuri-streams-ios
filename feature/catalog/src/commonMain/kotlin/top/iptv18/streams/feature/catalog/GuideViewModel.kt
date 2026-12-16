package top.iptv18.streams.feature.catalog

import kotlin.concurrent.Volatile
import top.iptv18.streams.core.data.nowMs
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.data.ChannelSort
import top.iptv18.streams.core.data.Opt
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.EpgState
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.Programme
import top.iptv18.streams.core.model.canCatchUp

data class GuideRow(val channel: Channel, val programmes: List<Programme>)

data class GuideState(
    val loading: Boolean = true,
    val rows: List<GuideRow> = emptyList(),
    val windowStart: Long = 0,
    val windowEnd: Long = 0,
    val hasGuideData: Boolean = false,
    /** The selected category is parental-locked and the session is not unlocked. */
    val locked: Boolean = false,
)

/** What tapping a programme does. */
sealed interface GuideAction {
    data class Play(val request: PlaybackRequest) : GuideAction
    data object Upcoming : GuideAction
    data object NotAvailable : GuideAction
}

/** TV guide grid: channels of a category against a 12-hour timeline (scrollable in 6-hour steps). */
@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
class GuideViewModel(private val graph: StreamsGraph) : ViewModel() {

    private val playlistId = graph.playlists.activePlaylist.map { it?.id }.distinctUntilChanged()
    private val category = MutableStateFlow(CategoryIds.ALL)
    val selectedCategory: StateFlow<String> = category.asStateFlow()
    private val windowStart = MutableStateFlow(defaultWindowStart())

    val epgState: StateFlow<EpgState> = playlistId.flatMapLatest { pid ->
        if (pid == null) flowOf(EpgState.Idle) else graph.epg.state(pid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EpgState.Idle)

    private val lockedLive = playlistId.flatMapLatest { pid ->
        if (pid == null) flowOf(emptySet()) else graph.parental.lockedKeys(pid)
    }.map { keys -> keys.filter { it.startsWith("LIVE:") }.map { it.substringAfter(':') }.toSet() }

    /** All, Favourites, then the provider's live categories (with lock flags). */
    val categories: StateFlow<List<CategoryItem>> = combine(
        playlistId.flatMapLatest { pid -> if (pid == null) flowOf(emptyList()) else graph.catalog.categories(pid, ContentKind.LIVE) },
        lockedLive,
        graph.options.options,
    ) { list, locked, o ->
        // Settings › Appearance › Groups: the "All channels" and "Favorites" categories can be hidden.
        listOfNotNull(
            CategoryItem(CategoryIds.ALL, "All channels").takeIf { o.bool(Opt.SHOW_ALL_GROUP) },
            CategoryItem(CategoryIds.FAVORITES, "Favourites").takeIf { o.bool(Opt.SHOW_FAVORITES_GROUP) },
        ) + list.map { CategoryItem(it.id, it.name, it.id in locked) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val includeLocked: StateFlow<Boolean> = graph.parental.includeLocked.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    suspend fun unlock(pin: String) = graph.parental.unlock(pin)

    private val favouriteChanges = graph.catalog.favouriteChanges()

    /** Bumped after a manual channel order is saved, so the guide reloads in that order. */
    private val reload = MutableStateFlow(0)

    val state: StateFlow<GuideState> = combine(
        combine(playlistId, category, windowStart, reload, favouriteChanges) { pid, cat, start, _, favs ->
            // Favourites shows changes at once (adding or removing a channel anywhere).
            Pair(Triple(pid, cat, start), if (cat == CategoryIds.FAVORITES || cat == CategoryIds.ALL_FAVORITES) favs else null)
        }.distinctUntilChanged().map { it.first },
        graph.parental.includeLocked,
        lockedLive,
        graph.epg.updates,
        graph.options.options.map { o -> o.guideSort.name + o.raw.filterKeys { it.startsWith(Opt.P_CATCHUP_DAYS) || it.startsWith(Opt.P_CHANNEL_NAME) } }.distinctUntilChanged(),
    ) { (pid, cat, start), include, locked, _, _ -> Params(pid, cat, start, include, cat in locked && !include) }
        .mapLatest { p ->
            if (p.pid == null) return@mapLatest GuideState(loading = false)
            if (p.blocked) return@mapLatest GuideState(loading = false, windowStart = p.start, windowEnd = p.start + WINDOW_MS, locked = true)
            val end = p.start + WINDOW_MS
            val o = graph.options.options.value
            // Sorted by the repository (Settings › Appearance › TV guide › Channels sorting, manual order).
            val channels = graph.catalog.guideChannels(p.pid, p.category, p.include)
                .map { c -> o.catchupDays(c.playlistId).let { override -> if (override > 0 && c.catchupDays > 0) c.copy(catchupDays = override) else c } }
            // All favourites mixes playlists: each playlist's guide is read for its own channels.
            val programmes = HashMap<String, List<Programme>>()
            channels.groupBy { it.playlistId }.forEach { (pid, list) ->
                programmes.putAll(graph.epg.window(pid, list.mapNotNull { it.epgChannelId }, p.start, end))
            }
            GuideState(
                loading = false,
                rows = channels.map { c -> GuideRow(c, c.epgChannelId?.let { programmes[it] }.orEmpty()) },
                windowStart = p.start,
                windowEnd = end,
                hasGuideData = programmes.isNotEmpty(),
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GuideState())

    /**
     * Reorder channels: saves [channelIds] as the order of the group on screen and switches channel sorting to
     * Manual. The guide reloads in that order.
     */
    fun saveChannelOrder(channelIds: List<String>) {
        val pid = activeId.value ?: return
        val group = category.value
        viewModelScope.launch {
            graph.catalog.saveChannelOrder(pid, group, channelIds)
            graph.options.set(Opt.GUIDE_SORT, ChannelSort.MANUAL.name)
            reload.value += 1
        }
    }

    /** Loads the guide rows again (for example My list after Manage favourites). */
    fun reloadRows() {
        reload.value += 1
    }

    fun selectCategory(id: String) {
        if (category.value == id) return
        category.value = id
        // Remembered per playlist: the guide (and Back from a channel started at app start) opens it again.
        activeId.value?.let { pid -> viewModelScope.launch { graph.options.set(Opt.P_GUIDE_GROUP + pid, id) } }
    }

    /** A group chosen in another playlist: shown once that playlist is the one in use. */
    @Volatile
    private var pendingCategory: String? = null

    /**
     * Opens [categoryId] of playlist [playlistId] (groups list with every playlist). Another playlist becomes the one
     * in use; "All favourites" works with any.
     */
    fun selectIn(playlistId: Long, categoryId: String) {
        if (playlistId == activeId.value || categoryId == CategoryIds.ALL_FAVORITES) {
            selectCategory(categoryId)
            return
        }
        pendingCategory = categoryId
        viewModelScope.launch {
            graph.playlists.setActive(playlistId)
            graph.options.set(Opt.P_GUIDE_GROUP + playlistId, categoryId)
        }
    }

    init {
        // Each playlist reopens its own last group (or the group just chosen for it).
        viewModelScope.launch {
            playlistId.filterNotNull().collect { pid ->
                val chosen = pendingCategory
                pendingCategory = null
                val keepCommon = category.value == CategoryIds.ALL_FAVORITES && chosen == null
                if (!keepCommon) {
                    category.value = chosen ?: (graph.options.load().raw[Opt.P_GUIDE_GROUP + pid] as? String) ?: CategoryIds.ALL
                }
            }
        }
    }

    fun shiftWindow(hours: Int) {
        windowStart.value += hours * 3_600_000L
    }

    private val nowRequests = MutableStateFlow(0)

    /** Increments on every "Now" so the grid scrolls back even when the window itself is unchanged. */
    val scrollToNowRequests: StateFlow<Int> = nowRequests.asStateFlow()

    fun resetWindow() {
        windowStart.value = defaultWindowStart()
        nowRequests.value += 1
    }

    private val activeId: StateFlow<Long?> = playlistId.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The playlist in use (its groups are expanded in the groups list). */
    val activePlaylistId: StateFlow<Long?> get() = activeId

    /** The rows on screen: portals that send the guide per channel are asked for these channels. */
    fun showRows(rows: List<GuideRow>) {
        rows.groupBy { it.channel.playlistId }.forEach { (pid, list) ->
            graph.epg.requestChannels(pid, list.mapNotNull { it.channel.epgChannelId })
        }
        visibleChannels.value = rows.map { it.channel }
    }

    private val visibleChannels = MutableStateFlow<List<Channel>>(emptyList())

    init {
        // Earlier hours on screen: the channels' own archive listings fill the past days the guide has no
        // programmes for (Xtream; the XMLTV guide usually starts today).
        viewModelScope.launch {
            combine(visibleChannels, windowStart) { channels, start -> channels to start }
                .debounce(300)
                .collect { (channels, start) ->
                    if (start >= nowMs() - 65 * 60_000L) return@collect
                    channels.filter { it.catchupDays > 0 }.groupBy { it.playlistId }.forEach { (pid, list) -> graph.epg.requestArchive(pid, list) }
                }
        }
    }

    /** Starts a guide import for the active playlist (no-op if one is already running). */
    fun refreshGuide() {
        activeId.value?.let { graph.epg.start(it) }
    }

    /** Live now → play live; ended within the archive window → catch-up; otherwise nothing to play yet. */
    fun actionFor(channel: Channel, programme: Programme?): GuideAction {
        val now = nowMs()
        if (programme == null || programme.isOnAt(now)) {
            return GuideAction.Play(PlaybackRequest(channel.playlistId, ContentKind.LIVE, channel.id, contextId = category.value))
        }
        if (programme.startMs > now) return GuideAction.Upcoming
        return if (channel.canCatchUp(programme, now)) {
            GuideAction.Play(
                PlaybackRequest(
                    playlistId = channel.playlistId, kind = ContentKind.CATCHUP, itemId = channel.id,
                    startMs = programme.startMs, endMs = programme.stopMs, titleHint = programme.title,
                ),
            )
        } else {
            GuideAction.NotAvailable
        }
    }

    private data class Params(val pid: Long?, val category: String, val start: Long, val include: Boolean, val blocked: Boolean)

    companion object {
        const val WINDOW_MS = 12 * 3_600_000L

        /** Half an hour before now, rounded down to the half hour. */
        fun defaultWindowStart(now: Long = nowMs()): Long {
            val half = 30 * 60_000L
            return (now / half) * half - half
        }
    }
}
