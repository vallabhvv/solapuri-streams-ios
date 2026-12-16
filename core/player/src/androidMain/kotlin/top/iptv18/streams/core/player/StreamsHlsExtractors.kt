package top.iptv18.streams.core.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.TimestampAdjuster
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsMediaChunkExtractor
import androidx.media3.exoplayer.hls.StreamsHlsAccess
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.TsExtractor

/**
 * HLS channels whose segments are MPEG-TS get the same TS readers as plain TS streams (H.264 frame splitting, joined
 * interlaced fields, interlace detection). Everything else is Media3's default; the TS settings below are the same as
 * Media3's own for HLS.
 */
@OptIn(UnstableApi::class)
internal class StreamsHlsExtractorFactory(private val scan: StreamScan) : HlsExtractorFactory {
    private val base = DefaultHlsExtractorFactory()
    private var subtitleParserFactory: SubtitleParser.Factory = DefaultSubtitleParserFactory()
    private var parseSubtitles = true

    override fun setSubtitleParserFactory(subtitleParserFactory: SubtitleParser.Factory): HlsExtractorFactory {
        this.subtitleParserFactory = subtitleParserFactory
        base.setSubtitleParserFactory(subtitleParserFactory)
        return this
    }

    override fun experimentalParseSubtitlesDuringExtraction(parseSubtitlesDuringExtraction: Boolean): HlsExtractorFactory {
        parseSubtitles = parseSubtitlesDuringExtraction
        base.experimentalParseSubtitlesDuringExtraction(parseSubtitlesDuringExtraction)
        return this
    }

    override fun experimentalSetCodecsToParseWithinGopSampleDependencies(codecsToParseWithinGopSampleDependencies: Int): HlsExtractorFactory {
        base.experimentalSetCodecsToParseWithinGopSampleDependencies(codecsToParseWithinGopSampleDependencies)
        return this
    }

    override fun getOutputTextFormat(sourceFormat: Format): Format = base.getOutputTextFormat(sourceFormat)

    override fun createExtractor(
        uri: Uri,
        format: Format,
        muxedCaptionFormats: List<Format>?,
        timestampAdjuster: TimestampAdjuster,
        responseHeaders: Map<String, List<String>>,
        sniffingExtractorInput: ExtractorInput,
        playerId: PlayerId,
    ): HlsMediaChunkExtractor {
        val chunk = base.createExtractor(uri, format, muxedCaptionFormats, timestampAdjuster, responseHeaders, sniffingExtractorInput, playerId)
        if (StreamsHlsAccess.underlying(chunk) !is TsExtractor) return chunk
        // Media3's HLS TS settings: splice info ignored, CEA-608 captions, streams not listed in CODECS ignored.
        var flags = DefaultTsPayloadReaderFactory.FLAG_IGNORE_SPLICE_INFO_STREAM
        val captions = if (muxedCaptionFormats != null) {
            flags = flags or DefaultTsPayloadReaderFactory.FLAG_OVERRIDE_CAPTION_DESCRIPTORS
            muxedCaptionFormats
        } else {
            listOf(Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_CEA608).build())
        }
        val codecs = format.codecs
        if (!codecs.isNullOrEmpty()) {
            if (!MimeTypes.containsCodecsCorrespondingToMimeType(codecs, MimeTypes.AUDIO_AAC)) flags = flags or DefaultTsPayloadReaderFactory.FLAG_IGNORE_AAC_STREAM
            if (!MimeTypes.containsCodecsCorrespondingToMimeType(codecs, MimeTypes.VIDEO_H264)) flags = flags or DefaultTsPayloadReaderFactory.FLAG_IGNORE_H264_STREAM
        }
        val ts = TsExtractor(
            TsExtractor.MODE_HLS,
            if (parseSubtitles) 0 else TsExtractor.FLAG_EMIT_RAW_SUBTITLE_DATA,
            if (parseSubtitles) subtitleParserFactory else SubtitleParser.Factory.UNSUPPORTED,
            timestampAdjuster,
            StreamsTsPayloadReaderFactory(scan, flags, captions),
            HLS_TIMESTAMP_SEARCH_BYTES,
        )
        return StreamsHlsAccess.bundle(ts, format, timestampAdjuster, subtitleParserFactory, parseSubtitles)
    }

    private companion object {
        /** As Media3's HLS (600 TS packets). */
        const val HLS_TIMESTAMP_SEARCH_BYTES = 600 * TsExtractor.TS_PACKET_SIZE
    }
}
