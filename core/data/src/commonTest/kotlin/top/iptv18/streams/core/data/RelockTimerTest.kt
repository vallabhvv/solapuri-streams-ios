package top.iptv18.streams.core.data

import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class RelockTimerTest {
    private val min = 60_000L

    @Test
    fun shortAbsenceKeepsTheSessionAndLongAbsenceLocksIt() {
        val t = RelockTimer(afterMs = 5 * min)
        assertFalse(t.onForeground(0)) // never backgrounded
        t.onBackground(0)
        assertFalse(t.onForeground(4 * min))
        t.onBackground(10 * min)
        assertTrue(t.onForeground(15 * min))
        assertFalse(t.onForeground(16 * min)) // already handled
    }

    @Test
    fun repeatedBackgroundCallsKeepTheFirstTime() {
        val t = RelockTimer(afterMs = 5 * min)
        t.onBackground(0)
        t.onBackground(4 * min)
        assertTrue(t.onForeground(6 * min))
    }
}
