package top.iptv18.streams.mobile.ui

import top.iptv18.streams.core.model.CategoryIds

// Live TV is in LiveTvScreen.kt; Movies and Series in VodScreens.kt. Shared empty-state wording:

internal fun emptyTitle(category: String, what: String) = when (category) {
    CategoryIds.FAVORITES -> "No favourite $what yet"
    CategoryIds.RECENT -> "Nothing watched yet"
    else -> "No $what here"
}

internal fun emptyBody(category: String) = when (category) {
    CategoryIds.FAVORITES -> "Tap the heart on an item to add it here."
    CategoryIds.RECENT -> "What you watch appears here."
    else -> "Try another category, or update the playlist from the top bar."
}
