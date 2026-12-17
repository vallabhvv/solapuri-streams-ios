package top.iptv18.streams.feature.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.data.media.MediaJob
import top.iptv18.streams.core.data.media.MediaKind
import top.iptv18.streams.core.data.userMessage
import top.iptv18.streams.core.model.PlaybackRequest

/** Downloads and recordings: the Downloads screen and the Download buttons (phone and TV). */
class MediaViewModel(private val graph: StreamsGraph) : ViewModel() {
    private val media = graph.media
    val jobs: StateFlow<List<MediaJob>> = media.jobs

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun clearMessage() {
        _message.value = null
    }

    /** The newest job for an item (to show its download state next to it). */
    fun jobFor(list: List<MediaJob>, kind: MediaKind, itemId: String): MediaJob? =
        list.firstOrNull { it.kind == kind && it.itemId == itemId && it.status.name != "CANCELLED" }

    fun downloadMovie(playlistId: Long, movieId: String) = launch("Downloading to Download/Solapuri/Movie") { media.downloadMovie(playlistId, movieId) }
    fun downloadEpisode(playlistId: Long, episodeId: String) = launch("Downloading to Download/Solapuri/Series") { media.downloadEpisode(playlistId, episodeId) }
    /** Every episode of a show, one after another (downloads run one at a time). */
    fun downloadSeries(playlistId: Long, seriesId: String) = launch("Downloading the show's episodes to Download/Solapuri/Series") {
        graph.catalog.refreshSeries(playlistId, seriesId)
        val episodes = graph.catalog.seriesDetails(playlistId, seriesId).first()?.episodes.orEmpty()
        if (episodes.isEmpty()) throw top.iptv18.streams.core.data.UserFacingException("No episodes found for this show.")
        episodes.forEach { media.downloadEpisode(playlistId, it.id) }
    }

    fun downloadCatchUp(request: PlaybackRequest, programme: String, channelName: String) =
        launch("Downloading to Download/Solapuri/Catch-Up") { media.downloadCatchUp(request, programme, channelName) }

    /** Quick-record control used by the TV live preview; the player still offers programme-end and other durations. */
    fun recordLive(playlistId: Long, channelId: String, stopAtMs: Long, programme: String?) =
        launch("Recording to Download/Solapuri/Recordings") {
            // Settings › Other › Recording › Stop recording after program end (only when recording a programme).
            val pad = if (programme != null) graph.options.options.value.int(top.iptv18.streams.core.data.Opt.RECORD_AFTER) * 60_000L else 0L
            media.record(playlistId, channelId, stopAtMs + pad, programme)
        }

    fun stopRecording(id: Long) = media.stopRecording(id)
    fun cancel(id: Long) = media.cancel(id)
    fun retry(id: Long) = media.retry(id)
    fun remove(id: Long, deleteFile: Boolean) = media.remove(id, deleteFile)

    private fun launch(done: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            _message.value = try {
                block()
                done
            } catch (e: Exception) {
                e.userMessage()
            }
        }
    }
}
