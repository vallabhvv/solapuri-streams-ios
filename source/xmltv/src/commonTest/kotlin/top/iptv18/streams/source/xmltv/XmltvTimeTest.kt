package top.iptv18.streams.source.xmltv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class XmltvTimeTest {

    @Test
    fun parsesXmltvTimes() {
        // 2026-11-25 12:00:00 UTC = 1795608000000 (checked with DateTimeOffset.ToUnixTimeMilliseconds)
        val noonUtc = 1_795_608_000_000L
        assertEquals(noonUtc, XmltvTime.parse("20261125120000 +0000"))
        assertEquals(noonUtc, XmltvTime.parse("20261125120000"))
        assertEquals(noonUtc, XmltvTime.parse("20261125130000 +0100"))
        assertEquals(noonUtc, XmltvTime.parse("20261125173000 +05:30"))
        assertEquals(noonUtc, XmltvTime.parse("202611251200"))
        assertEquals(noonUtc - 12 * 3_600_000L, XmltvTime.parse("20261125"))
        assertNull(XmltvTime.parse("2026"))
        assertNull(XmltvTime.parse("20261125120000 +01"))
        assertNull(XmltvTime.parse(null))
    }

    @Test
    fun calendarEdgesMatchJavaCalendar() {
        assertEquals(1_709_164_800_000L, XmltvTime.parse("20240229000000")) // leap day
        assertEquals(1_798_765_199_000L, XmltvTime.parse("20261231235959 -0100")) // crosses into 2027 in UTC
        assertEquals(XmltvTime.parse("20270125000000"), XmltvTime.parse("20261325000000")) // month 13 rolls over
        assertEquals(XmltvTime.parse("20261201000000"), XmltvTime.parse("20261131000000")) // 31 Nov rolls over
    }
}