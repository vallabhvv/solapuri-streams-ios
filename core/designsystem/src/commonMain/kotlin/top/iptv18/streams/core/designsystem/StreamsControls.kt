package top.iptv18.streams.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Short, calm motion used by every control (state changes, selection, focus). */
fun <T> controlTween() = tween<T>(durationMillis = 180, easing = StreamsMotion.Standard)

/**
 * Toggle, 44 × 26. On: primary track, onPrimary thumb. Off: raised2 track, text2 thumb. The thumb slides and the
 * colours cross-fade. Display only: the row around it handles the click.
 */
@Composable
fun StreamsSwitch(checked: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val x = StreamsThemeExtras.current
    val track by animateColorAsState(if (checked) x.primary else x.surfaces.containerHigh, controlTween(), label = "track")
    val thumb by animateColorAsState(if (checked) x.onPrimary else x.textSecondary, controlTween(), label = "thumb")
    val offset by animateDpAsState(if (checked) 21.dp else 3.dp, controlTween(), label = "thumbX")
    Box(
        modifier
            .size(StreamsDimens.ToggleWidth, StreamsDimens.ToggleHeight)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clip(CircleShape)
            .background(track),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = offset).size(20.dp).clip(CircleShape).background(thumb))
    }
}

/** Checkbox, 20 dp, radius 5. On: primary fill with a check. Off: 1.5 dp text3 border. Display only. */
@Composable
fun StreamsCheckbox(checked: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val x = StreamsThemeExtras.current
    val fill by animateColorAsState(if (checked) x.primary else Color.Transparent, controlTween(), label = "fill")
    val border by animateColorAsState(if (checked) x.primary else x.textMuted, controlTween(), label = "border")
    val mark by animateFloatAsState(if (checked) 1f else 0f, controlTween(), label = "mark")
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier
            .size(StreamsDimens.CheckboxSize)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clip(shape)
            .background(fill)
            .border(1.5.dp, border, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            StreamsLineIcons.Check,
            contentDescription = null,
            tint = x.onPrimary,
            modifier = Modifier.size(14.dp).graphicsLayer { alpha = mark; scaleX = 0.6f + 0.4f * mark; scaleY = 0.6f + 0.4f * mark },
        )
    }
}

/** Radio, 20 dp: selected shows a primary ring and dot. Display only. */
@Composable
fun StreamsRadio(selected: Boolean, modifier: Modifier = Modifier) {
    val x = StreamsThemeExtras.current
    val ring by animateColorAsState(if (selected) x.primary else x.textMuted, controlTween(), label = "ring")
    val dot by animateFloatAsState(if (selected) 1f else 0f, controlTween(), label = "dot")
    Box(modifier.size(20.dp).border(1.75.dp, ring, CircleShape), contentAlignment = Alignment.Center) {
        Box(Modifier.size(10.dp).graphicsLayer { scaleX = dot; scaleY = dot; alpha = dot }.clip(CircleShape).background(x.primary))
    }
}

/** Live badge: red, white dot and the given label (the code's own text), 20 high, radius 5. */
@Composable
fun LiveBadge(label: String, modifier: Modifier = Modifier) {
    val x = StreamsThemeExtras.current
    Row(
        modifier
            .height(StreamsDimens.LiveBadgeHeight)
            .clip(RoundedCornerShape(StreamsDimens.RadiusLiveBadge))
            .background(x.live)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White))
        Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium))
    }
}

/** Rating badge on posters: 20 high, dark 78 % background, amber star, value. */
@Composable
fun RatingBadge(value: String, modifier: Modifier = Modifier) {
    val x = StreamsThemeExtras.current
    Row(
        modifier
            .height(StreamsDimens.RatingBadgeHeight)
            .clip(RoundedCornerShape(StreamsDimens.RadiusBadge))
            .background(Color.Black.copy(alpha = 0.78f))
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Canvas(Modifier.size(10.dp)) {
            val w = size.width
            val p = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * 0.5f, 0f); lineTo(w * 0.62f, w * 0.36f); lineTo(w, w * 0.38f); lineTo(w * 0.69f, w * 0.6f)
                lineTo(w * 0.8f, w); lineTo(w * 0.5f, w * 0.78f); lineTo(w * 0.2f, w); lineTo(w * 0.31f, w * 0.6f)
                lineTo(0f, w * 0.38f); lineTo(w * 0.38f, w * 0.36f); close()
            }
            drawPath(p, x.warning)
        }
        Text(value, color = Color.White, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold))
    }
}

/** Section label above a group of rows: accent text, Small size. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
        color = StreamsThemeExtras.current.accentText,
        modifier = modifier,
    )
}

/** Progress line, 3 dp: raised2 track, primary fill. */
@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = StreamsDimens.ProgressHeight) {
    val x = StreamsThemeExtras.current
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(300), label = "progress")
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(x.surfaces.containerHigh, cornerRadius = r)
        drawRoundRect(x.primary, size = androidx.compose.ui.geometry.Size(size.width * f, size.height), cornerRadius = r)
    }
}

/** Grab handle at the top of bottom sheets: 36 × 4. */
@Composable
fun GrabHandle(modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(top = 10.dp, bottom = 6.dp)
            .size(StreamsDimens.GrabHandleWidth, StreamsDimens.GrabHandleHeight)
            .clip(CircleShape)
            .background(StreamsThemeExtras.current.textMuted.copy(alpha = 0.6f)),
    )
}

/**
 * Shows [content] (a loading spinner) only after [delayMs]: a stream that opens quickly shows no loading sign at all,
 * like a set-top box; a slow connection still gets one.
 */
@Composable
fun ShowWhenSlow(delayMs: Long = 2_500, content: @Composable () -> Unit) {
    var show by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(delayMs)
        show = true
    }
    val alpha by animateFloatAsState(if (show) 1f else 0f, tween(300), label = "slow")
    if (alpha > 0f) Box(Modifier.graphicsLayer { this.alpha = alpha }) { content() }
}