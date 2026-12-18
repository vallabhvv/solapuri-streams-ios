package top.iptv18.streams.core.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

actual fun openSourceNotices(): List<OpenSourceNotice> = OpenSourceNotices.all

@Composable
actual fun rememberLicenceText(): (String) -> String {
    val context = LocalContext.current
    return { asset -> OpenSourceNotices.readText(context, asset) }
}