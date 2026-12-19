package top.iptv18.streams.mobile.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo

@Composable
actual fun screenInfo(): ScreenInfo {
    val size = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val w = with(density) { size.width.toDp().value.toInt() }
    val h = with(density) { size.height.toDp().value.toInt() }
    return ScreenInfo(w, h, w > h)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)
// shortcut: square video corners on iOS; Compose's clip hides the VLC view inside it (CI run 50446336806).
actual fun androidx.compose.ui.Modifier.videoClip(shape: androidx.compose.ui.graphics.Shape): androidx.compose.ui.Modifier = this
