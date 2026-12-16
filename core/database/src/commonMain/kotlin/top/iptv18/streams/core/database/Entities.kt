package top.iptv18.streams.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Catalogue rows carry the `generation` of the sync that wrote them. A sync upserts with a new generation and then
 * deletes rows with an older one, so refreshes never leave the UI empty and favourites/progress survive.
 * Kinds are stored as ContentKind names ("LIVE", "MOVIE", "SERIES", "EPISODE").
 */
@Entity(tableName = "playlist")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    val serverUrl: String?,
    val username: String?,
    /** Encrypted (Android Keystore) password for Xtream, or encrypted source URL for M3U. Never plain text. */
    val secret: String?,
    /** For M3U files imported from storage: path of the app-private copy. */
    val localFile: String?,
    val liveFormat: String,
    val createdAt: Long,
    val lastSyncedAt: Long?,
    val expiresAt: Long?,
    val maxConnections: Int?,
    val accountStatus: String?,
    /** Xtream `server_info.timezone`; catch-up URLs are built in this zone. Added in schema v2. */
    val serverTimezone: String? = null,
)

/** One guide programme, keyed by the playlist channel's `epgChannelId`. Added in schema v2. */
@Entity(
    tableName = "programme",
    primaryKeys = ["playlistId", "channelKey", "start"],
    indices = [Index(value = ["playlistId", "channelKey", "stop"]), Index(value = ["playlistId", "start", "stop"])],
)
data class ProgrammeEntity(
    val playlistId: Long,
    val channelKey: String,
    val start: Long,
    val stop: Long,
    val title: String,
    val description: String?,
    val category: String?,
    val generation: Long,
)

/**
 * A guide (XMLTV) source for a playlist. PROVIDER sources come from the playlist itself (Xtream xmltv.php is
 * derived at import time and has no stored URL; M3U `url-tvg` is stored encrypted). CUSTOM sources are added by the user.
 */
@Entity(tableName = "epg_source", indices = [Index(value = ["playlistId"])])
data class EpgSourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val kind: String,
    val label: String,
    /** Encrypted URL (may contain credentials); null for the derived Xtream source. */
    val secretUrl: String?,
    val lastImportedAt: Long?,
    val programmeCount: Int,
    val lastError: String?,
)

/** Parental control: a category hidden until the PIN is entered. Added in schema v2. */
@Entity(tableName = "locked_category", primaryKeys = ["playlistId", "kind", "categoryId"])
data class LockedCategoryEntity(
    val playlistId: Long,
    val kind: String,
    val categoryId: String,
)

/**
 * Settings › Playlists › Manage groups: a group's visibility and its place in the manual order. A row is written
 * for every group a sync sees, so groups added later can start hidden ("Show newly added groups" off).
 * Added in schema v4.
 */
@Entity(tableName = "category_pref", primaryKeys = ["playlistId", "kind", "categoryId"])
data class CategoryPrefEntity(
    val playlistId: Long,
    val kind: String,
    val categoryId: String,
    val hidden: Boolean,
    val position: Int,
)

/** Manual channel order inside one group (TV guide › long press › Reorder channels). Added in schema v5. */
@Entity(tableName = "channel_order", primaryKeys = ["playlistId", "groupId", "channelId"])
data class ChannelOrderEntity(
    val playlistId: Long,
    /** A category id, or a virtual one (All, Favourites). */
    val groupId: String,
    val channelId: String,
    val position: Int,
)

/** A programme the user asked to be reminded of (TV guide › long press › Set reminder). Added in schema v5. */
@Entity(tableName = "reminder", primaryKeys = ["playlistId", "channelId", "startMs"])
data class ReminderEntity(
    val playlistId: Long,
    val channelId: String,
    val startMs: Long,
    val title: String,
    val channelName: String,
    val remindAtMs: Long,
)

@Entity(
    tableName = "category",
    primaryKeys = ["playlistId", "kind", "id"],
    indices = [Index(value = ["playlistId", "kind", "sortOrder"])],
)
data class CategoryEntity(
    val playlistId: Long,
    val kind: String,
    val id: String,
    val name: String,
    val sortOrder: Int,
    val generation: Long,
)

@Entity(
    tableName = "channel",
    primaryKeys = ["playlistId", "id"],
    indices = [Index(value = ["playlistId", "categoryId", "sortOrder"]), Index(value = ["playlistId", "sortOrder"])],
)
data class ChannelEntity(
    val playlistId: Long,
    val id: String,
    val name: String,
    val logo: String?,
    val categoryId: String?,
    val number: Int?,
    val epgChannelId: String?,
    val catchupDays: Int,
    /** Full stream URL for M3U playlists (Xtream URLs are built at play time). */
    val directUrl: String?,
    val sortOrder: Int,
    val generation: Long,
)

@Entity(
    tableName = "movie",
    primaryKeys = ["playlistId", "id"],
    indices = [Index(value = ["playlistId", "categoryId", "sortOrder"]), Index(value = ["playlistId", "sortOrder"])],
)
data class MovieEntity(
    val playlistId: Long,
    val id: String,
    val name: String,
    val poster: String?,
    val categoryId: String?,
    val rating: Double?,
    val containerExtension: String?,
    val addedAt: Long?,
    val directUrl: String?,
    val sortOrder: Int,
    val generation: Long,
)

@Entity(
    tableName = "series",
    primaryKeys = ["playlistId", "id"],
    indices = [Index(value = ["playlistId", "categoryId", "sortOrder"]), Index(value = ["playlistId", "sortOrder"])],
)
data class SeriesEntity(
    val playlistId: Long,
    val id: String,
    val name: String,
    val cover: String?,
    val categoryId: String?,
    val plot: String?,
    val rating: Double?,
    val genre: String?,
    val releaseDate: String?,
    val sortOrder: Int,
    val generation: Long,
)

@Entity(
    tableName = "episode",
    primaryKeys = ["playlistId", "id"],
    indices = [Index(value = ["playlistId", "seriesId", "season", "number"])],
)
data class EpisodeEntity(
    val playlistId: Long,
    val id: String,
    val seriesId: String,
    val season: Int,
    val number: Int,
    val title: String,
    val containerExtension: String?,
    val plot: String?,
    val image: String?,
    val durationSecs: Int?,
    val directUrl: String?,
    val generation: Long,
)

@Entity(tableName = "favorite", primaryKeys = ["playlistId", "kind", "itemId"])
data class FavoriteEntity(
    val playlistId: Long,
    val kind: String,
    val itemId: String,
    val addedAt: Long,
)

@Entity(
    tableName = "progress",
    primaryKeys = ["playlistId", "kind", "itemId"],
    indices = [Index(value = ["playlistId", "kind", "updatedAt"]), Index(value = ["playlistId", "parentId"])],
)
data class ProgressEntity(
    val playlistId: Long,
    val kind: String,
    val itemId: String,
    val title: String,
    val image: String?,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val parentId: String?,
)
