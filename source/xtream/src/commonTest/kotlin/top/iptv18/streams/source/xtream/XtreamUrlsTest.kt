package top.iptv18.streams.source.xtream

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Runs on Android (OkHttp's HttpUrl) and iOS (HttpUrl.ios.kt): both must build the same addresses. */
class XtreamUrlsTest {

    @Test
    fun urlNormalisationAndStreamUrls() {
        assertEquals("http://example.com:8080/", XtreamUrls.normalizeServer(" example.com:8080 ").toString())
        assertEquals("https://tv.example/", XtreamUrls.normalizeServer("https://tv.example/player_api.php?x=1").toString())
        assertEquals("http://h.example/panel/", XtreamUrls.normalizeServer("http://h.example/panel/get.php").toString())
        assertNull(XtreamUrls.normalizeServer("ftp://nope"))
        assertNull(XtreamUrls.normalizeServer("   "))

        val fromM3u = XtreamUrls.credentialsFromM3uUrl("http://h.example:80/get.php?username=a&password=b&type=m3u_plus&output=ts")
        assertNotNull(fromM3u)
        assertEquals("a", fromM3u.username)
        assertEquals("b", fromM3u.password)
        assertNull(XtreamUrls.credentialsFromM3uUrl("http://h.example/list.m3u"))

        val c = XtreamCredentials(XtreamUrls.normalizeServer("http://h.example:8080")!!, "u s", "p/w")
        assertEquals("http://h.example:8080/live/u%20s/p%2Fw/101.ts", XtreamUrls.live(c, "101", "ts"))
        assertEquals("http://h.example:8080/movie/u%20s/p%2Fw/7.mkv", XtreamUrls.movie(c, "7", "mkv"))
        assertEquals("http://h.example:8080/series/u%20s/p%2Fw/21.mp4", XtreamUrls.episode(c, "21", null))
        assertTrue(c.toString().contains("password=***"))
    }

    @Test
    fun timeshiftUrlUsesServerTimezone() {
        val c = XtreamCredentials(XtreamUrls.normalizeServer("http://h.example:8080")!!, "u", "p")
        val noonUtc = 1_795_608_000_000L // 2026-11-25 12:00 UTC
        assertEquals("http://h.example:8080/timeshift/u/p/60/2026-11-25:12-00/101.ts", XtreamUrls.timeshift(c, "101", noonUtc, 60, null))
        assertEquals("http://h.example:8080/timeshift/u/p/45/2026-11-25:17-30/101.ts", XtreamUrls.timeshift(c, "101", noonUtc, 45, "Asia/Kolkata"))
        assertEquals("http://h.example:8080/timeshift/u/p/1/2026-11-25:12-00/7.ts", XtreamUrls.timeshift(c, "7", noonUtc, 0, "UTC"))
    }

    @Test
    fun queryAndPathEncodingMatchOkHttp() {
        val c = XtreamCredentials(XtreamUrls.normalizeServer("HTTP://H.Example:8080/Panel/")!!, "u s", "p@ss+&!é")
        assertEquals(
            "http://h.example:8080/Panel/player_api.php?username=u%20s&password=p%40ss%2B%26%21%C3%A9&action=get_series_info&series_id=5",
            XtreamUrls.api(c, "get_series_info", "series_id" to "5").toString(),
        )
        assertEquals("http://h.example:8080/Panel/live/u%20s/p@ss+&!%C3%A9/9.ts", XtreamUrls.live(c, "9", "ts"))
        assertEquals("https://h.example/", XtreamUrls.normalizeServer("https://h.example:443")!!.toString())
        assertEquals(listOf("a b", "c"), "http://h.example/a%20b/c".toHttpUrlOrNull()!!.pathSegments)
        assertEquals("x y", "http://h.example/get.php?username=x+y".toHttpUrlOrNull()!!.queryParameter("username"))
    }
}