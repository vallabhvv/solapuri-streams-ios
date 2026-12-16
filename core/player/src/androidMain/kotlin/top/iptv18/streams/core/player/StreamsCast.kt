package top.iptv18.streams.core.player

import android.content.Context
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.View
import androidx.annotation.OptIn
import androidx.media3.cast.Cast
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.cast.MediaRouteButtonFactory
import androidx.media3.cast.RemoteCastPlayer
import androidx.mediarouter.app.MediaRouteButton
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.MediaQueueItem

/**
 * Chromecast support. Enabled only by apps that call [initialize] (the phone app); the TV app is itself a
 * cast target and never initialises it. Without Google Play services, initialisation fails quietly and the
 * player works as before, just without a cast button.
 */
@OptIn(UnstableApi::class)
object StreamsCast {
    @Volatile
    var enabled: Boolean = false
        private set

    fun initialize(context: Context) {
        enabled = runCatching {
            Cast.getSingletonInstance(context.applicationContext).initialize()
            true
        }.getOrElse {
            Log.i("StreamsCast", "Cast unavailable: ${it.message}")
            false
        }
    }

    /**
     * Wraps [local] so playback moves to a Cast device when the user connects one, and back when they disconnect.
     * Returns [local] unchanged when Cast is not enabled.
     */
    fun wrap(context: Context, local: Player): Player {
        if (!enabled) return local
        return runCatching {
            val remote = RemoteCastPlayer.Builder(context).setMediaItemConverter(CastFriendlyConverter()).build()
            CastPlayer.Builder(context).setLocalPlayer(local).setRemotePlayer(remote).build()
        }.getOrElse {
            Log.i("StreamsCast", "Cast player not available: ${it.message}")
            local
        }
    }

    /**
     * The standard Cast button (hidden by the system while no Cast device is on the network), or null when Cast is
     * not enabled. The button needs an AppCompat theme, so it gets a themed context of its own.
     */
    fun castButton(context: Context): View? {
        if (!enabled) return null
        return runCatching {
            val themed = ContextThemeWrapper(context, androidx.appcompat.R.style.Theme_AppCompat_NoActionBar)
            MediaRouteButton(themed).also { MediaRouteButtonFactory.setUpMediaRouteButton(context, it) }
        }.getOrNull()
    }

    /** Converts items for the default Cast receiver, which plays HLS and MP4 but not raw MPEG-TS. */
    private class CastFriendlyConverter : MediaItemConverter {
        private val default = DefaultMediaItemConverter()

        override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
            val local = mediaItem.localConfiguration ?: return default.toMediaQueueItem(mediaItem)
            val target = castTarget(local.uri.toString(), local.mimeType)
            val converted = mediaItem.buildUpon().setUri(target.url).setMimeType(target.mimeType).build()
            return default.toMediaQueueItem(converted)
        }

        override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem = default.toMediaItem(mediaQueueItem)
    }
}

/** A stream address and type the default Cast receiver can play. */
data class CastTarget(val url: String, val mimeType: String)

/**
 * Xtream live channels in MPEG-TS (`/live/u/p/123.ts`) are switched to the provider's HLS output
 * (`/live/u/p/123.m3u8`), because Cast receivers do not play raw MPEG-TS. Every item gets a MIME type,
 * which the Cast converter requires; unknown types are sent as generic video.
 */
fun castTarget(url: String, mimeType: String?): CastTarget {
    val path = url.substringBefore('?').substringBefore('#')
    val query = url.removePrefix(path)
    if (Regex("/live/[^/]+/[^/]+/[^/]+\\.ts$", RegexOption.IGNORE_CASE).containsMatchIn(path)) {
        return CastTarget(path.dropLast(3) + ".m3u8" + query, MimeTypes.APPLICATION_M3U8)
    }
    if (mimeType != null) return CastTarget(url, mimeType)
    val type = when (path.substringAfterLast('.', "").lowercase()) {
        "m3u8" -> MimeTypes.APPLICATION_M3U8
        "mp4", "m4v" -> MimeTypes.VIDEO_MP4
        "webm" -> MimeTypes.VIDEO_WEBM
        "mkv" -> MimeTypes.VIDEO_MATROSKA
        "ts" -> MimeTypes.VIDEO_MP2T
        "mpd" -> MimeTypes.APPLICATION_MPD
        else -> "video/*"
    }
    return CastTarget(url, type)
}
