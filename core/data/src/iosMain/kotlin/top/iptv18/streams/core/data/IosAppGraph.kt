package top.iptv18.streams.core.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import top.iptv18.streams.core.database.StreamsDatabase
import top.iptv18.streams.core.database.createStreamsDatabase
import top.iptv18.streams.core.data.stalker.StalkerClient
import top.iptv18.streams.core.data.stalker.StalkerVod
import top.iptv18.streams.source.xtream.UrlSessionSourceHttp
import top.iptv18.streams.source.xtream.XtreamClient
import kotlin.concurrent.Volatile

/**
 * The iOS dependency graph: the shared repositories wired as on Android (AppGraph.kt), with the iOS platform
 * pieces (URLSession, Keychain, Application Support files).
 * shortcut: wiring repeated from Android's AppGraph (both implement StreamsGraph); share the wiring if it starts to drift.
 */
class IosAppGraph(val userAgent: String) : StreamsGraph {
    override val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val database: StreamsDatabase by lazy { createStreamsDatabase() }

    // Settings › General / Playlists › User-Agent; blank = the app's own (same rule as Android's interceptor).
    private fun agent(): String =
        activePlaylistId?.let { options.options.value.userAgentFor(it) }?.ifBlank { null }
            ?: options.options.value.string(Opt.USER_AGENT).ifBlank { userAgent }

    private val sourceHttp by lazy { UrlSessionSourceHttp(::agent) }
    private val xtream: XtreamClient by lazy { XtreamClient(sourceHttp) }
    private val vault: CredentialVault by lazy { KeychainCredentialVault() }
    private val storeDir by lazy { appSupportDir() + "/datastore" }

    override val settings: SettingsRepository by lazy { SettingsRepository(preferencesStore("$storeDir/settings.preferences_pb")) }
    override val options: OptionsRepository by lazy { OptionsRepository(preferencesStore("$storeDir/options.preferences_pb"), appScope) }
    override val stalker: StalkerClient by lazy { StalkerClient(sourceHttp) }
    private val stalkerVod by lazy { StalkerVod(database, playlists, stalker, appScope) }
    override val playlists: PlaylistRepository by lazy { PlaylistRepository(IosPlaylistFiles(), database, xtream, vault, settings, stalker, options) }
    override val epg: EpgRepository by lazy { EpgRepository(database, playlists, vault, sourceHttp, appScope, options, stalker, xtream) }
    override val sync: SyncManager by lazy { SyncManager(database, playlists, xtream, sourceHttp, appScope, epg, options, stalker) }
    override val catalog: CatalogRepository by lazy { CatalogRepository(database, playlists, xtream, options, stalkerVod) }
    override val playback: PlaybackRepository by lazy { PlaybackRepository(database, playlists, options, stalker) }
    override val parental: ParentalRepository by lazy { ParentalRepository(database, settings) }
    override val backup: BackupRepository by lazy { BackupRepository(database, playlists, settings, options) }
    override val catchUp: CatchUpRepository by lazy { CatchUpRepository(catalog, playlists, epg, xtream, parental) }
    override val reminders: ReminderScheduler by lazy { IosReminders(database) }
    override val media: top.iptv18.streams.core.data.media.IosMediaDownloads by lazy { top.iptv18.streams.core.data.media.IosMediaDownloads(database, playback, appScope, ::agent) }

    /** The playlist in use (for its own User-Agent); kept current from [onAppStart]. */
    @Volatile
    override var activePlaylistId: Long? = null
        private set

    /** Call once when the app starts. */
    fun onAppStart() {
        appScope.launch { playlists.activePlaylist.collect { activePlaylistId = it?.id } }
        media.onAppStart()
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
    }
}
