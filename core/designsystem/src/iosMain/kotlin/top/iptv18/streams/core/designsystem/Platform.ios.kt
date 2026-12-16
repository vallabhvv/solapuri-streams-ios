@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package top.iptv18.streams.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.dataWithContentsOfFile
import platform.posix.memcpy

/** A file the iOS app bundles (iosApp/project.yml copies the Android font and logo files), or null. */
fun bundleBytes(name: String, type: String): ByteArray? {
    val path = NSBundle.mainBundle.pathForResource(name, type) ?: return null
    val data = NSData.dataWithContentsOfFile(path) ?: return null
    return ByteArray(data.length.toInt()).apply {
        if (isNotEmpty()) usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
    }
}

/** Same weight mapping as Android (400/500/600 of the variable font); the system font if the file is missing. */
actual val OnestFontFamily: FontFamily = bundleBytes("onest_variable", "ttf")?.let { bytes ->
    FontFamily(
        listOf(
            FontWeight.Thin to 400, FontWeight.ExtraLight to 400, FontWeight.Light to 400, FontWeight.Normal to 400,
            FontWeight.Medium to 500,
            FontWeight.SemiBold to 600, FontWeight.Bold to 600, FontWeight.ExtraBold to 600, FontWeight.Black to 600,
        ).map { (weight, axis) ->
            Font("onest-${weight.weight}", bytes, weight, FontStyle.Normal, FontVariation.Settings(FontVariation.weight(axis)))
        },
    )
} ?: FontFamily.Default

/** iOS falls back to its own Devanagari font for Hindi/Marathi text (like Android before version 10). */
actual object StreamsFonts {
    actual val family: FontFamily get() = OnestFontFamily
}

@Composable
internal actual fun InstallPlatformFonts() = Unit

// shortcut: generated artwork exists only as Android drawables and no iOS screen passes one yet; add bundle images if one does.
@Composable
internal actual fun artPainter(id: Int): Painter = error("Android drawable $id is not available on iOS")
