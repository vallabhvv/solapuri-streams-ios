package top.iptv18.streams.mobile.ui

import androidx.compose.runtime.Composable

/** Window size in dp and orientation (Android: the activity's Configuration, as the screens always read it). */
data class ScreenInfo(val widthDp: Int, val heightDp: Int, val landscape: Boolean)

@Composable
expect fun screenInfo(): ScreenInfo

/** System Back (Android: the Back button/gesture; iOS: the edge swipe). */
@Composable
expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)
/** Rounds a video window's corners (Android: Compose clip; iOS: none, a clipped native video view stays invisible). */
expect fun androidx.compose.ui.Modifier.videoClip(shape: androidx.compose.ui.graphics.Shape): androidx.compose.ui.Modifier
