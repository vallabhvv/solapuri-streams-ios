package top.iptv18.streams.core.database

import top.iptv18.streams.core.model.Category
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.Episode
import top.iptv18.streams.core.model.Movie
import top.iptv18.streams.core.model.Playlist
import top.iptv18.streams.core.model.PlaylistType
import top.iptv18.streams.core.model.Programme
import top.iptv18.streams.core.model.Series
import top.iptv18.streams.core.model.StreamFormat
import top.iptv18.streams.core.model.WatchProgress

fun PlaylistEntity.toModel() = Playlist(
    id = id,
    name = name,
    type = PlaylistType.valueOf(type),
    serverUrl = serverUrl,
    username = username,
    liveFormat = runCatching { StreamFormat.valueOf(liveFormat) }.getOrDefault(StreamFormat.TS),
    createdAt = createdAt,
    lastSyncedAt = lastSyncedAt,
    expiresAt = expiresAt,
    maxConnections = maxConnections,
    accountStatus = accountStatus,
    serverTimezone = serverTimezone,
)

fun ProgrammeEntity.toModel() = Programme(channelKey, start, stop, title, description, category)

fun CategoryEntity.toModel() = Category(playlistId, ContentKind.valueOf(kind), id, name, sortOrder)

fun ChannelEntity.toModel() = Channel(playlistId, id, name, logo, categoryId, number, epgChannelId, catchupDays)

fun MovieEntity.toModel() = Movie(playlistId, id, name, poster, categoryId, rating, containerExtension, addedAt)

fun SeriesEntity.toModel() = Series(playlistId, id, name, cover, categoryId, plot, rating, genre, releaseDate)

fun EpisodeEntity.toModel() =
    Episode(playlistId, id, seriesId, season, number, title, containerExtension, plot, image, durationSecs)

fun ProgressEntity.toModel() = WatchProgress(
    playlistId = playlistId,
    kind = ContentKind.valueOf(kind),
    itemId = itemId,
    title = title,
    image = image,
    positionMs = positionMs,
    durationMs = durationMs,
    updatedAt = updatedAt,
    parentId = parentId,
)
