package top.iptv18.streams.feature.catalog

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

@Composable
internal actual fun screenWidthPx(): Int = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
