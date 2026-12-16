package top.iptv18.streams.source.m3u

/** One playlist entry: the `#EXTINF` metadata plus the stream URL that follows it. */
data class M3uEntry(
    val title: String,
    val url: String,
    val attributes: Map<String, String>,
    val durationSecs: Int,
    /** `group-title` attribute, or the preceding `#EXTGRP` line. */
    val group: String?,
    /** `#EXTVLCOPT:http-user-agent=...` if present. */
    val userAgent: String? = null,
    /**
     * Playback property lines that came with the entry, as (kind, text): "kodi" for `#KODIPROP:`, "vlc" for
     * `#EXTVLCOPT:`, "http" for `#EXTHTTP:` (headers, DRM licence details, manifest type).
     */
    val props: List<Pair<String, String>> = emptyList(),
) {
    val tvgId: String? get() = attributes["tvg-id"].nullIfBlank()
    val tvgName: String? get() = attributes["tvg-name"].nullIfBlank()
    val logo: String? get() = attributes["tvg-logo"].nullIfBlank() ?: attributes["logo"].nullIfBlank()
    val channelNumber: Int? get() = attributes["tvg-chno"]?.trim()?.toIntOrNull()
    val catchupDays: Int
        get() = attributes["catchup-days"]?.trim()?.toIntOrNull()
            ?: attributes["timeshift"]?.trim()?.toIntOrNull()
            ?: 0
}

data class M3uStats(val entries: Int, val skippedLines: Int, val hadHeader: Boolean)

/**
 * Pull-based streaming reader for M3U / M3U8 (extended) playlists. Call [next] until it returns null.
 * Only one entry is held in memory at a time, so very large playlists are fine, and callers may suspend between entries.
 * [readLine] gives the next line without its line break, or null at the end (Android: M3uReader(Reader)).
 */
class M3uReader(private val readLine: () -> String?) {
    private var first = true
    private var pendingInfo: ExtInf? = null
    private var pendingGroup: String? = null
    private var pendingUserAgent: String? = null
    private val pendingProps = ArrayList<Pair<String, String>>()

    var entries = 0
        private set
    var skippedLines = 0
        private set
    var hadHeader = false
        private set

    /** Attributes of the `#EXTM3U` header line (e.g. `url-tvg`, `x-tvg-url`). */
    var headerAttributes: Map<String, String> = emptyMap()
        private set

    /** Guide (XMLTV) URLs announced in the header; several may be comma-separated. */
    val guideUrls: List<String>
        get() = listOfNotNull(headerAttributes["url-tvg"], headerAttributes["x-tvg-url"])
            .flatMap { it.split(',') }
            .map { it.trim() }
            .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
            .distinct()

    val stats: M3uStats get() = M3uStats(entries, skippedLines, hadHeader)

    fun next(): M3uEntry? {
        while (true) {
            var line = readLine() ?: return null
            if (first) {
                line = line.removePrefix("﻿")
                first = false
            }
            line = line.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    hadHeader = true
                    headerAttributes = ATTRIBUTE_REGEX.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2].trim() }
                }
                line.startsWith("#EXTINF:", ignoreCase = true) -> pendingInfo = parseExtInf(line.substring(8))
                line.startsWith("#EXTGRP:", ignoreCase = true) -> pendingGroup = line.substring(8).trim().ifEmpty { null }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substring(11).trim()
                    if (opt.startsWith("http-user-agent=", ignoreCase = true)) {
                        pendingUserAgent = opt.substringAfter('=').trim().ifEmpty { null }
                    }
                    pendingProps += "vlc" to opt
                }
                line.startsWith("#KODIPROP:", ignoreCase = true) -> pendingProps += "kodi" to line.substring(10).trim()
                line.startsWith("#EXTHTTP:", ignoreCase = true) -> pendingProps += "http" to line.substring(9).trim()
                line.startsWith("#") -> Unit // other directives and comments
                !looksLikeUrl(line) -> skippedLines++
                else -> {
                    val info = pendingInfo
                    val title = info?.title?.ifBlank { null }
                        ?: info?.attributes?.get("tvg-name")?.ifBlank { null }
                        ?: fallbackTitle(line)
                    val entry = M3uEntry(
                        title = title,
                        url = line,
                        attributes = info?.attributes ?: emptyMap(),
                        durationSecs = info?.duration ?: -1,
                        group = info?.attributes?.get("group-title")?.trim()?.ifEmpty { null } ?: pendingGroup,
                        userAgent = pendingUserAgent,
                        props = pendingProps.toList(),
                    )
                    entries++
                    pendingInfo = null
                    pendingGroup = null
                    pendingUserAgent = null
                    pendingProps.clear()
                    return entry
                }
            }
        }
    }

    private data class ExtInf(val duration: Int, val attributes: Map<String, String>, val title: String)

    /** Parses `-1 tvg-id="x" group-title="A, B",Title` (the title follows the first comma outside quotes). */
    private fun parseExtInf(body: String): ExtInf {
        var inQuotes = false
        var titleComma = -1
        for (i in body.indices) {
            when (body[i]) {
                '"' -> inQuotes = !inQuotes
                ',' -> if (!inQuotes) {
                    titleComma = i
                    break
                }
            }
        }
        val head = if (titleComma >= 0) body.substring(0, titleComma) else body
        val title = if (titleComma >= 0) body.substring(titleComma + 1).trim() else ""
        val durationToken = head.trimStart().takeWhile { !it.isWhitespace() }
        val duration = durationToken.toDoubleOrNull()?.toInt() ?: -1
        val attributes = LinkedHashMap<String, String>()
        ATTRIBUTE_REGEX.findAll(head).forEach { match ->
            attributes[match.groupValues[1].lowercase()] = match.groupValues[2].trim()
        }
        return ExtInf(duration, attributes, title)
    }

    private fun looksLikeUrl(line: String): Boolean {
        val scheme = line.substringBefore("://", missingDelimiterValue = "").lowercase()
        return scheme in URL_SCHEMES || line.startsWith("/")
    }

    private fun fallbackTitle(url: String): String =
        url.substringBefore('?').trimEnd('/').substringAfterLast('/').ifBlank { url }

    private companion object {
        val ATTRIBUTE_REGEX = Regex("""([A-Za-z0-9_\-]+)\s*=\s*"([^"]*)"""")
        val URL_SCHEMES = setOf("http", "https", "rtmp", "rtmps", "rtsp", "udp", "rtp", "mms")
    }
}

/** Convenience callback API over [M3uReader]. */
object M3uParser {
    fun parse(readLine: () -> String?, onEntry: (M3uEntry) -> Unit): M3uStats {
        val m3u = M3uReader(readLine)
        while (true) onEntry(m3u.next() ?: break)
        return m3u.stats
    }
}

private fun String?.nullIfBlank(): String? = this?.trim()?.ifEmpty { null }
