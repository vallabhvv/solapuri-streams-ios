package top.iptv18.streams.feature.catalog

import androidx.lifecycle.ViewModel
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.Programme

/**
 * Live TV with a preview window: the highlighted channel plays next to the list. Android plays it with ExoPlayer
 * (and hands the running stream to the full-screen player); iOS with VLC. The screens see only this.
 */
expect class LiveViewModel(graph: StreamsGraph) : BrowseViewModel<Channel> {
    override fun page(playlistId: Long, categoryId: String, includeLocked: Boolean): Flow<PagingData<Channel>>

    /** Programme on air now, keyed by channel guide key (epgChannelId). */
    val nowPlaying: StateFlow<Map<String, Programme>>

    /** The channels on screen: portals that send the guide per channel are asked for these. */
    fun showChannels(channels: List<Channel>)

    /** Zapping in the player stays within the category the channel was opened from. */
    fun playRequest(channel: Channel): PlaybackRequest

    val preview: StateFlow<LivePreviewState>
    fun preview(channel: Channel)

    /** The phone was turned: preview the channel the other screen was playing (see [LiveSpot]). */
    fun previewById(playlistId: Long, channelId: String)

    /** Previews the channel [step] places away in [order] (wrapping), for next/previous buttons. */
    fun previewNeighbour(order: List<Channel>, step: Int)

    /** Going full screen on the previewed channel: hands its running stream to the player. False = nothing handed. */
    fun handOffPreview(): Boolean

    /** Closes the preview stream (leaving the screen); the channel stays selected. */
    fun suspendPreview()

    /** The screen is visible again: continue or reopen the preview. */
    fun resumePreview()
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

/** Multi-screen windows at most. */
const val MULTI_MAX_SLOTS = 4

/** One multi-screen window: the channel shown in it, or empty. */
data class MultiSlot(
    val channel: Channel? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

data class MultiScreenState(
    /** Number of windows on screen: 2, 3 or 4. */
    val slotCount: Int = 2,
    val slots: List<MultiSlot> = List(MULTI_MAX_SLOTS) { MultiSlot() },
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

internal fun MultiScreenState.withSlot(index: Int, slot: MultiSlot) =
    copy(slots = slots.toMutableList().also { it[index] = slot })

/** Multi-screen: 2–4 live channels at once, each in its own player; only the selected window has sound. */
expect class MultiScreenViewModel(graph: StreamsGraph) : ViewModel {
    val state: StateFlow<MultiScreenState>
    fun setSlotCount(count: Int)
    fun selectAudio(slot: Int)
    fun assign(slot: Int, channel: Channel)
    fun retry(slot: Int)
    fun clear(slot: Int)

    /** Stops every stream while the screen is not visible (closes the provider connections). */
    fun pauseAll()
    fun resumeAll()

    val includeLocked: StateFlow<Boolean>
    val pickerCategories: StateFlow<List<CategoryItem>>
    val selectedPickerCategory: StateFlow<String>
    val query: StateFlow<String>
    val pickerChannels: StateFlow<List<Channel>>
    fun selectPickerCategory(id: String)
    fun setQuery(text: String)
}
