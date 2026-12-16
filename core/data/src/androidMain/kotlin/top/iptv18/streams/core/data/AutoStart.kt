package top.iptv18.streams.core.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Settings › General › Auto start app on boot / on wake up from sleep mode. Android may refuse to open an app from
 * the background on some devices, so both are marked "May not work on all devices".
 */
object AutoStart {
    /** Opens the app's main screen (which then plays the last channel if that option is on). */
    fun openApp(context: Context) {
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            ?.let { runCatching { context.startActivity(it) } }
    }

    /** Wake from sleep: listened to while the app's process is alive (Android has no manifest event for it). */
    internal fun register(context: Context, graph: AppGraph) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_ON && graph.options.options.value.bool(Opt.AUTO_WAKE)) openApp(c.applicationContext)
            }
        }
        runCatching { ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED) }
    }
}

/** Device start-up: opens the app when Settings › General › Auto start app on boot is on. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != "android.intent.action.QUICKBOOT_POWERON") return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (context.appGraph.options.load().bool(Opt.AUTO_BOOT)) AutoStart.openApp(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}
