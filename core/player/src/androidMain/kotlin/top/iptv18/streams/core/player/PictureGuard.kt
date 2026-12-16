package top.iptv18.streams.core.player

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import java.util.WeakHashMap
import top.iptv18.streams.core.data.appGraph

/**
 * Keeps a view's last picture while the same stream moves between views (preview ↔ full screen), but blanks it as
 * soon as a different channel or video starts, so the old picture never stays under the new name (also when the
 * new stream fails). The picture returns with the new stream's first frame.
 */
object PictureGuard {
    private val guards = WeakHashMap<PlayerView, Guard>()

    /** Use instead of `view.player = player`. */
    fun setPlayer(view: PlayerView, player: Player?) {
        val guard = guards.getOrPut(view) { Guard(view) }
        view.player?.removeListener(guard)
        view.setKeepContentOnPlayerReset(true)
        view.player = player
        guard.lastId = player?.currentMediaItem?.mediaId
        player?.addListener(guard)
    }

    private class Guard(private val view: PlayerView) : Player.Listener {
        var lastId: String? = null

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val id = mediaItem?.mediaId
            // Like a set-top box, the last picture stays until the next channel's first frame (the player's veil
            // fades it if that takes long, and an error clears it). Settings › "Show black screen when switching
            // channels" closes the shutter instead: black until the first frame.
            val black = runCatching { view.context.appGraph.options.options.value.bool(top.iptv18.streams.core.data.Opt.BLACK_ON_SWITCH) }.getOrDefault(false)
            if (id != lastId && black) view.setKeepContentOnPlayerReset(false)
            lastId = id
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            // A stream that fails must not leave the previous channel's picture under the new name.
            view.setKeepContentOnPlayerReset(false)
        }

        override fun onRenderedFirstFrame() = view.setKeepContentOnPlayerReset(true)
    }
}
