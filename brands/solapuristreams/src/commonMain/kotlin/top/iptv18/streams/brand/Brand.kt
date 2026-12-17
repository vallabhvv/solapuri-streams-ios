package top.iptv18.streams.brand

import top.iptv18.streams.core.designsystem.BrandTokens

/**
 * Brand contract. Every brand module exposes `top.iptv18.streams.brand.Brand` with the same members,
 * so app code stays brand-neutral and the brand is chosen by the `brand` product flavor.
 */
object Brand {
    const val ID: String = "solapuristreams"
    const val DISPLAY_NAME: String = "Solapuri Streams"
    const val WEBSITE: String = "https://solapuristreams.iptv18.top"

    /** Tagline (as on the website), shown under the name in the start animation. */
    const val TAGLINE: String = "Your World of Entertainment, One App."

    /** Colour tokens: Dusty Amethyst (design system "Prime Time", 2026-12-03). */
    val tokens: BrandTokens = BrandTokens.DustyAmethyst
}

/** The in-app logo (Android: R.drawable.brand_logo; iOS: the same PNG in the app bundle). */
@androidx.compose.runtime.Composable
expect fun brandLogo(): androidx.compose.ui.graphics.painter.Painter
