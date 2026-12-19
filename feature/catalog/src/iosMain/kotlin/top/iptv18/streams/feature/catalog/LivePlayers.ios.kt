package top.iptv18.streams.feature.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.data.nowMs
import top.iptv18.streams.core.data.userMessage
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.Programme
import top.iptv18.streams.core.player.VideoEngine
import top.iptv18.streams.core.player.VideoEngineListener
import top.iptv18.streams.core.player.VideoEngines

private const val NO_PICTURE = "The stream could not be played."
private const val DRM = "This stream is protected (DRM) and cannot play on iPhone or iPad."

/**
 * iOS Live TV: the preview plays in a VLC engine. Same rules as Android's: one provider connection at a time, two
 * quick retries (providers refuse a new connection while the old one closes), "no signal" after 15 s without picture.
 * shortcut: going full screen reopens the channel in the player (1–2 s) instead of handing the running stream over.
 */
@OptIn(ExperimentalCoroutinesApi::class)
actual class LiveViewModel actual constructor(graph: StreamsGraph) : BrowseViewModel<Channel>(graph, ContentKind.LIVE) {

    actual override fun page(playlistId: Long, categoryId: String, includeLocked: Boolean) =
        graph.catalog.channels(playlistId, categoryId, includeLocked)

    actual val nowPlaying: StateFlow<Map<String, Programme>> = playlistId.flatMapLatest { pid ->
        if (pid == null) flowOf(emptyMap()) else graph.epg.nowPlaying(pid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    actual fun showChannels(channels: List<Channel>) {
        channels.groupBy { it.playlistId }.forEach { (pid, list) -> graph.epg.requestChannels(pid, list.mapNotNull { it.epgChannelId }) }
    }

    actual fun playRequest(channel: Channel): PlaybackRequest =
        PlaybackRequest(channel.playlistId, ContentKind.LIVE, channel.id, contextId = selectedCategory.value)

    private val _preview = MutableStateFlow(LivePreviewState())
    actual val preview: StateFlow<LivePreviewState> = _preview.asStateFlow()

    private val _engine = MutableStateFlow<VideoEngine?>(null)

    /** The preview's engine (its view is shown by the screen); null until a channel was previewed. */
    val engine: StateFlow<VideoEngine?> = _engine.asStateFlow()

    private var previewJob: Job? = null
    private var noSignalJob: Job? = null
    private var attempt = 0
    private var fallback: String? = null
    private var headers: Map<String, String> = emptyMap()

    private val listener = object : VideoEngineListener {
        override fun onOpening() = Unit
        override fun onBuffering(buffering: Boolean) = Unit
        override fun onPlaying(playing: Boolean) {
            if (playing) shown()
        }
        override fun onFirstFrame() = shown()
        override fun onEnded() = Unit
        override fun onError(message: String) = failed()
    }

    private fun shown() {
        noSignalJob?.cancel()
        _preview.update { it.copy(loading = false, error = null) }
    }

    private fun failed() {
        val current = _preview.value.channel ?: return
        fallback?.let { url ->
            fallback = null
            _engine.value?.open(url, headers, 0L)
            return
        }
        if (attempt < PREVIEW_RETRIES) {
            val next = attempt + 1
            previewJob = viewModelScope.launch {
                delay(1_200L * next)
                if (_preview.value.channel?.id == current.id) preview(current, next)
            }
            return
        }
        _preview.update { it.copy(loading = false, error = NO_PICTURE) }
    }

    actual fun preview(channel: Channel) = preview(channel, 0)

    actual fun previewById(playlistId: Long, channelId: String) {
        if (_preview.value.channel?.id == channelId) return
        viewModelScope.launch {
            val channel = runCatching { graph.catalog.channel(playlistId, channelId) }.getOrNull() ?: return@launch
            if (_preview.value.channel?.id != channelId) preview(channel)
        }
    }

    private fun preview(channel: Channel, attempt: Int) {
        previewJob?.cancel()
        this.attempt = attempt
        _preview.value = LivePreviewState(channel = channel, loading = true, programmes = if (attempt > 0) _preview.value.programmes else emptyList())
        loadProgrammes(channel)
        previewJob = viewModelScope.launch {
            try {
                val item = graph.playback.resolve(playRequest(channel))
                if (item.drm != null) {
                    _preview.update { it.copy(loading = false, error = DRM) }
                    return@launch
                }
                fallback = item.fallbackUrl
                headers = item.headers
                val engine = _engine.value ?: VideoEngines.create().also {
                    it.setListener(listener)
                    _engine.value = it
                }
                engine.open(item.url, item.headers, 0L)
                runCatching { graph.playback.saveProgress(item, 0, 0) } // "Recently watched"
                armNoSignal(channel)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _preview.update { it.copy(loading = false, error = e.userMessage()) }
            }
        }
    }

    private fun armNoSignal(channel: Channel) {
        noSignalJob?.cancel()
        noSignalJob = viewModelScope.launch {
            delay(15_000)
            val s = _preview.value
            if (s.loading && s.channel?.id == channel.id) {
                _preview.update { it.copy(loading = false, error = "No signal: this channel isn't sending a picture right now.") }
            }
        }
    }

    actual fun previewNeighbour(order: List<Channel>, step: Int) {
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
            runCatching { graph.epg.ensureChannels(channel.playlistId, listOf(key)) }
            val now = nowMs()
            val list = runCatching { graph.epg.schedule(channel.playlistId, key, now - 12 * 3_600_000L, now + 12 * 3_600_000L) }
                .getOrDefault(emptyList())
                .sortedBy { it.startMs }
            _preview.update { if (it.channel?.id == channel.id) it.copy(programmes = list) else it }
        }
    }

    actual fun handOffPreview(): Boolean = false

    private var stopped = false

    actual fun suspendPreview() {
        stopped = true
        previewJob?.cancel()
        noSignalJob?.cancel()
        _engine.value?.stop()
    }

    actual fun resumePreview() {
        val channel = _preview.value.channel ?: return
        if (stopped) {
            stopped = false
            preview(channel)
        }
    }

    override fun onCleared() {
        _engine.value?.let {
            it.setListener(null)
            it.stop()
        }
        _engine.value = null
        super.onCleared()
    }

    private companion object {
        const val PREVIEW_RETRIES = 2
    }
}

/** iOS multi-screen: one VLC engine per window; the window with the sound is the only one not muted. */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
actual class MultiScreenViewModel actual constructor(private val graph: StreamsGraph) : ViewModel() {

    private val engines = arrayOfNulls<VideoEngine>(MULTI_MAX_SLOTS)
    private val loadJobs = arrayOfNulls<Job>(MULTI_MAX_SLOTS)
    private val _state = MutableStateFlow(MultiScreenState())
    actual val state: StateFlow<MultiScreenState> = _state.asStateFlow()

    private val playlist = graph.playlists.activePlaylist
    private val playlistId = playlist.map { it?.id }.distinctUntilChanged()

    init {
        viewModelScope.launch {
            playlist.collect { p -> _state.update { it.copy(maxConnections = p?.maxConnections) } }
        }
        viewModelScope.launch {
            var first = true
            playlistId.collect {
                if (!first) (0 until MULTI_MAX_SLOTS).forEach(::clear)
                first = false
            }
        }
    }

    /** The engine for a window, or null while the window is empty. */
    fun engine(slot: Int): VideoEngine? = engines[slot]

    actual fun setSlotCount(count: Int) {
        val n = count.coerceIn(2, MULTI_MAX_SLOTS)
        (n until MULTI_MAX_SLOTS).forEach(::clear)
        _state.update { s -> s.copy(slotCount = n, audioSlot = if (s.audioSlot >= n) 0 else s.audioSlot) }
        applyAudio()
    }

    actual fun selectAudio(slot: Int) {
        _state.update { it.copy(audioSlot = slot) }
        applyAudio()
    }

    actual fun assign(slot: Int, channel: Channel) {
        loadJobs[slot]?.cancel()
        val engine = engines[slot] ?: VideoEngines.create().also {
            it.setListener(SlotListener(slot))
            engines[slot] = it
        }
        engine.stop()
        _state.update { it.withSlot(slot, MultiSlot(channel = channel, loading = true)) }
        loadJobs[slot] = viewModelScope.launch {
            try {
                val item = graph.playback.resolve(PlaybackRequest(channel.playlistId, ContentKind.LIVE, channel.id))
                if (item.drm != null) error(DRM)
                urls[slot] = item.url to item.headers
                engine.open(item.url, item.headers, 0L)
                if (_state.value.activeStreams == 1) _state.update { it.copy(audioSlot = slot) } // first channel gets the sound
                applyAudio()
                runCatching { graph.playback.saveProgress(item, 0, 0) } // "Recently watched"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.withSlot(slot, MultiSlot(channel = channel, error = e.userMessage())) }
            }
        }
    }

    private val urls = arrayOfNulls<Pair<String, Map<String, String>>>(MULTI_MAX_SLOTS)

    actual fun retry(slot: Int) {
        _state.value.slots[slot].channel?.let { assign(slot, it) }
    }

    actual fun clear(slot: Int) {
        loadJobs[slot]?.cancel()
        engines[slot]?.stop()
        urls[slot] = null
        _state.update { it.withSlot(slot, MultiSlot()) }
    }

    private var paused = false

    actual fun pauseAll() {
        paused = true
        engines.forEach { it?.stop() }
    }

    actual fun resumeAll() {
        if (!paused) return
        paused = false
        engines.forEachIndexed { i, engine ->
            val (url, headers) = urls[i] ?: return@forEachIndexed
            if (engine == null) return@forEachIndexed
            _state.update { s -> s.withSlot(i, s.slots[i].copy(loading = true, error = null)) }
            engine.open(url, headers, 0L)
        }
        applyAudio()
    }

    private fun applyAudio() {
        val audio = _state.value.audioSlot
        engines.forEachIndexed { i, e -> e?.setMuted(i != audio) }
    }

    private inner class SlotListener(private val slot: Int) : VideoEngineListener {
        override fun onOpening() = Unit
        override fun onBuffering(buffering: Boolean) = Unit
        override fun onPlaying(playing: Boolean) {
            if (playing) ready()
        }
        override fun onFirstFrame() = ready()
        override fun onEnded() = Unit
        override fun onError(message: String) {
            _state.update { s -> s.withSlot(slot, s.slots[slot].copy(loading = false, error = NO_PICTURE)) }
        }

        private fun ready() {
            _state.update { s -> s.withSlot(slot, s.slots[slot].copy(loading = false, error = null)) }
        }
    }

    // ---- Channel picker (as on Android) ----

    actual val includeLocked: StateFlow<Boolean> = graph.parental.includeLocked.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val lockedLive = playlistId.flatMapLatest { pid ->
        if (pid == null) flowOf(emptySet()) else graph.parental.lockedKeys(pid)
    }.map { keys -> keys.filter { it.startsWith("LIVE:") }.map { it.substringAfter(':') }.toSet() }

    actual val pickerCategories: StateFlow<List<CategoryItem>> = combine(
        playlistId.flatMapLatest { pid -> if (pid == null) flowOf(emptyList()) else graph.catalog.categories(pid, ContentKind.LIVE) },
        lockedLive,
        includeLocked,
    ) { list, locked, include ->
        listOf(CategoryItem(CategoryIds.ALL, "All"), CategoryItem(CategoryIds.FAVORITES, "Favourites")) +
            list.filter { include || it.id !in locked }.map { CategoryItem(it.id, it.name) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val pickerCategory = MutableStateFlow(CategoryIds.ALL)
    actual val selectedPickerCategory: StateFlow<String> = pickerCategory.asStateFlow()
    private val pickerQuery = MutableStateFlow("")
    actual val query: StateFlow<String> = pickerQuery.asStateFlow()

    actual val pickerChannels: StateFlow<List<Channel>> = combine(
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

    actual fun selectPickerCategory(id: String) {
        pickerCategory.value = id
    }

    actual fun setQuery(text: String) {
        pickerQuery.value = text
    }

    private data class PickerParams(val pid: Long?, val category: String, val query: String, val include: Boolean)

    override fun onCleared() {
        engines.forEach {
            it?.setListener(null)
            it?.stop()
        }
        engines.fill(null)
        super.onCleared()
    }
}
