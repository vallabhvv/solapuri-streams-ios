package top.iptv18.streams.feature.catalog

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import top.iptv18.streams.core.data.update.UpdateState

private object NoAppUpdates : AppUpdates {
    override val state: StateFlow<UpdateState> = MutableStateFlow(UpdateState.Idle)
    override val enabled = false
    override fun checkNow() = Unit
}

@Composable
actual fun rememberAppUpdates(): AppUpdates = NoAppUpdates