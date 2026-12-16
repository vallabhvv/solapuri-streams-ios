package top.iptv18.streams.core.player

import android.content.Context
import android.content.pm.ApplicationInfo
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.bitmapFactoryMaxParallelism
import coil3.request.allowRgb565
import coil3.request.crossfade
import coil3.util.DebugLogger
import okhttp3.Dispatcher
import top.iptv18.streams.core.data.appGraph
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * The app-wide image loader for posters, covers and channel logos (used by Compose screens and the player
 * overlay alike): a fast artwork HTTP client (short timeouts, high per-host concurrency, dead-host fast-fail),
 * a 25% memory cache and a 256 MB disk cache. Debug builds log failed image requests.
 */
object StreamsImages {
    private const val DEAD_HOST_TTL_MS = 2 * 60_000L
    private const val MAX_DEAD_HOSTS = 200

    fun newImageLoader(context: Context): ImageLoader {
        val app = context.applicationContext
        val deadHosts = ConcurrentHashMap<String, Long>()
        val imageClient = app.appGraph.httpClient.newBuilder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .dispatcher(Dispatcher().apply {
                maxRequests = 64
                maxRequestsPerHost = 16
            })
            .addInterceptor { chain ->
                val req = chain.request()
                val key = "${req.url.host}:${req.url.port}"
                val now = System.currentTimeMillis()
                val failedAt = deadHosts[key]
                if (failedAt != null && now - failedAt < DEAD_HOST_TTL_MS) {
                    throw IOException("Artwork host temporarily unreachable ($key)")
                }
                try {
                    chain.proceed(req)
                } catch (e: IOException) {
                    if (e is UnknownHostException || e is ConnectException || e is SocketTimeoutException || e.cause is SocketTimeoutException) {
                        if (deadHosts.size >= MAX_DEAD_HOSTS) deadHosts.clear()
                        deadHosts[key] = System.currentTimeMillis()
                    }
                    throw e
                }
            }
            .build()
        val isTv = top.iptv18.streams.core.data.DeviceKind.isTv(app)
        return ImageLoader.Builder(app)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { imageClient })) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(app, 0.25).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(app.cacheDir.resolve("artwork"))
                    .maxSizeBytes(256L * 1024 * 1024)
                    .build()
            }
            // Parallel decoding keeps poster grids snappy while scrolling; TV disables crossfade and prefers RGB565.
            .bitmapFactoryMaxParallelism(4)
            .apply {
                if (isTv) {
                    crossfade(false)
                    allowRgb565(true)
                } else {
                    crossfade(120)
                }
            }
            .apply { if (app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) logger(DebugLogger()) }
            .build()
    }
}
