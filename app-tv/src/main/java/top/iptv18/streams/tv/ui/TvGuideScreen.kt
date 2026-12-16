package top.iptv18.streams.tv.ui

import android.text.format.DateFormat
import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.Icons
import top.iptv18.streams.core.designsystem.StreamsIcons
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.Programme
import top.iptv18.streams.core.player.Playback
import top.iptv18.streams.feature.catalog.GuideAction
import top.iptv18.streams.feature.catalog.GuideCell
import top.iptv18.streams.feature.catalog.guideCells
import top.iptv18.streams.feature.catalog.GuideViewModel
import top.iptv18.streams.feature.catalog.LocalAppGraph
import top.iptv18.streams.feature.catalog.PlaylistGroupsViewModel
import top.iptv18.streams.core.data.GuideKeyAction
import top.iptv18.streams.core.data.RemoteKey
import top.iptv18.streams.core.data.RemoteMap
import top.iptv18.streams.feature.catalog.LiveViewModel
import top.iptv18.streams.feature.catalog.MediaViewModel
import top.iptv18.streams.feature.catalog.PinDialog
import top.iptv18.streams.feature.catalog.graphViewModel
import java.util.Date

/**
 * TV guide (see analysis/tv-interface-spec.md): live preview and the focused programme's details on top, the guide
 * below. OK on a live programme plays it full screen, on a past one plays catch-up; a long press offers
 * Watch / Record / Catch-up / My list. Back, or Left at the start of the timeline, slides in the menu and the groups
 * list over the guide; moving onto a group shows its channels at once. Number keys open that channel.
 *
 * Kept cheap for slow TV boxes: a D-pad move only redraws the two cells involved and the details panel.
 */
@Composable
fun TvGuideScreen(
    section: TvSection,
    playlistName: String,
    onSelectSection: (TvSection) -> Unit,
    onBackAtMenu: () -> Unit,
    /** False while Settings is open over the guide: the guide keeps playing but takes no focus or Back. */
    active: Boolean = true,
) {
    val vm = graphViewModel(key = "tv-guide") { GuideViewModel(it) }
    val liveVm = graphViewModel(key = "tv-guide-preview") { LiveViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val groupsVm = graphViewModel(key = "tv-guide-groups") { PlaylistGroupsViewModel(it, ContentKind.LIVE) }
    val allGroups by groupsVm.playlists.collectAsStateWithLifecycle()
    val activePlaylistId by vm.activePlaylistId.collectAsStateWithLifecycle()
    val selected by vm.selectedCategory.collectAsStateWithLifecycle()
    val nowKey by vm.scrollToNowRequests.collectAsStateWithLifecycle()
    val previewState = liveVm.preview.collectAsStateWithLifecycle()
    val playingId by remember { derivedStateOf { previewState.value.channel?.id } }
    val extras = StreamsThemeExtras.current
    val context = LocalContext.current
    val timeFormat = remember { DateFormat.getTimeFormat(context) }
    val scope = rememberCoroutineScope()

    // Back steps: guide -> groups beside the menu icons (1) -> menu opened, focus on it (2) -> "press back again to close".
    var menuLevel by rememberSaveable { mutableStateOf(0) }
    val menuOpen = menuLevel > 0
    val railFocus = remember { FocusRequester() }
    val focusInfo = remember { mutableStateOf<Pair<Channel, Programme?>?>(null) }
    var menuFor by remember { mutableStateOf<Pair<Channel, Programme?>?>(null) }
    var askPin by remember { mutableStateOf(false) }
    var digits by remember { mutableStateOf("") }
    var digitJob by remember { mutableStateOf<Job?>(null) }
    // Moving through the groups changes the guide once the highlight settles (not on every step).
    val groupJob = remember { arrayOfNulls<Job>(1) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val groupFocus = remember { FocusRequester() }
    val graph = LocalAppGraph.current
    val options by graph.options.options.collectAsStateWithLifecycle()
    val look = remember(options) { GuideLook.from(options) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val timeline = remember(state.windowStart, state.windowEnd, density) { TvTimeline(state.windowStart, state.windowEnd, with(density) { 2.8.dp.toPx() }) }
    val timelineRef = remember { arrayOfNulls<TvTimeline>(1) }
    timelineRef[0] = timeline

    // Each guide row is one focusable element; the highlighted programme in it is [selection]. Up/Down keep the
    // time position: the programme in the next row that is on at the same time (the live one while browsing now),
    // not whichever block happens to be nearest. [anchor] is that time (-1 = now).
    val anchor = remember { longArrayOf(-1L) }
    val anchorTime = { if (anchor[0] < 0) System.currentTimeMillis() else anchor[0] }
    val guidePress = remember { top.iptv18.streams.core.data.RemotePress() }
    val selection = remember { mutableStateOf<GuideSelection?>(null) }
    val rowRequesters = remember { HashMap<String, FocusRequester>() }
    val rowInfo = remember { HashMap<String, Pair<Channel, List<GuideCell>>>() }
    // Each row's "open the channel options beside the highlighted programme" (held OK, or a remote key).
    val rowOptions = remember { HashMap<String, () -> Unit>() }
    val focusedRow = remember { arrayOfNulls<String>(1) }
    // The highlighted block's times.
    val focusedCell = remember { arrayOfNulls<Pair<Long, Long>>(1) }
    // What the details panel shows (follows [focusInfo], held back while a key repeats).
    val detailsInfo = remember { mutableStateOf<Pair<Channel, Programme?>?>(null) }
    val detailsJob = remember { arrayOfNulls<Job>(1) }
    val lastSelect = remember { longArrayOf(0L) }
    // Highlights [cell] of [channel]'s row (moving the timeline to it). A move along the row also moves the anchor.
    val select: (Channel, GuideCell, Boolean) -> Unit = { channel, cell, alongRow ->
        selection.value = GuideSelection(channel.id, cell.startMs, cell.endMs)
        val info = channel to cell.programme
        focusInfo.value = info
        // The details panel follows at once, or once a held key stops (no text layout on every step).
        val t = android.os.SystemClock.uptimeMillis()
        val burst = t - lastSelect[0] < DETAILS_SETTLE_MS
        lastSelect[0] = t
        detailsJob[0]?.cancel()
        if (burst) detailsJob[0] = scope.launch { delay(DETAILS_SETTLE_MS); detailsInfo.value = info } else detailsInfo.value = info
        focusedCell[0] = cell.startMs to cell.endMs
        if (alongRow) anchor[0] = if (cell.startMs <= now && cell.endMs > now) -1L else cell.startMs
        scope.launch { timelineRef[0]?.show(cell.startMs, cell.endMs, look.animated) }
    }
    val selectAtAnchor: (String) -> Unit = { channelId ->
        rowInfo[channelId]?.let { (channel, cells) ->
            val t = anchorTime()
            (cells.firstOrNull { t >= it.startMs && t < it.endMs } ?: if (t < (cells.firstOrNull()?.startMs ?: 0L)) cells.firstOrNull() else cells.lastOrNull())
                ?.let { select(channel, it, false) }
        }
    }
    // Focuses a channel's row (if on screen) at the anchor time. False when the row is not on screen.
    val focusRow: (String) -> Boolean = { channelId ->
        val requester = rowRequesters[channelId]
        when {
            requester == null -> false
            focusedRow[0] == channelId -> { selectAtAnchor(channelId); true }
            else -> { runCatching { requester.requestFocus() }; true }
        }
    }

    // Long press › Manage favourites: a star beside every channel, OK adds or removes it, Back finishes.
    var favMode by remember { mutableStateOf(false) }
    val favourites by liveVm.favoriteIds.collectAsStateWithLifecycle()
    // Long press › Reorder channels: the picked channel moves with Up/Down; OK (or Back) drops it and saves.
    var reorderRows by remember { mutableStateOf<List<top.iptv18.streams.feature.catalog.GuideRow>?>(null) }
    var movingId by remember { mutableStateOf<String?>(null) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val rows = reorderRows ?: state.rows
    // Up/Down held down (the list then jumps a row at a time instead of gliding).
    val holding = remember { booleanArrayOf(false) }
    // Keeps the focused row on screen with the smallest move: animated (Settings › Appearance › TV guide ›
    // Animated channels scrolling), or at once while a key is held. Rows all have the same height.
    val keepRowVisible: (String) -> Unit = { channelId ->
        val info = listState.layoutInfo
        val items = info.visibleItemsInfo
        val top = info.viewportStartOffset
        val bottom = info.viewportEndOffset - info.afterContentPadding
        val item = items.firstOrNull { it.key == channelId }
        val first = items.firstOrNull()
        val last = items.lastOrNull()
        val delta: Float = when {
            item != null && item.offset < top -> (item.offset - top).toFloat()
            item != null && item.offset + item.size > bottom -> (item.offset + item.size - bottom).toFloat()
            item != null || first == null || last == null -> 0f
            else -> {
                // Just beyond the edge (reached by the focus search): move by whole rows.
                val index = (reorderRows ?: vm.state.value.rows).indexOfFirst { it.channel.id == channelId }
                when {
                    index > last.index -> ((index - last.index) * last.size + last.offset + last.size - bottom).toFloat()
                    index in 0 until first.index -> ((index - first.index) * first.size + first.offset - top).toFloat()
                    else -> 0f
                }
            }
        }
        if (delta != 0f) {
            if (look.animated && !holding[0]) scope.launch { listState.animateScrollBy(delta) }
            else scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { listState.scrollBy(delta) }
        }
    }
    // Back from full screen is putting the highlight on the channel that was playing.
    val returning = remember { booleanArrayOf(false) }
    val returnJob = remember { arrayOfNulls<Job>(1) }
    // The programme on air in the first channel (where the guide starts).
    val focusEntry: () -> Unit = {
        anchor[0] = -1L
        (reorderRows ?: vm.state.value.rows).firstOrNull()?.channel?.id?.let { focusRow(it) }
    }
    LaunchedEffect(state.rows) {
        // The saved order has arrived: show the guide's own rows again.
        if (movingId == null && reorderRows?.map { it.channel.id } == state.rows.map { it.channel.id }) reorderRows = null
    }
    val dropChannel: () -> Unit = {
        reorderRows?.let { list -> vm.saveChannelOrder(list.map { it.channel.id }) }
        movingId = null
    }
    val moveChannel: (Int) -> Unit = move@{ step ->
        val list = (reorderRows ?: state.rows).toMutableList()
        val from = list.indexOfFirst { it.channel.id == movingId }
        val to = from + step
        if (from < 0 || to !in list.indices) return@move
        list.add(to, list.removeAt(from))
        reorderRows = list
        scope.launch {
            val visible = listState.layoutInfo.visibleItemsInfo
            val first = visible.firstOrNull()?.index ?: 0
            val last = visible.lastOrNull()?.index ?: 0
            if (to <= first || to >= last) listState.animateScrollToItem((to - 3).coerceAtLeast(0))
        }
    }
    // Long press › Set reminder: the programme waiting for a "minutes before" choice.
    var reminderFor by remember { mutableStateOf<Pair<Channel, Programme>?>(null) }
    val pinSet by graph.parental.pinSet.collectAsStateWithLifecycle(false)
    val unlocked by graph.parental.unlocked.collectAsStateWithLifecycle()
    var pendingMenu by remember { mutableStateOf<Pair<Channel, Programme?>?>(null) }
    var renameFor by remember { mutableStateOf<Channel?>(null) }
    // Where the long-pressed block is on screen: the options menu pops out beside it.
    val menuAnchor = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
    val pid = state.rows.firstOrNull()?.channel?.playlistId
    val reminderKeys by remember(pid) { if (pid == null) kotlinx.coroutines.flow.flowOf(emptySet()) else graph.reminders.keys(pid) }.collectAsStateWithLifecycle(emptySet())

    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = System.currentTimeMillis()
        }
    }

    // The player closes on Back's key-down; its key-up then reaches this screen. Ignore a Back that arrives just
    // as the guide comes back, so it does not open the menu by itself.
    val resumedAt = remember { longArrayOf(0L) }
    LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { resumedAt[0] = System.currentTimeMillis() }
    // Past programmes: entered by holding Left on the programme on air; then Left alone steps back (holding it goes
    // faster), back to 7 days; Back returns to now.
    var pastMode by remember { mutableStateOf(false) }
    // The state of the Left key (see the key handling below).
    val leftHeld = remember { booleanArrayOf(false) }
    val leftFromPast = remember { booleanArrayOf(false) }
    // Opening the groups or the menu, or another group, ends past browsing.
    LaunchedEffect(menuLevel, selected) { if (menuLevel > 0) pastMode = false }
    LaunchedEffect(selected) { pastMode = false }
    androidx.activity.compose.BackHandler(enabled = active) {
        if (System.currentTimeMillis() - resumedAt[0] <= 700) return@BackHandler
        if (movingId != null) { dropChannel(); return@BackHandler }
        if (favMode) { favMode = false; vm.reloadRows(); return@BackHandler }
        // Browsing past programmes (or Settings › Appearance › TV guide › Use Back to return to current programs):
        // Back returns to the programme on air of the same channel, scrolling there smoothly.
        val focusedOnNow = focusInfo.value?.second?.isOnAt(System.currentTimeMillis()) ?: true
        if (menuLevel == 0 && (pastMode || (look.backToNow && !focusedOnNow))) {
            pastMode = false
            val channelId = focusInfo.value?.first?.id
            val home = GuideViewModel.defaultWindowStart()
            val moved = vm.state.value.windowStart != home
            anchor[0] = -1L
            if (moved) vm.resetWindow()
            scope.launch {
                if (moved) {
                    withTimeoutOrNull(5_000) { vm.state.first { it.windowStart == home && !it.loading } }
                    delay(120)
                }
                if (channelId == null || !focusRow(channelId)) focusEntry()
            }
            return@BackHandler
        }
        if (menuLevel < 2) menuLevel++ else onBackAtMenu()
    }
    DisposableEffect(Unit) {
        liveVm.resumePreview()
        onDispose { liveVm.suspendPreview() }
    }
    LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { liveVm.suspendPreview() }
    LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_START) { liveVm.resumePreview() }
    LaunchedEffect(menuLevel, state.rows.isNotEmpty(), active) {
        if (!active) return@LaunchedEffect
        delay(80)
        runCatching {
            when (menuLevel) {
                1 -> if (!groupFocus.requestFocus()) { delay(120); groupFocus.requestFocus() }
                2 -> railFocus.requestFocus()
                else -> if (!returning[0]) focusEntry()
            }
        }
    }

    // A channel from outside the open group (a typed number) zaps in its own group.
    val liveRequest: (Channel) -> PlaybackRequest = { c ->
        val inOpenGroup = vm.state.value.rows.any { it.channel.id == c.id && it.channel.playlistId == c.playlistId }
        PlaybackRequest(c.playlistId, ContentKind.LIVE, c.id, contextId = if (inOpenGroup) vm.selectedCategory.value else c.categoryId)
    }
    // Full screen grows out of the preview window (zoom in); Back shrinks it into the preview again.
    val view = androidx.compose.ui.platform.LocalView.current
    val previewBounds = remember { arrayOfNulls<android.graphics.Rect>(1) }
    val returningFromPlayer = remember { booleanArrayOf(false) }
    val openFullScreen: (Channel) -> Unit = { channel ->
        // The channel already in the preview continues without reloading; otherwise the preview stops first.
        if (liveVm.preview.value.channel?.id != channel.id || !liveVm.handOffPreview()) liveVm.suspendPreview()
        returningFromPlayer[0] = true
        Playback.start(context, liveRequest(channel), from = if (look.preview) view else null, bounds = if (look.preview) previewBounds[0] else null)
    }
    // Back from full screen (also a channel opened from Search, or started at app start): the guide opens that
    // channel's group (its playlist if another) and highlights its programme on air.
    val returnTarget by top.iptv18.streams.core.player.PlayerHooks.returnTo.collectAsStateWithLifecycle()
    LaunchedEffect(returnTarget, active) {
        val target = returnTarget ?: return@LaunchedEffect
        if (!active) return@LaunchedEffect
        if (!target.fresh) {
            top.iptv18.streams.core.player.PlayerHooks.returnTo.value = null
            return@LaunchedEffect
        }
        top.iptv18.streams.core.player.PlayerHooks.returnTo.value = null
        // Clearing the target restarts this effect, so the work runs in the screen's scope (not cancelled with it).
        returnJob[0]?.cancel()
        returnJob[0] = scope.launch {
            // While this runs, the guide's own "focus the first channel" (rows arriving, menu closing) stays out of it.
            returning[0] = true
            try {
                pastMode = false
                menuLevel = 0
                val inGroup = { s: top.iptv18.streams.feature.catalog.GuideState ->
                    s.rows.any { it.channel.id == target.channelId && it.channel.playlistId == target.playlistId }
                }
                // The channel's group (for example a number typed in full screen that went to another group).
                val group = target.groupId ?: CategoryIds.ALL
                if (target.playlistId != vm.activePlaylistId.value || vm.selectedCategory.value != group) vm.selectIn(target.playlistId, group)
                if (!inGroup(vm.state.value)) withTimeoutOrNull(6_000) { vm.state.first(inGroup) }
                anchor[0] = -1L
                // Scroll the channel into view (2 rows from the top), then focus it; repeated until it has focus, as
                // the list may still be laying out the new group.
                repeat(15) {
                    if (focusedRow[0] == target.channelId) return@launch
                    val index = vm.state.value.rows.indexOfFirst { it.channel.id == target.channelId }
                    if (index < 0) return@launch
                    val info = listState.layoutInfo
                    val item = info.visibleItemsInfo.firstOrNull { it.index == index && it.key == target.channelId }
                    if (item == null || item.offset < info.viewportStartOffset || item.offset + item.size > info.viewportEndOffset - info.afterContentPadding) {
                        listState.scrollToItem((index - 2).coerceAtLeast(0))
                    }
                    androidx.compose.runtime.withFrameNanos { }
                    focusRow(target.channelId)
                    delay(60)
                }
            } finally {
                returning[0] = false
            }
        }
    }    // OK on a live programme: first it plays in the preview, OK again (on the same channel) goes full screen.
    // OK on a past programme plays catch-up full screen.
    val play: (Channel, Programme?) -> Unit = { channel, p ->
        val t = System.currentTimeMillis()
        val inPreview = liveVm.preview.value.let { it.channel?.id == channel.id && it.error == null && !it.elsewhere }
        when {
            // A past programme plays from the channel's archive (catch-up), or says why it cannot.
            p != null && p.stopMs <= t ->
                (vm.actionFor(channel, p) as? GuideAction.Play)?.let { Playback.start(context, it.request) } ?: android.widget.Toast.makeText(
                    context,
                    if (channel.catchupDays > 0) "This programme is older than the channel's catch-up (${channel.catchupDays} days)" else "Catch-up is not available on ${channel.name}",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            inPreview || !look.preview -> openFullScreen(channel)
            else -> liveVm.preview(channel)
        }
    }
    val onDigit: (Int) -> Unit = { d ->
        if (digits.length < 5) digits += d
        digitJob?.cancel()
        digitJob = scope.launch {
            delay(1_400)
            val n = digits.toIntOrNull()
            digits = ""
            val channels = state.rows.map { it.channel }
            // The channel with that number in the playlist in use (numbers are 1–N per playlist): the open group
            // first, otherwise any group of the playlist (Back then shows that channel in its own group).
            val playlistId = vm.activePlaylistId.value
            val target = n?.let { num ->
                channels.firstOrNull { it.number == num && (playlistId == null || it.playlistId == playlistId) }
                    ?: playlistId?.let { p -> runCatching { graph.catalog.channelByNumber(p, num, graph.parental.includeLocked.first()) }.getOrNull() }
            }
            if (target != null) openFullScreen(target)
            else if (n != null) android.widget.Toast.makeText(context, "No channel $n in this playlist", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val groupName = if (selected == CategoryIds.ALL_FAVORITES) "All favourites" else categories.firstOrNull { it.id == selected }?.name

    // Holding Left / Right at the ends of the timeline: two hours earlier / later (back over the whole archive, at least 7 days, for
    // catch-up, forward up to 7 days), staying on the same channel.
    val shifting = remember { booleanArrayOf(false) }
    val shiftTimeline: (Channel, Int) -> Unit = shift@{ channel, hours ->
        if (shifting[0]) return@shift
        val s = vm.state.value
        val t = System.currentTimeMillis()
        // Back as far as the longest archive on screen (at least 7 days).
        val backDays = maxOf(7, s.rows.maxOfOrNull { it.channel.catchupDays } ?: 0)
        if (hours < 0 && s.windowStart <= t - backDays * 86_400_000L) return@shift
        if (hours > 0 && s.windowEnd >= t + 7 * 86_400_000L) return@shift
        anchor[0] = if (hours < 0) s.windowStart - 30 * 60_000L else s.windowEnd + 30 * 60_000L
        val target = s.windowStart + hours * 3_600_000L
        vm.shiftWindow(hours)
        shifting[0] = true
        scope.launch {
            try {
                withTimeoutOrNull(5_000) { vm.state.first { it.windowStart == target && !it.loading } }
                delay(80)
                focusRow(channel.id)
            } finally {
                shifting[0] = false
            }
        }
    }

    // Holding Left on now / earlier programmes: one programme back per step (not faster than the eye can follow).
    val lastStep = remember { longArrayOf(0L) }
    val previousCell: (String, Long, Boolean) -> Unit = { channelId, start, held ->
        val t = System.currentTimeMillis()
        if (!held || t - lastStep[0] >= 90) {
            lastStep[0] = t
            rowInfo[channelId]?.let { (channel, cells) -> cells.filter { it.endMs <= start }.maxByOrNull { it.endMs }?.let { select(channel, it, true) } }
        }
    }

    // Page scroll: a screenful of channels up or down, keeping the time position.
    val pageBy: (Int) -> Unit = page@{ step ->
        val current = focusInfo.value?.first ?: return@page
        val from = rows.indexOfFirst { it.channel.id == current.id }.coerceAtLeast(0)
        val size = (listState.layoutInfo.visibleItemsInfo.size - 1).coerceAtLeast(1)
        val target = (from + step * size).coerceIn(0, (rows.size - 1).coerceAtLeast(0))
        val id = rows.getOrNull(target)?.channel?.id ?: return@page
        scope.launch {
            listState.scrollToItem((target - size / 2).coerceAtLeast(0))
            delay(60)
            focusRow(id)
        }
    }
    val runGuideAction: (GuideKeyAction) -> Boolean = { action ->
        val focused = focusInfo.value
        when (action) {
            GuideKeyAction.NONE -> false
            GuideKeyAction.OPTIONS -> {
                val open = focusedRow[0]?.let { rowOptions[it] }
                when {
                    open != null -> open()
                    focused != null -> { menuAnchor[0] = null; menuFor = focused }
                }
                open != null || focused != null
            }
            GuideKeyAction.MENU -> { menuLevel = 2; true }
            GuideKeyAction.GROUPS -> { menuLevel = 1; true }
            GuideKeyAction.PAGE_UP -> { pageBy(-1); true }
            GuideKeyAction.PAGE_DOWN -> { pageBy(1); true }
            GuideKeyAction.RETURN_TO_PLAYER -> { (liveVm.preview.value.channel ?: focused?.first)?.let(openFullScreen); true }
            GuideKeyAction.FAVOURITE -> {
                focused?.first?.let { c ->
                    val adding = c.id !in favourites
                    liveVm.toggleFavorite(c.id)
                    android.widget.Toast.makeText(context, if (adding) "Added to My list" else "Removed from My list", android.widget.Toast.LENGTH_SHORT).show()
                }
                true
            }
            GuideKeyAction.REMINDER -> {
                focused?.let { (c, p) ->
                    val t = System.currentTimeMillis()
                    val target = p?.takeIf { it.startMs > t } ?: rows.firstOrNull { it.channel.id == c.id }?.programmes?.filter { it.startMs > t }?.minByOrNull { it.startMs }
                    if (target != null) reminderFor = c to target
                    else android.widget.Toast.makeText(context, "No upcoming programme in the guide", android.widget.Toast.LENGTH_SHORT).show()
                }
                true
            }
            GuideKeyAction.NOW -> { vm.resetWindow(); scope.launch { delay(120); focusEntry() }; true }
            GuideKeyAction.SEARCH -> { onSelectSection(TvSection.SEARCH); true }
            GuideKeyAction.RECORDINGS -> { onSelectSection(TvSection.DOWNLOADS); true }
            GuideKeyAction.SETTINGS -> { onSelectSection(TvSection.SETTINGS); true }
        }
    }

    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { e ->
            val code = e.nativeKeyEvent.keyCode
            val down = e.nativeKeyEvent.action == KeyEvent.ACTION_DOWN
            if (menuLevel == 0 && (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN)) {
                val step = if (code == KeyEvent.KEYCODE_DPAD_UP) -1 else 1
                if (down) {
                    val k = e.nativeKeyEvent
                    holding[0] = k.repeatCount > 0
                    // Held key: repeats that queued up while the guide was busy are dropped, so it stops as soon as
                    // the key is released (no running on by itself).
                    if (k.repeatCount > 0 && android.os.SystemClock.uptimeMillis() - k.eventTime > STALE_REPEAT_MS) return@onPreviewKeyEvent true
                } else {
                    holding[0] = false
                }
                if (movingId != null) {
                    if (down) moveChannel(step)
                    return@onPreviewKeyEvent true
                }
                if (!down) return@onPreviewKeyEvent false
                val current = focusInfo.value?.first ?: return@onPreviewKeyEvent false
                val next = rows.getOrNull(rows.indexOfFirst { it.channel.id == current.id } + step) ?: return@onPreviewKeyEvent false
                if (focusRow(next.channel.id)) return@onPreviewKeyEvent true
                // The next row is not on screen yet: the list moves there; the row picks the anchor time on focus.
                return@onPreviewKeyEvent false
            }
            // Left on the programme on air (or an earlier one):
            //  - short press: the groups open (then the menu, with another Left in the groups);
            //  - hold: past programmes, one step back at a time; from then on every Left steps back (holding is
            //    faster) until Back returns to now.
            // On a later programme Left simply moves back towards now.
            if (menuLevel == 0 && movingId == null && active && code == KeyEvent.KEYCODE_DPAD_LEFT) {
                val times = focusedCell[0] ?: return@onPreviewKeyEvent false
                val channel = focusInfo.value?.first ?: return@onPreviewKeyEvent false
                if (times.first > System.currentTimeMillis()) return@onPreviewKeyEvent false
                val atStartCell = times.first <= vm.state.value.windowStart
                val stepBack: (Boolean) -> Unit = { held -> if (atStartCell) shiftTimeline(channel, -2) else previousCell(channel.id, times.first, held) }
                when (e.nativeKeyEvent.action) {
                    KeyEvent.ACTION_DOWN -> if (e.nativeKeyEvent.repeatCount == 0) {
                        leftHeld[0] = false
                        leftFromPast[0] = pastMode
                        if (pastMode) stepBack(false)
                    } else {
                        leftHeld[0] = true
                        pastMode = true
                        stepBack(true)
                    }
                    KeyEvent.ACTION_UP -> {
                        if (!leftHeld[0] && !leftFromPast[0]) menuLevel = 1
                        leftHeld[0] = false
                    }
                }
                return@onPreviewKeyEvent true
            }
            if (menuLevel == 0 && code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (movingId != null) return@onPreviewKeyEvent true
                return@onPreviewKeyEvent false
            }
            // Settings › Remote control › TV guide: colour, media and other keys.
            val remote = RemoteKey.of(code)
            if (remote != null && !remote.navigation && menuLevel == 0 && movingId == null && active) {
                val o = graph.options.options.value
                val long = RemoteMap.guide(o, remote, true)
                return@onPreviewKeyEvent guidePress.handle(e.nativeKeyEvent, long != GuideKeyAction.NONE) { isLong ->
                    runGuideAction(if (isLong) long else RemoteMap.guide(o, remote, false))
                }
            }
            val digit = when (code) {
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> code - KeyEvent.KEYCODE_0
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> code - KeyEvent.KEYCODE_NUMPAD_0
                else -> return@onPreviewKeyEvent false
            }
            if (e.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) onDigit(digit)
            true
        },
    ) {
        // Groups or menu open: the guide stays visible beside them, dimmed a little more as the menu opens, so the
        // channels and programmes of the group are always in view.
        val programmesAlpha = animateFloatAsState(when { menuLevel >= 2 -> 0.45f; menuLevel == 1 -> 0.55f; else -> 1f }, tween(220), label = "programmesAlpha")
        val channelsAlpha = animateFloatAsState(if (menuLevel >= 2) 0.75f else 1f, tween(220), label = "channelsAlpha")
        // While the menu is open the guide slides right (drawn shifted, not re-laid out), so the preview stays visible.
        val shift by animateDpAsState(if (menuLevel == 2) MENU_WIDTH else if (menuLevel == 1) GROUPS_WIDTH else 0.dp, tween(200), label = "guideShift")
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { translationX = shift.toPx() }) {
            val topHeight = maxHeight * 0.36f
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().height(topHeight).padding(start = 20.dp, end = 24.dp, top = 14.dp, bottom = 10.dp)) {
                    if (look.preview) {
                        GuidePreview(
                            liveVm,
                            Modifier.fillMaxHeight().aspectRatio(16f / 9f).onGloballyPositioned { c ->
                                val b = c.boundsInWindow()
                                previewBounds[0] = android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                            },
                        )
                        Spacer(Modifier.width(20.dp))
                    }
                    // Own drawing layer: the details change on every step without redrawing the guide.
                    GuideDetails(detailsInfo, liveVm, listOfNotNull(playlistName, groupName).joinToString("  ·  "), timeFormat, Modifier.weight(1f).fillMaxHeight().graphicsLayer())
                }
                when {
                    state.locked -> TvLocked(onUnlock = { askPin = true })
                    !state.loading && state.rows.isEmpty() -> TvEmpty(if (selected == CategoryIds.FAVORITES || selected == CategoryIds.ALL_FAVORITES) "No favourites yet" else "No channels in this group", if (selected == CategoryIds.FAVORITES || selected == CategoryIds.ALL_FAVORITES) "Long-press OK on a channel and choose Add to favourites, or press the Red key." else null)
                    else -> {
                        // The list does not follow the focus by itself: [keepRowVisible] moves it (see there).
                        androidx.compose.runtime.CompositionLocalProvider(
                            androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides NoAutoScroll,
                        ) {
                        val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 0)
                        val titleStyle = if (look.twoLineTitles) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
                        val focusFill = TvFocusFill
                        val focusText = TvFocusText
                        val stripStyle = remember(look, titleStyle, extras, focusFill, focusText) {
                            StripStyle(
                                text = titleStyle,
                                maxLines = if (look.twoLineTitles) 2 else 1,
                                muted = extras.textMuted,
                                focusFill = focusFill,
                                focusText = focusText,
                                nowLine = if (look.nowLine) extras.focusRing else Color.Transparent,
                                highlightChannel = look.highlightChannel,
                                highlightNow = look.highlightNow,
                                progressOnly = look.progressOnly,
                                dimPast = look.dimPast,
                            )
                        }
                        TvGuideGrid(
                            rows = rows,
                            timeline = timeline,
                            now = now,
                            channelColumnWidth = GUIDE_CHANNEL_COLUMN,
                            listState = listState,
                            scrollToNowKey = nowKey,
                            animated = look.animated,
                            onVisibleRows = vm::showRows,
                            timelineAlpha = { programmesAlpha.value },
                            modifier = Modifier.padding(start = 10.dp),
                            corner = {
                                Box(Modifier.fillMaxSize().padding(start = 8.dp), contentAlignment = Alignment.CenterStart) {
                                    Text(
                                        DateFormat.format("EEE, d MMM", now).toString() + ", " + timeFormat.format(Date(now)),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = extras.focusRing,
                                    )
                                }
                            },
                            timeLabel = { t -> Text(timeFormat.format(Date(t)), style = MaterialTheme.typography.labelMedium, color = extras.textMuted) },
                        ) { row ->
                            // One focusable element per channel; its programmes are drawn by ProgrammeStrip and the
                            // highlighted one is [selection] (Left/Right move it, Up/Down move to the next row).
                            val channel = row.channel
                            val cells = remember(row.programmes, timeline) { guideCells(row.programmes, timeline.windowStart, timeline.windowEnd) }
                            rowInfo[channel.id] = channel to cells
                            val requester = remember { FocusRequester() }
                            DisposableEffect(channel.id, requester) {
                                rowRequesters[channel.id] = requester
                                onDispose {
                                    if (rowRequesters[channel.id] === requester) {
                                        rowRequesters.remove(channel.id)
                                        rowInfo.remove(channel.id)
                                        rowOptions.remove(channel.id)
                                    }
                                }
                            }
                            var rowFocused by remember { mutableStateOf(false) }
                            val selectedStart by remember(channel.id) { derivedStateOf { selection.value?.takeIf { it.channelId == channel.id }?.start } }
                            val reminded = remember(cells, reminderKeys) {
                                cells.mapNotNull { c -> c.programme?.takeIf { top.iptv18.streams.core.data.ReminderRepository.key(channel.id, it.startMs) in reminderKeys }?.let { c.startMs } }.toSet()
                            }
                            val strip = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
                            val longFired = remember { booleanArrayOf(false) }
                            val heldAtEnd = remember { booleanArrayOf(false) }
                            // The options menu pops out beside the highlighted block.
                            val showOptions: () -> Unit = {
                                if (movingId == null && !favMode) {
                                    val sel = selection.value?.takeIf { it.channelId == channel.id }
                                    val cell = sel?.let { s -> cells.firstOrNull { it.startMs == s.start } }
                                    menuAnchor[0] = strip[0]?.takeIf { it.isAttached }?.boundsInWindow()?.let { b ->
                                        cell?.let { c ->
                                            val x = timeline.x.value
                                            androidx.compose.ui.geometry.Rect(
                                                (b.left + timeline.xOf(c.startMs) - x).coerceIn(b.left, b.right), b.top,
                                                (b.left + timeline.xOf(c.endMs) - x).coerceIn(b.left, b.right), b.bottom,
                                            )
                                        } ?: b
                                    }
                                    // A past gap offers its time from the archive ("Watch catch-up").
                                    val target = channel to (cell?.programme ?: cell?.playable(channel, System.currentTimeMillis()))
                                    // Parental controls › Require PIN for › Channel options.
                                    if (options.bool(top.iptv18.streams.core.data.Opt.PIN_CHANNEL_OPTIONS) && pinSet && !unlocked) pendingMenu = target else menuFor = target
                                }
                            }
                            rowOptions[channel.id] = showOptions
                            Row(
                                Modifier.height(32.dp).fillMaxWidth()
                                    .focusRequester(requester)
                                    .onFocusChanged { f ->
                                        rowFocused = f.isFocused
                                        if (f.isFocused) {
                                            focusedRow[0] = channel.id
                                            selectAtAnchor(channel.id)
                                            keepRowVisible(channel.id)
                                        } else if (focusedRow[0] == channel.id) {
                                            focusedRow[0] = null
                                        }
                                    }
                                    .onKeyEvent { e ->
                                        val k = e.nativeKeyEvent
                                        val sel = selection.value?.takeIf { it.channelId == channel.id }
                                        val index = if (sel == null) -1 else cells.indexOfFirst { it.startMs == sel.start }
                                        val cell = cells.getOrNull(index)
                                        when (k.keyCode) {
                                            // OK = click, held OK = long press (the release of a long press goes to the menu that opened).
                                            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                                // Remotes without key repeats get one from HeldOkRepeat (TvMainActivity).
                                                if (k.action == KeyEvent.ACTION_DOWN && k.repeatCount == 0) longFired[0] = false
                                                if (k.action == KeyEvent.ACTION_DOWN && k.repeatCount > 0 && !longFired[0]) {
                                                    longFired[0] = true
                                                    showOptions()
                                                } else if (k.action == KeyEvent.ACTION_UP) {
                                                    if (!longFired[0]) when {
                                                        movingId != null -> dropChannel()
                                                        favMode -> liveVm.toggleFavorite(channel.id)
                                                        // A past gap plays that time from the archive.
                                                        else -> play(channel, cell?.playable(channel, System.currentTimeMillis()))
                                                    }
                                                    longFired[0] = false
                                                }
                                                true
                                            }
                                            // Right: the next programme; holding it at the end of the timeline goes forward in time.
                                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                if (k.action == KeyEvent.ACTION_DOWN) {
                                                    val next = cells.getOrNull(index + 1)
                                                    if (next != null) {
                                                        select(channel, next, true)
                                                    } else if (k.repeatCount > 0 && !heldAtEnd[0] && movingId == null) {
                                                        heldAtEnd[0] = true
                                                        shiftTimeline(channel, 2)
                                                    }
                                                } else if (k.action == KeyEvent.ACTION_UP) {
                                                    heldAtEnd[0] = false
                                                }
                                                true
                                            }
                                            // Left on a later programme (the guide handles Left on now and earlier ones): one back.
                                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                                val previous = cells.getOrNull(index - 1)
                                                if (previous != null && k.action == KeyEvent.ACTION_DOWN) select(channel, previous, true)
                                                previous != null
                                            }
                                            else -> false
                                        }
                                    }
                                    .focusable(),
                            ) {
                                Box(Modifier.width(GUIDE_CHANNEL_COLUMN).fillMaxHeight().graphicsLayer { alpha = channelsAlpha.value; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }) {
                                    GuideChannelCell(
                                        channel, playing = playingId == channel.id, look,
                                        star = if (favMode) channel.id in favourites else null,
                                        moving = channel.id == movingId,
                                        focused = rowFocused,
                                    )
                                }
                                ProgrammeStrip(
                                    cells = cells,
                                    timeline = timeline,
                                    now = now,
                                    selectedStart = if (rowFocused) selectedStart else null,
                                    rowPlaying = playingId == channel.id,
                                    reminded = reminded,
                                    measurer = measurer,
                                    style = stripStyle,
                                    alpha = { programmesAlpha.value },
                                    modifier = Modifier.weight(1f).fillMaxHeight().onPlaced { strip[0] = it },
                                )
                            }
                        }
                        }
                    }
                }
            }
        }

        // Menu + groups, sliding over the guide (the guide itself is not re-laid out).
        AnimatedVisibility(
            visible = menuOpen,
            enter = slideInHorizontally(tween(200)) { -it } + fadeIn(tween(160)),
            exit = slideOutHorizontally(tween(180)) { -it } + fadeOut(tween(140)),
        ) {
            val railWidth = remember { RailWidth() }
            Row(Modifier.fillMaxHeight().background(extras.surfaces.container)) {
                // The menu's icons stay visible beside the groups; it widens with labels when it has focus.
                TvRail(
                    selected = section,
                    focus = railFocus,
                    onRight = { menuLevel = 1 },
                    onHasFocus = { if (it) menuLevel = 2 },
                    width = railWidth,
                    onSelect = { s -> menuLevel = 0; onSelectSection(s) },
                )
                // Every playlist: "All favourites", then each playlist's groups (OK on its name expands it).
                TvPlaylistGroupList(
                    modifier = Modifier.besideRail(railWidth).background(extras.surfaces.container),
                    playlists = allGroups,
                    activePlaylistId = activePlaylistId,
                    selected = selected,
                    focus = groupFocus,
                    onLeft = { menuLevel = 2 },
                    onFocusGroup = { pid, id ->
                        groupJob[0]?.cancel()
                        groupJob[0] = scope.launch {
                            delay(220)
                            vm.selectIn(pid, id)
                        }
                    },
                    onOpen = { pid, id -> vm.selectIn(pid, id); menuLevel = 0 },
                )
            }
        }

        val hint = when {
            movingId != null -> "Reorder channels:  ▲ ▼ move the channel  ·  OK or Back to drop it"
            favMode -> "Manage favourites:  OK adds or removes a channel  ·  Back to finish"
            else -> null
        }
        if (hint != null) {
            Text(
                hint,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.8f)).padding(horizontal = 18.dp, vertical = 8.dp),
            )
        }
        if (digits.isNotEmpty()) {
            Text(
                digits,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(28.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.8f)).padding(horizontal = 18.dp, vertical = 8.dp),
            )
        }
    }

    menuFor?.let { (channel, programme) ->
        // Set reminder: the programme itself if it has not started, otherwise the next one on that channel.
        val nowMs = System.currentTimeMillis()
        val reminderTarget = programme?.takeIf { it.startMs > nowMs }
            ?: rows.firstOrNull { it.channel.id == channel.id }?.programmes?.filter { it.startMs > nowMs }?.minByOrNull { it.startMs }
        val reminded = reminderTarget?.let { top.iptv18.streams.core.data.ReminderRepository.key(channel.id, it.startMs) in reminderKeys } == true
        GuideActionsDialog(
            channel, programme, menuAnchor[0], vm, liveVm,
            onWatch = { menuFor = null; play(channel, programme) },
            onDismiss = { menuFor = null },
            onManageFavourites = { menuFor = null; favMode = true },
            onReorder = { menuFor = null; reorderRows = state.rows; movingId = channel.id },
            reminded = reminded,
            reminderTarget = reminderTarget,
            onRename = if (options.bool(top.iptv18.streams.core.data.Opt.CHANNEL_NAMES_EDITOR)) ({ renameFor = channel }) else null,
            onReminder = { p ->
                if (reminded) {
                    scope.launch { graph.reminders.remove(channel.playlistId, channel.id, p.startMs) }
                    android.widget.Toast.makeText(context, "Reminder removed", android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    reminderFor = channel to p
                }
            },
        )
    }
    reminderFor?.let { (channel, p) ->
        ReminderDialog(p, timeFormat, defaultMinutes = options.int(top.iptv18.streams.core.data.Opt.REMIND_BEFORE), anchor = menuAnchor[0], onDismiss = { reminderFor = null }) { minutes ->
            reminderFor = null
            scope.launch { graph.reminders.set(channel.playlistId, channel.id, channel.name, p.title, p.startMs, minutes) }
            val at = timeFormat.format(Date(p.startMs - minutes * 60_000L))
            android.widget.Toast.makeText(context, "Reminder set for $at", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    if (askPin) PinDialog(title = "Parental control", onDismiss = { askPin = false }, onSubmit = { vm.unlock(it) })
    // Channel names editor: the user's own name for a channel (empty = the playlist's name again).
    renameFor?.let { channel ->
        var name by remember(channel.id) { mutableStateOf(channel.name) }
        AlertDialog(
            onDismissRequest = { renameFor = null },
            title = { androidx.compose.material3.Text("Rename channel") },
            text = {
                TvEditable(Modifier.fillMaxWidth()) { m ->
                    androidx.compose.material3.OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, placeholder = { androidx.compose.material3.Text("Leave empty for the original name") }, modifier = m.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    renameFor = null
                    scope.launch { graph.catalog.renameChannel(channel.playlistId, channel.id, name) }
                }) { androidx.compose.material3.Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renameFor = null }) { androidx.compose.material3.Text("Cancel") } },
        )
    }
    pendingMenu?.let { target ->
        PinDialog(title = "Channel options", message = "Enter the parental PIN", onDismiss = { pendingMenu = null }, onSubmit = { vm.unlock(it) }, onSuccess = { menuFor = target })
    }
}

/** Menu icons (56) + groups (224), and the opened menu (188) + groups: the guide moves right by this much. */
private val GROUPS_WIDTH = TV_RAIL_COLLAPSED + 224.dp
private val MENU_WIDTH = TV_RAIL_EXPANDED + 224.dp

/** Long-press menu (compact, beside the programme): Watch, Record, Catch-up, Reminder, My list, Favourites, Reorder. */
@Composable
private fun GuideActionsDialog(
    channel: Channel,
    p: Programme?,
    anchor: androidx.compose.ui.geometry.Rect?,
    vm: GuideViewModel,
    liveVm: LiveViewModel,
    onWatch: () -> Unit,
    onDismiss: () -> Unit,
    onManageFavourites: () -> Unit,
    onReorder: () -> Unit,
    reminded: Boolean,
    reminderTarget: Programme?,
    onReminder: (Programme) -> Unit,
    onRename: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val media = graphViewModel(key = "media") { MediaViewModel(it) }
    val favourites by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val saveWithPermission = rememberTvSavePermissions()
    val timeFormat = remember { DateFormat.getTimeFormat(context) }
    val now = System.currentTimeMillis()
    val catchUp = p?.takeIf { it.stopMs <= now }?.let { vm.actionFor(channel, it) as? GuideAction.Play }
    val items = buildList {
        if (p == null || p.stopMs > now) add(TvMenuItem(if (p != null && p.startMs > now) "Watch channel" else "Watch", Icons.Filled.PlayArrow, onClick = onWatch))
        if (catchUp != null) add(TvMenuItem("Watch catch-up", StreamsIcons.CatchUp) { Playback.start(context, catchUp.request) })
        if (p == null || p.isOnAt(now)) {
            val stopAt = p?.stopMs ?: (now + 60 * 60_000L)
            add(TvMenuItem("Record until ${timeFormat.format(Date(stopAt))}", dot = top.iptv18.streams.core.designsystem.StreamsPalette.live) {
                saveWithPermission { media.recordLive(channel.playlistId, channel.id, stopAt, p?.title) }
            })
        }
        if (p != null && p.startMs > now) {
            add(TvMenuItem("Schedule recording", dot = top.iptv18.streams.core.designsystem.StreamsPalette.live) {
                saveWithPermission {
                    val graph = (context.applicationContext as top.iptv18.streams.core.data.AppGraphOwner).graph
                    top.iptv18.streams.core.data.ScheduledRecording.schedule(context, channel.playlistId, channel.id, p.title, p.startMs, p.stopMs, graph.options.options.value)
                    android.widget.Toast.makeText(context, "Recording scheduled for ${timeFormat.format(Date(p.startMs))}", android.widget.Toast.LENGTH_SHORT).show()
                }
            })
        }
        if (reminderTarget != null) {
            val next = if (reminderTarget.startMs != p?.startMs) " · ${timeFormat.format(Date(reminderTarget.startMs))} ${reminderTarget.title}" else ""
            add(TvMenuItem((if (reminded) "Remove reminder" else "Set reminder") + next, Icons.Filled.Notifications) { onReminder(reminderTarget) })
        }
        add(TvMenuItem(if (channel.id in favourites) "Remove from My list" else "Add to My list", if (channel.id in favourites) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder) {
            liveVm.toggleFavorite(channel.id)
        })
        add(TvMenuItem("Manage favourites", Icons.Filled.Star, onClick = onManageFavourites))
        add(TvMenuItem("Reorder channels", Icons.AutoMirrored.Filled.List, onClick = onReorder))
        onRename?.let { add(TvMenuItem("Rename channel", Icons.Filled.Edit, onClick = it)) }
    }
    TvOptionsMenu(
        title = p?.title ?: channel.name,
        subtitle = channel.name + (p?.let { " · ${timeFormat.format(Date(it.startMs))}–${timeFormat.format(Date(it.stopMs))}" } ?: ""),
        items = items,
        anchor = anchor,
        onDismiss = onDismiss,
    )
}

/** Set reminder: how many minutes before the programme starts (a compact list). */
@Composable
private fun ReminderDialog(p: Programme, timeFormat: java.text.DateFormat, defaultMinutes: Int, anchor: androidx.compose.ui.geometry.Rect?, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val now = System.currentTimeMillis()
    val choices = listOf(0, 1, 2, 5, 10, 15, 30, 60).filter { it == 0 || p.startMs - it * 60_000L > now }
    // The default choice first, so OK at once sets it.
    val ordered = choices.sortedBy { if (it == defaultMinutes) -1 else it }
    TvOptionsMenu(
        title = "Remind me",
        subtitle = "${p.title} · ${timeFormat.format(Date(p.startMs))}",
        items = ordered.map { m -> TvMenuItem(if (m == 0) "When it starts" else "$m min before", Icons.Filled.Notifications) { onPick(m) } },
        anchor = anchor,
        onDismiss = onDismiss,
    )
}

/** Steps closer together than this count as a held key (the details panel waits for the last one). */
private const val DETAILS_SETTLE_MS = 150L

/** The highlighted programme block: its channel and times. */
private data class GuideSelection(val channelId: String, val start: Long, val end: Long)
private val CellShape = RoundedCornerShape(3.dp)

@Composable
private fun GuidePreview(liveVm: LiveViewModel, modifier: Modifier) {
    val state by liveVm.preview.collectAsStateWithLifecycle()
    val player by liveVm.previewPlayer.collectAsStateWithLifecycle()
    // Back from full screen: the same player returns to this view, but its picture went to the full-screen
    // surface. Attach it to the preview again (otherwise only the sound continues until the screen redraws).
    val viewRef = remember { arrayOfNulls<PlayerView>(1) }
    val scope = rememberCoroutineScope()
    LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        scope.launch {
            delay(120)
            viewRef[0]?.let { v ->
                val p = liveVm.previewPlayer.value ?: v.player
                top.iptv18.streams.core.player.PictureGuard.setPlayer(v, null)
                top.iptv18.streams.core.player.PictureGuard.setPlayer(v, p)
            }
        }
    }
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(Color.Black)) {
        val p = player
        if (p != null && !state.elsewhere) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setKeepContentOnPlayerReset(true)
                        isFocusable = false
                        descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    }.also { viewRef[0] = it }
                },
                update = { if (it.player !== p) top.iptv18.streams.core.player.PictureGuard.setPlayer(it, p) },
                onRelease = { top.iptv18.streams.core.player.PictureGuard.setPlayer(it, null); if (viewRef[0] === it) viewRef[0] = null },
                modifier = Modifier.fillMaxSize(),
            )
        }
        when {
            state.error != null -> Text(state.error!!, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 3, modifier = Modifier.align(Alignment.Center).padding(12.dp))
            state.loading -> Box(Modifier.align(Alignment.Center)) { top.iptv18.streams.core.designsystem.ShowWhenSlow { androidx.compose.material3.CircularProgressIndicator(Modifier.width(22.dp).height(22.dp), strokeWidth = 2.dp, color = StreamsThemeExtras.current.focusRing) } }
        }
    }
}

/** Focused programme, or what the preview channel is showing: title, time and progress, description. */
@Composable
private fun GuideDetails(
    focusInfo: MutableState<Pair<Channel, Programme?>?>,
    liveVm: LiveViewModel,
    where: String,
    timeFormat: java.text.DateFormat,
    modifier: Modifier,
) {
    val extras = StreamsThemeExtras.current
    val preview by liveVm.preview.collectAsStateWithLifecycle()
    val now = System.currentTimeMillis()
    val info = focusInfo.value ?: preview.channel?.let { c -> c to preview.programmes.firstOrNull { it.isOnAt(now) } }
    val (channel, p) = info ?: (null to null)
    Column(modifier) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                p?.title ?: if (channel != null) "No information" else "",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Text(where, style = MaterialTheme.typography.labelMedium, color = extras.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(240.dp).padding(top = 4.dp))
        }
        if (p != null) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${timeFormat.format(Date(p.startMs))} – ${timeFormat.format(Date(p.stopMs))}", style = MaterialTheme.typography.labelMedium, color = extras.textSecondary)
                if (p.isOnAt(now)) {
                    Spacer(Modifier.width(10.dp))
                    val f = ((now - p.startMs).toFloat() / p.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f)
                    Box(Modifier.width(48.dp).height(2.dp).background(Color.White.copy(alpha = 0.18f))) {
                        Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(Color.White))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text("${((p.stopMs - now) / 60_000).coerceAtLeast(0)} min", style = MaterialTheme.typography.labelMedium, color = extras.textSecondary)
                }
            }
            p.description?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = extras.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        channel?.let {
            Spacer(Modifier.weight(1f))
            Text(listOfNotNull(it.number?.toString(), it.name).joinToString("  "), style = MaterialTheme.typography.labelMedium, color = extras.textMuted, maxLines = 1)
        }
    }
}

@Composable
private fun GuideChannelCell(channel: Channel, playing: Boolean, look: GuideLook, star: Boolean?, moving: Boolean, focused: Boolean) {
    val extras = StreamsThemeExtras.current
    val accent = if (playing && look.highlightChannel) extras.focusRing else null
    Row(
        Modifier.fillMaxSize().then(if (moving) Modifier.background(TvFocusFill.copy(alpha = 0.35f), RoundedCornerShape(4.dp)) else Modifier).padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Manage favourites: a star on the left of every channel (filled = in favourites).
        if (star != null) Text(if (star) "★" else "☆", style = MaterialTheme.typography.titleSmall, color = if (star) extras.focusRing else extras.textMuted, modifier = Modifier.padding(start = 4.dp, end = 2.dp))
        if (moving) Text("⇅", style = MaterialTheme.typography.titleSmall, color = Color.White, modifier = Modifier.padding(start = 4.dp, end = 2.dp))
        if (look.numbers) {
            Text(
                channel.number?.toString() ?: "",
                style = MaterialTheme.typography.labelMedium,
                color = accent ?: extras.textMuted,
                maxLines = 1,
                // Room for 5-digit numbers (big playlists).
                modifier = Modifier.width(44.dp).padding(start = 4.dp),
            )
        } else {
            Spacer(Modifier.width(6.dp))
        }
        TvLogo(channel.logo, channel.name, 24.dp)
        Spacer(Modifier.width(8.dp))
        if (look.names) {
            Text(
                channel.name,
                style = if (look.twoLineNames) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal,
                color = accent ?: Color.White,
                // The highlighted channel shows its full name: it scrolls when it does not fit.
                maxLines = if (look.twoLineNames && !focused) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).tvTitleMarquee(focused),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (look.catchupIcon && channel.catchupDays > 0) Text("⟲", style = MaterialTheme.typography.labelSmall, color = extras.textMuted, modifier = Modifier.padding(end = 4.dp))
        if (playing) Text("▶", style = MaterialTheme.typography.labelSmall, color = accent ?: Color.White)
    }
}

/** Width of the guide's channel column (number, logo and name); wide enough for most names in full. */
private val GUIDE_CHANNEL_COLUMN = 250.dp

/** The guide list does not scroll to a focused row by itself (the guide moves it, animated or at once). */
private val NoAutoScroll = object : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/** A held key's repeats older than this are dropped (the guide stops as soon as the key is released). */
private const val STALE_REPEAT_MS = 90L

/** Settings › Appearance › TV guide, read once per change. */
internal data class GuideLook(
    val preview: Boolean, val numbers: Boolean, val names: Boolean, val twoLineNames: Boolean, val catchupIcon: Boolean,
    val highlightChannel: Boolean, val twoLineTitles: Boolean, val highlightNow: Boolean, val progressOnly: Boolean,
    val dimPast: Boolean, val nowLine: Boolean, val animated: Boolean, val backToNow: Boolean,
) {
    companion object {
        fun from(o: top.iptv18.streams.core.data.AppOptions) = with(top.iptv18.streams.core.data.Opt) {
            GuideLook(
                o.bool(GUIDE_PREVIEW), o.bool(GUIDE_NUMBERS), o.bool(GUIDE_NAMES), o.bool(GUIDE_TWO_LINE_NAMES), o.bool(GUIDE_CATCHUP_ICON),
                o.bool(GUIDE_HIGHLIGHT_CHANNEL), o.bool(GUIDE_TWO_LINE_TITLES), o.bool(GUIDE_HIGHLIGHT_NOW), o.bool(GUIDE_PROGRESS_ONLY),
                o.bool(GUIDE_DIM_PAST), o.bool(GUIDE_NOW_LINE), o.bool(GUIDE_ANIMATED), o.bool(GUIDE_BACK_TO_NOW),
            )
        }
    }
}

