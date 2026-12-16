package top.iptv18.streams.core.data

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import top.iptv18.streams.core.database.FavoriteEntity
import top.iptv18.streams.core.database.LockedCategoryEntity
import top.iptv18.streams.core.database.ProgressEntity
import top.iptv18.streams.core.database.StreamsDatabase
import top.iptv18.streams.core.model.PlayerMode
import top.iptv18.streams.core.model.PlaylistType
import top.iptv18.streams.core.model.StreamFormat
import top.iptv18.streams.source.xtream.XtreamUrls

data class RestoreResult(
    val createdPlaylistIds: List<Long>,
    val matchedPlaylists: Int,
    val skipped: List<String>,
    val favorites: Int,
    val progress: Int,
    val locks: Int,
)

/**
 * Settings backup as JSON: playlists (logins only when the user explicitly includes them), favourites,
 * watch progress, locked categories and player mode. The parental PIN is never exported.
 */
class BackupRepository(
    private val db: StreamsDatabase,
    private val playlists: PlaylistRepository,
    private val settings: SettingsRepository,
    private val options: OptionsRepository,
) {
    private val json = Json { prettyPrint = true }

    suspend fun export(includeLogins: Boolean, appLabel: String): String {
        val entities = playlists.allEntities()
        val root = buildJsonObject {
            put("format", FORMAT)
            put("version", 1)
            put("exportedAt", nowMs())
            put("app", appLabel)
            put("includesLogins", includeLogins)
            putJsonObject("settings") { put("playerMode", settings.playerMode.first().name) }
            // All app settings (General, Appearance, Playback, …); per-playlist ones are tied to this device's ids.
            putJsonObject("options") {
                options.exportGlobal().forEach { (k, v) ->
                    when (v) {
                        is Boolean -> put(k, v)
                        is Int -> put(k, v)
                        is String -> put(k, v)
                    }
                }
            }
            putJsonArray("playlists") {
                entities.forEach { p ->
                    addJsonObject {
                        put("id", p.id)
                        put("name", p.name)
                        put("type", p.type)
                        put("serverUrl", p.serverUrl)
                        put("username", p.username)
                        put("liveFormat", p.liveFormat)
                        put("isFile", p.localFile != null)
                        if (includeLogins) {
                            when (PlaylistType.valueOf(p.type)) {
                                PlaylistType.XTREAM -> put("password", runCatching { playlists.xtreamPassword(p.id) }.getOrNull())
                                PlaylistType.M3U -> if (p.localFile == null) put("m3uUrl", runCatching { playlists.m3uUrl(p.id) }.getOrNull())
                                PlaylistType.STALKER -> runCatching { playlists.stalkerAccount(p.id) }.getOrNull()?.let { a ->
                                    put("mac", a.mac)
                                    a.login?.let { put("stalkerLogin", it) }
                                    a.password?.let { put("stalkerPassword", it) }
                                    a.serial?.let { put("stalkerSerial", it) }
                                    a.deviceId?.let { put("stalkerDeviceId", it) }
                                    a.deviceId2?.let { put("stalkerDeviceId2", it) }
                                }
                            }
                        }
                    }
                }
            }
            putJsonArray("favorites") {
                entities.forEach { p ->
                    db.userData().favorites(p.id).forEach { f ->
                        addJsonObject { put("playlist", f.playlistId); put("kind", f.kind); put("itemId", f.itemId); put("addedAt", f.addedAt) }
                    }
                }
            }
            putJsonArray("progress") {
                entities.forEach { p ->
                    db.userData().allProgress(p.id).forEach { g ->
                        addJsonObject {
                            put("playlist", g.playlistId); put("kind", g.kind); put("itemId", g.itemId); put("title", g.title)
                            put("image", g.image); put("positionMs", g.positionMs); put("durationMs", g.durationMs)
                            put("updatedAt", g.updatedAt); put("parentId", g.parentId)
                        }
                    }
                }
            }
            putJsonArray("lockedCategories") {
                entities.forEach { p ->
                    db.lockedCategories().list(p.id).forEach { l ->
                        addJsonObject { put("playlist", l.playlistId); put("kind", l.kind); put("categoryId", l.categoryId) }
                    }
                }
            }
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    suspend fun restore(text: String): RestoreResult {
        val root = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: throw UserFacingException("This file is not a valid backup.")
        if (root.str("format") != FORMAT) throw UserFacingException("This file is not a backup from this app.")

        val local = playlists.allEntities()
        val idMap = HashMap<Long, Long>()
        val created = mutableListOf<Long>()
        val skipped = mutableListOf<String>()
        var matched = 0

        root.array("playlists").forEach { el ->
            val p = el.jsonObject
            val backupId = p.long("id") ?: return@forEach
            val name = p.str("name") ?: "Playlist"
            val type = p.str("type")
            val server = p.str("serverUrl")
            val username = p.str("username")
            val match = local.firstOrNull { l ->
                l.type == type && when (type) {
                    PlaylistType.XTREAM.name -> sameServer(l.serverUrl, server) && l.username == username
                    PlaylistType.STALKER.name -> l.serverUrl == server && runCatching { playlists.stalkerMac(l.id) }.getOrNull() == p.str("mac")
                    else -> l.name == name
                }
            }
            when {
                match != null -> {
                    idMap[backupId] = match.id
                    matched++
                }
                type == PlaylistType.XTREAM.name && server != null && username != null && p.str("password") != null -> {
                    val format = runCatching { StreamFormat.valueOf(p.str("liveFormat") ?: "TS") }.getOrDefault(StreamFormat.TS)
                    val id = playlists.restoreXtream(name, server, username, p.str("password")!!, format)
                    idMap[backupId] = id
                    created += id
                }
                type == PlaylistType.STALKER.name && server != null && p.str("mac") != null -> {
                    val id = playlists.restoreStalker(
                        name, server, p.str("mac")!!,
                        StalkerExtras(p.str("stalkerLogin").orEmpty(), p.str("stalkerPassword").orEmpty(), p.str("stalkerSerial").orEmpty(), p.str("stalkerDeviceId").orEmpty(), p.str("stalkerDeviceId2").orEmpty()),
                    )
                    idMap[backupId] = id
                    created += id
                }
                type == PlaylistType.M3U.name && p.str("m3uUrl") != null -> {
                    val id = playlists.restoreM3uUrl(name, p.str("m3uUrl")!!)
                    idMap[backupId] = id
                    created += id
                }
                p.bool("isFile") -> skipped += "$name (M3U file: add the file again)"
                else -> skipped += "$name (login not included in backup)"
            }
        }

        val favorites = root.array("favorites").mapNotNull { el ->
            val f = el.jsonObject
            val pid = f.long("playlist")?.let { idMap[it] } ?: return@mapNotNull null
            FavoriteEntity(pid, f.str("kind") ?: return@mapNotNull null, f.str("itemId") ?: return@mapNotNull null, f.long("addedAt") ?: 0)
        }
        db.userData().upsertFavorites(favorites)

        val progress = root.array("progress").mapNotNull { el ->
            val g = el.jsonObject
            val pid = g.long("playlist")?.let { idMap[it] } ?: return@mapNotNull null
            ProgressEntity(
                playlistId = pid,
                kind = g.str("kind") ?: return@mapNotNull null,
                itemId = g.str("itemId") ?: return@mapNotNull null,
                title = g.str("title") ?: "",
                image = g.str("image"),
                positionMs = g.long("positionMs") ?: 0,
                durationMs = g.long("durationMs") ?: 0,
                updatedAt = g.long("updatedAt") ?: 0,
                parentId = g.str("parentId"),
            )
        }
        db.userData().upsertProgressList(progress)

        val locks = root.array("lockedCategories").mapNotNull { el ->
            val l = el.jsonObject
            val pid = l.long("playlist")?.let { idMap[it] } ?: return@mapNotNull null
            LockedCategoryEntity(pid, l.str("kind") ?: return@mapNotNull null, l.str("categoryId") ?: return@mapNotNull null)
        }
        db.lockedCategories().upsertAll(locks)

        root["settings"]?.jsonObject?.str("playerMode")?.let { mode ->
            runCatching { PlayerMode.valueOf(mode) }.getOrNull()?.let { settings.setPlayerMode(it) }
        }
        root["options"]?.let { runCatching { it.jsonObject }.getOrNull() }?.let { o ->
            options.importGlobal(
                o.mapNotNull { (k, v) ->
                    val p = v as? JsonPrimitive ?: return@mapNotNull null
                    val value: Any = when {
                        p.isString -> p.content
                        p.content == "true" || p.content == "false" -> p.content == "true"
                        else -> p.content.toIntOrNull() ?: return@mapNotNull null
                    }
                    k to value
                }.toMap(),
            )
        }
        if (local.isEmpty()) created.firstOrNull()?.let { settings.setActivePlaylist(it) }
        return RestoreResult(created, matched, skipped, favorites.size, progress.size, locks.size)
    }

    private fun sameServer(a: String?, b: String?): Boolean {
        if (a == null || b == null) return false
        return XtreamUrls.normalizeServer(a)?.toString() == XtreamUrls.normalizeServer(b)?.toString()
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.contentOrNull == "true"
    private fun JsonObject.array(key: String): JsonArray = this[key]?.let { runCatching { it.jsonArray }.getOrNull() } ?: JsonArray(emptyList())

    companion object {
        const val FORMAT = "solapuri-streams-backup"
    }
}
