package top.iptv18.streams.feature.catalog

import kotlin.test.Test
import kotlin.test.assertEquals

/** Same text as the old "%s%d:%02d:%02d" format (hours unpadded, minutes and seconds two digits). */
class FormatOffsetTest {
    @Test
    fun matchesTheOldFormat() {
        assertEquals("0:00:00", SettingsBuilder.formatOffset(0))
        assertEquals("0:00:59", SettingsBuilder.formatOffset(59))
        assertEquals("-1:02:05", SettingsBuilder.formatOffset(-3725))
        assertEquals("12:00:00", SettingsBuilder.formatOffset(43_200))
    }
}
