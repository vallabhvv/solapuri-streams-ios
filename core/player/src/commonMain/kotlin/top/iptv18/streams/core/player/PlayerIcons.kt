package top.iptv18.streams.core.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * The player's own line icons: one 24-unit grid and one stroke weight, so the overlay looks consistent and light.
 * Drawn for this app (not taken from an icon set).
 */
internal object PlayerIcons {

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()

    private fun ImageVector.Builder.line(width: Float = 1.7f, pathBuilder: PathBuilder.() -> Unit) = path(
        fill = null,
        stroke = SolidColor(Color.White),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = pathBuilder,
    )

    private fun ImageVector.Builder.solid(pathBuilder: PathBuilder.() -> Unit) =
        path(fill = SolidColor(Color.White), pathBuilder = pathBuilder)

    /** Rounded rectangle outline. */
    private fun PathBuilder.box(l: Float, t: Float, r: Float, b: Float, rad: Float = 2.5f) {
        moveTo(l + rad, t); lineTo(r - rad, t); arcToRelative(rad, rad, 0f, false, true, rad, rad)
        lineTo(r, b - rad); arcToRelative(rad, rad, 0f, false, true, -rad, rad)
        lineTo(l + rad, b); arcToRelative(rad, rad, 0f, false, true, -rad, -rad)
        lineTo(l, t + rad); arcToRelative(rad, rad, 0f, false, true, rad, -rad); close()
    }

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy); arcToRelative(r, r, 0f, true, true, 2 * r, 0f); arcToRelative(r, r, 0f, true, true, -2 * r, 0f); close()
    }

    val Play by lazy { icon("Play") { solid { moveTo(8f, 5.5f); lineTo(19f, 12f); lineTo(8f, 18.5f); close() } } }

    val Pause by lazy {
        icon("Pause") {
            solid { box(6.5f, 5f, 10f, 19f, 1f) }
            solid { box(14f, 5f, 17.5f, 19f, 1f) }
        }
    }

    val Close by lazy { icon("Close") { line(1.9f) { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) } } }

    val More by lazy {
        icon("More") {
            solid { circle(12f, 5.5f, 1.6f) }
            solid { circle(12f, 12f, 1.6f) }
            solid { circle(12f, 18.5f, 1.6f) }
        }
    }

    val Multiview by lazy {
        icon("Multiview") {
            line { box(4f, 4f, 11f, 11f, 1.8f) }
            line { box(13f, 4f, 20f, 11f, 1.8f) }
            line { box(4f, 13f, 11f, 20f, 1.8f) }
            line { box(13f, 13f, 20f, 20f, 1.8f) }
        }
    }

    val Pip by lazy {
        icon("Pip") {
            line { box(3f, 5.5f, 21f, 18.5f) }
            solid { box(12.5f, 11.5f, 18.5f, 16f, 1.2f) }
        }
    }

    val Video by lazy {
        icon("Video") {
            line { box(3f, 6.5f, 15f, 17.5f) }
            line { moveTo(15f, 10.5f); lineTo(21f, 7.5f); lineTo(21f, 16.5f); lineTo(15f, 13.5f) }
        }
    }

    val Audio by lazy {
        icon("Audio") {
            line { moveTo(4f, 9.5f); lineTo(7.5f, 9.5f); lineTo(12f, 6f); lineTo(12f, 18f); lineTo(7.5f, 14.5f); lineTo(4f, 14.5f); close() }
            line { moveTo(15.5f, 9.2f); arcToRelative(4f, 4f, 0f, false, true, 0f, 5.6f) }
            line { moveTo(18f, 6.5f); arcToRelative(7.8f, 7.8f, 0f, false, true, 0f, 11f) }
        }
    }

    val AudioDelay by lazy {
        icon("AudioDelay") {
            line { moveTo(4f, 12f); lineTo(20f, 12f) }
            line { moveTo(7f, 9f); lineTo(4f, 12f); lineTo(7f, 15f) }
            line { moveTo(17f, 9f); lineTo(20f, 12f); lineTo(17f, 15f) }
            line { moveTo(12f, 7f); lineTo(12f, 17f) }
        }
    }

    val Subtitles by lazy {
        icon("Subtitles") {
            line { box(3f, 5.5f, 21f, 18.5f) }
            line { moveTo(6.5f, 14.5f); lineTo(12.5f, 14.5f); moveTo(15f, 14.5f); lineTo(17.5f, 14.5f) }
            line { moveTo(6.5f, 11f); lineTo(9f, 11f); moveTo(11.5f, 11f); lineTo(17.5f, 11f) }
        }
    }

    val Aspect by lazy {
        icon("Aspect") {
            line { box(3f, 5.5f, 21f, 18.5f) }
            line { moveTo(6.5f, 10.5f); lineTo(6.5f, 8.5f); lineTo(9f, 8.5f) }
            line { moveTo(17.5f, 13.5f); lineTo(17.5f, 15.5f); lineTo(15f, 15.5f) }
        }
    }

    val Sleep by lazy {
        icon("Sleep") {
            line { moveTo(19.5f, 14.8f); arcToRelative(8f, 8f, 0f, true, true, -10.3f, -10.3f); arcToRelative(6.3f, 6.3f, 0f, false, false, 10.3f, 10.3f); close() }
        }
    }

    val Heart by lazy {
        icon("Heart") {
            line {
                moveTo(12f, 19.5f)
                curveTo(5.5f, 15f, 3.5f, 12f, 3.5f, 9f); curveTo(3.5f, 6.5f, 5.5f, 4.8f, 7.7f, 4.8f)
                curveTo(9.5f, 4.8f, 11f, 5.8f, 12f, 7.4f); curveTo(13f, 5.8f, 14.5f, 4.8f, 16.3f, 4.8f)
                curveTo(18.5f, 4.8f, 20.5f, 6.5f, 20.5f, 9f); curveTo(20.5f, 12f, 18.5f, 15f, 12f, 19.5f); close()
            }
        }
    }

    val HeartFilled by lazy {
        icon("HeartFilled") {
            solid {
                moveTo(12f, 19.5f)
                curveTo(5.5f, 15f, 3.5f, 12f, 3.5f, 9f); curveTo(3.5f, 6.5f, 5.5f, 4.8f, 7.7f, 4.8f)
                curveTo(9.5f, 4.8f, 11f, 5.8f, 12f, 7.4f); curveTo(13f, 5.8f, 14.5f, 4.8f, 16.3f, 4.8f)
                curveTo(18.5f, 4.8f, 20.5f, 6.5f, 20.5f, 9f); curveTo(20.5f, 12f, 18.5f, 15f, 12f, 19.5f); close()
            }
        }
    }

    val Tune by lazy {
        icon("Tune") {
            line { moveTo(4f, 7f); lineTo(13f, 7f); moveTo(17f, 7f); lineTo(20f, 7f) }
            line { circle(15f, 7f, 2f) }
            line { moveTo(4f, 12f); lineTo(7f, 12f); moveTo(11f, 12f); lineTo(20f, 12f) }
            line { circle(9f, 12f, 2f) }
            line { moveTo(4f, 17f); lineTo(15f, 17f); moveTo(19f, 17f); lineTo(20f, 17f) }
            line { circle(17f, 17f, 2f) }
        }
    }

    val Settings by lazy {
        icon("Settings") {
            line { circle(12f, 12f, 3f) }
            line {
                // Eight short spokes around a ring.
                for (k in 0 until 8) {
                    val a = ((k * 45.0) * kotlin.math.PI / 180.0)
                    moveTo(12f + 6.2f * kotlin.math.cos(a).toFloat(), 12f + 6.2f * kotlin.math.sin(a).toFloat())
                    lineTo(12f + 8.6f * kotlin.math.cos(a).toFloat(), 12f + 8.6f * kotlin.math.sin(a).toFloat())
                }
            }
            line { circle(12f, 12f, 6.2f) }
        }
    }

    val Rewind by lazy {
        icon("Rewind") {
            line { moveTo(5.2f, 13f); arcToRelative(7f, 7f, 0f, true, false, 2.3f, -6.2f) }
            line { moveTo(7.6f, 3.6f); lineTo(7.5f, 6.9f); lineTo(10.8f, 7f) }
        }
    }

    val Forward by lazy {
        icon("Forward") {
            line { moveTo(18.8f, 13f); arcToRelative(7f, 7f, 0f, true, true, -2.3f, -6.2f) }
            line { moveTo(16.4f, 3.6f); lineTo(16.5f, 6.9f); lineTo(13.2f, 7f) }
        }
    }

    val History by lazy {
        icon("History") {
            line { moveTo(4.6f, 13f); arcToRelative(7.5f, 7.5f, 0f, true, false, 2.4f, -6.6f) }
            line { moveTo(4.2f, 4f); lineTo(4.4f, 7.6f); lineTo(8f, 7.5f) }
            line { moveTo(12f, 8.5f); lineTo(12f, 12.5f); lineTo(14.8f, 14.2f) }
        }
    }

    val Channels by lazy {
        icon("Channels") {
            line { moveTo(9f, 7f); lineTo(20f, 7f); moveTo(9f, 12f); lineTo(20f, 12f); moveTo(9f, 17f); lineTo(20f, 17f) }
            solid { circle(5f, 7f, 1.3f) }
            solid { circle(5f, 12f, 1.3f) }
            solid { circle(5f, 17f, 1.3f) }
        }
    }

    val Speed by lazy {
        icon("Speed") {
            line { moveTo(4.5f, 17.5f); arcToRelative(8f, 8f, 0f, true, true, 15f, 0f) }
            line { moveTo(12f, 15.5f); lineTo(15.5f, 10.5f) }
        }
    }

    val Next by lazy {
        icon("Next") {
            solid { moveTo(6f, 6f); lineTo(14.5f, 12f); lineTo(6f, 18f); close() }
            line(2f) { moveTo(17.5f, 6.5f); lineTo(17.5f, 17.5f) }
        }
    }

    val External by lazy {
        icon("External") {
            line { moveTo(13f, 4.5f); lineTo(19.5f, 4.5f); lineTo(19.5f, 11f) }
            line { moveTo(19.5f, 4.5f); lineTo(11f, 13f) }
            line { moveTo(17f, 14.5f); lineTo(17f, 18f); arcToRelative(1.5f, 1.5f, 0f, false, true, -1.5f, 1.5f); lineTo(6f, 19.5f); arcToRelative(1.5f, 1.5f, 0f, false, true, -1.5f, -1.5f); lineTo(4.5f, 8.5f); arcToRelative(1.5f, 1.5f, 0f, false, true, 1.5f, -1.5f); lineTo(9.5f, 7f) }
        }
    }

    val Info by lazy {
        icon("Info") {
            line { circle(12f, 12f, 8.5f) }
            line(2f) { moveTo(12f, 11f); lineTo(12f, 16.5f) }
            solid { circle(12f, 7.8f, 1.2f) }
        }
    }

    val Reload by lazy {
        icon("Reload") {
            line { moveTo(19f, 12f); arcToRelative(7f, 7f, 0f, true, true, -2.1f, -5f) }
            line { moveTo(17.2f, 3.5f); lineTo(17.2f, 7.2f); lineTo(13.5f, 7.2f) }
        }
    }

    val Record by lazy {
        icon("Record") {
            line { circle(12f, 12f, 8f) }
            solid { circle(12f, 12f, 4f) }
        }
    }

    val Download by lazy {
        icon("Download") {
            line { moveTo(12f, 4f); lineTo(12f, 15f); moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f) }
            line { moveTo(5f, 19.5f); lineTo(19f, 19.5f) }
        }
    }

    val Lock by lazy {
        icon("Lock") {
            line { box(5f, 10.5f, 19f, 20f, 2.5f) }
            line { moveTo(8f, 10.5f); lineTo(8f, 8f); arcToRelative(4f, 4f, 0f, false, true, 8f, 0f); lineTo(16f, 10.5f) }
            solid { circle(12f, 15.2f, 1.4f) }
        }
    }

    val Brightness by lazy {
        icon("Brightness") {
            line { circle(12f, 12f, 3.8f) }
            line {
                for (k in 0 until 8) {
                    val a = ((k * 45.0) * kotlin.math.PI / 180.0)
                    moveTo(12f + 6.3f * kotlin.math.cos(a).toFloat(), 12f + 6.3f * kotlin.math.sin(a).toFloat())
                    lineTo(12f + 8.3f * kotlin.math.cos(a).toFloat(), 12f + 8.3f * kotlin.math.sin(a).toFloat())
                }
            }
        }
    }

    val Recent by lazy {
        icon("Recent") {
            line { circle(12f, 12f, 8.5f) }
            line { moveTo(12f, 7.5f); lineTo(12f, 12.2f); lineTo(15.2f, 14.2f) }
        }
    }

    val Check by lazy { icon("Check") { line(2f) { moveTo(5f, 12.5f); lineTo(10f, 17.2f); lineTo(19f, 7f) } } }

    val ChevronRight by lazy { icon("ChevronRight") { line(1.9f) { moveTo(9.5f, 6f); lineTo(15.5f, 12f); lineTo(9.5f, 18f) } } }
}
