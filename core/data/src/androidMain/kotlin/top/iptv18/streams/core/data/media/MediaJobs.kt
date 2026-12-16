package top.iptv18.streams.core.data.media

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import top.iptv18.streams.core.data.PlaybackRepository
import top.iptv18.streams.core.data.UserFacingException
import top.iptv18.streams.core.database.MediaJobEntity
import top.iptv18.streams.core.database.StreamsDatabase
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlaybackRequest
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

enum class MediaKind { RECORDING, MOVIE, EPISODE, CATCHUP }
enum class MediaStatus { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

/** A download or recording as shown in the app. */
data class MediaJob(
    val id: Long,
    val kind: MediaKind,
    val status: MediaStatus,
    val title: String,
    val subtitle: String?,
    val image: String?,
    val playlistId: Long,
    val itemId: String,
    val fileUri: String?,
    val folder: String,
    val fileName: String?,
    val bytes: Long,
    val totalBytes: Long?,
    val error: String?,
    val createdAt: Long,
    val finishedAt: Long?,
    val stopAtMs: Long?,
    /** Catch-up: programme start; recordings: when recording began. */
    val startMs: Long? = null,
) {
    val active: Boolean get() = status == MediaStatus.QUEUED || status == MediaStatus.RUNNING
    val progress: Float? get() = totalBytes?.takeIf { it > 0 }?.let { (bytes.toFloat() / it).coerceIn(0f, 1f) }
    val location: String get() = "Download/${MediaStorage.ROOT}/$folder" + (fileName?.let { "/$it" } ?: "")

    /** Plays the saved file in the app's player. */
    fun playRequest(): PlaybackRequest? = fileUri?.let { PlaybackRequest(playlistId, ContentKind.LOCAL, it, titleHint = title) }
}

/**
 * Downloads (movies, episodes, catch-up) and live recordings, saved under Download/Solapuri/. Jobs are stored in the
 * database; a foreground service keeps the app running while any job is active. Downloads run one at a time (each
 * uses a connection to the provider); recordings start at once.
 */
class MediaJobs(
    private val context: Context,
    private val db: StreamsDatabase,
    private val playback: PlaybackRepository,
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
) {
    private val dao get() = db.mediaJobs()
    private val storage = MediaStorage(context)
    private val running = ConcurrentHashMap<Long, Job>()
    private val calls = ConcurrentHashMap<Long, Call>()
    private val stopRequested = ConcurrentHashMap.newKeySet<Long>()
    private val downloadLock = Mutex()

    val jobs: StateFlow<List<MediaJob>> = dao.observeAll()
        .map { list -> list.map { it.toModel() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Channel ids being recorded now (the player shows REC for them). */
    val recordingChannels: Flow<Set<String>> =
        jobs.map { list -> list.filter { it.kind == MediaKind.RECORDING && it.active }.map { it.itemId }.toSet() }

    /** At start: jobs left running by an earlier app process were interrupted. */
    fun onAppStart() {
        val processStart = System.currentTimeMillis()
        scope.launch {
            dao.active().filter { it.createdAt < processStart }.forEach { job ->
                dao.update(
                    job.copy(
                        status = MediaStatus.FAILED.name,
                        error = if (job.kind == MediaKind.RECORDING.name) "Stopped when the app was closed." else "Interrupted. Tap Retry to continue.",
                        finishedAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    // ---- starting jobs ----

    suspend fun downloadMovie(playlistId: Long, movieId: String): Long {
        val movie = db.movies().get(playlistId, movieId) ?: throw UserFacingException("Movie not found. Refresh the playlist.")
        return enqueue(
            MediaJobEntity(
                kind = MediaKind.MOVIE.name, status = MediaStatus.QUEUED.name, title = movie.name, subtitle = null, image = movie.poster,
                playlistId = playlistId, contentKind = ContentKind.MOVIE.name, itemId = movie.id, contextId = null, startMs = null, endMs = null,
                stopAtMs = null, fileUri = null, folder = MediaStorage.MOVIES, fileName = null, createdAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun downloadEpisode(playlistId: Long, episodeId: String): Long {
        val episode = db.episodes().get(playlistId, episodeId) ?: throw UserFacingException("Episode not found. Open the series again.")
        val series = db.series().get(playlistId, episode.seriesId)
        val seriesName = series?.name ?: "Series"
        return enqueue(
            MediaJobEntity(
                kind = MediaKind.EPISODE.name, status = MediaStatus.QUEUED.name,
                title = "S%02dE%02d · %s".format(episode.season, episode.number, episode.title), subtitle = seriesName, image = episode.image ?: series?.cover,
                playlistId = playlistId, contentKind = ContentKind.EPISODE.name, itemId = episode.id, contextId = episode.seriesId, startMs = null, endMs = null,
                stopAtMs = null, fileUri = null, folder = "${MediaStorage.SERIES}/${MediaStorage.safeName(seriesName)}", fileName = null,
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun downloadCatchUp(request: PlaybackRequest, programme: String, channelName: String): Long {
        require(request.kind == ContentKind.CATCHUP)
        return enqueue(
            MediaJobEntity(
                kind = MediaKind.CATCHUP.name, status = MediaStatus.QUEUED.name, title = programme, subtitle = "$channelName · ${stamp(request.startMs ?: 0)}",
                image = null, playlistId = request.playlistId, contentKind = ContentKind.CATCHUP.name, itemId = request.itemId, contextId = request.contextId,
                startMs = request.startMs, endMs = request.endMs, stopAtMs = null, fileUri = null, folder = MediaStorage.CATCH_UP, fileName = null,
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    /** Records a live channel from now until [stopAtMs]. */
    suspend fun record(playlistId: Long, channelId: String, stopAtMs: Long, programme: String?): Long {
        val channel = db.channels().get(playlistId, channelId) ?: throw UserFacingException("Channel not found. Refresh the playlist.")
        jobs.value.firstOrNull { it.kind == MediaKind.RECORDING && it.active && it.itemId == channelId }?.let { return it.id }
        val id = dao.insert(
            MediaJobEntity(
                kind = MediaKind.RECORDING.name, status = MediaStatus.QUEUED.name, title = programme?.takeIf { it.isNotBlank() } ?: channel.name,
                subtitle = channel.name, image = channel.logo, playlistId = playlistId, contentKind = ContentKind.LIVE.name, itemId = channel.id,
                contextId = null, startMs = System.currentTimeMillis(), endMs = null, stopAtMs = stopAtMs, fileUri = null,
                folder = MediaStorage.RECORDINGS, fileName = null, createdAt = System.currentTimeMillis(),
            ),
        )
        start(id)
        return id
    }

    /** Ends a recording now and keeps what was recorded. */
    fun stopRecording(id: Long) {
        stopRequested += id
        calls[id]?.cancel()
    }

    /** Stops a job; a cancelled download's partial file is deleted. */
    fun cancel(id: Long) {
        scope.launch {
            val job = dao.get(id) ?: return@launch
            if (job.kind == MediaKind.RECORDING.name) {
                stopRecording(id)
                return@launch
            }
            running.remove(id)?.cancel()
            calls.remove(id)?.cancel()
            job.fileUri?.let { storage.delete(Uri.parse(it)) }
            dao.update(job.copy(status = MediaStatus.CANCELLED.name, fileUri = null, finishedAt = System.currentTimeMillis()))
        }
    }

    /** Continues an interrupted or failed download where it stopped. */
    fun retry(id: Long) {
        scope.launch {
            val job = dao.get(id) ?: return@launch
            if (job.kind == MediaKind.RECORDING.name || running.containsKey(id)) return@launch
            dao.update(job.copy(status = MediaStatus.QUEUED.name, error = null, finishedAt = null))
            start(id)
        }
    }

    /** Removes the entry; [deleteFile] also deletes the saved video. */
    fun remove(id: Long, deleteFile: Boolean) {
        scope.launch {
            val job = dao.get(id) ?: return@launch
            running.remove(id)?.cancel()
            calls.remove(id)?.cancel()
            if (deleteFile || job.status != MediaStatus.DONE.name) job.fileUri?.let { storage.delete(Uri.parse(it)) }
            dao.delete(id)
        }
    }

    private suspend fun enqueue(entity: MediaJobEntity): Long {
        jobs.value.firstOrNull { it.kind.name == entity.kind && it.itemId == entity.itemId && it.active && entity.kind != MediaKind.CATCHUP.name }
            ?.let { return it.id } // already downloading
        val id = dao.insert(entity)
        start(id)
        return id
    }

    private fun start(id: Long) {
        MediaJobService.start(context)
        running[id] = scope.launch(Dispatchers.IO) {
            try {
                val job = dao.get(id) ?: return@launch
                if (job.kind == MediaKind.RECORDING.name) {
                    record(job)
                } else {
                    downloadLock.withLock { download(dao.get(id) ?: return@withLock) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                dao.get(id)?.let {
                    val failed = it.copy(status = MediaStatus.FAILED.name, error = e.userText(), finishedAt = System.currentTimeMillis())
                    dao.update(failed)
                    MediaNotifier.finished(context, failed.toModel(), ok = false)
                }
            } finally {
                running.remove(id)
                calls.remove(id)
                stopRequested.remove(id)
            }
        }
    }

    // ---- downloads ----

    private suspend fun download(start: MediaJobEntity) {
        var job = start.copy(status = MediaStatus.RUNNING.name, error = null)
        dao.update(job)
        val request = job.toRequest()
        val url = playback.downloadUrl(request)
        if (isHls(url)) {
            saveHls(job, url, until = { false })
            return
        }
        val extension = when (job.kind) {
            MediaKind.CATCHUP.name -> "ts"
            else -> extensionOf(url) ?: "mp4"
        }
        val uri = job.fileUri?.let(Uri::parse) ?: run {
            val (created, name) = storage.create(job.folder, fileNameFor(job, extension), MediaStorage.mimeFor(extension))
            job = job.copy(fileUri = created.toString(), fileName = name)
            dao.update(job)
            created
        }
        val have = storage.size(uri).takeIf { job.bytes > 0 } ?: 0L
        val call = http.newCall(Request.Builder().url(url).apply { if (have > 0) header("Range", "bytes=$have-") }.build())
        calls[job.id] = call
        currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
        call.execute().use { response ->
            if (!response.isSuccessful) throw UserFacingException("The provider answered ${response.code} for this download.")
            val append = response.code == 206 && have > 0
            val length = response.body.contentLength().takeIf { it > 0 }
            val total = length?.let { if (append) have + it else it }
            var done = if (append) have else 0L
            var lastSaved = 0L
            storage.open(uri, append).buffered(BUFFER).use { out ->
                response.body.byteStream().use { input ->
                    val buffer = ByteArray(BUFFER)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - lastSaved > 1_000) {
                            lastSaved = now
                            dao.progress(job.id, done, total)
                        }
                    }
                }
            }
            if (total != null && done < total) throw UserFacingException("The download stopped early. Tap Retry to continue.")
            finish(job.copy(bytes = done, totalBytes = total ?: done), uri)
        }
    }

    // ---- recordings ----

    private suspend fun record(start: MediaJobEntity) {
        var job = start.copy(status = MediaStatus.RUNNING.name)
        dao.update(job)
        val url = playback.downloadUrl(job.toRequest())
        val (uri, name) = storage.create(job.folder, fileNameFor(job, "ts"), MediaStorage.mimeFor("ts"))
        job = job.copy(fileUri = uri.toString(), fileName = name)
        dao.update(job)
        val written = AtomicLong()
        val out = storage.open(uri, append = false).buffered(BUFFER)
        val lock = Any()
        val write: (ByteArray, Int, Int) -> Unit = { b, o, l -> synchronized(lock) { out.write(b, o, l); written.addAndGet(l.toLong()) } }
        val stopAt = job.stopAtMs ?: (System.currentTimeMillis() + 4 * 3_600_000L)
        val shouldStop = { System.currentTimeMillis() >= stopAt || job.id in stopRequested }
        val progress = scope.launch {
            while (isActive) {
                delay(2_000)
                dao.progress(job.id, written.get(), null)
            }
        }
        var failures = 0
        try {
            while (!shouldStop()) {
                currentCoroutineContext().ensureActive()
                val before = written.get()
                try {
                    when {
                        // Watching this channel now: record the player's own stream (no second connection).
                        StreamTap.isOpen(url) -> {
                            val sink = StreamTap.Sink { b, o, l -> write(b, o, l) }
                            StreamTap.attach(url, sink)
                            try {
                                while (StreamTap.isOpen(url) && !shouldStop()) delay(250)
                            } finally {
                                StreamTap.detach(url, sink)
                            }
                        }
                        isHls(url) -> saveHls(job, url, until = shouldStop, write = write)
                        else -> streamTo(job.id, url, write, shouldStop)
                    }
                } catch (e: CancellationException) {
                    if (job.id in stopRequested) break else throw e
                } catch (e: Exception) {
                    if (shouldStop()) break
                    if (written.get() == before) failures++ else failures = 0
                    if (failures >= 8) throw UserFacingException("The channel stopped sending video (${e.userText()}).")
                    delay(1_500L * failures)
                }
            }
        } finally {
            progress.cancel()
            runCatching { synchronized(lock) { out.flush(); out.close() } }
        }
        if (written.get() == 0L) {
            storage.delete(uri)
            throw UserFacingException("Nothing was recorded: the channel sent no video.")
        }
        finish(job.copy(bytes = written.get(), totalBytes = written.get(), stopAtMs = System.currentTimeMillis()), uri)
    }

    /** Own connection to a live MPEG-TS stream, until [shouldStop]. */
    private suspend fun streamTo(id: Long, url: String, write: (ByteArray, Int, Int) -> Unit, shouldStop: () -> Boolean) {
        val call = http.newCall(Request.Builder().url(url).build())
        calls[id] = call
        // A blocking read cannot see the stop time: cancel the connection when it comes.
        val watchdog = scope.launch {
            while (isActive && !shouldStop()) delay(500)
            call.cancel()
        }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) throw UserFacingException("The provider answered ${response.code}.")
                response.body.byteStream().use { input ->
                    val buffer = ByteArray(BUFFER)
                    while (!shouldStop()) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        write(buffer, 0, n)
                    }
                }
            }
        } catch (e: java.io.IOException) {
            if (!shouldStop()) throw e
        } finally {
            watchdog.cancel()
            calls.remove(id, call)
        }
    }

    // ---- HLS (M3U playlists that only offer .m3u8) ----

    /**
     * Saves an HLS stream's MPEG-TS segments into one file: a VOD playlist to its end, a live one until [until].
     * Encrypted streams are not saved.
     */
    private suspend fun saveHls(
        job: MediaJobEntity,
        url: String,
        until: () -> Boolean,
        write: ((ByteArray, Int, Int) -> Unit)? = null,
    ) {
        var media = url.toHttpUrl()
        val first = get(media.toString())
        if ("#EXT-X-STREAM-INF" in first) {
            // Master playlist: take the highest-quality variant.
            val lines = first.lines()
            val best = lines.indices.filter { lines[it].startsWith("#EXT-X-STREAM-INF") }
                .maxByOrNull { Regex("BANDWIDTH=(\\d+)").find(lines[it])?.groupValues?.get(1)?.toLongOrNull() ?: 0 }
                ?.let { i -> lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") } }
                ?: throw UserFacingException("This stream has no playable variant.")
            media = media.resolve(best.trim()) ?: throw UserFacingException("This stream's address is not valid.")
        }
        var output: OutputStream? = null
        var uri: Uri? = null
        val sink: (ByteArray, Int, Int) -> Unit = write ?: run {
            val (created, name) = storage.create(job.folder, fileNameFor(job, "ts"), MediaStorage.mimeFor("ts"))
            uri = created
            dao.update(job.copy(fileUri = created.toString(), fileName = name))
            val out = storage.open(created, append = false).buffered(BUFFER)
            output = out
            val f: (ByteArray, Int, Int) -> Unit = { b, o, l -> out.write(b, o, l) }
            f
        }
        var last = -1L
        var bytes = 0L
        try {
            while (!until()) {
                currentCoroutineContext().ensureActive()
                val text = get(media.toString())
                if ("#EXT-X-KEY" in text && "METHOD=NONE" !in text) throw UserFacingException("This stream is encrypted and cannot be saved.")
                if ("#EXT-X-MAP" in text) throw UserFacingException("This stream's format cannot be saved yet.")
                val sequence = Regex("#EXT-X-MEDIA-SEQUENCE:(\\d+)").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val target = Regex("#EXT-X-TARGETDURATION:(\\d+)").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 6L
                val segments = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
                for ((i, segment) in segments.withIndex()) {
                    val number = sequence + i
                    if (number <= last) continue
                    if (until()) break
                    val segmentUrl = media.resolve(segment) ?: continue
                    val call = http.newCall(Request.Builder().url(segmentUrl).build())
                    calls[job.id] = call
                    call.execute().use { r ->
                        if (!r.isSuccessful) throw UserFacingException("The provider answered ${r.code}.")
                        r.body.byteStream().use { input ->
                            val buffer = ByteArray(BUFFER)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                sink(buffer, 0, n)
                                bytes += n
                            }
                        }
                    }
                    last = number
                    if (write == null) dao.progress(job.id, bytes, null)
                }
                if ("#EXT-X-ENDLIST" in text) break
                delay(target * 500)
            }
        } finally {
            output?.let { runCatching { it.flush(); it.close() } }
        }
        uri?.let { finish(job.copy(fileUri = it.toString(), bytes = bytes, totalBytes = bytes), it) }
    }

    private fun get(url: String): String =
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw UserFacingException("The provider answered ${r.code}.")
            r.body.string()
        }

    // ---- helpers ----

    private suspend fun finish(job: MediaJobEntity, uri: Uri) {
        storage.publish(uri)
        val latest = dao.get(job.id) ?: job
        val done = job.copy(
            status = MediaStatus.DONE.name, error = null, fileName = latest.fileName ?: job.fileName,
            fileUri = uri.toString(), finishedAt = System.currentTimeMillis(),
        )
        dao.update(done)
        MediaNotifier.finished(context, done.toModel(), ok = true)
    }

    private fun fileNameFor(job: MediaJobEntity, extension: String): String {
        val base = when (job.kind) {
            MediaKind.EPISODE.name -> "${job.subtitle ?: "Series"} ${job.title.replace(" · ", " - ")}"
            MediaKind.CATCHUP.name -> "${job.subtitle?.substringBefore(" · ") ?: "Catch-up"} - ${job.title} - ${stamp(job.startMs ?: job.createdAt)}"
            MediaKind.RECORDING.name -> "${job.subtitle ?: "Recording"} - ${if (job.title != job.subtitle) "${job.title} - " else ""}${stamp(job.startMs ?: job.createdAt)}"
            else -> job.title
        }
        return MediaStorage.safeName(base) + "." + extension
    }

    private fun stamp(ms: Long): String = SimpleDateFormat("yyyy-MM-dd HHmm", Locale.US).format(Date(ms))

    private fun isHls(url: String) = url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)

    private fun extensionOf(url: String): String? =
        url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase()
            .takeIf { it in setOf("mp4", "mkv", "avi", "m4v", "mov", "webm", "ts") }

    private fun Exception.userText(): String = (this as? UserFacingException)?.message
        ?: when (this) {
            is java.net.UnknownHostException -> "No internet connection."
            is java.net.SocketTimeoutException -> "The provider did not answer in time."
            is java.io.IOException -> "The connection was interrupted."
            else -> message ?: "Something went wrong."
        }

    private fun MediaJobEntity.toRequest() =
        PlaybackRequest(playlistId, ContentKind.valueOf(contentKind), itemId, contextId, startMs, endMs, title)

    private fun MediaJobEntity.toModel() = MediaJob(
        id = id, kind = MediaKind.valueOf(kind), status = MediaStatus.valueOf(status), title = title, subtitle = subtitle, image = image,
        playlistId = playlistId, itemId = itemId, fileUri = fileUri, folder = folder, fileName = fileName, bytes = bytes,
        totalBytes = totalBytes, error = error, createdAt = createdAt, finishedAt = finishedAt, stopAtMs = stopAtMs, startMs = startMs,
    )

    private companion object {
        const val BUFFER = 256 * 1024
    }
}
