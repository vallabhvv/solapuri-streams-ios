@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package top.iptv18.streams.source.xtream

import okio.BufferedSource
import okio.FileSystem
import okio.IOException
import okio.Path.Companion.toPath
import okio.buffer
import platform.Foundation.HTTPShouldHandleCookies
import platform.Foundation.NSFileManager
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSUUID
import platform.Foundation.downloadTaskWithRequest
import platform.Foundation.setValue
import platform.darwin.DISPATCH_TIME_FOREVER
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait

/**
 * [SourceHttp] over NSURLSession, set up like the Android OkHttp client: 60 s without data = timeout, redirects
 * followed, no cookie store or cache; a missing User-Agent header gets [userAgent]. Bodies are downloaded to a
 * temporary file first (playlists and guides can be hundreds of MB) and read from there; closing deletes it.
 */
class UrlSessionSourceHttp(private val userAgent: () -> String) : SourceHttp {
    private val session = NSURLSession.sessionWithConfiguration(
        NSURLSessionConfiguration.ephemeralSessionConfiguration.apply {
            timeoutIntervalForRequest = 60.0
            HTTPShouldSetCookies = false
            URLCache = null
            requestCachePolicy = NSURLRequestReloadIgnoringLocalCacheData
        },
    )

    override fun get(url: HttpUrl, headers: Map<String, String>): SourceResponse {
        val nsUrl = NSURL.URLWithString(url.toString()) ?: throw IOException("Invalid address")
        val request = NSMutableURLRequest(uRL = nsUrl)
        request.HTTPShouldHandleCookies = false
        headers.forEach { (k, v) -> request.setValue(v, forHTTPHeaderField = k) }
        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) request.setValue(userAgent(), forHTTPHeaderField = "User-Agent")

        val done = dispatch_semaphore_create(0)
        var file: String? = null
        var status = 0
        var charset: String? = null
        var failure: String? = null
        session.downloadTaskWithRequest(request) { location, response, error ->
            if (location != null) {
                // The download is deleted when this handler returns: keep it.
                val target = NSTemporaryDirectory() + "src-" + NSUUID().UUIDString
                if (NSFileManager.defaultManager.moveItemAtURL(location, NSURL.fileURLWithPath(target), null)) file = target
            }
            (response as? NSHTTPURLResponse)?.let {
                status = it.statusCode.toInt()
                charset = it.textEncodingName
            }
            failure = error?.localizedDescription
            dispatch_semaphore_signal(done)
        }.resume()
        dispatch_semaphore_wait(done, DISPATCH_TIME_FOREVER)

        val path = file
        if (failure != null || path == null) {
            path?.let { FileSystem.SYSTEM.delete(it.toPath(), mustExist = false) }
            throw IOException(failure ?: "No answer from the server")
        }
        return FileResponse(status, path, charset)
    }
}

private class FileResponse(code: Int, private val path: String, private val charset: String?) : SourceResponse(code) {
    private var opened: BufferedSource? = null

    override val body: BufferedSource
        get() = opened ?: FileSystem.SYSTEM.source(path.toPath()).buffer().also { opened = it }

    /** UTF-8 (a BOM is skipped) unless the server names ISO-8859-1 / Latin-1. */
    override fun readText(): String {
        val bytes = body.readByteArray()
        val latin1 = charset?.lowercase()?.let { it == "iso-8859-1" || it == "latin1" || it == "us-ascii" } == true
        if (latin1) return CharArray(bytes.size) { (bytes[it].toInt() and 0xFF).toChar() }.concatToString()
        val bom = bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        return bytes.decodeToString(if (bom) 3 else 0, bytes.size)
    }

    // shortcut: UTF-8 lines ("\n" or "\r\n"); M3U playlists are UTF-8. Add charset/"\r" handling if a provider differs.
    override fun lineReader(): () -> String? = { body.readUtf8Line() }

    override fun close() {
        runCatching { opened?.close() }
        FileSystem.SYSTEM.delete(path.toPath(), mustExist = false)
    }
}
