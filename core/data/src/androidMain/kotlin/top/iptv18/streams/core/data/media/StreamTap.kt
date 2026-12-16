package top.iptv18.streams.core.data.media

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lets a recording use the bytes the player is already receiving for the same channel, so recording what you
 * watch needs no second connection (many IPTV accounts allow only one). The player's data source reports every
 * stream it opens, reads and closes; a recording attaches a [Sink] to its address.
 */
object StreamTap {
    fun interface Sink {
        fun onData(buffer: ByteArray, offset: Int, length: Int)
    }

    private val sinks = ConcurrentHashMap<String, Sink>()
    private val open = ConcurrentHashMap<String, AtomicInteger>()

    /** True while the player has [url] open. */
    fun isOpen(url: String): Boolean = (open[url]?.get() ?: 0) > 0

    fun attach(url: String, sink: Sink) {
        sinks[url] = sink
    }

    fun detach(url: String, sink: Sink) {
        sinks.remove(url, sink)
    }

    // ---- called by the player's data source (loader thread) ----

    fun opened(url: String) {
        open.getOrPut(url) { AtomicInteger() }.incrementAndGet()
    }

    fun data(url: String, buffer: ByteArray, offset: Int, length: Int) {
        if (length > 0) sinks[url]?.onData(buffer, offset, length)
    }

    fun closed(url: String) {
        open[url]?.let { if (it.decrementAndGet() <= 0) open.remove(url, it) }
    }
}
