package top.iptv18.streams.tv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import top.iptv18.streams.feature.catalog.GuideCell
import top.iptv18.streams.feature.catalog.GuideRow
import top.iptv18.streams.feature.catalog.guideScrollMinutes
import kotlin.math.roundToInt

/**
 * The TV guide's time axis for one window: pixels per minute and the horizontal scroll (shared by the time labels
 * and every row). Scrolling only redraws the rows; nothing is composed or laid out again.
 */
@Stable
internal class TvTimeline(val windowStart: Long, val windowEnd: Long, val pxPerMinute: Float) {
    val x = Animatable(0f)
    /** Width of the visible timeline (set by the grid once laid out). */
    var viewportPx = 0
    private val minutes = ((windowEnd - windowStart) / 60_000).toInt()

    fun xOf(t: Long): Float = ((t - windowStart) / 60_000).toInt().coerceIn(0, minutes) * pxPerMinute

    suspend fun scrollTo(px: Float, animate: Boolean) {
        val target = px.coerceIn(0f, (minutes * pxPerMinute - viewportPx).coerceAtLeast(0f))
        if (animate) x.animateTo(target, tween(200, easing = FastOutSlowInEasing)) else x.snapTo(target)
    }

    /** Scrolls just enough to show [start, end) (its start when it is wider than the view). */
    suspend fun show(start: Long, end: Long, animate: Boolean) {
        val w = viewportPx.toFloat()
        if (w <= 0f) return
        val l = xOf(start)
        val r = xOf(end)
        val v = x.targetValue
        val target = when {
            l < v -> l
            r > v + w -> minOf(l, r - w)
            else -> return
        }
        scrollTo(target, animate)
    }
}

/**
 * The TV guide grid: time labels, then one row per channel ([row] composes it). Built for slow TV sticks, like
 * dedicated IPTV players: each row is a single focusable element whose programmes are drawn in one pass (see
 * [ProgrammeStrip]), instead of one focusable element per programme block.
 */
@Composable
internal fun TvGuideGrid(
    rows: List<GuideRow>,
    timeline: TvTimeline,
    now: Long,
    channelColumnWidth: Dp,
    listState: LazyListState,
    /** Change this value to scroll back to the current time even if the window itself did not change. */
    scrollToNowKey: Int,
    animated: Boolean,
    /** The channels in view (and a few below), once the list settles: for guides fetched per channel. */
    onVisibleRows: (List<GuideRow>) -> Unit,
    timelineAlpha: () -> Float,
    corner: @Composable () -> Unit,
    timeLabel: @Composable (Long) -> Unit,
    modifier: Modifier = Modifier,
    row: @Composable (GuideRow) -> Unit,
) {
    // A new window starts at the current half hour (the window around now) or at its start; "Now" scrolls back.
    val last = remember { arrayOfNulls<TvTimeline>(1) }
    LaunchedEffect(timeline, scrollToNowKey) {
        val target = guideScrollMinutes(timeline.windowStart, now) * timeline.pxPerMinute
        timeline.scrollTo(target, animate = animated && last[0] === timeline)
        last[0] = timeline
    }
    val viewport = remember { intArrayOf(0) }
    timeline.viewportPx = viewport[0]
    val density = LocalDensity.current
    val halfHour = with(density) { (timeline.pxPerMinute * 30).toDp() }

    Column(modifier) {
        Row(Modifier.height(32.dp)) {
            Box(Modifier.width(channelColumnWidth).fillMaxHeight()) { corner() }
            Box(
                Modifier.weight(1f).fillMaxHeight()
                    .onSizeChanged { viewport[0] = it.width; timeline.viewportPx = it.width }
                    // Dimmed by modulating each drawing (no off-screen buffer per frame on slow TV GPUs).
                    .graphicsLayer { alpha = timelineAlpha(); clip = true; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha },
            ) {
                val labels = remember(timeline) { generateSequence(timeline.windowStart) { it + 30 * 60_000L }.takeWhile { it < timeline.windowEnd }.toList() }
                labels.forEach { t ->
                    Box(Modifier.offset { IntOffset((timeline.xOf(t) - timeline.x.value).roundToInt(), 0) }.width(halfHour).fillMaxHeight()) { timeLabel(t) }
                }
            }
        }
        val currentRows by rememberUpdatedState(rows)
        val currentOnVisible by rememberUpdatedState(onVisibleRows)
        LaunchedEffect(listState) {
            snapshotFlow {
                val visible = listState.layoutInfo.visibleItemsInfo
                (visible.firstOrNull()?.index ?: 0) to visible.size
            }.collectLatest { (first, count) ->
                delay(250) // once the list stops, not on every row while a key is held
                val list = currentRows
                if (list.isNotEmpty()) currentOnVisible(list.subList(first.coerceIn(0, list.size), (first + count + 8).coerceIn(0, list.size)))
            }
        }
        // Own drawing layers for the list and each row: a step re-records only the rows that changed, and moving the
        // list only moves the row layers.
        LazyColumn(Modifier.fillMaxSize().graphicsLayer(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
            items(rows, key = { it.channel.id }) { r -> Box(Modifier.graphicsLayer()) { row(r) } }
        }
    }
}

/** How a row's programme blocks look (Settings › Appearance › TV guide), resolved once per screen. */
internal class StripStyle(
    val text: TextStyle,
    val maxLines: Int,
    val muted: Color,
    val focusFill: Color,
    val focusText: Color,
    val nowLine: Color,
    val highlightChannel: Boolean,
    val highlightNow: Boolean,
    val progressOnly: Boolean,
    val dimPast: Boolean,
)

/**
 * A channel's programmes, drawn in one pass (only the blocks in view). [selectedStart] is the highlighted block
 * (the row has focus). Measured titles are kept, so scrolling only redraws.
 */
@Composable
internal fun ProgrammeStrip(
    cells: List<GuideCell>,
    timeline: TvTimeline,
    now: Long,
    selectedStart: Long?,
    rowPlaying: Boolean,
    reminded: Set<Long>,
    measurer: TextMeasurer,
    style: StripStyle,
    alpha: () -> Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val pad = with(density) { 8.dp.toPx() }
    val gapX = with(density) { 1.dp.toPx() }
    val gapY = with(density) { 1.5.dp.toPx() }
    val radius = CornerRadius(with(density) { 3.dp.toPx() })
    val lineWidth = with(density) { 2.dp.toPx() }
    val titles = remember(cells, reminded, style) { HashMap<Long, TextLayoutResult>() }
    Spacer(
        modifier
            // Dimmed (menu open) by modulating each drawing: no off-screen buffer per row on slow TV GPUs.
            .graphicsLayer { this.alpha = alpha(); clip = true; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
            .drawBehind {
                val sx = timeline.x.value
                val w = size.width
                val h = size.height
                for (cell in cells) {
                    val l = timeline.xOf(cell.startMs) - sx
                    val r = timeline.xOf(cell.endMs) - sx
                    if (r <= 0f || l >= w) continue
                    val focused = cell.startMs == selectedStart
                    val onAir = cell.startMs <= now && cell.endMs > now
                    val past = cell.endMs <= now
                    val background = when {
                        focused -> style.focusFill
                        rowPlaying && style.highlightChannel -> Color.White.copy(alpha = 0.13f)
                        onAir && style.highlightNow && !style.progressOnly -> Color.White.copy(alpha = 0.08f)
                        past && style.dimPast -> Color.White.copy(alpha = 0.025f)
                        else -> Color.White.copy(alpha = 0.045f)
                    }
                    val left = l + gapX
                    val width = (r - gapX - left).coerceAtLeast(1f)
                    // Only the part in view is filled (long programmes can be far wider than the screen).
                    val edge = 2 * radius.x
                    val fillLeft = left.coerceAtLeast(-edge)
                    val fillRight = (left + width).coerceAtMost(w + edge)
                    drawRoundRect(background, Offset(fillLeft, gapY), Size(fillRight - fillLeft, h - 2 * gapY), radius)
                    // "Highlight progress only": the elapsed part of the programme on air is filled.
                    if (onAir && style.highlightNow && style.progressOnly && !focused) {
                        val f = ((now - cell.startMs).toFloat() / (cell.endMs - cell.startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
                        val progressRight = (left + width * f).coerceAtMost(fillRight)
                        if (progressRight > fillLeft) drawRoundRect(Color.White.copy(alpha = 0.08f), Offset(fillLeft, gapY), Size(progressRight - fillLeft, h - 2 * gapY), radius)
                    }
                    val available = (width - 2 * pad).toInt()
                    if (available > 0) {
                        val title = titles.getOrPut(cell.startMs) {
                            val p = cell.programme
                            measurer.measure(
                                (if (cell.startMs in reminded) "⏰ " else "") + (p?.title ?: "No information"),
                                style.text,
                                overflow = TextOverflow.Ellipsis,
                                maxLines = style.maxLines,
                                constraints = Constraints(maxWidth = available),
                            )
                        }
                        val color = when {
                            focused -> style.focusText
                            cell.programme == null -> style.muted
                            past -> Color.White.copy(alpha = if (style.dimPast) 0.4f else 0.6f)
                            else -> Color.White.copy(alpha = 0.92f)
                        }
                        drawText(title, color = color, topLeft = Offset(left + pad, (h - title.size.height) / 2f))
                    }
                }
                if (style.nowLine.alpha > 0f && now >= timeline.windowStart && now < timeline.windowEnd) {
                    val x = timeline.xOf(now) - sx
                    if (x >= 0f && x < w) drawRect(style.nowLine, Offset(x, 0f), Size(lineWidth, h))
                }
            },
    )
}
