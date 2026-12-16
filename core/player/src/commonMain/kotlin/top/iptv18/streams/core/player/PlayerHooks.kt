package top.iptv18.streams.core.player

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import top.iptv18.streams.core.data.nowMs
import kotlin.concurrent.Volatile

/**
 * Lets the player open app screens it does not know (Settings, Multiview). The player emits a destination and
 * brings the app's main screen to the front; the app's navigation collects [requests] and goes there.
 */
object PlayerHooks {
    enum class Destination { SETTINGS, MULTIVIEW, DOWNLOADS, GUIDE, ADD_PLAYLIST, SERIES, SEARCH, MOVIES, SHOWS, MYLIST }

    /**
     * Settings › Other › Search › Stay on search screen when switching channels: Back from a channel started in
     * Search returns to Search (not the guide). Set by Search just before it starts the player.
     */
    @Volatile
    var returnToCaller = false

    /**
     * TV: the live channel that was full screen when the user pressed Home (TV boxes have no picture-in-picture, so
     * the player closes). Reopening the app plays it again (Settings › General › Turn on last channel on app start).
     */
    @Volatile
    var resumeOnReturn: top.iptv18.streams.core.model.PlaybackRequest? = null

    /** The channel to show and highlight in the guide when the player goes back to it, with its group. */
    data class ReturnTarget(val playlistId: Long, val channelId: String, val groupId: String?, val at: Long = nowMs()) {
        /** Only acted on shortly after the player closed (not later, when the user opens the guide on their own). */
        val fresh: Boolean get() = nowMs() - at < 20_000
    }

    /** Set by the player when Back takes it to the guide; the guide opens that group and highlights the channel. */
    val returnTo = kotlinx.coroutines.flow.MutableStateFlow<ReturnTarget?>(null)

    /** The show [Destination.SERIES] opens (playlist id, series id). */
    @Volatile
    var pendingSeries: Pair<Long, String>? = null

    /**
     * Settings drawn over the full-screen player (TV), so the stream keeps playing behind the panel. Set by the app
     * at start; null = the player opens Settings in the app instead. [onClose] hides the panel; [openInApp] closes
     * the player and opens an app screen (for example Add playlist).
     */
    var settingsPanel: (@androidx.compose.runtime.Composable (onClose: () -> Unit, openInApp: (Destination) -> Unit) -> Unit)? = null

    /** Opens a screen from outside the app's navigation (for example a tapped notification). */
    fun request(destination: Destination) {
        _requests.tryEmit(destination)
    }

    private val _requests = MutableSharedFlow<Destination>(replay = 1, extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Collected by the apps' navigation. Call [consumed] after navigating, so the request is not repeated. */
    val requests: SharedFlow<Destination> = _requests.asSharedFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun consumed() = _requests.resetReplayCache()

    private val _appClosed = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Emitted when the app's main screen closes for good; a floating (picture-in-picture) player ends with it. */
    internal val appClosed: SharedFlow<Unit> = _appClosed.asSharedFlow()

    /**
     * Called by the app's main activity when it is finishing (Back out of the app, or the app swiped away from
     * Recents), so picture-in-picture closes too, like other video apps.
     */
    fun onAppClosed() {
        _appClosed.tryEmit(Unit)
    }
}
