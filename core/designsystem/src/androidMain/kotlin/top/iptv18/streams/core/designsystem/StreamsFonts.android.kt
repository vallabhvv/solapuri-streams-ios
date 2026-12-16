package top.iptv18.streams.core.designsystem

import android.content.res.Resources
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

/**
 * Onest (SIL OFL 1.1), bundled as a variable font so it works offline on TV boxes. The design uses three weights:
 * 400, 500 and 600; heavier weights requested by older code render as 600 and lighter ones as 400.
 */
actual val OnestFontFamily: FontFamily = FontFamily(
    listOf(
        FontWeight.Thin to 400, FontWeight.ExtraLight to 400, FontWeight.Light to 400, FontWeight.Normal to 400,
        FontWeight.Medium to 500,
        FontWeight.SemiBold to 600, FontWeight.Bold to 600, FontWeight.ExtraBold to 600, FontWeight.Black to 600,
    ).map { (weight, axis) ->
        Font(resId = R.font.onest_variable, weight = weight, variationSettings = FontVariation.Settings(FontVariation.weight(axis)))
    },
)

/** The family every text style uses; [StreamsFonts.install] adds the Devanagari fallback where the platform allows. */
actual object StreamsFonts {
    @Volatile
    private var current: FontFamily = OnestFontFamily

    actual val family: FontFamily get() = current

    @Volatile
    private var installed = false

    /**
     * Android 10+: Onest with Noto Sans Devanagari (also bundled) as its fallback, so Hindi and Marathi text uses
     * the same weights. Older versions fall back to the system's Devanagari font.
     */
    fun install(resources: Resources) {
        if (installed) return
        installed = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { current = FontFamily(androidx.compose.ui.text.font.Typeface(withDevanagari(resources))) }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun withDevanagari(res: Resources): android.graphics.Typeface {
        fun family(id: Int): android.graphics.fonts.FontFamily {
            fun font(weight: Int) = android.graphics.fonts.Font.Builder(res, id)
                .setWeight(weight)
                .setFontVariationSettings("'wght' $weight")
                .build()
            return android.graphics.fonts.FontFamily.Builder(font(400)).addFont(font(500)).addFont(font(600)).build()
        }
        return android.graphics.Typeface.CustomFallbackBuilder(family(R.font.onest_variable))
            .addCustomFallback(family(R.font.noto_sans_devanagari_variable))
            .setSystemFallback("sans-serif")
            .build()
    }
}
