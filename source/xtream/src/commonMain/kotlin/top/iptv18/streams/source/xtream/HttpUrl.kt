package top.iptv18.streams.source.xtream

/**
 * An http(s) address. Android: OkHttp's own `okhttp3.HttpUrl` (so Android builds exactly the URLs it always did);
 * iOS: the same parsing and percent-encoding rules, written out (HttpUrl.ios.kt). `toString()` gives the address.
 */
expect class HttpUrl {
    val scheme: String
    val host: String
    val port: Int
    /** Decoded path segments; "http://h/" has one empty segment. */
    val pathSegments: List<String>
    /** Percent-encoded path, starting with '/'. */
    val encodedPath: String
    fun queryParameter(name: String): String?
    fun newBuilder(): Builder

    class Builder() {
        fun scheme(scheme: String): Builder
        fun host(host: String): Builder
        fun port(port: Int): Builder
        fun addPathSegment(pathSegment: String): Builder
        fun addQueryParameter(name: String, value: String?): Builder
        fun build(): HttpUrl
    }
}

/** Parses an http(s) address, or null when it is not one. */
expect fun String.toHttpUrlOrNull(): HttpUrl?

/** "yyyy-MM-dd:HH-mm" of [epochMs] in the IANA time zone [timeZoneId] (UTC when null or unknown). Xtream catch-up. */
internal expect fun formatServerTime(epochMs: Long, timeZoneId: String?): String
