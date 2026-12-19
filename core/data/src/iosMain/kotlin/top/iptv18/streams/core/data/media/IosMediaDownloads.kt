@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package top.iptv18.streams.core.data.media

import kotlinx.cinterop.convert
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSError
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSLocale
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDataDelegateProtocol
import platform.Foundation.NSURLSessionDataTask
import platform.Foundation.NSURLSessionResponseAllow
import platform.Foundation.NSURLSessionResponseCancel
import platform.Foundation.NSURLSessionResponseDisposition
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSUserDomainMask
import platform.Foundation.closeFile
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.fileHandleForWritingAtPath
import platform.Foundation.seekToEndOfFile
import platform.Foundation.setValue
import platform.Foundation.truncateFileAtOffset
import platform.Foundation.writeData
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskInvalid
import platform.darwin.NSObject
import top.iptv18.streams.core.data.PlaybackRepository
import top.iptv18.streams.core.data.UserFacingException
import top.iptv18.streams.core.data.nowMs
import top.iptv18.streams.core.database.MediaJobEntity
import top.iptv18.streams.core.database.StreamsDatabase
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlaybackRequest
import kotlin.concurrent.Volatile

/**
 * iOS downloads (movies, episodes, catch-up) and live recordings, saved in the app's Documents/Solapuri/ (visible in
 * the Files app), following Android's MediaJobs: jobs in the database, one download at a time, recordings at once,
 * an interrupted download continues where it stopped (HTTP Range).
 * shortcut: jobs run while the app is open plus the short time iOS allows after leaving it (background task); HLS
 * (.m3u8) streams cannot be saved here yet, and a recording always opens its own provider connection.
 */
class IosMediaDownloads(
    private val db: StreamsDatabase,
    private val playback: PlaybackRepository,
    private val scope: CoroutineScope,
    private val userAgent: () -> String,
) : MediaDownloads {
    private val dao get() = db.mediaJobs()
    private val running = top.iptv18.streams.core.data.concurrentMapOf<Long, Job>()
    private val stopRequested = top.iptv18.streams.core.data.concurrentSetOf<Long>()
    private val downloadLock = Mutex()

    override val jobs: StateFlow<List<MediaJob>> = dao.observeAll()
        .map { list -> list.map { it.toModel() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    override val recordingChannels: Flow<Set<String>> =
        jobs.map { list -> list.filter { it.kind == MediaKind.RECORDING && it.active }.map { it.itemId }.toSet() }

    /** At start: jobs left running when the app was closed were interrupted. */
    fun onAppStart() {
        val processStart = nowMs()
        scope.launch {
            dao.active().filter { it.createdAt < processStart }.forEach { job ->
                dao.update(
                    job.copy(
                        status = MediaStatus.FAILED.name,
                        error = if (job.kind == MediaKind.RECORDING.name) "Stopped when the app was closed." else "Interrupted. Tap Retry to continue.",
                        finishedAt = nowMs(),
                    ),
                )
            }
        }
    }

    override suspend fun downloadMovie(playlistId: Long, movieId: String): Long {
        val movie = db.movies().get(playlistId, movieId) ?: throw UserFacingException("Movie not found. Refresh the playlist.")
        return enqueue(
            MediaJobEntity(
                kind = MediaKind.MOVIE.name, status = MediaStatus.QUEUED.name, title = movie.name, subtitle = null, image = movie.poster,
                playlistId = playlistId, contentKind = ContentKind.MOVIE.name, itemId = movie.id, contextId = null, startMs = null, endMs = null,
                stopAtMs = null, fileUri = null, folder = MOVIES, fileName = null, createdAt = nowMs(),
            ),
        )
    }

    override suspend fun downloadEpisode(playlistId: Long, episodeId: String): Long {
        val episode = db.episodes().get(playlistId, episodeId) ?: throw UserFacingException("Episode not found. Open the series again.")
        val series = db.series().get(playlistId, episode.seriesId)
        val seriesName = series?.name ?: "Series"
        return enqueue(
            MediaJobEntity(
                kind = MediaKind.EPISODE.name, status = MediaStatus.QUEUED.name,
                title = "S${two(episode.season)}E${two(episode.number)} · ${episode.title}", subtitle = seriesName, image = episode.image ?: series?.cover,
                playlistId = playlistId, contentKind = ContentKind.EPISODE.name, itemId = episode.id, contextId = episode.seriesId, startMs = null, endMs = null,
                stopAtMs = null, fileUri = null, folder = "$SERIES/${safeName(seriesName)}", fileName = null, createdAt = nowMs(),
            ),
        )
    }

    override suspend fun downloadCatchUp(request: PlaybackRequest, programme: String, channelName: String): Long {
        require(request.kind == ContentKind.CATCHUP)
        return enqueue(
            MediaJobEntity(
                kind = MediaKind.CATCHUP.name, status = MediaStatus.QUEUED.name, title = programme, subtitle = "$channelName · ${stamp(request.startMs ?: 0)}",
                image = null, playlistId = request.playlistId, contentKind = ContentKind.CATCHUP.name, itemId = request.itemId, contextId = request.contextId,
                startMs = request.startMs, endMs = request.endMs, stopAtMs = null, fileUri = null, folder = CATCH_UP, fileName = null, createdAt = nowMs(),
            ),
        )
    }

    override suspend fun record(playlistId: Long, channelId: String, stopAtMs: Long, programme: String?): Long {
        val channel = db.channels().get(playlistId, channelId) ?: throw UserFacingException("Channel not found. Refresh the playlist.")
        jobs.value.firstOrNull { it.kind == MediaKind.RECORDING && it.active && it.itemId == channelId }?.let { return it.id }
        val id = dao.insert(
            MediaJobEntity(
                kind = MediaKind.RECORDING.name, status = MediaStatus.QUEUED.name, title = programme?.takeIf { it.isNotBlank() } ?: channel.name,
                subtitle = channel.name, image = channel.logo, playlistId = playlistId, contentKind = ContentKind.LIVE.name, itemId = channel.id,
                contextId = null, startMs = nowMs(), endMs = null, stopAtMs = stopAtMs, fileUri = null,
                folder = RECORDINGS, fileName = null, createdAt = nowMs(),
            ),
        )
        start(id)
        return id
    }

    override fun stopRecording(id: Long) {
        stopRequested += id
    }

    override fun cancel(id: Long) {
        scope.launch {
            val job = dao.get(id) ?: return@launch
            if (job.kind == MediaKind.RECORDING.name) {
                stopRecording(id)
                return@launch
            }
            running.remove(id)?.cancel()
            job.fileUri?.let(::deleteFile)
            dao.update(job.copy(status = MediaStatus.CANCELLED.name, fileUri = null, finishedAt = nowMs()))
        }
    }

    override fun retry(id: Long) {
        scope.launch {
            val job = dao.get(id) ?: return@launch
            if (job.kind == MediaKind.RECORDING.name || running.containsKey(id)) return@launch
            dao.update(job.copy(status = MediaStatus.QUEUED.name, error = null, finishedAt = null))
            start(id)
        }
    }

    override fun remove(id: Long, deleteFile: Boolean) {
        scope.launch {
            val job = dao.get(id) ?: return@launch
            running.remove(id)?.cancel()
            if (deleteFile || job.status != MediaStatus.DONE.name) job.fileUri?.let(::deleteFile)
            dao.delete(id)
        }
    }

    private suspend fun enqueue(entity: MediaJobEntity): Long {
        jobs.value.firstOrNull { it.kind.name == entity.kind && it.itemId == entity.itemId && it.active && entity.kind != MediaKind.CATCHUP.name }
            ?.let { return it.id }
        val id = dao.insert(entity)
        start(id)
        return id
    }

    private fun start(id: Long) {
        running[id] = scope.launch {
            val background = withContext(Dispatchers.Main) { beginBackground() }
            try {
                val job = dao.get(id) ?: return@launch
                if (job.kind == MediaKind.RECORDING.name) record(job) else downloadLock.withLock { download(dao.get(id) ?: return@withLock) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                dao.get(id)?.let { dao.update(it.copy(status = MediaStatus.FAILED.name, error = e.message ?: "Something went wrong.", finishedAt = nowMs())) }
            } finally {
                running.remove(id)
                stopRequested.remove(id)
                withContext(Dispatchers.Main + kotlinx.coroutines.NonCancellable) { endBackground(background) }
            }
        }
    }

    private suspend fun download(start: MediaJobEntity) {
        var job = start.copy(status = MediaStatus.RUNNING.name, error = null)
        dao.update(job)
        val url = playback.downloadUrl(job.toRequest())
        if (isHls(url)) throw UserFacingException("This stream (HLS) cannot be saved on iPhone or iPad yet.")
        val extension = if (job.kind == MediaKind.CATCHUP.name) "ts" else extensionOf(url) ?: "mp4"
        val path = job.fileUri?.let(::pathOf) ?: run {
            val created = createFile(job.folder, fileNameFor(job, extension))
            job = job.copy(fileUri = uriOf(created), fileName = created.substringAfterLast('/'))
            dao.update(job)
            created
        }
        val have = if (job.bytes > 0) sizeOf(path) else 0L
        var total: Long? = null
        val done = fetch(url, path, have, shouldStop = null) { bytes, length ->
            total = length
            dao.progress(job.id, bytes, length)
        }
        if (total != null && done < total!!) throw UserFacingException("The download stopped early. Tap Retry to continue.")
        finish(job.copy(bytes = done, totalBytes = total ?: done))
    }

    private suspend fun record(start: MediaJobEntity) {
        var job = start.copy(status = MediaStatus.RUNNING.name)
        dao.update(job)
        val url = playback.downloadUrl(job.toRequest())
        if (isHls(url)) throw UserFacingException("This channel (HLS) cannot be recorded on iPhone or iPad yet.")
        val path = createFile(job.folder, fileNameFor(job, "ts"))
        job = job.copy(fileUri = uriOf(path), fileName = path.substringAfterLast('/'))
        dao.update(job)
        val stopAt = job.stopAtMs ?: (nowMs() + 4 * 3_600_000L)
        val shouldStop = { nowMs() >= stopAt || job.id in stopRequested }
        var written = 0L
        var failures = 0
        while (!shouldStop()) {
            val before = written
            try {
                written = fetch(url, path, written, shouldStop, appendAlways = true) { bytes, _ -> dao.progress(job.id, bytes, null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (shouldStop()) break
                if (written == before) failures++ else failures = 0
                if (failures >= 8) throw UserFacingException("The channel stopped sending video (${e.message}).")
                delay(1_500L * failures)
            }
            written = sizeOf(path)
        }
        if (written == 0L) {
            deleteFile(job.fileUri!!)
            throw UserFacingException("Nothing was recorded: the channel sent no video.")
        }
        finish(job.copy(bytes = written, totalBytes = written, stopAtMs = nowMs()))
    }

    /**
     * Streams [url] into [path] from byte [have] (Range when > 0) until it ends or [shouldStop]; [progress] about once a
     * second. Returns the file's size. [appendAlways]: a live stream continues the file whatever the server answers.
     */
    private suspend fun fetch(
        url: String,
        path: String,
        have: Long,
        shouldStop: (() -> Boolean)?,
        appendAlways: Boolean = false,
        progress: suspend (Long, Long?) -> Unit,
    ): Long {
        val sink = FileSink(path, have, appendAlways)
        val request = NSMutableURLRequest(uRL = NSURL.URLWithString(url) ?: throw UserFacingException("This address is not valid."))
        request.setValue(userAgent(), forHTTPHeaderField = "User-Agent")
        if (have > 0 && !appendAlways) request.setValue("bytes=$have-", forHTTPHeaderField = "Range")
        val session = NSURLSession.sessionWithConfiguration(
            NSURLSessionConfiguration.ephemeralSessionConfiguration.apply { timeoutIntervalForRequest = 60.0 },
            delegate = sink,
            delegateQueue = null,
        )
        val task = session.dataTaskWithRequest(request)
        val watcher = scope.launch {
            var last = -1L
            while (isActive) {
                delay(1_000)
                if (shouldStop?.invoke() == true) task.cancel()
                if (sink.bytes != last) {
                    last = sink.bytes
                    progress(sink.bytes, sink.total)
                }
            }
        }
        try {
            suspendCancellableCoroutine { cont ->
                sink.onDone = { error -> if (cont.isActive) cont.resumeWith(Result.success(error)) }
                cont.invokeOnCancellation { task.cancel() }
                task.resume()
            }.let { error ->
                sink.close()
                if (sink.status >= 400) throw UserFacingException("The provider answered ${sink.status} for this download.")
                if (error != null && shouldStop?.invoke() != true) throw UserFacingException(error)
            }
        } finally {
            watcher.cancel()
            sink.close()
            session.finishTasksAndInvalidate()
        }
        progress(sink.bytes, sink.total)
        return sink.bytes
    }

    private suspend fun finish(job: MediaJobEntity) {
        val latest = dao.get(job.id) ?: job
        dao.update(job.copy(status = MediaStatus.DONE.name, error = null, fileName = latest.fileName ?: job.fileName, finishedAt = nowMs()))
    }

    private fun fileNameFor(job: MediaJobEntity, extension: String): String {
        val base = when (job.kind) {
            MediaKind.EPISODE.name -> "${job.subtitle ?: "Series"} ${job.title.replace(" · ", " - ")}"
            MediaKind.CATCHUP.name -> "${job.subtitle?.substringBefore(" · ") ?: "Catch-up"} - ${job.title} - ${stamp(job.startMs ?: job.createdAt)}"
            MediaKind.RECORDING.name -> "${job.subtitle ?: "Recording"} - ${if (job.title != job.subtitle) "${job.title} - " else ""}${stamp(job.startMs ?: job.createdAt)}"
            else -> job.title
        }
        return safeName(base) + "." + extension
    }

    private fun MediaJobEntity.toRequest() =
        PlaybackRequest(playlistId, ContentKind.valueOf(contentKind), itemId, contextId, startMs, endMs, title)

    private fun MediaJobEntity.toModel() = MediaJob(
        id = id, kind = MediaKind.valueOf(kind), status = MediaStatus.valueOf(status), title = title, subtitle = subtitle, image = image,
        playlistId = playlistId, itemId = itemId, fileUri = fileUri, folder = folder, fileName = fileName, bytes = bytes,
        totalBytes = totalBytes, error = error, createdAt = createdAt, finishedAt = finishedAt, stopAtMs = stopAtMs, startMs = startMs,
    )

    private companion object {
        const val MOVIES = "Movie"
        const val SERIES = "Series"
        const val CATCH_UP = "Catch-Up"
        const val RECORDINGS = "Recordings"
    }
}

/** Receives a data task's bytes into a file (on the session's own queue). */
private class FileSink(private val path: String, private val have: Long, private val appendAlways: Boolean) : NSObject(), NSURLSessionDataDelegateProtocol {
    @Volatile var bytes = have
    @Volatile var total: Long? = null
    @Volatile var status = 0
    var onDone: (String?) -> Unit = {}
    private var handle: NSFileHandle? = null

    override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveResponse: NSURLResponse, completionHandler: (NSURLSessionResponseDisposition) -> Unit) {
        status = (didReceiveResponse as? NSHTTPURLResponse)?.statusCode?.toInt() ?: 200
        if (status >= 400) {
            completionHandler(NSURLSessionResponseCancel)
            return
        }
        val file = NSFileHandle.fileHandleForWritingAtPath(path)
        val append = appendAlways || (status == 206 && have > 0)
        if (append) file?.seekToEndOfFile() else {
            file?.truncateFileAtOffset(0u)
            bytes = 0
        }
        handle = file
        val length = didReceiveResponse.expectedContentLength.takeIf { it > 0 }
        total = length?.let { if (append && !appendAlways) have + it else if (appendAlways) null else it }
        completionHandler(NSURLSessionResponseAllow)
    }

    override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveData: NSData) {
        handle?.writeData(didReceiveData)
        bytes += didReceiveData.length.toLong()
    }

    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didCompleteWithError: NSError?) {
        onDone(didCompleteWithError?.localizedDescription)
    }

    fun close() {
        handle?.closeFile()
        handle = null
    }
}

private fun two(n: Int) = n.toString().padStart(2, '0')

private fun safeName(text: String): String =
    text.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().take(120).ifEmpty { "Video" }

private fun stamp(ms: Long): String = NSDateFormatter().apply {
    locale = NSLocale(localeIdentifier = "en_US_POSIX")
    dateFormat = "yyyy-MM-dd HHmm"
}.stringFromDate(NSDate.dateWithTimeIntervalSince1970(ms / 1000.0))

private fun isHls(url: String) = url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)

private fun extensionOf(url: String): String? =
    url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase()
        .takeIf { it in setOf("mp4", "mkv", "avi", "m4v", "mov", "webm", "ts") }

/** Documents/Solapuri/<folder>/<name>, with " (2)" etc. when the name is taken. */
private fun createFile(folder: String, name: String): String {
    val documents = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).first() as String
    val dir = "$documents/$MEDIA_ROOT/$folder"
    val files = NSFileManager.defaultManager
    files.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
    val stem = name.substringBeforeLast('.')
    val ext = name.substringAfterLast('.', "")
    var path = "$dir/$name"
    var n = 2
    while (files.fileExistsAtPath(path)) path = "$dir/$stem (${n++}).$ext"
    files.createFileAtPath(path, contents = null, attributes = null)
    return path
}

private fun uriOf(path: String): String = NSURL.fileURLWithPath(path).absoluteString ?: "file://$path"

private fun pathOf(uri: String): String = NSURL.URLWithString(uri)?.path ?: uri.removePrefix("file://")

private fun sizeOf(path: String): Long =
    (NSFileManager.defaultManager.attributesOfItemAtPath(path, error = null)?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L

private fun deleteFile(uri: String) {
    NSFileManager.defaultManager.removeItemAtPath(pathOf(uri), error = null)
}

/** A little more time to finish after the user leaves the app (iOS decides how long). */
private fun beginBackground(): ULong {
    val app = UIApplication.sharedApplication
    var id: ULong = UIBackgroundTaskInvalid
    id = app.beginBackgroundTaskWithExpirationHandler {
        app.endBackgroundTask(id)
        id = UIBackgroundTaskInvalid
    }
    return id
}

private fun endBackground(id: ULong) {
    if (id != UIBackgroundTaskInvalid) UIApplication.sharedApplication.endBackgroundTask(id)
}
