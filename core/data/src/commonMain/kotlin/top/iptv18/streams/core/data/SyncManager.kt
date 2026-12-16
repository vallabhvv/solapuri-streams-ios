package top.iptv18.streams.core.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.iptv18.streams.source.xtream.SourceHttp
import top.iptv18.streams.source.xtream.toHttpUrlOrNull
import kotlin.math.roundToLong
import top.iptv18.streams.core.database.CategoryEntity
import top.iptv18.streams.core.database.CategoryPrefEntity
import top.iptv18.streams.core.database.ChannelEntity
import top.iptv18.streams.core.database.EpisodeEntity
import top.iptv18.streams.core.database.MovieEntity
import top.iptv18.streams.core.database.SeriesEntity
import top.iptv18.streams.core.database.StreamsDatabase
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.SyncCounts
import top.iptv18.streams.core.model.SyncStage
import top.iptv18.streams.core.model.SyncState
import top.iptv18.streams.source.m3u.M3uClassifier
import top.iptv18.streams.source.m3u.M3uKind
import top.iptv18.streams.source.m3u.M3uReader
import top.iptv18.streams.source.xtream.XtreamClient
import top.iptv18.streams.source.xtream.XtreamCredentials
import top.iptv18.streams.source.xtream.XtreamSection

/**
 * Downloads a playlist's catalogue into the database. Runs in the app scope so it survives screen changes.
 * Each sync writes rows with a new generation and removes older rows only after a section completes.
 */
class SyncManager(
    private val db: StreamsDatabase,
    private val playlists: PlaylistRepository,
    private val xtream: XtreamClient,
    private val http: SourceHttp,
    private val scope: CoroutineScope,
    private val epg: EpgRepository,
    private val options: OptionsRepository,
    private val stalker: top.iptv18.streams.core.data.stalker.StalkerClient,
) {
    private val _states = MutableStateFlow<Map<Long, SyncState>>(emptyMap())
    val states: StateFlow<Map<Long, SyncState>> = _states.asStateFlow()
    private val jobs = HashMap<Long, Job>()

    fun state(playlistId: Long): Flow<SyncState> =
        states.map { it[playlistId] ?: SyncState.Idle }.distinctUntilChanged()

    /** Starts a sync unless one is already running for this playlist. */
    @JvmSynchronized
    fun start(playlistId: Long): Job {
        jobs[playlistId]?.takeIf { it.isActive }?.let { return it }
        val job = scope.launch(Dispatchers.IO) {
            try {
                set(playlistId, SyncState.Running(SyncStage.CONNECTING, 0))
                val counts = when (val source = playlists.source(playlistId)) {
                    is PlaylistSource.Xtream -> syncXtream(playlistId, source.credentials)
                    is PlaylistSource.M3uUrl -> syncM3u(playlistId) { openUrl(source.url) }
                    is PlaylistSource.M3uFile -> syncM3u(playlistId) { playlists.openM3uFile(source) }
                    is PlaylistSource.Stalker -> syncStalker(playlistId, source.account)
                }
                set(playlistId, SyncState.Done(counts, nowMs()))
                // Refresh the TV guide against the new channel list (runs separately; failures don't affect the sync).
                if (counts.live > 0) epg.start(playlistId)
            } catch (e: CancellationException) {
                set(playlistId, SyncState.Idle)
                throw e
            } catch (e: Exception) {
                set(playlistId, SyncState.Failed(e.userMessage()))
            }
        }
        jobs[playlistId] = job
        return job
    }

    fun cancel(playlistId: Long) {
        jobs.remove(playlistId)?.cancel()
    }

    private fun set(id: Long, state: SyncState) = _states.update { it + (id to state) }

    // --- Xtream ----------------------------------------------------------------------------------

    private suspend fun syncXtream(pid: Long, c: XtreamCredentials): SyncCounts {
        val generation = nowMs()
        val account = xtream.authenticate(c)

        val o = options.load() // read from storage: include options set just before the first import must apply
        set(pid, SyncState.Running(SyncStage.LIVE, 0))
        saveCategories(pid, ContentKind.LIVE, generation, if (o.includeLive(pid)) xtream.categories(c, XtreamSection.LIVE).map { it.id to it.name } else emptyList())
        val live = Batcher<ChannelEntity>(db.channels()::upsert) { set(pid, SyncState.Running(SyncStage.LIVE, it)) }
        if (o.includeLive(pid)) xtream.liveStreams(c).collect { s ->
            live.add(
                ChannelEntity(
                    playlistId = pid, id = s.streamId, name = s.name, logo = s.icon,
                    categoryId = s.categoryId ?: CategoryIds.UNCATEGORIZED, number = live.count + 1, // 1–N in playlist order
                    epgChannelId = s.epgChannelId, catchupDays = s.archiveDays, directUrl = null,
                    sortOrder = live.count, generation = generation,
                ),
            )
        }
        live.flush()
        db.channels().deleteStale(pid, generation)

        set(pid, SyncState.Running(SyncStage.MOVIES, 0))
        saveCategories(pid, ContentKind.MOVIE, generation, if (o.includeVod(pid)) xtream.categories(c, XtreamSection.VOD).map { it.id to it.name } else emptyList())
        val movies = Batcher<MovieEntity>(db.movies()::upsert) { set(pid, SyncState.Running(SyncStage.MOVIES, it)) }
        if (o.includeVod(pid)) xtream.vodStreams(c).collect { v ->
            movies.add(
                MovieEntity(
                    playlistId = pid, id = v.streamId, name = v.name, poster = v.icon,
                    categoryId = v.categoryId ?: CategoryIds.UNCATEGORIZED, rating = v.rating,
                    containerExtension = v.containerExtension, addedAt = v.addedEpochSec?.times(1000),
                    directUrl = null, sortOrder = movies.count, generation = generation,
                ),
            )
        }
        movies.flush()
        db.movies().deleteStale(pid, generation)

        set(pid, SyncState.Running(SyncStage.SERIES, 0))
        saveCategories(pid, ContentKind.SERIES, generation, if (o.includeVod(pid)) xtream.categories(c, XtreamSection.SERIES).map { it.id to it.name } else emptyList())
        val series = Batcher<SeriesEntity>(db.series()::upsert) { set(pid, SyncState.Running(SyncStage.SERIES, it)) }
        if (o.includeVod(pid)) xtream.seriesList(c).collect { s ->
            series.add(
                SeriesEntity(
                    playlistId = pid, id = s.seriesId, name = s.name, cover = s.cover,
                    categoryId = s.categoryId ?: CategoryIds.UNCATEGORIZED, plot = s.plot, rating = s.rating,
                    genre = s.genre, releaseDate = s.releaseDate, sortOrder = series.count, generation = generation,
                ),
            )
        }
        series.flush()
        db.series().deleteStale(pid, generation)

        set(pid, SyncState.Running(SyncStage.FINISHING, live.count + movies.count + series.count))
        db.playlists().updateSyncInfo(
            id = pid,
            syncedAt = nowMs(),
            expiresAt = account.expiresAtEpochSec?.times(1000),
            maxConnections = account.maxConnections,
            status = account.status,
            serverTimezone = catchupTimezone(account.serverTimezone, account.serverTimeNow),
        )
        epg.registerProviderSources(pid, listOf(null)) // derived xmltv.php
        return SyncCounts(live.count, movies.count, series.count)
    }

    // --- Stalker portal --------------------------------------------------------------------------

    /**
     * Stalker portal: live groups and channels, and the movie / show groups. Movies and shows themselves are listed by
     * the portal 14 at a time, so a group's titles are loaded when it is first opened ([StalkerVod]).
     */
    private suspend fun syncStalker(pid: Long, account: top.iptv18.streams.core.data.stalker.StalkerAccount): SyncCounts {
        val generation = nowMs()
        val o = options.load() // read from storage: include options set just before the first import must apply
        val info = runCatching { stalker.accountInfo(account) }.getOrNull()
        set(pid, SyncState.Running(SyncStage.LIVE, 0))
        val live = Batcher<ChannelEntity>(db.channels()::upsert) { set(pid, SyncState.Running(SyncStage.LIVE, it)) }
        if (o.includeLive(pid)) {
            saveCategories(pid, ContentKind.LIVE, generation, stalker.genres(account).map { it.id to it.title })
            stalker.channels(account).forEach { c ->
                live.add(
                    ChannelEntity(
                        playlistId = pid, id = c.id, name = c.name, logo = c.logo, categoryId = c.genreId ?: CategoryIds.UNCATEGORIZED,
                        number = live.count + 1, epgChannelId = c.id, catchupDays = 0, directUrl = STALKER_PREFIX + c.cmd,
                        sortOrder = live.count, generation = generation,
                    ),
                )
            }
        } else {
            saveCategories(pid, ContentKind.LIVE, generation, emptyList())
        }
        live.flush()
        db.channels().deleteStale(pid, generation)
        set(pid, SyncState.Running(SyncStage.MOVIES, 0))
        if (o.includeVod(pid)) {
            val portalMovieGroups = stalker.vodCategories(account, "vod")
            val portalShowGroups = stalker.vodCategories(account, "series")
            if (portalShowGroups.isNotEmpty()) {
                saveCategories(pid, ContentKind.MOVIE, generation, portalMovieGroups.map { it.id to it.title })
                saveCategories(pid, ContentKind.SERIES, generation, portalShowGroups.map { it.id to it.title })
            } else {
                // No shows section: shows are listed with the movies. What was learnt while browsing is kept: groups
                // found to hold only shows stay out of Movies, groups found to hold only movies stay out of Series.
                // New groups appear in both lists by name until they are looked at (StalkerVod.sortGroups).
                val known = db.categories().list(pid, ContentKind.SERIES.name).mapTo(HashSet()) { it.id }
                val showsOnly = HashSet<String>()
                val moviesOnly = HashSet<String>()
                portalMovieGroups.forEach { g ->
                    val movies = db.movies().countInCategory(pid, g.id)
                    val shows = db.series().countInCategory(pid, g.id)
                    if (movies == 0 && shows > 0) showsOnly += g.id
                    if (movies > 0 && shows == 0) moviesOnly += g.id
                }
                saveCategories(pid, ContentKind.MOVIE, generation, portalMovieGroups.filterNot { it.id in showsOnly }.map { it.id to it.title })
                val showGroups = portalMovieGroups.filter { (it.id in known || it.id in showsOnly || SHOW_GROUP_NAME.containsMatchIn(it.title)) && it.id !in moviesOnly }
                saveCategories(pid, ContentKind.SERIES, generation, showGroups.map { it.id to it.title })
            }
        }
        set(pid, SyncState.Running(SyncStage.FINISHING, live.count))
        db.playlists().updateSyncInfo(pid, nowMs(), info?.expiresAtMs, null, info?.status, null)
        return SyncCounts(live.count, 0, 0)
    }

    // --- M3U -------------------------------------------------------------------------------------

    private fun openUrl(url: String): TextLines {
        // Like OkHttp's Request.Builder().url(String): an address that is not http(s) is an IllegalArgumentException.
        val response = http.get(url.toHttpUrlOrNull() ?: throw IllegalArgumentException("Not an http(s) address"))
        if (!response.isSuccessful) {
            val code = response.code
            response.close()
            throw UserFacingException("The playlist server answered HTTP $code.")
        }
        return TextLines(response.lineReader(), response::close)
    }

    /** The entry's address with its playback properties (headers, DRM licence, manifest type), see StreamAddress. */
    private fun stored(entry: top.iptv18.streams.source.m3u.M3uEntry): String =
        top.iptv18.streams.core.model.StreamAddress.encode(
            entry.url,
            entry.props.fold(LinkedHashMap<String, String>()) { acc, (kind, text) -> acc.apply { putAll(top.iptv18.streams.core.model.StreamAddress.propsFromLine(kind, text)) } },
        )

    private suspend fun syncM3u(pid: Long, open: () -> TextLines): SyncCounts {
        val generation = nowMs()
        val liveGroups = LinkedHashMap<String, Int>()
        val movieGroups = LinkedHashMap<String, Int>()
        val seriesGroups = LinkedHashMap<String, Int>()
        val seriesSeen = HashMap<String, Int>() // seriesId -> episodes without SxxEyy (running number)

        set(pid, SyncState.Running(SyncStage.LIVE, 0))
        val live = Batcher<ChannelEntity>(db.channels()::upsert) { set(pid, SyncState.Running(SyncStage.LIVE, it)) }
        val movies = Batcher<MovieEntity>(db.movies()::upsert) { }
        val series = Batcher<SeriesEntity>(db.series()::upsert) { }
        val episodes = Batcher<EpisodeEntity>(db.episodes()::upsert) { }

        var guideUrls: List<String> = emptyList()
        val o = options.load()
        val withLive = o.includeLive(pid)
        val withVod = o.includeVod(pid)
        withContext(Dispatchers.IO) { open() }.use { lines ->
            val m3u = M3uReader(lines.readLine)
            while (true) {
                val entry = withContext(Dispatchers.IO) { m3u.next() } ?: break
                val group = entry.group ?: CategoryIds.UNCATEGORIZED
                val kind = M3uClassifier.classify(entry)
                if (kind == M3uKind.LIVE && !withLive || kind != M3uKind.LIVE && !withVod) continue // left out by the playlist's include options
                when (kind) {
                    M3uKind.LIVE -> {
                        if (group !in liveGroups) liveGroups[group] = liveGroups.size
                        live.add(
                            ChannelEntity(
                                playlistId = pid, id = stableId("live", entry.title, entry.url), name = entry.title,
                                logo = entry.logo, categoryId = group, number = live.count + 1,
                                epgChannelId = entry.tvgId, catchupDays = entry.catchupDays, directUrl = stored(entry),
                                sortOrder = live.count, generation = generation,
                            ),
                        )
                    }
                    M3uKind.MOVIE -> {
                        if (group !in movieGroups) movieGroups[group] = movieGroups.size
                        movies.add(
                            MovieEntity(
                                playlistId = pid, id = stableId("movie", entry.title, entry.url), name = entry.title,
                                poster = entry.logo, categoryId = group, rating = null,
                                containerExtension = M3uClassifier.extension(entry.url), addedAt = null,
                                directUrl = stored(entry), sortOrder = movies.count, generation = generation,
                            ),
                        )
                    }
                    M3uKind.EPISODE -> {
                        val ref = M3uClassifier.episodeRef(entry.title)
                        val seriesName = ref?.seriesName ?: entry.group ?: entry.title
                        val seriesId = stableId("series", seriesName.lowercase(), "")
                        if (seriesId !in seriesSeen) {
                            if (group !in seriesGroups) seriesGroups[group] = seriesGroups.size
                            seriesSeen[seriesId] = 0
                            series.add(
                                SeriesEntity(
                                    playlistId = pid, id = seriesId, name = seriesName, cover = entry.logo,
                                    categoryId = group, plot = null, rating = null, genre = null, releaseDate = null,
                                    sortOrder = series.count, generation = generation,
                                ),
                            )
                        }
                        val running = (seriesSeen[seriesId] ?: 0) + 1
                        seriesSeen[seriesId] = running
                        episodes.add(
                            EpisodeEntity(
                                playlistId = pid, id = stableId("episode", entry.title, entry.url), seriesId = seriesId,
                                season = ref?.season ?: 1, number = ref?.episode ?: running,
                                title = top.iptv18.streams.core.model.EpisodeTitles.clean(entry.title, seriesName, ref?.episode ?: running),
                                containerExtension = M3uClassifier.extension(entry.url), plot = null, image = entry.logo,
                                durationSecs = entry.durationSecs.takeIf { it > 0 }, directUrl = stored(entry),
                                generation = generation,
                            ),
                        )
                    }
                }
            }
            if (m3u.entries == 0) throw UserFacingException("No channels or videos were found in this playlist.")
            guideUrls = m3u.guideUrls
        }
        live.flush(); movies.flush(); series.flush(); episodes.flush()

        set(pid, SyncState.Running(SyncStage.FINISHING, live.count + movies.count + series.count))
        saveCategories(pid, ContentKind.LIVE, generation, liveGroups.keys.map { it to groupName(it) })
        saveCategories(pid, ContentKind.MOVIE, generation, movieGroups.keys.map { it to groupName(it) })
        saveCategories(pid, ContentKind.SERIES, generation, seriesGroups.keys.map { it to groupName(it) })
        db.channels().deleteStale(pid, generation)
        db.movies().deleteStale(pid, generation)
        db.series().deleteStale(pid, generation)
        db.episodes().deleteStaleM3u(pid, generation)
        db.playlists().updateSyncInfo(pid, nowMs(), null, null, null, null)
        epg.registerProviderSources(pid, guideUrls)
        return SyncCounts(live.count, movies.count, series.count)
    }

    /**
     * The time zone catch-up start times are written in. The server's own clock (`time_now`, its local time) is
     * compared with this device's clock to get its UTC offset; that is used when the reported `timezone` is
     * missing, unknown or does not match the clock (otherwise catch-up asks for the wrong time and some servers
     * then play the live stream).
     */
    private fun catchupTimezone(reported: String?, timeNow: String?): String? {
        // A reported id that is a real zone counts only when its offset matches the server's clock.
        val serverLocal = timeNow?.let { parseDateTime(it, "yyyy-MM-dd HH:mm:ss", "UTC") } ?: return reported
        val now = nowMs()
        // Offset of the server's local time from UTC, rounded to a quarter of an hour.
        val quarter = 15 * 60_000L
        val offset = ((serverLocal - now).toDouble() / quarter).roundToLong() * quarter
        if (kotlin.math.abs(offset) > 14 * 3_600_000L) return reported
        val namedOffset = reported?.takeIf { it.isNotBlank() }?.let { timeZoneOffsetMs(it, now) }
        if (namedOffset != null && namedOffset.toLong() == offset) return reported
        val minutes = kotlin.math.abs(offset / 60_000L)
        return "GMT" + (if (offset < 0) "-" else "+") + (minutes / 60).toString().padStart(2, '0') + ":" + (minutes % 60).toString().padStart(2, '0')
    }

    companion object {
        /** Stored instead of a stream address: the portal command, turned into a link when played. */
        const val STALKER_PREFIX = "stalker:"

        /** Movie group names that suggest shows (Stalker portals that list shows with the movies). */
        private val SHOW_GROUP_NAME = Regex("seri|show|season|drama|episod|novela|anime|\\btv\\b|web", RegexOption.IGNORE_CASE)
        /** Stalker episode: "stalker-ep:<episode>|<season command>". */
        const val STALKER_EPISODE_PREFIX = "stalker-ep:"

        /** Stalker (Ministra 5) episode, played through its own files: "stalker-show:<show>|<season>|<episode>". */
        const val STALKER_SHOW_PREFIX = "stalker-show:"
    }

    private fun groupName(group: String) = if (group == CategoryIds.UNCATEGORIZED) "Other" else group

    private suspend fun saveCategories(pid: Long, kind: ContentKind, generation: Long, items: List<Pair<String, String>>) {
        db.categories().upsert(
            items.mapIndexed { index, (id, name) ->
                CategoryEntity(pid, kind.name, id, name, sortOrder = index, generation = generation)
            },
        )
        db.categories().deleteStale(pid, kind.name, generation)
        // Manage groups: remember every group; groups new since the last sync start hidden when
        // "Show newly added groups" is off (never on the very first import).
        val prefs = db.categoryPrefs().list(pid, kind.name)
        val known = prefs.mapTo(HashSet()) { it.categoryId }
        val hideNew = prefs.isNotEmpty() && !options.options.value.showNewGroups(pid, kind.name)
        var next = (prefs.maxOfOrNull { it.position } ?: -1) + 1
        val fresh = items.filter { it.first !in known }.map { (id, _) -> CategoryPrefEntity(pid, kind.name, id, hidden = hideNew, position = next++) }
        if (fresh.isNotEmpty()) db.categoryPrefs().insertNew(fresh)
    }

    /** 64-bit stable id so favourites and progress survive re-syncs (query strings/tokens are ignored). */
    private fun stableId(kind: String, title: String, url: String): String {
        return digestHex("SHA-256", "$kind|$title|${url.substringBefore('?')}").take(16)
    }

    /** Buffers rows and writes them in batches of [size]. */
    private class Batcher<T>(
        private val write: suspend (List<T>) -> Unit,
        private val size: Int = 500,
        private val onProgress: (Int) -> Unit,
    ) {
        private val buffer = ArrayList<T>(size)
        var count = 0
            private set

        suspend fun add(item: T) {
            buffer += item
            count++
            if (buffer.size >= size) flush()
        }

        suspend fun flush() {
            if (buffer.isEmpty()) return
            write(ArrayList(buffer))
            buffer.clear()
            onProgress(count)
        }
    }
}
