package top.iptv18.streams.brand

import top.iptv18.streams.brand.solapuristreams.R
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

    /** In-app logo (placeholder from the 128 px logo; replace with original artwork). */
    val logoRes: Int = R.drawable.brand_logo

    /** Colour tokens: Dusty Amethyst (design system "Prime Time", 2026-12-03). */
    val tokens: BrandTokens = BrandTokens.DustyAmethyst
}
