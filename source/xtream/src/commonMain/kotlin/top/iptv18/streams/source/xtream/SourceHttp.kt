package top.iptv18.streams.source.xtream

import okio.BufferedSource

/**
 * Blocking HTTP GET used by the playlist and portal clients (call it off the main thread).
 * Android: OkHttp (`OkHttpSourceHttp`); iOS: Foundation's URL loading. Network failures throw okio.IOException.
 */
interface SourceHttp {
    fun get(url: HttpUrl, headers: Map<String, String> = emptyMap()): SourceResponse
}

/** One response; closing it releases the connection. Read the body one way only. */
abstract class SourceResponse(val code: Int) : AutoCloseable {
    val isSuccessful: Boolean get() = code in 200..299

    /** Raw bytes. */
    abstract val body: BufferedSource

    /** The whole body as text, decoded with the server's charset (UTF-8 when it names none). */
    abstract fun readText(): String

    /** Line reader over the body (same decoding as [readText]); returns null at the end. */
    abstract fun lineReader(): () -> String?
}
