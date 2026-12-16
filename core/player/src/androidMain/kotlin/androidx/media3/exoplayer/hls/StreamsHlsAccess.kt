package androidx.media3.exoplayer.hls

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.TimestampAdjuster
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.text.SubtitleParser

/**
 * Solapuri Streams: lets the app's HLS extractor factory see and replace the TS extractor that Media3 chose for a
 * segment (package-level members of BundledHlsMediaChunkExtractor; compiled references, so safe with R8).
 */
@OptIn(UnstableApi::class)
internal object StreamsHlsAccess {
    fun underlying(chunk: HlsMediaChunkExtractor): Extractor? = (chunk as? BundledHlsMediaChunkExtractor)?.extractor

    fun bundle(
        extractor: Extractor,
        format: Format,
        timestampAdjuster: TimestampAdjuster,
        subtitleParserFactory: SubtitleParser.Factory,
        parseSubtitlesDuringExtraction: Boolean,
    ): HlsMediaChunkExtractor = BundledHlsMediaChunkExtractor(extractor, format, timestampAdjuster, subtitleParserFactory, parseSubtitlesDuringExtraction)
}
