package top.iptv18.streams.core.data.stalker

import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import top.iptv18.streams.core.data.PlaylistRepository
import top.iptv18.streams.core.data.PlaylistSource
import top.iptv18.streams.core.data.SyncManager
import top.iptv18.streams.core.database.CategoryEntity
import top.iptv18.streams.core.database.CategoryPrefEntity
import top.iptv18.streams.core.database.EpisodeEntity
import top.iptv18.streams.core.database.MovieEntity
import top.iptv18.streams.core.database.SeriesEntity
import top.iptv18.streams.core.database.StreamsDatabase
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.data.concurrentMapOf
import top.iptv18.streams.core.data.concurrentSetOf
import top.iptv18.streams.core.data.getOrPutConcurrent
import top.iptv18.streams.core.data.nowMs

/**
 * Movies and shows of Stalker portals. Portals list them 14 at a time, so nothing is cut and nothing is downloaded
 * up front: a group loads its first pages when it is opened and the next ones as the list is scrolled
 * ([mediator]); search also asks the portal ([search]).
 *
 * Some portals (Ministra 5) have no separate shows section: shows are listed with the movies and marked as series.
 * They are kept as shows (in Series, in the same group) and left out of Movies; [sortGroups] puts each movie group
 * where its content belongs (shows-only groups leave Movies, movies-only groups leave Series).
 */
class StalkerVod(
    private val db: StreamsDatabase,
    private val playlists: PlaylistRepository,
    private val client: StalkerClient,
    private val scope: CoroutineScope,
) {
    /** Where each group's loading has got to ("playlist/kind/group"). */
    private class Cursor(var type: String) {
        var nextPage = 1
        var total = Int.MAX_VALUE
        var seen = 0
        var movieIndex = 0
        var showIndex = 0
        var done = false
        var loadedAt = 0L
    }

    private val cursors = concurrentMapOf<String, Cursor>()
    private val locks = concurrentMapOf<String, Mutex>()

    /** Playlists whose portal answered that it has no shows section. */
    private val noShowsSection = concurrentSetOf<Long>()

    private suspend fun accountOf(playlistId: Long): StalkerAccount? =
        (runCatching { playlists.source(playlistId) }.getOrNull() as? PlaylistSource.Stalker)?.account

    private fun loadable(kind: ContentKind, categoryId: String) =
        (kind == ContentKind.MOVIE || kind == ContentKind.SERIES) &&
            categoryId != CategoryIds.FAVORITES && categoryId != CategoryIds.RECENT && categoryId != CategoryIds.MYLIST && categoryId != CategoryIds.ALL_FAVORITES

    /** Paging hook for a movies / shows group: loads from the portal when the list opens and as it is scrolled. */
    @OptIn(ExperimentalPagingApi::class)
    fun <T : Any> mediator(playlistId: Long, kind: ContentKind, categoryId: String): RemoteMediator<Int, T> = object : RemoteMediator<Int, T>() {
        override suspend fun initialize(): InitializeAction {
            val cursor = cursors["$playlistId/$kind/$categoryId"]
            val fresh = cursor != null && nowMs() - cursor.loadedAt < REFRESH_MS
            return if (fresh || !loadable(kind, categoryId)) InitializeAction.SKIP_INITIAL_REFRESH else InitializeAction.LAUNCH_INITIAL_REFRESH
        }

        override suspend fun load(loadType: LoadType, state: PagingState<Int, T>): MediatorResult = when (loadType) {
            LoadType.PREPEND -> MediatorResult.Success(endOfPaginationReached = true)
            else -> try {
                val end = loadMore(playlistId, kind, categoryId, restart = loadType == LoadType.REFRESH)
                // Stay ahead of fast scrolling: the next titles load in the background before the list gets there.
                if (!end) scope.launch(Dispatchers.IO) { runCatching { loadMore(playlistId, kind, categoryId, restart = false) } }
                MediatorResult.Success(endOfPaginationReached = end)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // A failed load (slow or busy portal) must not end the list: the next scroll tries again.
                MediatorResult.Success(endOfPaginationReached = false)
            }
        }
    }

    /**
     * Loads the next titles of a group (about [BATCH] of the kind shown, stopping at the end of the group). Returns
     * true when the group has no more pages. Does nothing (true) for other playlist types.
     */
    suspend fun loadMore(playlistId: Long, kind: ContentKind, categoryId: String, restart: Boolean): Boolean {
        if (!loadable(kind, categoryId)) return true
        val account = accountOf(playlistId) ?: return true
        val key = "$playlistId/$kind/$categoryId"
        return locks.getOrPutConcurrent(key) { Mutex() }.withLock {
            val cursor = cursors[key]?.takeUnless { restart } ?: Cursor(if (kind == ContentKind.MOVIE || playlistId in noShowsSection) "vod" else "series").also { cursors[key] = it }
            if (cursor.done) return@withLock true
            val portalCategory = if (categoryId == CategoryIds.ALL) "*" else categoryId
            val generation = nowMs()
            var found = 0
            var pages = 0
            var emptyInARow = 0
            while (found < BATCH && pages < MAX_PAGES_PER_LOAD) {
                var result = client.vodPage(account, cursor.type, portalCategory, cursor.nextPage)
                if (!result.supported && cursor.type == "series") {
                    // No shows section: the shows are among the movies.
                    noShowsSection += playlistId
                    cursor.type = "vod"
                    result = client.vodPage(account, cursor.type, portalCategory, cursor.nextPage)
                }
                pages++
                if (result.items.isEmpty()) {
                    val knownMore = cursor.total != Int.MAX_VALUE && cursor.seen < cursor.total
                    if (!knownMore) {
                        cursor.done = true
                        break
                    }
                    // An empty page before the group's end (a busy portal): try it once more, then go on past it.
                    kotlinx.coroutines.delay(700)
                    result = client.vodPage(account, cursor.type, portalCategory, cursor.nextPage)
                    if (result.items.isEmpty()) {
                        cursor.nextPage++
                        if (++emptyInARow >= 3) break // stop this load; the next scroll goes on from here
                        continue
                    }
                }
                emptyInARow = 0
                cursor.total = result.totalItems
                cursor.seen += result.items.size
                cursor.nextPage++
                val (movies, shows) = store(playlistId, categoryId, result.items, cursor, generation, cursor.type)
                found += if (kind == ContentKind.MOVIE) movies else shows
                if (cursor.seen >= cursor.total) {
                    cursor.done = true
                    break
                }
            }
            cursor.loadedAt = nowMs()
            cursor.done
        }
    }

    /** Writes a page: movies to Movies, shows to Series (in the group they came from). Returns (movies, shows). */
    private suspend fun store(playlistId: Long, categoryId: String, items: List<StalkerVodItem>, cursor: Cursor?, generation: Long, type: String): Pair<Int, Int> {
        val (shows, movies) = items.partition { it.isSeries }
        fun groupOf(v: StalkerVodItem) = if (categoryId == CategoryIds.ALL || categoryId == SEARCH) v.categoryId ?: CategoryIds.UNCATEGORIZED else categoryId
        // Titles found by search keep their place in their groups (they only fill in what was not loaded yet).
        val keepMovies = if (cursor == null) db.movies().existingIds(playlistId, movies.map { it.id }).toSet() else emptySet()
        val keepShows = if (cursor == null) db.series().existingIds(playlistId, shows.map { it.id }).toSet() else emptySet()
        val newMovies = movies.filterNot { it.id in keepMovies }
        val newShows = shows.filterNot { it.id in keepShows }
        if (newMovies.isNotEmpty()) {
            db.movies().upsert(newMovies.map { v ->
                MovieEntity(
                    playlistId = playlistId, id = v.id, name = v.name, poster = v.poster, categoryId = groupOf(v),
                    rating = v.rating, containerExtension = null, addedAt = v.addedAtMs,
                    directUrl = v.cmd?.let { SyncManager.STALKER_PREFIX + it },
                    sortOrder = cursor?.let { it.movieIndex++ } ?: LATE_ORDER, generation = generation,
                )
            })
        }
        if (newShows.isNotEmpty()) {
            db.series().upsert(newShows.map { v ->
                SeriesEntity(
                    playlistId = playlistId, id = v.id, name = v.name, cover = v.poster, categoryId = groupOf(v),
                    plot = v.description, rating = v.rating, genre = null, releaseDate = v.year,
                    sortOrder = cursor?.let { it.showIndex++ } ?: LATE_ORDER, generation = generation,
                )
            })
        }
        if (shows.isNotEmpty() && type == "vod") {
            // A show listed as a movie is not a movie; its group also belongs in Series.
            db.movies().deleteByIds(playlistId, shows.map { it.id })
            addShowGroups(playlistId, shows.map(::groupOf).toSet())
        }
        return movies.size to shows.size
    }

    /** Shows found in movie groups: those groups also appear in Series (once, keeping the user's group settings). */
    private suspend fun addShowGroups(playlistId: Long, groupIds: Set<String>) {
        val wanted = groupIds - CategoryIds.UNCATEGORIZED
        if (wanted.isEmpty()) return
        val existing = db.categories().list(playlistId, ContentKind.SERIES.name).mapTo(HashSet()) { it.id }
        val missing = wanted - existing
        if (missing.isEmpty()) return
        val movieGroups = db.categories().list(playlistId, ContentKind.MOVIE.name).associateBy { it.id }
        val add = missing.mapNotNull { movieGroups[it] }
        if (add.isEmpty()) return
        db.categories().upsert(add.map { CategoryEntity(playlistId, ContentKind.SERIES.name, it.id, it.name, it.sortOrder, it.generation) })
        val prefs = db.categoryPrefs().list(playlistId, ContentKind.SERIES.name)
        var next = (prefs.maxOfOrNull { it.position } ?: -1) + 1
        db.categoryPrefs().insertNew(add.map { CategoryPrefEntity(playlistId, ContentKind.SERIES.name, it.id, hidden = false, position = next++) })
    }

    // --- groups ----------------------------------------------------------------------------------

    private val sorted = concurrentSetOf<Long>()

    /**
     * Portals without a shows section: looks at the first page of every movie group once (four at a time, in the
     * background) and puts the group where its titles belong. Shows-only groups leave Movies; groups without shows
     * leave Series. The titles found fill the lists at the same time.
     */
    fun sortGroups(playlistId: Long) {
        if (!sorted.add(playlistId)) return
        scope.launch(Dispatchers.IO) {
            val account = accountOf(playlistId) ?: return@launch
            if (playlistId !in noShowsSection) {
                val hasShows = runCatching { client.vodPage(account, "series", "*", 1).supported }.getOrDefault(true)
                if (hasShows) return@launch
                noShowsSection += playlistId
            }
            val groups = db.categories().list(playlistId, ContentKind.MOVIE.name)
            val limit = Semaphore(3)
            val generation = nowMs()
            try {
                coroutineScope {
                    groups.map { g ->
                        async {
                            limit.withPermit {
                                val page = runCatching { client.vodPage(account, "vod", g.id, 1) }.getOrNull() ?: return@withPermit
                                if (page.items.isEmpty()) return@withPermit
                                val (movies, shows) = store(playlistId, g.id, page.items, Cursor("vod"), generation, "vod")
                                when {
                                    movies == 0 && shows > 0 ->
                                        db.categories().delete(playlistId, ContentKind.MOVIE.name, g.id)
                                    shows == 0 -> db.categories().delete(playlistId, ContentKind.SERIES.name, g.id)
                                }
                            }
                        }
                    }.awaitAll()
                }
            } catch (e: Exception) {
                sorted.remove(playlistId) // try again next time
            }
        }
    }

    // --- search ----------------------------------------------------------------------------------

    private val searched = concurrentMapOf<String, Long>()

    /** Asks the portal for titles matching [query] (movies and shows) and stores the ones not loaded yet. */
    suspend fun search(playlistId: Long, query: String) {
        val q = query.trim()
        if (q.length < 2) return
        val key = "$playlistId|${q.lowercase()}"
        val now = nowMs()
        if (now - (searched[key] ?: 0L) < REFRESH_MS) return
        val account = accountOf(playlistId) ?: return
        searched[key] = now
        val generation = now
        val types = if (playlistId in noShowsSection) listOf("vod") else listOf("vod", "series")
        for (type in types) {
            for (page in 1..SEARCH_PAGES) {
                val result = runCatching { client.vodPage(account, type, "*", page, search = q) }.getOrNull() ?: break
                if (!result.supported) {
                    if (type == "series") noShowsSection += playlistId
                    break
                }
                if (result.items.isEmpty()) break
                store(playlistId, SEARCH, if (type == "series") result.items.map { it.copy(isSeries = true) } else result.items, null, generation, type)
                if (page * result.pageSize >= result.totalItems) break
            }
        }
    }

    // --- episodes --------------------------------------------------------------------------------

    /** A show's seasons and episodes from the portal. */
    suspend fun loadEpisodes(playlistId: Long, seriesId: String): Boolean {
        val account = accountOf(playlistId) ?: return false
        val generation = nowMs()
        // Ministra 5: seasons, then each season's episodes (an episode plays through its own files).
        val showSeasons = runCatching { client.showSeasons(account, seriesId) }.getOrDefault(emptyList())
        val episodes = if (showSeasons.isNotEmpty()) {
            showSeasons.flatMapIndexed { i, s ->
                val seasonNumber = s.number ?: Regex("\\d+").find(s.name)?.value?.toIntOrNull() ?: (i + 1)
                client.showEpisodes(account, seriesId, s.id).mapIndexed { j, e ->
                    val number = e.number ?: (j + 1)
                    EpisodeEntity(
                        playlistId = playlistId, id = "${s.id}/${e.id}", seriesId = seriesId, season = seasonNumber, number = number,
                        title = e.name.takeIf { it.isNotBlank() } ?: "Episode $number", containerExtension = null, plot = null, image = null,
                        durationSecs = null, directUrl = "${SyncManager.STALKER_SHOW_PREFIX}$seriesId|${s.id}|${e.id}", generation = generation,
                    )
                }
            }
        } else {
            // Older portals: each season lists its episode numbers, played through the season's command.
            val seasons = (if (playlistId in noShowsSection) null else runCatching { client.seasons(account, "series", seriesId) }.getOrNull()?.takeIf { it.isNotEmpty() })
                ?: client.seasons(account, "vod", seriesId)
            seasons.flatMapIndexed { i, s ->
                val seasonNumber = Regex("\\d+").find(s.name)?.value?.toIntOrNull() ?: (i + 1)
                s.episodes.map { n ->
                    EpisodeEntity(
                        playlistId = playlistId, id = "${s.id}#$n", seriesId = seriesId, season = seasonNumber, number = n,
                        title = "Episode $n", containerExtension = null, plot = null, image = null, durationSecs = null,
                        directUrl = "${SyncManager.STALKER_EPISODE_PREFIX}$n|${s.cmd}", generation = generation,
                    )
                }
            }
        }
        db.episodes().upsert(episodes)
        db.episodes().deleteStaleForSeries(playlistId, seriesId, generation)
        return true
    }

    private companion object {
        const val REFRESH_MS = 6 * 3_600_000L
        /** Titles of the kind on screen to add per load (the next load starts as the list nears its end). */
        const val BATCH = 84
        /** Pages read per load at most (shows can be few among the movies of a group). */
        const val MAX_PAGES_PER_LOAD = 40
        const val SEARCH_PAGES = 3
        /** Search results not loaded with their group yet: after the group's own titles. */
        const val LATE_ORDER = 1_000_000
        const val SEARCH = "\u0000search"
    }
}
