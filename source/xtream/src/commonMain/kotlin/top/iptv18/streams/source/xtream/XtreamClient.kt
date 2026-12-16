package top.iptv18.streams.source.xtream

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import okio.ByteString.Companion.decodeBase64
import okio.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.okio.decodeBufferedSourceToSequence
import kotlinx.serialization.json.okio.decodeFromBufferedSource
import okio.BufferedSource

/**
 * Independent client for the Xtream Codes player API (`player_api.php`), a de facto public protocol
 * implemented by many IPTV panels. Large lists are streamed element by element.
 *
 * Never log request URLs: they contain the user's credentials.
 */
@OptIn(ExperimentalSerializationApi::class)
class XtreamClient(private val http: SourceHttp) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun authenticate(credentials: XtreamCredentials): XtreamAccount = withContext(Dispatchers.IO) {
        val root = fetchElement(XtreamUrls.api(credentials)) as? JsonObject
            ?: throw XtreamException(XtreamException.Reason.PROTOCOL, "The server did not return Xtream account data.")
        val user = root.obj("user_info")
            ?: throw XtreamException(XtreamException.Reason.PROTOCOL, "This server does not look like an Xtream Codes server.")
        if (user.int("auth") != 1) {
            throw XtreamException(XtreamException.Reason.AUTH, "Wrong username or password.")
        }
        val status = user.str("status")
        if (status != null && !status.equals("Active", ignoreCase = true)) {
            throw XtreamException(XtreamException.Reason.ACCOUNT, "Account status: $status.")
        }
        XtreamAccount(
            status = status,
            expiresAtEpochSec = user.long("exp_date"),
            maxConnections = user.int("max_connections"),
            activeConnections = user.int("active_cons"),
            allowedOutputFormats = user.stringList("allowed_output_formats"),
            isTrial = user.bool("is_trial"),
            serverTimezone = root.obj("server_info")?.str("timezone"),
            createdAtEpochSec = user.long("created_at"),
            serverUrl = root.obj("server_info")?.str("url"),
            serverPort = root.obj("server_info")?.str("port"),
            serverHttpsPort = root.obj("server_info")?.str("https_port"),
            serverProtocol = root.obj("server_info")?.str("server_protocol"),
            serverTimeNow = root.obj("server_info")?.str("time_now"),
        )
    }

    /**
     * The full guide of one live stream as the server keeps it, including the past days of its archive
     * (`get_simple_data_table`). Titles and descriptions come base64-encoded.
     */
    suspend fun archiveEpg(credentials: XtreamCredentials, streamId: String): List<XtreamEpgEntry> = withContext(Dispatchers.IO) {
        val root = fetchElement(XtreamUrls.api(credentials, "get_simple_data_table", "stream_id" to streamId))
        val listings = (root as? JsonObject)?.get("epg_listings") ?: return@withContext emptyList()
        objectsOf(listings).mapNotNull { o ->
            val start = o.long("start_timestamp") ?: return@mapNotNull null
            val stop = o.long("stop_timestamp") ?: return@mapNotNull null
            XtreamEpgEntry(
                startEpochSec = start,
                stopEpochSec = stop,
                title = decodeBase64(o.str("title")) ?: return@mapNotNull null,
                description = decodeBase64(o.str("description")),
                hasArchive = o.int("has_archive") == 1,
            )
        }.sortedBy { it.startEpochSec }
    }

    /** Xtream sends guide texts base64-encoded; plain text is passed through when it is not valid base64. */
    private fun decodeBase64(value: String?): String? {
        if (value.isNullOrBlank()) return null
        return value.decodeBase64()?.utf8()?.trim()?.takeIf { it.isNotEmpty() } ?: value
    }

    suspend fun categories(credentials: XtreamCredentials, section: XtreamSection): List<XtreamCategory> =
        withContext(Dispatchers.IO) {
            val element = fetchElement(XtreamUrls.api(credentials, section.categoriesAction))
            objectsOf(element).mapNotNull { o ->
                val id = o.str("category_id") ?: return@mapNotNull null
                XtreamCategory(id = id, name = o.str("category_name") ?: id, parentId = o.str("parent_id")?.takeUnless { it == "0" })
            }
        }

    fun liveStreams(credentials: XtreamCredentials): Flow<XtreamLiveStream> =
        streamObjects(XtreamUrls.api(credentials, XtreamSection.LIVE.streamsAction)).mapNotNull { o ->
            val id = o.str("stream_id") ?: return@mapNotNull null
            XtreamLiveStream(
                streamId = id,
                name = o.str("name") ?: id,
                icon = o.str("stream_icon"),
                categoryId = o.str("category_id"),
                epgChannelId = o.str("epg_channel_id"),
                number = o.int("num"),
                archiveDays = if (o.bool("tv_archive")) o.int("tv_archive_duration") ?: 0 else 0,
            )
        }

    fun vodStreams(credentials: XtreamCredentials): Flow<XtreamVodStream> =
        streamObjects(XtreamUrls.api(credentials, XtreamSection.VOD.streamsAction)).mapNotNull { o ->
            val id = o.str("stream_id") ?: return@mapNotNull null
            XtreamVodStream(
                streamId = id,
                name = o.str("name") ?: id,
                icon = o.str("stream_icon"),
                categoryId = o.str("category_id"),
                rating = o.double("rating")?.takeIf { it > 0 } ?: o.double("rating_5based")?.takeIf { it > 0 }?.times(2),
                containerExtension = o.str("container_extension"),
                addedEpochSec = o.long("added"),
            )
        }

    fun seriesList(credentials: XtreamCredentials): Flow<XtreamSeries> =
        streamObjects(XtreamUrls.api(credentials, XtreamSection.SERIES.streamsAction)).mapNotNull { o ->
            val id = o.str("series_id") ?: return@mapNotNull null
            XtreamSeries(
                seriesId = id,
                name = o.str("name") ?: id,
                cover = o.str("cover"),
                categoryId = o.str("category_id"),
                plot = o.str("plot"),
                rating = o.double("rating")?.takeIf { it > 0 },
                genre = o.str("genre"),
                releaseDate = o.str("releaseDate") ?: o.str("release_date"),
            )
        }

    suspend fun seriesInfo(credentials: XtreamCredentials, seriesId: String): XtreamSeriesInfo =
        withContext(Dispatchers.IO) {
            val root = fetchElement(XtreamUrls.api(credentials, "get_series_info", "series_id" to seriesId)) as? JsonObject
                ?: throw XtreamException(XtreamException.Reason.PROTOCOL, "Series details are not available.")
            val info = root.obj("info")
            val episodes = mutableListOf<XtreamEpisode>()
            fun addEpisode(element: JsonElement, seasonHint: Int?) {
                val o = element as? JsonObject ?: return
                val id = o.str("id") ?: return
                val epInfo = o.obj("info")
                episodes += XtreamEpisode(
                    id = id,
                    season = o.int("season") ?: seasonHint ?: 1,
                    episodeNumber = o.int("episode_num") ?: 0,
                    title = o.str("title") ?: "Episode ${o.int("episode_num") ?: ""}".trim(),
                    containerExtension = o.str("container_extension"),
                    plot = epInfo?.str("plot"),
                    image = epInfo?.str("movie_image")
                        ?: epInfo?.str("cover_big")
                        ?: epInfo?.str("cover")
                        ?: epInfo?.str("image")
                        ?: o.str("movie_image")
                        ?: o.str("cover_big")
                        ?: o.str("cover")
                        ?: o.str("image"),
                    durationSecs = epInfo?.int("duration_secs"),
                )
            }
            when (val raw = root["episodes"]) {
                is JsonObject -> raw.forEach { (seasonKey, value) ->
                    (value as? JsonArray)?.forEach { addEpisode(it, seasonKey.toIntOrNull()) }
                }
                is JsonArray -> raw.forEach { element ->
                    if (element is JsonArray) element.forEach { addEpisode(it, null) } else addEpisode(element, null)
                }
                else -> Unit
            }
            episodes.sortWith(compareBy({ it.season }, { it.episodeNumber }))
            XtreamSeriesInfo(
                name = info?.str("name"),
                cover = info?.str("cover"),
                plot = info?.str("plot"),
                genre = info?.str("genre"),
                backdrop = info?.firstString("backdrop_path"),
                seasons = episodes.map { it.season }.distinct().sorted(),
                episodes = episodes,
            )
        }

    suspend fun vodInfo(credentials: XtreamCredentials, vodId: String): XtreamVodInfo =
        withContext(Dispatchers.IO) {
            val root = fetchElement(XtreamUrls.api(credentials, "get_vod_info", "vod_id" to vodId)) as? JsonObject
                ?: throw XtreamException(XtreamException.Reason.PROTOCOL, "Movie details are not available.")
            val info = root.obj("info")
            val data = root.obj("movie_data")
            XtreamVodInfo(
                plot = info?.str("plot") ?: info?.str("description"),
                genre = info?.str("genre"),
                director = info?.str("director"),
                cast = info?.str("cast") ?: info?.str("actors"),
                releaseDate = info?.str("releasedate") ?: info?.str("release_date"),
                durationSecs = info?.int("duration_secs"),
                backdrop = info?.firstString("backdrop_path"),
                containerExtension = data?.str("container_extension"),
                rating = info?.double("rating")?.takeIf { it > 0 },
            )
        }

    // --- transport -------------------------------------------------------------------------------

    private fun execute(url: HttpUrl): SourceResponse {
        val response = try {
            http.get(url)
        } catch (e: IOException) {
            throw XtreamException(XtreamException.Reason.NETWORK, "Cannot reach the server (${e::class.simpleName}).", e)
        }
        if (!response.isSuccessful) {
            val code = response.code
            response.close()
            val reason = if (code == 401 || code == 403) XtreamException.Reason.AUTH else XtreamException.Reason.HTTP
            throw XtreamException(reason, "The server answered HTTP $code.")
        }
        return response
    }

    private fun fetchElement(url: HttpUrl): JsonElement = execute(url).use { response ->
        try {
            json.decodeFromBufferedSource(JsonElement.serializer(), response.body)
        } catch (e: Exception) {
            throw XtreamException(XtreamException.Reason.PROTOCOL, "The server did not return valid Xtream data.", e)
        }
    }

    /** Emits every JSON object in a top-level array without loading the whole array into memory. */
    private fun streamObjects(url: HttpUrl): Flow<JsonObject> = flow {
        execute(url).use { response ->
            val input = response.body
            when (peekFirstSignificant(input)) {
                '['.code -> {
                    val sequence = try {
                        json.decodeBufferedSourceToSequence(input, JsonElement.serializer(), DecodeSequenceMode.ARRAY_WRAPPED)
                    } catch (e: Exception) {
                        throw XtreamException(XtreamException.Reason.PROTOCOL, "The server did not return a valid list.", e)
                    }
                    for (element in sequence) {
                        if (element is JsonObject) emit(element)
                    }
                }
                '{'.code -> {
                    // Some panels return {"0": {...}, "1": {...}} instead of an array, or an error object.
                    val element = json.decodeFromBufferedSource(JsonElement.serializer(), input)
                    objectsOf(element).forEach { emit(it) }
                }
                else -> Unit // empty body: no items
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun objectsOf(element: JsonElement): List<JsonObject> = when (element) {
        is JsonArray -> element.filterIsInstance<JsonObject>()
        is JsonObject -> element.values.filterIsInstance<JsonObject>()
        else -> emptyList()
    }

    private fun peekFirstSignificant(input: BufferedSource): Int {
        val peek = input.peek()
        var c: Int
        var read = 0
        do {
            c = if (peek.exhausted()) -1 else peek.readByte().toInt() and 0xFF
            read++
        } while (c != -1 && (c == ' '.code || c == '\n'.code || c == '\r'.code || c == '\t'.code || c == 0xEF || c == 0xBB || c == 0xBF) && read < 4096)
        return c
    }
}
