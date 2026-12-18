package top.iptv18.streams.mobile

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import top.iptv18.streams.brand.Brand
import top.iptv18.streams.core.data.appGraph
import top.iptv18.streams.core.data.media.MediaNotifier
import top.iptv18.streams.core.designsystem.StreamsTheme
import top.iptv18.streams.core.player.PlayerHooks
import top.iptv18.streams.feature.catalog.LocalAppGraph
import top.iptv18.streams.feature.catalog.LocalPlay
import top.iptv18.streams.feature.catalog.LocalStreamsGraph
import top.iptv18.streams.core.player.Playback
import top.iptv18.streams.mobile.ui.MobileRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val graph = appGraph
        if (savedInstanceState == null) {
            // A new opening of the app starts on Home.
            PlayerHooks.returnTo.value = null
            top.iptv18.streams.feature.catalog.BrandIntro.pending = true
            handleOpen(intent)
        }
        setContent {
            CompositionLocalProvider(
                LocalAppGraph provides graph,
                LocalStreamsGraph provides graph,
                LocalPlay provides { Playback.start(this, it) },
                top.iptv18.streams.feature.catalog.LocalAppVersion provides top.iptv18.streams.feature.catalog.AppVersion(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toLong()),
            ) {
                top.iptv18.streams.feature.catalog.UserTheme(Brand.tokens) { tokens, fontScale ->
                    StreamsTheme(tokens = tokens, fontScale = fontScale) {
                        MobileRoot()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleOpen(intent)
    }

    /** A tapped "Recording saved" / "Download complete" notification opens Downloads. */
    private fun handleOpen(intent: Intent?) {
        if (intent?.getStringExtra(MediaNotifier.EXTRA_OPEN) == MediaNotifier.OPEN_DOWNLOADS) {
            intent.removeExtra(MediaNotifier.EXTRA_OPEN)
            PlayerHooks.request(PlayerHooks.Destination.DOWNLOADS)
        }
    }

    override fun onDestroy() {
        // Leaving the app for good (Back from the home screen, or swiped away from Recents): close
        // picture-in-picture as well, like other video apps.
        if (isFinishing && !isChangingConfigurations) PlayerHooks.onAppClosed()
        super.onDestroy()
    }
}
