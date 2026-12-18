package top.iptv18.streams.feature.catalog

import android.content.Context
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import top.iptv18.streams.core.data.AppGraph
import top.iptv18.streams.core.data.update.AppRelease
import top.iptv18.streams.core.data.update.UpdateConfig
import top.iptv18.streams.core.data.update.UpdateState

/** Settings "About / Check for updates" and the home-screen update bubble (phone and TV). */
class UpdateViewModel(private val graph: AppGraph) : ViewModel(), AppUpdates {
    private val updater = graph.updater
    override val state: StateFlow<UpdateState> = updater.state
    val config: UpdateConfig = updater.config
    override val enabled: Boolean get() = config.enabled

    private val _bubbleDismissed = MutableStateFlow(false)

    /** The user closed the bubble for this session (it comes back on the next app start). */
    val bubbleDismissed: StateFlow<Boolean> = _bubbleDismissed.asStateFlow()

    fun checkIfDue() = updater.checkIfDue()
    override fun checkNow() = updater.checkNow()
    fun dismissBubble() {
        _bubbleDismissed.value = true
    }

    /** Starts the update; when Android needs the "install unknown apps" permission, opens its settings page. */
    fun update(context: Context, release: AppRelease) {
        if (!updater.canInstall()) {
            updater.install(release) // reports NeedsPermission
            runCatching { context.startActivity(updater.permissionSettingsIntent()) }
            return
        }
        updater.install(release)
    }

    /** Back from the permission page: continue if it was granted. */
    fun resumeIfPermitted() {
        val s = state.value
        if (s is UpdateState.NeedsPermission && updater.canInstall()) updater.install(s.release)
    }
}
