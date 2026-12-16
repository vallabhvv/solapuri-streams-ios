package top.iptv18.streams.source.xmltv

/** `<channel id="..."><display-name>..</display-name><icon src=".."/></channel>` */
data class XmltvChannel(val id: String, val displayNames: List<String>, val icon: String?)

/** `<programme start=".." stop=".." channel=".."><title>..</title><desc>..</desc></programme>` */
data class XmltvProgramme(
    val channelId: String,
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val description: String?,
    val category: String?,
)

sealed interface XmltvItem {
    data class Channel(val channel: XmltvChannel) : XmltvItem
    data class Programme(val programme: XmltvProgramme) : XmltvItem
}

/**
 * Pull-based streaming reader for XMLTV guides. Call [next] until it returns null.
 * Only the current element is held in memory, so multi-hundred-megabyte guides are fine.
 * The caller supplies the XML pull parser ([XmlPull]; Android: `XmltvReader(InputStream, XmlPullParser)`).
 * Programmes with unparsable times or without a title are skipped and counted in [skipped].
 */
class XmltvReader(private val parser: XmlPull) {

    var channels = 0
        private set
    var programmes = 0
        private set
    var skipped = 0
        private set

    fun next(): XmltvItem? {
        while (true) {
            val event = parser.next()
            if (event == XmlPull.END_DOCUMENT) return null
            if (event != XmlPull.START_TAG) continue
            when (parser.name) {
                "channel" -> readChannel()?.let { channels++; return XmltvItem.Channel(it) }
                "programme" -> {
                    val programme = readProgramme()
                    if (programme == null) skipped++ else {
                        programmes++
                        return XmltvItem.Programme(programme)
                    }
                }
            }
        }
    }

    private fun readChannel(): XmltvChannel? {
        val id = parser.attribute("id")?.trim()
        val names = mutableListOf<String>()
        var icon: String? = null
        val depth = parser.depth
        while (true) {
            val event = parser.next()
            if (event == XmlPull.END_DOCUMENT) break
            if (event == XmlPull.END_TAG && parser.depth == depth) break
            if (event != XmlPull.START_TAG) continue
            when (parser.name) {
                "display-name" -> parser.nextTextSafe()?.let { names += it }
                "icon" -> icon = icon ?: parser.attribute("src")?.trim()?.ifEmpty { null }
            }
        }
        if (id.isNullOrEmpty()) return null
        return XmltvChannel(id, names, icon)
    }

    private fun readProgramme(): XmltvProgramme? {
        val channel = parser.attribute("channel")?.trim()
        val start = XmltvTime.parse(parser.attribute("start"))
        val stop = XmltvTime.parse(parser.attribute("stop"))
        var title: String? = null
        var desc: String? = null
        var category: String? = null
        val depth = parser.depth
        while (true) {
            val event = parser.next()
            if (event == XmlPull.END_DOCUMENT) break
            if (event == XmlPull.END_TAG && parser.depth == depth) break
            if (event != XmlPull.START_TAG) continue
            when (parser.name) {
                "title" -> title = title ?: parser.nextTextSafe()
                "desc" -> desc = desc ?: parser.nextTextSafe()
                "category" -> category = category ?: parser.nextTextSafe()
            }
        }
        if (channel.isNullOrEmpty() || start == null || title.isNullOrEmpty()) return null
        // Some guides omit stop; give such entries a nominal 30 minutes so they remain usable.
        val end = stop?.takeIf { it > start } ?: (start + 30 * 60_000L)
        return XmltvProgramme(channel, start, end, title, desc, category)
    }

    /** Text of a simple element; tolerates nested markup by concatenating text. */
    private fun XmlPull.nextTextSafe(): String? {
        val depth = depth
        val sb = StringBuilder()
        while (true) {
            val event = next()
            if (event == XmlPull.TEXT || event == XmlPull.CDSECT) sb.append(text)
            if (event == XmlPull.END_DOCUMENT) break
            if (event == XmlPull.END_TAG && this.depth == depth) break
        }
        return sb.toString().trim().ifEmpty { null }
    }
}

/** The XmlPullParser calls the reader needs. Android: XmlPullParser itself (XmltvReader.android.kt). */
interface XmlPull {
    /** Moves to the next event: one of the constants below (others are ignored). */
    fun next(): Int
    val name: String?
    val depth: Int
    val text: String?
    fun attribute(name: String): String?

    companion object {
        // Same values as org.xmlpull.v1.XmlPullParser.
        const val END_DOCUMENT = 1
        const val START_TAG = 2
        const val END_TAG = 3
        const val TEXT = 4
        const val CDSECT = 5
    }
}