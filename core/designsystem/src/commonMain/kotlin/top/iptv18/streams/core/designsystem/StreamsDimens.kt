package top.iptv18.streams.core.designsystem

import androidx.compose.ui.unit.dp

/** Spacing, sizes and radii of the design system (dp). Screens use these instead of inline numbers. */
object StreamsDimens {
    // Spacing scale
    val Space4 = 4.dp
    val Space8 = 8.dp
    val Space12 = 12.dp
    val Space16 = 16.dp
    val Space24 = 24.dp
    val Space32 = 32.dp

    /** Phone screen margin, gap between sections and between cards. */
    val ScreenMargin = 16.dp
    val SectionGap = 24.dp
    val CardGap = 10.dp

    // Radius
    val RadiusBadge = 6.dp
    val RadiusPoster = 8.dp
    val RadiusControl = 10.dp
    val RadiusCard = 12.dp
    val RadiusSheet = 16.dp
    val RadiusLiveBadge = 5.dp

    // Phone sizes
    val AppBarHeight = 56.dp
    val BottomNavHeight = 72.dp
    val NavPillWidth = 56.dp
    val NavPillHeight = 30.dp
    val ButtonHeight = 48.dp
    val ButtonSmallHeight = 36.dp
    val InputHeight = 48.dp
    val ChipHeight = 32.dp
    val RowHeight = 52.dp
    val RowHeightTwoLines = 64.dp
    val TouchTarget = 48.dp
    val IconBar = 22.dp
    val IconList = 20.dp
    val IconInline = 16.dp
    val ToggleWidth = 44.dp
    val ToggleHeight = 26.dp
    val CheckboxSize = 20.dp
    val GrabHandleWidth = 36.dp
    val GrabHandleHeight = 4.dp
    val SelectedRowInset = 8.dp

    // Posters
    const val PosterAspect = 2f / 3f
    val PosterColumnGap = 10.dp
    val PosterRowGap = 16.dp
    val RatingBadgeHeight = 20.dp
    val ProgressHeight = 3.dp
    val LiveBadgeHeight = 20.dp

    // TV
    val TvSafeHorizontal = 48.dp
    val TvSafeVertical = 27.dp
    val TvRailCollapsed = 72.dp
    val TvRailExpanded = 240.dp
    val TvGuideRowHeight = 36.dp
    val TvGuideChannelColumn = 214.dp
    val TvFocusOutline = 2.dp
    const val TvFocusScale = 1.04f
    val TvSettingsPanelWidth = 380.dp
    val TvNowLine = 2.dp
}
