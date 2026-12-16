package top.iptv18.streams.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor

/** Surface colours, lowest to highest. */
@Immutable
data class StreamsSurfaces(
    /** App background. */
    val background: Color,
    /** Cards, sheets, inputs, rails (surface). */
    val container: Color,
    /** Same as [container]; kept for screens that layer a low card on the page. */
    val containerLow: Color,
    /** Chips, secondary buttons, badges (raised). */
    val containerMid: Color,
    /** Toggle track off, progress track (raised2). */
    val containerHigh: Color,
)

/** Tokens Material's ColorScheme cannot express. */
@Immutable
data class StreamsExtras(
    val surfaces: StreamsSurfaces,
    val text: Color,
    /** text2. */
    val textSecondary: Color,
    /** text3. */
    val textMuted: Color,
    /** TV focus outline and selected-text colour. */
    val focusRing: Color,
    val accentText: Color,
    val primary: Color,
    val primaryPressed: Color,
    val onPrimary: Color,
    /** [primary] at 14 %: selected rows and the active nav pill. */
    val selected: Color,
    val divider: Color,
    val live: Color,
    val success: Color,
    val warning: Color,
    /** No glows in this design: transparent (kept so older call sites draw nothing). */
    val glow: Color,
    /** Links and informational accents. */
    val info: Color,
    /** Flat primary fill (the design has no gradients; kept as a Brush for existing call sites). */
    val primaryGradient: Brush,
    /** Flat primary fill (see [primaryGradient]). */
    val accentGradient: Brush,
)

fun Long.toColor(): Color = Color(this.toInt())

/** Token colours for code outside a composition (menu builders, the player). Follows the colour theme in use. */
object StreamsPalette {
    val live: Color get() = ActiveTheme.tokens.live.toColor()
    val primary: Color get() = ActiveTheme.tokens.primary.toColor()
    val onPrimary: Color get() = ActiveTheme.tokens.onPrimary.toColor()
    val surface: Color get() = ActiveTheme.tokens.surface.toColor()
    val raised: Color get() = ActiveTheme.tokens.raised.toColor()
    val accentText: Color get() = ActiveTheme.tokens.accentText.toColor()
    val warning: Color get() = ActiveTheme.tokens.warning.toColor()
    val success: Color get() = ActiveTheme.tokens.success.toColor()
}

fun BrandTokens.surfaces(): StreamsSurfaces = StreamsSurfaces(
    background = background.toColor(),
    container = surface.toColor(),
    containerLow = surface.toColor(),
    containerMid = raised.toColor(),
    containerHigh = raised2.toColor(),
)

fun BrandTokens.extras(): StreamsExtras {
    val primaryColor = primary.toColor()
    return StreamsExtras(
        surfaces = surfaces(),
        text = text.toColor(),
        textSecondary = text2.toColor(),
        textMuted = text3.toColor(),
        focusRing = focus.toColor(),
        accentText = accentText.toColor(),
        primary = primaryColor,
        primaryPressed = primaryPressed.toColor(),
        onPrimary = onPrimary.toColor(),
        selected = primaryColor.copy(alpha = selectedAlpha),
        divider = divider.toColor(),
        live = live.toColor(),
        success = success.toColor(),
        warning = warning.toColor(),
        glow = Color.Transparent,
        info = accentText.toColor(),
        primaryGradient = SolidColor(primaryColor),
        accentGradient = SolidColor(primaryColor),
    )
}

fun BrandTokens.materialColorScheme(): ColorScheme {
    val s = surfaces()
    val textColor = text.toColor()
    return darkColorScheme(
        primary = primary.toColor(),
        onPrimary = onPrimary.toColor(),
        primaryContainer = ColorMath.blend(primary, selectedAlpha, background).toColor(),
        onPrimaryContainer = accentText.toColor(),
        secondary = accentText.toColor(),
        onSecondary = onPrimary.toColor(),
        secondaryContainer = s.containerMid,
        onSecondaryContainer = textColor,
        tertiary = accentText.toColor(),
        onTertiary = onPrimary.toColor(),
        background = s.background,
        onBackground = textColor,
        surface = s.background,
        onSurface = textColor,
        surfaceVariant = s.containerMid,
        onSurfaceVariant = text2.toColor(),
        surfaceContainerLowest = s.background,
        surfaceContainerLow = s.container,
        surfaceContainer = s.container,
        surfaceContainerHigh = s.containerMid,
        surfaceContainerHighest = s.containerHigh,
        surfaceBright = s.containerHigh,
        surfaceDim = s.background,
        outline = divider.toColor(),
        outlineVariant = divider.toColor(),
        error = live.toColor(),
        onError = Color.White,
        inverseSurface = textColor,
        inverseOnSurface = s.background,
        inversePrimary = primaryPressed.toColor(),
        scrim = Color.Black,
    )
}

val LocalStreamsExtras = staticCompositionLocalOf<StreamsExtras> {
    error("StreamsExtras not provided: wrap content in StreamsTheme or the TV theme.")
}
