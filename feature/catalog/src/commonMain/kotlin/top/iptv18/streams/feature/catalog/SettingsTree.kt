package top.iptv18.streams.feature.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.data.AppOptions
import top.iptv18.streams.core.data.BufferSize
import top.iptv18.streams.core.data.ChannelSort
import top.iptv18.streams.core.data.FontSize
import top.iptv18.streams.core.data.GroupSort
import top.iptv18.streams.core.data.ManagedGroup
import top.iptv18.streams.core.data.Opt
import top.iptv18.streams.core.data.GuideKeyAction
import top.iptv18.streams.core.data.PlayerKeyAction
import top.iptv18.streams.core.data.RemoteMap
import top.iptv18.streams.core.data.PinGrace
import top.iptv18.streams.core.data.ThemeColor
import top.iptv18.streams.core.data.update.UpdateState
import top.iptv18.streams.core.data.userMessage
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.GuideSource
import top.iptv18.streams.core.model.PlayerMode
import top.iptv18.streams.core.model.PlaylistType
import top.iptv18.streams.core.model.StreamFormat
import top.iptv18.streams.core.model.SyncState

// ---------------------------------------------------------------------------------------------------------------
// One settings tree for TV and phone (see analysis/tv-interface-spec.md › Settings). Each app only draws it.
// ---------------------------------------------------------------------------------------------------------------

sealed interface SettingItem { val id: String }

/** Small coloured section title inside a page. */
data class SetHeader(override val id: String, val text: String) : SettingItem

/** Opens another page. */
data class SetLink(override val id: String, val title: String, val subtitle: String?, val target: String, val enabled: Boolean = true) : SettingItem

data class SetToggle(
    override val id: String,
    val title: String,
    val subtitle: String?,
    val checked: Boolean,
    val enabled: Boolean = true,
    val onChange: (Boolean) -> Unit,
) : SettingItem

/** Pick one of [options] (value to label); shown as a sub-list with radio buttons. */
data class SetChoice(
    override val id: String,
    val title: String,
    val options: List<Pair<String, String>>,
    val selected: String,
    val note: String? = null,
    val enabled: Boolean = true,
    val onPick: (String) -> Unit,
) : SettingItem {
    val selectedLabel: String get() = options.firstOrNull { it.first == selected }?.second ?: selected
}

/** Edit a text value in a small dialog; [secret] hides it. */
data class SetText(
    override val id: String,
    val title: String,
    val value: String,
    val hint: String? = null,
    val secret: Boolean = false,
    /** Shown under the title instead of the value (for example "Not set"). */
    val display: String? = null,
    val onSave: (String) -> Unit,
) : SettingItem

data class SetAction(
    override val id: String,
    val title: String,
    val subtitle: String? = null,
    /** Asked before running (for example "Delete this playlist?"). */
    val confirm: String? = null,
    val destructive: Boolean = false,
    /** Drawn with the accent colour (for example "Apply changes"). */
    val highlight: Boolean = false,
    val onClick: () -> Unit,
) : SettingItem

data class SetInfo(override val id: String, val title: String, val value: String) : SettingItem

/**
 * A row that can be moved up and down (Manage groups › Reorder groups). TV: OK picks it up, Up/Down move it, OK
 * drops it. Phone: arrow buttons.
 */
data class SetMove(override val id: String, val title: String, val onMove: (Int) -> Unit) : SettingItem

data class SettingsPage(val id: String, val title: String, val items: List<SettingItem>)

/** What only the app can do (screens and system dialogs). */
interface SettingsHost {
    fun addPlaylist()
    fun showAccount(playlistId: Long)
    fun pinSetup(mode: PinSetupMode)
    fun unlockPin()
    fun licences()
    fun openWebsite(url: String)
    /** Downloads and installs an available update (needs the screen for Android's install prompt). */
    fun installUpdate(release: top.iptv18.streams.core.data.update.AppRelease)
    /** Back up / restore are offered only where the app supports them (null = not shown). */
    val backup: (() -> Unit)? get() = null
    val restore: (() -> Unit)? get() = null
    /** Settings › Appearance › Logos › Clear logos cache. */
    val clearImageCache: (() -> Unit)? get() = null
    /** Phones (picture-in-picture on Home) or TV boxes (auto start, exit confirmation). */
    val isTv: Boolean get() = false
}

/** Everything the pages show, collected once per screen. */
data class SettingsInputs(
    val options: AppOptions,
    val rows: List<PlaylistRow>,
    val sources: List<GuideSource>,
    val playerMode: PlayerMode,
    val pinSet: Boolean,
    val unlocked: Boolean,
    val lockable: List<LockableCategory>,
    val update: UpdateState,
    val updatesEnabled: Boolean,
    val version: String,
    val website: String,
)

/** Collects [SettingsInputs] and returns a page builder for the current values. */
@Composable
fun rememberSettingsTree(version: String, website: String, host: SettingsHost): Pair<SettingsInputs, SettingsBuilder> {
    val settings = sharedViewModel { SettingsViewModel(it) }
    val parental = sharedViewModel { ParentalViewModel(it) }
    val updates = rememberAppUpdates()
    val graph = LocalStreamsGraph.current
    val options by graph.options.options.collectAsStateWithLifecycle()
    val rows by settings.rows.collectAsStateWithLifecycle()
    val sources by settings.guideSources.collectAsStateWithLifecycle()
    val playerMode by settings.playerMode.collectAsStateWithLifecycle()
    val pinSet by parental.pinSet.collectAsStateWithLifecycle()
    val unlocked by parental.unlocked.collectAsStateWithLifecycle()
    val lockable by parental.categories.collectAsStateWithLifecycle()
    val update by updates.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val inputs = SettingsInputs(options, rows, sources, playerMode, pinSet, unlocked, lockable, update, updates.enabled, version, website)
    val builder = remember(settings, parental, updates, host) { SettingsBuilder(graph, settings, parental, updates, host, scope) }
    return inputs to builder
}

class SettingsBuilder(
    private val graph: StreamsGraph,
    private val settings: SettingsViewModel,
    private val parental: ParentalViewModel,
    private val updates: AppUpdates,
    private val host: SettingsHost,
    private val scope: CoroutineScope,
) {
    private val opts get() = graph.options

    private fun launch(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                settings.report(e.userMessage())
            }
        }
    }

    // Small helpers so each option is one line.
    private fun toggle(i: SettingsInputs, key: String, title: String, subtitle: String? = null, enabled: Boolean = true) =
        SetToggle(key, title, subtitle, i.options.bool(key), enabled) { v -> launch { opts.set(key, v) } }

    private fun numbers(i: SettingsInputs, key: String, title: String, values: List<Int>, label: (Int) -> String = { it.toString() }, note: String? = null, enabled: Boolean = true) =
        SetChoice(key, title, values.map { it.toString() to label(it) }, i.options.int(key).toString(), note, enabled) { v -> launch { opts.set(key, v.toInt()) } }

    private inline fun <reified E : Enum<E>> choice(i: SettingsInputs, key: String, title: String, current: E, crossinline label: (E) -> String, values: List<E> = enumValues<E>().toList(), note: String? = null) =
        SetChoice(key, title, values.map { it.name to label(it) }, current.name, note) { v -> launch { opts.set(key, v) } }

    /** Xtream Codes parameters being edited (applied together with "Apply changes"). */
    private data class XtreamDraft(val server: String, val user: String, val pass: String)
    private val drafts = mutableStateMapOf<Long, XtreamDraft>()

    /** Groups of a playlist (Manage groups), kept current while Settings is open. */
    private val groups = mutableStateMapOf<String, List<ManagedGroup>>()
    private val watching = HashSet<String>()

    /** Reorder groups: the order on screen changes at once; it is saved once the moves pause (one write). */
    private val orderSaves = HashMap<String, kotlinx.coroutines.Job>()
    private val orderLock = kotlinx.coroutines.sync.Mutex()

    private fun groupsOf(pid: Long, kind: ContentKind): List<ManagedGroup>? {
        val key = "$pid/${kind.name}"
        if (watching.add(key)) scope.launch {
            graph.catalog.managedGroups(pid, kind).collect { if (orderSaves[key]?.isActive != true) groups[key] = it }
        }
        return groups[key]
    }

    private fun moveGroup(pid: Long, kind: ContentKind, categoryId: String, delta: Int) {
        val key = "$pid/${kind.name}"
        val order = groups[key]?.toMutableList() ?: return
        val from = order.indexOfFirst { it.category.id == categoryId }.takeIf { it >= 0 } ?: return
        val to = (from + delta).coerceIn(0, order.lastIndex)
        if (to == from) return
        order.add(to, order.removeAt(from))
        groups[key] = order
        val ids = order.map { it.category.id }
        orderSaves[key]?.cancel()
        // The app's scope: the order is still saved when Settings closes right after a move.
        orderSaves[key] = graph.appScope.launch {
            kotlinx.coroutines.delay(400)
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                try {
                    orderLock.lock()
                    try { graph.catalog.saveGroupOrder(pid, kind, ids) } finally { orderLock.unlock() }
                } catch (e: Exception) {
                    settings.report(e.userMessage())
                }
            }
        }
    }

    /** Settings › Parental controls › Require PIN for: the page is replaced by an unlock row. */
    private fun pinGate(i: SettingsInputs, key: String, id: String, title: String): SettingsPage? =
        if (i.pinSet && !i.unlocked && i.options.bool(key)) {
            SettingsPage(id, title, listOf(SetAction("unlock", "Locked by parental controls", "Enter the PIN", onClick = host::unlockPin)))
        } else {
            null
        }

    fun page(id: String, i: SettingsInputs): SettingsPage = when {
        id == ROOT -> SettingsPage(ROOT, "Settings", listOf(
            SetLink("general", "General", null, "general"),
            SetLink("playlists", "Playlists", "${i.rows.size} playlist" + if (i.rows.size == 1) "" else "s", "playlists"),
            SetLink("epg", "EPG", "TV guide", "epg"),
            SetLink("appearance", "Appearance", null, "appearance"),
            SetLink("playback", "Playback", null, "playback"),
            SetLink("remote", "Remote control", null, "remote"),
            SetLink("parental", "Parental controls", if (i.pinSet) "On" else "Off", "parental"),
            SetLink("other", "Other", "Search, reminders, recording, VOD", "other"),
            SetLink("about", "About", i.version, "about"),
        ))
        id == "general" -> generalPage(i)
        id == "playlists" -> pinGate(i, Opt.PIN_PLAYLISTS, id, "Playlists") ?: playlistsPage(i)
        id.startsWith("playlist/") -> pinGate(i, Opt.PIN_PLAYLISTS, id, "Playlists") ?: playlistSubPage(id, i)
        id == "epg" -> pinGate(i, Opt.PIN_EPG, id, "EPG") ?: epgPage(i)
        id.startsWith("appearance") -> appearancePage(id, i)
        id.startsWith("playback") -> playbackPage(id, i)
        id.startsWith("remote") -> remotePage(id, i)
        id.startsWith("parental") -> parentalPage(id, i)
        id.startsWith("other") -> otherPage(id, i)
        id == "about" -> aboutPage(i)
        else -> page(ROOT, i)
    }

    // --- General ---------------------------------------------------------------------------------

    private fun generalPage(i: SettingsInputs) = SettingsPage("general", "General", buildList {
        add(toggle(i, Opt.AUTO_BOOT, "Auto start app on boot", "May not work on all devices"))
        add(toggle(i, Opt.AUTO_WAKE, "Auto start app on wake up from sleep mode", "May not work on all devices"))
        if (host.isTv) add(toggle(i, Opt.LAST_CHANNEL, "Turn on last channel on app start"))
        if (!host.isTv) add(toggle(i, Opt.PIP_HOME, "Switch to picture-in-picture mode on press Home"))
        if (host.isTv) add(toggle(i, Opt.CONFIRM_EXIT, "Confirm exit by second press Back"))
        add(SetText("ua", "User-Agent", i.options.string(Opt.USER_AGENT), hint = "Leave empty for the app's own", display = i.options.string(Opt.USER_AGENT).ifBlank { "Not set" }) { v ->
            launch { opts.set(Opt.USER_AGENT, v) }
        })
        add(SetText("udp", "UDP proxy (address:port)", i.options.string(Opt.UDP_PROXY), hint = "192.168.1.1:4022", display = i.options.string(Opt.UDP_PROXY).ifBlank { "Not set" }) { v ->
            launch { opts.set(Opt.UDP_PROXY, v) }
        })
        host.backup?.let { add(SetAction("backup", "Back up data", "Playlists, favourites, watch positions and settings", onClick = it)) }
        host.restore?.let { add(SetAction("restore", "Restore data", "From a backup", onClick = it)) }
    })

    // --- Playlists -------------------------------------------------------------------------------

    private fun playlistsPage(i: SettingsInputs) = SettingsPage("playlists", "Playlists", buildList {
        i.rows.forEach { r ->
            val state = when {
                !i.options.playlistEnabled(r.playlist.id) -> "  ·  disabled"
                r.active -> "  ·  in use"
                else -> ""
            }
            add(SetLink("p${r.playlist.id}", r.playlist.name + state, Texts.playlistSummary(r.playlist), "playlist/${r.playlist.id}"))
        }
        add(SetAction("add", "Add playlist", onClick = host::addPlaylist))
        add(SetAction("updateAll", "Update all playlists", i.rows.firstOrNull { it.sync is SyncState.Running }?.let { Texts.sync(it.sync) }) {
            i.rows.filter { i.options.playlistEnabled(it.playlist.id) }.forEach { settings.refresh(it.playlist.id) }
        })
    })

    private fun playlistSubPage(id: String, i: SettingsInputs): SettingsPage {
        val parts = id.split('/')
        val pid = parts.getOrNull(1)?.toLongOrNull() ?: return page(ROOT, i)
        return when (parts.getOrNull(2)) {
            null -> playlistPage(id, pid, i)
            "xtream" -> xtreamPage(id, pid, i)
            "stalker" -> stalkerPage(id, pid, i)
            "catchup" -> catchupPage(id, pid, i)
            "groups" -> {
                val kind = parts.getOrNull(3)?.let { k -> runCatching { ContentKind.valueOf(k) }.getOrNull() }
                when {
                    kind == null -> SettingsPage(id, "Manage groups", listOf(
                        SetLink("tv", "TV", null, "playlist/$pid/groups/LIVE"),
                        SetLink("movies", "Movies", null, "playlist/$pid/groups/MOVIE"),
                        SetLink("shows", "Shows", null, "playlist/$pid/groups/SERIES"),
                    ))
                    parts.getOrNull(4) == "order" -> reorderPage(id, pid, kind)
                    else -> groupsPage(id, pid, kind, i)
                }
            }
            else -> page(ROOT, i)
        }
    }

    private fun playlistPage(id: String, pid: Long, i: SettingsInputs): SettingsPage {
        val row = i.rows.firstOrNull { it.playlist.id == pid } ?: return page(ROOT, i)
        val p = row.playlist
        val xtream = p.type == PlaylistType.XTREAM
        val enabled = i.options.playlistEnabled(pid)
        return SettingsPage(id, p.name, buildList {
            add(SetToggle("enable", "Enable playlist", if (row.active) "In use (switch to another playlist to disable it)" else "Disabled playlists are not updated or used", enabled, enabled = !row.active || !enabled) { v ->
                launch { opts.set(Opt.P_DISABLED + pid, !v) }
            })
            add(SetToggle("use", "Use this playlist", if (row.active) "In use" else "Switch the app to this playlist", row.active, enabled = !row.active && enabled) { settings.setActive(pid) })
            add(SetText("name", "Playlist name", p.name) { v -> launch { graph.playlists.rename(pid, v) } })
            add(SetLink("epgSources", "EPG sources", if (row.active) "${i.sources.size} source" + if (i.sources.size == 1) "" else "s" else "Open EPG while this playlist is in use", "epg", enabled = row.active))
            add(SetLink("catchup", "Catch-up", when (p.type) { PlaylistType.XTREAM -> "Xtream Codes"; PlaylistType.STALKER -> "Not available for portals yet"; else -> "From the playlist" }, "playlist/$pid/catchup"))
            val ua = i.options.playlistUserAgent(pid)
            add(SetText("ua", "User-Agent", ua, hint = "Leave empty to use the general one", display = ua.ifBlank { "Not set" }) { v -> launch { opts.set(Opt.P_USER_AGENT + pid, v) } })
            if (xtream) add(SetLink("xtream", "Xtream Codes parameters", p.serverUrl, "playlist/$pid/xtream"))
            if (p.type == PlaylistType.STALKER) add(SetLink("stalker", "Stalker portal parameters", p.serverUrl, "playlist/$pid/stalker"))
            if (p.type == PlaylistType.M3U) {
                add(SetToggle("live", "Include TV channels", "Applied on the next playlist update", i.options.includeLive(pid)) { v -> launch { opts.set(Opt.P_NO_LIVE + pid, !v) } })
                add(SetToggle("vod", "Include VOD", "Movies and shows; applied on the next playlist update", i.options.includeVod(pid)) { v -> launch { opts.set(Opt.P_NO_VOD + pid, !v) } })
            }
            add(SetLink("groups", "Manage groups", "Show, hide and order groups", "playlist/$pid/groups"))
            add(SetAction("account", "Account information", "Connections, expiry, status") { host.showAccount(pid) })
            add(SetHeader("updates", "Update options"))
            add(SetChoice("hours", "Update interval, hours", listOf(6, 12, 24, 48, 72, 168).map { it.toString() to it.toString() }, i.options.updateHours(pid).toString()) { v ->
                launch { opts.setPlaylistUpdateHours(pid, v.toInt()) }
            })
            add(SetToggle("onStart", "Update on app start", null, i.options.updateOnStart(pid)) { v -> launch { opts.setPlaylistUpdateOnStart(pid, v) } })
            add(SetAction("update", "Update playlist", Texts.sync(row.sync).ifEmpty { null }) { settings.refresh(pid) })
            add(SetAction("delete", "Delete playlist", confirm = "Delete \"${p.name}\"? Its channels, favourites and history are removed from this device.", destructive = true) {
                settings.delete(pid)
            })
        })
    }

    private fun catchupPage(id: String, pid: Long, i: SettingsInputs): SettingsPage {
        val p = i.rows.firstOrNull { it.playlist.id == pid }?.playlist ?: return page(ROOT, i)
        val offset = i.options.catchupOffsetSec(pid)
        return SettingsPage(id, "Catch-up", listOf(
            SetInfo("type", "Type", when (p.type) { PlaylistType.XTREAM -> "Xtream Codes"; PlaylistType.STALKER -> "Stalker portal (not available yet)"; else -> "From the playlist (catch-up attributes)" }),
            SetChoice("days", "Duration, days", listOf("0" to "As the provider says") + listOf(1, 2, 3, 5, 7, 14, 30).map { it.toString() to it.toString() }, i.options.catchupDays(pid).toString(),
                note = "How far back the guide offers catch-up on channels that have an archive.") { v -> launch { opts.set(Opt.P_CATCHUP_DAYS + pid, v.toInt()) } },
            SetText("offset", "Start time offset, h:min:sec", formatOffset(offset), hint = "-0:30:00", display = formatOffset(offset)) { v ->
                val seconds = parseOffset(v)
                if (seconds == null) settings.report("Use the form h:min:sec, for example 0:05:00 or -1:00:00") else launch { opts.set(Opt.P_CATCHUP_OFFSET + pid, seconds) }
            },
        ))
    }

    /** Xtream Codes parameters: edit freely, then "Apply changes" checks the login and updates the playlist. */
    private fun xtreamPage(id: String, pid: Long, i: SettingsInputs): SettingsPage {
        val p = i.rows.firstOrNull { it.playlist.id == pid }?.playlist ?: return page(ROOT, i)
        val saved = XtreamDraft(p.serverUrl.orEmpty(), p.username.orEmpty(), "")
        val d = drafts[pid] ?: saved
        val changed = d != saved
        return SettingsPage(id, "Xtream Codes parameters", buildList {
            add(SetText("server", "Server address", d.server, hint = "http://host:port") { v -> drafts[pid] = d.copy(server = v) })
            add(SetText("user", "Username", d.user) { v -> drafts[pid] = d.copy(user = v) })
            add(SetText("pass", "Password", d.pass, hint = "Enter a new password", secret = true, display = if (d.pass.isEmpty()) "Unchanged" else "••••••") { v -> drafts[pid] = d.copy(pass = v) })
            if (changed) {
                add(SetAction("apply", "Apply changes", "Checks the login, then updates channels and groups", highlight = true) {
                    launch {
                        graph.playlists.updateXtream(pid, d.server, d.user, d.pass)
                        drafts.remove(pid)
                        settings.report("Connected. Updating the playlist…")
                        settings.refresh(pid)
                    }
                })
                add(SetAction("discard", "Discard changes") { drafts.remove(pid) })
            }
            add(SetChoice("format", "Output format", listOf(StreamFormat.TS.name to "MPEG-TS", StreamFormat.HLS.name to "HLS (m3u8)"), p.liveFormat.name) { v ->
                settings.setLiveFormat(pid, StreamFormat.valueOf(v))
            })
            add(SetToggle("live", "Include TV channels", "Applied on the next playlist update", i.options.includeLive(pid)) { v -> launch { opts.set(Opt.P_NO_LIVE + pid, !v) } })
            add(SetToggle("vod", "Include VOD", "Movies and shows; applied on the next playlist update", i.options.includeVod(pid)) { v -> launch { opts.set(Opt.P_NO_VOD + pid, !v) } })
            add(SetInfo("expires", "Expiration date", p.expiresAt?.let { Texts.date(it) } ?: "–"))
            add(SetInfo("connections", "Connections allowed", p.maxConnections?.toString() ?: "–"))
        })
    }

    /** Stalker fields being edited (applied together with "Apply changes"). */
    private data class StalkerDraft(
        val portal: String, val mac: String, val login: String, val password: String,
        val serial: String, val deviceId: String, val deviceId2: String,
    )
    private val stalkerDrafts = mutableStateMapOf<Long, StalkerDraft>()
    private val stalkerSaved = mutableStateMapOf<Long, StalkerDraft>()

    /** Stalker portal parameters (like Xtream's): edit freely, then "Apply changes" logs in and updates the playlist. */
    private fun stalkerPage(id: String, pid: Long, i: SettingsInputs): SettingsPage {
        val p = i.rows.firstOrNull { it.playlist.id == pid }?.playlist ?: return page(ROOT, i)
        if (pid !in stalkerSaved) scope.launch {
            val a = runCatching { graph.playlists.stalkerAccount(pid) }.getOrNull()
            stalkerSaved[pid] = StalkerDraft(
                p.serverUrl.orEmpty(), a?.mac.orEmpty(), a?.login.orEmpty(), a?.password.orEmpty(),
                a?.serial.orEmpty(), a?.deviceId.orEmpty(), a?.deviceId2.orEmpty(),
            )
        }
        val saved = stalkerSaved[pid] ?: StalkerDraft(p.serverUrl.orEmpty(), "", "", "", "", "", "")
        val d = stalkerDrafts[pid] ?: saved
        fun opt(v: String) = v.ifBlank { "Not set" }
        return SettingsPage(id, "Stalker portal parameters", buildList {
            add(SetText("portal", "Server address", d.portal, hint = "http://example.com:8080/c/") { v -> stalkerDrafts[pid] = d.copy(portal = v) })
            add(SetText("mac", "MAC address", d.mac, hint = "00:1A:79:12:34:56") { v -> stalkerDrafts[pid] = d.copy(mac = v) })
            add(SetText("login", "Username (optional)", d.login, display = opt(d.login)) { v -> stalkerDrafts[pid] = d.copy(login = v) })
            add(SetText("password", "Password (optional)", d.password, secret = true, display = if (d.password.isEmpty()) "Not set" else "••••••") { v -> stalkerDrafts[pid] = d.copy(password = v) })
            add(SetText("deviceId", "Device ID (optional)", d.deviceId, display = opt(d.deviceId)) { v -> stalkerDrafts[pid] = d.copy(deviceId = v) })
            add(SetText("deviceId2", "Device ID 2 (optional)", d.deviceId2, display = opt(d.deviceId2)) { v -> stalkerDrafts[pid] = d.copy(deviceId2 = v) })
            add(SetText("serial", "Serial number (optional)", d.serial, display = opt(d.serial)) { v -> stalkerDrafts[pid] = d.copy(serial = v) })
            if (d != saved) {
                add(SetAction("apply", "Apply changes", "Logs in with these, then updates channels and groups", highlight = true) {
                    launch {
                        graph.playlists.updateStalker(
                            pid, d.portal, d.mac,
                            top.iptv18.streams.core.data.StalkerExtras(d.login, d.password, d.serial, d.deviceId, d.deviceId2),
                        )
                        stalkerDrafts.remove(pid)
                        stalkerSaved.remove(pid)
                        settings.report("Connected. Updating the playlist…")
                        settings.refresh(pid)
                    }
                })
                add(SetAction("discard", "Discard changes") { stalkerDrafts.remove(pid) })
            }
            add(SetToggle("live", "Include TV channels", "Applied on the next playlist update", i.options.includeLive(pid)) { v -> launch { opts.set(Opt.P_NO_LIVE + pid, !v) } })
            add(SetToggle("vod", "Include VOD", "Movies and shows; applied on the next playlist update", i.options.includeVod(pid)) { v -> launch { opts.set(Opt.P_NO_VOD + pid, !v) } })
            add(SetInfo("expires", "Expiration date", p.expiresAt?.let { Texts.date(it) } ?: "–"))
        })
    }
    private fun kindTitle(kind: ContentKind) = when (kind) {
        ContentKind.LIVE -> "TV"
        ContentKind.MOVIE -> "Movies"
        else -> "Shows"
    }

    private fun groupsPage(id: String, pid: Long, kind: ContentKind, i: SettingsInputs): SettingsPage {
        val list = groupsOf(pid, kind)
        val sort = i.options.groupSortSetting(pid, kind.name)
        val sortKey = Opt.G_SORT + pid + "_" + kind.name
        return SettingsPage(id, "Manage groups · ${kindTitle(kind)}", buildList {
            add(SetChoice("sort", "Groups sorting", GroupSort.entries.map { s ->
                s.name to if (s == GroupSort.DEFAULT) "Default (${i.options.groupSortDefault.let { if (it == GroupSort.DEFAULT) GroupSort.PLAYLIST else it }.label.lowercase()})" else s.label
            }, sort.name) { v -> launch { opts.set(sortKey, v) } })
            add(SetLink("order", "Reorder groups", if (i.options.groupSort(pid, kind.name) == GroupSort.MANUAL) null else "Switches sorting to Manual", "$id/order"))
            add(SetAction("showAll", "Show all groups") { launch { graph.catalog.setAllGroupsHidden(pid, kind, false) } })
            add(SetAction("hideAll", "Hide all groups") { launch { graph.catalog.setAllGroupsHidden(pid, kind, true) } })
            add(SetToggle("new", "Show newly added groups", "Groups that appear in later updates", i.options.showNewGroups(pid, kind.name)) { v ->
                launch { opts.set(Opt.G_HIDE_NEW + pid + "_" + kind.name, !v) }
            })
            add(SetHeader("groups", "Groups"))
            when {
                list == null -> add(SetInfo("loading", "Loading…", ""))
                list.isEmpty() -> add(SetInfo("none", "No groups", "Update the playlist first"))
                else -> list.forEach { g ->
                    add(SetToggle("g${g.category.id}", g.category.name, null, !g.hidden) { v -> launch { graph.catalog.setGroupHidden(pid, kind, g.category.id, !v) } })
                }
            }
        })
    }

    private fun reorderPage(id: String, pid: Long, kind: ContentKind): SettingsPage {
        val sortKey = Opt.G_SORT + pid + "_" + kind.name
        // Reordering means manual order from now on.
        if (graph.options.options.value.groupSort(pid, kind.name) != GroupSort.MANUAL) launch { opts.set(sortKey, GroupSort.MANUAL.name) }
        val list = groupsOf(pid, kind).orEmpty()
        return SettingsPage(id, "Reorder groups · ${kindTitle(kind)}", list.map { g ->
            SetMove("m${g.category.id}", g.category.name + if (g.hidden) "  (hidden)" else "") { delta -> moveGroup(pid, kind, g.category.id, delta) }
        })
    }

    // --- EPG -------------------------------------------------------------------------------------

    private fun epgPage(i: SettingsInputs): SettingsPage {
        val active = i.rows.firstOrNull { it.active }
        return SettingsPage("epg", "EPG", buildList {
            add(SetHeader("sources", "Guide sources (playlist in use)"))
            i.sources.forEach { s ->
                val status = s.lastError?.let { "Error: $it" }
                    ?: s.lastImportedAt?.let { "${Texts.count(s.programmeCount)} programmes · ${Texts.dateTime(it)}" }
                    ?: "Not imported yet"
                if (s.isProvider) {
                    add(SetInfo("s${s.id}", "Provider · ${s.label}", status))
                } else {
                    add(SetAction("s${s.id}", "Custom · ${s.label}", "$status · OK to remove", confirm = "Remove this guide link?") { settings.removeGuideSource(s.id) })
                }
            }
            add(SetText("addXmltv", "Add XMLTV link", "", hint = "https://…/epg.xml") { v -> if (v.isNotBlank()) settings.addGuideSource(v) })
            add(SetHeader("updates", "Update options"))
            add(numbers(i, Opt.EPG_HOURS, "Update interval, hours", listOf(6, 12, 24, 48, 72)))
            add(toggle(i, Opt.EPG_START, "Update on app start"))
            if (active != null) {
                add(SetAction("update", "Update EPG", Texts.guide(active.epg).ifEmpty { null }) { settings.refreshGuide(active.playlist.id) })
                add(SetAction("clear", "Clear EPG", "Deletes the downloaded guide; the next update downloads it again", confirm = "Clear the TV guide data?") {
                    launch { graph.epg.clear(active.playlist.id); settings.report("TV guide cleared") }
                })
                add(SetInfo("status", "Latest update status", Texts.guide(active.epg).ifEmpty { "No update in this session yet" }))
            }
        })
    }

    // --- Appearance ------------------------------------------------------------------------------

    private fun appearancePage(id: String, i: SettingsInputs): SettingsPage = when (id) {
        "appearance" -> SettingsPage(id, "Appearance", listOf(
            SetLink("guide", "TV guide", null, "appearance/guide"),
            SetLink("player", "Player", null, "appearance/player"),
            SetLink("groups", "Groups", null, "appearance/groups"),
            SetLink("logos", "Logos", null, "appearance/logos"),
            choice(i, Opt.FONT, "Font size", i.options.fontSize, { it.label }),
            SetLink("colors", "Color theme", if (i.options.background == i.options.accent) i.options.background.label else "${i.options.background.label} background · ${i.options.accent.label} accent", "appearance/colors"),
            numbers(i, Opt.OPACITY, "User interface transparency, %", (1..10).map { it * 10 }, note = "100 = solid panels; lower values let more of the picture show through Settings."),
        ))
        "appearance/guide" -> SettingsPage(id, "TV guide", listOf(
            choice(i, Opt.GUIDE_SORT, "Channels sorting", i.options.guideSort, { it.label }),
            toggle(i, Opt.GUIDE_PREVIEW, "Preview", "The small picture at the top of the guide"),
            toggle(i, Opt.CHANNEL_NAMES_EDITOR, "Channel names editor", "Adds Rename channel to the long-press menu in the guide"),
            toggle(i, Opt.GUIDE_NUMBERS, "Show channel numbers"),
            toggle(i, Opt.GUIDE_NAMES, "Show channel names"),
            toggle(i, Opt.GUIDE_TWO_LINE_NAMES, "Two-line channel names"),
            toggle(i, Opt.GUIDE_CATCHUP_ICON, "Show catch-up icon in channels list"),
            toggle(i, Opt.GUIDE_HIGHLIGHT_CHANNEL, "Highlight current channel in color"),
            toggle(i, Opt.GUIDE_TWO_LINE_TITLES, "Two-line program titles"),
            toggle(i, Opt.GUIDE_HIGHLIGHT_NOW, "Highlight current programs"),
            toggle(i, Opt.GUIDE_PROGRESS_ONLY, "Highlight progress only", enabled = i.options.bool(Opt.GUIDE_HIGHLIGHT_NOW)),
            toggle(i, Opt.GUIDE_DIM_PAST, "Dim past programs"),
            toggle(i, Opt.GUIDE_NOW_LINE, "Show current time indicator at full height"),
            toggle(i, Opt.GUIDE_ANIMATED, "Animated channels scrolling"),
            toggle(i, Opt.GUIDE_BACK_TO_NOW, "Use Back to return to current programs"),
        ))
        "appearance/player" -> SettingsPage(id, "Player", listOf(
            SetLink("list", "Channels list", null, "appearance/player/list"),
            SetLink("info", "Info panel", null, "appearance/player/info"),
            SetLink("history", "History / Recent channels", null, "appearance/player/history"),
            SetLink("menu", "Menu", "Buttons shown in the player menu", "appearance/player/menu"),
            SetChoice(Opt.CLOCK, "Clock", listOf("" to "Off", "TOP_RIGHT" to "Top right", "TOP_LEFT" to "Top left", "BOTTOM_RIGHT" to "Bottom right", "BOTTOM_LEFT" to "Bottom left"), i.options.string(Opt.CLOCK)) { v ->
                launch { opts.set(Opt.CLOCK, v) }
            },
            numbers(i, Opt.PANELS_TIMEOUT, "Panels timeout, sec", listOf(3, 5, 7, 10, 15, 20, 30)),
            toggle(i, Opt.BLACK_ON_SWITCH, "Show black screen when switching channels"),
        ))
        "appearance/player/list" -> SettingsPage(id, "Channels list", listOf(
            toggle(i, Opt.LIST_PROGRAMS, "Show programs"),
            toggle(i, Opt.LIST_AUTOPLAY, "Autoplay channels", "Moving through the list switches the channel"),
            toggle(i, Opt.LIST_STAY, "Stay on list when switching channels"),
        ))
        "appearance/player/info" -> SettingsPage(id, "Info panel", listOf(
            toggle(i, Opt.INFO_CARD, "Card style", "The info panel as a card above the picture"),
            toggle(i, Opt.INFO_ON_SWITCH, "Show info panel when switching channels"),
            toggle(i, Opt.INFO_GROUP, "Show playlist and group name"),
            toggle(i, Opt.INFO_CLOCK, "Show clock"),
            toggle(i, Opt.INFO_PROGRAM_TEXT, "Show program description"),
            toggle(i, Opt.INFO_TEXT_ON_SWITCH_ONLY, "Show description when switching channels only", enabled = i.options.bool(Opt.INFO_PROGRAM_TEXT)),
            toggle(i, Opt.INFO_DESCRIPTION, "Show next program"),
            toggle(i, Opt.INFO_MEDIA, "Show media properties", "Resolution, frame rate, audio"),
            toggle(i, Opt.INFO_RESOLUTION, "Show video resolution instead of labels", "For example \"1920x1080\" instead of \"1080p\"", enabled = i.options.bool(Opt.INFO_MEDIA)),
        ))
        "appearance/player/history" -> SettingsPage(id, "History / Recent channels", listOf(
            SetHeader("history", "History"),
            numbers(i, Opt.HISTORY_DAYS, "History day count", listOf(1, 3, 7, 14, 30)),
            numbers(i, Opt.HISTORY_DELAY, "Delay before adding to history, sec", listOf(0, 5, 10, 20, 30, 60)),
            SetHeader("recent", "Recent channels"),
            numbers(i, Opt.RECENT_COUNT, "Recent channel count", listOf(5, 10, 15, 20, 30, 50)),
            numbers(i, Opt.RECENT_DELAY, "Delay before adding to recent channels, sec", listOf(0, 5, 10, 20, 30, 60)),
        ))
        "appearance/player/menu" -> SettingsPage(id, "Menu", buildList {
            add(SetHeader("visible", "Visible buttons"))
            val hidden = i.options.menuHidden
            top.iptv18.streams.core.player.PlayerMenuButtons.forEach { (key, label) ->
                add(SetToggle("b$key", label, null, key !in hidden) { v ->
                    val next = if (v) hidden - key else hidden + key
                    launch { opts.set(Opt.MENU_HIDDEN, next.joinToString(",")) }
                })
            }
            add(SetInfo("settings", "Settings", "Always shown"))
        })
        "appearance/groups" -> SettingsPage(id, "Groups", listOf(
            choice(i, Opt.GROUP_SORT_DEFAULT, "Groups sorting", i.options.groupSortDefault, { it.label }, GroupSort.entries.filter { it != GroupSort.DEFAULT && it != GroupSort.MANUAL },
                note = "Default for every playlist; each playlist can choose its own in Manage groups."),
            toggle(i, Opt.SHOW_FAVORITES_GROUP, "Show \"Favorites\" category"),
            toggle(i, Opt.SHOW_ALL_GROUP, "Show \"All channels\" category"),
            toggle(i, Opt.SHOW_RECENT_GROUP, "Show \"Recently watched\" category"),
        ))
        "appearance/logos" -> SettingsPage(id, "Logos", buildList {
            add(SetChoice(Opt.LOGOS_FROM_EPG, "Logos priority", listOf("false" to "Prefer logos from playlist", "true" to "Prefer logos from EPG"), i.options.bool(Opt.LOGOS_FROM_EPG).toString(),
                note = "The guide's logos fill in channels without one either way. Applied at the next guide update.") { v -> launch { opts.set(Opt.LOGOS_FROM_EPG, v == "true") } })
            host.clearImageCache?.let { add(SetAction("clear", "Clear logos cache", "Logos and posters are downloaded again", onClick = it)) }
        })
        "appearance/colors" -> SettingsPage(id, "Color theme", listOf(
            choice(i, Opt.BG_COLOR, "Background color", i.options.background, { it.label }),
            choice(i, Opt.ACCENT, "Accent color", i.options.accent, { it.label }, ThemeColor.entries.filter { it != ThemeColor.DARK && it != ThemeColor.BLACK && it != ThemeColor.DARK_GREY }),
            SetChoice(Opt.SELECTION_WHITE, "Selection color", listOf("false" to "Accent color", "true" to "White"), i.options.bool(Opt.SELECTION_WHITE).toString()) { v ->
                launch { opts.set(Opt.SELECTION_WHITE, v == "true") }
            },
        ))
        else -> page("appearance", i)
    }

    // --- Playback --------------------------------------------------------------------------------

    private fun playbackPage(id: String, i: SettingsInputs): SettingsPage = when (id) {
        "playback/afr" -> SettingsPage(id, "Auto frame rate (AFR)", listOf(
            toggle(i, Opt.AFR_TV, "Enable for TV"),
            toggle(i, Opt.AFR_VOD, "Enable for VOD"),
            toggle(i, Opt.AFR_50_60, "Switch rate for 50/60 FPS only", enabled = i.options.bool(Opt.AFR_TV) || i.options.bool(Opt.AFR_VOD)),
            toggle(i, Opt.AFR_RESOLUTION, "Switch screen resolution", enabled = i.options.bool(Opt.AFR_TV) || i.options.bool(Opt.AFR_VOD)),
            numbers(i, Opt.AFR_DELAY, "Delay before switching, sec", listOf(0, 1, 2, 3, 5), enabled = i.options.bool(Opt.AFR_TV) || i.options.bool(Opt.AFR_VOD),
                note = "Switches the TV's refresh rate to match the video's frame rate for smoother motion. Not all devices support it."),
        ))
        else -> SettingsPage("playback", "Playback", listOf(
            SetChoice(
                Opt.BUFFER, "Buffer size", BufferSize.entries.map { it.name to it.label }, i.options.bufferSize.name,
                note = "How much video is downloaded before playback starts. Larger helps if a channel often buffers, but channels take longer to start.",
            ) { v -> launch { opts.setBufferSize(BufferSize.valueOf(v)) } },
            SetChoice(
                Opt.SOFTWARE_AUDIO, "Audio decoder", listOf("hw" to "Hardware", "sw" to "Software"), if (i.options.softwareAudio) "sw" else "hw",
                note = "Try the software audio decoder if your device has issues decoding audio with the hardware decoder.",
            ) { v -> launch { opts.setSoftwareAudio(v == "sw") } },
            SetChoice(
                Opt.SOFTWARE_VIDEO, "Video decoder", listOf("hw" to "Hardware", "sw" to "Software"), if (i.options.softwareVideo) "sw" else "hw",
                note = "Try the software video decoder if your device has issues decoding video with the hardware decoder.",
            ) { v -> launch { opts.set(Opt.SOFTWARE_VIDEO, v == "sw") } },
            SetChoice(
                Opt.DEINTERLACE, "Deinterlace", listOf("auto" to "Auto", "on" to "On", "off" to "Off"), i.options.string(Opt.DEINTERLACE),
                note = "Removes the comb lines interlaced channels show on movement. Auto: only for interlaced channels, like VLC (TV boxes use their own video hardware). On: every channel (can make video stutter on slower devices). Not used for protected (DRM) streams.",
            ) { v -> launch { opts.set(Opt.DEINTERLACE, v) } },
            SetLink("afr", "Auto frame rate (AFR)", if (i.options.bool(Opt.AFR_TV) || i.options.bool(Opt.AFR_VOD)) "On" else "Off", "playback/afr"),
            toggle(i, Opt.SURROUND, "Select surround audio track by default", "5.1 / 7.1 when a channel offers it"),
            toggle(i, Opt.PASSTHROUGH, "Audio passthrough", "Sends Dolby / DTS sound to the TV or receiver as it is"),
            SetChoice("player", "Use external player", listOf(PlayerMode.BUILT_IN.name to "No", PlayerMode.EXTERNAL.name to "Yes (another app)"), i.playerMode.name,
                note = "Another app receives the stream link, which includes your playlist login.",
            ) { v -> settings.setPlayerMode(PlayerMode.valueOf(v)) },
            numbers(i, Opt.SKIP, "Skip steps", listOf(5, 10, 15, 30, 60), { "$it seconds" }),
        ))
    }

    // --- Remote control --------------------------------------------------------------------------

    private fun remotePage(id: String, i: SettingsInputs): SettingsPage = when (id) {
        "remote/player" -> SettingsPage(id, "Player", buildList {
            RemoteMap.playerKeys.forEach { (key, long) ->
                val current = RemoteMap.player(i.options, key, long, host.isTv)
                add(SetChoice("k" + RemoteMap.name(key, long), RemoteMap.label(key, long), PlayerKeyAction.entries.map { it.name to it.label }, current.name) { v ->
                    launch { opts.set(RemoteMap.PLAYER_PREFIX + RemoteMap.name(key, long), v) }
                })
            }
            add(SetInfo("digits", "0–9", "Type a channel number"))
            add(SetAction("reset", "Restore to defaults", confirm = "Set every player key back to its default action?") { launch { opts.clear(RemoteMap.PLAYER_PREFIX) } })
        })
        "remote/guide" -> SettingsPage(id, "TV guide", buildList {
            add(SetInfo("ok", "OK", "Watch channel (preview first)"))
            add(SetInfo("longOk", "Long OK", "Show programme options"))
            add(SetInfo("back", "Back", "Go back (groups, then menu)"))
            add(SetInfo("arrows", "Up / Down / Left / Right", "Move through the guide"))
            RemoteMap.guideKeys.forEach { (key, long) ->
                val current = RemoteMap.guide(i.options, key, long)
                add(SetChoice("k" + RemoteMap.name(key, long), RemoteMap.label(key, long), GuideKeyAction.entries.map { it.name to it.label }, current.name) { v ->
                    launch { opts.set(RemoteMap.GUIDE_PREFIX + RemoteMap.name(key, long), v) }
                })
            }
            add(SetAction("reset", "Restore to defaults", confirm = "Set every TV guide key back to its default action?") { launch { opts.clear(RemoteMap.GUIDE_PREFIX) } })
        })
        else -> remoteRoot(i)
    }

    private fun remoteRoot(i: SettingsInputs) = SettingsPage("remote", "Remote control", listOf(
        SetLink("guide", "TV guide", "What each key does in the guide", "remote/guide"),
        SetLink("player", "Player", "What each key does while watching", "remote/player"),
        SetHeader("seek", "Seeking options"),
        toggle(i, Opt.SEEK_MEDIA_KEYS, "Use RW/FF/Pause for seeking/pause while watching catch-up"),
        toggle(i, Opt.SEEK_LEFT_RIGHT, "Use Left/Right for seeking while watching catch-up"),
        toggle(i, Opt.SEEK_UP_DOWN, "Use Down/Up for seeking while watching catch-up", "One minute at a time with the default skip step"),
    ))

    // --- Parental controls -----------------------------------------------------------------------

    private fun parentalPage(id: String, i: SettingsInputs): SettingsPage = when (id) {
        "parental/groups" -> SettingsPage(id, "Locked groups", buildList {
            if (!i.unlocked) {
                add(SetAction("unlock", "Unlock to edit", "Enter the PIN", onClick = host::unlockPin))
            } else {
                i.lockable.forEach { c ->
                    val kind = c.kind.name.lowercase().replaceFirstChar { it.uppercase() }
                    add(SetToggle("g${c.kind}${c.id}", c.name, kind, c.locked) { parental.toggle(c) })
                }
            }
        })
        else -> SettingsPage("parental", "Parental controls", buildList {
            if (!i.pinSet) {
                add(SetToggle("off", "Parental controls", "Off · set a PIN to turn on", false) { host.pinSetup(PinSetupMode.SET) })
            } else {
                add(SetToggle("on", "Parental controls", if (i.unlocked) "On · unlocked" else "On · locked groups are hidden", true) { host.pinSetup(PinSetupMode.REMOVE) })
                add(SetAction("change", "Change PIN") { host.pinSetup(PinSetupMode.CHANGE) })
                if (host.isTv) add(SetChoice(Opt.PIN_KEYBOARD, "PIN input method", listOf("false" to "Picker", "true" to "Keyboard"), i.options.bool(Opt.PIN_KEYBOARD).toString()) { v -> launch { opts.set(Opt.PIN_KEYBOARD, v == "true") } })
                add(choice(i, Opt.PIN_GRACE, "Don't require PIN after unlocking", i.options.pinGrace, { it.label }))
                add(SetLink("groups", "Locked groups", "Choose which groups need the PIN", "parental/groups"))
                add(SetHeader("require", "Require PIN for"))
                add(toggle(i, Opt.PIN_SETTINGS, "Settings"))
                add(toggle(i, Opt.PIN_PLAYLISTS, "Settings | Playlists"))
                add(toggle(i, Opt.PIN_EPG, "Settings | EPG"))
                if (host.isTv) add(toggle(i, Opt.PIN_CHANNEL_OPTIONS, "Channel options", "The long-press menu in the TV guide"))
                if (i.unlocked) add(SetAction("lock", "Lock now") { parental.lockNow() })
            }
        })
    }

    // --- Other -----------------------------------------------------------------------------------

    private fun otherPage(id: String, i: SettingsInputs): SettingsPage = when (id) {
        "other/search" -> SettingsPage(id, "Search", listOf(
            toggle(i, Opt.SEARCH_VOICE, "Prefer voice search", "Search opens listening (devices with voice input)"),
            toggle(i, Opt.SEARCH_HISTORY, "Show search history"),
            toggle(i, Opt.SEARCH_FAVORITES_FIRST, "Show favorite channels first"),
            toggle(i, Opt.SEARCH_STAY, "Stay on search screen when switching channels", "Back from a channel opened in Search returns to Search"),
        ))
        "other/recording" -> SettingsPage(id, "Recording", listOf(
            SetInfo("folder", "Recordings folder", "Download/Solapuri/Recordings"),
            numbers(i, Opt.RECORD_BEFORE, "Start recording before program start, min", listOf(0, 1, 2, 5, 10, 15, 30), note = "For recordings scheduled from the TV guide (long press on a programme that has not started)."),
            numbers(i, Opt.RECORD_AFTER, "Stop recording after program end, min", listOf(0, 1, 2, 5, 10, 15, 30)),
        ))
        "other/vod" -> SettingsPage(id, "VOD", listOf(toggle(i, Opt.AUTOPLAY_NEXT, "Autoplay next episode")))
        "other/reminders" -> SettingsPage(id, "Reminders", listOf(
            numbers(i, Opt.REMIND_BEFORE, "Remind before program start, min", listOf(0, 1, 2, 3, 4, 5, 10, 15, 20, 30)),
            numbers(i, Opt.REMIND_TIMEOUT, "Popup timeout, sec", listOf(0, 5, 10, 15, 20, 30, 40, 50, 60), { if (it == 0) "None" else it.toString() }),
            SetChoice(Opt.REMIND_ACTION, "Default action", listOf("WATCH" to "Watch", "DISMISS" to "Dismiss"), i.options.string(Opt.REMIND_ACTION),
                note = "What happens when the reminder pop-up times out.") { v -> launch { opts.set(Opt.REMIND_ACTION, v) } },
            toggle(i, Opt.REMIND_WAKE, "Wake up from sleep mode", "Opens the app on the channel when the reminder is due. May not work on all devices"),
        ))
        else -> SettingsPage("other", "Other", listOf(
            SetLink("search", "Search", null, "other/search"),
            SetLink("reminders", "Reminders", null, "other/reminders"),
            SetLink("recording", "Recording", null, "other/recording"),
            SetLink("vod", "VOD", null, "other/vod"),
        ))
    }

    // --- About -----------------------------------------------------------------------------------

    private fun aboutPage(i: SettingsInputs) = SettingsPage("about", "About", buildList {
        add(SetInfo("version", "Version", i.version))
        if (i.updatesEnabled) {
            val status = when (val u = i.update) {
                UpdateState.Checking -> "Checking…"
                is UpdateState.UpToDate -> "You have the latest version"
                is UpdateState.Available -> "Version ${u.release.versionName} is available"
                is UpdateState.Downloading -> "Downloading…"
                is UpdateState.Failed -> u.message
                else -> null
            }
            (i.update as? UpdateState.Available)?.release?.let { r ->
                add(SetAction("install", "Update to ${r.versionName}", r.notes, highlight = true) { host.installUpdate(r) })
            }
            add(SetAction("check", "Check for updates", status) { updates.checkNow() })
        }
        add(SetAction("site", "Website", i.website) { host.openWebsite(i.website) })
        add(SetAction("licences", "Open-source licences", onClick = host::licences))
    })

    companion object {
        const val ROOT = "root"

        fun formatOffset(seconds: Int): String {
            val sign = if (seconds < 0) "-" else ""
            val s = kotlin.math.abs(seconds)
            return sign + "${s / 3600}:" + "${(s / 60) % 60}".padStart(2, '0') + ":" + "${s % 60}".padStart(2, '0')
        }

        /** "h:min:sec", "min:sec" or minutes; may start with "-". Null when not readable. */
        fun parseOffset(text: String): Int? {
            val t = text.trim()
            if (t.isEmpty()) return 0
            val negative = t.startsWith("-")
            val parts = t.removePrefix("-").removePrefix("+").split(':').map { it.trim().toIntOrNull() ?: return null }
            val seconds = when (parts.size) {
                1 -> parts[0] * 60
                2 -> parts[0] * 60 + parts[1]
                3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                else -> return null
            }
            return if (negative) -seconds else seconds
        }
    }
}
