package top.iptv18.streams.feature.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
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
import top.iptv18.streams.core.data.AppGraph
import top.iptv18.streams.core.data.PinResult
import top.iptv18.streams.core.data.userMessage
import top.iptv18.streams.core.player.PlayerHandoff
import top.iptv18.streams.core.player.StreamsPlayers
import top.iptv18.streams.core.model.Category
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.Movie
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.Programme
import top.iptv18.streams.core.model.Series


/**
 * Shared browsing logic for Live TV, Movies and Series: virtual categories (All, Favourites, Recently watched)
 * followed by the provider's categories, and a paged item list for the selected category.
 * Parental control: locked categories are hidden from All/Favourites/Recent and need the PIN to open.
 */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class BrowseViewModel<T : Any>(protected val graph: AppGraph, val kind: ContentKind) : ViewModel() {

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
            val at = System.currentTimeMillis() + minutes * 60_000L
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
class LiveViewModel(graph: AppGraph) : BrowseViewModel<Channel>(graph, ContentKind.LIVE) {
    override fun page(playlistId: Long, categoryId: String, includeLocked: Boolean) =
        graph.catalog.channels(playlistId, categoryId, includeLocked)

    /** Programme on air now, keyed by channel guide key (epgChannelId). */
    val nowPlaying: StateFlow<Map<String, Programme>> = playlistId.flatMapLatest { pid ->
        if (pid == null) flowOf(emptyMap()) else graph.epg.nowPlaying(pid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** The channels on screen: portals that send the guide per channel are asked for these. */
    fun showChannels(channels: List<Channel>) {
        channels.groupBy { it.playlistId }.forEach { (pid, list) -> graph.epg.requestChannels(pid, list.mapNotNull { it.epgChannelId }) }
    }

    /** Zapping in the player stays within the category the channel was opened from. */
    fun playRequest(channel: Channel) =
        PlaybackRequest(channel.playlistId, ContentKind.LIVE, channel.id, contextId = selectedCategory.value)

    // ---- Preview: the highlighted channel plays in a window next to the list ----

    private val _previewPlayer = MutableStateFlow<ExoPlayer?>(null)
    private val previewEngine: ExoPlayer? get() = _previewPlayer.value
    private var previewJob: Job? = null
    private var previewAttempt = 0
    private val _preview = MutableStateFlow(LivePreviewState())
    val preview: StateFlow<LivePreviewState> = _preview.asStateFlow()

    /** The preview's player (null until a channel has been previewed, or while it is in the full-screen player). */
    val previewPlayer: StateFlow<Player?> = _previewPlayer.asStateFlow()

    /** The Live TV screen is visible: previews may play. */
    private var active = false

    private val previewListener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY) _preview.update { it.copy(loading = false, error = null) }
        }

        // The spinner goes as soon as the new channel's picture is on screen.
        override fun onRenderedFirstFrame() {
            noSignalJob?.cancel()
            _preview.update { it.copy(loading = false, error = null) }
            // Deinterlace Auto: the stream turned out interlaced; it continues in a deinterlacing player (once per
            // stream, remembered), so full screen later continues it without a reload.
            val item = previewItem
            if (StreamsPlayers.updateDeinterlace(graph.appContext, previewEngine, item) && item != null) {
                newPreviewPlayer(deinterlace = true).apply {
                    setMediaItem(StreamsPlayers.mediaItem(item))
                    prepare()
                    playWhenReady = true
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            _preview.update { it.copy(warning = StreamsPlayers.unsupportedAudio(tracks)?.let { name -> "No sound: $name is not supported on this device" }) }
        }

        override fun onPlayerError(error: PlaybackException) {
            // The device's video effects pipeline failed: the channel plays again without deinterlacing.
            val failedItem = previewItem
            if (StreamsPlayers.isEffectsFailure(previewEngine, error) && failedItem != null) {
                newPreviewPlayer(deinterlace = false).apply {
                    setMediaItem(StreamsPlayers.mediaItem(failedItem))
                    prepare()
                    playWhenReady = true
                }
                return
            }
            // Providers often refuse a new connection while the previous one is still closing (fast
            // channel switching). Network/HTTP errors are retried twice with a short pause before showing them.
            val current = _preview.value.channel
            if (current != null && StreamsPlayers.isRetryable(error) && previewAttempt < PREVIEW_RETRIES) {
                val next = previewAttempt + 1
                previewJob = viewModelScope.launch {
                    kotlinx.coroutines.delay(1_200L * next)
                    if (_preview.value.channel?.id == current.id) preview(current, next)
                }
                return
            }
            _preview.update { it.copy(loading = false, error = StreamsPlayers.describe(error)) }
        }
    }

    init {
        // When the full-screen player closes, the preview continues with the stream it hands back.
        viewModelScope.launch {
            PlayerHandoff.fullPlayerOpen.collect { open ->
                // A Live TV screen opened while the player runs (for example in picture-in-picture) shows its channel.
                if (open) _preview.update { it.copy(elsewhere = true, channel = it.channel ?: PlayerHandoff.channelInPlayer.value) } else if (active) resumePreview() else _preview.update { it.copy(elsewhere = false) }
            }
        }
    }

    /**
     * Plays [channel] in the preview window (switching from whatever was playing) and loads its guide for the
     * next few hours. Only one stream is open at a time, so this never uses more than one provider connection:
     * while the full-screen player (or its picture-in-picture window) is open, the channel plays there instead.
     */
    fun preview(channel: Channel) = preview(channel, attempt = 0)

    /** The phone was turned: preview the channel the other screen was playing (see [LiveSpot]). */
    fun previewById(playlistId: Long, channelId: String) {
        if (_preview.value.channel?.id == channelId || PlayerHandoff.fullPlayerOpen.value) return
        viewModelScope.launch {
            val channel = runCatching { graph.catalog.channel(playlistId, channelId) }.getOrNull() ?: return@launch
            if (_preview.value.channel?.id != channelId) preview(channel)
        }
    }

    private fun preview(channel: Channel, attempt: Int) {
        previewJob?.cancel()
        previewAttempt = attempt
        if (PlayerHandoff.fullPlayerOpen.value) {
            _preview.value = LivePreviewState(channel = channel, elsewhere = true, programmes = _preview.value.programmes.takeIf { _preview.value.channel?.id == channel.id }.orEmpty())
            PlayerHandoff.sendToFullPlayer(playRequest(channel))
            loadProgrammes(channel)
            return
        }
        // No stop() here: the last picture stays until the new channel's first frame (set-top box feel); the
        // new item replaces the old stream, so there is still only one connection.
        _preview.value = LivePreviewState(channel = channel, loading = true, programmes = if (attempt > 0) _preview.value.programmes else emptyList())
        loadProgrammes(channel)
        previewJob = viewModelScope.launch {
            try {
                val item = graph.playback.resolve(playRequest(channel))
                previewItem = item
                // DRM streams need a player without the deinterlacing pipeline; known interlaced ones a player with it.
                val player = previewEngine?.takeIf { StreamsPlayers.suits(graph.appContext, it, item) } ?: newPreviewPlayer(StreamsPlayers.wantsDeinterlace(graph.appContext, item))
                player.setMediaItem(StreamsPlayers.mediaItem(item))
                player.prepare()
                player.playWhenReady = true
                runCatching { graph.playback.saveProgress(item, 0, 0) } // "Recently watched"
                armNoSignal(channel)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _preview.update { it.copy(loading = false, error = e.userMessage()) }
            }
        }
    }

    /** The stream in the preview (for the deinterlacing choice). */
    private var previewItem: top.iptv18.streams.core.model.PlayableItem? = null

    /** Replaces the preview's player (released) by a new one, with or without the deinterlacing pipeline. */
    private fun newPreviewPlayer(deinterlace: Boolean): ExoPlayer {
        previewEngine?.let { old ->
            old.removeListener(previewListener)
            old.release()
        }
        return StreamsPlayers.create(graph.appContext, deinterlace = deinterlace).also { p ->
            p.addListener(previewListener)
            _previewPlayer.value = p
        }
    }

    private var noSignalJob: Job? = null

    /**
     * Connected but no picture (channel off air at the provider): after a while say so instead of spinning.
     * Independent of [previewJob], so it also covers a stream handed back by the full-screen player.
     */
    private fun armNoSignal(channel: Channel) {
        noSignalJob?.cancel()
        noSignalJob = viewModelScope.launch {
            kotlinx.coroutines.delay(15_000)
            val s = _preview.value
            if (s.loading && !s.elsewhere && s.channel?.id == channel.id) {
                _preview.update { it.copy(loading = false, error = "No signal: this channel isn't sending a picture right now.") }
            }
        }
    }

    /** Previews the channel [step] places away in [order] (wrapping), for next/previous buttons and D-pad. */
    fun previewNeighbour(order: List<Channel>, step: Int) {
        val current = _preview.value.channel
        if (current == null) {
            order.firstOrNull()?.let(::preview)
            return
        }
        val index = order.indexOfFirst { it.id == current.id }
        if (index < 0 || order.isEmpty()) return
        preview(order[(index + step).mod(order.size)])
    }

    private fun loadProgrammes(channel: Channel) {
        viewModelScope.launch {
            val key = channel.epgChannelId ?: return@launch
            // Portals that send the guide per channel: fetch this channel's first.
            runCatching { graph.epg.ensureChannels(channel.playlistId, listOf(key)) }
            val now = System.currentTimeMillis()
            // 12 hours either side: the guide under the preview shows the 5 programmes before (catch-up) and after.
            val list = runCatching { graph.epg.schedule(channel.playlistId, key, now - 12 * 3_600_000L, now + 12 * 3_600_000L) }
                .getOrDefault(emptyList())
                .sortedBy { it.startMs }
            _preview.update { if (it.channel?.id == channel.id) it.copy(programmes = list) else it }
        }
    }

    /**
     * Going full screen on the channel the preview is playing: hands its running player to the full-screen
     * player (which continues it without reloading). Returns false when there is nothing to hand over; the caller
     * then just opens the player.
     */
    fun handOffPreview(): Boolean {
        val engine = previewEngine ?: return false
        val state = _preview.value
        val channel = state.channel ?: return false
        if (state.error != null || engine.playbackState == Player.STATE_IDLE || engine.playerError != null) return false
        previewJob?.cancel()
        engine.removeListener(previewListener)
        _previewPlayer.value = null
        PlayerHandoff.park(engine, PlayerHandoff.mediaIdFor(playRequest(channel)), channel)
        _preview.update { it.copy(elsewhere = true) }
        return true
    }

    /** Closes the preview stream (leaving the screen); the channel stays selected. */
    fun suspendPreview() {
        active = false
        previewJob?.cancel()
        previewEngine?.stop()
    }

    /**
     * The Live TV screen is visible again: continue with the stream the full-screen player handed back (it may be
     * another channel if the user switched there), or reopen the selected channel.
     */
    fun resumePreview() {
        active = true
        if (PlayerHandoff.fullPlayerOpen.value) {
            _preview.update { it.copy(elsewhere = true, channel = it.channel ?: PlayerHandoff.channelInPlayer.value) }
            return
        }
        val handed = PlayerHandoff.take()
        if (handed != null) {
            previewEngine?.let { old ->
                old.removeListener(previewListener)
                old.release()
            }
            handed.player.addListener(previewListener)
            _previewPlayer.value = handed.player
            previewItem = null // the handed stream may be another channel
            val channel = handed.channel ?: _preview.value.channel
            val sameChannel = channel?.id == _preview.value.channel?.id
            _preview.value = LivePreviewState(
                channel = channel,
                loading = handed.player.playbackState != Player.STATE_READY,
                programmes = if (sameChannel) _preview.value.programmes else emptyList(),
            )
            if (channel != null && !sameChannel) loadProgrammes(channel)
            if (channel != null && _preview.value.loading) armNoSignal(channel)
            return
        }
        _preview.update { it.copy(elsewhere = false) }
        val channel = _preview.value.channel ?: return
        if (previewEngine == null || previewEngine?.playbackState == Player.STATE_IDLE) preview(channel)
    }

    override fun onCleared() {
        previewEngine?.release()
        _previewPlayer.value = null
        super.onCleared()
    }

    private companion object {
        const val PREVIEW_RETRIES = 2
    }
}

/** What the live preview window shows. */
data class LivePreviewState(
    val channel: Channel? = null,
    val loading: Boolean = false,
    val error: String? = null,
    /** Playing, but with a problem worth telling the user (for example audio the device cannot decode). */
    val warning: String? = null,
    /** Current and upcoming programmes of [channel] (current first), for the now/next panel. */
    val programmes: List<Programme> = emptyList(),
    /** The stream is playing in the full-screen player or its picture-in-picture window, not here. */
    val elsewhere: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MoviesViewModel(graph: AppGraph) : BrowseViewModel<Movie>(graph, ContentKind.MOVIE) {
    override fun page(playlistId: Long, categoryId: String, includeLocked: Boolean) =
        graph.catalog.movies(playlistId, categoryId, includeLocked)

    /** "Recently added" carousel above the grid. */
    val featured: StateFlow<List<Movie>> = combine(playlistId, includeLocked) { pid, include -> pid to include }
        .flatMapLatest { (pid, include) -> if (pid == null) flowOf(emptyList()) else graph.catalog.latestMovies(pid, include) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@OptIn(ExperimentalCoroutinesApi::class)
class SeriesViewModel(graph: AppGraph) : BrowseViewModel<Series>(graph, ContentKind.SERIES) {
    override fun page(playlistId: Long, categoryId: String, includeLocked: Boolean) =
        graph.catalog.series(playlistId, categoryId, includeLocked)

    /** "Top rated" carousel above the grid. */
    val featured: StateFlow<List<Series>> = combine(playlistId, includeLocked) { pid, include -> pid to include }
        .flatMapLatest { (pid, include) -> if (pid == null) flowOf(emptyList()) else graph.catalog.topRatedSeries(pid, include) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}
