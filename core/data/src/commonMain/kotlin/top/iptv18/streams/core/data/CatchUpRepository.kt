package top.iptv18.streams.core.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.Programme
import top.iptv18.streams.core.model.canCatchUp
import top.iptv18.streams.source.xtream.XtreamClient
import top.iptv18.streams.source.xtream.XtreamEpgEntry

/** Account details shown on the account screen. Fields the playlist type does not have are null. */
data class AccountInfo(
    val name: String,
    val type: String,
    /** Xtream: scheme://host:port. M3U: the link or file name. */
    val server: String,
    val username: String? = null,
    val password: String? = null,
    val status: String? = null,
    val expiresAtMs: Long? = null,
    val activeConnections: Int? = null,
    val maxConnections: Int? = null,
    val isTrial: Boolean? = null,
    val createdAtMs: Long? = null,
    val formats: List<String> = emptyList(),
    val timezone: String? = null,
    val serverTime: String? = null,
    val lastSyncedAtMs: Long? = null,
    /** The server could not be asked just now (details are from the last sync). */
    val error: String? = null,
)

/**
 * Catch-up: the channels that have an archive, and the past programmes that can be played.
 *
 * Xtream servers list a channel's whole archive (usually 7 days) through `get_simple_data_table`, with a flag per
 * programme that the recording exists; the XMLTV guide usually starts today, so it alone shows only a few past
 * programmes. The XMLTV guide is the fallback (M3U playlists, or servers without that call).
 */
class CatchUpRepository(
    private val catalog: CatalogRepository,
    private val playlists: PlaylistRepository,
    private val epg: EpgRepository,
    private val xtream: XtreamClient,
    private val parental: ParentalRepository,
) {
    suspend fun channels(playlistId: Long): List<Channel> =
        catalog.catchupChannels(playlistId, parental.includeLocked.first())

    /**
     * Past programmes of [channel] that can be played, newest first, one per start time (servers that merge several
     * guides list some programmes twice). Sorting runs off the main thread: an archive can hold thousands of entries.
     */
    suspend fun programmes(channel: Channel): List<Programme> {
        val now = nowMs()
        val key = channel.epgChannelId ?: channel.id
        val fromServer = (playlists.source(channel.playlistId) as? PlaylistSource.Xtream)?.let { source ->
            runCatching { xtream.archiveEpg(source.credentials, channel.id) }.getOrNull()
                ?.let { withContext(Dispatchers.Default) { archiveProgrammes(it, key, now, channel.catchupDays) } }
        }
        val known = if (!fromServer.isNullOrEmpty()) {
            fromServer
        } else {
            val guide = channel.epgChannelId?.let { epg.schedule(channel.playlistId, it, now - channel.catchupDays * DAY, now) }.orEmpty()
            withContext(Dispatchers.Default) { guide.filter { channel.canCatchUp(it, now) }.distinctBy { it.startMs } }
        }
        // The whole archive: hours without a programme name play by time.
        return withContext(Dispatchers.Default) {
            withArchiveSlots(known, key, channel.name, now - channel.catchupDays * DAY, now).sortedByDescending { it.startMs }
        }
    }
}

private const val DAY = 86_400_000L
private const val HOUR = 3_600_000L

/** Shorter gaps between programmes are not offered as slots of their own. */
private const val MIN_SLOT_MS = 5 * 60_000L

/**
 * [programmes] plus, for the times between them inside [from]..[to], slots of up to one clock hour (local time) named
 * [title], so an archive can be played by time where the guide has no programmes. Oldest first.
 */
fun withArchiveSlots(programmes: List<Programme>, key: String, title: String, from: Long, to: Long): List<Programme> {
    val sorted = programmes.sortedBy { it.startMs }
    if (to <= from) return sorted
    val out = ArrayList<Programme>(sorted.size + 32)
    fun slots(a: Long, b: Long) {
        var s = a
        while (s < b) {
            val offset = timeZoneOffsetMs(null, s)!!
            val e = minOf(((s + offset) / HOUR + 1) * HOUR - offset, b)
            if (e - s >= MIN_SLOT_MS) out += Programme(key, s, e, title, null, null)
            s = e
        }
    }
    var cursor = from
    sorted.forEach { p ->
        if (p.startMs > cursor && cursor < to) slots(cursor, minOf(p.startMs, to))
        out += p
        cursor = maxOf(cursor, p.stopMs)
    }
    if (cursor < to) slots(cursor, to)
    return out
}

/**
 * The server archive's past programmes, newest first, one per start time: when a programme is listed twice, the copy
 * the server marks as recorded wins, then the one with a description.
 */
internal fun archiveProgrammes(entries: List<XtreamEpgEntry>, key: String, now: Long, catchupDays: Int): List<Programme> =
    entries.asSequence()
        .filter { it.stopEpochSec * 1000 <= now && (it.hasArchive || it.startEpochSec * 1000 >= now - catchupDays * DAY) }
        .sortedWith(
            compareByDescending<XtreamEpgEntry> { it.startEpochSec }
                .thenByDescending { it.hasArchive }
                .thenByDescending { !it.description.isNullOrBlank() },
        )
        .distinctBy { it.startEpochSec }
        .map { Programme(key, it.startEpochSec * 1000, it.stopEpochSec * 1000, it.title, it.description, null) }
        .toList()
