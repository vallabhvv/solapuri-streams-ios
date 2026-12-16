package top.iptv18.streams.core.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.iptv18.streams.source.xtream.SourceHttp
import top.iptv18.streams.source.xtream.SourceResponse
import top.iptv18.streams.source.xtream.toHttpUrlOrNull
import top.iptv18.streams.core.database.EpgSourceEntity
import top.iptv18.streams.core.database.ProgrammeEntity
import top.iptv18.streams.core.database.StreamsDatabase
import top.iptv18.streams.core.database.toModel
import top.iptv18.streams.core.model.EpgState
import top.iptv18.streams.core.model.GuideSource
import top.iptv18.streams.core.model.Programme
import top.iptv18.streams.source.xmltv.XmltvItem
import top.iptv18.streams.source.xmltv.XmltvReader
import top.iptv18.streams.source.xtream.XtreamUrls

/**
 * TV guide: imports XMLTV sources into the database and answers "now playing" / time-window queries.
 * Only programmes for channels in the playlist and inside [PAST_DAYS]..[FUTURE_DAYS] around now are stored.
 */
class EpgRepository(
    private val db: StreamsDatabase,
    private val playlists: PlaylistRepository,
    private val vault: CredentialVault,
    private val http: SourceHttp,
    private val scope: CoroutineScope,
    private val options: OptionsRepository? = null,
    private val stalker: top.iptv18.streams.core.data.stalker.StalkerClient? = null,
    private val xtream: top.iptv18.streams.source.xtream.XtreamClient? = null,
) {
    private val _states = MutableStateFlow<Map<Long, EpgState>>(emptyMap())
    val states: StateFlow<Map<Long, EpgState>> = _states.asStateFlow()
    private val version = MutableStateFlow(0L)
    private val jobs = HashMap<Long, Job>()

    fun state(playlistId: Long): Flow<EpgState> = states.map { it[playlistId] ?: EpgState.Idle }.distinctUntilChanged()

    @JvmSynchronized
    fun start(playlistId: Long): Job {
        jobs[playlistId]?.takeIf { it.isActive }?.let { return it }
        val job = scope.launch(Dispatchers.IO) {
            try {
                set(playlistId, EpgState.Running(0, "starting"))
                set(playlistId, import(playlistId))
            } catch (e: CancellationException) {
                set(playlistId, EpgState.Idle)
                throw e
            } catch (e: Exception) {
                set(playlistId, EpgState.Failed(e.userMessage()))
            }
        }
        jobs[playlistId] = job
        return job
    }

    /** Runs (or joins) an import and waits for it; used by the background worker. */
    suspend fun importNow(playlistId: Long) = start(playlistId).join()

    private fun set(id: Long, state: EpgState) = _states.update { it + (id to state) }

    // --- sources ---------------------------------------------------------------------------------

    fun sources(playlistId: Long): Flow<List<GuideSource>> = db.epgSources().observe(playlistId).map { list ->
        list.map { GuideSource(it.id, it.playlistId, it.kind == PROVIDER, it.label, it.lastImportedAt, it.programmeCount, it.lastError) }
    }

    /** Replaces the playlist's own guide sources (called after each catalogue sync). Null URL = derived Xtream xmltv.php. */
    suspend fun registerProviderSources(playlistId: Long, urls: List<String?>) {
        val existing = db.epgSources().list(playlistId).filter { it.kind == PROVIDER }
        val wanted = urls.map { url -> url to (url?.let { labelFor(it) } ?: "Provider guide (xmltv.php)") }
        // Keep rows (and their stats) when the set is unchanged.
        val existingUrls = existing.map { it.secretUrl?.let { s -> runCatching { vault.decrypt(s) }.getOrNull() } }
        if (existingUrls.toSet() == urls.toSet() && existing.size == urls.size) return
        db.epgSources().deleteProviderSources(playlistId)
        wanted.forEach { (url, label) ->
            db.epgSources().insert(
                EpgSourceEntity(
                    playlistId = playlistId, kind = PROVIDER, label = label, secretUrl = url?.let { vault.encrypt(it) },
                    lastImportedAt = null, programmeCount = 0, lastError = null,
                ),
            )
        }
    }

    suspend fun addCustomSource(playlistId: Long, url: String): Long {
        val trimmed = url.trim()
        if (!(trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true))) {
            throw UserFacingException("Enter a guide URL starting with http:// or https://")
        }
        return db.epgSources().insert(
            EpgSourceEntity(
                playlistId = playlistId, kind = CUSTOM, label = labelFor(trimmed), secretUrl = vault.encrypt(trimmed),
                lastImportedAt = null, programmeCount = 0, lastError = null,
            ),
        )
    }

    suspend fun removeSource(id: Long) = db.epgSources().delete(id)

    /** Settings › EPG › Clear EPG: deletes all guide data of the playlist (the next update downloads it again). */
    suspend fun clear(playlistId: Long) {
        db.programmes().deleteStale(playlistId, Long.MAX_VALUE)
        archiveFetchedAt.keys.removeAll { it.startsWith("$playlistId|") }
        version.value = version.value + 1
    }

    // --- queries ---------------------------------------------------------------------------------

    /** Programme currently airing per guide key; refreshes every 30 s and after each import. */
    fun nowPlaying(playlistId: Long): Flow<Map<String, Programme>> = flow {
        var lastVersion = -1L
        var lastMinute = -1L
        while (true) {
            val now = nowMs()
            val minute = now / 30_000
            if (version.value != lastVersion || minute != lastMinute) {
                lastVersion = version.value
                lastMinute = minute
                emit(db.programmes().current(playlistId, now).associate { it.channelKey to it.toModel() })
            }
            delay(1_000)
        }
    }.flowOn(Dispatchers.IO).distinctUntilChanged()

    /** Version counter that changes after every import (for screens caching guide windows). */
    val updates: StateFlow<Long> = version.asStateFlow()

    suspend fun window(playlistId: Long, keys: Collection<String>, from: Long, to: Long): Map<String, List<Programme>> {
        if (keys.isEmpty()) return emptyMap()
        val result = HashMap<String, MutableList<Programme>>()
        keys.distinct().chunked(500).forEach { chunk ->
            db.programmes().inWindow(playlistId, chunk, from, to).forEach { p ->
                result.getOrPut(p.channelKey) { mutableListOf() } += p.toModel()
            }
        }
        return result
    }

    suspend fun schedule(playlistId: Long, key: String, from: Long, to: Long): List<Programme> =
        db.programmes().forChannel(playlistId, key, from, to).map { it.toModel() }

    // --- Stalker guide per channel ---------------------------------------------------------------

    /** Stalker playlists whose portal sends the guide per channel only (its whole-guide download is empty). */
    private val perChannelGuide = concurrentSetOf<Long>()

    /** "playlistId|channelKey" -> when its guide was last asked for. */
    private val fetchedAt = concurrentMapOf<String, Long>()

    private val perChannelLimit = kotlinx.coroutines.sync.Semaphore(4)

    /**
     * Stalker portals: makes sure the channels on screen ([keys], guide keys) have their programmes, asking the portal
     * per channel where the guide has nothing for them now. Other playlists: nothing to do.
     */
    fun requestChannels(playlistId: Long, keys: Collection<String>) {
        if (stalker == null || keys.isEmpty()) return
        scope.launch(Dispatchers.IO) { runCatching { ensureChannels(playlistId, keys) } }
    }

    /** As [requestChannels], waiting until the programmes are stored. */
    suspend fun ensureChannels(playlistId: Long, keys: Collection<String>) {
        val client = stalker ?: return
        val account = (playlists.source(playlistId) as? PlaylistSource.Stalker)?.account ?: return
        val now = nowMs()
        val due = keys.distinct().filter { key ->
            val id = "$playlistId|$key"
            val last = fetchedAt[id]
            if (last != null && now - last < REFETCH_MS) return@filter false
            fetchedAt[id] = now
            true
        }.take(MAX_PER_REQUEST)
        if (due.isEmpty()) return
        // Channels the whole-guide download already covers (now and two hours ahead) need nothing.
        val todo = if (playlistId in perChannelGuide) due else {
            val coveredNow = db.programmes().inWindow(playlistId, due, now, now + 1).mapTo(HashSet()) { it.channelKey }
            val coveredLater = db.programmes().inWindow(playlistId, due, now + 2 * 3_600_000L, now + 2 * 3_600_000L + 1).mapTo(HashSet()) { it.channelKey }
            due.filterNot { it in coveredNow && it in coveredLater }
        }
        if (todo.isEmpty()) return
        val found = kotlinx.coroutines.coroutineScope {
            todo.map { key ->
                async {
                    perChannelLimit.withPermit {
                        runCatching { client.shortEpg(account, key) }.getOrElse { fetchedAt.remove("$playlistId|$key"); emptyList() }
                    }
                }
            }.flatMap { it.await() }
        }
        if (found.isEmpty()) return
        db.programmes().upsert(found.map { p -> ProgrammeEntity(playlistId, p.channelId, p.startMs, p.stopMs, p.title, p.description, null, now) })
        version.update { it + 1 }
    }

    // --- Xtream archive per channel --------------------------------------------------------------

    /** "playlistId|channelId" -> when its archive listing was last asked for. */
    private val archiveFetchedAt = concurrentMapOf<String, Long>()

    private val archiveLimit = kotlinx.coroutines.sync.Semaphore(3)

    /**
     * Xtream playlists: fills the past days of the guide for [channels] that keep an archive, from the server's own
     * archive listing (the XMLTV guide usually starts today, so older days show no programmes). Times the guide
     * already has programmes for are left as they are. Other playlists: nothing to do.
     */
    fun requestArchive(playlistId: Long, channels: Collection<top.iptv18.streams.core.model.Channel>) {
        if (xtream == null || channels.none { it.catchupDays > 0 }) return
        scope.launch(Dispatchers.IO) { runCatching { ensureArchive(playlistId, channels) } }
    }

    /** As [requestArchive], waiting until the programmes are stored; true when the guide got new programmes. */
    suspend fun ensureArchive(playlistId: Long, channels: Collection<top.iptv18.streams.core.model.Channel>): Boolean {
        val client = xtream ?: return false
        val credentials = (playlists.source(playlistId) as? PlaylistSource.Xtream)?.credentials ?: return false
        val now = nowMs()
        val due = channels.filter { it.catchupDays > 0 && it.epgChannelId != null }.distinctBy { it.id }.filter { c ->
            val id = "$playlistId|${c.id}"
            val last = archiveFetchedAt[id]
            if (last != null && now - last < ARCHIVE_REFETCH_MS) return@filter false
            archiveFetchedAt[id] = now
            true
        }.take(MAX_PER_REQUEST)
        if (due.isEmpty()) return false
        val added = kotlinx.coroutines.coroutineScope {
            due.map { c ->
                async {
                    archiveLimit.withPermit {
                        val key = c.epgChannelId ?: return@withPermit 0
                        val entries = runCatching { client.archiveEpg(credentials, c.id) }.getOrElse {
                            archiveFetchedAt.remove("$playlistId|${c.id}")
                            return@withPermit 0
                        }
                        storeArchive(playlistId, key, archiveProgrammes(entries, key, now, c.catchupDays), now)
                    }
                }
            }.sumOf { it.await() }
        }
        if (added > 0) version.update { it + 1 }
        return added > 0
    }

    /** Stores the archive programmes that do not overlap one the guide already has; returns how many. */
    private suspend fun storeArchive(playlistId: Long, key: String, programmes: List<Programme>, generation: Long): Int {
        if (programmes.isEmpty()) return 0
        val taken = Intervals()
        db.programmes().forChannel(playlistId, key, programmes.minOf { it.startMs }, programmes.maxOf { it.stopMs })
            .forEach { taken[it.start] = it.stop }
        val fresh = programmes.sortedBy { it.startMs }.filter { p ->
            if (p.stopMs <= p.startMs) return@filter false
            val before = taken.floor(p.startMs)
            val after = taken.ceiling(p.startMs)
            val free = (before == null || before.second <= p.startMs) && (after == null || after.first >= p.stopMs)
            if (free) taken[p.startMs] = p.stopMs
            free
        }
        fresh.chunked(BATCH).forEach { chunk ->
            db.programmes().upsert(chunk.map { ProgrammeEntity(playlistId, key, it.startMs, it.stopMs, it.title, it.description, null, generation) })
        }
        return fresh.size
    }

    // --- import ----------------------------------------------------------------------------------

    private data class OpenSource(val entity: EpgSourceEntity?, val label: String, val open: () -> SourceResponse)

    /**
     * Settings › Appearance › Logos › Logos priority: "Prefer logos from EPG" uses the guide's logo wherever it has
     * one; otherwise the guide only fills in channels the playlist gives no logo.
     */
    private suspend fun applyGuideLogos(playlistId: Long, icons: Map<String, String>) {
        if (icons.isEmpty()) return
        val preferGuide = options?.options?.value?.bool(Opt.LOGOS_FROM_EPG) == true
        db.channels().logoRows(playlistId).forEach { row ->
            val key = row.epgChannelId ?: return@forEach
            val icon = icons[GuideMatcher.normalizeId(key)] ?: return@forEach
            if (preferGuide || row.logo.isNullOrBlank()) {
                if (row.logo != icon) db.channels().setLogo(playlistId, row.id, icon)
            }
        }
    }

    /** Stalker portal: the guide comes from the portal itself (two days ahead), keyed by channel id. */
    private suspend fun importStalker(playlistId: Long, account: top.iptv18.streams.core.data.stalker.StalkerAccount): EpgState {
        val client = stalker ?: throw UserFacingException("The portal guide is not available.")
        set(playlistId, EpgState.Running(0, "Portal guide"))
        val generation = nowMs()
        val list = client.epg(account, 48)
        list.chunked(BATCH).forEach { chunk ->
            db.programmes().upsert(chunk.map { p -> ProgrammeEntity(playlistId, p.channelId, p.startMs, p.stopMs, p.title, p.description, null, generation) })
        }
        if (list.isEmpty()) {
            // The portal does not send the whole guide at once: it is fetched channel by channel for the channels on
            // screen ([requestChannels]). Start again for them now.
            perChannelGuide += playlistId
            fetchedAt.keys.removeAll { it.startsWith("$playlistId|") }
            version.update { it + 1 }
            return EpgState.Done(0, 0, nowMs(), listOf(PER_CHANNEL_NOTE))
        }
        perChannelGuide -= playlistId
        db.programmes().deleteStale(playlistId, generation)
        version.update { it + 1 }
        return EpgState.Done(list.size, list.map { it.channelId }.distinct().size, nowMs(), emptyList())
    }

    private suspend fun import(playlistId: Long): EpgState {
        val source = playlists.source(playlistId)
        if (source is PlaylistSource.Stalker) return importStalker(playlistId, source.account)
        val sources = mutableListOf<OpenSource>()
        db.epgSources().list(playlistId).forEach { s ->
            val url = s.secretUrl?.let { runCatching { vault.decrypt(it) }.getOrNull() }
            when {
                url != null -> sources += OpenSource(s, s.label) { get(url) }
                s.kind == PROVIDER && source is PlaylistSource.Xtream ->
                    sources += OpenSource(s, s.label) { get(XtreamUrls.xmltv(source.credentials).toString()) }
            }
        }
        if (sources.isEmpty() && source is PlaylistSource.Xtream) {
            sources += OpenSource(null, "Provider guide (xmltv.php)") { get(XtreamUrls.xmltv(source.credentials).toString()) }
        }
        if (sources.isEmpty()) throw UserFacingException("No guide source. Add a guide (XMLTV) link in Settings.")

        val rows = db.channels().epgRows(playlistId)
        val matcher = GuideMatcher(rows.map { GuideMatcher.Row(it.id, it.name, it.epgChannelId) })
        if (!matcher.hasAnyKeys) throw UserFacingException("No channels to match with the guide. Update the playlist first.")

        val now = nowMs()
        val maxCatchupDays = 7L
        val from = now - maxOf(PAST_DAYS, maxCatchupDays) * DAY
        val to = now + FUTURE_DAYS * DAY
        val generation = now
        var total = 0
        var succeeded = 0
        val warnings = mutableListOf<String>()
        val buffer = ArrayList<ProgrammeEntity>(BATCH)
        // Channel logos from the guide (<channel><icon src=…/>), by normalised XMLTV id.
        val icons = HashMap<String, String>()

        suspend fun flush() {
            if (buffer.isEmpty()) return
            db.programmes().upsert(ArrayList(buffer))
            buffer.clear()
        }

        for (s in sources) {
            var count = 0
            try {
                set(playlistId, EpgState.Running(total, s.label))
                s.open().use { response ->
                    val reader = xmltvReaderOf(response)
                    while (true) {
                        when (val item = reader.next() ?: break) {
                            is XmltvItem.Channel -> {
                                matcher.onChannel(item.channel.id, item.channel.displayNames)
                                item.channel.icon?.let { icon -> GuideMatcher.normalizeId(item.channel.id).let { k -> if (k !in icons) icons[k] = icon } }
                            }
                            is XmltvItem.Programme -> {
                                val p = item.programme
                                if (p.stopMs <= from || p.startMs >= to) continue
                                val keys = matcher.keysFor(p.channelId)
                                if (keys.isEmpty()) continue
                                keys.forEach { key ->
                                    buffer += ProgrammeEntity(playlistId, key, p.startMs, p.stopMs, p.title, p.description, p.category, generation)
                                    count++
                                }
                                if (buffer.size >= BATCH) {
                                    flush()
                                    set(playlistId, EpgState.Running(total + count, s.label))
                                }
                            }
                        }
                    }
                }
                flush()
                total += count
                succeeded++
                s.entity?.let { db.epgSources().update(it.copy(lastImportedAt = nowMs(), programmeCount = count, lastError = null)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                flush()
                total += count
                val message = e.userMessage()
                warnings += "${s.label}: $message"
                s.entity?.let { db.epgSources().update(it.copy(lastError = message)) }
            }
        }

        matcher.assignedByName.forEach { (channelId, xmltvId) -> db.channels().setEpgChannelId(playlistId, channelId, xmltvId) }
        applyGuideLogos(playlistId, icons)
        if (succeeded == 0) throw UserFacingException(warnings.firstOrNull() ?: "The guide could not be loaded.")
        db.programmes().deleteStale(playlistId, generation)
        // Archive listings added before this import were replaced: asked again when the past is browsed.
        archiveFetchedAt.keys.removeAll { it.startsWith("$playlistId|") }
        version.update { it + 1 }
        return EpgState.Done(total, matcher.matchedKeyCount, nowMs(), warnings)
    }

    private fun get(url: String): SourceResponse {
        // Like OkHttp's Request.Builder().url(String): an address that is not http(s) is an IllegalArgumentException.
        val response = http.get(url.toHttpUrlOrNull() ?: throw IllegalArgumentException("Not an http(s) address"))
        if (!response.isSuccessful) {
            val code = response.code
            response.close()
            throw UserFacingException("The guide server answered HTTP $code.")
        }
        return response
    }

    /** Label shown in Settings: the host only (full URLs may contain credentials). */
    private fun labelFor(url: String): String = url.toHttpUrlOrNull()?.host ?: "Guide"

    companion object {
        const val PROVIDER = "PROVIDER"
        const val CUSTOM = "CUSTOM"
        private const val DAY = 86_400_000L
        private const val PAST_DAYS = 2L
        private const val FUTURE_DAYS = 4L
        private const val BATCH = 1_000

        /** Stalker per-channel guide: asked again after this long (a portal sends about the next ten hours). */
        private const val REFETCH_MS = 45 * 60_000L
        private const val MAX_PER_REQUEST = 60

        /** Xtream archive listing of a channel: asked again after this long. */
        private const val ARCHIVE_REFETCH_MS = 30 * 60_000L
        const val PER_CHANNEL_NOTE = "This portal sends the guide channel by channel: it loads for the channels you browse."
    }
}

/** The XMLTV reader for a guide download (Android: its XmlPullParser over the body, gzip detected). */
internal expect fun xmltvReaderOf(response: SourceResponse): XmltvReader

/** Start → stop of guide entries with floor/ceiling lookups (what java.util.TreeMap gave). */
internal class Intervals {
    private val starts = ArrayList<Long>()
    private val stops = HashMap<Long, Long>()

    operator fun set(start: Long, stop: Long) {
        if (stops.put(start, stop) == null) starts.add(-starts.binarySearch(start) - 1, start)
    }

    /** The entry with the greatest start <= [t]. */
    fun floor(t: Long): Pair<Long, Long>? {
        val i = starts.binarySearch(t).let { if (it >= 0) it else -it - 2 }
        return if (i < 0) null else starts[i].let { it to stops.getValue(it) }
    }

    /** The entry with the least start >= [t]. */
    fun ceiling(t: Long): Pair<Long, Long>? {
        val i = starts.binarySearch(t).let { if (it >= 0) it else -it - 1 }
        return if (i >= starts.size) null else starts[i].let { it to stops.getValue(it) }
    }
}