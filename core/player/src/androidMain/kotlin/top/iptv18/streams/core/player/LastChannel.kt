package top.iptv18.streams.core.player

import top.iptv18.streams.core.model.PlaybackRequest

/** Live channel now and before it, for last-channel recall; kept for the app process (the TV player closes on Back). */
internal object LastChannel {
    var current: PlaybackRequest? = null
        private set
    var previous: PlaybackRequest? = null
        private set

    fun watching(request: PlaybackRequest) {
        val now = current
        if (now != null && now.itemId != request.itemId) previous = now
        current = request
    }
}
