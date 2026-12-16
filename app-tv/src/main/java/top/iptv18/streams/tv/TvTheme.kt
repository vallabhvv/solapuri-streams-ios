package top.iptv18.streams.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Shapes
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import top.iptv18.streams.core.designsystem.ActiveTheme
import top.iptv18.streams.core.designsystem.BrandTokens
import top.iptv18.streams.core.designsystem.ColorMath
import top.iptv18.streams.core.designsystem.LocalStreamsExtras
import top.iptv18.streams.core.designsystem.StreamsFonts
import top.iptv18.streams.core.designsystem.StreamsShapes
import top.iptv18.streams.core.designsystem.extras
import top.iptv18.streams.core.designsystem.scaled
import top.iptv18.streams.core.designsystem.streamsTvTypography
import top.iptv18.streams.core.designsystem.toColor

/** Android TV theme (tv-material) built from the same tokens as the phone theme, with the TV type scale. */
@Composable
fun StreamsTvTheme(tokens: BrandTokens, fontScale: Float = 1f, content: @Composable () -> Unit) {
    val resources = LocalContext.current.resources
    remember { StreamsFonts.install(resources) }
    SideEffect { ActiveTheme.tokens = tokens }
    val extras = remember(tokens) { tokens.extras() }
    val colorScheme = remember(tokens) {
        val text = tokens.text.toColor()
        darkColorScheme(
            primary = tokens.primary.toColor(),
            onPrimary = tokens.onPrimary.toColor(),
            primaryContainer = ColorMath.blend(tokens.primary, tokens.selectedAlpha, tokens.background).toColor(),
            onPrimaryContainer = tokens.accentText.toColor(),
            secondary = tokens.accentText.toColor(),
            onSecondary = tokens.onPrimary.toColor(),
            secondaryContainer = tokens.raised.toColor(),
            onSecondaryContainer = text,
            tertiary = tokens.accentText.toColor(),
            onTertiary = tokens.onPrimary.toColor(),
            background = extras.surfaces.background,
            onBackground = text,
            surface = extras.surfaces.background,
            onSurface = text,
            surfaceVariant = extras.surfaces.containerMid,
            onSurfaceVariant = tokens.text2.toColor(),
            border = tokens.focus.toColor(),
            borderVariant = tokens.divider.toColor(),
            error = tokens.live.toColor(),
            onError = Color.White,
        )
    }
    val typography = remember(fontScale) {
        with(streamsTvTypography().scaled(fontScale)) {
            Typography(
                displayLarge = displayLarge, displayMedium = displayMedium, displaySmall = displaySmall,
                headlineLarge = headlineLarge, headlineMedium = headlineMedium, headlineSmall = headlineSmall,
                titleLarge = titleLarge, titleMedium = titleMedium, titleSmall = titleSmall,
                bodyLarge = bodyLarge, bodyMedium = bodyMedium, bodySmall = bodySmall,
                labelLarge = labelLarge, labelMedium = labelMedium, labelSmall = labelSmall,
            )
        }
    }
    val shapes = remember {
        with(StreamsShapes) {
            Shapes(extraSmall = extraSmall, small = small, medium = medium, large = large, extraLarge = extraLarge)
        }
    }
    CompositionLocalProvider(LocalStreamsExtras provides extras) {
        MaterialTheme(colorScheme = colorScheme, typography = typography, shapes = shapes) {
            // Screens draw straight onto the background (not inside a Surface), so set the default text and icon
            // colour here for tv-material and Material 3 components alike; otherwise text defaults to black.
            val onBackground = colorScheme.onBackground
            CompositionLocalProvider(
                androidx.tv.material3.LocalContentColor provides onBackground,
                androidx.compose.material3.LocalContentColor provides onBackground,
                content = content,
            )
        }
    }
}
