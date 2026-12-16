package top.iptv18.streams.core.data

import top.iptv18.streams.core.database.ProgressEntity
import top.iptv18.streams.core.database.StreamsDatabase
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlayableItem
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.StreamAddress
import top.iptv18.streams.core.model.StreamFormat
import top.iptv18.streams.source.xtream.XtreamUrls

/** Turns catalogue items into playable URLs and records watch progress. */
class PlaybackRepository(
    private val db: StreamsDatabase,
    private val playlists: PlaylistRepository,
    private val options: OptionsRepository,
    private val stalker: top.iptv18.streams.core.data.stalker.StalkerClient? = null,
) {
    /**
     * Stalker portal items store the portal's command; the portal turns it into a fresh stream address for each play.
     * Other addresses are returned unchanged.
     */
    private suspend fun stalkerUrl(playlistId: Long, stored: String, type: String): String {
        // A link fetched ahead (neighbour channel, the movie on screen) starts at once; each is used once.
        linkCache.remove("$playlistId|$stored")?.takeIf { nowMs() - it.second < LINK_TTL_MS }?.let { return it.first }
        return freshStalkerUrl(playlistId, stored, type)
    }

    /** Ready-made stream links ("playlist|stored address" -> link, when fetched). */
    private val linkCache = concurrentMapOf<String, Pair<String, Long>>()

    /**
     * Gets ready to play [request] at once: Stalker portals give a fresh link per play, so it is asked for now (portal
     * API only, no stream connection, so the provider's connection limit is not touched). Other playlists: nothing to do.
     */
    suspend fun prefetch(request: PlaybackRequest) {
        if (stalker == null) return
        val pid = request.playlistId
        val (stored, type) = when (request.kind) {
            ContentKind.LIVE -> db.channels().get(pid, request.itemId)?.directUrl to "itv"
            ContentKind.MOVIE -> db.movies().get(pid, request.itemId)?.directUrl to "vod"
            ContentKind.EPISODE -> db.episodes().get(pid, request.itemId)?.directUrl to "vod"
            else -> null to ""
        }
        if (stored == null || !stored.startsWith("stalker")) return
        val key = "$pid|$stored"
        linkCache[key]?.takeIf { nowMs() - it.second < LINK_TTL_MS / 2 }?.let { return }
        val url = runCatching { freshStalkerUrl(pid, stored, type) }.getOrNull() ?: return
        if (url != stored) linkCache[key] = url to nowMs()
    }

    private suspend fun freshStalkerUrl(playlistId: Long, stored: String, type: String): String {
        val client = stalker ?: return stored
        val account = (playlists.source(playlistId) as? PlaylistSource.Stalker)?.account ?: return stored
        return when {
            stored.startsWith(SyncManager.STALKER_EPISODE_PREFIX) -> {
                val rest = stored.removePrefix(SyncManager.STALKER_EPISODE_PREFIX)
                client.createLink(account, "vod", rest.substringAfter('|'), series = rest.substringBefore('|').toIntOrNull())
            }
            stored.startsWith(SyncManager.STALKER_SHOW_PREFIX) -> {
                val (show, season, episode) = stored.removePrefix(SyncManager.STALKER_SHOW_PREFIX).split('|').let { Triple(it[0], it.getOrElse(1) { "0" }, it.getOrElse(2) { "0" }) }
                client.episodeLink(account, show, season, episode)
            }
            stored.startsWith(SyncManager.STALKER_PREFIX) -> client.createLink(account, type, stored.removePrefix(SyncManager.STALKER_PREFIX))
            else -> stored
        }
    }
    /**
     * Settings › General › UDP proxy: multicast addresses (udp:// or rtp://) are played through an HTTP proxy such as
     * udpxy ("192.168.1.1:4022" → http://192.168.1.1:4022/udp/239.0.0.1:1234).
     */
    private fun viaUdpProxy(url: String): String {
        val proxy = options.options.value.string(Opt.UDP_PROXY).trim().removePrefix("http://").trimEnd('/')
        if (proxy.isEmpty()) return url
        val scheme = url.substringBefore("://", "").lowercase()
        if (scheme != "udp" && scheme != "rtp") return url
        val address = url.substringAfter("://").removePrefix("@")
        return "http://$proxy/$scheme/$address"
    }

    suspend fun resolve(request: PlaybackRequest): PlayableItem = withStreamProps(resolveAddress(request))

    /**
     * Splits playlist properties off the address (headers, DRM licence, manifest type; see StreamAddress) and sets the
     * content type hint: DASH (.mpd), HLS (.m3u8) or detected from the data.
     */
    private fun withStreamProps(item: PlayableItem): PlayableItem {
        if (item.request.kind == ContentKind.LOCAL) return item
        val parsed = StreamAddress.decode(item.url)
        return item.copy(
            url = parsed.url,
            headers = parsed.headers,
            drm = parsed.drm,
            mimeTypeHint = parsed.mimeType ?: item.mimeTypeHint,
        )
    }

    private suspend fun resolveAddress(request: PlaybackRequest): PlayableItem {
        val pid = request.playlistId
        val source = playlists.source(pid)
        val xtream = (source as? PlaylistSource.Xtream)?.credentials
        return when (request.kind) {
            ContentKind.LIVE -> {
                val channel = db.channels().get(pid, request.itemId) ?: throw UserFacingException("Channel not found. Refresh the playlist.")
                val format = playlists.get(pid)?.liveFormat ?: StreamFormat.TS
                val url = channel.directUrl?.let { stalkerUrl(pid, it, "itv") }?.let(::viaUdpProxy)
                    ?: XtreamUrls.live(xtream ?: missingSource(), channel.id, format.extension)
                PlayableItem(
                    request = request,
                    url = url,
                    title = channel.name,
                    subtitle = channel.number?.let { "Channel $it" },
                    image = channel.logo,
                    isLive = true,
                    mimeTypeHint = if (url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) HLS_MIME else null,
                    resumePositionMs = 0,
                )
            }
            ContentKind.MOVIE -> {
                val movie = db.movies().get(pid, request.itemId) ?: throw UserFacingException("Movie not found. Refresh the playlist.")
                val url = movie.directUrl?.let { stalkerUrl(pid, it, "vod") } ?: XtreamUrls.movie(xtream ?: missingSource(), movie.id, movie.containerExtension)
                PlayableItem(
                    request = request,
                    url = url,
                    title = movie.name,
                    subtitle = null,
                    image = movie.poster,
                    isLive = false,
                    mimeTypeHint = hlsHint(url),
                    resumePositionMs = resumePosition(pid, ContentKind.MOVIE, movie.id),
                )
            }
            ContentKind.EPISODE -> {
                val episode = db.episodes().get(pid, request.itemId) ?: throw UserFacingException("Episode not found. Open the series again.")
                val series = db.series().get(pid, episode.seriesId)
                val url = episode.directUrl?.let { stalkerUrl(pid, it, "vod") } ?: XtreamUrls.episode(xtream ?: missingSource(), episode.id, episode.containerExtension)
                PlayableItem(
                    request = request.copy(contextId = episode.seriesId),
                    url = url,
                    title = "S${episode.season} E${episode.number} · ${episode.title}",
                    subtitle = series?.name,
                    image = episode.image ?: series?.cover,
                    isLive = false,
                    mimeTypeHint = hlsHint(url),
                    resumePositionMs = resumePosition(pid, ContentKind.EPISODE, episode.id),
                )
            }
            ContentKind.CATCHUP -> {
                val channel = db.channels().get(pid, request.itemId) ?: throw UserFacingException("Channel not found. Refresh the playlist.")
                val credentials = xtream ?: throw UserFacingException("Catch-up is not available for this playlist yet.")
                // Settings › Playlists › Catch-up › Start time offset: shifts the archive request (guide times off).
                val offset = options.options.value.catchupOffsetSec(pid) * 1_000L
                val start = (request.startMs ?: throw UserFacingException("Missing programme time.")) + offset
                val end = (request.endMs ?: (start - offset + 60 * 60_000L)) + offset
                val minutes = ((end - start + 59_999) / 60_000).toInt()
                val timezone = playlists.get(pid)?.serverTimezone
                PlayableItem(
                    request = request,
                    url = XtreamUrls.timeshift(credentials, channel.id, start, minutes, timezone),
                    title = request.titleHint ?: channel.name,
                    subtitle = "Catch-up · ${channel.name}",
                    image = channel.logo,
                    isLive = false,
                    mimeTypeHint = null,
                    resumePositionMs = 0,
                    fallbackUrl = XtreamUrls.timeshiftPhp(credentials, channel.id, start, minutes, timezone),
                )
            }
            ContentKind.SERIES -> throw UserFacingException("Choose an episode to play.")
            ContentKind.LOCAL -> PlayableItem(
                request = request,
                url = request.itemId,
                title = request.titleHint ?: "Saved video",
                subtitle = "On this device",
                image = null,
                isLive = false,
                mimeTypeHint = null,
                resumePositionMs = 0,
            )
        }
    }

    /**
     * Stream address for saving to a file. Live channels of Xtream playlists use MPEG-TS even when the playlist
     * plays HLS, so the recording is one continuous file.
     */
    suspend fun downloadUrl(request: PlaybackRequest): String {
        if (request.kind == ContentKind.LIVE) {
            val channel = db.channels().get(request.playlistId, request.itemId) ?: throw UserFacingException("Channel not found. Refresh the playlist.")
            channel.directUrl?.let { return recordable(StreamAddress.decode(viaUdpProxy(stalkerUrl(request.playlistId, it, "itv")))) }
            val xtream = (playlists.source(request.playlistId) as? PlaylistSource.Xtream)?.credentials ?: missingSource()
            return XtreamUrls.live(xtream, channel.id, StreamFormat.TS.extension)
        }
        val item = resolve(request)
        if (item.drm != null || item.mimeTypeHint == StreamAddress.DASH_MIME) throw UserFacingException(NOT_RECORDABLE)
        return item.url
    }

    /** DASH and DRM streams are made of separate protected pieces: they cannot be saved as one file. */
    private fun recordable(parsed: StreamAddress.Parsed): String {
        if (parsed.drm != null || parsed.mimeType == StreamAddress.DASH_MIME) throw UserFacingException(NOT_RECORDABLE)
        return parsed.url
    }

    /** The last live channel watched in [playlistId], ready to play (zapping within its own group), or null. */
    suspend fun lastLiveRequest(playlistId: Long): PlaybackRequest? {
        val last = db.userData().lastLive(playlistId) ?: return null
        val channel = db.channels().get(playlistId, last.itemId) ?: return null
        return PlaybackRequest(playlistId, ContentKind.LIVE, channel.id, contextId = channel.categoryId)
    }

    /** Channel ids for zapping (channel up/down) within the category the channel was opened from. */
    suspend fun channelOrder(playlistId: Long, categoryId: String?, includeLocked: Boolean): List<String> = when {
        categoryId == null || CategoryIds.isVirtual(categoryId) -> db.channels().allIds(playlistId, includeLocked)
        else -> db.channels().idsInCategory(playlistId, categoryId)
    }

    /** Episodes after [episodeId] in the same series, in season/episode order (for next-episode prompt). */
    suspend fun followingEpisodes(playlistId: Long, seriesId: String, episodeId: String): List<NextEpisode> {
        val all = db.episodes().listForSeries(playlistId, seriesId)
        val index = all.indexOfFirst { it.id == episodeId }
        if (index < 0) return emptyList()
        val startSeason = all[index].season
        return all.drop(index + 1).mapIndexed { i, ep ->
            val prevSeason = if (i == 0) startSeason else all[index + i].season
            NextEpisode(
                request = PlaybackRequest(playlistId, ContentKind.EPISODE, ep.id, seriesId),
                season = ep.season,
                number = ep.number,
                crossSeason = ep.season != prevSeason,
            )
        }
    }

    data class NextEpisode(
        val request: PlaybackRequest,
        val season: Int,
        val number: Int,
        val crossSeason: Boolean,
    ) {
        val label: String
            get() = if (crossSeason) "Next S$season: ep$number" else "Next episode - $number"
    }

    suspend fun saveProgress(item: PlayableItem, positionMs: Long, durationMs: Long) {
        val request = item.request
        if (request.kind == ContentKind.CATCHUP || request.kind == ContentKind.LOCAL) return // not tracked
        val position = if (request.kind == ContentKind.LIVE) 0L else positionMs.coerceAtLeast(0)
        db.userData().upsertProgress(
            ProgressEntity(
                playlistId = request.playlistId,
                kind = request.kind.name,
                itemId = request.itemId,
                title = item.title,
                image = item.image,
                positionMs = position,
                durationMs = if (request.kind == ContentKind.LIVE) 0L else durationMs.coerceAtLeast(0),
                updatedAt = nowMs(),
                parentId = if (request.kind == ContentKind.EPISODE) request.contextId else null,
            ),
        )
    }

    private suspend fun resumePosition(pid: Long, kind: ContentKind, id: String): Long {
        val p = db.userData().progress(pid, kind.name, id) ?: return 0
        val nearEnd = p.durationMs > 0 && p.positionMs >= p.durationMs * 0.95
        return if (p.positionMs > 10_000 && !nearEnd) p.positionMs else 0
    }

    private fun hlsHint(url: String) = if (url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) HLS_MIME else null

    private fun missingSource(): Nothing = throw UserFacingException("Playlist login is missing. Add the playlist again.")

    private companion object {
        const val HLS_MIME = "application/x-mpegURL"
        const val NOT_RECORDABLE = "This stream cannot be recorded or downloaded (DASH or protected stream)."
        /** How long a link fetched ahead is used (portals' links stay valid longer; kept short to stay safe). */
        const val LINK_TTL_MS = 45_000L
    }
}
