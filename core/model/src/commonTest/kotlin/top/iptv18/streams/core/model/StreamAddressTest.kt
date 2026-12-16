package top.iptv18.streams.core.model

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class StreamAddressTest {

    private fun props(vararg lines: Pair<String, String>): Map<String, String> =
        lines.fold(LinkedHashMap()) { acc, (kind, text) -> acc.apply { putAll(StreamAddress.propsFromLine(kind, text)) } }

    @Test
    fun plainAddressIsUnchanged() {
        val url = "http://tv.example:8080/live/u/p/101.ts"
        assertEquals(url, StreamAddress.encode(url, emptyMap()))
        val parsed = StreamAddress.decode(url)
        assertEquals(url, parsed.url)
        assertTrue(parsed.headers.isEmpty())
        assertNull(parsed.drm)
        assertNull(parsed.mimeType)
    }

    @Test
    fun clearKeyPairsBecomeEmeLicence() {
        val stored = StreamAddress.encode(
            "https://cdn.example/live/manifest.mpd",
            props(
                "kodi" to "inputstream.adaptive.license_type=clearkey",
                "kodi" to "inputstream.adaptive.license_key=00112233445566778899aabbccddeeff:ffeeddccbbaa99887766554433221100",
            ),
        )
        val parsed = StreamAddress.decode(stored)
        assertEquals("https://cdn.example/live/manifest.mpd", parsed.url)
        assertEquals(StreamAddress.DASH_MIME, parsed.mimeType)
        val drm = parsed.drm!!
        assertEquals(StreamDrm.CLEARKEY, drm.scheme)
        assertNull(drm.licenseUrl)
        assertEquals(
            """{"keys":[{"kty":"oct","kid":"ABEiM0RVZneImaq7zN3u_w","k":"_-7dzLuqmYh3ZlVEMyIRAA"}],"type":"temporary"}""",
            drm.clearKeyResponse,
        )
    }

    @Test
    fun widevineLicenceServerWithHeaders() {
        val stored = StreamAddress.encode(
            "https://cdn.example/a/index.mpd?token=1",
            props(
                "kodi" to "inputstream.adaptive.manifest_type=mpd",
                "kodi" to "inputstream.adaptive.license_type=com.widevine.alpha",
                "kodi" to "inputstream.adaptive.license_key=https://lic.example/wv|Referer=https%3A%2F%2Fsite.example%2F&X-Token=abc|R{SSM}|",
            ),
        )
        val drm = StreamAddress.decode(stored).drm!!
        assertEquals(StreamDrm.WIDEVINE, drm.scheme)
        assertEquals("https://lic.example/wv", drm.licenseUrl)
        assertEquals(mapOf("Referer" to "https://site.example/", "X-Token" to "abc"), drm.licenseHeaders)
    }

    @Test
    fun headersFromVlcHttpAndPipe() {
        val stored = StreamAddress.encode(
            "https://cdn.example/live.m3u8|Referer=https://site.example/&User-Agent=Pipe",
            props("vlc" to "http-user-agent=Vlc/1", "http" to """{"cookie":"a=b","origin":"https://o.example"}"""),
        )
        val parsed = StreamAddress.decode(stored)
        assertEquals("https://cdn.example/live.m3u8", parsed.url)
        assertEquals(StreamAddress.HLS_MIME, parsed.mimeType)
        // Property lines win over the address's own "|" part.
        assertEquals("Vlc/1", parsed.headers["User-Agent"])
        assertEquals("https://site.example/", parsed.headers["Referer"])
        assertEquals("a=b", parsed.headers["Cookie"])
        assertEquals("https://o.example", parsed.headers["Origin"])
    }

    @Test
    fun hexJsonClearKeysAndUnknownTypes() {
        val json = StreamAddress.drmOf("org.w3.clearkey", """{"00112233445566778899aabbccddeeff":"ffeeddccbbaa99887766554433221100"}""")
        assertEquals(StreamDrm.CLEARKEY, json?.scheme)
        assertTrue(json?.clearKeyResponse!!.contains("\"kid\":\"ABEiM0RVZneImaq7zN3u_w\""))
        assertNull(StreamAddress.drmOf("com.example.unknown", "x"))
        assertNull(StreamAddress.drmOf(null, null))
    }

    @Test
    fun base64UrlWithoutPadding() {
        assertEquals("", StreamAddress.base64Url(ByteArray(0)))
        assertEquals("Zg", StreamAddress.base64Url("f".encodeToByteArray()))
        assertEquals("Zm8", StreamAddress.base64Url("fo".encodeToByteArray()))
        assertEquals("Zm9v", StreamAddress.base64Url("foo".encodeToByteArray()))
        assertEquals("-_8", StreamAddress.base64Url(byteArrayOf(0xFB.toByte(), 0xFF.toByte())))
    }
}
