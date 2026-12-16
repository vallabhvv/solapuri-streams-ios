package top.iptv18.streams.feature.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.iptv18.streams.core.data.AppGraph
import top.iptv18.streams.core.data.userMessage
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.player.StreamsPlayers

/** One multi-screen window: the channel shown in it, or empty. */
data class MultiSlot(
    val channel: Channel? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

data class MultiScreenState(
    /** Number of windows on screen: 2, 3 or 4. */
    val slotCount: Int = 2,
    val slots: List<MultiSlot> = List(MultiScreenViewModel.MAX_SLOTS) { MultiSlot() },
    /** The window whose sound is on; the others are muted. */
    val audioSlot: Int = 0,
    /** The provider's simultaneous-connection limit, when it reports one (Xtream `max_connections`). */
    val maxConnections: Int? = null,
) {
    val visibleSlots: List<MultiSlot> get() = slots.take(slotCount)
    val activeStreams: Int get() = visibleSlots.count { it.channel != null }

    /** More streams than the provider allows: the extra ones are likely to be refused. */
    val overConnectionLimit: Boolean get() = maxConnections != null && maxConnections > 0 && activeStreams > maxConnections
}

/**
 * Multi-screen: 2–4 live channels at once. Each window has its own player. Only the selected window has sound
 * and audio focus, so the players do not pause each other. Shared by the phone and TV apps.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class MultiScreenViewModel(private val graph: AppGraph) : ViewModel() {

    private val players = arrayOfNulls<ExoPlayer>(MAX_SLOTS)
    private val loadJobs = arrayOfNulls<Job>(MAX_SLOTS)
    private val _state = MutableStateFlow(MultiScreenState())
    val state: StateFlow<MultiScreenState> = _state.asStateFlow()

    private val playlist = graph.playlists.activePlaylist
    private val playlistId = playlist.map { it?.id }.distinctUntilChanged()

    init {
        viewModelScope.launch {
            playlist.collect { p -> _state.update { it.copy(maxConnections = p?.maxConnections) } }
        }
        // A different playlist invalidates every window.
        viewModelScope.launch {
            var first = true
            playlistId.collect {
                if (!first) (0 until MAX_SLOTS).forEach(::clear)
                first = false
            }
        }
    }

    /** The player for a window, or null while the window is empty. */
    fun player(slot: Int): Player? = players[slot]

    fun setSlotCount(count: Int) {
        val n = count.coerceIn(2, MAX_SLOTS)
        (n until MAX_SLOTS).forEach(::clear)
        _state.update { s -> s.copy(slotCount = n, audioSlot = if (s.audioSlot >= n) 0 else s.audioSlot) }
        applyAudio()
    }

    /** Gives the sound (and audio focus) to [slot]. */
    fun selectAudio(slot: Int) {
        _state.update { it.copy(audioSlot = slot) }
        applyAudio()
    }

    fun assign(slot: Int, channel: Channel) {
        loadJobs[slot]?.cancel()
        // Created before the state changes, so the screen can attach the video surface straight away.
        val player = players[slot] ?: StreamsPlayers.create(graph.appContext, handleAudioFocus = false).also {
            it.addListener(SlotListener(slot))
            players[slot] = it
        }
        player.stop()
        _state.update { it.withSlot(slot, MultiSlot(channel = channel, loading = true)) }
        loadJobs[slot] = viewModelScope.launch {
            try {
                val item = graph.playback.resolve(PlaybackRequest(channel.playlistId, ContentKind.LIVE, channel.id))
                player.setMediaItem(StreamsPlayers.mediaItem(item))
                player.prepare()
                player.playWhenReady = true
                if (_state.value.activeStreams == 1) _state.update { it.copy(audioSlot = slot) } // first channel gets the sound
                applyAudio()
                runCatching { graph.playback.saveProgress(item, 0, 0) } // "Recently watched"
            } catch (e: Exception) {
                _state.update { it.withSlot(slot, MultiSlot(channel = channel, error = e.userMessage())) }
            }
        }
    }

    fun retry(slot: Int) {
        _state.value.slots[slot].channel?.let { assign(slot, it) }
    }

    fun clear(slot: Int) {
        loadJobs[slot]?.cancel()
        players[slot]?.let {
            it.stop()
            it.clearMediaItems()
        }
        _state.update { it.withSlot(slot, MultiSlot()) }
    }

    /**
     * Stops every stream while the screen is not visible: this closes the provider connections (pausing live TV
     * would keep them open and fall behind live). The channels stay assigned; [resumeAll] reconnects.
     */
    fun pauseAll() = players.forEach { it?.stop() }

    fun resumeAll() = players.forEachIndexed { i, p ->
        if (p != null && p.mediaItemCount > 0 && p.playbackState == Player.STATE_IDLE) {
            // Show the spinner while reconnecting rather than a black window.
            _state.update { s -> s.withSlot(i, s.slots[i].copy(loading = true, error = null)) }
            p.prepare()
            p.play()
        }
    }

    private fun applyAudio() {
        val audio = _state.value.audioSlot
        players.forEachIndexed { i, p ->
            p ?: return@forEachIndexed
            p.volume = if (i == audio) 1f else 0f
            p.setAudioAttributes(StreamsPlayers.audioAttributes, i == audio)
        }
    }

    private inner class SlotListener(private val slot: Int) : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                _state.update { s -> s.withSlot(slot, s.slots[slot].copy(loading = false, error = null)) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val message = StreamsPlayers.describe(error)
            _state.update { s -> s.withSlot(slot, s.slots[slot].copy(loading = false, error = message)) }
        }
    }

    // ---- Channel picker ----

    val includeLocked: StateFlow<Boolean> = graph.parental.includeLocked.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val lockedLive = playlistId.flatMapLatest { pid ->
        if (pid == null) flowOf(emptySet()) else graph.parental.lockedKeys(pid)
    }.map { keys -> keys.filter { it.startsWith("LIVE:") }.map { it.substringAfter(':') }.toSet() }

    /** All, Favourites, then live categories; locked categories are left out until the PIN is entered. */
    val pickerCategories: StateFlow<List<CategoryItem>> = combine(
        playlistId.flatMapLatest { pid -> if (pid == null) flowOf(emptyList()) else graph.catalog.categories(pid, ContentKind.LIVE) },
        lockedLive,
        includeLocked,
    ) { list, locked, include ->
        listOf(CategoryItem(CategoryIds.ALL, "All"), CategoryItem(CategoryIds.FAVORITES, "Favourites")) +
            list.filter { include || it.id !in locked }.map { CategoryItem(it.id, it.name) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val pickerCategory = MutableStateFlow(CategoryIds.ALL)
    val selectedPickerCategory: StateFlow<String> = pickerCategory.asStateFlow()
    private val pickerQuery = MutableStateFlow("")
    val query: StateFlow<String> = pickerQuery.asStateFlow()

    val pickerChannels: StateFlow<List<Channel>> = combine(
        playlistId,
        pickerCategory,
        pickerQuery.debounce(250),
        includeLocked,
    ) { pid, cat, q, include -> PickerParams(pid, cat, q.trim(), include) }
        .mapLatest { p ->
            when {
                p.pid == null -> emptyList()
                p.query.length >= 2 -> graph.catalog.search(p.pid, p.query, p.include, limit = 200).channels
                else -> graph.catalog.guideChannels(p.pid, p.category, p.include, limit = 500)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun selectPickerCategory(id: String) {
        pickerCategory.value = id
    }

    fun setQuery(text: String) {
        pickerQuery.value = text
    }

    private data class PickerParams(val pid: Long?, val category: String, val query: String, val include: Boolean)

    override fun onCleared() {
        players.forEach { it?.release() }
        players.fill(null)
        super.onCleared()
    }

    companion object {
        const val MAX_SLOTS = 4
    }
}

private fun MultiScreenState.withSlot(index: Int, slot: MultiSlot) =
    copy(slots = slots.toMutableList().also { it[index] = slot })
