package top.iptv18.streams.mobile.ui

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.launch
import top.iptv18.streams.core.designsystem.LiveBadge
import top.iptv18.streams.core.designsystem.StreamsDimens
import top.iptv18.streams.core.designsystem.StreamsLineIcons
import top.iptv18.streams.core.designsystem.StreamsMotion
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.EpgState
import top.iptv18.streams.core.model.Programme
import top.iptv18.streams.core.player.Playback
import top.iptv18.streams.feature.catalog.GuideAction
import top.iptv18.streams.feature.catalog.GuideCell
import top.iptv18.streams.feature.catalog.GuideGrid
import top.iptv18.streams.feature.catalog.GuideViewModel
import top.iptv18.streams.feature.catalog.LivePreviewState
import top.iptv18.streams.feature.catalog.LiveViewModel
import top.iptv18.streams.feature.catalog.PinDialog
import top.iptv18.streams.feature.catalog.PlaylistGroupsViewModel
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.graphViewModel
import java.util.Date

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuideScreen(onBack: () -> Unit, onOpen: (HomeDestination) -> Unit = {}) {
    val vm = graphViewModel(key = "guide") { GuideViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val selected by vm.selectedCategory.collectAsStateWithLifecycle()
    val epg by vm.epgState.collectAsStateWithLifecycle()
    val nowKey by vm.scrollToNowRequests.collectAsStateWithLifecycle()
    val extras = StreamsThemeExtras.current
    val context = LocalContext.current
    var details by remember { mutableStateOf<Pair<Channel, Programme>?>(null) }
    val graph = top.iptv18.streams.feature.catalog.LocalAppGraph.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val save = rememberSavePermissions()
    var askPin by remember { mutableStateOf(false) }
    val timeFormat = remember { DateFormat.getTimeFormat(context) }

    // Landscape phones work like the TV guide: menu icons, a live preview with the programme's details on top and
    // the guide below; the groups slide in over the guide.
    val guideConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val compact = guideConfig.screenHeightDp < 500 || guideConfig.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val previewVm = if (compact) graphViewModel(key = "phone-guide-preview") { LiveViewModel(it) } else null
    val allPlaylists by graph.playlists.playlists.collectAsStateWithLifecycle(emptyList())
    val activeId by vm.activePlaylistId.collectAsStateWithLifecycle()

    if (previewVm != null) {
        LandscapeGuide(vm, previewVm, timeFormat, onOpen, onProgramme = { c, p -> details = c to p }, onUnlock = { askPin = true })
    } else Scaffold(
        containerColor = extras.surfaces.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("TV Guide", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = { GuideTimeActions(vm, epg) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = extras.surfaces.background),
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            // Every playlist: All favourites, then the playlists (the one in use is highlighted); its groups below.
            if (allPlaylists.size > 1) {
                androidx.compose.foundation.lazy.LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        androidx.compose.material3.FilterChip(selected = selected == CategoryIds.ALL_FAVORITES, onClick = { activeId?.let { vm.selectIn(it, CategoryIds.ALL_FAVORITES) } }, label = { Text("★ All favourites") })
                    }
                    items(allPlaylists.size) { i ->
                        val p = allPlaylists[i]
                        androidx.compose.material3.FilterChip(selected = p.id == activeId && selected != CategoryIds.ALL_FAVORITES, onClick = { vm.selectIn(p.id, CategoryIds.ALL) }, label = { Text(p.name) })
                    }
                }
            }
            CategoryChips(categories, selected, vm::selectCategory)
            GuideUpdateStatus(epg)
            when {
                state.locked -> Box(Modifier.padding(24.dp)) { LockedContent(onUnlock = { askPin = true }) }
                !state.loading && state.rows.isEmpty() -> EmptyMessage("No channels in this category")
                else -> GuideGrid(
                    rows = state.rows,
                    windowStart = state.windowStart,
                    windowEnd = state.windowEnd,
                    now = System.currentTimeMillis(),
                    dpPerMinute = 3.dp,
                    rowHeight = 64.dp,
                    channelColumnWidth = 96.dp,
                    nowLineColor = extras.focusRing,
                    scrollToNowKey = nowKey,
                    onVisibleRows = vm::showRows,
                    channelCell = { channel ->
                        val open = { (vm.actionFor(channel, null) as? GuideAction.Play)?.let { Playback.start(context, it.request) } }
                        Column(
                            Modifier
                                .fillMaxSize()
                                .clickable { open() }
                                .padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            LogoBadge(channel.logo, channel.name, 32.dp)
                            Text(channel.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    programmeCell = { channel, cell, width -> ProgrammeCell(channel, cell, width, timeFormat) { p -> details = channel to p } },
                    timeLabel = { t ->
                        Text(timeFormat.format(Date(t)), style = MaterialTheme.typography.labelMedium, color = extras.textSecondary, modifier = Modifier.padding(start = 4.dp))
                    },
                )
            }
        }
    }

    details?.let { (channel, programme) ->
        val action = vm.actionFor(channel, programme)
        AlertDialog(
            onDismissRequest = { details = null },
            title = { Text(programme.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "${channel.name} · ${timeFormat.format(Date(programme.startMs))}–${timeFormat.format(Date(programme.stopMs))}",
                        style = MaterialTheme.typography.labelLarge,
                        color = extras.textSecondary,
                    )
                    programme.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    if (action is GuideAction.NotAvailable) Text("Catch-up is not available for this programme.", color = extras.textMuted)
                    if (action is GuideAction.Upcoming) Text("Starts later.", color = extras.textMuted)
                    val favourites by remember(channel.playlistId) { graph.catalog.favoriteIds(channel.playlistId, ContentKind.LIVE) }.collectAsStateWithLifecycle(emptySet())
                    val nowMs = System.currentTimeMillis()
                    if (programme.startMs > nowMs) {
                        // Not started yet: a reminder, or record it when it starts.
                        TextButton(onClick = {
                            val before = graph.options.options.value.int(top.iptv18.streams.core.data.Opt.REMIND_BEFORE)
                            scope.launch { graph.reminders.set(channel.playlistId, channel.id, channel.name, programme.title, programme.startMs, before) }
                            android.widget.Toast.makeText(context, "Reminder set", android.widget.Toast.LENGTH_SHORT).show()
                            details = null
                        }) { Text("Set reminder") }
                        TextButton(onClick = {
                            save { top.iptv18.streams.core.data.ScheduledRecording.schedule(context, channel.playlistId, channel.id, programme.title, programme.startMs, programme.stopMs, graph.options.options.value) }
                            android.widget.Toast.makeText(context, "Recording scheduled", android.widget.Toast.LENGTH_SHORT).show()
                            details = null
                        }) { Text("Schedule recording") }
                    }
                    TextButton(onClick = { scope.launch { graph.catalog.toggleFavorite(channel.playlistId, ContentKind.LIVE, channel.id) } }) {
                        Text(if (channel.id in favourites) "Remove channel from My list" else "Add channel to My list")
                    }
                }
            },
            confirmButton = {
                if (action is GuideAction.Play) {
                    TextButton(onClick = {
                        // One provider connection at a time: the landscape preview stops (or hands its stream over).
                        previewVm?.let { pv ->
                            val live = action.request.kind == ContentKind.LIVE && pv.preview.value.channel?.id == channel.id
                            if (!live || !pv.handOffPreview()) pv.suspendPreview()
                        }
                        Playback.start(context, action.request)
                        details = null
                    }) { Text(if (action.request.kind == ContentKind.CATCHUP) "▶  Watch from start" else "▶  Watch live") }
                }
            },
            dismissButton = { TextButton(onClick = { details = null }) { Text("Close") } },
        )
    }
    if (askPin) PinDialog(title = "Parental control", onDismiss = { askPin = false }, onSubmit = { vm.unlock(it) })
}

/** Earlier / Now / Later and Update guide. */
@Composable
private fun GuideTimeActions(vm: GuideViewModel, epg: EpgState, size: androidx.compose.ui.unit.Dp = 48.dp) {
    IconButton(onClick = { vm.shiftWindow(-6) }, modifier = Modifier.size(size)) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Earlier") }
    TextButton(onClick = vm::resetWindow) { Text("Now") }
    IconButton(onClick = { vm.shiftWindow(6) }, modifier = Modifier.size(size)) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Later") }
    IconButton(onClick = vm::refreshGuide, enabled = epg !is EpgState.Running, modifier = Modifier.size(size)) {
        Icon(Icons.Filled.Refresh, contentDescription = "Update guide")
    }
}

@Composable
private fun GuideUpdateStatus(epg: EpgState) {
    val extras = StreamsThemeExtras.current
    when (epg) {
        is EpgState.Running -> {
            Text("Updating guide… ${Texts.count(epg.programmes)} programmes", style = MaterialTheme.typography.bodySmall, color = extras.textSecondary, modifier = Modifier.padding(horizontal = 16.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), color = extras.focusRing)
        }
        is EpgState.Failed -> Text("Guide update failed: ${epg.message}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        else -> Unit
    }
}

/**
 * Landscape phone guide, laid out like the TV guide: the menu icons on the left; the live preview and the selected
 * programme's details on top; the channels and programmes below. Tap a channel to preview it, tap it again (or the
 * preview) for full screen. Tap the group name (or the groups icon) to slide the groups in over the guide.
 */
@Composable
private fun LandscapeGuide(
    vm: GuideViewModel,
    liveVm: LiveViewModel,
    timeFormat: java.text.DateFormat,
    onOpen: (HomeDestination) -> Unit,
    onProgramme: (Channel, Programme) -> Unit,
    onUnlock: () -> Unit,
) {
    val extras = StreamsThemeExtras.current
    val context = LocalContext.current
    val view = LocalView.current
    val state by vm.state.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val selected by vm.selectedCategory.collectAsStateWithLifecycle()
    val epg by vm.epgState.collectAsStateWithLifecycle()
    val nowKey by vm.scrollToNowRequests.collectAsStateWithLifecycle()
    val activeId by vm.activePlaylistId.collectAsStateWithLifecycle()
    val preview by liveVm.preview.collectAsStateWithLifecycle()
    val previewPlayer by liveVm.previewPlayer.collectAsStateWithLifecycle()
    val groupsVm = graphViewModel(key = "phone-groups-LIVE") { PlaylistGroupsViewModel(it, ContentKind.LIVE) }
    val allGroups by groupsVm.playlists.collectAsStateWithLifecycle()
    var groupsOpen by rememberSaveable { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Pair<Channel, Programme?>?>(null) }
    // Long press on a channel: the same options as in Live TV (watch, record, reminder, My list).
    var channelMenu by remember { mutableStateOf<Channel?>(null) }
    var previewBounds by remember { mutableStateOf<android.graphics.Rect?>(null) }

    // The preview holds a provider connection only while this screen is visible.
    DisposableEffect(Unit) {
        liveVm.resumePreview()
        onDispose { liveVm.suspendPreview() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { liveVm.suspendPreview() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { liveVm.resumePreview() }
    // Back opens the groups first (like on TV); Back again, with the groups open, leaves the guide.
    BackHandler(enabled = !groupsOpen) { groupsOpen = true }

    // Back from the full-screen player: the channel's group opens and its row comes into view.
    val returnTarget by top.iptv18.streams.core.player.PlayerHooks.returnTo.collectAsStateWithLifecycle()
    var scrollTo by remember { mutableStateOf<Pair<String, String>?>(null) }
    // Each group starts at its first channel (Back from the player then scrolls to the channel, below).
    val guideList = remember(selected) { androidx.compose.foundation.lazy.LazyListState() }
    androidx.compose.runtime.LaunchedEffect(returnTarget) {
        val target = returnTarget ?: return@LaunchedEffect
        top.iptv18.streams.core.player.PlayerHooks.returnTo.value = null
        if (!target.fresh) return@LaunchedEffect
        val group = target.groupId ?: CategoryIds.ALL
        vm.selectIn(target.playlistId, group)
        scrollTo = group to target.channelId
    }
    androidx.compose.runtime.LaunchedEffect(scrollTo, selected, state.rows) {
        val (group, channelId) = scrollTo ?: return@LaunchedEffect
        if (selected != group) return@LaunchedEffect
        val index = state.rows.indexOfFirst { it.channel.id == channelId }
        if (index >= 0) {
            guideList.scrollToItem((index - 1).coerceAtLeast(0))
            scrollTo = null
        }
    }
    // Turning the phone: the guide opens in the group and on the channel portrait Live TV showed, and turning back
    // gives them to Live TV (see LiveSpot).
    val activity = androidx.activity.compose.LocalActivity.current
    val spotNow by androidx.compose.runtime.rememberUpdatedState(
        activeId?.let { pid -> top.iptv18.streams.feature.catalog.LiveSpot.Spot(pid, selected, preview.channel?.id, playing = preview.channel != null) },
    )
    DisposableEffect(Unit) {
        onDispose { if (activity?.isChangingConfigurations == true) spotNow?.let(top.iptv18.streams.feature.catalog.LiveSpot::leave) }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val spot = top.iptv18.streams.feature.catalog.LiveSpot.take() ?: return@LaunchedEffect
        vm.selectIn(spot.playlistId, spot.groupId)
        spot.channelId?.let { id ->
            scrollTo = spot.groupId to id
            if (spot.playing) liveVm.previewById(spot.playlistId, id)
        }
    }
    val fullScreen: (Channel) -> Unit = { channel ->
        // The full-screen player continues the preview's stream and grows out of the preview window.
        val request = (vm.actionFor(channel, null) as? GuideAction.Play)?.request ?: liveVm.playRequest(channel)
        if (preview.channel?.id != channel.id || !liveVm.handOffPreview()) liveVm.suspendPreview()
        Playback.start(context, request, view, previewBounds)
    }
    val onChannel: (Channel) -> Unit = { channel ->
        picked = null
        if (preview.channel?.id == channel.id && preview.error == null) fullScreen(channel) else liveVm.preview(channel)
    }
    val playlistName = allGroups.firstOrNull { it.playlist.id == activeId }?.playlist?.name
    val groupName = if (selected == CategoryIds.ALL_FAVORITES) "All favourites" else categories.firstOrNull { it.id == selected }?.name

    Row(
        Modifier
            .fillMaxSize()
            .background(extras.surfaces.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Vertical)),
    ) {
        GuideMenuRail(groupsOpen = groupsOpen, onGroups = { groupsOpen = !groupsOpen }, onOpen = onOpen)
        Box(Modifier.weight(1f).fillMaxHeight()) {
            // Groups open: the guide moves right (drawn shifted, not re-laid out) and dims, so the preview stays in view.
            val shift by animateDpAsState(if (groupsOpen) GROUPS_PANEL_WIDTH else 0.dp, tween(StreamsMotion.MEDIUM, easing = StreamsMotion.Standard), label = "guideShift")
            val dim by animateFloatAsState(if (groupsOpen) 0.5f else 1f, tween(StreamsMotion.MEDIUM), label = "guideDim")
            BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { translationX = shift.toPx(); alpha = dim }) {
                val topHeight = (maxHeight * 0.4f).coerceIn(112.dp, 180.dp)
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().height(topHeight).padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
                        GuidePreviewBox(
                            previewPlayer, preview,
                            onRetry = { preview.channel?.let(liveVm::preview) },
                            modifier = Modifier
                                .fillMaxHeight()
                                .aspectRatio(16f / 9f)
                                .onGloballyPositioned { c ->
                                    val b = c.boundsInWindow()
                                    previewBounds = android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                                }
                                .clickable(enabled = preview.channel != null && preview.error == null, onClickLabel = "Full screen") { preview.channel?.let(fullScreen) },
                        )
                        Spacer(Modifier.width(14.dp))
                        GuideInfo(
                            info = picked ?: preview.channel?.let { c -> c to preview.programmes.firstOrNull { it.isOnAt(System.currentTimeMillis()) } },
                            where = listOfNotNull(playlistName, groupName).joinToString("  ·  "),
                            timeFormat = timeFormat,
                            onGroups = { groupsOpen = true },
                            actions = { GuideTimeActions(vm, epg, size = 36.dp) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                    GuideUpdateStatus(epg)
                    when {
                        state.locked -> Box(Modifier.padding(24.dp)) { LockedContent(onUnlock = onUnlock) }
                        !state.loading && state.rows.isEmpty() -> EmptyMessage("No channels in this category")
                        else -> GuideGrid(
                            rows = state.rows,
                            windowStart = state.windowStart,
                            windowEnd = state.windowEnd,
                            now = System.currentTimeMillis(),
                            dpPerMinute = 3.dp,
                            rowHeight = 34.dp,
                            channelColumnWidth = 156.dp,
                            nowLineColor = extras.focusRing,
                            scrollToNowKey = nowKey,
                            onVisibleRows = vm::showRows,
                            listState = guideList,
                            modifier = Modifier.padding(start = 4.dp),
                            channelCell = { channel -> CompactChannelCell(channel, playing = preview.channel?.id == channel.id, onLongClick = { channelMenu = channel }) { onChannel(channel) } },
                            programmeCell = { channel, cell, width ->
                                ProgrammeCell(channel, cell, width, timeFormat, minimal = true) { p ->
                                    picked = channel to p
                                    onProgramme(channel, p)
                                }
                            },
                            timeLabel = { t ->
                                Text(timeFormat.format(Date(t)), style = MaterialTheme.typography.labelSmall, color = extras.textMuted, modifier = Modifier.padding(start = 4.dp))
                            },
                        )
                    }
                }
            }
            // Tapping the dimmed guide closes the groups.
            if (groupsOpen) {
                Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { groupsOpen = false })
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = groupsOpen,
                enter = slideInHorizontally(tween(StreamsMotion.MEDIUM, easing = StreamsMotion.Standard)) { -it } + fadeIn(tween(StreamsMotion.FAST)),
                exit = slideOutHorizontally(tween(StreamsMotion.MEDIUM, easing = StreamsMotion.Standard)) { -it } + fadeOut(tween(StreamsMotion.FAST)),
            ) {
                Box(Modifier.width(GROUPS_PANEL_WIDTH).fillMaxHeight().background(extras.surfaces.container)) {
                    PlaylistCategoryColumn(
                        allGroups, activeId, selected,
                        { pid, id ->
                            vm.selectIn(pid, id)
                            groupsOpen = false
                        },
                        Modifier.fillMaxSize(),
                        compact = true,
                    )
                }
            }
        }
    }
    channelMenu?.let { c -> ChannelOptionsSheet(c, onWatch = { fullScreen(c) }, onDismiss = { channelMenu = null }) }
}

private val GROUPS_PANEL_WIDTH = 232.dp


/** The menu icons beside the guide (as on TV): groups, then the app's sections; the guide is the selected one. */
@Composable
private fun GuideMenuRail(groupsOpen: Boolean, onGroups: () -> Unit, onOpen: (HomeDestination) -> Unit) {
    val extras = StreamsThemeExtras.current
    Column(
        Modifier
            .width(60.dp)
            .fillMaxHeight()
            .background(extras.surfaces.container)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        RailIcon(StreamsLineIcons.Grid, "Groups", groupsOpen, onGroups)
        Box(Modifier.padding(vertical = 3.dp).width(28.dp).height(1.dp).background(extras.divider))
        RailIcon(StreamsLineIcons.Search, "Search", false) { onOpen(HomeDestination.SEARCH) }
        RailIcon(StreamsLineIcons.Tv, "TV Guide", !groupsOpen) {}
        RailIcon(StreamsLineIcons.Film, "Movies", false) { onOpen(HomeDestination.MOVIES) }
        RailIcon(StreamsLineIcons.Library, "Series", false) { onOpen(HomeDestination.SERIES) }
        RailIcon(StreamsLineIcons.Download, "Downloads", false) { onOpen(HomeDestination.DOWNLOADS) }
        RailIcon(StreamsLineIcons.Heart, "My list", false) { onOpen(HomeDestination.MYLIST) }
        RailIcon(StreamsLineIcons.Settings, "Settings", false) { onOpen(HomeDestination.SETTINGS) }
    }
}

@Composable
private fun RailIcon(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val extras = StreamsThemeExtras.current
    val fill by androidx.compose.animation.animateColorAsState(if (selected) extras.selected else Color.Transparent, tween(StreamsMotion.FAST), label = "railFill")
    Box(
        Modifier
            .size(44.dp, 38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(fill)
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = if (selected) extras.accentText else extras.textSecondary, modifier = Modifier.size(22.dp))
    }
}

/** Channel column of the phone guide: number, logo and name on one line; the previewed channel in the accent colour. */
@Composable
@kotlin.OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun CompactChannelCell(channel: Channel, playing: Boolean, onLongClick: () -> Unit = {}, onClick: () -> Unit) {
    val extras = StreamsThemeExtras.current
    val fill by androidx.compose.animation.animateColorAsState(if (playing) extras.selected else Color.Transparent, tween(StreamsMotion.FAST), label = "channelFill")
    Row(
        Modifier
            .fillMaxSize()
            .padding(vertical = 1.dp)
            .clip(RoundedCornerShape(StreamsDimens.RadiusBadge))
            .background(fill)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Channel options")
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            channel.number?.toString() ?: "",
            style = MaterialTheme.typography.labelSmall,
            color = if (playing) extras.accentText else extras.textMuted,
            maxLines = 1,
            modifier = Modifier.width(26.dp),
        )
        LogoBadge(channel.logo, channel.name, 20.dp)
        Spacer(Modifier.width(6.dp))
        Text(
            channel.name,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal,
            color = if (playing) extras.accentText else extras.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Selected programme (or what the preview channel is showing): where, channel, title, time and progress, description. */
@Composable
private fun GuideInfo(
    info: Pair<Channel, Programme?>?,
    where: String,
    timeFormat: java.text.DateFormat,
    onGroups: () -> Unit,
    actions: @Composable () -> Unit,
    modifier: Modifier,
) {
    val extras = StreamsThemeExtras.current
    val now = System.currentTimeMillis()
    val (channel, p) = info ?: (null to null)
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(StreamsDimens.RadiusPoster))
                    .clickable(onClickLabel = "Groups", onClick = onGroups)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(where.ifEmpty { "TV Guide" }, style = MaterialTheme.typography.labelLarge, color = extras.accentText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(4.dp))
                Icon(StreamsLineIcons.ChevronDown, contentDescription = null, tint = extras.accentText, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.weight(1f))
            actions()
        }
        AnimatedContent(
            targetState = info,
            transitionSpec = { fadeIn(tween(StreamsMotion.MEDIUM)) togetherWith fadeOut(tween(StreamsMotion.FAST)) },
            modifier = Modifier.weight(1f).fillMaxWidth().padding(start = 6.dp),
            label = "guideInfo",
        ) { _ ->
            Column {
                channel?.let {
                    Text(listOfNotNull(it.number?.toString(), it.name).joinToString("  "), style = MaterialTheme.typography.labelMedium, color = extras.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    p?.title ?: if (channel != null) "No information" else "Choose a channel to start watching",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = extras.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (p != null) {
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${timeFormat.format(Date(p.startMs))} – ${timeFormat.format(Date(p.stopMs))}", style = MaterialTheme.typography.labelMedium, color = extras.textSecondary)
                        if (p.isOnAt(now)) {
                            Spacer(Modifier.width(10.dp))
                            val f = ((now - p.startMs).toFloat() / p.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f)
                            Box(Modifier.width(56.dp).height(3.dp).clip(CircleShape).background(extras.divider)) {
                                Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(extras.primary))
                            }
                            Spacer(Modifier.width(10.dp))
                            Text("${((p.stopMs - now) / 60_000).coerceAtLeast(0)} min", style = MaterialTheme.typography.labelMedium, color = extras.textSecondary)
                        }
                    }
                    p.description?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = extras.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Video window of the landscape guide: the previewed channel, or the idle, loading, error and "in the player" states. */
@OptIn(UnstableApi::class)
@Composable
private fun GuidePreviewBox(player: Player?, state: LivePreviewState, onRetry: () -> Unit, modifier: Modifier) {
    val extras = StreamsThemeExtras.current
    val shape = RoundedCornerShape(StreamsDimens.RadiusCard)
    Box(modifier.clip(shape).background(Color.Black).border(1.dp, extras.divider, shape)) {
        if (state.channel != null && player != null && !state.elsewhere) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setKeepContentOnPlayerReset(true)
                        isClickable = false
                        isFocusable = false
                    }
                },
                update = { if (it.player !== player) top.iptv18.streams.core.player.PictureGuard.setPlayer(it, player) },
                onRelease = { top.iptv18.streams.core.player.PictureGuard.setPlayer(it, null) },
                modifier = Modifier.fillMaxSize(),
            )
        }
        AnimatedContent(
            targetState = when {
                state.channel == null -> "idle"
                state.elsewhere -> "elsewhere"
                state.error != null -> "error"
                state.loading -> "loading"
                else -> "playing"
            },
            transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(250)) },
            modifier = Modifier.fillMaxSize(),
            label = "guidePreview",
        ) { mode ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when (mode) {
                    "idle" -> Box(Modifier.fillMaxSize().background(extras.surfaces.container), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(extras.primary), contentAlignment = Alignment.Center) {
                            Icon(StreamsLineIcons.Play, contentDescription = null, tint = extras.onPrimary, modifier = Modifier.size(20.dp))
                        }
                    }
                    "elsewhere" -> Box(Modifier.fillMaxSize().background(extras.surfaces.container).padding(8.dp), contentAlignment = Alignment.Center) {
                        Text("Playing in the player", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f), maxLines = 2, textAlign = TextAlign.Center)
                    }
                    "error" -> Column(
                        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(state.error.orEmpty(), color = Color.White, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        StreamsTextButton("Retry", onClick = onRetry)
                    }
                    "loading" -> top.iptv18.streams.core.designsystem.ShowWhenSlow { CircularProgressIndicator(Modifier.size(26.dp), color = extras.primary, strokeWidth = 2.5.dp) }
                    else -> Unit
                }
            }
        }
        if (state.channel != null && !state.elsewhere && state.error == null) {
            LiveBadge("Live", Modifier.align(Alignment.TopStart).padding(6.dp))
        }
    }
}

@Composable
private fun ProgrammeCell(
    channel: Channel,
    cell: GuideCell,
    width: androidx.compose.ui.unit.Dp,
    timeFormat: java.text.DateFormat,
    /** Landscape: one small line per programme on a flat tint (the times are in the header). */
    minimal: Boolean = false,
    onOpen: (Programme) -> Unit,
) {
    val extras = StreamsThemeExtras.current
    val now = System.currentTimeMillis()
    val p = cell.programme
    // A past gap on a channel with catch-up plays that time from the archive.
    val target = p ?: cell.playable(channel, now)
    val onAir = p != null && p.isOnAt(now)
    val past = p != null && p.stopMs <= now
    val background = when {
        p == null -> extras.surfaces.background
        onAir -> MaterialTheme.colorScheme.primary.copy(alpha = if (minimal) 0.24f else 0.35f)
        past -> extras.surfaces.containerLow
        else -> extras.surfaces.containerMid
    }
    if (minimal) {
        Box(
            Modifier
                .width(width)
                .fillMaxSize()
                .padding(1.dp)
                .clip(RoundedCornerShape(StreamsDimens.RadiusBadge))
                .background(background)
                .then(if (target != null) Modifier.clickable { onOpen(target) } else Modifier)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (p != null) {
                // A programme that began left of the visible area keeps its title at the visible left edge.
                val viewport = top.iptv18.streams.feature.catalog.LocalGuideViewport.current
                val keepInView = if (viewport == null) Modifier else Modifier.layout { measurable, constraints ->
                    val start = viewport.dpPerMinute.toPx() * ((cell.startMs - viewport.windowStart) / 60_000).toInt()
                    val room = (constraints.maxWidth - 48.dp.roundToPx()).coerceAtLeast(0)
                    val shift = (viewport.scroll.value - start).toInt().coerceIn(0, room)
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = (constraints.maxWidth - shift).coerceAtLeast(0)))
                    layout(constraints.maxWidth, placeable.height) { placeable.place(shift, 0) }
                }
                Text(
                    p.title + if (past && channel.catchupDays > 0) "  ⟲" else "",
                    modifier = keepInView,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (onAir) FontWeight.Medium else FontWeight.Normal,
                    color = if (past) extras.textSecondary else extras.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (width > 80.dp) {
                Text("No information", style = MaterialTheme.typography.labelSmall, color = extras.textMuted, maxLines = 1)
            }
        }
        return
    }
    Box(
        Modifier
            .width(width)
            .fillMaxSize()
            .padding(1.dp)
            .clip(MaterialTheme.shapes.extraSmall)
            .background(background)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.extraSmall)
            .then(if (target != null) Modifier.clickable { onOpen(target) } else Modifier)
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        if (p != null) {
            Column {
                Text(p.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    timeFormat.format(Date(p.startMs)) + if (past && channel.catchupDays > 0) "  ⟲" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = extras.textSecondary,
                    maxLines = 1,
                )
            }
        } else if (width > 80.dp) {
            Text("No information", style = MaterialTheme.typography.labelSmall, color = extras.textMuted, maxLines = 1)
        }
    }
}
