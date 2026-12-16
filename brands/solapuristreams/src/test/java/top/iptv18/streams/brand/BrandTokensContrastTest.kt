package top.iptv18.streams.brand

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.iptv18.streams.core.designsystem.ColorMath
import top.iptv18.streams.core.designsystem.withUserColors

/** Guards readability of the palette (WCAG 2.x contrast) so a future token change cannot silently break it. */
class BrandTokensContrastTest {

    private val t = Brand.tokens

    private fun assertContrast(label: String, fg: Long, bg: Long, minimum: Double) {
        val ratio = ColorMath.contrastRatio(fg, bg)
        assertTrue("$label contrast %.2f < %.1f".format(ratio, minimum), ratio >= minimum)
    }

    @Test
    fun primaryTextIsReadableOnAllSurfaces() {
        for (bg in listOf(t.background, t.surface, t.raised, t.raised2)) {
            assertContrast("text on surface", t.text, bg, 7.0)
        }
    }

    @Test
    fun secondaryAndTertiaryTextMeetMinimums() {
        assertContrast("text2", t.text2, t.background, 4.5)
        assertContrast("text3 (metadata, disabled)", t.text3, t.background, 3.0)
        assertContrast("accent text", t.accentText, t.background, 4.5)
    }

    @Test
    fun buttonTextIsReadableOnPrimaryAndTvFocusIsVisible() {
        assertContrast("onPrimary on primary", t.onPrimary, t.primary, 4.5)
        assertContrast("onPrimary on pressed", t.onPrimary, t.primaryPressed, 4.5)
        assertContrast("TV focus outline vs background", t.focus, t.background, 3.0)
    }

    @Test
    fun userAccentColoursKeepReadableButtonText() {
        val accents = listOf(0xFFF44336, 0xFF2196F3, 0xFF00BCD4, 0xFFFFEB3B, 0xFF4CAF50, 0xFF9E9E9E, 0xFF3F51B5)
        for (a in accents) {
            val u = t.withUserColors(accent = a, background = null)
            assertContrast("onPrimary on %08X".format(a), u.onPrimary, u.primary, 3.0)
        }
    }

    @Test
    fun brandIdentityIsStable() {
        assertEquals("solapuristreams", Brand.ID)
        assertEquals("Solapuri Streams", Brand.DISPLAY_NAME)
    }
}
