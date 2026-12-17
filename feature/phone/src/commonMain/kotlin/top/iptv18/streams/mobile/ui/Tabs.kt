package top.iptv18.streams.mobile.ui

import androidx.compose.ui.graphics.vector.ImageVector

/** The phone's main sections (tabs on wide screens, bottom bar in portrait). */
enum class Tab(val label: String, val icon: ImageVector) {
    LIVE("Live TV", top.iptv18.streams.core.designsystem.StreamsLineIcons.Tv),
    MOVIES("Movies", top.iptv18.streams.core.designsystem.StreamsLineIcons.Film),
    SERIES("Series", top.iptv18.streams.core.designsystem.StreamsLineIcons.Library),
    SEARCH("Search", top.iptv18.streams.core.designsystem.StreamsLineIcons.Search),
    SETTINGS("Settings", top.iptv18.streams.core.designsystem.StreamsLineIcons.Settings),
}
