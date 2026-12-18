package top.iptv18.streams.core.player

import androidx.compose.runtime.Composable

/** One third-party component shown under Settings → Open-source licences. */
data class OpenSourceNotice(
    val name: String,
    val licence: String,
    /** Licence text bundled in the app (assets path), if any. */
    val textAsset: String?,
    val note: String? = null,
)

/** This platform's third-party components (Android: OpenSourceNotices.all; iOS: the parts the iOS app ships). */
expect fun openSourceNotices(): List<OpenSourceNotice>

/** Reads a bundled licence text by its [OpenSourceNotice.textAsset] path. */
@Composable
expect fun rememberLicenceText(): (String) -> String
