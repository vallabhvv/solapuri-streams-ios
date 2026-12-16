package top.iptv18.streams.core.data

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class GuideMatcherTest {

    @Test
    fun matchesIdsCaseInsensitivelyAndNamesWhenIdMissing() {
        val matcher = GuideMatcher(
            listOf(
                GuideMatcher.Row("1", "BBC One HD", "BBCOne.uk"),
                GuideMatcher.Row("2", "Sky News FHD", null),
                GuideMatcher.Row("3", "Unknown Channel", null),
                GuideMatcher.Row("4", "BBC One SD", "bbcone.uk"),
            ),
        )
        assertEquals(setOf("BBCOne.uk", "bbcone.uk"), matcher.keysFor("bbcone.UK"))
        assertTrue(matcher.keysFor("skynews.uk").isEmpty())

        matcher.onChannel("skynews.uk", listOf("Sky News"))
        assertEquals(setOf("skynews.uk"), matcher.keysFor("SkyNews.uk"))
        assertEquals(mapOf("2" to "skynews.uk"), matcher.assignedByName)

        // A channel whose id already matches is never re-assigned by name.
        matcher.onChannel("BBCOne.uk", listOf("Unknown Channel"))
        assertEquals(mapOf("2" to "skynews.uk"), matcher.assignedByName)
    }

    @Test
    fun normalisesNames() {
        assertEquals("canalplus", GuideMatcher.normalizeName("Canal+ HD"))
        assertEquals("tf1", GuideMatcher.normalizeName("TF1 (4K)"))
        assertEquals("cafe", GuideMatcher.normalizeName("Café"))
    }
}
