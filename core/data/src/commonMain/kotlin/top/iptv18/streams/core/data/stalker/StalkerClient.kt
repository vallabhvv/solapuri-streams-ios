package top.iptv18.streams.core.data.stalker

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import top.iptv18.streams.core.data.UserFacingException
import top.iptv18.streams.core.data.concurrentMapOf
import top.iptv18.streams.core.data.defaultTimeZoneId
import top.iptv18.streams.core.data.digestHex
import top.iptv18.streams.core.data.parseDateTime
import top.iptv18.streams.source.xtream.HttpUrl
import top.iptv18.streams.source.xtream.SourceHttp
import top.iptv18.streams.source.xtream.toHttpUrlOrNull

/**
 * A Stalker (Ministra) portal account: the portal's API address and the MAC address the provider registered, plus
 * what some portals also ask for: a login (username / password) and the box's serial number and device ids
 * (when not given, they are derived from the MAC as MAG boxes do).
 */
data class StalkerAccount(
    val apiUrl: HttpUrl,
    val mac: String,
    val login: String? = null,
    val password: String? = null,
    val serial: String? = null,
    val deviceId: String? = null,
    val deviceId2: String? = null,
) {
    val key: String get() = "$apiUrl|$mac|${login.orEmpty()}"

    /** Same portal, other address (found while logging in). */
    fun at(api: HttpUrl) = copy(apiUrl = api)
}

data class StalkerGenre(val id: String, val title: String)

data class StalkerChannel(
    val id: String,
    val name: String,
    val number: Int?,
    val logo: String?,
    val genreId: String?,
    val cmd: String,
    val archiveDays: Int,
)

data class StalkerVodItem(
    val id: String,
    val name: String,
    val poster: String?,
    val cmd: String?,
    val rating: Double?,
    val year: String?,
    val description: String?,
    val isSeries: Boolean,
    val addedAtMs: Long?,
    val categoryId: String?,
)

/** [supported]: false when the portal has no such section (Ministra answers "false" instead of a list). */
data class StalkerVodPage(val items: List<StalkerVodItem>, val totalItems: Int, val pageSize: Int, val supported: Boolean = true)

/** A season of a show: its episodes are numbers played through the season's command. */
data class StalkerSeason(val id: String, val name: String, val cmd: String, val episodes: List<Int>)

/** Ministra 5 shows: a season, and its episodes (each episode has its own files). */
data class StalkerShowSeason(val id: String, val number: Int?, val name: String)
data class StalkerShowEpisode(val id: String, val number: Int?, val name: String)

data class StalkerProgramme(val channelId: String, val startMs: Long, val stopMs: Long, val title: String, val description: String?)

data class StalkerAccountInfo(val expiresAtMs: Long?, val status: String?, val phone: String?)

/**
 * Talks to Stalker / Ministra middleware portals (the "portal URL + MAC address" login of MAG set-top boxes):
 * handshake for a session token, profile, live genres and channels, VOD and series lists, per-play stream links and
 * the guide. Portals expect the requests a MAG box makes (its User-Agent and headers, a cookie with the MAC); the
 * MAC is the one the user's provider registered for their subscription.
 */
class StalkerClient(private val http: SourceHttp) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val tokens = concurrentMapOf<String, String>()

    // --- session ---------------------------------------------------------------------------------

    /**
     * Finds the portal's API (load.php / portal.php) for [portalInput] and logs in; returns the working account.
     * [extras] carries the optional login, serial number and device ids (its address and MAC are replaced).
     */
    suspend fun login(portalInput: String, macInput: String, extras: StalkerAccount? = null): StalkerAccount {
        val mac = normalizeMac(macInput) ?: throw UserFacingException("The MAC address is not valid. Example: 00:1A:79:12:34:56")
        val candidates = apiCandidates(portalInput)
        if (candidates.isEmpty()) throw UserFacingException("The portal address is not valid. Example: http://example.com:8080/c/")
        var lastError: Exception? = null
        for (api in candidates) {
            val account = extras?.copy(apiUrl = api, mac = mac) ?: StalkerAccount(api, mac)
            try {
                handshake(account)
                authorise(account)
                profile(account)
                return account
            } catch (e: UserFacingException) {
                // A portal that answered but refused this MAC: no point trying other addresses.
                if (e.message?.contains("MAC", ignoreCase = true) == true) throw e
                lastError = e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw UserFacingException("Could not log in to the portal. Check the portal address and the MAC address.", lastError)
    }

    private suspend fun handshake(account: StalkerAccount): String {
        val js = call(account, mapOf("type" to "stb", "action" to "handshake", "token" to "", "prehash" to "0"), authorised = false)
        val token = (js as? JsonObject)?.str("token")?.takeIf { it.isNotBlank() }
            ?: throw UserFacingException("The portal did not accept the login.")
        tokens[account.key] = token
        return token
    }

    /** Portals with user accounts: the username and password, after the handshake. */
    private suspend fun authorise(account: StalkerAccount) {
        val login = account.login?.takeIf { it.isNotBlank() } ?: return
        val js = call(
            account,
            mapOf(
                "type" to "stb", "action" to "do_auth", "login" to login, "password" to account.password.orEmpty(),
                "device_id" to deviceIdOf(account), "device_id2" to deviceId2Of(account),
            ),
        )
        if ((js as? JsonPrimitive)?.contentOrNull == "false") throw UserFacingException("The portal refused the username or password.")
    }

    private fun serialOf(account: StalkerAccount) = account.serial?.takeIf { it.isNotBlank() } ?: md5(account.mac).uppercase().take(13)
    private fun deviceIdOf(account: StalkerAccount) = account.deviceId?.takeIf { it.isNotBlank() } ?: sha256(account.mac).uppercase()
    private fun deviceId2Of(account: StalkerAccount) = account.deviceId2?.takeIf { it.isNotBlank() } ?: deviceIdOf(account)

    private suspend fun profile(account: StalkerAccount): JsonObject {
        val sn = serialOf(account)
        val deviceId = deviceIdOf(account)
        val js = call(
            account,
            mapOf(
                "type" to "stb", "action" to "get_profile", "hd" to "1", "ver" to VER, "num_banks" to "2", "sn" to sn,
                "stb_type" to "MAG250", "image_version" to "218", "video_out" to "hdmi", "device_id" to deviceId,
                "device_id2" to deviceId2Of(account), "signature" to sha256(sn + account.mac).uppercase(), "auth_second_step" to "1",
                "hw_version" to "1.7-BD-00", "not_valid_token" to "0", "api_signature" to "262",
            ),
        ) as? JsonObject ?: throw UserFacingException("The portal did not return a profile.")
        val blocked = js.str("blocked") == "1" || js.str("status") == "1" && js.str("msg")?.isNotBlank() == true
        if (blocked) throw UserFacingException("The portal refused this MAC address: ${js.str("msg") ?: "account blocked"}")
        return js
    }

    suspend fun accountInfo(account: StalkerAccount): StalkerAccountInfo {
        val js = runCatching { call(account, mapOf("type" to "account_info", "action" to "get_main_info")) as? JsonObject }.getOrNull()
        val end = js?.str("end_date") ?: js?.str("expire_billing_date")
        return StalkerAccountInfo(parseDate(end), js?.str("status"), js?.str("phone"))
    }

    // --- live ------------------------------------------------------------------------------------

    suspend fun genres(account: StalkerAccount): List<StalkerGenre> =
        (call(account, mapOf("type" to "itv", "action" to "get_genres")) as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }
            .mapNotNull { g -> g.str("id")?.takeIf { it != "*" }?.let { StalkerGenre(it, g.str("title") ?: it) } }

    suspend fun channels(account: StalkerAccount): List<StalkerChannel> {
        val js = call(account, mapOf("type" to "itv", "action" to "get_all_channels"))
        val data = ((js as? JsonObject)?.get("data") as? JsonArray) ?: (js as? JsonArray) ?: JsonArray(emptyList())
        return data.mapNotNull { it as? JsonObject }.mapNotNull { c ->
            val id = c.str("id") ?: return@mapNotNull null
            val cmd = c.str("cmd") ?: return@mapNotNull null
            StalkerChannel(
                id = id,
                name = c.str("name") ?: id,
                number = c.str("number")?.toIntOrNull(),
                logo = absolute(account, c.str("logo")),
                genreId = c.str("tv_genre_id"),
                cmd = cmd,
                archiveDays = if (c.str("tv_archive") == "1") ((c.str("tv_archive_duration")?.toIntOrNull() ?: 0) / 24).coerceAtLeast(0) else 0,
            )
        }
    }

    /** The playable address for a channel / movie / episode command (the portal gives a fresh link per play). */
    suspend fun createLink(account: StalkerAccount, type: String, cmd: String, series: Int? = null): String {
        // Ministra 5 movies have files: the portal plays a file (/media/file_<id>.mpg). Asking for the movie itself
        // makes some portals check their storage first, which can fail ("nothing_to_play").
        if (type == "vod" && series == null) {
            val movieId = MOVIE_CMD.find(cmd)?.groupValues?.get(1)
            if (movieId != null) {
                val fileCmd = runCatching { movieFileCmd(account, movieId) }.getOrNull()
                if (fileCmd != null) runCatching { link(account, type, fileCmd, null) }.getOrNull()?.let { return it }
            }
        }
        return link(account, type, cmd, series)
    }

    private suspend fun link(account: StalkerAccount, type: String, cmd: String, series: Int?): String {
        val params = buildMap {
            put("type", type); put("action", "create_link"); put("cmd", cmd); put("forced_storage", "undefined"); put("disable_ad", "0")
            put("download", "0")
            series?.let { put("series", it.toString()) }
        }
        val js = call(account, params) as? JsonObject ?: throw UserFacingException("The portal did not return a stream address.")
        val link = js.str("cmd")?.trim().orEmpty()
        val url = link.substringAfter(' ', link).trim().ifEmpty { link }
        if (!url.startsWith("http", ignoreCase = true) && !url.startsWith("rtmp", ignoreCase = true) && !url.startsWith("udp", ignoreCase = true)) {
            throw UserFacingException("The portal did not return a playable address.")
        }
        return url
    }

    // --- movies and shows ------------------------------------------------------------------------

    /** [type] "vod" (movies) or "series". */
    suspend fun vodCategories(account: StalkerAccount, type: String): List<StalkerGenre> =
        (runCatching { call(account, mapOf("type" to type, "action" to "get_categories")) }.getOrNull() as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }
            .mapNotNull { g -> g.str("id")?.takeIf { it != "*" }?.let { StalkerGenre(it, g.str("title") ?: it) } }

    /**
     * One page (14 titles) of a group; [search] lists the titles matching a text instead (portal-side search).
     * "genre" is another list of ids on Ministra portals: always "*" (a group id there matches nothing).
     */
    suspend fun vodPage(account: StalkerAccount, type: String, categoryId: String, page: Int, search: String? = null): StalkerVodPage {
        val params = mapOf("type" to type, "action" to "get_ordered_list", "category" to categoryId, "genre" to "*", "p" to page.toString(), "sortby" to "added", "fav" to "0") +
            (search?.let { mapOf("search" to it) } ?: emptyMap())
        val js = call(account, params) ?: return StalkerVodPage(emptyList(), 0, 14)
        if (js !is JsonObject) return StalkerVodPage(emptyList(), 0, 14, supported = false)
        val data = (js["data"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val items = data.mapNotNull { v ->
            val id = v.str("id") ?: return@mapNotNull null
            StalkerVodItem(
                id = id,
                name = v.str("name") ?: v.str("o_name") ?: id,
                poster = absolute(account, v.str("screenshot_uri") ?: v.str("cover_big") ?: v.str("pic")),
                cmd = v.str("cmd"),
                rating = (v.str("rating_imdb") ?: v.str("rating_kinopoisk"))?.toDoubleOrNull()?.takeIf { it > 0 },
                year = v.str("year"),
                description = v.str("description"),
                isSeries = type == "series" || v.str("is_series") == "1",
                addedAtMs = v.str("added")?.let { parseDate(it) },
                categoryId = v.str("category_id") ?: v.str("genre_id"),
            )
        }
        return StalkerVodPage(items, js.str("total_items")?.toIntOrNull() ?: items.size, js.str("max_page_items")?.toIntOrNull()?.takeIf { it > 0 } ?: 14)
    }

    /** Seasons of a show (Ministra lists each season with the numbers of its episodes). */
    suspend fun seasons(account: StalkerAccount, type: String, seriesId: String): List<StalkerSeason> {
        val js = call(account, mapOf("type" to type, "action" to "get_ordered_list", "movie_id" to seriesId, "season_id" to "0", "episode_id" to "0", "p" to "1")) as? JsonObject
            ?: return emptyList()
        return (js["data"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { s ->
            val cmd = s.str("cmd") ?: return@mapNotNull null
            val episodes = (s["series"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.toIntOrNull() }
            StalkerSeason(s.str("id") ?: cmd, s.str("name") ?: "Season", cmd, episodes)
        }
    }

    /** Ministra 5: the entries under a movie (files), a show (seasons) or a season (episodes). */
    private suspend fun entries(account: StalkerAccount, movieId: String, seasonId: String = "0", episodeId: String = "0"): List<JsonObject> {
        val all = ArrayList<JsonObject>()
        var page = 1
        while (page <= 50) {
            val js = call(
                account,
                mapOf("type" to "vod", "action" to "get_ordered_list", "movie_id" to movieId, "season_id" to seasonId, "episode_id" to episodeId, "p" to page.toString()),
            ) as? JsonObject ?: break
            val data = (js["data"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            if (data.isEmpty()) break
            all += data
            val total = js.str("total_items")?.toIntOrNull() ?: all.size
            if (all.size >= total) break
            page++
        }
        return all
    }

    private fun JsonObject.flag(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull == "true"

    /** The best file of [entries] (highest quality), as the command the portal plays. */
    private fun bestFile(entries: List<JsonObject>): String? =
        entries.filter { it.flag("is_file") }
            .maxByOrNull { it.str("quality")?.toIntOrNull() ?: 0 }
            ?.str("id")?.let { "/media/file_$it.mpg" }

    /** The file to play for movie [movieId]; for a show listed as a movie, its first episode. Null: no file list. */
    suspend fun movieFileCmd(account: StalkerAccount, movieId: String): String? {
        val top = entries(account, movieId)
        bestFile(top)?.let { return it }
        val season = top.firstOrNull { it.flag("is_season") }?.str("id") ?: return null
        val episode = entries(account, movieId, season).firstOrNull { it.flag("is_episode") }?.str("id") ?: return null
        return bestFile(entries(account, movieId, season, episode))
    }

    /** Ministra 5 shows: their seasons (empty when the portal lists shows the older way). */
    suspend fun showSeasons(account: StalkerAccount, showId: String): List<StalkerShowSeason> =
        entries(account, showId).filter { it.flag("is_season") }.mapNotNull { s ->
            val id = s.str("id") ?: return@mapNotNull null
            StalkerShowSeason(id, s.str("season_number")?.toIntOrNull(), s.str("season_name")?.takeIf { it.isNotBlank() } ?: s.str("name").orEmpty())
        }

    suspend fun showEpisodes(account: StalkerAccount, showId: String, seasonId: String): List<StalkerShowEpisode> =
        entries(account, showId, seasonId).filter { it.flag("is_episode") }.mapNotNull { e ->
            val id = e.str("id") ?: return@mapNotNull null
            StalkerShowEpisode(id, e.str("series_number")?.toIntOrNull(), e.str("name").orEmpty())
        }

    /** Stream address of one episode of a Ministra 5 show (through its best file). */
    suspend fun episodeLink(account: StalkerAccount, showId: String, seasonId: String, episodeId: String): String {
        val file = bestFile(entries(account, showId, seasonId, episodeId)) ?: throw UserFacingException("The portal has no file for this episode.")
        return link(account, "vod", file, null)
    }

    // --- guide -----------------------------------------------------------------------------------

    /**
     * The next programmes of one channel. Portals that switch off the whole-guide download ([epg] returns nothing)
     * still answer this per channel.
     */
    suspend fun shortEpg(account: StalkerAccount, channelId: String, size: Int = 20): List<StalkerProgramme> {
        val js = call(account, mapOf("type" to "itv", "action" to "get_short_epg", "ch_id" to channelId, "size" to size.toString())) as? JsonArray
            ?: return emptyList()
        return js.mapNotNull { it as? JsonObject }.mapNotNull { p ->
            val start = p.str("start_timestamp")?.toLongOrNull() ?: return@mapNotNull null
            val stop = p.str("stop_timestamp")?.toLongOrNull() ?: return@mapNotNull null
            StalkerProgramme(channelId, start * 1000, stop * 1000, p.str("name") ?: "", p.str("descr")?.takeIf { it.isNotBlank() })
        }
    }

    /** Guide of every channel for the next [hours] hours (and the recent past the portal includes). */
    suspend fun epg(account: StalkerAccount, hours: Int): List<StalkerProgramme> {
        val js = call(account, mapOf("type" to "itv", "action" to "get_epg_info", "period" to hours.toString()))
        val data = ((js as? JsonObject)?.get("data") as? JsonObject) ?: return emptyList()
        return data.entries.flatMap { (channelId, list) ->
            (list as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { p ->
                val start = p.str("start_timestamp")?.toLongOrNull() ?: return@mapNotNull null
                val stop = p.str("stop_timestamp")?.toLongOrNull() ?: return@mapNotNull null
                StalkerProgramme(channelId, start * 1000, stop * 1000, p.str("name") ?: "", p.str("descr")?.takeIf { it.isNotBlank() })
            }
        }
    }

    // --- transport -------------------------------------------------------------------------------

    /** One API call; the "js" part of the answer. Logs in again once when the session has expired. */
    private suspend fun call(account: StalkerAccount, params: Map<String, String>, authorised: Boolean = true): JsonElement? =
        withContext(Dispatchers.IO) {
            if (authorised && tokens[account.key] == null) handshake(account).also { runCatching { authorise(account); profile(account) } }
            val first = runCatching { request(account, params, authorised) }
            val result = first.getOrNull()
            if (authorised && (first.isFailure || result == AUTH_FAILED)) {
                handshake(account)
                runCatching { authorise(account); profile(account) }
                val retry = request(account, params, authorised)
                if (retry == AUTH_FAILED) throw UserFacingException("The portal refused the session. Check the MAC address.")
                return@withContext retry
            }
            first.getOrThrow()
        }

    private fun request(account: StalkerAccount, params: Map<String, String>, authorised: Boolean): JsonElement? {
        val url = account.apiUrl.newBuilder().apply {
            params.forEach { (k, v) -> addQueryParameter(k, v) }
            addQueryParameter("JsHttpRequest", "1-xml")
        }.build()
        val headers = linkedMapOf(
            "User-Agent" to USER_AGENT,
            "X-User-Agent" to "Model: MAG250; Link: WiFi",
            "Referer" to refererFor(account.apiUrl),
            "Accept" to "*/*",
            "Cookie" to "mac=${account.mac}; stb_lang=en; timezone=${defaultTimeZoneId()}",
        )
        if (authorised) tokens[account.key]?.let { headers["Authorization"] = "Bearer $it" }
        http.get(url, headers).use { response ->
            val body = response.readText()
            if (response.code == 401 || response.code == 403 || body.contains("Authorization failed", ignoreCase = true)) return AUTH_FAILED
            if (!response.isSuccessful) throw UserFacingException("The portal answered HTTP ${response.code}.")
            val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject
                ?: throw UserFacingException("The portal sent an answer that is not understood.")
            return root["js"]
        }
    }

    private fun absolute(account: StalkerAccount, path: String?): String? {
        val p = path?.trim()?.takeIf { it.isNotEmpty() && it != "null" } ?: return null
        if (p.startsWith("http", ignoreCase = true)) return p
        val base = account.apiUrl
        return "${base.scheme}://${base.host}:${base.port}" + (if (p.startsWith("/")) p else "/$p")
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

    private fun parseDate(text: String?): Long? {
        val t = text?.trim()?.takeIf { it.isNotEmpty() && it != "0000-00-00 00:00:00" } ?: return null
        t.toLongOrNull()?.let { return if (it > 100_000_000_000L) it else it * 1000 }
        return parseDateTime(t, "yyyy-MM-dd HH:mm:ss", null) ?: parseDateTime(t, "yyyy-MM-dd", null)
    }

    companion object {
        /** The client MAG set-top boxes send; Stalker portals refuse others. */
        const val USER_AGENT = "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG200 stbapp ver: 2 rev: 250 Safari/533.3"
        private const val VER = "ImageDescription: 0.2.18-r23-250; ImageDate: Thu Sep 13 11:31:16 EEST 2018; PORTAL version: 5.6.2; API Version: JS API version: 343; STB API version: 146; Player Engine version: 0x58c"
        private val AUTH_FAILED = JsonPrimitive("__auth_failed__")

        fun normalizeMac(input: String): String? {
            val hex = input.trim().uppercase().replace("-", ":").replace(".", ":")
            val compact = hex.replace(":", "")
            if (compact.length != 12 || !compact.all { it in '0'..'9' || it in 'A'..'F' }) return null
            return compact.chunked(2).joinToString(":")
        }

        /**
         * API addresses to try for a portal address as providers write it ("http://host:port/c/",
         * "http://host/stalker_portal/c/", "http://host:port"), most likely first.
         */
        fun apiCandidates(input: String): List<HttpUrl> {
            var text = input.trim()
            if (text.isEmpty()) return emptyList()
            if (!text.startsWith("http://", true) && !text.startsWith("https://", true)) text = "http://$text"
            val url = text.toHttpUrlOrNull() ?: return emptyList()
            val root = "${url.scheme}://${url.host}:${url.port}"
            val path = url.encodedPath.trimEnd('/')
            val list = mutableListOf<String>()
            if (path.endsWith("load.php") || path.endsWith("portal.php")) list += root + path
            if (path.contains("stalker_portal")) list += root + path.substringBefore("stalker_portal") + "stalker_portal/server/load.php"
            val beforeC = path.removeSuffix("/c").trimEnd('/')
            list += "$root$beforeC/portal.php"
            list += "$root$beforeC/server/load.php"
            list += "$root/stalker_portal/server/load.php"
            list += "$root/portal.php"
            return list.distinct().mapNotNull { it.toHttpUrlOrNull() }
        }

        private fun refererFor(api: HttpUrl): String {
            val path = api.encodedPath
            val base = when {
                path.contains("/server/load.php") -> path.substringBefore("/server/load.php") + "/c/"
                else -> path.substringBeforeLast('/') + "/c/"
            }
            return "${api.scheme}://${api.host}:${api.port}$base"
        }

        /** A movie command: /media/<id>.mpg (not a file command, /media/file_<id>.mpg). */
        private val MOVIE_CMD = Regex("^/media/(\\d+)\\.mpg")

        private fun md5(s: String) = digestHex("MD5", s)
        private fun sha256(s: String) = digestHex("SHA-256", s)
    }
}
