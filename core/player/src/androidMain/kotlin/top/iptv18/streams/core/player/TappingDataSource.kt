package top.iptv18.streams.core.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import top.iptv18.streams.core.data.media.StreamTap

/**
 * Passes everything the player reads to [StreamTap], so a recording of the channel being watched can use the
 * player's connection instead of opening a second one.
 */
@OptIn(UnstableApi::class)
internal class TappingDataSource(private val upstream: DataSource) : DataSource {
    private var key: String? = null

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val length = upstream.open(dataSpec)
        key = dataSpec.uri.toString().also(StreamTap::opened)
        return length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val n = upstream.read(buffer, offset, length)
        if (n > 0) key?.let { StreamTap.data(it, buffer, offset, n) }
        return n
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        try {
            upstream.close()
        } finally {
            key?.let(StreamTap::closed)
            key = null
        }
    }

    class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = TappingDataSource(upstream.createDataSource())
    }
}
