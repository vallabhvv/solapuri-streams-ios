package top.iptv18.streams.mobile.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** Movie and series ids go into routes encoded exactly as Android's Uri.encode did before navigation was shared. */
class RouteArgTest {
    @Test
    fun encodesLikeAndroidUri() {
        assertEquals("abc-XYZ_09.!~*'()", encodeRouteArg("abc-XYZ_09.!~*'()"))
        assertEquals("a%20b%2Fc%3Fd%26e%3D", encodeRouteArg("a b/c?d&e="))
        assertEquals("%C3%BC%E2%82%AC%25", encodeRouteArg("ü€%"))
        assertEquals("movie/7/x%3Ay", Routes.movie(7, "x:y"))
    }
}
