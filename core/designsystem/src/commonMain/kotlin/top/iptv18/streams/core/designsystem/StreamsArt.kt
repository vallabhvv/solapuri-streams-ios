package top.iptv18.streams.core.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.painter.Painter

/**
 * The app's animated "deep space" backdrop: three soft brand-coloured glows drifting slowly over the background colour.
 * When [art] is given (a generated background image), it is drawn instead of the glows. [animate] can be turned off on
 * slow TV boxes; drawing only changes, so the drift costs little.
 */
@Composable
fun AuroraBackground(
    modifier: Modifier = Modifier,
    art: Int? = null,
    animate: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    // The design has no glows or gradient backgrounds: a flat page colour ([animate] is no longer used).
    val background = StreamsThemeExtras.current.surfaces.background
    Box(modifier.drawBehind { drawRect(background) }) {
        if (art != null) {
            Image(artPainter(art), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        // Screens drawn on this backdrop have no Surface above them, so set the text/icon colour here.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            content()
        }
    }
}

/**
 * Artwork for a dashboard tile. Uses the generated illustration [art] when present; otherwise draws original
 * placeholder art: a diagonal brand gradient with a large, softly glowing [icon] on the right-hand side,
 * leaving the left side dark for the label.
 */
@Composable
fun TileArt(
    icon: ImageVector,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    art: Int? = null,
) {
    if (art != null) {
        Image(artPainter(art), contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
        return
    }
    val painter = rememberVectorPainter(icon)
    val background = StreamsThemeExtras.current.surfaces.background
    Box(
        modifier.drawWithCache {
            // Flat fill (no gradients or glows in this design); the icon is a quiet watermark on the right.
            val fill = colors.firstOrNull() ?: background
            // On narrow tiles the art shrinks and sits higher, so it never runs into the title at the bottom left.
            val iconSize = minOf(size.height * 0.92f, size.width * 0.48f)
            val glowCenter = Offset(size.width - iconSize * 0.45f, size.height * 0.5f)
            onDrawBehind {
                drawRect(fill)
                val narrow = iconSize < size.height * 0.92f
                val top = if (narrow) size.height * 0.10f else (size.height - iconSize) / 2f
                translate(left = size.width - iconSize * 1.05f, top = top) {
                    with(painter) {
                        draw(
                            size = androidx.compose.ui.geometry.Size(iconSize, iconSize),
                            alpha = 0.12f,
                            colorFilter = ColorFilter.tint(Color.White, BlendMode.SrcIn),
                        )
                    }
                }

            }
        },
    )
}

/** A generated artwork resource (Android drawable id). */
@Composable
internal expect fun artPainter(id: Int): Painter
