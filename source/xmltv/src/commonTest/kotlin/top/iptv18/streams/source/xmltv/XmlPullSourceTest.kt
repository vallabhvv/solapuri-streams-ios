package top.iptv18.streams.source.xmltv

import okio.Buffer
import okio.GzipSink
import okio.buffer
import kotlin.test.Test
import kotlin.test.assertEquals

/** The iOS guide parser must give what the Android XmlPullParser gives for the same guide (see XmltvReaderTest). */
class XmlPullSourceTest {

    private val sample = """
        <?xml version="1.0" encoding="UTF-8"?>
        <!DOCTYPE tv SYSTEM "xmltv.dtd">
        <!-- comment with <tags> -->
        <tv generator-info-name="test">
          <channel id="news.uk">
            <display-name lang="en">News HD</display-name>
            <display-name>News</display-name>
            <icon src="http://img/news.png"/>
          </channel>
          <channel id="">
            <display-name>Broken</display-name>
          </channel>
          <programme start="20261125120000 +0000" stop="20261125130000 +0000" channel="news.uk">
            <title lang="en">Midday News &amp; Weather</title>
            <desc>Headlines &#8211; &#x1F4FA; it's &quot;live&quot;.</desc>
            <category>News</category>
          </programme>
          <programme start="20261125130000 +0100" channel='news.uk'>
            <title><![CDATA[Afternoon <Live>]]></title>
          </programme>
          <programme start="bad" stop="20261125140000 +0000" channel="news.uk"><title>Skipped</title></programme>
          <programme start="20261125140000 +0000" stop="20261125150000 +0000" channel="news.uk"><desc>no title</desc></programme>
        </tv>
    """.trimIndent()

    private fun readAll(reader: XmltvReader): List<XmltvItem> {
        val items = mutableListOf<XmltvItem>()
        while (true) items += reader.next() ?: break
        return items
    }

    @Test
    fun parsesLikeXmlPullParser() {
        val reader = xmltvReaderOf(Buffer().writeUtf8(sample))
        val items = readAll(reader)
        val channels = items.filterIsInstance<XmltvItem.Channel>().map { it.channel }
        val programmes = items.filterIsInstance<XmltvItem.Programme>().map { it.programme }

        assertEquals(listOf(XmltvChannel("news.uk", listOf("News HD", "News"), "http://img/news.png")), channels)
        assertEquals(2, programmes.size)
        assertEquals("Midday News & Weather", programmes[0].title)
        assertEquals("Headlines \u2013 \uD83D\uDCFA it's \"live\".", programmes[0].description)
        assertEquals("News", programmes[0].category)
        assertEquals(3_600_000L, programmes[0].stopMs - programmes[0].startMs)
        assertEquals("Afternoon <Live>", programmes[1].title)
        assertEquals(30 * 60_000L, programmes[1].stopMs - programmes[1].startMs)
        assertEquals(2, reader.skipped)
        assertEquals(1, reader.channels)
        assertEquals(2, reader.programmes)
    }

    @Test
    fun readsGzipCompressedGuides() {
        val gz = Buffer()
        GzipSink(gz).buffer().apply { writeUtf8(sample) }.close()
        assertEquals(3, readAll(xmltvReaderOf(gz)).size)
    }
}