package top.iptv18.streams.feature.catalog

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.StateFlow
import top.iptv18.streams.core.data.update.UpdateState

/** In-app updates as Settings shows them (Android: APK updates for direct builds; iOS: none, the App Store updates). */
interface AppUpdates {
    val state: StateFlow<UpdateState>
    val enabled: Boolean
    fun checkNow()
}

@Composable
expect fun rememberAppUpdates(): AppUpdates