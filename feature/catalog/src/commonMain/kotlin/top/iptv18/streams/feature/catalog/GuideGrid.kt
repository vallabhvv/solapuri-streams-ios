package top.iptv18.streams.feature.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.Programme

/** One cell in a guide row: a programme, or a gap with no guide information. */
data class GuideCell(val programme: Programme?, val startMs: Long, val endMs: Long) {
    /**
     * What OK / tap plays here: the programme, or for a gap that has ended on a channel with catch-up, that time
     * from the archive (named after the channel), so the archive plays by time even where the guide has no names.
     */
    fun playable(channel: Channel, now: Long): Programme? =
        programme ?: if (endMs <= now && channel.catchupDays > 0) Programme(channel.epgChannelId ?: channel.id, startMs, endMs, channel.name, null, null) else null
}

/**
 * Initial horizontal scroll, in minutes from [windowStart]. When "now" lies in the first 90 minutes of the window
 * (the default window around the current time), the half hour containing "now" is aligned to the left edge so its
 * time label is not clipped; for any other window (moved earlier or later) the view starts at the window start.
 */
fun guideScrollMinutes(windowStart: Long, now: Long): Int {
    val sinceStart = (now - windowStart) / 60_000
    return if (sinceStart in 0 until 90) ((sinceStart / 30) * 30).toInt() else 0
}

/**
 * Splits a channel's programmes into consecutive cells covering [windowStart, windowEnd), filling gaps.
 * Gaps are cut at whole hours from [windowStart], so a channel without guide data shows a "no information"
 * block in every hour instead of one 12-hour cell whose label is scrolled out of view.
 */
fun guideCells(programmes: List<Programme>, windowStart: Long, windowEnd: Long): List<GuideCell> {
    val cells = mutableListOf<GuideCell>()
    fun gap(from: Long, to: Long) {
        var s = from
        while (s < to) {
            val nextHour = windowStart + ((s - windowStart) / HOUR_MS + 1) * HOUR_MS
            val e = minOf(nextHour, to)
            cells += GuideCell(null, s, e)
            s = e
        }
    }
    var cursor = windowStart
    programmes.sortedBy { it.startMs }.forEach { p ->
        val start = maxOf(p.startMs, windowStart, cursor)
        val end = minOf(p.stopMs, windowEnd)
        if (end <= start) return@forEach
        if (start > cursor) gap(cursor, start)
        cells += GuideCell(p, start, end)
        cursor = end
    }
    if (cursor < windowEnd) gap(cursor, windowEnd)
    return cells
}

private const val HOUR_MS = 3_600_000L

/**
 * Guide grid layout shared by phone and TV: a fixed channel column and a timeline that scrolls horizontally
 * for all rows together (one shared ScrollState). Cell visuals are supplied by the caller so each app can use
 * its own components (Material 3 on phones, tv-material focus styling on TV).
 */
@Composable
fun GuideGrid(
    rows: List<GuideRow>,
    windowStart: Long,
    windowEnd: Long,
    now: Long,
    dpPerMinute: Dp,
    rowHeight: Dp,
    channelColumnWidth: Dp,
    nowLineColor: Color,
    channelCell: @Composable (Channel) -> Unit,
    programmeCell: @Composable (channel: Channel, cell: GuideCell, width: Dp) -> Unit,
    timeLabel: @Composable (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** Change this value to scroll back to the current time even if the window itself did not change. */
    scrollToNowKey: Int = 0,
    /** Drawn above the channel column, left of the time labels (the TV guide shows the date there). */
    corner: @Composable () -> Unit = {},
    /** The channel list's scroll state (the TV guide scrolls it while reordering channels). */
    listState: androidx.compose.foundation.lazy.LazyListState? = null,
    /** The channels in view (and a few below), whenever that changes: for guides fetched per channel. */
    onVisibleRows: ((List<GuideRow>) -> Unit)? = null,
) {
    val minutes = ((windowEnd - windowStart) / 60_000).toInt()
    val totalWidth = dpPerMinute * minutes
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    // Only the cells in view (plus a margin) are built, laid out and drawn: a 12-hour row holds dozens of cells and
    // low-power TV sticks cannot draw all of them on every frame. The range moves in half-hour steps, so scrolling
    // within a step changes nothing here.
    val screenPx = screenWidthPx()
    val visible by remember(scroll, windowStart, dpPerMinute, density) {
        androidx.compose.runtime.derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy()) {
            val pxPerMinute = with(density) { dpPerMinute.toPx() }.coerceAtLeast(0.01f)
            val left = (scroll.value / pxPerMinute).toInt()
            val span = ((scroll.viewportSize.takeIf { it > 0 } ?: screenPx) / pxPerMinute).toInt()
            val from = (left / VISIBLE_STEP_MIN) * VISIBLE_STEP_MIN - VISIBLE_MARGIN_MIN
            val to = from + VISIBLE_STEP_MIN + span + 2 * VISIBLE_MARGIN_MIN
            (windowStart + from * 60_000L) to (windowStart + to * 60_000L)
        }
    }
    val minuteOf = { t: Long -> ((t - windowStart) / 60_000).toInt() }
    val inView = { start: Long, end: Long -> end > visible.first && start < visible.second }
    // On a new window (or a "Now" request): show the current half hour at the left edge if the window is the
    // one around now, otherwise the start of the window (after "Earlier" / "Later").
    // The first time it jumps; later (back to now) it scrolls smoothly.
    val scrolledOnce = remember { booleanArrayOf(false) }
    LaunchedEffect(windowStart, scrollToNowKey) {
        val offsetMinutes = guideScrollMinutes(windowStart, now)
        val target = with(density) { (dpPerMinute * offsetMinutes).roundToPx() }
        if (scrolledOnce[0]) scroll.animateScrollTo(target) else scroll.scrollTo(target)
        scrolledOnce[0] = true
    }
    val nowOffset = dpPerMinute * ((now - windowStart) / 60_000).toInt()
    val nowVisible = now in windowStart until windowEnd

    Column(modifier) {
        Row(Modifier.height(32.dp)) {
            Box(Modifier.width(channelColumnWidth).fillMaxHeight()) { corner() }
            val labels = remember(windowStart, windowEnd) { generateSequence(windowStart) { it + 30 * 60_000L }.takeWhile { it < windowEnd }.toList() }
            val shownLabels = labels.filter { inView(it, it + 30 * 60_000L) }
            Box(Modifier.horizontalScroll(scroll)) {
                PlacedAt(shownLabels.map { dpPerMinute * minuteOf(it) }, totalWidth) {
                    shownLabels.forEach { t -> androidx.compose.runtime.key(t) { Box(Modifier.width(dpPerMinute * 30).fillMaxHeight()) { timeLabel(t) } } }
                }
            }
        }
        val viewport = remember(scroll, windowStart, dpPerMinute) { GuideViewport(scroll, windowStart, dpPerMinute) }
        androidx.compose.runtime.CompositionLocalProvider(LocalGuideViewport provides viewport) {
        val rowsState = listState ?: androidx.compose.foundation.lazy.rememberLazyListState()
        if (onVisibleRows != null) {
            val currentRows by androidx.compose.runtime.rememberUpdatedState(rows)
            LaunchedEffect(rowsState, onVisibleRows) {
                androidx.compose.runtime.snapshotFlow {
                    val visible = rowsState.layoutInfo.visibleItemsInfo
                    (visible.firstOrNull()?.index ?: 0) to visible.size
                }.collectLatest { (first, count) ->
                    kotlinx.coroutines.delay(250) // only once the list stops (not on every row while a key is held)
                    val list = currentRows
                    if (list.isNotEmpty()) onVisibleRows(list.subList(first.coerceIn(0, list.size), (first + count + 8).coerceIn(0, list.size)))
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), state = rowsState, contentPadding = PaddingValues(bottom = 24.dp)) {
            items(rows, key = { it.channel.id }) { row ->
                Row(Modifier.height(rowHeight)) {
                    Box(Modifier.width(channelColumnWidth).fillMaxHeight()) { channelCell(row.channel) }
                    // Worked out once per row and window, not on every redraw (D-pad moves redraw often on TV).
                    val cells = remember(row.programmes, windowStart, windowEnd) { guideCells(row.programmes, windowStart, windowEnd) }
                    val shown = cells.filter { c -> inView(c.startMs, c.endMs) }
                    Box(Modifier.horizontalScroll(scroll)) {
                        PlacedAt(shown.map { dpPerMinute * minuteOf(it.startMs) }, totalWidth) {
                            shown.forEach { cell ->
                                androidx.compose.runtime.key(cell.startMs) {
                                    // Whole minutes from the window start, so neighbouring cells meet exactly.
                                    val width = (dpPerMinute * (minuteOf(cell.endMs) - minuteOf(cell.startMs))).coerceAtLeast(1.dp)
                                    programmeCell(row.channel, cell, width)
                                }
                            }
                        }
                        if (nowVisible) {
                            Box(Modifier.offset(x = nowOffset).width(2.dp).fillMaxHeight().background(nowLineColor))
                        }
                    }
                }
            }
        }
        }
    }
}

/** Half-hour steps for the range of cells that is built, with an hour extra on each side. */
private const val VISIBLE_STEP_MIN = 30
private const val VISIBLE_MARGIN_MIN = 60

/**
 * Places each child at its own x offset (cells may be missing in between), [width] wide in all. Each programme
 * cell or time label must be a single layout (one root element), matched to [offsets] in order.
 */
@Composable
private fun PlacedAt(offsets: List<Dp>, width: Dp, content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content, Modifier.width(width).fillMaxHeight()) { measurables, constraints ->
        val h = constraints.maxHeight
        val childConstraints = androidx.compose.ui.unit.Constraints(minHeight = h, maxHeight = h)
        val placeables = measurables.map { it.measure(childConstraints) }
        layout(width.roundToPx(), h) {
            placeables.forEachIndexed { i, p -> p.placeRelative(offsets.getOrNull(i)?.roundToPx() ?: 0, 0) }
        }
    }
}

/** The guide's shared horizontal scroll and time scale, for programme cells that keep their title in view. */
class GuideViewport(val scroll: androidx.compose.foundation.ScrollState, val windowStart: Long, val dpPerMinute: Dp)

val LocalGuideViewport = androidx.compose.runtime.staticCompositionLocalOf<GuideViewport?> { null }

/** Screen width in px (the grid's width before its first layout). */
@Composable
internal expect fun screenWidthPx(): Int
