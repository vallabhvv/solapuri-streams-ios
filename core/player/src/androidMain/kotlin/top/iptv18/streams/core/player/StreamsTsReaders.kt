package top.iptv18.streams.core.player

import android.net.Uri
import android.util.SparseArray
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.TimestampAdjuster
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.ElementaryStreamReader
import androidx.media3.extractor.ts.H264Reader
import androidx.media3.extractor.ts.PesReader
import androidx.media3.extractor.ts.SeiReader
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.extractor.ts.TsPayloadReader

/**
 * MPEG-TS reading tuned for IPTV: H.264 frames are split correctly whether or not the stream carries access unit
 * delimiters (AUDs).
 *
 * ExoPlayer splits H.264 into frames at AUDs. Many broadcast streams have them; some restreamed IPTV channels do
 * not, and without AUDs every frame runs into the next (heavy green/magenta corruption). The opposite setting
 * (splitting on slice headers, FLAG_DETECT_ACCESS_UNITS) breaks streams that do have AUDs (frames cut in two:
 * glitches and stutter). So the first video packet of each stream decides, before anything is decoded.
 *
 * Time jumps (a provider restarting its encoder) are smoothed over, see [TimelineMender].
 */
@OptIn(UnstableApi::class)
internal class StreamsExtractorsFactory(private val scan: StreamScan) : ExtractorsFactory {
    private val base = DefaultExtractorsFactory()
    private var subtitleParserFactory: SubtitleParser.Factory = DefaultSubtitleParserFactory()
    private var textTrackTranscoding = true

    override fun setSubtitleParserFactory(subtitleParserFactory: SubtitleParser.Factory): ExtractorsFactory {
        this.subtitleParserFactory = subtitleParserFactory
        base.setSubtitleParserFactory(subtitleParserFactory)
        return this
    }

    @Deprecated("Media3 experimental API, forwarded as is")
    override fun experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled: Boolean): ExtractorsFactory {
        textTrackTranscoding = textTrackTranscodingEnabled
        @Suppress("DEPRECATION")
        base.experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled)
        return this
    }

    override fun createExtractors(): Array<Extractor> = withOurTs(base.createExtractors())

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
        withOurTs(base.createExtractors(uri, responseHeaders))

    private fun withOurTs(extractors: Array<Extractor>): Array<Extractor> = Array(extractors.size) { i ->
        if (extractors[i] is TsExtractor) {
            MendingExtractor(
                TsExtractor(
                    TsExtractor.MODE_SINGLE_PMT,
                    if (textTrackTranscoding) 0 else TsExtractor.FLAG_EMIT_RAW_SUBTITLE_DATA,
                    subtitleParserFactory,
                    TimestampAdjuster(0),
                    StreamsTsPayloadReaderFactory(scan),
                    TsExtractor.DEFAULT_TIMESTAMP_SEARCH_BYTES,
                ),
                scan,
            )
        } else {
            extractors[i]
        }
    }
}

/**
 * What the stream readers learned about the stream playing in one player (shown in Stream options; the automatic
 * deinterlacing follows [interlaced]). Written on the loading thread, read on the main thread.
 */
class StreamScan {
    /** "Progressive", "Interlaced (fields)", "Interlaced (MBAFF)" or "Interlaced (MPEG-2)"; null until known. */
    @Volatile
    var scan: String? = null

    /** Field pairs joined into frames so far. */
    @Volatile
    var mergedFields: Long = 0

    /** Time jumps in the stream that were smoothed over (provider restarted its encoder). */
    @Volatile
    var timeJumps: Int = 0

    /** Times the stream changed its video setup (SPS/PPS) and the decoder was set up again. */
    @Volatile
    var parameterChanges: Int = 0

    val interlaced: Boolean get() = scan?.startsWith("Interlaced") == true

    /** A new stream starts. */
    fun reset() {
        scan = null
        mergedFields = 0
        timeJumps = 0
        parameterChanges = 0
    }
}

/**
 * Interlaced broadcast H.264 is often field-coded (PAFF): each frame is sent as two separate field pictures. The TS
 * reader outputs every field as its own sample, and hardware decoders such as Qualcomm's then mis-decode
 * (green/magenta blocks, halves of different pictures). This output joins the two fields of a frame into one sample
 * — how interlaced H.264 is stored in files and what decoders expect — and passes everything else through.
 *
 * Fields are paired the way the H.264 standard (and FFmpeg) does: the second field of a frame has the opposite
 * parity, the same frame_num and the same reference status as the first, and is never an IDR picture. Pairing by
 * parity alone lost step for good after a single missing field (one lost packet): every later sample then held
 * fields of two different frames and the picture turned green until the channel was changed.
 */
@OptIn(UnstableApi::class)
internal class FieldMergingTrackOutput(private val real: TrackOutput, private val scan: StreamScan) : TrackOutput {
    /** Bytes the reader wrote that have not been emitted yet (the sample in progress and the next one's start). */
    private var pending = ByteArray(1 shl 20)
    private var pendingLength = 0
    private var sps: androidx.media3.container.NalUnitUtil.SpsData? = null

    /** The first field of a frame, waiting for its second field. */
    private var held: ByteArray? = null
    private var heldTimeUs = 0L
    private var heldFlags = 0
    private var heldField: FieldInfo? = null

    private var samples = 0L
    private var fieldSamples = 0L
    private var idrFields = 0L
    private var unpairedLogged = 0

    /** A field picture's identity, from its first slice header. */
    data class FieldInfo(val bottom: Boolean, val frameNum: Int, val reference: Boolean, val idr: Boolean)

    // ---- Parameter sets (SPS/PPS) that change in the middle of a stream ----

    /** The format last given to the player (its initializationData holds the SPS and PPS the decoder was set up with). */
    private var currentFormat: Format? = null
    private val knownSps = HashMap<Int, androidx.media3.container.NalUnitUtil.SpsData>()
    private val knownPps = HashMap<Int, ByteArray>()
    private var latestSps: ByteArray? = null
    private var latestPps: ByteArray? = null

    override fun format(format: Format) {
        currentFormat = format
        format.initializationData.forEach { csd ->
            val nal = stripStartCode(csd)
            if (nal.isEmpty()) return@forEach
            when (nal[0].toInt() and 0x1F) {
                7 -> runCatching { androidx.media3.container.NalUnitUtil.parseSpsNalUnit(nal, 0, nal.size) }.getOrNull()?.let { knownSps[it.seqParameterSetId] = it; latestSps = nal }
                8 -> runCatching { androidx.media3.container.NalUnitUtil.parsePpsNalUnit(nal, 0, nal.size) }.getOrNull()?.let { knownPps[it.picParameterSetId] = nal; latestPps = nal }
            }
        }
        real.format(format)
    }

    /**
     * ExoPlayer's TS reader gives the decoder the stream's first SPS/PPS only. When a provider switches or restarts its
     * encoder, the stream carries new ones in the video data, and some hardware decoders (MediaTek on Fire TV) do not
     * take them from there: every picture after the switch decodes wrongly (green/coloured blocks) until the channel
     * is changed. A changed SPS/PPS is passed to the player as a new format, so the decoder is set up again with it.
     */
    private fun checkParameterSets(sample: ByteArray) {
        val format = currentFormat ?: return
        var changed = false
        var i = 0
        val n = sample.size
        while (i + 3 < n) {
            if (sample[i].toInt() != 0 || sample[i + 1].toInt() != 0 || sample[i + 2].toInt() != 1) {
                i++
                continue
            }
            val nalStart = i + 3
            var next = nalStart
            while (next + 2 < n && !(sample[next].toInt() == 0 && sample[next + 1].toInt() == 0 && sample[next + 2].toInt() == 1)) next++
            val nalEnd = if (next + 2 < n) next else n
            when (sample[nalStart].toInt() and 0x1F) {
                7 -> {
                    val nal = trimZeros(sample, nalStart, nalEnd)
                    runCatching { androidx.media3.container.NalUnitUtil.parseSpsNalUnit(nal, 0, nal.size) }.getOrNull()?.let { s ->
                        val old = knownSps[s.seqParameterSetId]
                        if (old != null && !sameDecoding(old, s)) changed = true
                        knownSps[s.seqParameterSetId] = s
                        latestSps = nal
                    }
                }
                8 -> {
                    val nal = trimZeros(sample, nalStart, nalEnd)
                    runCatching { androidx.media3.container.NalUnitUtil.parsePpsNalUnit(nal, 0, nal.size) }.getOrNull()?.let { p ->
                        val old = knownPps[p.picParameterSetId]
                        if (old != null && !old.contentEquals(nal)) changed = true
                        knownPps[p.picParameterSetId] = nal
                        latestPps = nal
                    }
                }
                1, 5 -> break // parameter sets come before the first slice
            }
            i = nalEnd
        }
        if (!changed) return
        val sps = latestSps ?: return
        val pps = latestPps ?: return
        val parsed = runCatching { androidx.media3.container.NalUnitUtil.parseSpsNalUnit(sps, 0, sps.size) }.getOrNull() ?: return
        val updated = format.buildUpon()
            .setInitializationData(listOf(START_CODE + sps, START_CODE + pps))
            .setWidth(parsed.width)
            .setHeight(parsed.height)
            .setPixelWidthHeightRatio(parsed.pixelWidthHeightRatio)
            .setCodecs(androidx.media3.common.util.CodecSpecificDataUtil.buildAvcCodecString(parsed.profileIdc, parsed.constraintsFlagsAndReservedZero2Bits, parsed.levelIdc))
            .build()
        ScanLog.i("parameter sets changed mid-stream: ${parsed.width}x${parsed.height} level=${parsed.levelIdc} refFrames=${parsed.maxNumRefFrames}")
        // Pictures of the old setup go out first, then the new format, then the pictures that need it.
        flushHeld()
        currentFormat = updated
        real.format(updated)
        scan.parameterChanges++
    }

    /** What the decoder must be set up for differs (VUI-only differences such as timing info do not count). */
    private fun sameDecoding(a: androidx.media3.container.NalUnitUtil.SpsData, b: androidx.media3.container.NalUnitUtil.SpsData) =
        a.width == b.width && a.height == b.height && a.profileIdc == b.profileIdc && a.levelIdc == b.levelIdc &&
            a.frameMbsOnlyFlag == b.frameMbsOnlyFlag && a.picOrderCountType == b.picOrderCountType &&
            a.picOrderCntLsbLength == b.picOrderCntLsbLength && a.frameNumLength == b.frameNumLength &&
            a.maxNumRefFrames == b.maxNumRefFrames && a.separateColorPlaneFlag == b.separateColorPlaneFlag &&
            a.bitDepthLumaMinus8 == b.bitDepthLumaMinus8 && a.bitDepthChromaMinus8 == b.bitDepthChromaMinus8 &&
            a.deltaPicOrderAlwaysZeroFlag == b.deltaPicOrderAlwaysZeroFlag

    private fun trimZeros(data: ByteArray, from: Int, to: Int): ByteArray {
        var end = to
        while (end > from + 1 && data[end - 1].toInt() == 0) end--
        return data.copyOfRange(from, end)
    }

    private fun stripStartCode(csd: ByteArray): ByteArray {
        var i = 0
        while (i < csd.size && csd[i].toInt() == 0) i++
        if (i < csd.size && csd[i].toInt() == 1 && i >= 2) i++ else i = 0
        return trimZeros(csd, i, csd.size)
    }

    override fun durationUs(durationUs: Long) = real.durationUs(durationUs)

    override fun sampleData(input: androidx.media3.common.DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
        ensureCapacity(length)
        val read = input.read(pending, pendingLength, length)
        if (read == C.RESULT_END_OF_INPUT) {
            if (allowEndOfInput) return read
            throw java.io.EOFException()
        }
        pendingLength += read
        return read
    }

    override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
        ensureCapacity(length)
        data.readBytes(pending, pendingLength, length)
        pendingLength += length
    }

    override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
        val start = pendingLength - offset - size
        if (start < 0 || cryptoData != null) {
            // Not the layout this class expects (never for clear TS): pass through untouched.
            flushHeld()
            real.sampleData(ParsableByteArray(pending.copyOf(pendingLength)), pendingLength)
            real.sampleMetadata(timeUs, flags, size, offset, cryptoData)
            pendingLength = 0
            return
        }
        val sample = pending.copyOfRange(start, start + size)
        // Keep the bytes after the sample (the next sample's beginning).
        System.arraycopy(pending, pendingLength - offset, pending, 0, offset)
        pendingLength = offset

        checkParameterSets(sample)
        val field = fieldOf(sample)
        val first = held
        val firstField = heldField
        if (ScanLog.enabled) {
            samples++
            if (field != null) fieldSamples++
            if (field?.idr == true) idrFields++
            if (field != null && first != null && firstField != null && !isSecondField(firstField, field) && unpairedLogged < 40) {
                unpairedLogged++
                ScanLog.i("unpaired: held=$firstField next=$field t=${timeUs / 1000}ms size=$size flags=$flags")
            }
            if (field == null && first != null && unpairedLogged < 40) {
                unpairedLogged++
                ScanLog.i("field followed by frame picture: held=$firstField size=$size")
            }
            if (samples % 500 == 0L) ScanLog.i("stats samples=$samples fieldSamples=$fieldSamples merged=${scan.mergedFields} idrFields=$idrFields scan=${scan.scan}")
        }
        when {
            field == null -> {
                flushHeld()
                emit(sample, timeUs, flags)
            }
            first != null && firstField != null && isSecondField(firstField, field) -> {
                // Second field of the frame: one sample with both fields, at the first field's time.
                emit(first + sample, heldTimeUs, heldFlags or flags)
                held = null
                heldField = null
                scan.mergedFields++
            }
            else -> {
                // A first field (an unpaired field before it is passed on alone, as the decoder expects it).
                flushHeld()
                held = sample
                heldTimeUs = timeUs
                heldFlags = flags
                heldField = field
            }
        }
    }

    /** Drops partial data and any waiting field (after a seek the next data is unrelated). */
    fun reset() {
        pendingLength = 0
        held = null
        heldField = null
    }

    private fun flushHeld() {
        held?.let { emit(it, heldTimeUs, heldFlags) }
        held = null
        heldField = null
    }

    private fun emit(bytes: ByteArray, timeUs: Long, flags: Int) {
        real.sampleData(ParsableByteArray(bytes), bytes.size)
        real.sampleMetadata(timeUs, flags, bytes.size, 0, null)
    }

    private fun ensureCapacity(extra: Int) {
        if (pendingLength + extra > pending.size) pending = pending.copyOf(maxOf(pending.size * 2, pendingLength + extra))
    }

    /**
     * For a sample whose first slice is a field picture: its parity, frame_num and reference status.
     * Null for frame pictures (progressive or MBAFF) or when the SPS has not been seen yet.
     */
    private fun fieldOf(sample: ByteArray): FieldInfo? {
        var i = 0
        val n = sample.size
        while (i + 3 < n) {
            // Start code 00 00 01.
            if (sample[i].toInt() != 0 || sample[i + 1].toInt() != 0 || sample[i + 2].toInt() != 1) {
                i++
                continue
            }
            val nalStart = i + 3
            var next = nalStart
            while (next + 2 < n && !(sample[next].toInt() == 0 && sample[next + 1].toInt() == 0 && sample[next + 2].toInt() == 1)) next++
            val nalEnd = if (next + 2 < n) next else n
            val header = sample[nalStart].toInt()
            when (header and 0x1F) {
                7 -> runCatching { androidx.media3.container.NalUnitUtil.parseSpsNalUnit(sample, nalStart, nalEnd) }.getOrNull()?.let {
                    val old = sps
                    if (old == null || old.width != it.width || old.height != it.height || old.frameMbsOnlyFlag != it.frameMbsOnlyFlag ||
                        old.picOrderCountType != it.picOrderCountType || old.frameNumLength != it.frameNumLength || old.profileIdc != it.profileIdc
                    ) {
                        ScanLog.i("sps ${it.width}x${it.height} profile=${it.profileIdc} level=${it.levelIdc} frameMbsOnly=${it.frameMbsOnlyFlag} pocType=${it.picOrderCountType} frameNumBits=${it.frameNumLength} refFrames=${it.maxNumRefFrames}" + (if (old != null) " (CHANGED)" else ""))
                    }
                    sps = it
                    if (it.frameMbsOnlyFlag) scan.scan = "Progressive"
                    else if (scan.scan != "Interlaced (fields)") scan.scan = "Interlaced (MBAFF)"
                }
                1, 5 -> return sliceField(sample, nalStart + 1, nalEnd, reference = (header shr 5) and 3 != 0, idr = header and 0x1F == 5)
            }
            i = nalEnd
        }
        return null
    }

    private fun sliceField(data: ByteArray, from: Int, to: Int, reference: Boolean, idr: Boolean): FieldInfo? {
        val s = sps ?: return null
        if (s.frameMbsOnlyFlag) return null
        return runCatching {
            val bits = androidx.media3.container.ParsableNalUnitBitArray(data, from, to)
            bits.readUnsignedExpGolombCodedInt() // first_mb_in_slice
            bits.readUnsignedExpGolombCodedInt() // slice_type
            bits.readUnsignedExpGolombCodedInt() // pic_parameter_set_id
            if (s.separateColorPlaneFlag) bits.skipBits(2)
            val frameNum = bits.readBits(s.frameNumLength)
            if (!bits.readBit()) return@runCatching null // field_pic_flag: frame picture
            scan.scan = "Interlaced (fields)"
            FieldInfo(bottom = bits.readBit(), frameNum = frameNum, reference = reference, idr = idr)
        }.getOrNull()
    }

    companion object {
        private val START_CODE = byteArrayOf(0, 0, 0, 1)

        /** True when [next] completes the frame [first] started (H.264 7.4.1.2.4 / 8.2.1, as FFmpeg decides it). */
        fun isSecondField(first: FieldInfo, next: FieldInfo): Boolean =
            first.bottom != next.bottom && first.frameNum == next.frameNum && first.reference == next.reference && !next.idr
    }
}

/**
 * MPEG-2 video (H.262, most SD broadcast channels): finds out whether the pictures are interlaced, from the sequence
 * extension (progressive_sequence) and the picture coding extensions (progressive_frame). Data passes unchanged.
 */
@OptIn(UnstableApi::class)
private class Mpeg2ScanTrackOutput(private val real: TrackOutput, private val scan: StreamScan) : TrackOutput {
    private var buffer = ByteArray(64 * 1024)
    /** Last bytes of the previous chunk, so start codes split across chunks are found. */
    private val tail = ByteArray(8)
    private var tailLength = 0
    private var progressiveSequence = true
    /** Pictures seen recently, and how many of them were interlaced (progressive_frame = 0). */
    private var pictures = 0
    private var interlacedPictures = 0

    override fun format(format: Format) = real.format(format)

    override fun durationUs(durationUs: Long) = real.durationUs(durationUs)

    override fun sampleData(input: androidx.media3.common.DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
        if (buffer.size < length) buffer = ByteArray(length)
        val read = input.read(buffer, 0, length)
        if (read == C.RESULT_END_OF_INPUT) {
            if (allowEndOfInput) return read
            throw java.io.EOFException()
        }
        inspect(buffer, 0, read)
        real.sampleData(ParsableByteArray(buffer, read), read, sampleDataPart)
        return read
    }

    override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
        inspect(data.data, data.position, length)
        real.sampleData(data, length, sampleDataPart)
    }

    override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) =
        real.sampleMetadata(timeUs, flags, size, offset, cryptoData)

    private fun inspect(data: ByteArray, offset: Int, length: Int) {
        // Joined view: the previous chunk's tail, then this chunk.
        val view = ByteArray(tailLength + length)
        System.arraycopy(tail, 0, view, 0, tailLength)
        System.arraycopy(data, offset, view, tailLength, length)
        var i = 0
        while (i + 8 < view.size) {
            if (view[i].toInt() == 0 && view[i + 1].toInt() == 0 && view[i + 2].toInt() == 1 && view[i + 3] == 0xB5.toByte()) {
                val b1 = view[i + 4].toInt() and 0xFF
                when (b1 shr 4) {
                    1 -> progressiveSequence = (view[i + 5].toInt() shr 3) and 1 == 1 // sequence extension
                    8 -> { // picture coding extension
                        val progressiveFrame = (view[i + 8].toInt() shr 7) and 1 == 1
                        if (pictures >= 50) {
                            pictures /= 2
                            interlacedPictures /= 2
                        }
                        pictures++
                        if (!progressiveFrame) interlacedPictures++
                        scan.scan = if (!progressiveSequence && interlacedPictures * 4 > pictures) "Interlaced (MPEG-2)" else "Progressive"
                    }
                }
                i += 4
            } else {
                i++
            }
        }
        tailLength = minOf(tail.size, view.size)
        System.arraycopy(view, view.size - tailLength, tail, 0, tailLength)
    }
}

/**
 * Keeps the timeline continuous when a live stream's timestamps jump (the provider restarted or switched its encoder).
 * ExoPlayer plays a TS file as one timeline: a jump back made it drop every frame as "late" (frozen picture), a jump
 * ahead made it wait (stall). Each audio/video track is shifted by the jump; tracks that see the same jump get the
 * same shift, so sound and picture stay in sync. Normal gaps and B-frame reordering are far below the limits.
 */
@OptIn(UnstableApi::class)
private class TimelineMender(private val scan: StreamScan) {
    private class Jump(val rawDeltaUs: Long, val shiftUs: Long, val tracks: MutableSet<Int>)

    private inner class Track(val id: Int) {
        var lastRawUs = C.TIME_UNSET
        var offsetUs = 0L
        var stepUs = 40_000L

        fun adjust(rawUs: Long): Long {
            val last = lastRawUs
            lastRawUs = rawUs
            if (last == C.TIME_UNSET) return rawUs + offsetUs
            val delta = rawUs - last
            if (delta in 1 until 1_000_000) stepUs = delta
            if (delta < -BACK_LIMIT_US || delta > AHEAD_LIMIT_US) {
                val match = jumps.firstOrNull { id !in it.tracks && kotlin.math.abs(it.rawDeltaUs - delta) < SAME_JUMP_US }
                if (match != null) {
                    match.tracks += id
                    offsetUs += match.shiftUs
                } else {
                    val shift = -delta + stepUs
                    jumps += Jump(delta, shift, mutableSetOf(id))
                    if (jumps.size > 8) jumps.removeAt(0)
                    offsetUs += shift
                    scan.timeJumps++
                }
            }
            return rawUs + offsetUs
        }
    }

    private val jumps = ArrayList<Jump>()
    private val tracks = HashMap<Int, Track>()

    fun reset() {
        jumps.clear()
        tracks.clear()
    }

    fun wrap(output: ExtractorOutput): ExtractorOutput = object : ExtractorOutput {
        override fun track(id: Int, type: Int): TrackOutput {
            val real = output.track(id, type)
            if (type != C.TRACK_TYPE_AUDIO && type != C.TRACK_TYPE_VIDEO) return real
            return object : TrackOutput by real {
                override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
                    val track = tracks.getOrPut(id) { Track(id) }
                    real.sampleMetadata(track.adjust(timeUs), flags, size, offset, cryptoData)
                }
            }
        }

        override fun endTracks() = output.endTracks()
        override fun seekMap(seekMap: SeekMap) = output.seekMap(seekMap)
    }

    private companion object {
        const val BACK_LIMIT_US = 1_500_000L
        const val AHEAD_LIMIT_US = 5_000_000L
        const val SAME_JUMP_US = 2_000_000L
    }
}

/** The TS extractor with [TimelineMender] between it and the player (reset on every seek). */
@OptIn(UnstableApi::class)
private class MendingExtractor(private val ts: TsExtractor, scan: StreamScan) : Extractor {
    private val mender = TimelineMender(scan)

    override fun sniff(input: ExtractorInput): Boolean = ts.sniff(input)
    override fun init(output: ExtractorOutput) = ts.init(mender.wrap(output))
    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int = ts.read(input, seekPosition)
    override fun seek(position: Long, timeUs: Long) {
        mender.reset()
        ts.seek(position, timeUs)
    }
    override fun release() = ts.release()
    override fun getUnderlyingImplementation(): Extractor = ts
}

/**
 * Stream diagnostics for debug builds only (set by StreamsPlayers.create), logcat tag "StreamsScan": frame splitting
 * mode, SPS details and mid-stream changes, unpaired interlaced fields. For investigating picture problems.
 */
internal object ScanLog {
    @Volatile
    var enabled = false
    fun i(msg: String) { if (enabled) android.util.Log.i("StreamsScan", msg) }
}

/** Diagnostic switch: 0 = choose per stream (normal), 1 = always AUD splitting, 2 = always slice splitting. */
internal var FORCE_MODE = 0

/**
 * ExoPlayer's default readers, except H.264, which gets [AdaptiveH264Reader], and MPEG-2 video, whose output is
 * watched for interlacing. [flags] and [closedCaptions] as for DefaultTsPayloadReaderFactory (HLS uses its own).
 */
@OptIn(UnstableApi::class)
internal class StreamsTsPayloadReaderFactory(
    private val scan: StreamScan,
    private val flags: Int = 0,
    private val closedCaptions: List<Format> = emptyList(),
) : TsPayloadReader.Factory {
    private val default = DefaultTsPayloadReaderFactory(flags, closedCaptions)

    override fun createInitialPayloadReaders(): SparseArray<TsPayloadReader> = default.createInitialPayloadReaders()

    override fun createPayloadReader(streamType: Int, esInfo: TsPayloadReader.EsInfo): TsPayloadReader? = when (streamType) {
        TsExtractor.TS_STREAM_TYPE_H264 ->
            if (flags and DefaultTsPayloadReaderFactory.FLAG_IGNORE_H264_STREAM != 0) null
            else PesReader(AdaptiveH264Reader(scan, closedCaptions, allowNonIdrKeyframes = flags and DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES != 0))
        TsExtractor.TS_STREAM_TYPE_H262, TsExtractor.TS_STREAM_TYPE_DC2_H262 ->
            default.createPayloadReader(streamType, esInfo)?.let { ScanWatchingReader(it, scan) }
        else -> default.createPayloadReader(streamType, esInfo)
    }
}

/** Gives an MPEG-2 video reader an output that detects interlacing ([Mpeg2ScanTrackOutput]). */
@OptIn(UnstableApi::class)
private class ScanWatchingReader(private val reader: TsPayloadReader, private val scan: StreamScan) : TsPayloadReader by reader {
    override fun init(timestampAdjuster: TimestampAdjuster, extractorOutput: ExtractorOutput, idGenerator: TsPayloadReader.TrackIdGenerator) {
        reader.init(timestampAdjuster, object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput =
                extractorOutput.track(id, type).let { if (type == C.TRACK_TYPE_VIDEO) Mpeg2ScanTrackOutput(it, scan) else it }
            override fun endTracks() = extractorOutput.endTracks()
            override fun seekMap(seekMap: SeekMap) = extractorOutput.seekMap(seekMap)
        }, idGenerator)
    }
}

/**
 * Chooses AUD-based or slice-based frame splitting from the first video packet. Both readers write to the same
 * video track, registered once, so the rest of the extractor sees one ordinary H.264 track.
 */
@OptIn(UnstableApi::class)
private class AdaptiveH264Reader(
    private val scan: StreamScan,
    private val closedCaptions: List<Format>,
    private val allowNonIdrKeyframes: Boolean,
) : ElementaryStreamReader {
    private val byAud = newReader(detectAccessUnits = false)
    private var bySlices: H264Reader? = null
    private var active: ElementaryStreamReader? = null

    private var output: ExtractorOutput? = null
    private var programNumber: String? = null
    private var trackId = 0
    private val tracks = HashMap<Int, TrackOutput>()
    private val mergers = ArrayList<FieldMergingTrackOutput>()

    private var pendingPacket: Pair<Long, Int>? = null

    private fun newReader(detectAccessUnits: Boolean) =
        H264Reader(SeiReader(closedCaptions, MimeTypes.VIDEO_MP2T), allowNonIdrKeyframes, detectAccessUnits, MimeTypes.VIDEO_MP2T)

    override fun seek() {
        byAud.seek()
        bySlices?.seek()
        mergers.forEach { it.reset() }
    }

    override fun createTracks(extractorOutput: ExtractorOutput, idGenerator: TsPayloadReader.TrackIdGenerator) {
        output = extractorOutput
        // Register the track through the AUD reader, remembering it for the other reader.
        byAud.createTracks(Capturing(extractorOutput), idGenerator)
        trackId = idGenerator.trackId
        programNumber = idGenerator.formatId.substringBefore('/', "").ifEmpty { null }
    }

    override fun packetStarted(pesTimeUs: Long, flags: Int) {
        val reader = active
        if (reader == null) pendingPacket = pesTimeUs to flags else reader.packetStarted(pesTimeUs, flags)
    }

    override fun consume(data: ParsableByteArray) {
        val reader = active ?: choose(data)
        reader.consume(data)
    }

    override fun packetFinished() {
        active?.packetFinished()
    }

    override fun endOfInputReached() {
        active?.endOfInputReached()
    }

    private fun choose(data: ParsableByteArray): ElementaryStreamReader {
        val reader = if (FORCE_MODE == 1 || (FORCE_MODE == 0 && hasAud(data))) byAud else slices()
        ScanLog.i("h264 split mode=" + (if (reader === byAud) "AUD" else "slices"))
        pendingPacket?.let { (time, flags) -> reader.packetStarted(time, flags) }
        pendingPacket = null
        active = reader
        return reader
    }

    private fun slices(): H264Reader = bySlices ?: newReader(detectAccessUnits = true).also { reader ->
        val ids = programNumber?.let { TsPayloadReader.TrackIdGenerator(it.toInt(), trackId, 1) } ?: TsPayloadReader.TrackIdGenerator(trackId, 1)
        reader.createTracks(Reusing(checkNotNull(output)), ids)
        bySlices = reader
    }

    /** True if the packet's data contains an AUD NAL unit (start code followed by NAL type 9). */
    private fun hasAud(data: ParsableByteArray): Boolean {
        val bytes = data.data
        val end = minOf(data.limit(), data.position + 4096)
        var i = data.position
        while (i + 3 < end) {
            if (bytes[i].toInt() == 0 && bytes[i + 1].toInt() == 0 && bytes[i + 2].toInt() == 1) {
                if ((bytes[i + 3].toInt() and 0x1F) == 9) return true
                i += 3
            } else {
                i++
            }
        }
        return false
    }

    /** Passes everything through and remembers the tracks the AUD reader registers (video gets field merging). */
    private inner class Capturing(private val real: ExtractorOutput) : ExtractorOutput {
        override fun track(id: Int, type: Int): TrackOutput =
            real.track(id, type).let { if (type == C.TRACK_TYPE_VIDEO) FieldMergingTrackOutput(it, scan).also(mergers::add) else it }
                .also { tracks[id] = it }
        override fun endTracks() = real.endTracks()
        override fun seekMap(seekMap: SeekMap) = real.seekMap(seekMap)
    }

    /** Hands the slice reader the tracks the AUD reader already registered (no new tracks after the PMT). */
    private inner class Reusing(private val real: ExtractorOutput) : ExtractorOutput {
        override fun track(id: Int, type: Int): TrackOutput = tracks[id] ?: real.track(id, type)
        override fun endTracks() = Unit
        override fun seekMap(seekMap: SeekMap) = Unit
    }
}
