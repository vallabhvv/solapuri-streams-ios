package top.iptv18.streams.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun InstallPlatformFonts() {
    val resources = LocalContext.current.resources
    remember { StreamsFonts.install(resources) }
}
