package top.iptv18.streams.source.xtream

/** Server + login for one Xtream Codes account. [baseUrl] always ends with '/'. */
data class XtreamCredentials(val baseUrl: HttpUrl, val username: String, val password: String) {
    override fun toString(): String = "XtreamCredentials(baseUrl=${baseUrl.scheme}://${baseUrl.host}:${baseUrl.port}, username=$username, password=***)"
}

enum class XtreamSection(val categoriesAction: String, val streamsAction: String) {
    LIVE("get_live_categories", "get_live_streams"),
    VOD("get_vod_categories", "get_vod_streams"),
    SERIES("get_series_categories", "get_series"),
}

data class XtreamAccount(
    val status: String?,
    val expiresAtEpochSec: Long?,
    val maxConnections: Int?,
    val activeConnections: Int?,
    val allowedOutputFormats: List<String>,
    val isTrial: Boolean,
    /** `server_info.timezone` (IANA id, e.g. "Europe/London"); catch-up URLs use server-local time. */
    val serverTimezone: String? = null,
    val createdAtEpochSec: Long? = null,
    /** Server as the panel reports it (`server_info`): host, ports, protocol, its clock. */
    val serverUrl: String? = null,
    val serverPort: String? = null,
    val serverHttpsPort: String? = null,
    val serverProtocol: String? = null,
    val serverTimeNow: String? = null,
)

/** One programme of a channel's archive guide (`get_simple_data_table`). Times in epoch seconds. */
data class XtreamEpgEntry(
    val startEpochSec: Long,
    val stopEpochSec: Long,
    val title: String,
    val description: String?,
    /** The server keeps a recording of it (catch-up playable). */
    val hasArchive: Boolean,
)

data class XtreamCategory(val id: String, val name: String, val parentId: String?)

data class XtreamLiveStream(
    val streamId: String,
    val name: String,
    val icon: String?,
    val categoryId: String?,
    val epgChannelId: String?,
    val number: Int?,
    val archiveDays: Int,
)

data class XtreamVodStream(
    val streamId: String,
    val name: String,
    val icon: String?,
    val categoryId: String?,
    val rating: Double?,
    val containerExtension: String?,
    val addedEpochSec: Long?,
)

data class XtreamSeries(
    val seriesId: String,
    val name: String,
    val cover: String?,
    val categoryId: String?,
    val plot: String?,
    val rating: Double?,
    val genre: String?,
    val releaseDate: String?,
)

data class XtreamEpisode(
    val id: String,
    val season: Int,
    val episodeNumber: Int,
    val title: String,
    val containerExtension: String?,
    val plot: String?,
    val image: String?,
    val durationSecs: Int?,
)

data class XtreamSeriesInfo(
    val name: String?,
    val cover: String?,
    val plot: String?,
    val genre: String?,
    val backdrop: String?,
    val seasons: List<Int>,
    val episodes: List<XtreamEpisode>,
)

data class XtreamVodInfo(
    val plot: String?,
    val genre: String?,
    val director: String?,
    val cast: String?,
    val releaseDate: String?,
    val durationSecs: Int?,
    val backdrop: String?,
    val containerExtension: String?,
    val rating: Double?,
)

class XtreamException(val reason: Reason, message: String, cause: Throwable? = null) : Exception(message, cause) {
    enum class Reason { AUTH, ACCOUNT, NETWORK, HTTP, PROTOCOL }
}
