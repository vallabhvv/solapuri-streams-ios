package top.iptv18.streams.core.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import okhttp3.OkHttpClient
import top.iptv18.streams.core.database.StreamsDatabase
import top.iptv18.streams.core.database.create
import top.iptv18.streams.source.xtream.XtreamClient
import java.util.concurrent.TimeUnit

/**
 * Manual dependency graph (one instance per process, owned by the Application).
 * Kept deliberately simple; can be replaced by Hilt later without changing the classes it wires.
 */
class AppGraph(context: Context, val userAgent: String, private val updateConfig: top.iptv18.streams.core.data.update.UpdateConfig) : StreamsGraph {
    val appContext: Context = context.applicationContext

    override val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val database: StreamsDatabase by lazy { StreamsDatabase.create(appContext) }

    /** Shared HTTP client (catalogue, images, playback). Sends the app's own User-Agent. */
    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                val request = chain.request()
                // Settings › General / Playlists › User-Agent; blank = the app's own.
                val agent = activePlaylistId?.let { options.options.value.userAgentFor(it) }?.ifBlank { null }
                    ?: options.options.value.string(Opt.USER_AGENT).ifBlank { userAgent }
                chain.proceed(
                    if (request.header("User-Agent") == null) request.newBuilder().header("User-Agent", agent).build() else request,
                )
            }
            .build()
    }

    private val sourceHttp by lazy { top.iptv18.streams.source.xtream.OkHttpSourceHttp(httpClient) }
    private val xtream: XtreamClient by lazy { XtreamClient(sourceHttp) }
    private val vault: CredentialVault by lazy { KeystoreCredentialVault() }

    override val settings: SettingsRepository by lazy { SettingsRepository(appContext) }

    /** The user's settings (Settings screens); [OptionsRepository.options] is always current. */
    override val options: OptionsRepository by lazy { OptionsRepository(appContext, appScope) }
    /** Stalker / Ministra portals (portal address + MAC). */
    override val stalker: top.iptv18.streams.core.data.stalker.StalkerClient by lazy { top.iptv18.streams.core.data.stalker.StalkerClient(httpClient) }
    private val stalkerVod by lazy { top.iptv18.streams.core.data.stalker.StalkerVod(database, playlists, stalker, appScope) }
    override val playlists: PlaylistRepository by lazy { PlaylistRepository(AndroidPlaylistFiles(appContext), database, xtream, vault, settings, stalker, options) }
    override val epg: EpgRepository by lazy { EpgRepository(database, playlists, vault, sourceHttp, appScope, options, stalker, xtream) }
    override val sync: SyncManager by lazy { SyncManager(database, playlists, xtream, sourceHttp, appScope, epg, options, stalker) }
    override val catalog: CatalogRepository by lazy { CatalogRepository(database, playlists, xtream, options, stalkerVod) }
    override val playback: PlaybackRepository by lazy { PlaybackRepository(database, playlists, options, stalker) }
    override val parental: ParentalRepository by lazy { ParentalRepository(database, settings) }
    override val backup: BackupRepository by lazy { BackupRepository(database, playlists, settings, options) }
    override val catchUp: CatchUpRepository by lazy { CatchUpRepository(catalog, playlists, epg, xtream, parental) }
    val updater: top.iptv18.streams.core.data.update.AppUpdater by lazy {
        top.iptv18.streams.core.data.update.AppUpdater(appContext, httpClient, appScope, updateConfig)
    }

    /** Programme reminders set in the TV guide. */
    override val reminders: ReminderRepository by lazy { ReminderRepository(appContext, database) }

    /** True while one of the app's screens is on screen (reminder pop-ups instead of notifications). */
    val appVisible = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Downloads (movies, episodes, catch-up) and live recordings, saved to Download/Solapuri. */
    override val media: top.iptv18.streams.core.data.media.MediaJobs by lazy {
        top.iptv18.streams.core.data.media.MediaJobs(appContext, database, playback, httpClient, appScope)
    }

    /** The playlist in use (for its own User-Agent); kept current from [onAppStart]. */
    @Volatile
    override var activePlaylistId: Long? = null
        private set

    /** Call once from Application.onCreate. */
    fun onAppStart() {
        appScope.launch { playlists.activePlaylist.collect { activePlaylistId = it?.id } }
        AutoStart.register(appContext, this)
        // Parental controls › Don't require PIN after unlocking: lock again after the chosen time.
        appScope.launch {
            parental.unlocked.collectLatest { unlocked ->
                val minutes = options.options.value.pinGrace.minutes
                if (unlocked && minutes != Int.MAX_VALUE) {
                    kotlinx.coroutines.delay(minutes * 60_000L)
                    parental.lock()
                }
            }
        }
        media.onAppStart()
        GuideRefreshWorker.schedule(appContext)
        updater.checkIfDue() // direct builds: look for a new version (at most every 6 hours)
        (appContext as? android.app.Application)?.registerActivityLifecycleCallbacks(AppVisibilityTracker(parental, appVisible))
    }
}

/** Implemented by the Application so activities and library code can reach the graph. */
interface AppGraphOwner {
    val graph: AppGraph
}

val Context.appGraph: AppGraph
    get() = (applicationContext as AppGraphOwner).graph
