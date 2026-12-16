package top.iptv18.streams.core.player

import org.junit.Assert.assertEquals
import org.junit.Test
import top.iptv18.streams.core.player.FieldMergingTrackOutput.Companion.isSecondField
import top.iptv18.streams.core.player.FieldMergingTrackOutput.FieldInfo

/** Pairing of interlaced H.264 field pictures (the cause of the lasting green picture after one lost field). */
class FieldPairingTest {

    private fun top(frameNum: Int, ref: Boolean = true, idr: Boolean = false) = FieldInfo(bottom = false, frameNum = frameNum, reference = ref, idr = idr)
    private fun bottom(frameNum: Int, ref: Boolean = true, idr: Boolean = false) = FieldInfo(bottom = true, frameNum = frameNum, reference = ref, idr = idr)

    /** Replays the pairing over [fields] and returns the emitted samples as lists of field indices. */
    private fun pair(fields: List<FieldInfo>): List<List<Int>> {
        val out = mutableListOf<List<Int>>()
        var held: Int? = null
        fields.forEachIndexed { i, f ->
            val h = held
            if (h != null && isSecondField(fields[h], f)) {
                out += listOf(h, i)
                held = null
            } else {
                h?.let { out += listOf(it) }
                held = i
            }
        }
        held?.let { out += listOf(it) }
        return out
    }

    @Test
    fun pairsFieldsOfTheSameFrame() {
        val fields = listOf(top(0, idr = true), bottom(0), top(1), bottom(1), top(2), bottom(2))
        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4, 5)), pair(fields))
    }

    @Test
    fun recoversAtOnceAfterALostField() {
        // The bottom field of frame 1 is lost: frame 1's top field goes alone, frame 2 pairs normally again.
        val fields = listOf(top(0, idr = true), bottom(0), top(1), top(2), bottom(2), top(3), bottom(3))
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3, 4), listOf(5, 6)), pair(fields))
    }

    @Test
    fun neverJoinsFieldsOfDifferentFrames() {
        // Top field of frame 1 lost: its bottom field must not be joined with frame 2's top field (what parity-only
        // pairing did, from then on for every frame).
        val fields = listOf(top(0, idr = true), bottom(0), bottom(1), top(2), bottom(2), top(3), bottom(3))
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3, 4), listOf(5, 6)), pair(fields))
    }

    @Test
    fun anIdrFieldAlwaysStartsAFrame() {
        assertEquals(false, isSecondField(top(0), bottom(0, idr = true)))
    }

    @Test
    fun referenceAndNonReferenceFieldsAreNotJoined() {
        assertEquals(false, isSecondField(top(4, ref = false), bottom(4, ref = true)))
        assertEquals(true, isSecondField(bottom(4, ref = false), top(4, ref = false)))
    }
}
