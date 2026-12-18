package top.iptv18.streams.core.player

import androidx.compose.runtime.Composable
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSBundle
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile

/** What the iOS app ships (iosApp/project.yml bundles the licence texts at the bundle root). */
actual fun openSourceNotices(): List<OpenSourceNotice> = listOf(
    OpenSourceNotice(
        "MobileVLCKit 3.7.5 (VLC media player engine, includes FFmpeg)",
        "GNU LGPL 2.1 or later",
        "licenses/LGPL-2.1.txt",
        "Used unmodified, as the dynamic framework published by VideoLAN. Source code: https://code.videolan.org/videolan/VLCKit",
    ),
    OpenSourceNotice("Compose Multiplatform and AndroidX libraries (Room, DataStore, Lifecycle, SQLite driver)", "Apache License 2.0", "licenses/Apache-2.0.txt"),
    OpenSourceNotice("SQLite", "Public domain", null),
    OpenSourceNotice("Okio", "Apache License 2.0", "licenses/Apache-2.0.txt"),
    OpenSourceNotice("Coil", "Apache License 2.0", "licenses/Apache-2.0.txt"),
    OpenSourceNotice("Kotlin and kotlinx libraries", "Apache License 2.0", "licenses/Apache-2.0.txt"),
    OpenSourceNotice("Stately", "Apache License 2.0", "licenses/Apache-2.0.txt"),
    OpenSourceNotice("Onest typeface", "SIL Open Font License 1.1", "licenses/Onest-OFL.txt"),
    OpenSourceNotice("Noto Sans Devanagari typeface", "SIL Open Font License 1.1", "licenses/NotoSansDevanagari-OFL.txt"),
)

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberLicenceText(): (String) -> String = { asset ->
    val name = asset.substringAfterLast('/')
    NSBundle.mainBundle.pathForResource(name.substringBeforeLast('.'), name.substringAfterLast('.'))
        ?.let { NSString.stringWithContentsOfFile(it, NSUTF8StringEncoding, null) }
        ?: "Licence text not found."
}