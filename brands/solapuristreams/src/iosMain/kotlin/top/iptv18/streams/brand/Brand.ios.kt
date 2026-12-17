package top.iptv18.streams.brand

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
import top.iptv18.streams.core.designsystem.bundleBytes

/** brand_logo.png is bundled by iosApp/project.yml (the Android drawable file). */
@Composable
actual fun brandLogo(): Painter = remember {
    bundleBytes("brand_logo", "png")?.let { BitmapPainter(Image.makeFromEncoded(it).toComposeImageBitmap()) } ?: ColorPainter(Color.Transparent)
}