package top.iptv18.streams.core.data

import kotlinx.coroutines.CoroutineScope
import top.iptv18.streams.core.database.StreamsDatabase
import top.iptv18.streams.core.data.stalker.StalkerClient

/**
 * The shared part of the app graph: what screens and view models on both platforms use.
 * Android: AppGraph (adds notifications, downloads, updater, player pieces); iOS: IosAppGraph.
 */
interface StreamsGraph {
    val appScope: CoroutineScope
    val database: StreamsDatabase
    val settings: SettingsRepository
    val options: OptionsRepository
    val stalker: StalkerClient
    val playlists: PlaylistRepository
    val epg: EpgRepository
    val sync: SyncManager
    val catalog: CatalogRepository
    val playback: PlaybackRepository
    val parental: ParentalRepository
    val backup: BackupRepository
    val catchUp: CatchUpRepository
    val reminders: ReminderScheduler
    val media: top.iptv18.streams.core.data.media.MediaDownloads
    /** The playlist in use. */
    val activePlaylistId: Long?
}