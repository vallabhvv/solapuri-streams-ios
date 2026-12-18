package top.iptv18.streams.feature.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.iptv18.streams.core.data.Opt
import top.iptv18.streams.core.data.ThemeColor
import top.iptv18.streams.core.designsystem.BrandTokens
import top.iptv18.streams.core.designsystem.withUserColors

/** Settings › Appearance › Color theme › Selection color: white highlight (true) or the accent colour. */
val LocalSelectionWhite = staticCompositionLocalOf { false }

/**
 * Applies Settings › Appearance (font size, background and accent colours, selection colour) to [content], which
 * receives the brand tokens with the user's colours and the font scale. Needs [LocalStreamsGraph].
 */
@Composable
fun UserTheme(base: BrandTokens, content: @Composable (tokens: BrandTokens, fontScale: Float) -> Unit) {
    val options by LocalStreamsGraph.current.options.options.collectAsStateWithLifecycle()
    val accent = options.accent
    val background = options.background
    val tokens = remember(base, accent, background) {
        base.withUserColors(
            accent = accent.takeIf { it != ThemeColor.BRAND }?.argb,
            background = background.takeIf { it != ThemeColor.BRAND }?.argb,
        )
    }
    CompositionLocalProvider(LocalSelectionWhite provides options.bool(Opt.SELECTION_WHITE)) {
        content(tokens, options.fontSize.scale)
    }
}
