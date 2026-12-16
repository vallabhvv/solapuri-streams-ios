package top.iptv18.streams.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The family every text style uses: Onest (SIL OFL 1.1), weights 400/500/600, with a Devanagari fallback. */
/** Onest alone (no fallback). */
expect val OnestFontFamily: FontFamily

expect object StreamsFonts {
    val family: FontFamily
}

private fun style(family: FontFamily, size: Int, line: Int, weight: FontWeight) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = 0.sp,
)

/**
 * Phone and tablet type scale (dp): Display 28/34, Title 20/26, Section 16/22, Card title 14/19, Body 14/20,
 * Small 13/18, Caption 12/16, Micro 11/14. The larger Material slots step up from Display.
 */
fun streamsTypography(family: FontFamily = StreamsFonts.family): Typography = Typography(
    displayLarge = style(family, 36, 44, FontWeight.SemiBold),
    displayMedium = style(family, 32, 40, FontWeight.SemiBold),
    displaySmall = style(family, 28, 34, FontWeight.SemiBold), // Display
    headlineLarge = style(family, 26, 32, FontWeight.SemiBold),
    headlineMedium = style(family, 24, 30, FontWeight.SemiBold),
    headlineSmall = style(family, 22, 28, FontWeight.SemiBold),
    titleLarge = style(family, 20, 26, FontWeight.SemiBold), // Title
    titleMedium = style(family, 16, 22, FontWeight.SemiBold), // Section
    titleSmall = style(family, 14, 19, FontWeight.SemiBold), // Card title
    bodyLarge = style(family, 15, 22, FontWeight.Normal),
    bodyMedium = style(family, 14, 20, FontWeight.Normal), // Body
    bodySmall = style(family, 13, 18, FontWeight.Normal), // Small
    labelLarge = style(family, 14, 20, FontWeight.SemiBold), // buttons
    labelMedium = style(family, 12, 16, FontWeight.Normal), // Caption
    labelSmall = style(family, 11, 14, FontWeight.Medium), // Micro
)

/** TV type scale (dp): Display 32/40, Title 26/32, Section 20/26, Body 15/22, Meta 13/18; nothing below 12. */
fun streamsTvTypography(family: FontFamily = StreamsFonts.family): Typography = Typography(
    displayLarge = style(family, 40, 48, FontWeight.SemiBold),
    displayMedium = style(family, 36, 44, FontWeight.SemiBold),
    displaySmall = style(family, 32, 40, FontWeight.SemiBold), // Display
    headlineLarge = style(family, 30, 38, FontWeight.SemiBold),
    headlineMedium = style(family, 28, 34, FontWeight.SemiBold),
    headlineSmall = style(family, 26, 32, FontWeight.SemiBold), // Title
    titleLarge = style(family, 20, 26, FontWeight.SemiBold), // Section
    titleMedium = style(family, 18, 24, FontWeight.SemiBold),
    titleSmall = style(family, 16, 22, FontWeight.SemiBold),
    bodyLarge = style(family, 16, 24, FontWeight.Normal),
    bodyMedium = style(family, 15, 22, FontWeight.Normal), // Body
    bodySmall = style(family, 13, 18, FontWeight.Normal), // Meta
    labelLarge = style(family, 15, 20, FontWeight.SemiBold),
    labelMedium = style(family, 13, 18, FontWeight.Medium),
    labelSmall = style(family, 12, 16, FontWeight.Medium),
)

/** Phone typography with Onest only (before the theme installs the fallback); kept for code that needs a default. */
val StreamsTypography: Typography = streamsTypography(OnestFontFamily)

/** Radius: badge 6, poster 8, control 10, card 12, sheet 16 (chips and pills use [androidx.compose.foundation.shape.CircleShape]). */
val StreamsShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(StreamsDimens.RadiusBadge),
    small = RoundedCornerShape(StreamsDimens.RadiusPoster),
    medium = RoundedCornerShape(StreamsDimens.RadiusControl),
    large = RoundedCornerShape(StreamsDimens.RadiusCard),
    extraLarge = RoundedCornerShape(StreamsDimens.RadiusSheet),
)
