package top.iptv18.streams.core.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSTemporaryDirectory
import top.iptv18.streams.core.data.stalker.StalkerClient
import top.iptv18.streams.core.data.stalker.StalkerVod
import top.iptv18.streams.core.database.StreamsDatabase
import top.iptv18.streams.core.model.EpgState
import top.iptv18.streams.core.model.SyncState
import top.iptv18.streams.source.xtream.UrlSessionSourceHttp
import top.iptv18.streams.source.xtream.XtreamClient
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * End to end on iOS against tools/mock-xtream (CI starts it and writes its address to /tmp/mock-xtream-url):
 * URLSession transport, Xtream login, playlist sync into the bundled-SQLite database, XMLTV guide import.
 * Skipped when the file is missing (no mock server, e.g. a plain local run).
 */
class MockXtreamIosTest {
    @Test
    fun loginSyncAndGuideImport() = runBlocking {
        val marker = "/tmp/mock-xtream-url".toPath()
        if (!FileSystem.SYSTEM.exists(marker)) return@runBlocking
        val server = FileSystem.SYSTEM.read(marker) { readUtf8() }.trim()

        val dir = NSTemporaryDirectory() + "streams-test-" + randomUuid()
        FileSystem.SYSTEM.createDirectories(dir.toPath())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val db = Room.databaseBuilder<StreamsDatabase>(name = "$dir/test.db")
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        // The vault is not under test here (the Keychain needs an app); keep secrets in memory.
        val vault = object : CredentialVault {
            override fun encrypt(plain: String) = "t:$plain"
            override fun decrypt(sealed: String) = sealed.removePrefix("t:")
        }
        val options = OptionsRepository(preferencesStore("$dir/options.preferences_pb"), scope)
        val settings = SettingsRepository(preferencesStore("$dir/settings.preferences_pb"))
        val http = UrlSessionSourceHttp { "SolapuriStreams-test" }
        val xtream = XtreamClient(http)
        val stalker = StalkerClient(http)
        val playlists = PlaylistRepository(IosPlaylistFiles("$dir/playlists"), db, xtream, vault, settings, stalker, options)
        val epg = EpgRepository(db, playlists, vault, http, scope, options, stalker, xtream)
        val sync = SyncManager(db, playlists, xtream, http, scope, epg, options, stalker)
        StalkerVod(db, playlists, stalker, scope) // wiring check only

        try {
            val id = playlists.addXtream("Mock", server, "demo", "demo").id
            sync.start(id).join()
            when (val state = sync.state(id).first()) {
                is SyncState.Done -> assertTrue(state.counts.live > 0, "no live channels synced: $state")
                else -> fail("sync did not finish: $state")
            }
            assertTrue(db.channels().count(id) > 0)
            assertTrue(db.movies().count(id) > 0)
            assertTrue(db.series().count(id) > 0)

            epg.importNow(id)
            when (val state = epg.state(id).first()) {
                is EpgState.Done -> assertTrue(state.programmes > 0, "no programmes imported: $state")
                else -> fail("guide import did not finish: $state")
            }
        } finally {
            scope.cancel()
            db.close()
            FileSystem.SYSTEM.deleteRecursively(dir.toPath())
        }
    }
}
