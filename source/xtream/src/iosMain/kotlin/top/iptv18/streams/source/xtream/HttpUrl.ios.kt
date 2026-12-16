package top.iptv18.streams.source.xtream

import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSTimeZone
import platform.Foundation.NSURLComponents
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeZoneWithName

/**
 * OkHttp's HttpUrl rules (path segments, query encoding, default ports, "."/".." segments) for iOS, so both apps build
 * the same addresses from the same input. Parsing uses Foundation.
 * shortcut: no user info, fragments or IDN hosts (Xtream/Stalker addresses do not use them); add if a portal needs it.
 */
actual class HttpUrl private constructor(
    actual val scheme: String,
    actual val host: String,
    actual val port: Int,
    private val encodedSegments: List<String>,
    private val encodedQuery: List<Pair<String, String?>>,
) {
    actual val pathSegments: List<String> get() = encodedSegments.map { percentDecode(it, plusIsSpace = false) }

    actual val encodedPath: String get() = encodedSegments.joinToString("/", prefix = "/")

    actual fun queryParameter(name: String): String? = encodedQuery
        .firstOrNull { percentDecode(it.first, plusIsSpace = true) == name }
        ?.second?.let { percentDecode(it, plusIsSpace = true) }

    actual fun newBuilder(): Builder = Builder().also { b ->
        b.scheme = scheme
        b.host = host
        b.port = port
        b.segments.clear()
        b.segments += encodedSegments
        b.query += encodedQuery
    }

    override fun toString(): String = buildString {
        append(scheme).append("://")
        if (':' in host) append('[').append(host).append(']') else append(host)
        if (port != defaultPort(scheme)) append(':').append(port)
        encodedSegments.forEach { append('/').append(it) }
        if (encodedQuery.isNotEmpty()) {
            append('?')
            encodedQuery.forEachIndexed { i, (k, v) ->
                if (i > 0) append('&')
                append(k)
                if (v != null) append('=').append(v)
            }
        }
    }

    override fun equals(other: Any?): Boolean = other is HttpUrl && other.toString() == toString()
    override fun hashCode(): Int = toString().hashCode()

    actual class Builder actual constructor() {
        internal var scheme: String? = null
        internal var host: String? = null
        internal var port = -1
        internal val segments = mutableListOf("")
        internal val query = mutableListOf<Pair<String, String?>>()

        actual fun scheme(scheme: String): Builder = apply {
            require(scheme.equals("http", true) || scheme.equals("https", true)) { "unexpected scheme: $scheme" }
            this.scheme = scheme.lowercase()
        }

        actual fun host(host: String): Builder = apply {
            require(host.isNotEmpty()) { "unexpected host: $host" }
            this.host = host.lowercase()
        }

        actual fun port(port: Int): Builder = apply {
            require(port in 1..65535) { "unexpected port: $port" }
            this.port = port
        }

        actual fun addPathSegment(pathSegment: String): Builder = apply {
            val segment = canonicalize(pathSegment, PATH_SEGMENT_ENCODE_SET, plusIsSpace = false)
            when (segment.lowercase()) {
                ".", "%2e" -> return@apply
                "..", "%2e.", ".%2e", "%2e%2e" -> {
                    val removed = segments.removeAt(segments.lastIndex)
                    if (removed.isEmpty() && segments.isNotEmpty()) segments[segments.lastIndex] = "" else segments += ""
                    return@apply
                }
            }
            if (segments.last().isEmpty()) segments[segments.lastIndex] = segment else segments += segment
        }

        actual fun addQueryParameter(name: String, value: String?): Builder = apply {
            query += canonicalize(name, QUERY_COMPONENT_ENCODE_SET, plusIsSpace = true) to
                value?.let { canonicalize(it, QUERY_COMPONENT_ENCODE_SET, plusIsSpace = true) }
        }

        actual fun build(): HttpUrl {
            val s = scheme ?: throw IllegalStateException("scheme == null")
            val h = host ?: throw IllegalStateException("host == null")
            return HttpUrl(s, h, if (port != -1) port else defaultPort(s), segments.toList(), query.toList())
        }
    }
}

actual fun String.toHttpUrlOrNull(): HttpUrl? {
    val c = NSURLComponents.componentsWithString(trim()) ?: return null
    val scheme = c.scheme?.lowercase()?.takeIf { it == "http" || it == "https" } ?: return null
    val host = c.host?.takeIf { it.isNotEmpty() } ?: return null
    val b = HttpUrl.Builder().scheme(scheme).host(host)
    c.port?.intValue?.let { if (it !in 1..65535) return null else b.port(it) }
    val path = c.percentEncodedPath.orEmpty()
    if (path.isNotEmpty()) {
        b.segments.clear()
        b.segments += path.removePrefix("/").split('/')
    }
    c.percentEncodedQuery?.split('&')?.forEach { part ->
        val at = part.indexOf('=')
        b.query += if (at < 0) part to null else part.substring(0, at) to part.substring(at + 1)
    }
    return b.build()
}

internal actual fun formatServerTime(epochMs: Long, timeZoneId: String?): String {
    val formatter = NSDateFormatter()
    formatter.locale = NSLocale(localeIdentifier = "en_US_POSIX")
    formatter.dateFormat = "yyyy-MM-dd:HH-mm"
    // Like java.util.TimeZone.getTimeZone: an unknown id means UTC.
    formatter.timeZone = timeZoneId?.let { NSTimeZone.timeZoneWithName(it) } ?: NSTimeZone.timeZoneWithName("UTC")!!
    return formatter.stringFromDate(NSDate.dateWithTimeIntervalSince1970(epochMs / 1000.0))
}

// OkHttp's encode sets (okhttp3.internal.url): characters always percent-encoded besides controls, '%' and non-ASCII.
private const val PATH_SEGMENT_ENCODE_SET = " \"<>^`{}|/\\?#"
private const val QUERY_COMPONENT_ENCODE_SET = " !\"#$&'(),/:;<=>?@[]\\^`{|}~"
private const val HEX = "0123456789ABCDEF"

private fun defaultPort(scheme: String) = if (scheme == "https") 443 else 80

private fun canonicalize(text: String, encodeSet: String, plusIsSpace: Boolean): String = buildString {
    for (byte in text.encodeToByteArray()) {
        val b = byte.toInt() and 0xFF
        val c = b.toChar()
        if (b < 0x20 || b >= 0x7F || c == '%' || c in encodeSet || (c == '+' && plusIsSpace)) {
            append('%').append(HEX[b shr 4]).append(HEX[b and 15])
        } else {
            append(c)
        }
    }
}

/** Decodes %XX sequences (invalid ones stay as they are), and '+' to a space when [plusIsSpace]. */
private fun percentDecode(text: String, plusIsSpace: Boolean): String {
    if ('%' !in text && !(plusIsSpace && '+' in text)) return text
    val out = ArrayList<Byte>(text.length)
    val bytes = text.encodeToByteArray()
    var i = 0
    while (i < bytes.size) {
        val c = bytes[i].toInt().toChar()
        val hi = if (c == '%' && i + 2 < bytes.size) HEX.indexOf(bytes[i + 1].toInt().toChar().uppercaseChar()) else -1
        val lo = if (hi >= 0) HEX.indexOf(bytes[i + 2].toInt().toChar().uppercaseChar()) else -1
        when {
            lo >= 0 -> { out += ((hi shl 4) or lo).toByte(); i += 3 }
            c == '+' && plusIsSpace -> { out += ' '.code.toByte(); i++ }
            else -> { out += bytes[i]; i++ }
        }
    }
    return out.toByteArray().decodeToString()
}
