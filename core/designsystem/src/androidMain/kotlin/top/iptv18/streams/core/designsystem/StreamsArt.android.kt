package top.iptv18.streams.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource

@Composable
internal actual fun artPainter(id: Int): Painter = painterResource(id)
