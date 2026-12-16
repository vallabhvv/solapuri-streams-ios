package top.iptv18.streams.source.xtream

/** Normalises what users type into a server field and builds Xtream API / stream URLs. */
object XtreamUrls {

    private val apiFiles = setOf("player_api.php", "get.php", "xmltv.php", "panel_api.php")

    /**
     * Accepts "host:port", "http://host:port", "http://host:port/", "https://host/prefix/player_api.php?..."
     * and returns the API base (scheme, host, port, optional path prefix) ending with '/'.
     */
    fun normalizeServer(input: String): HttpUrl? {
        var text = input.trim()
        if (text.isEmpty()) return null
        if (!text.contains("://")) text = "http://$text"
        val parsed = text.toHttpUrlOrNull() ?: return null
        if (parsed.scheme != "http" && parsed.scheme != "https") return null
        val segments = parsed.pathSegments.filter { it.isNotEmpty() }.toMutableList()
        if (segments.isNotEmpty() && segments.last().lowercase() in apiFiles) segments.removeAt(segments.lastIndex)
        val builder = HttpUrl.Builder().scheme(parsed.scheme).host(parsed.host).port(parsed.port)
        segments.forEach { builder.addPathSegment(it) }
        builder.addPathSegment("") // trailing slash
        return builder.build()
    }

    /** Recognises an Xtream-style M3U link (`get.php?username=..&password=..`) and extracts the account. */
    fun credentialsFromM3uUrl(url: String): XtreamCredentials? {
        val parsed = url.trim().toHttpUrlOrNull() ?: return null
        if (parsed.pathSegments.lastOrNull()?.lowercase() != "get.php") return null
        val user = parsed.queryParameter("username")?.ifBlank { null } ?: return null
        val pass = parsed.queryParameter("password")?.ifBlank { null } ?: return null
        val base = normalizeServer(url) ?: return null
        return XtreamCredentials(base, user, pass)
    }

    fun api(credentials: XtreamCredentials, action: String? = null, vararg params: Pair<String, String>): HttpUrl {
        val builder = credentials.baseUrl.newBuilder()
            .addPathSegment("player_api.php")
            .addQueryParameter("username", credentials.username)
            .addQueryParameter("password", credentials.password)
        if (action != null) builder.addQueryParameter("action", action)
        params.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        return builder.build()
    }

    fun xmltv(credentials: XtreamCredentials): HttpUrl =
        credentials.baseUrl.newBuilder()
            .addPathSegment("xmltv.php")
            .addQueryParameter("username", credentials.username)
            .addQueryParameter("password", credentials.password)
            .build()

    fun live(credentials: XtreamCredentials, streamId: String, extension: String): String =
        stream(credentials, "live", "$streamId.$extension")

    fun movie(credentials: XtreamCredentials, streamId: String, extension: String?): String =
        stream(credentials, "movie", "$streamId.${extension ?: "mp4"}")

    fun episode(credentials: XtreamCredentials, episodeId: String, extension: String?): String =
        stream(credentials, "series", "$episodeId.${extension ?: "mp4"}")

    /**
     * Catch-up (timeshift) URL: `/timeshift/{user}/{pass}/{minutes}/{YYYY-MM-DD:HH-MM}/{streamId}.ts`.
     * The start time must be expressed in the server's timezone (`server_info.timezone`); UTC if unknown.
     */
    fun timeshift(
        credentials: XtreamCredentials,
        streamId: String,
        startEpochMs: Long,
        durationMinutes: Int,
        serverTimezone: String?,
    ): String {
        return credentials.baseUrl.newBuilder()
            .addPathSegment("timeshift")
            .addPathSegment(credentials.username)
            .addPathSegment(credentials.password)
            .addPathSegment(durationMinutes.coerceAtLeast(1).toString())
            .addPathSegment(formatServerTime(startEpochMs, serverTimezone))
            .addPathSegment("$streamId.ts")
            .build()
            .toString()
    }

    /**
     * The other catch-up address some panels use: `/streaming/timeshift.php?username=&password=&stream=&start=&duration=`
     * (same start format and timezone as [timeshift]).
     */
    fun timeshiftPhp(
        credentials: XtreamCredentials,
        streamId: String,
        startEpochMs: Long,
        durationMinutes: Int,
        serverTimezone: String?,
    ): String {
        return credentials.baseUrl.newBuilder()
            .addPathSegment("streaming")
            .addPathSegment("timeshift.php")
            .addQueryParameter("username", credentials.username)
            .addQueryParameter("password", credentials.password)
            .addQueryParameter("stream", streamId)
            .addQueryParameter("start", formatServerTime(startEpochMs, serverTimezone))
            .addQueryParameter("duration", durationMinutes.coerceAtLeast(1).toString())
            .build()
            .toString()
    }

    private fun stream(credentials: XtreamCredentials, type: String, file: String): String =
        credentials.baseUrl.newBuilder()
            .addPathSegment(type)
            .addPathSegment(credentials.username)
            .addPathSegment(credentials.password)
            .addPathSegment(file)
            .build()
            .toString()
}
