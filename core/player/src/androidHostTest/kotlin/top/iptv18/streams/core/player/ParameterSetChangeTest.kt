package top.iptv18.streams.core.player

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.TrackOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A stream that changes its SPS mid-way (provider switched encoder) must reach the decoder as a new format. */
class ParameterSetChangeTest {

    private class Recorder : TrackOutput {
        val formats = mutableListOf<Format>()
        var samples = 0
        override fun format(format: Format) { formats += format }
        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int = error("unused")
        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) = Unit // contents not needed
        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) { samples++ }
    }

    /** Minimal bit writer for building H.264 parameter sets. */
    private class Bits {
        private val bits = ArrayList<Boolean>()
        fun u(n: Int, v: Int) { for (i in n - 1 downTo 0) bits += (v shr i) and 1 == 1 }
        fun ue(v: Int) {
            val x = v + 1
            val len = 32 - Integer.numberOfLeadingZeros(x)
            u(len - 1, 0)
            u(len, x)
        }
        fun bytes(): ByteArray {
            bits += true // rbsp_stop_one_bit
            while (bits.size % 8 != 0) bits += false
            val raw = ByteArray(bits.size / 8) { i -> (0 until 8).fold(0) { acc, b -> (acc shl 1) or (if (bits[i * 8 + b]) 1 else 0) }.toByte() }
            // Emulation prevention.
            val out = ArrayList<Byte>()
            var zeros = 0
            raw.forEach { b ->
                if (zeros >= 2 && (b.toInt() and 0xFF) <= 3) { out += 3; zeros = 0 }
                out += b
                zeros = if (b.toInt() == 0) zeros + 1 else 0
            }
            return out.toByteArray()
        }
    }

    private fun sps(refFrames: Int, widthMbs: Int = 120, heightMbs: Int = 68): ByteArray {
        val b = Bits()
        b.u(8, 66) // profile_idc baseline
        b.u(8, 0) // constraint flags
        b.u(8, 40) // level 4.0
        b.ue(0) // seq_parameter_set_id
        b.ue(4) // log2_max_frame_num_minus4
        b.ue(2) // pic_order_cnt_type
        b.ue(refFrames) // max_num_ref_frames
        b.u(1, 0) // gaps_in_frame_num_value_allowed_flag
        b.ue(widthMbs - 1)
        b.ue(heightMbs - 1)
        b.u(1, 1) // frame_mbs_only_flag
        b.u(1, 1) // direct_8x8_inference_flag
        b.u(1, 0) // frame_cropping_flag
        b.u(1, 0) // vui_parameters_present_flag
        return byteArrayOf(0x67) + b.bytes()
    }

    private fun pps(): ByteArray {
        val b = Bits()
        b.ue(0) // pic_parameter_set_id
        b.ue(0) // seq_parameter_set_id
        b.u(1, 0) // entropy_coding_mode_flag
        b.u(1, 0) // bottom_field_pic_order_in_frame_present_flag
        b.ue(0) // num_slice_groups_minus1
        return byteArrayOf(0x68) + b.bytes()
    }

    private val startCode = byteArrayOf(0, 0, 0, 1)
    private val idrSlice = byteArrayOf(0x65, 0x88.toByte(), 0x84.toByte(), 0x21, 0x40)

    private fun sample(vararg nals: ByteArray) = nals.fold(ByteArray(0)) { acc, n -> acc + startCode + n }

    private fun feed(out: FieldMergingTrackOutput, bytes: ByteArray, timeUs: Long) {
        // Through the DataReader path (ParsableByteArray reads need an Android runtime).
        var pos = 0
        val reader = DataReader { target, offset, length -> val n = minOf(length, bytes.size - pos); System.arraycopy(bytes, pos, target, offset, n); pos += n; n }
        out.sampleData(reader, bytes.size, false, TrackOutput.SAMPLE_DATA_PART_MAIN)
        out.sampleMetadata(timeUs, C.BUFFER_FLAG_KEY_FRAME, bytes.size, 0, null)
    }

    @Test
    fun changedSpsGivesTheDecoderANewFormatOnce() {
        val recorder = Recorder()
        val scan = StreamScan()
        val out = FieldMergingTrackOutput(recorder, scan)
        val first = sps(refFrames = 2)
        out.format(
            Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).setWidth(1920).setHeight(1088)
                .setInitializationData(listOf(byteArrayOf(0, 0, 1) + first, byteArrayOf(0, 0, 1) + pps())).build(),
        )
        // Same parameter sets repeated at every keyframe: nothing changes.
        feed(out, sample(first, pps(), idrSlice), 0)
        feed(out, sample(first, pps(), idrSlice), 40_000)
        assertEquals(1, recorder.formats.size)

        // The provider switches encoder: 4 reference frames now.
        val second = sps(refFrames = 4)
        feed(out, sample(second, pps(), idrSlice), 80_000)
        assertEquals(2, recorder.formats.size)
        val updated = recorder.formats.last()
        assertTrue(updated.initializationData[0].copyOfRange(4, updated.initializationData[0].size).contentEquals(second))
        assertEquals(1, scan.parameterChanges)

        // Repeats of the new setup do not reconfigure again.
        feed(out, sample(second, pps(), idrSlice), 120_000)
        assertEquals(2, recorder.formats.size)
        assertEquals(4, recorder.samples)
    }

    @Test
    fun resolutionChangeUpdatesSize() {
        val recorder = Recorder()
        val out = FieldMergingTrackOutput(recorder, StreamScan())
        out.format(
            Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).setWidth(1920).setHeight(1088)
                .setInitializationData(listOf(startCode + sps(2), startCode + pps())).build(),
        )
        feed(out, sample(sps(2, widthMbs = 80, heightMbs = 45), pps(), idrSlice), 0)
        assertEquals(2, recorder.formats.size)
        assertEquals(1280, recorder.formats.last().width)
        assertEquals(720, recorder.formats.last().height)
    }
}
