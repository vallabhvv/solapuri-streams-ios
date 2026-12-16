package top.iptv18.streams.core.model

/**
 * Providers often name episodes "Show - S01E01 - Title" (or just "Show - S01E01 -"). The show, season and episode
 * are already shown next to the title, so only the episode's own name is kept; "Episode N" when nothing is left.
 */
object EpisodeTitles {
    private val code = Regex("""(?i)\b(S\d{1,3}\s*[ .x_-]?\s*E\d{1,4}|\d{1,2}x\d{1,3}|Season\s*\d+\s*Episode\s*\d+|Episode\s*\d+|Ep\.?\s*\d+|E\d{1,4})\b""")
    private val edges = Regex("""^[\s\-–—:|·.,_]+|[\s\-–—:|·.,_]+$""")

    fun clean(raw: String?, seriesName: String?, number: Int): String {
        var t = raw?.trim().orEmpty()
        if (!seriesName.isNullOrBlank() && t.startsWith(seriesName.trim(), ignoreCase = true)) {
            t = t.substring(seriesName.trim().length)
        }
        t = code.replace(t, " ")
        t = t.replace(Regex("""\s{2,}"""), " ")
        t = edges.replace(t, "").trim()
        // Separator runs left in the middle by removed parts ("Name -  - Title").
        t = t.replace(Regex("""\s*[-–—|:]\s*[-–—|:]\s*"""), " - ")
        return t.ifBlank { "Episode $number" }
    }
}
