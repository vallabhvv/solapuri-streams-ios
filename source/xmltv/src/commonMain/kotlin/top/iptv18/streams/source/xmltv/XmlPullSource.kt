package top.iptv18.streams.source.xmltv

import okio.BufferedSource
import okio.ByteString.Companion.encodeUtf8
import okio.GzipSource
import okio.buffer

/**
 * A guide download (plain or gzip, detected by its magic bytes) read with [XmlPullSource].
 * Used on iOS; Android keeps its own XmlPullParser (XmltvReader.android.kt).
 */
fun xmltvReaderOf(source: BufferedSource): XmltvReader {
    val peek = source.peek()
    val gzip = source.request(2) && peek.readByte() == 0x1f.toByte() && peek.readByte() == 0x8b.toByte()
    return XmltvReader(XmlPullSource(if (gzip) GzipSource(source).buffer() else source))
}

/**
 * Minimal streaming XML pull parser with XmlPullParser's `next()` behaviour for what XMLTV uses: start/end tags
 * (an empty tag gives both), attributes, text with entities, CDATA as text; comments, processing instructions and
 * DOCTYPE are skipped. Depth: +1 at a start tag, back after its end tag.
 * shortcut: UTF-8 only and unknown entities kept as written (XMLTV guides are UTF-8); add charsets if one is not.
 */
class XmlPullSource(private val src: BufferedSource) : XmlPull {
    override var name: String? = null
        private set
    override var text: String? = null
        private set
    override var depth: Int = 0
        private set
    private var attributes: Map<String, String> = emptyMap()
    private var emptyTagEnd = false
    private var leaveElement = false

    override fun attribute(name: String): String? = attributes[name]

    override fun next(): Int {
        if (leaveElement) {
            depth--
            leaveElement = false
        }
        if (emptyTagEnd) {
            emptyTagEnd = false
            leaveElement = true
            attributes = emptyMap()
            return XmlPull.END_TAG
        }
        while (true) {
            if (src.exhausted()) return XmlPull.END_DOCUMENT
            if (src.buffer[0] != LT) {
                val end = src.indexOf(LT)
                text = decodeEntities(if (end < 0) src.readUtf8() else src.readUtf8(end))
                return XmlPull.TEXT
            }
            when {
                src.rangeEquals(0, CDATA) -> {
                    src.skip(CDATA.size.toLong())
                    text = src.readUtf8(src.indexOfOrEnd(CDATA_END))
                    src.skipIfAvailable(CDATA_END.size.toLong())
                    return XmlPull.TEXT
                }
                src.rangeEquals(0, COMMENT) -> skipPast(COMMENT_END)
                src.rangeEquals(0, PI) -> skipPast(PI_END)
                src.rangeEquals(0, DECL) -> skipDeclaration()
                src.rangeEquals(0, END_OPEN) -> {
                    src.skip(2)
                    name = readTag().trim()
                    attributes = emptyMap()
                    leaveElement = true
                    return XmlPull.END_TAG
                }
                else -> {
                    src.skip(1)
                    val tag = readTag()
                    val selfClosing = tag.endsWith('/')
                    val body = if (selfClosing) tag.dropLast(1) else tag
                    val nameEnd = body.indexOfFirst { it.isWhitespace() }.let { if (it < 0) body.length else it }
                    name = body.substring(0, nameEnd)
                    attributes = parseAttributes(body, nameEnd)
                    depth++
                    emptyTagEnd = selfClosing
                    return XmlPull.START_TAG
                }
            }
        }
    }

    /** The rest of a tag up to its '>' (quotes respected), without the '>'. */
    private fun readTag(): String {
        val out = okio.Buffer()
        var quote = 0.toByte()
        while (!src.exhausted()) {
            val b = src.readByte()
            if (quote != 0.toByte()) {
                if (b == quote) quote = 0
            } else if (b == QUOTE || b == APOS) {
                quote = b
            } else if (b == GT) {
                break
            }
            out.writeByte(b.toInt())
        }
        return out.readUtf8()
    }

    private fun parseAttributes(tag: String, from: Int): Map<String, String> {
        val map = HashMap<String, String>()
        ATTRIBUTE.findAll(tag.substring(from)).forEach { m ->
            map[m.groupValues[1]] = decodeEntities(m.groupValues[2].ifEmpty { m.groupValues[3] })
        }
        return map
    }

    private fun skipPast(terminator: okio.ByteString) {
        src.skip(src.indexOfOrEnd(terminator))
        src.skipIfAvailable(terminator.size.toLong())
    }

    /** `<!DOCTYPE …>` including an internal `[ … ]` subset. */
    private fun skipDeclaration() {
        var brackets = 0
        while (!src.exhausted()) {
            when (src.readByte()) {
                '['.code.toByte() -> brackets++
                ']'.code.toByte() -> brackets--
                GT -> if (brackets <= 0) return
            }
        }
    }

    private fun BufferedSource.indexOfOrEnd(bytes: okio.ByteString): Long = indexOf(bytes).let { if (it < 0) { request(Long.MAX_VALUE); buffer.size } else it }

    private fun BufferedSource.skipIfAvailable(count: Long) {
        if (request(count)) skip(count) else skip(buffer.size)
    }

    private companion object {
        const val LT = '<'.code.toByte()
        const val GT = '>'.code.toByte()
        const val QUOTE = '"'.code.toByte()
        const val APOS = '\''.code.toByte()
        val CDATA = "<![CDATA[".encodeUtf8()
        val CDATA_END = "]]>".encodeUtf8()
        val COMMENT = "<!--".encodeUtf8()
        val COMMENT_END = "-->".encodeUtf8()
        val PI = "<?".encodeUtf8()
        val PI_END = "?>".encodeUtf8()
        val DECL = "<!".encodeUtf8()
        val END_OPEN = "</".encodeUtf8()
        val ATTRIBUTE = Regex("""([\w:.\-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
        val ENTITY = Regex("""&(#[0-9]+|#x[0-9a-fA-F]+|amp|lt|gt|quot|apos);""")

        fun decodeEntities(text: String): String = if ('&' !in text) text else ENTITY.replace(text) { m ->
            when (val e = m.groupValues[1]) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                else -> {
                    val code = if (e.startsWith("#x")) e.substring(2).toInt(16) else e.substring(1).toInt()
                    if (code <= 0xFFFF) code.toChar().toString() else {
                        val v = code - 0x10000
                        charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString()
                    }
                }
            }
        }
    }
}
