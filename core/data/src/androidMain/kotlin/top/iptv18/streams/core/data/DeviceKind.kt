package top.iptv18.streams.core.data

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.content.pm.PackageManager

/**
 * Whether the app runs as a TV app (remote control: D-pad navigation in the player, TV layouts, lighter images).
 *
 * Fire TV and Google TV report the "leanback" feature, but many Android TVs and TV boxes do not: checking only that
 * made the player behave like the phone one there (for example Left in the channel list did not open the groups and
 * the menu). So the TV app says so itself at start ([markTvApp]), and the TV features / TV UI mode count too.
 */
object DeviceKind {
    @Volatile
    private var tvApp = false

    @Volatile
    private var cached: Boolean? = null

    /** Called by the TV app's Application.onCreate. */
    fun markTvApp() {
        tvApp = true
        cached = null
    }

    fun isTv(context: Context): Boolean = cached ?: run {
        val pm = context.packageManager
        val uiMode = (context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType
        (tvApp ||
            pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
            pm.hasSystemFeature("android.software.leanback_only") ||
            uiMode == Configuration.UI_MODE_TYPE_TELEVISION).also { cached = it }
    }
}
