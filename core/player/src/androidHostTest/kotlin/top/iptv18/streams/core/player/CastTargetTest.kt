package top.iptv18.streams.core.player

import org.junit.Assert.assertEquals
import org.junit.Test

class CastTargetTest {
    @Test
    fun xtreamLiveTsBecomesHls() {
        val t = castTarget("http://host:8080/live/user/pass/123.ts", null)
        assertEquals("http://host:8080/live/user/pass/123.m3u8", t.url)
        assertEquals("application/x-mpegURL", t.mimeType)
        assertEquals("http://h/live/u/p/9.m3u8?token=1", castTarget("http://h/live/u/p/9.ts?token=1", null).url)
    }

    @Test
    fun otherStreamsKeepTheirAddressAndGetAType() {
        assertEquals(CastTarget("http://h/movie/u/p/5.mp4", "video/mp4"), castTarget("http://h/movie/u/p/5.mp4", null))
        assertEquals("application/x-mpegURL", castTarget("https://cdn/x/master.m3u8", null).mimeType)
        assertEquals("video/x-matroska", castTarget("http://h/series/u/p/7.mkv", null).mimeType)
        // Catch-up (timeshift) stays MPEG-TS: there is no HLS form of that address.
        assertEquals("video/mp2t", castTarget("http://h/timeshift/u/p/30/2026-11-25:14-00/1.ts", null).mimeType)
        // A known type is kept.
        assertEquals("application/x-mpegURL", castTarget("http://h/stream", "application/x-mpegURL").mimeType)
        assertEquals("video/*", castTarget("http://h/stream", null).mimeType)
    }
}
