package top.iptv18.streams.core.designsystem

import kotlin.math.pow
import kotlin.math.roundToInt

/** Pure colour helpers (WCAG 2.x relative luminance and contrast), usable from JVM unit tests. */
object ColorMath {

    fun red(argb: Long): Int = ((argb shr 16) and 0xFF).toInt()
    fun green(argb: Long): Int = ((argb shr 8) and 0xFF).toInt()
    fun blue(argb: Long): Int = (argb and 0xFF).toInt()

    fun argb(alpha: Int, red: Int, green: Int, blue: Int): Long =
        ((alpha.toLong() and 0xFF) shl 24) or
            ((red.toLong() and 0xFF) shl 16) or
            ((green.toLong() and 0xFF) shl 8) or
            (blue.toLong() and 0xFF)

    /** Composites [foreground] at [alpha] over an opaque [background]; returns an opaque colour. */
    fun blend(foreground: Long, alpha: Float, background: Long): Long {
        fun mix(f: Int, b: Int) = (b + (f - b) * alpha).roundToInt().coerceIn(0, 255)
        return argb(
            0xFF,
            mix(red(foreground), red(background)),
            mix(green(foreground), green(background)),
            mix(blue(foreground), blue(background)),
        )
    }

    fun relativeLuminance(argb: Long): Double {
        fun channel(c: Int): Double {
            val s = c / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(red(argb)) + 0.7152 * channel(green(argb)) + 0.0722 * channel(blue(argb))
    }

    fun contrastRatio(a: Long, b: Long): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val lighter = maxOf(la, lb)
        val darker = minOf(la, lb)
        return (lighter + 0.05) / (darker + 0.05)
    }

    const val WHITE: Long = 0xFFFFFFFF
}
