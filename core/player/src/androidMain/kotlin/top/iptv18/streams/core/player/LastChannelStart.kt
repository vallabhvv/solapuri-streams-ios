package top.iptv18.streams.core.player

import android.content.Context
import kotlinx.coroutines.flow.first
import top.iptv18.streams.core.data.Opt
import top.iptv18.streams.core.data.appGraph

/**
 * Settings › General › Turn on last channel on app start: the last live channel opens full screen, in the group it
 * was watched in (for example Favourites), every time the app is opened.
 */
object LastChannelStart {
    /** Done for this opening of the app; reset when the main screen is created anew. */
    @Volatile
    var done = false

    /** The last channel, opened in the background during the start animation (TV), ready to show. */
    class Prepared internal constructor(val request: top.iptv18.streams.core.model.PlaybackRequest, internal val player: androidx.media3.exoplayer.ExoPlayer?) {
        fun release() {
            player?.release()
        }
    }

    /**
     * Opens the last live channel's stream without showing it (the start animation is on screen), so [play] shows
     * it at once. Null when the setting is off or there is no last channel.
     */
    suspend fun prepare(context: Context): Prepared? {
        val graph = context.appGraph
        val o = graph.options.load()
        if (!o.lastChannelOnStart) return null
        val pid = graph.playlists.activePlaylist.first()?.id ?: return null
        val last = runCatching { graph.playback.lastLiveRequest(pid) }.getOrNull() ?: return null
        val group = o.raw[Opt.P_LAST_LIVE_GROUP + pid] as? String
        val request = if (group != null) last.copy(contextId = group) else last
        // Another player app chosen in Settings: nothing to open here.
        if (graph.settings.playerMode.first() != top.iptv18.streams.core.model.PlayerMode.BUILT_IN) return Prepared(request, null)
        val item = try {
            graph.playback.resolve(request)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return Prepared(request, null) // the player shows the error
        }
        // Loads and buffers, paused: the full-screen player takes it over and plays (see PlayerHandoff).
        val player = StreamsPlayers.create(graph.appContext, deinterlace = StreamsPlayers.wantsDeinterlace(graph.appContext, item))
        player.setMediaItem(StreamsPlayers.mediaItem(item))
        player.prepare()
        return Prepared(request, player)
    }

    /** Shows a [prepare]d channel full screen (continuing its stream). */
    fun play(context: Context, prepared: Prepared) {
        prepared.player?.let { PlayerHandoff.park(it, PlayerHandoff.mediaIdFor(prepared.request)) }
        Playback.start(context, prepared.request)
    }

    /** Plays the last live channel full screen if the setting is on; false when there is nothing to play. */
    suspend fun start(context: Context): Boolean {
        val graph = context.appGraph
        val o = graph.options.load()
        if (!o.lastChannelOnStart) return false
        val pid = graph.playlists.activePlaylist.first()?.id ?: return false
        val request = runCatching { graph.playback.lastLiveRequest(pid) }.getOrNull() ?: return false
        val group = o.raw[Opt.P_LAST_LIVE_GROUP + pid] as? String
        Playback.start(context, if (group != null) request.copy(contextId = group) else request)
        return true
    }
}