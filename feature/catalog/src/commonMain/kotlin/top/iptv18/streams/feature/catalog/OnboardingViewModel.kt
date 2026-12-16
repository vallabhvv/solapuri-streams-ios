package top.iptv18.streams.feature.catalog

import top.iptv18.streams.core.data.PickedFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.data.Opt
import top.iptv18.streams.core.data.StalkerExtras
import top.iptv18.streams.core.data.userMessage
import top.iptv18.streams.core.model.SyncState

enum class OnboardingMode { XTREAM, M3U_URL, M3U_FILE, STALKER }

data class OnboardingState(
    val mode: OnboardingMode = OnboardingMode.XTREAM,
    val name: String = "",
    val server: String = "",
    val username: String = "",
    val password: String = "",
    val m3uUrl: String = "",
    /** Stalker portal: portal address and MAC address. */
    val portal: String = "",
    val mac: String = "",
    /** Optional Stalker login fields (left blank for most MAC portals). */
    val stalkerLogin: String = "",
    val stalkerPassword: String = "",
    val serial: String = "",
    val deviceId: String = "",
    val deviceId2: String = "",
    /** What the first import loads (also changeable later in the playlist settings). */
    val includeLive: Boolean = true,
    val includeVod: Boolean = true,
    val fileUri: PickedFile? = null,
    val fileName: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val info: String? = null,
    val addedPlaylistId: Long? = null,
    val sync: SyncState = SyncState.Idle,
) {
    /** Plain-HTTP warning: credentials and viewing are not encrypted in transit. */
    val usesHttp: Boolean
        get() = when (mode) {
            OnboardingMode.XTREAM -> server.trim().let { it.isNotEmpty() && !it.startsWith("https://", ignoreCase = true) }
            OnboardingMode.M3U_URL -> m3uUrl.trim().startsWith("http://", ignoreCase = true)
            OnboardingMode.M3U_FILE -> false
            OnboardingMode.STALKER -> portal.trim().let { it.isNotEmpty() && !it.startsWith("https://", ignoreCase = true) }
        }

    val canSubmit: Boolean
        get() = !busy && when (mode) {
            OnboardingMode.XTREAM -> server.isNotBlank() && username.isNotBlank() && password.isNotBlank()
            OnboardingMode.M3U_URL -> m3uUrl.isNotBlank()
            OnboardingMode.M3U_FILE -> fileUri != null
            OnboardingMode.STALKER -> portal.isNotBlank() && mac.isNotBlank()
        }

    val finished: Boolean get() = sync is SyncState.Done
}

/** Adds a playlist (validating Xtream logins against the server) and runs its first sync. */
class OnboardingViewModel(private val graph: StreamsGraph) : ViewModel() {
    private val _state = MutableStateFlow(OnboardingState())
    val state: StateFlow<OnboardingState> = _state.asStateFlow()
    private var syncWatch: Job? = null

    // Stalker MACs almost always start with the MAG prefix: pre-filled so only the last part is typed.
    fun setMode(mode: OnboardingMode) = _state.update {
        it.copy(mode = mode, error = null, mac = if (mode == OnboardingMode.STALKER && it.mac.isBlank()) "00:1A:79:" else it.mac)
    }
    fun setName(v: String) = _state.update { it.copy(name = v, error = null) }
    fun setServer(v: String) = _state.update { it.copy(server = v, error = null) }
    fun setUsername(v: String) = _state.update { it.copy(username = v, error = null) }
    fun setPassword(v: String) = _state.update { it.copy(password = v, error = null) }
    fun setM3uUrl(v: String) = _state.update { it.copy(m3uUrl = v, error = null) }
    fun setFile(uri: PickedFile?, name: String?) = _state.update { it.copy(fileUri = uri, fileName = name, error = null) }
    fun setPortal(v: String) = _state.update { it.copy(portal = v, error = null) }
    fun setMac(v: String) = _state.update { it.copy(mac = v, error = null) }
    fun setStalkerLogin(v: String) = _state.update { it.copy(stalkerLogin = v, error = null) }
    fun setStalkerPassword(v: String) = _state.update { it.copy(stalkerPassword = v, error = null) }
    fun setSerial(v: String) = _state.update { it.copy(serial = v, error = null) }
    fun setDeviceId(v: String) = _state.update { it.copy(deviceId = v, error = null) }
    fun setDeviceId2(v: String) = _state.update { it.copy(deviceId2 = v, error = null) }
    fun setIncludeLive(v: Boolean) = _state.update { it.copy(includeLive = v) }
    fun setIncludeVod(v: Boolean) = _state.update { it.copy(includeVod = v) }

    fun submit() {
        val s = _state.value
        if (!s.canSubmit) return
        _state.update { it.copy(busy = true, error = null, info = null) }
        viewModelScope.launch {
            try {
                val added = when (s.mode) {
                    OnboardingMode.XTREAM -> graph.playlists.addXtream(s.name, s.server, s.username, s.password)
                    OnboardingMode.M3U_URL -> graph.playlists.addM3uUrl(s.name, s.m3uUrl)
                    OnboardingMode.M3U_FILE -> graph.playlists.addM3uFile(s.name, s.fileUri!!, s.fileName)
                    OnboardingMode.STALKER -> graph.playlists.addStalker(
                        s.name, s.portal, s.mac,
                        StalkerExtras(s.stalkerLogin, s.stalkerPassword, s.serial, s.deviceId, s.deviceId2),
                    )
                }
                run {
                    if (!s.includeLive) graph.options.set(Opt.P_NO_LIVE + added.id, true)
                    if (!s.includeVod) graph.options.set(Opt.P_NO_VOD + added.id, true)
                }
                _state.update {
                    it.copy(
                        addedPlaylistId = added.id,
                        password = "",
                        stalkerPassword = "",
                        info = if (added.convertedToXtream) "Recognised an Xtream Codes link: added as an Xtream account." else null,
                    )
                }
                graph.sync.start(added.id)
                watchSync(added.id)
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = e.userMessage()) }
            }
        }
    }

    /** Clears a finished/stale form (e.g. every playlist was deleted and onboarding is shown again). */
    fun reset() {
        syncWatch?.cancel()
        _state.value = OnboardingState()
    }

    /** Retry the import after a failed first sync. */
    fun retrySync() {
        val id = _state.value.addedPlaylistId ?: return
        graph.sync.start(id)
        watchSync(id)
    }

    private fun watchSync(id: Long) {
        syncWatch?.cancel()
        syncWatch = viewModelScope.launch {
            graph.sync.state(id).collect { sync ->
                _state.update { it.copy(sync = sync, busy = sync is SyncState.Running) }
            }
        }
    }
}
