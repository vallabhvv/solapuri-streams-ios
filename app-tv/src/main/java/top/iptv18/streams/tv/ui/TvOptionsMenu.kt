package top.iptv18.streams.tv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import top.iptv18.streams.core.designsystem.StreamsThemeExtras

/** One row of a [TvOptionsMenu]. [dot] draws a coloured dot instead of an icon (for example red for Record). */
data class TvMenuItem(
    val label: String,
    val icon: ImageVector? = null,
    val dot: Color? = null,
    val enabled: Boolean = true,
    val danger: Boolean = false,
    /** Keep the menu open after choosing (for example to show a second menu). */
    val keepOpen: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * A small options list that pops out beside the item that was long-pressed (like a phone's long-press menu):
 * title and a few compact rows. Up/Down move, OK chooses, Back closes. [anchor] is the item's bounds in the window;
 * without one the menu is centred.
 */
@Composable
fun TvOptionsMenu(
    title: String?,
    subtitle: String?,
    items: List<TvMenuItem>,
    anchor: Rect?,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val extras = StreamsThemeExtras.current
    val provider = remember(anchor) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val margin = with(density) { 16.dp.roundToPx() }
                val gap = with(density) { 4.dp.roundToPx() }
                val a = anchor ?: return IntOffset((windowSize.width - popupContentSize.width) / 2, (windowSize.height - popupContentSize.height) / 2)
                var x = a.left.toInt() + with(density) { 10.dp.roundToPx() }
                var y = a.bottom.toInt() + gap
                if (y + popupContentSize.height > windowSize.height - margin) y = a.top.toInt() - popupContentSize.height - gap
                y = y.coerceIn(margin, (windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin))
                x = x.coerceIn(margin, (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin))
                return IntOffset(x, y)
            }
        }
    }
    val first = remember { FocusRequester() }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(30)
        runCatching { first.requestFocus() }
        appear.animateTo(1f, tween(150, easing = FastOutSlowInEasing))
    }
    val shape = RoundedCornerShape(10.dp)
    // The menu usually opens while OK is still held (long press). That press must not choose anything: its
    // repeats and release are ignored, unless OK stays held for 3 more seconds, which chooses the first option.
    // A new press of OK acts at once.
    val openedAt = remember { System.currentTimeMillis() }
    val fresh = remember { booleanArrayOf(false) }
    val fired = remember { booleanArrayOf(false) }
    var hold by remember { mutableStateOf(0f) }
    val firstItem = items.firstOrNull { it.enabled }
    Popup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Column(
            Modifier
                .onPreviewKeyEvent { e ->
                    val k = e.nativeKeyEvent
                    val ok = k.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || k.keyCode == android.view.KeyEvent.KEYCODE_ENTER || k.keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
                    if (!ok || fresh[0]) return@onPreviewKeyEvent false
                    when {
                        k.action == android.view.KeyEvent.ACTION_DOWN && k.repeatCount == 0 -> { fresh[0] = true; false }
                        k.action == android.view.KeyEvent.ACTION_DOWN -> {
                            val held = System.currentTimeMillis() - openedAt
                            hold = (held / HOLD_TO_CHOOSE_MS.toFloat()).coerceIn(0f, 1f)
                            if (held >= HOLD_TO_CHOOSE_MS && !fired[0] && firstItem != null) {
                                fired[0] = true
                                if (!firstItem.keepOpen) onDismiss()
                                firstItem.onClick()
                            }
                            true
                        }
                        else -> { hold = 0f; true } // the release of the long press
                    }
                }
                .width(264.dp)
                .heightIn(max = 380.dp)
                .graphicsLayer {
                    alpha = appear.value
                    val s = 0.9f + 0.1f * appear.value
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0.1f, 0f)
                }
                .shadow(16.dp, shape)
                .background(extras.surfaces.container, shape)
                .border(1.dp, extras.divider, shape)
                .padding(vertical = 6.dp),
        ) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp))
                subtitle?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = extras.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 14.dp)) }
                // Divider; while OK is still held it fills up towards choosing the first option.
                Box(Modifier.padding(top = 6.dp, bottom = 4.dp).fillMaxWidth().height(if (hold > 0f) 2.dp else 1.dp).background(Color.White.copy(alpha = 0.08f))) {
                    if (hold > 0f) Box(Modifier.fillMaxWidth(hold).fillMaxSize().background(TvFocusFill))
                }
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val firstEnabled = items.indexOfFirst { it.enabled }
                items.forEachIndexed { index, item ->
                    MenuRow(item, if (index == firstEnabled) Modifier.focusRequester(first) else Modifier) {
                        if (!item.keepOpen) onDismiss()
                        item.onClick()
                    }
                }
            }
        }
    }
}

/** Keeping OK held this long after a long-press menu opened chooses its first option. */
private const val HOLD_TO_CHOOSE_MS = 3_000L

@Composable
private fun MenuRow(item: TvMenuItem, modifier: Modifier, onClick: () -> Unit) {
    val extras = StreamsThemeExtras.current
    TvRowSurface(
        onClick = onClick,
        enabled = item.enabled,
        modifier = modifier.fillMaxWidth().height(40.dp).padding(horizontal = 6.dp),
        colors = tvRowColors(content = if (item.danger) extras.live else extras.text),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                when {
                    item.dot != null -> Box(Modifier.size(9.dp).clip(CircleShape).background(item.dot))
                    item.icon != null -> Icon(item.icon, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(item.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
