package top.iptv18.streams.core.data

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import top.iptv18.streams.core.database.CategoryPrefEntity
import top.iptv18.streams.core.database.EpisodeEntity
import top.iptv18.streams.core.database.FavoriteEntity
import top.iptv18.streams.core.database.StreamsDatabase
import top.iptv18.streams.core.database.toModel
import top.iptv18.streams.core.model.Category
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.ContinueItem
import top.iptv18.streams.core.model.Movie
import top.iptv18.streams.core.model.MovieDetails
import top.iptv18.streams.core.model.Series
import top.iptv18.streams.core.model.SeriesDetails
import top.iptv18.streams.core.model.WatchProgress

/** A group in Manage groups. [position] is its place in the manual order. */
data class ManagedGroup(val category: Category, val hidden: Boolean, val position: Int)

data class SearchResults(val channels: List<Channel>, val movies: List<Movie>, val series: List<Series>) {
    val isEmpty: Boolean get() = channels.isEmpty() && movies.isEmpty() && series.isEmpty()
}

/** Read access to a synced catalogue plus favourites and watch progress. */
class CatalogRepository(
    private val db: StreamsDatabase,
    private val playlists: PlaylistRepository,
    private val xtream: top.iptv18.streams.source.xtream.XtreamClient,
    private val options: OptionsRepository,
    /** Stalker portals: loads a movies / shows group when it is opened. */
    private val stalkerVod: top.iptv18.streams.core.data.stalker.StalkerVod? = null,
) {
    private val pagingConfig = PagingConfig(pageSize = 60, prefetchDistance = 30, enablePlaceholders = false)

    /** The groups shown in the app: hidden ones left out, in the order chosen in Manage groups. */
    fun categories(playlistId: Long, kind: ContentKind): Flow<List<Category>> =
        managedGroups(playlistId, kind).map { list -> list.filterNot { it.hidden }.map { it.category } }
            // Stalker portals that list shows with the movies: put each movie group where its titles belong (once).
            .onStart { if (kind == ContentKind.MOVIE || kind == ContentKind.SERIES) stalkerVod?.sortGroups(playlistId) }

    /** Every group, hidden or not (parental locks). */
    fun allCategories(playlistId: Long, kind: ContentKind): Flow<List<Category>> =
        db.categories().observe(playlistId, kind.name).map { list -> list.map { it.toModel() } }

    /** Settings › Playlists › Manage groups: every group with its visibility, in the current sort order. */
    fun managedGroups(playlistId: Long, kind: ContentKind): Flow<List<ManagedGroup>> = combine(
        db.categories().observe(playlistId, kind.name),
        db.categoryPrefs().observe(playlistId, kind.name),
        options.options.map { it.groupSort(playlistId, kind.name) }.distinctUntilChanged(),
    ) { cats, prefs, sort ->
        val byId = prefs.associateBy { it.categoryId }
        val groups = cats.map { c -> ManagedGroup(c.toModel(), byId[c.id]?.hidden == true, byId[c.id]?.position ?: (100_000 + c.sortOrder)) }
        when (sort) {
            GroupSort.NAME -> groups.sortedBy { it.category.name.lowercase() }
            GroupSort.MANUAL -> groups.sortedBy { it.position }
            else -> groups
        }
    }

    suspend fun setGroupHidden(playlistId: Long, kind: ContentKind, categoryId: String, hidden: Boolean) {
        ensureGroupPrefs(playlistId, kind)
        db.categoryPrefs().setHidden(playlistId, kind.name, categoryId, hidden)
    }

    suspend fun setAllGroupsHidden(playlistId: Long, kind: ContentKind, hidden: Boolean) {
        ensureGroupPrefs(playlistId, kind)
        db.categoryPrefs().setAllHidden(playlistId, kind.name, hidden)
    }

    /** Manual order: saves [categoryIds] (top first) as the groups' order in one write; hidden groups stay hidden. */
    suspend fun saveGroupOrder(playlistId: Long, kind: ContentKind, categoryIds: List<String>) {
        ensureGroupPrefs(playlistId, kind)
        val hidden = db.categoryPrefs().list(playlistId, kind.name).associate { it.categoryId to it.hidden }
        db.categoryPrefs().upsert(categoryIds.mapIndexed { i, id -> CategoryPrefEntity(playlistId, kind.name, id, hidden[id] == true, i) })
    }

    /** Rows for groups imported before Manage groups existed. */
    private suspend fun ensureGroupPrefs(playlistId: Long, kind: ContentKind) {
        val cats = db.categories().list(playlistId, kind.name)
        db.categoryPrefs().insertNew(cats.map { CategoryPrefEntity(playlistId, kind.name, it.id, hidden = false, position = it.sortOrder) })
    }

    /** [includeLocked]: false hides parental-locked categories from All/Favourites/Recent. */
    /** Settings › Appearance › TV guide › Channel names editor: the user's own name for a channel. */
    private fun Channel.renamed(): Channel =
        (options.options.value.raw[Opt.P_CHANNEL_NAME + playlistId + "_" + id] as? String)?.takeIf { it.isNotBlank() }?.let { copy(name = it) } ?: this

    suspend fun renameChannel(playlistId: Long, channelId: String, name: String) {
        options.set(Opt.P_CHANNEL_NAME + playlistId + "_" + channelId, name.trim())
    }

    fun channels(playlistId: Long, categoryId: String, includeLocked: Boolean): Flow<PagingData<Channel>> = Pager(pagingConfig) {
        val dao = db.channels()
        when (categoryId) {
            CategoryIds.ALL -> dao.pageAll(playlistId, includeLocked)
            CategoryIds.FAVORITES -> dao.pageFavorites(playlistId, includeLocked)
            CategoryIds.ALL_FAVORITES -> db.allPlaylists().pageFavouriteChannels(includeLocked)
            // Settings › Appearance › Player › History › History day count.
            CategoryIds.RECENT -> dao.pageRecent(playlistId, includeLocked, nowMs() - options.options.value.int(Opt.HISTORY_DAYS).coerceAtLeast(1) * 86_400_000L)
            else -> dao.pageByCategory(playlistId, categoryId)
        }
    }.flow.map { page -> page.map { it.toModel().renamed() } }

    @OptIn(androidx.paging.ExperimentalPagingApi::class)
    fun movies(playlistId: Long, categoryId: String, includeLocked: Boolean): Flow<PagingData<Movie>> = Pager(
        pagingConfig,
        // Stalker portals: the group loads from the portal as it is scrolled (nothing is cut).
        remoteMediator = stalkerVod?.mediator(playlistId, ContentKind.MOVIE, categoryId),
    ) {
        val dao = db.movies()
        when (categoryId) {
            CategoryIds.ALL -> dao.pageAll(playlistId, includeLocked)
            CategoryIds.FAVORITES -> dao.pageFavorites(playlistId, includeLocked)
            CategoryIds.MYLIST -> dao.pageSaved(playlistId, listKind(ContentKind.MOVIE), includeLocked)
            CategoryIds.ALL_FAVORITES -> db.allPlaylists().pageMovies(ContentKind.MOVIE.name, includeLocked)
            CategoryIds.RECENT -> dao.pageRecent(playlistId, includeLocked)
            else -> dao.pageByCategory(playlistId, categoryId)
        }
    }.flow.map { page -> page.map { it.toModel() } }

    @OptIn(androidx.paging.ExperimentalPagingApi::class)
    fun series(playlistId: Long, categoryId: String, includeLocked: Boolean): Flow<PagingData<Series>> = Pager(
        pagingConfig,
        remoteMediator = stalkerVod?.mediator(playlistId, ContentKind.SERIES, categoryId),
    ) {
        val dao = db.series()
        when (categoryId) {
            CategoryIds.ALL -> dao.pageAll(playlistId, includeLocked)
            CategoryIds.FAVORITES -> dao.pageFavorites(playlistId, includeLocked)
            CategoryIds.MYLIST -> dao.pageSaved(playlistId, listKind(ContentKind.SERIES), includeLocked)
            CategoryIds.ALL_FAVORITES -> db.allPlaylists().pageSeries(ContentKind.SERIES.name, includeLocked)
            CategoryIds.RECENT -> dao.pageRecent(playlistId, includeLocked)
            else -> dao.pageByCategory(playlistId, categoryId)
        }
    }.flow.map { page -> page.map { it.toModel() } }

    /** Channels whose provider keeps an archive (catch-up). */
    suspend fun catchupChannels(playlistId: Long, includeLocked: Boolean): List<Channel> =
        db.channels().listCatchup(playlistId, includeLocked).map { it.toModel().renamed() }

    /** Channels for the guide grid (capped, not paged). */
    suspend fun guideChannels(playlistId: Long, categoryId: String, includeLocked: Boolean, limit: Int = 300): List<Channel> {
        val dao = db.channels()
        val rows = when (categoryId) {
            CategoryIds.ALL, CategoryIds.RECENT -> dao.listAll(playlistId, includeLocked, limit)
            CategoryIds.FAVORITES -> dao.listFavorites(playlistId, includeLocked, limit)
            CategoryIds.ALL_FAVORITES -> db.allPlaylists().favouriteChannels(includeLocked, limit)
            else -> dao.listByCategory(playlistId, categoryId, limit)
        }
        val channels = rows.map { it.toModel().renamed() }
        // Settings › Appearance › TV guide › Channels sorting (also used by the player's channel list and zapping).
        return when (options.options.value.guideSort) {
            ChannelSort.NUMBER -> channels.sortedWith(compareBy(nullsLast()) { it.number })
            ChannelSort.NAME -> channels.sortedBy { it.name.lowercase() }
            ChannelSort.MANUAL -> {
                // Reorder channels: saved positions first; channels without one keep their place after them.
                val positions = db.channelOrder().list(playlistId, categoryId).associate { it.channelId to it.position }
                if (positions.isEmpty()) channels else channels.withIndex().sortedBy { (i, c) -> positions[c.id] ?: (100_000 + i) }.map { it.value }
            }
            ChannelSort.PLAYLIST -> channels
        }
    }

    /** Saves the order of a group's channels (TV guide › Reorder channels). */
    suspend fun saveChannelOrder(playlistId: Long, groupId: String, channelIds: List<String>) {
        db.channelOrder().replace(playlistId, groupId, channelIds.mapIndexed { i, id -> top.iptv18.streams.core.database.ChannelOrderEntity(playlistId, groupId, id, i) })
    }

    fun latestMovies(playlistId: Long, includeLocked: Boolean, limit: Int = 12): Flow<List<Movie>> =
        db.movies().observeLatest(playlistId, includeLocked, limit).map { rows -> rows.map { it.toModel() } }

    fun topRatedSeries(playlistId: Long, includeLocked: Boolean, limit: Int = 12): Flow<List<Series>> =
        db.series().observeTopRated(playlistId, includeLocked, limit).map { rows -> rows.map { it.toModel() } }

    fun continueWatching(playlistId: Long, includeLocked: Boolean, limit: Int = 15): Flow<List<ContinueItem>> =
        db.userData().observeContinueWatching(playlistId, includeLocked, limit).map { rows ->
            rows.mapNotNull { p ->
                val kind = runCatching { ContentKind.valueOf(p.kind) }.getOrNull() ?: return@mapNotNull null
                ContinueItem(p.playlistId, kind, p.itemId, p.parentId, p.title, p.image, p.positionMs, p.durationMs)
            }
        }

    suspend fun counts(playlistId: Long): Triple<Int, Int, Int> =
        Triple(db.channels().count(playlistId), db.movies().count(playlistId), db.series().count(playlistId))

    suspend fun search(playlistId: Long, query: String, includeLocked: Boolean, limit: Int = 40): SearchResults {
        val q = query.trim().replace("%", "").replace("_", "\\_")
        if (q.length < 2) return SearchResults(emptyList(), emptyList(), emptyList())
        // Stalker portals: titles not loaded yet are asked from the portal first (a few seconds at most).
        if (stalkerVod != null && playlists.source(playlistId) is PlaylistSource.Stalker) {
            kotlinx.coroutines.withTimeoutOrNull(6_000) { runCatching { stalkerVod.search(playlistId, query) } }
        }
        return SearchResults(
            channels = db.channels().search(playlistId, q, limit, includeLocked).map { it.toModel().renamed() },
            movies = db.movies().search(playlistId, q, limit, includeLocked).map { it.toModel() },
            series = db.series().search(playlistId, q, limit, includeLocked).map { it.toModel() },
        )
    }

    suspend fun channel(playlistId: Long, id: String): Channel? = db.channels().get(playlistId, id)?.toModel()?.renamed()

    /** The channel with this number in the playlist (typed on the remote's number keys). */
    suspend fun channelByNumber(playlistId: Long, number: Int, includeLocked: Boolean): Channel? =
        db.channels().byNumber(playlistId, number, includeLocked)?.toModel()?.renamed()

    /** Movie with extra details from the server (Xtream). M3U movies only have what the playlist provided. */
    suspend fun movieDetails(playlistId: Long, movieId: String): MovieDetails? {
        val movie = db.movies().get(playlistId, movieId)?.toModel() ?: return null
        val source = playlists.source(playlistId)
        if (source !is PlaylistSource.Xtream) {
            return MovieDetails(movie, null, null, null, null, null, null, null)
        }
        val info = runCatching { xtream.vodInfo(source.credentials, movieId) }.getOrNull()
        return MovieDetails(
            movie = movie.copy(
                rating = movie.rating ?: info?.rating,
                containerExtension = movie.containerExtension ?: info?.containerExtension,
            ),
            plot = info?.plot,
            genre = info?.genre,
            director = info?.director,
            cast = info?.cast,
            releaseDate = info?.releaseDate,
            durationSecs = info?.durationSecs,
            backdrop = info?.backdrop,
        )
    }

    /** Cached series details; call [refreshSeries] to (re)load episodes from an Xtream server. */
    fun seriesDetails(playlistId: Long, seriesId: String): Flow<SeriesDetails?> =
        combine(
            db.episodes().observeForSeries(playlistId, seriesId),
            kotlinx.coroutines.flow.flow { emit(db.series().get(playlistId, seriesId)) },
        ) { episodes, series ->
            series?.let {
                SeriesDetails(
                    series = it.toModel(),
                    seasons = episodes.map { e -> e.season }.distinct().sorted(),
                    episodes = episodes.map { e -> e.toModel() },
                    backdrop = null,
                )
            }
        }

    /** Loads the episode list from the server and caches it. Returns the backdrop/plot details if any. */
    suspend fun refreshSeries(playlistId: Long, seriesId: String): SeriesExtras? {
        val any = playlists.source(playlistId)
        if (any is PlaylistSource.Stalker) {
            stalkerVod?.loadEpisodes(playlistId, seriesId)
            val s = db.series().get(playlistId, seriesId)
            return SeriesExtras(plot = s?.plot, genre = s?.genre, backdrop = null)
        }
        val source = any as? PlaylistSource.Xtream ?: return null
        val info = xtream.seriesInfo(source.credentials, seriesId)
        val generation = nowMs()
        val seriesName = db.series().get(playlistId, seriesId)?.name
        db.episodes().upsert(
            info.episodes.map { e ->
                EpisodeEntity(
                    playlistId = playlistId, id = e.id, seriesId = seriesId, season = e.season, number = e.episodeNumber,
                    title = top.iptv18.streams.core.model.EpisodeTitles.clean(e.title, seriesName, e.episodeNumber), containerExtension = e.containerExtension, plot = e.plot, image = e.image,
                    durationSecs = e.durationSecs, directUrl = null, generation = generation,
                )
            },
        )
        db.episodes().deleteStaleForSeries(playlistId, seriesId, generation)
        return SeriesExtras(plot = info.plot, genre = info.genre, backdrop = info.backdrop)
    }

    data class SeriesExtras(val plot: String?, val genre: String?, val backdrop: String?)

    // --- favourites & progress -------------------------------------------------------------------

    fun isFavorite(playlistId: Long, kind: ContentKind, itemId: String): Flow<Boolean> =
        db.userData().observeIsFavorite(playlistId, kind.name, itemId)

    suspend fun toggleFavorite(playlistId: Long, kind: ContentKind, itemId: String) {
        val dao = db.userData()
        if (dao.isFavorite(playlistId, kind.name, itemId)) {
            dao.deleteFavorite(playlistId, kind.name, itemId)
        } else {
            dao.upsertFavorite(FavoriteEntity(playlistId, kind.name, itemId, nowMs()))
        }
    }

    /** "My list" for movies and shows: kept in the favourite table under its own kind. */
    private fun listKind(kind: ContentKind) = "LIST_" + kind.name

    /** My list across all playlists: favourite channels, and movies and shows saved to My list. */
    fun allListChannels(includeLocked: Boolean): Flow<List<Channel>> =
        db.allPlaylists().observeFavouriteChannels(includeLocked).map { list -> list.map { it.toModel().renamed() } }

    fun allListMovies(includeLocked: Boolean): Flow<List<Movie>> =
        db.allPlaylists().observeMovies(listKind(ContentKind.MOVIE), includeLocked).map { list -> list.map { it.toModel() } }

    fun allListSeries(includeLocked: Boolean): Flow<List<Series>> =
        db.allPlaylists().observeSeries(listKind(ContentKind.SERIES), includeLocked).map { list -> list.map { it.toModel() } }

    /** Changes whenever a favourite or My list entry is added or removed in any playlist. */
    fun favouriteChanges(): Flow<Int> = db.allPlaylists().observeFavouriteCount()

    /** My list screen: favourite channels and the movies and shows saved to My list. */
    fun myListChannels(playlistId: Long, includeLocked: Boolean): Flow<List<Channel>> =
        db.channels().observeFavorites(playlistId, includeLocked).map { list -> list.map { it.toModel().renamed() } }

    fun myListMovies(playlistId: Long, includeLocked: Boolean): Flow<List<Movie>> =
        db.movies().observeSaved(playlistId, listKind(ContentKind.MOVIE), includeLocked).map { list -> list.map { it.toModel() } }

    fun myListSeries(playlistId: Long, includeLocked: Boolean): Flow<List<Series>> =
        db.series().observeSaved(playlistId, listKind(ContentKind.SERIES), includeLocked).map { list -> list.map { it.toModel() } }

    fun listIds(playlistId: Long, kind: ContentKind): Flow<Set<String>> =
        db.userData().observeFavoriteIds(playlistId, listKind(kind)).map { it.toSet() }

    suspend fun toggleList(playlistId: Long, kind: ContentKind, itemId: String) {
        val dao = db.userData()
        val k = listKind(kind)
        if (dao.isFavorite(playlistId, k, itemId)) dao.deleteFavorite(playlistId, k, itemId)
        else dao.upsertFavorite(FavoriteEntity(playlistId, k, itemId, nowMs()))
    }

    fun favoriteIds(playlistId: Long, kind: ContentKind): Flow<Set<String>> =
        db.userData().observeFavoriteIds(playlistId, kind.name).map { it.toSet() }

    /** Long press › Remove from Continue watching: forgets where a movie (or every episode of a show) was stopped. */
    suspend fun removeFromContinue(playlistId: Long, kind: ContentKind, itemId: String) {
        val dao = db.userData()
        if (kind == ContentKind.SERIES) dao.deleteSeriesProgress(playlistId, itemId)
        else dao.deleteItemProgress(playlistId, kind.name, itemId)
    }

    fun progress(playlistId: Long, kind: ContentKind, itemId: String): Flow<WatchProgress?> =
        db.userData().observeProgress(playlistId, kind.name, itemId).map { it?.toModel() }

    fun episodeProgress(playlistId: Long, seriesId: String): Flow<Map<String, WatchProgress>> =
        db.userData().observeEpisodeProgress(playlistId, seriesId).map { list -> list.associate { it.itemId to it.toModel() } }
}
