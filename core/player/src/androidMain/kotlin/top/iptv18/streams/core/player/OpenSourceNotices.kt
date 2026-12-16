package top.iptv18.streams.core.player

import android.content.Context

/** One third-party component shown under Settings → Open-source licences. */
data class OpenSourceNotice(
    val name: String,
    val licence: String,
    /** Licence text bundled in the app (assets path), if any. */
    val textAsset: String?,
    val note: String? = null,
)

/**
 * Third-party components and their licences. FFmpeg (LGPL-2.1+) requires its licence notice in the app and its
 * source on request; Apache-2.0 components require the licence text.
 */
object OpenSourceNotices {
    val all: List<OpenSourceNotice> = listOf(
        OpenSourceNotice(
            "FFmpeg 6.0.1 (audio decoders: AC3, E-AC3, DTS, TrueHD)",
            "GNU LGPL 2.1 or later",
            "licenses/LGPL-2.1.txt",
            "Used unmodified. The source code and the build script used are available on request from the app publisher.",
        ),
        OpenSourceNotice("AndroidX Media3 (ExoPlayer, Cast, FFmpeg extension)", "Apache License 2.0", "licenses/Apache-2.0.txt"),
        OpenSourceNotice("AndroidX libraries and Jetpack Compose", "Apache License 2.0", "licenses/Apache-2.0.txt"),
        OpenSourceNotice("OkHttp", "Apache License 2.0", "licenses/Apache-2.0.txt"),
        OpenSourceNotice("Coil", "Apache License 2.0", "licenses/Apache-2.0.txt"),
        OpenSourceNotice("Kotlin and kotlinx libraries", "Apache License 2.0", "licenses/Apache-2.0.txt"),
        OpenSourceNotice("Onest typeface", "SIL Open Font License 1.1", "licenses/Onest-OFL.txt"),
        OpenSourceNotice("Noto Sans Devanagari typeface", "SIL Open Font License 1.1", "licenses/NotoSansDevanagari-OFL.txt"),
    )

    fun readText(context: Context, asset: String): String =
        runCatching { context.assets.open(asset).bufferedReader().use { it.readText() } }.getOrDefault("Licence text not found.")
}
