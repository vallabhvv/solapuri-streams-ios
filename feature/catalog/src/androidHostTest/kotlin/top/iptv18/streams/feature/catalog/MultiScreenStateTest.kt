package top.iptv18.streams.feature.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.iptv18.streams.core.model.Channel

class MultiScreenStateTest {
    private fun channel(id: String) = Channel(
        playlistId = 1, id = id, name = "C$id", logo = null, categoryId = null, number = null,
        epgChannelId = null, catchupDays = 0,
    )

    @Test
    fun onlyVisibleWindowsCountTowardsTheConnectionLimit() {
        val slots = listOf(MultiSlot(channel("1")), MultiSlot(channel("2")), MultiSlot(), MultiSlot(channel("4")))
        val two = MultiScreenState(slotCount = 2, slots = slots, maxConnections = 2)
        assertEquals(2, two.activeStreams)
        assertFalse(two.overConnectionLimit)

        val four = two.copy(slotCount = 4)
        assertEquals(3, four.activeStreams)
        assertTrue(four.overConnectionLimit)
    }

    @Test
    fun unknownOrZeroLimitNeverWarns() {
        val slots = List(4) { MultiSlot(channel("$it")) }
        assertFalse(MultiScreenState(slotCount = 4, slots = slots, maxConnections = null).overConnectionLimit)
        assertFalse(MultiScreenState(slotCount = 4, slots = slots, maxConnections = 0).overConnectionLimit)
    }
}
