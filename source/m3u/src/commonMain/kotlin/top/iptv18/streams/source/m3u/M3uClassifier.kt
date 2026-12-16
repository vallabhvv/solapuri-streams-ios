package top.iptv18.streams.source.m3u

enum class M3uKind { LIVE, MOVIE, EPISODE }

/** Series/season/episode parsed from a title like "Show Name S01 E05" or "Show.Name.S1E5". */
data class EpisodeRef(val seriesName: String, val season: Int, val episode: Int)

/**
 * Decides whether an M3U entry is a live channel, a movie or a series episode.
 * Uses the Xtream-style URL layout when present (`/movie/`, `/series/`), then the file extension and title.
 */
object M3uClassifier {

    private val vodExtensions = setOf("mp4", "mkv", "avi", "mov", "m4v", "wmv", "flv", "webm", "mpg", "mpeg")
    private val episodeRegex = Regex("""^(.*?)[\s._\-]*\bS(\d{1,2})\s*[._\-]?\s*E(\d{1,3})\b""", RegexOption.IGNORE_CASE)

    fun classify(entry: M3uEntry): M3uKind {
        val path = entry.url.substringBefore('?').substringBefore('#').lowercase()
        if ("/series/" in path) return M3uKind.EPISODE
        if ("/movie/" in path || "/movies/" in path) return M3uKind.MOVIE
        val extension = path.substringAfterLast('/').substringAfterLast('.', missingDelimiterValue = "")
        if (extension in vodExtensions) {
            return if (episodeRef(entry.title) != null) M3uKind.EPISODE else M3uKind.MOVIE
        }
        return M3uKind.LIVE
    }

    fun episodeRef(title: String): EpisodeRef? {
        val match = episodeRegex.find(title) ?: return null
        val name = match.groupValues[1].replace('.', ' ').replace('_', ' ').trim().trimEnd('-', ':').trim()
        if (name.isEmpty()) return null
        return EpisodeRef(
            seriesName = name,
            season = match.groupValues[2].toInt(),
            episode = match.groupValues[3].toInt(),
        )
    }

    /** File extension of the stream, used as the container hint for playback. */
    fun extension(url: String): String? =
        url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', missingDelimiterValue = "")
            .lowercase().ifEmpty { null }?.takeIf { it.length <= 5 }
}
