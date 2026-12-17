package top.iptv18.streams.core.data.media

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import top.iptv18.streams.core.data.UserFacingException
import top.iptv18.streams.core.model.PlaybackRequest

// shortcut: no downloads or recordings on iOS yet (phase 5: background URLSession downloads); actions say so.
class IosMediaDownloads : MediaDownloads {
    override val jobs: StateFlow<List<MediaJob>> = MutableStateFlow(emptyList())
    override val recordingChannels: Flow<Set<String>> = flowOf(emptySet())
    private fun later(): Nothing = throw UserFacingException("Downloads and recordings come in a later update on iPhone and iPad.")
    override suspend fun downloadMovie(playlistId: Long, movieId: String): Long = later()
    override suspend fun downloadEpisode(playlistId: Long, episodeId: String): Long = later()
    override suspend fun downloadCatchUp(request: PlaybackRequest, programme: String, channelName: String): Long = later()
    override suspend fun record(playlistId: Long, channelId: String, stopAtMs: Long, programme: String?): Long = later()
    override fun stopRecording(id: Long) = Unit
    override fun cancel(id: Long) = Unit
    override fun retry(id: Long) = Unit
    override fun remove(id: Long, deleteFile: Boolean) = Unit
}