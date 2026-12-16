package top.iptv18.streams.core.designsystem

import kotlin.concurrent.Volatile

/**
 * Brand-neutral colour tokens (design system "Prime Time"). Each brand module supplies one instance.
 * Colours are ARGB longs (0xAARRGGBB) so the tokens stay plain Kotlin and are unit-testable on the JVM.
 */
data class BrandTokens(
    /** App background. */
    val background: Long,
    /** Cards, sheets, inputs, TV rail. */
    val surface: Long,
    /** Chips, secondary buttons, badges. */
    val raised: Long,
    /** Toggle track off, progress track. */
    val raised2: Long,
    /** 1 dp lines and borders. */
    val divider: Long,
    /** Primary text and icons. */
    val text: Long,
    /** Secondary text, inactive icons. */
    val text2: Long,
    /** Tertiary text, metadata, disabled. */
    val text3: Long,
    /** Primary buttons, active chip, toggle on, progress. */
    val primary: Long,
    val primaryPressed: Long,
    /** Selected text and icons, links, section labels. */
    val accentText: Long,
    /** Text and icons on [primary]. */
    val onPrimary: Long,
    /** Live badge, destructive actions, errors. */
    val live: Long,
    val success: Long,
    /** Rating star, warnings. */
    val warning: Long,
    /** TV focus outline. */
    val focus: Long,
    /** Opacity of [primary] behind selected rows and the active nav pill. */
    val selectedAlpha: Float = 0.14f,
) {
    companion object {
        /** Dusty Amethyst: the default theme. */
        val DustyAmethyst = BrandTokens(
            background = 0xFF121115,
            surface = 0xFF1A191E,
            raised = 0xFF232228,
            raised2 = 0xFF2D2C33,
            divider = 0xFF2B2A31,
            text = 0xFFF1EFF4,
            text2 = 0xFFABA7B4,
            text3 = 0xFF75717F,
            primary = 0xFFA48FD8,
            primaryPressed = 0xFF9480CC,
            accentText = 0xFFC3B4EA,
            onPrimary = 0xFF17131F,
            live = 0xFFE5484D,
            success = 0xFF4CB782,
            warning = 0xFFE2A545,
            focus = 0xFFC3B4EA,
        )
    }
}

/** The tokens in use, for code outside a Compose theme (the player). Set by the app themes. */
object ActiveTheme {
    @Volatile
    var tokens: BrandTokens = BrandTokens.DustyAmethyst
}

/**
 * The tokens with the user's colour choices (Settings › Appearance › Color theme). [accent] becomes the primary
 * colour, with its pressed, accent-text and focus shades derived the same way as Dusty Amethyst's; [background]
 * tints the page, surfaces and dividers (kept dark so text stays readable). Null keeps the brand's own colour.
 */
fun BrandTokens.withUserColors(accent: Long?, background: Long?): BrandTokens {
    var t = this
    if (accent != null) {
        val light = ColorMath.relativeLuminance(accent) > 0.22
        t = t.copy(
            primary = accent,
            primaryPressed = ColorMath.blend(0xFF000000, 0.10f, accent),
            accentText = ColorMath.blend(ColorMath.WHITE, 0.35f, accent),
            focus = ColorMath.blend(ColorMath.WHITE, 0.35f, accent),
            onPrimary = if (light) ColorMath.blend(0xFF000000, 0.85f, accent) else ColorMath.WHITE,
        )
    }
    if (background != null) {
        val luminance = ColorMath.relativeLuminance(background)
        // Neutral darks (Dark, Black, Dark grey…) are used as they are; bright colours become a dark tint.
        val page = if (luminance < 0.06) background else ColorMath.blend(background, 0.12f, 0xFF0E0D11)
        t = t.copy(
            background = page,
            surface = ColorMath.blend(ColorMath.WHITE, 0.035f, page),
            raised = ColorMath.blend(ColorMath.WHITE, 0.07f, page),
            raised2 = ColorMath.blend(ColorMath.WHITE, 0.11f, page),
            divider = ColorMath.blend(ColorMath.WHITE, 0.10f, page),
        )
    }
    return t
}
