package top.iptv18.streams.source.xtream

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.BufferedSource

/** [SourceHttp] over the app's OkHttp client (same connection pool, timeouts and headers as before). */
class OkHttpSourceHttp(private val http: OkHttpClient) : SourceHttp {
    override fun get(url: HttpUrl, headers: Map<String, String>): SourceResponse {
        val request = Request.Builder().url(url).get().apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        return OkHttpSourceResponse(http.newCall(request).execute())
    }
}

/** OkHttp's own decoding: charset from Content-Type, BOM, then UTF-8 (string() / charStream()). */
class OkHttpSourceResponse(private val response: Response) : SourceResponse(response.code) {
    override val body: BufferedSource get() = response.body.source()
    override fun readText(): String = response.body.string()
    override fun lineReader(): () -> String? = response.body.charStream().buffered(64 * 1024)::readLine
    override fun close() = response.close()
}

/** Android entry point, unchanged for callers: `XtreamClient(okHttpClient)`. */
fun XtreamClient(http: OkHttpClient): XtreamClient = XtreamClient(OkHttpSourceHttp(http))
