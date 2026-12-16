package top.iptv18.streams.core.data

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test
import top.iptv18.streams.core.data.stalker.StalkerClient

class StalkerClientTest {

    @Test
    fun normalisesMacAddresses() {
        assertEquals("00:1A:79:AB:CD:EF", StalkerClient.normalizeMac("00:1a:79:ab:cd:ef"))
        assertEquals("00:1A:79:AB:CD:EF", StalkerClient.normalizeMac(" 00-1A-79-AB-CD-EF "))
        assertEquals("00:1A:79:AB:CD:EF", StalkerClient.normalizeMac("001A79ABCDEF"))
        assertNull(StalkerClient.normalizeMac("00:1A:79:AB:CD"))
        assertNull(StalkerClient.normalizeMac("00:1A:79:AB:CD:XZ"))
    }

    @Test
    fun findsApiAddressesForCommonPortalForms() {
        val c = StalkerClient.apiCandidates("http://example.com:8080/c/").map { it.toString() }
        assertEquals("http://example.com:8080/portal.php", c.first())
        assertTrue("http://example.com:8080/server/load.php" in c)
        assertTrue("http://example.com:8080/stalker_portal/server/load.php" in c)

        val s = StalkerClient.apiCandidates("example.com/stalker_portal/c/").map { it.toString() }
        assertEquals("http://example.com/stalker_portal/server/load.php", s.first())

        val direct = StalkerClient.apiCandidates("http://example.com:88/portal.php").map { it.toString() }
        assertEquals("http://example.com:88/portal.php", direct.first())

        assertTrue(StalkerClient.apiCandidates("   ").isEmpty())
    }

    @Test
    fun optionalLoginFieldsOnlyWhenGiven() {
        assertNull(StalkerExtras().toAccountTemplate())
        assertNull(StalkerExtras(login = "  ").toAccountTemplate())
        val t = StalkerExtras(login = " user ", password = "p w", serial = "", deviceId = "ABC").toAccountTemplate()!!
        assertEquals("user", t.login)
        assertEquals("p w", t.password)
        assertNull(t.serial)
        assertEquals("ABC", t.deviceId)
        assertNull(t.deviceId2)
    }
}