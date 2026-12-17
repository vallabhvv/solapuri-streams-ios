package top.iptv18.streams.core.data.media

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlaybackRequest

/** The folder downloads and recordings go to (Android: Download/Solapuri/...). */
const val MEDIA_ROOT = "Solapuri"

enum class MediaKind { RECORDING, MOVIE, EPISODE, CATCHUP }
enum class MediaStatus { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

/** A download or recording as shown in the app. */
data class MediaJob(
    val id: Long,
    val kind: MediaKind,
    val status: MediaStatus,
    val title: String,
    val subtitle: String?,
    val image: String?,
    val playlistId: Long,
    val itemId: String,
    val fileUri: String?,
    val folder: String,
    val fileName: String?,
    val bytes: Long,
    val totalBytes: Long?,
    val error: String?,
    val createdAt: Long,
    val finishedAt: Long?,
    val stopAtMs: Long?,
    /** Catch-up: programme start; recordings: when recording began. */
    val startMs: Long? = null,
) {
    val active: Boolean get() = status == MediaStatus.QUEUED || status == MediaStatus.RUNNING
    val progress: Float? get() = totalBytes?.takeIf { it > 0 }?.let { (bytes.toFloat() / it).coerceIn(0f, 1f) }
    val location: String get() = "Download/$MEDIA_ROOT/$folder" + (fileName?.let { "/$it" } ?: "")

    /** Plays the saved file in the app's player. */
    fun playRequest(): PlaybackRequest? = fileUri?.let { PlaybackRequest(playlistId, ContentKind.LOCAL, it, titleHint = title) }
}

/**
 * Downloads (movies, episodes, catch-up) and live recordings, as the screens use them.
 * Android: MediaJobs (foreground service, Download/Solapuri); iOS: IosMediaDownloads.
 */
interface MediaDownloads {
    val jobs: StateFlow<List<MediaJob>>
    /** Channel ids being recorded now (the player shows REC for them). */
    val recordingChannels: Flow<Set<String>>
    suspend fun downloadMovie(playlistId: Long, movieId: String): Long
    suspend fun downloadEpisode(playlistId: Long, episodeId: String): Long
    suspend fun downloadCatchUp(request: PlaybackRequest, programme: String, channelName: String): Long
    suspend fun record(playlistId: Long, channelId: String, stopAtMs: Long, programme: String?): Long
    fun stopRecording(id: Long)
    fun cancel(id: Long)
    fun retry(id: Long)
    fun remove(id: Long, deleteFile: Boolean)
}