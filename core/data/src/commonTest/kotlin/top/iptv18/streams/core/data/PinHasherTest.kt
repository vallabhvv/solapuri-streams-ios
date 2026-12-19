package top.iptv18.streams.core.data

import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class PinHasherTest {

    @Test
    fun hashVerifiesOnlyTheRightPin() {
        val record = PinHasher.hash("2468", iterations = 1_000)
        assertTrue(record.startsWith("v1:1000:"))
        assertTrue(PinHasher.verify("2468", record))
        assertFalse(PinHasher.verify("2469", record))
        assertFalse(PinHasher.verify("", record))
        // No field is the PIN itself (a substring check fails now and then: random hex can contain "2468").
        assertTrue(record.split(':').none { it == "2468" })
    }

    @Test
    fun saltMakesHashesDifferent() {
        assertNotEquals(PinHasher.hash("1234", iterations = 1_000), PinHasher.hash("1234", iterations = 1_000))
    }

    @Test
    fun malformedRecordsNeverVerify() {
        assertFalse(PinHasher.verify("1234", "garbage"))
        assertFalse(PinHasher.verify("1234", "v1:x:00:00"))
        assertFalse(PinHasher.verify("1234", "v2:1000:00:00"))
    }

    @Test
    fun pinFormat() {
        assertTrue(PinHasher.isValidPin("0000"))
        assertTrue(PinHasher.isValidPin("12345678"))
        assertFalse(PinHasher.isValidPin("123"))
        assertFalse(PinHasher.isValidPin("123456789"))
        assertFalse(PinHasher.isValidPin("12a4"))
    }
}
