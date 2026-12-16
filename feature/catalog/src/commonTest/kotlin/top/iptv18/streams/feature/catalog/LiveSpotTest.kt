package top.iptv18.streams.feature.catalog

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class LiveSpotTest {

    @Test
    fun spotLeftByTurningThePhoneIsTakenOnce() {
        LiveSpot.leave(LiveSpot.Spot(playlistId = 3, groupId = "news", channelId = "c42", playing = true))
        val spot = LiveSpot.take()
        assertEquals(3L, spot?.playlistId)
        assertEquals("news", spot?.groupId)
        assertEquals("c42", spot?.channelId)
        assertTrue(spot!!.playing)
        assertNull(LiveSpot.take())
    }

    @Test
    fun nothingToTakeWithoutATurn() {
        LiveSpot.take()
        assertNull(LiveSpot.take())
    }
}
