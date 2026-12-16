package top.iptv18.streams.core.model

/** How a playlist delivers its catalogue. */
enum class PlaylistType { XTREAM, M3U, STALKER }

/** Catalogue sections. EPISODE is used for playback and progress only; CATCHUP is playback of a past programme. */
/** LOCAL: a saved download or recording on this device ([PlaybackRequest.itemId] is its file address). */
enum class ContentKind { LIVE, MOVIE, SERIES, EPISODE, CATCHUP, LOCAL }

/** Container requested for Xtream live streams. */
enum class StreamFormat(val extension: String) {
    TS("ts"),
    HLS("m3u8"),
}

/** A user's content source ("profile"). Secrets (password, M3U URL) are never held in this model. */
data class Playlist(
    val id: Long,
    val name: String,
    val type: PlaylistType,
    val serverUrl: String?,
    val username: String?,
    val liveFormat: StreamFormat,
    val createdAt: Long,
    val lastSyncedAt: Long?,
    val expiresAt: Long?,
    val maxConnections: Int?,
    val accountStatus: String?,
    val serverTimezone: String? = null,
)

data class Category(
    val playlistId: Long,
    val kind: ContentKind,
    val id: String,
    val name: String,
    val sortOrder: Int,
)

/** A started, unfinished movie or episode for the "Continue watching" row. */
data class ContinueItem(
    val playlistId: Long,
    val kind: ContentKind,
    val itemId: String,
    /** Series id for episodes. */
    val parentId: String?,
    val title: String,
    val image: String?,
    val positionMs: Long,
    val durationMs: Long,
) {
    /** 0..1, or null when the duration is unknown. */
    val fraction: Float? get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else null
}

data class Channel(
    val playlistId: Long,
    val id: String,
    val name: String,
    val logo: String?,
    val categoryId: String?,
    val number: Int?,
    val epgChannelId: String?,
    val catchupDays: Int,
)

data class Movie(
    val playlistId: Long,
    val id: String,
    val name: String,
    val poster: String?,
    val categoryId: String?,
    val rating: Double?,
    val containerExtension: String?,
    val addedAt: Long?,
)

data class Series(
    val playlistId: Long,
    val id: String,
    val name: String,
    val cover: String?,
    val categoryId: String?,
    val plot: String?,
    val rating: Double?,
    val genre: String?,
    val releaseDate: String?,
)

data class Episode(
    val playlistId: Long,
    val id: String,
    val seriesId: String,
    val season: Int,
    val number: Int,
    val title: String,
    val containerExtension: String?,
    val plot: String?,
    val image: String?,
    val durationSecs: Int?,
)

data class MovieDetails(
    val movie: Movie,
    val plot: String?,
    val genre: String?,
    val director: String?,
    val cast: String?,
    val releaseDate: String?,
    val durationSecs: Int?,
    val backdrop: String?,
)

data class SeriesDetails(
    val series: Series,
    val seasons: List<Int>,
    val episodes: List<Episode>,
    val backdrop: String?,
)

/** Playback position for resume and "Recently watched". */
data class WatchProgress(
    val playlistId: Long,
    val kind: ContentKind,
    val itemId: String,
    val title: String,
    val image: String?,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    /** For episodes: owning series, so "continue watching" can open the series. */
    val parentId: String? = null,
) {
    val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val isFinished: Boolean get() = durationMs > 0 && positionMs >= durationMs * 0.95
}

/** Account details reported by an Xtream server. */
data class AccountInfo(
    val status: String?,
    val expiresAt: Long?,
    val maxConnections: Int?,
    val activeConnections: Int?,
    val allowedFormats: List<String>,
)

data class SyncCounts(val live: Int, val movies: Int, val series: Int)

sealed interface SyncState {
    data object Idle : SyncState
    data class Running(val stage: SyncStage, val itemsDone: Int) : SyncState
    data class Done(val counts: SyncCounts, val finishedAt: Long) : SyncState
    data class Failed(val message: String) : SyncState
}

enum class SyncStage { CONNECTING, LIVE, MOVIES, SERIES, FINISHING }

/** What the player needs to start one item. */
data class PlaybackRequest(
    val playlistId: Long,
    val kind: ContentKind,
    val itemId: String,
    /** Category for live zapping (channel up/down); series id for episodes. */
    val contextId: String? = null,
    /** Catch-up only: programme start/end (epoch ms) and title. */
    val startMs: Long? = null,
    val endMs: Long? = null,
    val titleHint: String? = null,
)

/** One guide entry. [channelKey] is the playlist channel's epgChannelId. */
data class Programme(
    val channelKey: String,
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val description: String?,
    val category: String?,
) {
    fun isOnAt(time: Long) = startMs <= time && stopMs > time
    val durationMs: Long get() = stopMs - startMs
}

/** Catch-up is possible for a programme that has ended within the channel's archive window. */
fun Channel.canCatchUp(programme: Programme, now: Long): Boolean =
    catchupDays > 0 && programme.stopMs <= now && programme.startMs >= now - catchupDays * 86_400_000L

sealed interface EpgState {
    data object Idle : EpgState
    data class Running(val programmes: Int, val source: String) : EpgState
    data class Done(val programmes: Int, val channelsMatched: Int, val finishedAt: Long, val warnings: List<String>) : EpgState
    data class Failed(val message: String) : EpgState
}

data class GuideSource(
    val id: Long,
    val playlistId: Long,
    val isProvider: Boolean,
    val label: String,
    val lastImportedAt: Long?,
    val programmeCount: Int,
    val lastError: String?,
)

/** Which player opens streams. */
enum class PlayerMode { BUILT_IN, EXTERNAL }

/** A resolved, playable stream. URLs may embed credentials: never log them. */
data class PlayableItem(
    val request: PlaybackRequest,
    val url: String,
    val title: String,
    val subtitle: String?,
    val image: String?,
    val isLive: Boolean,
    val mimeTypeHint: String?,
    val resumePositionMs: Long,
    /** Another address for the same stream, tried when the first one sends nothing (catch-up formats differ). */
    val fallbackUrl: String? = null,
    /** HTTP headers the playlist asks for (User-Agent, Referer, Cookie…). */
    val headers: Map<String, String> = emptyMap(),
    /** Licence details for DRM-protected streams (from the playlist); null for normal streams. */
    val drm: StreamDrm? = null,
)
