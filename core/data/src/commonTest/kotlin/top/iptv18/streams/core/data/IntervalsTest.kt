package top.iptv18.streams.core.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Intervals must answer floor/ceiling like java.util.TreeMap.floorEntry/ceilingEntry did. */
class IntervalsTest {
    @Test
    fun floorAndCeilingLikeTreeMap() {
        val t = Intervals()
        assertNull(t.floor(5))
        assertNull(t.ceiling(5))
        t[10] = 20
        t[30] = 40
        t[0] = 5
        assertEquals(0L to 5L, t.floor(0))
        assertEquals(0L to 5L, t.floor(9))
        assertEquals(10L to 20L, t.floor(10))
        assertEquals(10L to 20L, t.floor(29))
        assertEquals(30L to 40L, t.floor(1000))
        assertNull(t.floor(-1))
        assertEquals(0L to 5L, t.ceiling(-1))
        assertEquals(10L to 20L, t.ceiling(6))
        assertEquals(30L to 40L, t.ceiling(30))
        assertNull(t.ceiling(31))
        t[10] = 25 // same start: value replaced, no duplicate key
        assertEquals(10L to 25L, t.floor(12))
        assertEquals(30L to 40L, t.ceiling(11))
    }
}