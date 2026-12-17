package top.iptv18.streams.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import top.iptv18.streams.brand.Brand
import top.iptv18.streams.core.data.appGraph
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import top.iptv18.streams.core.designsystem.StreamsTheme
import top.iptv18.streams.feature.catalog.LocalAppGraph
import top.iptv18.streams.feature.catalog.UserTheme
import top.iptv18.streams.tv.ui.TvRoot

class TvMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val graph = appGraph
        if (savedInstanceState == null) {
            // A new opening of the app: the last channel starts again (Settings › General).
            top.iptv18.streams.core.player.LastChannelStart.done = false
            top.iptv18.streams.feature.catalog.BrandIntro.pending = true
            playFromReminder(intent)
        }
        setContent {
            CompositionLocalProvider(LocalAppGraph provides graph, top.iptv18.streams.feature.catalog.LocalStreamsGraph provides graph) {
                // Material 3 theme for text fields/dialogs, tv-material theme for focusable TV components.
                UserTheme(Brand.tokens) { tokens, fontScale ->
                    StreamsTheme(tokens = tokens, fontScale = fontScale, tv = true) {
                        StreamsTvTheme(tokens = tokens, fontScale = fontScale) {
                            TvRoot()
                        }
                    }
                }
            }
        }
    }

    /** Back from the home screen after pressing Home while a channel played full screen: play it again. */
    override fun onRestart() {
        // Coming back from the home screen (the app was not on screen): continue the channel that was playing, or
        // start the last channel. Returning from the app's own player does not count (the app stayed visible).
        val fromBackground = !appGraph.appVisible.value
        super.onRestart()
        val resume = top.iptv18.streams.core.player.PlayerHooks.resumeOnReturn
        top.iptv18.streams.core.player.PlayerHooks.resumeOnReturn = null
        when {
            resume != null -> top.iptv18.streams.core.player.Playback.start(this, resume)
            fromBackground -> lifecycleScope.launch { top.iptv18.streams.core.player.LastChannelStart.start(this@TvMainActivity) }
        }
    }

    // Held OK works the same on remotes that send no key repeats (posters, lists, guide, menus).
    private val heldOk = top.iptv18.streams.core.data.HeldOkRepeat { dispatchKeyEvent(it) }

    override fun onPause() {
        heldOk.cancel()
        super.onPause()
    }

    /** The remote's Search key opens the app's own search (not the system's). */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        heldOk.onKey(event)
        // During the start animation the remote's keys do not reach the screen underneath; a key ends it sooner.
        if (top.iptv18.streams.feature.catalog.BrandIntro.showing.value && event.keyCode != android.view.KeyEvent.KEYCODE_HOME) {
            if (event.action == android.view.KeyEvent.ACTION_UP) top.iptv18.streams.feature.catalog.BrandIntro.skip()
            return true
        }
        if (event.keyCode == android.view.KeyEvent.KEYCODE_SEARCH) {
            if (event.action == android.view.KeyEvent.ACTION_UP) {
                top.iptv18.streams.core.player.PlayerHooks.request(top.iptv18.streams.core.player.PlayerHooks.Destination.SEARCH)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onSearchRequested(): Boolean {
        top.iptv18.streams.core.player.PlayerHooks.request(top.iptv18.streams.core.player.PlayerHooks.Destination.SEARCH)
        return true
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        playFromReminder(intent)
    }

    /** A tapped reminder notification opens its channel. */
    private fun playFromReminder(intent: android.content.Intent?) {
        val channel = intent?.getStringExtra(top.iptv18.streams.core.data.ReminderRepository.EXTRA_PLAY_CHANNEL) ?: return
        val playlist = intent.getLongExtra(top.iptv18.streams.core.data.ReminderRepository.EXTRA_PLAY_PLAYLIST, -1)
        intent.removeExtra(top.iptv18.streams.core.data.ReminderRepository.EXTRA_PLAY_CHANNEL)
        if (playlist < 0) return
        top.iptv18.streams.core.player.Playback.start(this, top.iptv18.streams.core.model.PlaybackRequest(playlist, top.iptv18.streams.core.model.ContentKind.LIVE, channel))
    }
}
