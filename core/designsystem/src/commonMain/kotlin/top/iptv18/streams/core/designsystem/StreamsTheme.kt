package top.iptv18.streams.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember

/** Phone/tablet theme: Material 3, dark only, driven by the tokens (Dusty Amethyst by default). */
@Composable
fun StreamsTheme(tokens: BrandTokens, fontScale: Float = 1f, tv: Boolean = false, content: @Composable () -> Unit) {
    InstallPlatformFonts()
    SideEffect { ActiveTheme.tokens = tokens }
    val colorScheme = remember(tokens) { tokens.materialColorScheme() }
    val extras = remember(tokens) { tokens.extras() }
    val typography = remember(fontScale, tv) { (if (tv) streamsTvTypography() else streamsTypography()).scaled(fontScale) }
    CompositionLocalProvider(LocalStreamsExtras provides extras) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = StreamsShapes,
            content = content,
        )
    }
}

/** Convenience accessor: `StreamsThemeExtras.current.surfaces` etc. */
val StreamsThemeExtras = LocalStreamsExtras

/** Settings › Appearance › Font size: every text style scaled by [factor]. */
fun androidx.compose.material3.Typography.scaled(factor: Float): androidx.compose.material3.Typography {
    if (factor == 1f) return this
    fun androidx.compose.ui.text.TextStyle.s() = copy(fontSize = fontSize * factor, lineHeight = lineHeight * factor)
    return copy(
        displayLarge = displayLarge.s(), displayMedium = displayMedium.s(), displaySmall = displaySmall.s(),
        headlineLarge = headlineLarge.s(), headlineMedium = headlineMedium.s(), headlineSmall = headlineSmall.s(),
        titleLarge = titleLarge.s(), titleMedium = titleMedium.s(), titleSmall = titleSmall.s(),
        bodyLarge = bodyLarge.s(), bodyMedium = bodyMedium.s(), bodySmall = bodySmall.s(),
        labelLarge = labelLarge.s(), labelMedium = labelMedium.s(), labelSmall = labelSmall.s(),
    )
}

/** Android 10+: switches [StreamsFonts] to Onest with the bundled Devanagari fallback (needs the app's resources). */
@Composable
internal expect fun InstallPlatformFonts()
