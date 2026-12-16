package top.iptv18.streams.source.xmltv

import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Android entry point, unchanged for callers: the guide stream (plain or gzip) read with an XmlPullParser
 * (Android's `Xml.newPullParser()` on devices, kxml2 in JVM tests).
 */
fun XmltvReader(input: InputStream, parser: XmlPullParser): XmltvReader {
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
    parser.setInput(decompressIfNeeded(input), null)
    return XmltvReader(object : XmlPull {
        override fun next(): Int = parser.next()
        override val name: String? get() = parser.name
        override val depth: Int get() = parser.depth
        override val text: String? get() = parser.text
        override fun attribute(name: String): String? = parser.getAttributeValue(null, name)
    })
}

/** Wraps gzip-compressed guides (`.xml.gz`) transparently by checking the magic bytes. */
internal fun decompressIfNeeded(input: InputStream): InputStream {
    val buffered = if (input.markSupported()) input else BufferedInputStream(input, 64 * 1024)
    buffered.mark(2)
    val b1 = buffered.read()
    val b2 = buffered.read()
    buffered.reset()
    return if (b1 == 0x1f && b2 == 0x8b) BufferedInputStream(GZIPInputStream(buffered, 64 * 1024), 64 * 1024) else buffered
}