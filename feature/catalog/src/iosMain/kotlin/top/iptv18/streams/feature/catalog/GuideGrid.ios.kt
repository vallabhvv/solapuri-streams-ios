package top.iptv18.streams.feature.catalog

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalWindowInfo

@Composable
internal actual fun screenWidthPx(): Int = LocalWindowInfo.current.containerSize.width
