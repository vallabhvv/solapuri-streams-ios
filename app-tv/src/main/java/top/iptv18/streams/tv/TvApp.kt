package top.iptv18.streams.tv

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import top.iptv18.streams.brand.Brand
import top.iptv18.streams.core.data.AppGraph
import top.iptv18.streams.core.data.AppGraphOwner
import top.iptv18.streams.core.data.update.UpdateConfig
import top.iptv18.streams.core.player.StreamsImages
import androidx.compose.runtime.CompositionLocalProvider
import top.iptv18.streams.core.designsystem.StreamsTheme
import top.iptv18.streams.core.player.PlayerHooks
import top.iptv18.streams.feature.catalog.LocalAppGraph
import top.iptv18.streams.tv.ui.TvSettingsPanel

class TvApp : Application(), AppGraphOwner, SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        // Many Android TVs and boxes do not report the "leanback" feature: the TV app counts as TV everywhere.
        top.iptv18.streams.core.data.DeviceKind.markTvApp()
        graph.onAppStart() // schedules the 12-hour guide refresh
        // Settings opens over the full-screen player, so the stream keeps playing behind it.
        PlayerHooks.settingsPanel = { onClose, openInApp ->
            CompositionLocalProvider(LocalAppGraph provides graph, top.iptv18.streams.feature.catalog.LocalStreamsGraph provides graph) {
                top.iptv18.streams.feature.catalog.UserTheme(Brand.tokens) { tokens, fontScale ->
                    StreamsTheme(tokens = tokens, fontScale = fontScale) {
                        StreamsTvTheme(tokens = tokens, fontScale = fontScale) {
                            TvSettingsPanel(onAddPlaylist = { openInApp(PlayerHooks.Destination.ADD_PLAYLIST) }, onClose = onClose)
                        }
                    }
                }
            }
        }
    }

    /** User-Agent identifies this app honestly (brand, version, form factor); it never imitates other players. */
    override val graph: AppGraph by lazy {
        AppGraph(
            this,
            userAgent = "${Brand.DISPLAY_NAME.replace(" ", "")}/${BuildConfig.VERSION_NAME} (Android; tv)",
            updateConfig = UpdateConfig(
                variant = "tv",
                versionCode = BuildConfig.VERSION_CODE.toLong(),
                versionName = BuildConfig.VERSION_NAME,
                enabled = BuildConfig.DISTRIBUTION == "direct", // Play builds are updated by Google Play
                manifestUrl = BuildConfig.UPDATE_URL,
            ),
        )
    }

    /** One image loader for all artwork: shared HTTP client, memory and disk caches. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = StreamsImages.newImageLoader(this)
}
