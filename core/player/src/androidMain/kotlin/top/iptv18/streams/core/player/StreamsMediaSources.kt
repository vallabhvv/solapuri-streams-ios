package top.iptv18.streams.core.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.HttpMediaDrmCallback
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.drm.MediaDrmCallback
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import okhttp3.OkHttpClient
import top.iptv18.streams.core.model.StreamDrm

/** Playlist details a media item carries to [StreamsMediaSourceFactory] (as its tag). */
internal data class StreamTag(val headers: Map<String, String>, val drm: StreamDrm?)

/**
 * Builds the media source for each stream: the stream's own HTTP headers (User-Agent, Referer, Cookie… from the
 * playlist), DASH (.mpd), HLS with the app's TS readers, and DRM licences given by the playlist (Widevine or
 * PlayReady licence servers, ClearKey servers or keys). Network reads go through the app's HTTP client and the
 * recording tap, as before.
 */
@OptIn(UnstableApi::class)
internal class StreamsMediaSourceFactory(
    private val context: Context,
    private val client: OkHttpClient,
    private val scan: StreamScan,
) : MediaSource.Factory {
    private val extractors = StreamsExtractorsFactory(scan)
    private var loadErrorPolicy: LoadErrorHandlingPolicy? = null

    override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory = this

    override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory {
        loadErrorPolicy = loadErrorHandlingPolicy
        return this
    }

    override fun getSupportedTypes(): IntArray = intArrayOf(C.CONTENT_TYPE_DASH, C.CONTENT_TYPE_HLS, C.CONTENT_TYPE_OTHER)

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        scan.reset()
        val tag = mediaItem.localConfiguration?.tag as? StreamTag
        val http = OkHttpDataSource.Factory(client).apply { tag?.headers?.takeIf { it.isNotEmpty() }?.let(::setDefaultRequestProperties) }
        // Saved videos (file/content addresses) through Android's local data sources.
        val data = DefaultDataSource.Factory(context, TappingDataSource.Factory(http))
        val drm = DrmSessionManagerProvider { item -> drmSessionManager(item, tag, http) }
        val local = checkNotNull(mediaItem.localConfiguration)
        val type = Util.inferContentTypeForUriAndMimeType(local.uri, local.mimeType)
        val factory: MediaSource.Factory = if (type == C.CONTENT_TYPE_HLS) {
            HlsMediaSource.Factory(data)
                .setExtractorFactory(StreamsHlsExtractorFactory(scan))
                .experimentalParseSubtitlesDuringExtraction(true)
        } else {
            DefaultMediaSourceFactory(data, extractors)
        }
        factory.setDrmSessionManagerProvider(drm)
        loadErrorPolicy?.let(factory::setLoadErrorHandlingPolicy)
        return factory.createMediaSource(mediaItem)
    }

    /** DRM for one stream, from its DrmConfiguration (StreamsPlayers.mediaItem) and the playlist's ClearKey keys. */
    private fun drmSessionManager(item: MediaItem, tag: StreamTag?, http: OkHttpDataSource.Factory): DrmSessionManager {
        val config = item.localConfiguration?.drmConfiguration ?: return DrmSessionManager.DRM_UNSUPPORTED
        val keys = tag?.drm?.clearKeyResponse
        val callback: MediaDrmCallback = if (config.licenseUri == null && keys != null) {
            LocalMediaDrmCallback(keys.toByteArray(Charsets.UTF_8))
        } else {
            HttpMediaDrmCallback(config.licenseUri?.toString(), config.forceDefaultLicenseUri, http).apply {
                config.licenseRequestHeaders.forEach { (k, v) -> setKeyRequestProperty(k, v) }
            }
        }
        return DefaultDrmSessionManager.Builder()
            .setUuidAndExoMediaDrmProvider(config.scheme, FrameworkMediaDrm.DEFAULT_PROVIDER)
            .setMultiSession(config.multiSession)
            .setPlayClearSamplesWithoutKeys(config.playClearContentWithoutKey)
            .build(callback)
    }
}
