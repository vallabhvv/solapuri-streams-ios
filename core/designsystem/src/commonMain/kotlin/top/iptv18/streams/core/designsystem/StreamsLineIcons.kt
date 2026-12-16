package top.iptv18.streams.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Outline icons in the design's style (24-unit grid, 1.8 stroke, round caps and joins). Drawn here so the app does
 * not need the large extended icon set. Tinted by [androidx.compose.material3.Icon] like any other icon.
 */
object StreamsLineIcons {
    private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name = "Line.$name", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block,
            )
            .build()

    /** Circle of [r] around ([cx], [cy]) as two arcs. */
    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = cx + r, y1 = cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = cx - r, y1 = cy)
        close()
    }

    /** Rounded rectangle from ([l], [t]) to ([r], [b]) with corner radius [c]. */
    private fun PathBuilder.rect(l: Float, t: Float, r: Float, b: Float, c: Float) {
        moveTo(l + c, t)
        lineTo(r - c, t); arcTo(c, c, 0f, false, true, r, t + c)
        lineTo(r, b - c); arcTo(c, c, 0f, false, true, r - c, b)
        lineTo(l + c, b); arcTo(c, c, 0f, false, true, l, b - c)
        lineTo(l, t + c); arcTo(c, c, 0f, false, true, l + c, t)
        close()
    }

    /** Television with antenna: live TV. */
    val Tv by lazy {
        icon("Tv") {
            rect(3f, 7f, 21f, 20f, 2.5f)
            moveTo(8f, 3f); lineTo(12f, 7f); lineTo(16f, 3f)
        }
    }

    /** Film strip: movies. */
    val Film by lazy {
        icon("Film") {
            rect(4f, 3.5f, 20f, 20.5f, 2f)
            moveTo(8f, 3.5f); lineTo(8f, 20.5f)
            moveTo(16f, 3.5f); lineTo(16f, 20.5f)
            moveTo(4f, 12f); lineTo(20f, 12f)
            moveTo(4f, 7.75f); lineTo(8f, 7.75f); moveTo(4f, 16.25f); lineTo(8f, 16.25f)
            moveTo(16f, 7.75f); lineTo(20f, 7.75f); moveTo(16f, 16.25f); lineTo(20f, 16.25f)
        }
    }

    /** Books on a shelf: series. */
    val Library by lazy {
        icon("Library") {
            moveTo(5f, 4f); lineTo(5f, 20f)
            moveTo(9.5f, 4f); lineTo(9.5f, 20f)
            moveTo(14f, 4.5f); lineTo(19f, 19.5f)
        }
    }

    /** Microphone: voice search. */
    val Mic by lazy {
        icon("Mic") {
            rect(9f, 3f, 15f, 14f, 3f)
            moveTo(5.5f, 11f); arcTo(6.5f, 6.5f, 0f, false, false, 18.5f, 11f)
            moveTo(12f, 17.5f); lineTo(12f, 21f)
            moveTo(9f, 21f); lineTo(15f, 21f)
        }
    }

    val Search by lazy {
        icon("Search") {
            circle(11f, 11f, 6.5f)
            moveTo(20f, 20f); lineTo(15.8f, 15.8f)
        }
    }

    /** Gear: eight teeth around a hub. */
    val Settings by lazy {
        icon("Settings") {
            fun p(r: Float, deg: Double) = Pair(12f + r * kotlin.math.cos((deg * kotlin.math.PI / 180.0)).toFloat(), 12f + r * kotlin.math.sin((deg * kotlin.math.PI / 180.0)).toFloat())
            for (i in 0 until 8) {
                val a = i * 45.0
                val v1 = p(6.6f, a - 22.5); val o1 = p(9f, a - 9.0); val o2 = p(9f, a + 9.0); val v2 = p(6.6f, a + 22.5)
                if (i == 0) moveTo(v1.first, v1.second)
                lineTo(o1.first, o1.second); lineTo(o2.first, o2.second); lineTo(v2.first, v2.second)
            }
            close()
            circle(12f, 12f, 2.8f)
        }
    }

    val Home by lazy {
        icon("Home") {
            moveTo(4f, 10.5f); lineTo(12f, 4f); lineTo(20f, 10.5f)
            moveTo(6f, 9f); lineTo(6f, 19f); arcTo(1f, 1f, 0f, false, false, 7f, 20f); lineTo(17f, 20f); arcTo(1f, 1f, 0f, false, false, 18f, 19f); lineTo(18f, 9f)
            moveTo(10f, 20f); lineTo(10f, 14.5f); lineTo(14f, 14.5f); lineTo(14f, 20f)
        }
    }

    val Calendar by lazy {
        icon("Calendar") {
            rect(4f, 5.5f, 20f, 20f, 2f)
            moveTo(4f, 10f); lineTo(20f, 10f)
            moveTo(8.5f, 3.5f); lineTo(8.5f, 7f)
            moveTo(15.5f, 3.5f); lineTo(15.5f, 7f)
            moveTo(8f, 13.5f); lineTo(8.01f, 13.5f); moveTo(12f, 13.5f); lineTo(12.01f, 13.5f); moveTo(16f, 13.5f); lineTo(16.01f, 13.5f)
            moveTo(8f, 16.5f); lineTo(8.01f, 16.5f); moveTo(12f, 16.5f); lineTo(12.01f, 16.5f); moveTo(16f, 16.5f); lineTo(16.01f, 16.5f)
        }
    }

    val Grid by lazy {
        icon("Grid") {
            rect(4f, 4f, 10.5f, 10.5f, 1.5f); rect(13.5f, 4f, 20f, 10.5f, 1.5f)
            rect(4f, 13.5f, 10.5f, 20f, 1.5f); rect(13.5f, 13.5f, 20f, 20f, 1.5f)
        }
    }

    /** Two arrows in a circle: update. */
    val Refresh by lazy {
        icon("Refresh") {
            moveTo(19.5f, 12f); arcTo(7.5f, 7.5f, 0f, false, false, 6.2f, 7.2f)
            moveTo(4.5f, 12f); arcTo(7.5f, 7.5f, 0f, false, false, 17.8f, 16.8f)
            moveTo(6f, 3.8f); lineTo(6.2f, 7.4f); lineTo(9.7f, 7f)
            moveTo(18f, 20.2f); lineTo(17.8f, 16.6f); lineTo(14.3f, 17f)
        }
    }

    val Heart by lazy {
        icon("Heart") {
            moveTo(12f, 19.5f)
            curveTo(5f, 15f, 3f, 11.5f, 3.5f, 8.5f)
            curveTo(4f, 5.5f, 8.5f, 3.8f, 12f, 7.5f)
            curveTo(15.5f, 3.8f, 20f, 5.5f, 20.5f, 8.5f)
            curveTo(21f, 11.5f, 19f, 15f, 12f, 19.5f)
            close()
        }
    }

    val Star by lazy {
        icon("Star") {
            moveTo(12f, 3.5f); lineTo(14.6f, 8.8f); lineTo(20.4f, 9.6f); lineTo(16.2f, 13.7f); lineTo(17.2f, 19.5f)
            lineTo(12f, 16.8f); lineTo(6.8f, 19.5f); lineTo(7.8f, 13.7f); lineTo(3.6f, 9.6f); lineTo(9.4f, 8.8f); close()
        }
    }

    val Download by lazy {
        icon("Download") {
            moveTo(12f, 4f); lineTo(12f, 15f)
            moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f)
            moveTo(4.5f, 15.5f); lineTo(4.5f, 18f); arcTo(1.5f, 1.5f, 0f, false, false, 6f, 19.5f); lineTo(18f, 19.5f); arcTo(1.5f, 1.5f, 0f, false, false, 19.5f, 18f); lineTo(19.5f, 15.5f)
        }
    }

    /** Clock with a back arrow: catch-up / history. */
    val History by lazy {
        icon("History") {
            moveTo(4.5f, 12f); arcTo(7.5f, 7.5f, 0f, true, true, 6.7f, 17.3f)
            moveTo(3.5f, 8.5f); lineTo(4.5f, 12f); lineTo(7.8f, 10.8f)
            moveTo(12f, 8f); lineTo(12f, 12f); lineTo(14.8f, 13.8f)
        }
    }

    /** List with a play triangle: playlists. */
    val Playlist by lazy {
        icon("Playlist") {
            moveTo(4f, 6f); lineTo(18f, 6f)
            moveTo(4f, 11f); lineTo(12f, 11f)
            moveTo(4f, 16f); lineTo(10f, 16f)
            moveTo(15f, 12.5f); lineTo(20f, 15.5f); lineTo(15f, 18.5f); close()
        }
    }

    val Lock by lazy {
        icon("Lock") {
            rect(5f, 10.5f, 19f, 20f, 2f)
            moveTo(8f, 10.5f); lineTo(8f, 7.5f); arcTo(4f, 4f, 0f, false, true, 16f, 7.5f); lineTo(16f, 10.5f)
        }
    }

    val Info by lazy {
        icon("Info") {
            circle(12f, 12f, 8.5f)
            moveTo(12f, 11f); lineTo(12f, 16f)
            moveTo(12f, 8f); lineTo(12.01f, 8f)
        }
    }

    /** Sliders: general settings. */
    val Sliders by lazy {
        icon("Sliders") {
            moveTo(4f, 7f); lineTo(20f, 7f)
            moveTo(4f, 17f); lineTo(20f, 17f)
            circle(9f, 7f, 2.2f)
            circle(15f, 17f, 2.2f)
        }
    }

    /** Palette: appearance. */
    val Palette by lazy {
        icon("Palette") {
            moveTo(12f, 3.5f)
            arcTo(8.5f, 8.5f, 0f, false, false, 12f, 20.5f)
            curveTo(13.5f, 20.5f, 13.8f, 19f, 13.2f, 18f)
            curveTo(12.6f, 17f, 13.3f, 15.5f, 14.8f, 15.5f)
            lineTo(16.5f, 15.5f)
            arcTo(4f, 4f, 0f, false, false, 20.5f, 11.5f)
            arcTo(8.5f, 8f, 0f, false, false, 12f, 3.5f)
            close()
            moveTo(8f, 11f); lineTo(8.01f, 11f)
            moveTo(10.5f, 7.5f); lineTo(10.51f, 7.5f)
            moveTo(15f, 8.5f); lineTo(15.01f, 8.5f)
        }
    }

    val Play by lazy {
        icon("Play") {
            moveTo(7f, 4.5f); lineTo(19f, 12f); lineTo(7f, 19.5f); close()
        }
    }

    /** Game pad: remote control. */
    val Remote by lazy {
        icon("Remote") {
            rect(3f, 7f, 21f, 17.5f, 4f)
            moveTo(7f, 12.2f); lineTo(10.5f, 12.2f)
            moveTo(8.75f, 10.5f); lineTo(8.75f, 14f)
            moveTo(15f, 11f); lineTo(15.01f, 11f)
            moveTo(17f, 13.5f); lineTo(17.01f, 13.5f)
        }
    }

    val More by lazy {
        icon("More") {
            moveTo(5f, 12f); lineTo(5.01f, 12f)
            moveTo(12f, 12f); lineTo(12.01f, 12f)
            moveTo(19f, 12f); lineTo(19.01f, 12f)
        }
    }

    val ChevronRight by lazy { icon("ChevronRight") { moveTo(9.5f, 6f); lineTo(15.5f, 12f); lineTo(9.5f, 18f) } }
    val ChevronDown by lazy { icon("ChevronDown") { moveTo(6f, 9.5f); lineTo(12f, 15.5f); lineTo(18f, 9.5f) } }
    val ArrowLeft by lazy { icon("ArrowLeft") { moveTo(19.5f, 12f); lineTo(4.5f, 12f); moveTo(10.5f, 6f); lineTo(4.5f, 12f); lineTo(10.5f, 18f) } }
    val Check by lazy { icon("Check") { moveTo(5f, 12.5f); lineTo(9.8f, 17f); lineTo(19f, 7.5f) } }
    val Close by lazy { icon("Close") { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) } }
    val Plus by lazy { icon("Plus") { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) } }
}
