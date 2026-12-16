package top.iptv18.streams.core.player

import android.app.Activity
import android.app.ActivityOptions
import android.graphics.Rect
import android.view.View
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import top.iptv18.streams.core.data.appGraph
import top.iptv18.streams.core.data.userMessage
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.PlayerMode

/**
 * Single entry point for starting playback. Uses the built-in player, or, if the user chose
 * "External player", hands the stream to another app through the system chooser.
 * Note: the external app receives the stream link, which can include the playlist login.
 */
object Playback {

    /**
     * [from] and [bounds] (window coordinates of the preview the video is playing in): the player grows out of
     * that rectangle, so going full screen looks like the preview expanding.
     */
    fun start(context: Context, request: PlaybackRequest, from: View? = null, bounds: Rect? = null) {
        val graph = context.appGraph
        graph.appScope.launch(Dispatchers.Main) {
            if (graph.settings.playerMode.first() == PlayerMode.BUILT_IN) {
                // A movie, episode or catch-up chosen while a channel plays in picture-in-picture: close the small
                // window first and open a fresh full-screen player (expanding the old one left a black picture).
                val pip = PlayerActivity.pipActivity?.get()
                if (pip != null && !pip.isFinishing && request.kind != ContentKind.LIVE) {
                    PlayerActivity.pipActivity = null
                    pip.finishAndRemoveTask()
                    kotlinx.coroutines.delay(350)
                }
                val options = if (from != null && bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                    ActivityOptions.makeScaleUpAnimation(from, bounds.left, bounds.top, bounds.width(), bounds.height()).toBundle()
                } else {
                    // A short fade into the player.
                    ActivityOptions.makeCustomAnimation(context, R.anim.streams_fade_in, R.anim.streams_fade_out).toBundle()
                }
                context.startActivity(PlayerActivity.intent(context, request).newTaskIfNeeded(context), options)
                return@launch
            }
            openExternalNow(context, request)
        }
    }

    /**
     * Hands [request] to another installed player through the system chooser, whatever the player setting
     * (for example when the built-in player cannot decode a stream's audio).
     */
    fun openExternal(context: Context, request: PlaybackRequest) {
        context.appGraph.appScope.launch(Dispatchers.Main) { openExternalNow(context, request) }
    }

    private suspend fun openExternalNow(context: Context, request: PlaybackRequest) {
        val graph = context.appGraph
        run {
            try {
                val item = graph.playback.resolve(request)
                if (request.kind == ContentKind.LIVE) graph.playback.saveProgress(item, 0, 0)
                val view = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(Uri.parse(item.url), item.mimeTypeHint ?: "video/*")
                    .putExtra("title", item.title)
                    .putExtra(Intent.EXTRA_TITLE, item.title)
                val chooser = Intent.createChooser(view, "Play with").newTaskIfNeeded(context)
                context.startActivity(chooser)
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(context, "No video player app found. Using the built-in player.", Toast.LENGTH_LONG).show()
                context.startActivity(PlayerActivity.intent(context, request).newTaskIfNeeded(context))
            } catch (e: Exception) {
                Toast.makeText(context, e.userMessage(), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun Intent.newTaskIfNeeded(context: Context): Intent =
        if (context is Activity) this else addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
