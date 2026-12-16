package top.iptv18.streams.core.database

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Parental-control filters. `:includeLocked` is true when no PIN is set or the session is unlocked; otherwise rows in
 * locked categories are excluded from "All", favourites, recents, search and zapping. Requires `:playlistId`.
 */
private const val LIVE_VISIBLE = "(:includeLocked OR c.categoryId IS NULL OR c.categoryId NOT IN " +
    "(SELECT lc.categoryId FROM locked_category lc WHERE lc.playlistId = :playlistId AND lc.kind = 'LIVE'))" +
    " AND (c.categoryId IS NULL OR c.categoryId NOT IN " +
    "(SELECT cp.categoryId FROM category_pref cp WHERE cp.playlistId = :playlistId AND cp.kind = 'LIVE' AND cp.hidden = 1))"
private const val MOVIE_VISIBLE = "(:includeLocked OR m.categoryId IS NULL OR m.categoryId NOT IN " +
    "(SELECT lc.categoryId FROM locked_category lc WHERE lc.playlistId = :playlistId AND lc.kind = 'MOVIE'))" +
    " AND (m.categoryId IS NULL OR m.categoryId NOT IN " +
    "(SELECT cp.categoryId FROM category_pref cp WHERE cp.playlistId = :playlistId AND cp.kind = 'MOVIE' AND cp.hidden = 1))"
private const val SERIES_VISIBLE = "(:includeLocked OR s.categoryId IS NULL OR s.categoryId NOT IN " +
    "(SELECT lc.categoryId FROM locked_category lc WHERE lc.playlistId = :playlistId AND lc.kind = 'SERIES'))" +
    " AND (s.categoryId IS NULL OR s.categoryId NOT IN " +
    "(SELECT cp.categoryId FROM category_pref cp WHERE cp.playlistId = :playlistId AND cp.kind = 'SERIES' AND cp.hidden = 1))"

@Dao
interface ChannelOrderDao {
    @Query("SELECT * FROM channel_order WHERE playlistId = :playlistId AND groupId = :groupId")
    suspend fun list(playlistId: Long, groupId: String): List<ChannelOrderEntity>

    @Query("DELETE FROM channel_order WHERE playlistId = :playlistId AND groupId = :groupId")
    suspend fun clear(playlistId: Long, groupId: String)

    @Upsert
    suspend fun upsert(items: List<ChannelOrderEntity>)

    @Transaction
    suspend fun replace(playlistId: Long, groupId: String, items: List<ChannelOrderEntity>) {
        clear(playlistId, groupId)
        upsert(items)
    }
}

@Dao
interface ReminderDao {
    @Upsert
    suspend fun upsert(item: ReminderEntity)

    @Query("DELETE FROM reminder WHERE playlistId = :playlistId AND channelId = :channelId AND startMs = :startMs")
    suspend fun delete(playlistId: Long, channelId: String, startMs: Long): Int

    @Query("SELECT * FROM reminder WHERE playlistId = :playlistId")
    fun observe(playlistId: Long): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminder WHERE remindAtMs <= :now ORDER BY remindAtMs")
    suspend fun due(now: Long): List<ReminderEntity>

    @Query("SELECT * FROM reminder WHERE playlistId = :playlistId AND channelId = :channelId AND startMs = :startMs")
    suspend fun get(playlistId: Long, channelId: String, startMs: Long): ReminderEntity?

    /** Reminders for programmes that started long ago (missed while the device was off). */
    @Query("DELETE FROM reminder WHERE startMs < :before")
    suspend fun deleteOlderThan(before: Long)
}

/** The same filters for queries across all playlists (the row's own playlist is used). */
private const val LIVE_VISIBLE_ANY = "(:includeLocked OR c.categoryId IS NULL OR c.categoryId NOT IN " +
    "(SELECT lc.categoryId FROM locked_category lc WHERE lc.playlistId = c.playlistId AND lc.kind = 'LIVE'))" +
    " AND (c.categoryId IS NULL OR c.categoryId NOT IN " +
    "(SELECT cp.categoryId FROM category_pref cp WHERE cp.playlistId = c.playlistId AND cp.kind = 'LIVE' AND cp.hidden = 1))"
private const val MOVIE_VISIBLE_ANY = "(:includeLocked OR m.categoryId IS NULL OR m.categoryId NOT IN " +
    "(SELECT lc.categoryId FROM locked_category lc WHERE lc.playlistId = m.playlistId AND lc.kind = 'MOVIE'))" +
    " AND (m.categoryId IS NULL OR m.categoryId NOT IN " +
    "(SELECT cp.categoryId FROM category_pref cp WHERE cp.playlistId = m.playlistId AND cp.kind = 'MOVIE' AND cp.hidden = 1))"
private const val SERIES_VISIBLE_ANY = "(:includeLocked OR s.categoryId IS NULL OR s.categoryId NOT IN " +
    "(SELECT lc.categoryId FROM locked_category lc WHERE lc.playlistId = s.playlistId AND lc.kind = 'SERIES'))" +
    " AND (s.categoryId IS NULL OR s.categoryId NOT IN " +
    "(SELECT cp.categoryId FROM category_pref cp WHERE cp.playlistId = s.playlistId AND cp.kind = 'SERIES' AND cp.hidden = 1))"

/** Favourites and My list of every playlist together ("All favourites"). */
@Dao
interface AllPlaylistsDao {
    @Query(
        "SELECT c.* FROM channel c INNER JOIN favorite f ON f.playlistId = c.playlistId AND f.itemId = c.id " +
            "AND f.kind = 'LIVE' WHERE $LIVE_VISIBLE_ANY ORDER BY f.addedAt DESC LIMIT :limit",
    )
    suspend fun favouriteChannels(includeLocked: Boolean, limit: Int): List<ChannelEntity>

    @Query(
        "SELECT c.* FROM channel c INNER JOIN favorite f ON f.playlistId = c.playlistId AND f.itemId = c.id " +
            "AND f.kind = 'LIVE' WHERE $LIVE_VISIBLE_ANY ORDER BY f.addedAt DESC",
    )
    fun pageFavouriteChannels(includeLocked: Boolean): PagingSource<Int, ChannelEntity>

    @Query(
        "SELECT c.* FROM channel c INNER JOIN favorite f ON f.playlistId = c.playlistId AND f.itemId = c.id " +
            "AND f.kind = 'LIVE' WHERE $LIVE_VISIBLE_ANY ORDER BY f.addedAt DESC",
    )
    fun observeFavouriteChannels(includeLocked: Boolean): Flow<List<ChannelEntity>>

    @Query(
        "SELECT m.* FROM movie m INNER JOIN favorite f ON f.playlistId = m.playlistId AND f.itemId = m.id " +
            "AND f.kind = :kind WHERE $MOVIE_VISIBLE_ANY ORDER BY f.addedAt DESC",
    )
    fun pageMovies(kind: String, includeLocked: Boolean): PagingSource<Int, MovieEntity>

    @Query(
        "SELECT m.* FROM movie m INNER JOIN favorite f ON f.playlistId = m.playlistId AND f.itemId = m.id " +
            "AND f.kind = :kind WHERE $MOVIE_VISIBLE_ANY ORDER BY f.addedAt DESC",
    )
    fun observeMovies(kind: String, includeLocked: Boolean): Flow<List<MovieEntity>>

    @Query(
        "SELECT s.* FROM series s INNER JOIN favorite f ON f.playlistId = s.playlistId AND f.itemId = s.id " +
            "AND f.kind = :kind WHERE $SERIES_VISIBLE_ANY ORDER BY f.addedAt DESC",
    )
    fun pageSeries(kind: String, includeLocked: Boolean): PagingSource<Int, SeriesEntity>

    @Query(
        "SELECT s.* FROM series s INNER JOIN favorite f ON f.playlistId = s.playlistId AND f.itemId = s.id " +
            "AND f.kind = :kind WHERE $SERIES_VISIBLE_ANY ORDER BY f.addedAt DESC",
    )
    fun observeSeries(kind: String, includeLocked: Boolean): Flow<List<SeriesEntity>>

    /** Changes whenever a favourite (or My list entry) is added or removed anywhere. */
    @Query("SELECT COUNT(*) FROM favorite")
    fun observeFavouriteCount(): Flow<Int>
}

/** Settings › Playlists › Manage groups. */
@Dao
interface CategoryPrefDao {
    @Upsert
    suspend fun upsert(items: List<CategoryPrefEntity>)

    /** Adds rows for groups seen for the first time; existing rows keep the user's choices. */
    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun insertNew(items: List<CategoryPrefEntity>)

    @Query("SELECT * FROM category_pref WHERE playlistId = :playlistId AND kind = :kind")
    fun observe(playlistId: Long, kind: String): Flow<List<CategoryPrefEntity>>

    @Query("SELECT * FROM category_pref WHERE playlistId = :playlistId AND kind = :kind")
    suspend fun list(playlistId: Long, kind: String): List<CategoryPrefEntity>

    @Query("UPDATE category_pref SET hidden = :hidden WHERE playlistId = :playlistId AND kind = :kind AND categoryId = :categoryId")
    suspend fun setHidden(playlistId: Long, kind: String, categoryId: String, hidden: Boolean)

    @Query("UPDATE category_pref SET hidden = :hidden WHERE playlistId = :playlistId AND kind = :kind")
    suspend fun setAllHidden(playlistId: Long, kind: String, hidden: Boolean)

    @Query("DELETE FROM category_pref WHERE playlistId = :playlistId")
    suspend fun deleteForPlaylist(playlistId: Long)
}

@Dao
interface PlaylistDao {
    @Insert
    suspend fun insert(playlist: PlaylistEntity): Long

    @Update
    suspend fun update(playlist: PlaylistEntity)

    @Query("SELECT * FROM playlist ORDER BY createdAt")
    fun observeAll(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlist ORDER BY createdAt")
    suspend fun all(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist WHERE id = :id")
    suspend fun get(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlist WHERE id = :id")
    fun observe(id: Long): Flow<PlaylistEntity?>

    @Query(
        "UPDATE playlist SET lastSyncedAt = :syncedAt, expiresAt = :expiresAt, maxConnections = :maxConnections, " +
            "accountStatus = :status, serverTimezone = COALESCE(:serverTimezone, serverTimezone) WHERE id = :id",
    )
    suspend fun updateSyncInfo(id: Long, syncedAt: Long, expiresAt: Long?, maxConnections: Int?, status: String?, serverTimezone: String?)

    @Query("UPDATE playlist SET liveFormat = :format WHERE id = :id")
    suspend fun updateLiveFormat(id: Long, format: String)
}

@Dao
interface CategoryDao {
    @Upsert
    suspend fun upsert(items: List<CategoryEntity>)

    @Query("DELETE FROM category WHERE playlistId = :playlistId AND kind = :kind AND id = :id")
    suspend fun delete(playlistId: Long, kind: String, id: String): Int

    @Query("DELETE FROM category WHERE playlistId = :playlistId AND kind = :kind AND generation < :generation")
    suspend fun deleteStale(playlistId: Long, kind: String, generation: Long): Int

    @Query("SELECT * FROM category WHERE playlistId = :playlistId AND kind = :kind ORDER BY sortOrder")
    fun observe(playlistId: Long, kind: String): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM category WHERE playlistId = :playlistId AND kind = :kind ORDER BY sortOrder")
    suspend fun list(playlistId: Long, kind: String): List<CategoryEntity>
}

/** Minimal channel row for guide matching. */
data class ChannelEpgRow(val id: String, val name: String, val epgChannelId: String?)

/** Minimal channel row for guide logos. */
data class ChannelLogoRow(val id: String, val logo: String?, val epgChannelId: String?)

@Dao
interface ChannelDao {
    @Upsert
    suspend fun upsert(items: List<ChannelEntity>)

    @Query("DELETE FROM channel WHERE playlistId = :playlistId AND generation < :generation")
    suspend fun deleteStale(playlistId: Long, generation: Long): Int

    @Query("SELECT * FROM channel c WHERE c.playlistId = :playlistId AND $LIVE_VISIBLE ORDER BY c.sortOrder")
    fun pageAll(playlistId: Long, includeLocked: Boolean): PagingSource<Int, ChannelEntity>

    @Query("SELECT * FROM channel WHERE playlistId = :playlistId AND categoryId = :categoryId ORDER BY sortOrder")
    fun pageByCategory(playlistId: Long, categoryId: String): PagingSource<Int, ChannelEntity>

    @Query(
        "SELECT c.* FROM channel c INNER JOIN favorite f ON f.playlistId = c.playlistId AND f.itemId = c.id " +
            "AND f.kind = 'LIVE' WHERE c.playlistId = :playlistId AND $LIVE_VISIBLE ORDER BY f.addedAt DESC",
    )
    fun pageFavorites(playlistId: Long, includeLocked: Boolean): PagingSource<Int, ChannelEntity>

    @Query(
        "SELECT c.* FROM channel c INNER JOIN progress p ON p.playlistId = c.playlistId AND p.itemId = c.id " +
            "AND p.kind = 'LIVE' WHERE c.playlistId = :playlistId AND p.updatedAt >= :since AND $LIVE_VISIBLE ORDER BY p.updatedAt DESC",
    )
    fun pageRecent(playlistId: Long, includeLocked: Boolean, since: Long): PagingSource<Int, ChannelEntity>

    @Query(
        "SELECT * FROM channel c WHERE c.playlistId = :playlistId AND c.name LIKE '%' || :query || '%' " +
            "AND $LIVE_VISIBLE ORDER BY c.sortOrder LIMIT :limit",
    )
    suspend fun search(playlistId: Long, query: String, limit: Int, includeLocked: Boolean): List<ChannelEntity>

    @Query("SELECT * FROM channel WHERE playlistId = :playlistId AND id = :id")
    suspend fun get(playlistId: Long, id: String): ChannelEntity?

    /** The channel with this number in a playlist (numbers are 1–N per playlist). */
    @Query("SELECT * FROM channel c WHERE c.playlistId = :playlistId AND c.number = :number AND $LIVE_VISIBLE ORDER BY c.sortOrder LIMIT 1")
    suspend fun byNumber(playlistId: Long, number: Int, includeLocked: Boolean): ChannelEntity?

    @Query("SELECT id FROM channel WHERE playlistId = :playlistId AND categoryId = :categoryId ORDER BY sortOrder")
    suspend fun idsInCategory(playlistId: Long, categoryId: String): List<String>

    @Query("SELECT c.id FROM channel c WHERE c.playlistId = :playlistId AND $LIVE_VISIBLE ORDER BY c.sortOrder")
    suspend fun allIds(playlistId: Long, includeLocked: Boolean): List<String>

    /** Channels whose provider keeps an archive (catch-up), in playlist order. */
    @Query("SELECT * FROM channel c WHERE c.playlistId = :playlistId AND c.catchupDays > 0 AND $LIVE_VISIBLE ORDER BY c.sortOrder")
    suspend fun listCatchup(playlistId: Long, includeLocked: Boolean): List<ChannelEntity>

    /** Channels for the guide grid (not paged; capped). */
    @Query("SELECT * FROM channel c WHERE c.playlistId = :playlistId AND $LIVE_VISIBLE ORDER BY c.sortOrder LIMIT :limit")
    suspend fun listAll(playlistId: Long, includeLocked: Boolean, limit: Int): List<ChannelEntity>

    @Query("SELECT * FROM channel WHERE playlistId = :playlistId AND categoryId = :categoryId ORDER BY sortOrder LIMIT :limit")
    suspend fun listByCategory(playlistId: Long, categoryId: String, limit: Int): List<ChannelEntity>

    @Query(
        "SELECT c.* FROM channel c INNER JOIN favorite f ON f.playlistId = c.playlistId AND f.itemId = c.id " +
            "AND f.kind = 'LIVE' WHERE c.playlistId = :playlistId AND $LIVE_VISIBLE ORDER BY f.addedAt DESC LIMIT :limit",
    )
    suspend fun listFavorites(playlistId: Long, includeLocked: Boolean, limit: Int): List<ChannelEntity>

    @Query(
        "SELECT c.* FROM channel c INNER JOIN favorite f ON f.playlistId = c.playlistId AND f.itemId = c.id " +
            "AND f.kind = 'LIVE' WHERE c.playlistId = :playlistId AND $LIVE_VISIBLE ORDER BY f.addedAt DESC",
    )
    fun observeFavorites(playlistId: Long, includeLocked: Boolean): Flow<List<ChannelEntity>>

    @Query("SELECT id, name, epgChannelId FROM channel WHERE playlistId = :playlistId")
    suspend fun epgRows(playlistId: Long): List<ChannelEpgRow>

    @Query("SELECT id, logo, epgChannelId FROM channel WHERE playlistId = :playlistId")
    suspend fun logoRows(playlistId: Long): List<ChannelLogoRow>

    @Query("UPDATE channel SET logo = :logo WHERE playlistId = :playlistId AND id = :id")
    suspend fun setLogo(playlistId: Long, id: String, logo: String)

    @Query("UPDATE channel SET epgChannelId = :epgChannelId WHERE playlistId = :playlistId AND id = :id")
    suspend fun setEpgChannelId(playlistId: Long, id: String, epgChannelId: String)

    @Query("SELECT COUNT(*) FROM channel WHERE playlistId = :playlistId")
    suspend fun count(playlistId: Long): Int
}

@Dao
interface MovieDao {
    @Upsert
    suspend fun upsert(items: List<MovieEntity>)

    @Query("DELETE FROM movie WHERE playlistId = :playlistId AND generation < :generation")
    suspend fun deleteStale(playlistId: Long, generation: Long): Int

    @Query("DELETE FROM movie WHERE playlistId = :playlistId AND id IN (:ids)")
    suspend fun deleteByIds(playlistId: Long, ids: List<String>): Int

    @Query("SELECT COUNT(*) FROM movie WHERE playlistId = :playlistId AND categoryId = :categoryId")
    suspend fun countInCategory(playlistId: Long, categoryId: String): Int

    @Query("SELECT id FROM movie WHERE playlistId = :playlistId AND id IN (:ids)")
    suspend fun existingIds(playlistId: Long, ids: List<String>): List<String>

    @Query("SELECT * FROM movie m WHERE m.playlistId = :playlistId AND $MOVIE_VISIBLE ORDER BY m.sortOrder")
    fun pageAll(playlistId: Long, includeLocked: Boolean): PagingSource<Int, MovieEntity>

    /**
     * Newest additions for the featured row: by the provider's "added" time where it exists, otherwise by the
     * provider's own order (newest are usually last). Only movies with a poster.
     */
    @Query(
        "SELECT * FROM movie m WHERE m.playlistId = :playlistId AND m.poster IS NOT NULL AND m.poster <> '' AND $MOVIE_VISIBLE " +
            "ORDER BY COALESCE(m.addedAt, 0) DESC, m.sortOrder DESC LIMIT :limit",
    )
    fun observeLatest(playlistId: Long, includeLocked: Boolean, limit: Int): Flow<List<MovieEntity>>

    @Query("SELECT * FROM movie WHERE playlistId = :playlistId AND categoryId = :categoryId ORDER BY sortOrder")
    fun pageByCategory(playlistId: Long, categoryId: String): PagingSource<Int, MovieEntity>

    @Query(
        "SELECT m.* FROM movie m INNER JOIN favorite f ON f.playlistId = m.playlistId AND f.itemId = m.id " +
            "AND f.kind = 'MOVIE' WHERE m.playlistId = :playlistId AND $MOVIE_VISIBLE ORDER BY f.addedAt DESC",
    )
    fun pageFavorites(playlistId: Long, includeLocked: Boolean): PagingSource<Int, MovieEntity>

    /** Movies saved under [kind] in the favourite table (My list uses its own kind). */
    @Query(
        "SELECT m.* FROM movie m INNER JOIN favorite f ON f.playlistId = m.playlistId AND f.itemId = m.id " +
            "AND f.kind = :kind WHERE m.playlistId = :playlistId AND $MOVIE_VISIBLE ORDER BY f.addedAt DESC",
    )
    fun pageSaved(playlistId: Long, kind: String, includeLocked: Boolean): PagingSource<Int, MovieEntity>

    @Query(
        "SELECT m.* FROM movie m INNER JOIN favorite f ON f.playlistId = m.playlistId AND f.itemId = m.id " +
            "AND f.kind = :kind WHERE m.playlistId = :playlistId AND $MOVIE_VISIBLE ORDER BY f.addedAt DESC",
    )
    fun observeSaved(playlistId: Long, kind: String, includeLocked: Boolean): Flow<List<MovieEntity>>

    @Query(
        "SELECT m.* FROM movie m INNER JOIN progress p ON p.playlistId = m.playlistId AND p.itemId = m.id " +
            "AND p.kind = 'MOVIE' WHERE m.playlistId = :playlistId AND $MOVIE_VISIBLE ORDER BY p.updatedAt DESC",
    )
    fun pageRecent(playlistId: Long, includeLocked: Boolean): PagingSource<Int, MovieEntity>

    @Query(
        "SELECT * FROM movie m WHERE m.playlistId = :playlistId AND m.name LIKE '%' || :query || '%' " +
            "AND $MOVIE_VISIBLE ORDER BY m.sortOrder LIMIT :limit",
    )
    suspend fun search(playlistId: Long, query: String, limit: Int, includeLocked: Boolean): List<MovieEntity>

    @Query("SELECT * FROM movie WHERE playlistId = :playlistId AND id = :id")
    suspend fun get(playlistId: Long, id: String): MovieEntity?

    @Query("SELECT COUNT(*) FROM movie WHERE playlistId = :playlistId")
    suspend fun count(playlistId: Long): Int
}

@Dao
interface SeriesDao {
    @Upsert
    suspend fun upsert(items: List<SeriesEntity>)

    @Query("SELECT COUNT(*) FROM series WHERE playlistId = :playlistId AND categoryId = :categoryId")
    suspend fun countInCategory(playlistId: Long, categoryId: String): Int

    @Query("SELECT id FROM series WHERE playlistId = :playlistId AND id IN (:ids)")
    suspend fun existingIds(playlistId: Long, ids: List<String>): List<String>

    @Query("DELETE FROM series WHERE playlistId = :playlistId AND generation < :generation")
    suspend fun deleteStale(playlistId: Long, generation: Long): Int

    @Query("SELECT * FROM series s WHERE s.playlistId = :playlistId AND $SERIES_VISIBLE ORDER BY s.sortOrder")
    fun pageAll(playlistId: Long, includeLocked: Boolean): PagingSource<Int, SeriesEntity>

    /** Best-rated series with a cover, for the featured row. */
    @Query(
        "SELECT * FROM series s WHERE s.playlistId = :playlistId AND s.rating IS NOT NULL AND s.cover IS NOT NULL " +
            "AND $SERIES_VISIBLE ORDER BY s.rating DESC, s.sortOrder LIMIT :limit",
    )
    fun observeTopRated(playlistId: Long, includeLocked: Boolean, limit: Int): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM series WHERE playlistId = :playlistId AND categoryId = :categoryId ORDER BY sortOrder")
    fun pageByCategory(playlistId: Long, categoryId: String): PagingSource<Int, SeriesEntity>

    @Query(
        "SELECT s.* FROM series s INNER JOIN favorite f ON f.playlistId = s.playlistId AND f.itemId = s.id " +
            "AND f.kind = 'SERIES' WHERE s.playlistId = :playlistId AND $SERIES_VISIBLE ORDER BY f.addedAt DESC",
    )
    fun pageFavorites(playlistId: Long, includeLocked: Boolean): PagingSource<Int, SeriesEntity>

    @Query(
        "SELECT s.* FROM series s INNER JOIN favorite f ON f.playlistId = s.playlistId AND f.itemId = s.id " +
            "AND f.kind = :kind WHERE s.playlistId = :playlistId AND $SERIES_VISIBLE ORDER BY f.addedAt DESC",
    )
    fun pageSaved(playlistId: Long, kind: String, includeLocked: Boolean): PagingSource<Int, SeriesEntity>

    @Query(
        "SELECT s.* FROM series s INNER JOIN favorite f ON f.playlistId = s.playlistId AND f.itemId = s.id " +
            "AND f.kind = :kind WHERE s.playlistId = :playlistId AND $SERIES_VISIBLE ORDER BY f.addedAt DESC",
    )
    fun observeSaved(playlistId: Long, kind: String, includeLocked: Boolean): Flow<List<SeriesEntity>>

    @Query(
        "SELECT s.* FROM series s INNER JOIN (SELECT parentId, MAX(updatedAt) AS lastWatched FROM progress " +
            "WHERE playlistId = :playlistId AND kind = 'EPISODE' GROUP BY parentId) p ON p.parentId = s.id " +
            "WHERE s.playlistId = :playlistId AND $SERIES_VISIBLE ORDER BY p.lastWatched DESC",
    )
    fun pageRecent(playlistId: Long, includeLocked: Boolean): PagingSource<Int, SeriesEntity>

    @Query(
        "SELECT * FROM series s WHERE s.playlistId = :playlistId AND s.name LIKE '%' || :query || '%' " +
            "AND $SERIES_VISIBLE ORDER BY s.sortOrder LIMIT :limit",
    )
    suspend fun search(playlistId: Long, query: String, limit: Int, includeLocked: Boolean): List<SeriesEntity>

    @Query("SELECT * FROM series WHERE playlistId = :playlistId AND id = :id")
    suspend fun get(playlistId: Long, id: String): SeriesEntity?

    @Query("SELECT COUNT(*) FROM series WHERE playlistId = :playlistId")
    suspend fun count(playlistId: Long): Int
}

@Dao
interface EpisodeDao {
    @Upsert
    suspend fun upsert(items: List<EpisodeEntity>)

    @Query("DELETE FROM episode WHERE playlistId = :playlistId AND seriesId = :seriesId AND generation < :generation")
    suspend fun deleteStaleForSeries(playlistId: Long, seriesId: String, generation: Long): Int

    @Query("DELETE FROM episode WHERE playlistId = :playlistId AND generation < :generation AND directUrl IS NOT NULL")
    suspend fun deleteStaleM3u(playlistId: Long, generation: Long): Int

    @Query("SELECT * FROM episode WHERE playlistId = :playlistId AND seriesId = :seriesId ORDER BY season, number")
    fun observeForSeries(playlistId: Long, seriesId: String): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episode WHERE playlistId = :playlistId AND seriesId = :seriesId ORDER BY season, number")
    suspend fun listForSeries(playlistId: Long, seriesId: String): List<EpisodeEntity>

    @Query("SELECT * FROM episode WHERE playlistId = :playlistId AND id = :id")
    suspend fun get(playlistId: Long, id: String): EpisodeEntity?
}

@Dao
interface UserDataDao {
    @Upsert
    suspend fun upsertFavorite(favorite: FavoriteEntity)

    @Upsert
    suspend fun upsertFavorites(favorites: List<FavoriteEntity>)

    @Query("DELETE FROM favorite WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId")
    suspend fun deleteFavorite(playlistId: Long, kind: String, itemId: String)

    @Query("SELECT EXISTS(SELECT 1 FROM favorite WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId)")
    fun observeIsFavorite(playlistId: Long, kind: String, itemId: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId)")
    suspend fun isFavorite(playlistId: Long, kind: String, itemId: String): Boolean

    @Query("SELECT itemId FROM favorite WHERE playlistId = :playlistId AND kind = :kind")
    fun observeFavoriteIds(playlistId: Long, kind: String): Flow<List<String>>

    @Query("SELECT * FROM favorite WHERE playlistId = :playlistId")
    suspend fun favorites(playlistId: Long): List<FavoriteEntity>

    @Upsert
    suspend fun upsertProgress(progress: ProgressEntity)

    @Upsert
    suspend fun upsertProgressList(progress: List<ProgressEntity>)

    @Query("SELECT * FROM progress WHERE playlistId = :playlistId")
    suspend fun allProgress(playlistId: Long): List<ProgressEntity>

    /** The live channel watched most recently (the TV app starts on it). */
    @Query("SELECT * FROM progress WHERE playlistId = :playlistId AND kind = 'LIVE' ORDER BY updatedAt DESC LIMIT 1")
    suspend fun lastLive(playlistId: Long): ProgressEntity?

    @Query("SELECT * FROM progress WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId")
    suspend fun progress(playlistId: Long, kind: String, itemId: String): ProgressEntity?

    /** Removes a movie (or one episode) from "Continue watching". */
    @Query("DELETE FROM progress WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId")
    suspend fun deleteItemProgress(playlistId: Long, kind: String, itemId: String)

    /** Removes a show from "Continue watching" (the progress of all its episodes). */
    @Query("DELETE FROM progress WHERE playlistId = :playlistId AND kind = 'EPISODE' AND parentId = :seriesId")
    suspend fun deleteSeriesProgress(playlistId: Long, seriesId: String)

    @Query("SELECT * FROM progress WHERE playlistId = :playlistId AND kind = 'EPISODE' AND parentId = :seriesId")
    fun observeEpisodeProgress(playlistId: Long, seriesId: String): Flow<List<ProgressEntity>>

    @Query("SELECT * FROM progress WHERE playlistId = :playlistId AND kind = :kind AND itemId = :itemId")
    fun observeProgress(playlistId: Long, kind: String, itemId: String): Flow<ProgressEntity?>

    /**
     * Started but unfinished movies and episodes (stopped before 95 %), newest first, without items in
     * parental-locked categories unless [includeLocked].
     */
    @Query(
        "SELECT * FROM (" +
            "SELECT p.* FROM progress p INNER JOIN movie m ON m.playlistId = p.playlistId AND m.id = p.itemId " +
            "WHERE p.playlistId = :playlistId AND p.kind = 'MOVIE' AND p.positionMs > 0 " +
            "AND (p.durationMs <= 0 OR p.positionMs * 100 < p.durationMs * 95) AND $MOVIE_VISIBLE " +
            "UNION ALL " +
            "SELECT p.* FROM progress p INNER JOIN series s ON s.playlistId = p.playlistId AND s.id = p.parentId " +
            "WHERE p.playlistId = :playlistId AND p.kind = 'EPISODE' AND p.positionMs > 0 " +
            "AND (p.durationMs <= 0 OR p.positionMs * 100 < p.durationMs * 95) AND $SERIES_VISIBLE" +
            ") ORDER BY updatedAt DESC LIMIT :limit",
    )
    fun observeContinueWatching(playlistId: Long, includeLocked: Boolean, limit: Int): Flow<List<ProgressEntity>>
}

@Dao
interface ProgrammeDao {
    @Upsert
    suspend fun upsert(items: List<ProgrammeEntity>)

    @Query("DELETE FROM programme WHERE playlistId = :playlistId AND generation < :generation")
    suspend fun deleteStale(playlistId: Long, generation: Long): Int

    /** Programmes airing at [now] for every channel of the playlist (one row per channel key). */
    @Query("SELECT * FROM programme WHERE playlistId = :playlistId AND start <= :now AND stop > :now")
    suspend fun current(playlistId: Long, now: Long): List<ProgrammeEntity>

    @Query(
        "SELECT * FROM programme WHERE playlistId = :playlistId AND channelKey IN (:keys) " +
            "AND stop > :from AND start < :to ORDER BY channelKey, start",
    )
    suspend fun inWindow(playlistId: Long, keys: List<String>, from: Long, to: Long): List<ProgrammeEntity>

    @Query(
        "SELECT * FROM programme WHERE playlistId = :playlistId AND channelKey = :key " +
            "AND stop > :from AND start < :to ORDER BY start",
    )
    suspend fun forChannel(playlistId: Long, key: String, from: Long, to: Long): List<ProgrammeEntity>

    @Query("SELECT COUNT(*) FROM programme WHERE playlistId = :playlistId")
    suspend fun count(playlistId: Long): Int
}

@Dao
interface EpgSourceDao {
    @Insert
    suspend fun insert(source: EpgSourceEntity): Long

    @Update
    suspend fun update(source: EpgSourceEntity)

    @Query("DELETE FROM epg_source WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM epg_source WHERE playlistId = :playlistId AND kind = 'PROVIDER'")
    suspend fun deleteProviderSources(playlistId: Long)

    @Query("SELECT * FROM epg_source WHERE playlistId = :playlistId ORDER BY kind DESC, id")
    suspend fun list(playlistId: Long): List<EpgSourceEntity>

    @Query("SELECT * FROM epg_source WHERE playlistId = :playlistId ORDER BY kind DESC, id")
    fun observe(playlistId: Long): Flow<List<EpgSourceEntity>>
}

@Dao
interface LockedCategoryDao {
    @Upsert
    suspend fun upsert(item: LockedCategoryEntity)

    @Upsert
    suspend fun upsertAll(items: List<LockedCategoryEntity>)

    @Query("DELETE FROM locked_category WHERE playlistId = :playlistId AND kind = :kind AND categoryId = :categoryId")
    suspend fun delete(playlistId: Long, kind: String, categoryId: String)

    @Query("SELECT * FROM locked_category WHERE playlistId = :playlistId")
    fun observe(playlistId: Long): Flow<List<LockedCategoryEntity>>

    @Query("SELECT * FROM locked_category WHERE playlistId = :playlistId")
    suspend fun list(playlistId: Long): List<LockedCategoryEntity>
}

/** Removes a playlist and everything that belongs to it in one transaction. */
@Dao
abstract class MaintenanceDao {
    @Query("DELETE FROM category WHERE playlistId = :id") protected abstract suspend fun deleteCategories(id: Long)
    @Query("DELETE FROM channel WHERE playlistId = :id") protected abstract suspend fun deleteChannels(id: Long)
    @Query("DELETE FROM movie WHERE playlistId = :id") protected abstract suspend fun deleteMovies(id: Long)
    @Query("DELETE FROM series WHERE playlistId = :id") protected abstract suspend fun deleteSeries(id: Long)
    @Query("DELETE FROM episode WHERE playlistId = :id") protected abstract suspend fun deleteEpisodes(id: Long)
    @Query("DELETE FROM favorite WHERE playlistId = :id") protected abstract suspend fun deleteFavorites(id: Long)
    @Query("DELETE FROM progress WHERE playlistId = :id") protected abstract suspend fun deleteProgress(id: Long)
    @Query("DELETE FROM programme WHERE playlistId = :id") protected abstract suspend fun deleteProgrammes(id: Long)
    @Query("DELETE FROM epg_source WHERE playlistId = :id") protected abstract suspend fun deleteEpgSources(id: Long)
    @Query("DELETE FROM locked_category WHERE playlistId = :id") protected abstract suspend fun deleteLocks(id: Long)
    @Query("DELETE FROM category_pref WHERE playlistId = :id") protected abstract suspend fun deleteGroupPrefs(id: Long)
    @Query("DELETE FROM channel_order WHERE playlistId = :id") protected abstract suspend fun deleteChannelOrder(id: Long)
    @Query("DELETE FROM reminder WHERE playlistId = :id") protected abstract suspend fun deleteReminders(id: Long)
    @Query("DELETE FROM playlist WHERE id = :id") protected abstract suspend fun deletePlaylistRow(id: Long)

    @Transaction
    open suspend fun deletePlaylist(id: Long) {
        deleteCategories(id)
        deleteChannels(id)
        deleteMovies(id)
        deleteSeries(id)
        deleteEpisodes(id)
        deleteFavorites(id)
        deleteProgress(id)
        deleteProgrammes(id)
        deleteEpgSources(id)
        deleteLocks(id)
        deleteGroupPrefs(id)
        deleteChannelOrder(id)
        deleteReminders(id)
        deletePlaylistRow(id)
    }
}
