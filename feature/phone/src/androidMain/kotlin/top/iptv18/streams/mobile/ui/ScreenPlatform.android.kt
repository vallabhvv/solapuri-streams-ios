package top.iptv18.streams.mobile.ui
import androidx.compose.ui.draw.clip

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

@Composable
actual fun screenInfo(): ScreenInfo = LocalConfiguration.current.let {
    ScreenInfo(it.screenWidthDp, it.screenHeightDp, it.orientation == Configuration.ORIENTATION_LANDSCAPE)
}

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)
actual fun androidx.compose.ui.Modifier.videoClip(shape: androidx.compose.ui.graphics.Shape): androidx.compose.ui.Modifier = clip(shape)
