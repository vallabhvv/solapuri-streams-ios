package top.iptv18.streams.feature.catalog

import kotlin.concurrent.Volatile
import top.iptv18.streams.core.data.nowMs
/**
 * Phone: turning the phone swaps portrait Live TV and the landscape TV guide (two different screens). The screen
 * that closes because of the turn leaves its group and channel here; the screen that opens takes them, so it shows
 * the same group with the same channel highlighted (and playing, if it was).
 */
object LiveSpot {
    class Spot(val playlistId: Long, val groupId: String, val channelId: String?, val playing: Boolean) {
        val at: Long = nowMs()
    }

    @Volatile
    private var pending: Spot? = null

    /** Called by a closing Live TV / guide screen when the activity is being recreated (the phone turned). */
    fun leave(spot: Spot) {
        pending = spot
    }

    /** The spot left a moment ago by the turn, once (null otherwise). */
    fun take(): Spot? {
        val s = pending ?: return null
        pending = null
        return s.takeIf { nowMs() - it.at < 10_000 }
    }
}
