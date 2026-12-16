package top.iptv18.streams.core.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import top.iptv18.streams.source.xtream.HttpUrl
import top.iptv18.streams.source.xtream.toHttpUrlOrNull
import top.iptv18.streams.core.database.PlaylistEntity
import top.iptv18.streams.core.database.StreamsDatabase
import top.iptv18.streams.core.database.toModel
import top.iptv18.streams.core.model.Playlist
import top.iptv18.streams.core.model.PlaylistType
import top.iptv18.streams.core.model.StreamFormat
import top.iptv18.streams.source.xtream.XtreamClient
import top.iptv18.streams.source.xtream.XtreamCredentials
import top.iptv18.streams.source.xtream.XtreamException
import top.iptv18.streams.source.xtream.XtreamUrls

/** Where a playlist's catalogue comes from, with secrets decrypted (in memory only). */
sealed interface PlaylistSource {
    data class Xtream(val credentials: XtreamCredentials) : PlaylistSource
    data class M3uUrl(val url: String) : PlaylistSource
    /** [path]: the app's own copy (see [PlaylistFiles]). */
    data class M3uFile(val path: String) : PlaylistSource
    /** Stalker / Ministra portal: API address and the registered MAC address. */
    data class Stalker(val account: top.iptv18.streams.core.data.stalker.StalkerAccount) : PlaylistSource
}

data class AddedPlaylist(val id: Long, val convertedToXtream: Boolean)

/** Optional Stalker login fields (blank = not used; serial and device ids are then derived from the MAC). */
data class StalkerExtras(
    val login: String = "",
    val password: String = "",
    val serial: String = "",
    val deviceId: String = "",
    val deviceId2: String = "",
) {
    /** Null when nothing is set. The address and MAC are filled in by the login. */
    fun toAccountTemplate(): top.iptv18.streams.core.data.stalker.StalkerAccount? =
        if (listOf(login, password, serial, deviceId, deviceId2).all { it.isBlank() }) null
        else top.iptv18.streams.core.data.stalker.StalkerAccount(
            "http://localhost/".toHttpUrlOrNull()!!, "",
            login.trim().ifEmpty { null }, password.ifEmpty { null }, serial.trim().ifEmpty { null },
            deviceId.trim().ifEmpty { null }, deviceId2.trim().ifEmpty { null },
        )
}

class PlaylistRepository(
    private val files: PlaylistFiles,
    private val db: StreamsDatabase,
    private val xtream: XtreamClient,
    private val vault: CredentialVault,
    private val settings: SettingsRepository,
    private val stalker: top.iptv18.streams.core.data.stalker.StalkerClient,
    private val options: OptionsRepository,
) {
    private val dao = db.playlists()
    private val sourceCache = concurrentMapOf<Long, PlaylistSource>()

    val playlists: Flow<List<Playlist>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    /** The selected playlist, falling back to the first one. Null when there are none. */
    val activePlaylist: Flow<Playlist?> = combine(settings.activePlaylistId, playlists) { id, list ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }

    suspend fun setActive(id: Long) = settings.setActivePlaylist(id)

    /** Validates the account against the server before saving it. */
    suspend fun addXtream(name: String, server: String, username: String, password: String): AddedPlaylist {
        if (server.isBlank()) throw UserFacingException("Enter the server address.")
        if (username.isBlank()) throw UserFacingException("Enter the username.")
        if (password.isBlank()) throw UserFacingException("Enter the password.")
        val base = XtreamUrls.normalizeServer(server)
            ?: throw UserFacingException("The server address is not valid. Example: http://example.com:8080")
        val credentials = XtreamCredentials(base, username.trim(), password)
        return AddedPlaylist(saveXtream(name, credentials), convertedToXtream = false)
    }

    /** M3U link. Xtream-style `get.php?username=&password=` links are saved as Xtream accounts (richer catalogue). */
    suspend fun addM3uUrl(name: String, url: String): AddedPlaylist {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) throw UserFacingException("Enter the playlist URL.")
        XtreamUrls.credentialsFromM3uUrl(trimmed)?.let { credentials ->
            val id = runCatching { saveXtream(name, credentials) }.getOrNull()
            if (id != null) return AddedPlaylist(id, convertedToXtream = true)
        }
        val parsed = trimmed.toHttpUrlOrNull() ?: throw UserFacingException("The playlist URL is not valid.")
        val id = dao.insert(
            PlaylistEntity(
                name = name.trim().ifEmpty { parsed.host },
                type = PlaylistType.M3U.name,
                serverUrl = "${parsed.scheme}://${parsed.host}",
                username = null,
                secret = vault.encrypt(trimmed),
                localFile = null,
                liveFormat = StreamFormat.TS.name,
                createdAt = nowMs(),
                lastSyncedAt = null,
                expiresAt = null,
                maxConnections = null,
                accountStatus = null,
            ),
        )
        settings.setActivePlaylist(id)
        return AddedPlaylist(id, convertedToXtream = false)
    }

    /**
     * Stalker portal (portal address + MAC): logs in first (finds the portal's API address), then saves it. The MAC
     * is stored encrypted. Requests for this playlist use the MAG set-top box User-Agent the portal expects (it can
     * be changed in the playlist's settings).
     */
    suspend fun addStalker(name: String, portal: String, mac: String, extras: StalkerExtras = StalkerExtras()): AddedPlaylist {
        if (portal.isBlank()) throw UserFacingException("Enter the portal address.")
        if (mac.isBlank()) throw UserFacingException("Enter the MAC address.")
        val account = stalker.login(portal, mac, extras.toAccountTemplate())
        val info = runCatching { stalker.accountInfo(account) }.getOrNull()
        val id = dao.insert(
            PlaylistEntity(
                name = name.trim().ifEmpty { account.apiUrl.host },
                type = PlaylistType.STALKER.name,
                serverUrl = account.apiUrl.toString(),
                username = account.login,
                secret = vault.encrypt(encodeStalker(account)),
                localFile = null,
                liveFormat = StreamFormat.TS.name,
                createdAt = nowMs(),
                lastSyncedAt = null,
                expiresAt = info?.expiresAtMs,
                maxConnections = null,
                accountStatus = info?.status,
            ),
        )
        options.set(Opt.P_USER_AGENT + id, top.iptv18.streams.core.data.stalker.StalkerClient.USER_AGENT)
        settings.setActivePlaylist(id)
        return AddedPlaylist(id, convertedToXtream = false)
    }

    /** Settings › Playlists › Stalker portal: checks the new portal / MAC first, then saves them. */
    suspend fun updateStalker(id: Long, portal: String, mac: String, extras: StalkerExtras? = null) {
        val entity = dao.get(id) ?: throw UserFacingException("This playlist no longer exists.")
        // Keeps the saved login / serial / device ids unless new ones are given.
        val current = (source(id) as? PlaylistSource.Stalker)?.account
        val template = extras?.toAccountTemplate() ?: current
        val account = stalker.login(portal, mac, template)
        val info = runCatching { stalker.accountInfo(account) }.getOrNull()
        dao.update(entity.copy(serverUrl = account.apiUrl.toString(), username = account.login, secret = vault.encrypt(encodeStalker(account)), expiresAt = info?.expiresAtMs ?: entity.expiresAt))
        sourceCache.remove(id)
    }

    /** The saved Stalker login extras (settings page, backups that include logins). */
    suspend fun stalkerAccount(id: Long): top.iptv18.streams.core.data.stalker.StalkerAccount? = (source(id) as? PlaylistSource.Stalker)?.account

    private fun encodeStalker(a: top.iptv18.streams.core.data.stalker.StalkerAccount): String = kotlinx.serialization.json.buildJsonObject {
        put("mac", kotlinx.serialization.json.JsonPrimitive(a.mac))
        a.login?.takeIf { it.isNotBlank() }?.let { put("login", kotlinx.serialization.json.JsonPrimitive(it)) }
        a.password?.takeIf { it.isNotEmpty() }?.let { put("password", kotlinx.serialization.json.JsonPrimitive(it)) }
        a.serial?.takeIf { it.isNotBlank() }?.let { put("serial", kotlinx.serialization.json.JsonPrimitive(it)) }
        a.deviceId?.takeIf { it.isNotBlank() }?.let { put("deviceId", kotlinx.serialization.json.JsonPrimitive(it)) }
        a.deviceId2?.takeIf { it.isNotBlank() }?.let { put("deviceId2", kotlinx.serialization.json.JsonPrimitive(it)) }
    }.toString()

    private fun decodeStalker(api: HttpUrl, text: String): top.iptv18.streams.core.data.stalker.StalkerAccount {
        if (!text.trimStart().startsWith("{")) return top.iptv18.streams.core.data.stalker.StalkerAccount(api, text) // saved by 0.7.0: MAC only
        val o = kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
        fun s(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content
        return top.iptv18.streams.core.data.stalker.StalkerAccount(api, s("mac").orEmpty(), s("login"), s("password"), s("serial"), s("deviceId"), s("deviceId2"))
    }

    /** Backup restore: saves a Stalker portal without contacting it (the following sync logs in). */
    suspend fun restoreStalker(name: String, apiUrl: String, mac: String, extras: StalkerExtras = StalkerExtras()): Long {
        val api = apiUrl.toHttpUrlOrNull() ?: throw UserFacingException("Invalid portal address in backup.")
        val account = (extras.toAccountTemplate() ?: top.iptv18.streams.core.data.stalker.StalkerAccount(api, mac)).copy(apiUrl = api, mac = mac)
        val id = dao.insert(
            PlaylistEntity(
                name = name, type = PlaylistType.STALKER.name, serverUrl = api.toString(), username = account.login,
                secret = vault.encrypt(encodeStalker(account)), localFile = null, liveFormat = StreamFormat.TS.name,
                createdAt = nowMs(), lastSyncedAt = null, expiresAt = null, maxConnections = null, accountStatus = null,
            ),
        )
        options.set(Opt.P_USER_AGENT + id, top.iptv18.streams.core.data.stalker.StalkerClient.USER_AGENT)
        return id
    }

    /** Decrypted MAC of a Stalker playlist (settings, backups that include logins). */
    suspend fun stalkerMac(id: Long): String? = (source(id) as? PlaylistSource.Stalker)?.account?.mac

    /** Lines of a stored M3U file (for sync). */
    fun openM3uFile(source: PlaylistSource.M3uFile): TextLines = files.open(source.path)

    /** M3U file picked from storage: copied into app-private storage so it stays readable. */
    suspend fun addM3uFile(name: String, file: PickedFile, displayName: String?): AddedPlaylist = withContext(Dispatchers.IO) {
        val target = files.import(file)
        val id = dao.insert(
            PlaylistEntity(
                name = name.trim().ifEmpty { displayName?.substringBeforeLast('.') ?: "My playlist" },
                type = PlaylistType.M3U.name,
                serverUrl = null,
                username = null,
                secret = null,
                localFile = target,
                liveFormat = StreamFormat.TS.name,
                createdAt = nowMs(),
                lastSyncedAt = null,
                expiresAt = null,
                maxConnections = null,
                accountStatus = null,
            ),
        )
        settings.setActivePlaylist(id)
        AddedPlaylist(id, convertedToXtream = false)
    }

    private suspend fun saveXtream(name: String, credentials: XtreamCredentials): Long {
        val account = xtream.authenticate(credentials)
        val format = if (account.allowedOutputFormats.isEmpty() || "ts" in account.allowedOutputFormats) StreamFormat.TS else StreamFormat.HLS
        val id = dao.insert(
            PlaylistEntity(
                name = name.trim().ifEmpty { credentials.baseUrl.host },
                type = PlaylistType.XTREAM.name,
                serverUrl = credentials.baseUrl.toString(),
                username = credentials.username,
                secret = vault.encrypt(credentials.password),
                localFile = null,
                liveFormat = format.name,
                createdAt = nowMs(),
                lastSyncedAt = null,
                expiresAt = account.expiresAtEpochSec?.times(1000),
                maxConnections = account.maxConnections,
                accountStatus = account.status,
                serverTimezone = account.serverTimezone,
            ),
        )
        settings.setActivePlaylist(id)
        return id
    }

    /** Backup restore: saves an Xtream account without contacting the server (the following sync validates it). */
    suspend fun restoreXtream(name: String, server: String, username: String, password: String, liveFormat: StreamFormat): Long {
        val base = XtreamUrls.normalizeServer(server) ?: throw UserFacingException("Invalid server address in backup.")
        return dao.insert(
            PlaylistEntity(
                name = name, type = PlaylistType.XTREAM.name, serverUrl = base.toString(), username = username,
                secret = vault.encrypt(password), localFile = null, liveFormat = liveFormat.name,
                createdAt = nowMs(), lastSyncedAt = null, expiresAt = null, maxConnections = null, accountStatus = null,
            ),
        )
    }

    /** Backup restore: saves an M3U link playlist. */
    suspend fun restoreM3uUrl(name: String, url: String): Long {
        val parsed = url.toHttpUrlOrNull() ?: throw UserFacingException("Invalid playlist URL in backup.")
        return dao.insert(
            PlaylistEntity(
                name = name, type = PlaylistType.M3U.name, serverUrl = "${parsed.scheme}://${parsed.host}", username = null,
                secret = vault.encrypt(url), localFile = null, liveFormat = StreamFormat.TS.name,
                createdAt = nowMs(), lastSyncedAt = null, expiresAt = null, maxConnections = null, accountStatus = null,
            ),
        )
    }

    /** Decrypted M3U link (for backups that include logins); null for file playlists. */
    suspend fun m3uUrl(id: Long): String? = (source(id) as? PlaylistSource.M3uUrl)?.url

    /** Decrypted Xtream password (for backups that include logins). */
    suspend fun xtreamPassword(id: Long): String? = (source(id) as? PlaylistSource.Xtream)?.credentials?.password

    /**
     * Account details for the account screen. Xtream: asks the server now (status, expiry, connections in use) and
     * includes the saved login; the password is shown only when the user reveals it. M3U: the link or file.
     */
    suspend fun accountInfo(id: Long): AccountInfo {
        val entity = dao.get(id) ?: throw UserFacingException("This playlist no longer exists.")
        return when (val source = source(id)) {
            is PlaylistSource.Xtream -> {
                val c = source.credentials
                val live = runCatching { xtream.authenticate(c) }
                val account = live.getOrNull()
                AccountInfo(
                    name = entity.name,
                    type = "Xtream Codes",
                    server = "${c.baseUrl.scheme}://${c.baseUrl.host}:${c.baseUrl.port}",
                    username = c.username,
                    password = c.password,
                    status = account?.status ?: entity.accountStatus,
                    expiresAtMs = account?.expiresAtEpochSec?.times(1000) ?: entity.expiresAt,
                    activeConnections = account?.activeConnections,
                    maxConnections = account?.maxConnections ?: entity.maxConnections,
                    isTrial = account?.isTrial,
                    createdAtMs = account?.createdAtEpochSec?.let { it * 1000 },
                    formats = account?.allowedOutputFormats.orEmpty(),
                    timezone = account?.serverTimezone ?: entity.serverTimezone,
                    serverTime = account?.serverTimeNow,
                    lastSyncedAtMs = entity.lastSyncedAt,
                    error = live.exceptionOrNull()?.let { (it as? XtreamException)?.message ?: "Could not reach the server." },
                )
            }
            is PlaylistSource.M3uUrl -> AccountInfo(name = entity.name, type = "M3U link", server = source.url, lastSyncedAtMs = entity.lastSyncedAt)
            is PlaylistSource.M3uFile -> AccountInfo(name = entity.name, type = "M3U file", server = source.path.substringAfterLast('/'), lastSyncedAtMs = entity.lastSyncedAt)
            is PlaylistSource.Stalker -> {
                val live = runCatching { stalker.accountInfo(source.account) }
                val info = live.getOrNull()
                AccountInfo(
                    name = entity.name,
                    type = "Stalker portal",
                    server = source.account.apiUrl.let { "${it.scheme}://${it.host}:${it.port}" },
                    username = source.account.mac,
                    status = info?.status ?: entity.accountStatus,
                    expiresAtMs = info?.expiresAtMs ?: entity.expiresAt,
                    lastSyncedAtMs = entity.lastSyncedAt,
                    error = live.exceptionOrNull()?.let { "Could not reach the portal." },
                )
            }
        }
    }

    suspend fun allEntities(): List<PlaylistEntity> = dao.all()

    suspend fun get(id: Long): Playlist? = dao.get(id)?.toModel()

    suspend fun setLiveFormat(id: Long, format: StreamFormat) = dao.updateLiveFormat(id, format.name)

    /** Settings › Playlists › name. */
    suspend fun rename(id: Long, name: String) {
        val entity = dao.get(id) ?: return
        val clean = name.trim()
        if (clean.isNotEmpty()) dao.update(entity.copy(name = clean))
    }

    /**
     * Settings › Playlists › Xtream Codes parameters: checks the new login with the server first, then saves it.
     * Empty [password] keeps the current one.
     */
    suspend fun updateXtream(id: Long, server: String, username: String, password: String) {
        val entity = dao.get(id) ?: throw UserFacingException("This playlist no longer exists.")
        val current = (source(id) as? PlaylistSource.Xtream)?.credentials ?: throw UserFacingException("This is not an Xtream Codes playlist.")
        val base = XtreamUrls.normalizeServer(server) ?: throw UserFacingException("The server address is not valid. Example: http://example.com:8080")
        if (username.isBlank()) throw UserFacingException("Enter the username.")
        val credentials = XtreamCredentials(base, username.trim(), password.ifEmpty { current.password })
        val account = xtream.authenticate(credentials)
        dao.update(
            entity.copy(
                serverUrl = credentials.baseUrl.toString(),
                username = credentials.username,
                secret = vault.encrypt(credentials.password),
                expiresAt = account.expiresAtEpochSec?.times(1000) ?: entity.expiresAt,
                maxConnections = account.maxConnections ?: entity.maxConnections,
                accountStatus = account.status ?: entity.accountStatus,
            ),
        )
        sourceCache.remove(id)
    }

    suspend fun delete(id: Long) {
        val entity = dao.get(id) ?: return
        db.maintenance().deletePlaylist(id)
        sourceCache.remove(id)
        entity.localFile?.let { runCatching { files.delete(it) } }
        if (settings.activePlaylistId.first() == id) {
            settings.setActivePlaylist(playlists.first().firstOrNull()?.id)
        }
    }

    /** Decrypted source for syncing/playback; cached in memory for the process lifetime. */
    suspend fun source(id: Long): PlaylistSource {
        sourceCache[id]?.let { return it }
        val entity = dao.get(id) ?: throw UserFacingException("This playlist no longer exists.")
        val source = when (PlaylistType.valueOf(entity.type)) {
            PlaylistType.XTREAM -> {
                val base = entity.serverUrl?.let { XtreamUrls.normalizeServer(it) }
                    ?: throw UserFacingException("The saved server address is invalid. Remove and add the playlist again.")
                val password = decryptOrFail(entity.secret)
                PlaylistSource.Xtream(XtreamCredentials(base, entity.username.orEmpty(), password))
            }
            PlaylistType.M3U -> entity.localFile?.let { PlaylistSource.M3uFile(it) }
                ?: PlaylistSource.M3uUrl(decryptOrFail(entity.secret))
            PlaylistType.STALKER -> {
                val api = entity.serverUrl?.toHttpUrlOrNull()
                    ?: throw UserFacingException("The saved portal address is invalid. Remove and add the playlist again.")
                PlaylistSource.Stalker(decodeStalker(api, decryptOrFail(entity.secret)))
            }
        }
        sourceCache[id] = source
        return source
    }

    private fun decryptOrFail(secret: String?): String = try {
        vault.decrypt(secret ?: throw IllegalStateException("missing secret"))
    } catch (e: Exception) {
        throw UserFacingException("Saved login could not be unlocked on this device. Remove and add the playlist again.", e)
    }
}

/** A file the user picked (Android: its content Uri). */
expect abstract class PickedFile {
    abstract override fun toString(): String
}

/** Line-by-line text with its own close (playlist files and downloads). */
class TextLines(val readLine: () -> String?, private val onClose: () -> Unit) : AutoCloseable {
    override fun close() = onClose()
}

/** App-private copies of M3U files the user picked. Android: files/playlists/<uuid>.m3u (PlaylistFiles.android.kt). */
interface PlaylistFiles {
    /** Copies [picked] into app storage and returns its path; UserFacingException when it is unreadable or empty. */
    fun import(picked: PickedFile): String
    fun open(path: String): TextLines
    fun delete(path: String)
}