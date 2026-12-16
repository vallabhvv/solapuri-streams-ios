package top.iptv18.streams.core.designsystem

import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

/** Icons not in material-icons-core, drawn here instead of pulling in the large extended icon set. */
object StreamsIcons {
    /** Four squares: multi-screen. */
    val Grid: ImageVector by lazy {
        materialIcon(name = "Streams.Grid") {
            materialPath {
                moveTo(3f, 3f); horizontalLineToRelative(8f); verticalLineToRelative(8f); horizontalLineTo(3f); close()
                moveTo(13f, 3f); horizontalLineToRelative(8f); verticalLineToRelative(8f); horizontalLineToRelative(-8f); close()
                moveTo(3f, 13f); horizontalLineToRelative(8f); verticalLineToRelative(8f); horizontalLineTo(3f); close()
                moveTo(13f, 13f); horizontalLineToRelative(8f); verticalLineToRelative(8f); horizontalLineToRelative(-8f); close()
            }
        }
    }

    /** Four corner brackets: enter full screen. */
    val FullScreen: ImageVector by lazy {
        materialIcon(name = "Streams.FullScreen") {
            materialPath {
                moveTo(5f, 5f); horizontalLineToRelative(5f); verticalLineToRelative(2f); horizontalLineTo(7f); verticalLineToRelative(3f); horizontalLineTo(5f); close()
                moveTo(14f, 5f); horizontalLineToRelative(5f); verticalLineToRelative(5f); horizontalLineToRelative(-2f); verticalLineTo(7f); horizontalLineToRelative(-3f); close()
                moveTo(5f, 14f); horizontalLineToRelative(2f); verticalLineToRelative(3f); horizontalLineToRelative(3f); verticalLineToRelative(2f); horizontalLineTo(5f); close()
                moveTo(17f, 14f); horizontalLineToRelative(2f); verticalLineToRelative(5f); horizontalLineToRelative(-5f); verticalLineToRelative(-2f); horizontalLineToRelative(3f); close()
            }
        }
    }

    /** Arrow down onto a line: download. */
    val Download: ImageVector by lazy {
        materialIcon(name = "Streams.Download") {
            materialPath {
                moveTo(11f, 4f); horizontalLineToRelative(2f); verticalLineToRelative(8.17f); lineToRelative(3.59f, -3.58f)
                lineTo(18f, 10f); lineToRelative(-6f, 6f); lineToRelative(-6f, -6f); lineToRelative(1.41f, -1.41f)
                lineTo(11f, 12.17f); close()
                moveTo(5f, 18f); horizontalLineToRelative(14f); verticalLineToRelative(2f); horizontalLineTo(5f); close()
            }
        }
    }

    /** Rounded square: stop (a recording). */
    val Stop: ImageVector by lazy {
        materialIcon(name = "Streams.Stop") {
            materialPath {
                moveTo(7f, 6f); horizontalLineToRelative(10f); curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f); verticalLineToRelative(10f)
                curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f); horizontalLineTo(7f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                verticalLineTo(7f); curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); close()
            }
        }
    }

    /** Bin: delete. */
    val Delete: ImageVector by lazy {
        materialIcon(name = "Streams.Delete") {
            materialPath {
                moveTo(6f, 19f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(8f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineTo(7f); horizontalLineTo(6f); close()
                moveTo(19f, 4f); horizontalLineToRelative(-3.5f); lineToRelative(-1f, -1f); horizontalLineToRelative(-5f); lineToRelative(-1f, 1f)
                horizontalLineTo(5f); verticalLineToRelative(2f); horizontalLineToRelative(14f); close()
            }
        }
    }

    /** Circular "replay" arrow around a small play triangle: catch-up TV. */
    val CatchUp: ImageVector by lazy {
        materialIcon(name = "Streams.CatchUp") {
            materialPath {
                moveTo(12f, 5f); verticalLineTo(1f); lineTo(7f, 6f); lineToRelative(5f, 5f); verticalLineTo(7f)
                curveToRelative(3.31f, 0f, 6f, 2.69f, 6f, 6f); reflectiveCurveToRelative(-2.69f, 6f, -6f, 6f)
                reflectiveCurveToRelative(-6f, -2.69f, -6f, -6f); horizontalLineTo(4f)
                curveToRelative(0f, 4.42f, 3.58f, 8f, 8f, 8f); reflectiveCurveToRelative(8f, -3.58f, 8f, -8f)
                reflectiveCurveToRelative(-3.58f, -8f, -8f, -8f); close()
                moveTo(10.5f, 10.5f); verticalLineToRelative(5f); lineToRelative(4f, -2.5f); close()
            }
        }
    }
}
