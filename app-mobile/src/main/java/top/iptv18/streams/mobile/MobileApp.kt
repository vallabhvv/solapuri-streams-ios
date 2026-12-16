package top.iptv18.streams.mobile

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import top.iptv18.streams.brand.Brand
import top.iptv18.streams.core.data.AppGraph
import top.iptv18.streams.core.data.AppGraphOwner
import top.iptv18.streams.core.data.update.UpdateConfig
import top.iptv18.streams.core.player.StreamsCast
import top.iptv18.streams.core.player.StreamsImages

class MobileApp : Application(), AppGraphOwner, SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        graph.onAppStart() // schedules the 12-hour guide refresh
        StreamsCast.initialize(this) // phone only: the TV app is itself a Cast target
    }

    /** User-Agent identifies this app honestly (brand, version, form factor); it never imitates other players. */
    override val graph: AppGraph by lazy {
        AppGraph(
            this,
            userAgent = "${Brand.DISPLAY_NAME.replace(" ", "")}/${BuildConfig.VERSION_NAME} (Android; mobile)",
            updateConfig = UpdateConfig(
                variant = "mobile",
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
