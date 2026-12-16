package top.iptv18.streams.mobile.ui

import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import android.text.format.DateFormat
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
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
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import top.iptv18.streams.core.designsystem.StreamsIcons
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.Programme
import top.iptv18.streams.core.model.canCatchUp
import top.iptv18.streams.core.player.Playback
import top.iptv18.streams.feature.catalog.CategoryItem
import top.iptv18.streams.feature.catalog.LivePreviewState
import top.iptv18.streams.feature.catalog.LiveViewModel
import top.iptv18.streams.feature.catalog.PinDialog
import java.util.Date

/**
 * Live TV: the highlighted channel plays in a preview window while you browse, so channels can be switched
 * while watching. Tap a channel to preview it; tap the playing channel (or the preview) for full screen.
 * Portrait: preview on top, list below. Landscape and tablets: categories | channels | preview with guide.
 */
@Composable
fun LiveScreen(vm: LiveViewModel) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    // Every playlist's groups (All favourites on top; tap a playlist name to expand it).
    val groupsVm = top.iptv18.streams.feature.catalog.graphViewModel(key = "phone-groups-LIVE") { top.iptv18.streams.feature.catalog.PlaylistGroupsViewModel(it, ContentKind.LIVE) }
    val allGroups by groupsVm.playlists.collectAsStateWithLifecycle()
    val activeId by vm.activePlaylistId.collectAsStateWithLifecycle()
    var channelMenu by remember { mutableStateOf<Channel?>(null) }
    // Back from the player: open the channel's group and scroll to it (it is highlighted as the one playing).
    val returnTarget by top.iptv18.streams.core.player.PlayerHooks.returnTo.collectAsStateWithLifecycle()
    var scrollTo by remember { mutableStateOf<String?>(null) }
    var showChannels by remember { mutableStateOf(0) }
    LaunchedEffect(returnTarget) {
        val target = returnTarget ?: return@LaunchedEffect
        top.iptv18.streams.core.player.PlayerHooks.returnTo.value = null
        if (!target.fresh) return@LaunchedEffect
        vm.selectIn(target.playlistId, target.groupId ?: CategoryIds.ALL)
        scrollTo = target.channelId
        showChannels++
    }
    val selected by vm.selectedCategory.collectAsStateWithLifecycle()
    val locked by vm.selectedIsLocked.collectAsStateWithLifecycle()
    val favorites by vm.favoriteIds.collectAsStateWithLifecycle()
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
    val preview by vm.preview.collectAsStateWithLifecycle()
    val items = vm.items.collectAsLazyPagingItems()
    val context = LocalContext.current
    var askPin by remember { mutableStateOf(false) }

    // The preview holds a provider connection only while this screen is visible.
    DisposableEffect(Unit) {
        vm.resumePreview()
        onDispose { vm.suspendPreview() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.suspendPreview() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.resumePreview() }

    // Turning the phone (landscape shows the TV guide instead): the guide opens in this group on this channel, and
    // coming back from the guide this screen opens where the guide was.
    val activity = androidx.activity.compose.LocalActivity.current
    val spotNow by androidx.compose.runtime.rememberUpdatedState(
        activeId?.let { pid -> top.iptv18.streams.feature.catalog.LiveSpot.Spot(pid, selected, preview.channel?.id, playing = preview.channel != null) },
    )
    DisposableEffect(Unit) {
        onDispose { if (activity?.isChangingConfigurations == true) spotNow?.let(top.iptv18.streams.feature.catalog.LiveSpot::leave) }
    }
    LaunchedEffect(Unit) {
        val spot = top.iptv18.streams.feature.catalog.LiveSpot.take() ?: return@LaunchedEffect
        vm.selectIn(spot.playlistId, spot.groupId)
        showChannels++
        spot.channelId?.let { id ->
            scrollTo = id
            if (spot.playing) vm.previewById(spot.playlistId, id)
        }
    }

    val previewPlayer by vm.previewPlayer.collectAsStateWithLifecycle()
    val view = LocalView.current
    var previewBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val openFullScreen: (Channel) -> Unit = { channel ->
        // The full-screen player continues the preview's stream (no reload) and grows out of the preview window.
        if (preview.channel?.id != channel.id || !vm.handOffPreview()) vm.suspendPreview() // one connection at a time
        val b = previewBounds
        val rect = b?.let { android.graphics.Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }
        Playback.start(context, vm.playRequest(channel), view, rect)
    }
    val onBounds: (androidx.compose.ui.geometry.Rect) -> Unit = { previewBounds = it }
    // A past programme from the guide under the preview: play it from its start (catch-up) in the player.
    val playCatchUp: (Programme) -> Unit = { p ->
        preview.channel?.let { channel ->
            vm.suspendPreview() // one connection at a time
            Playback.start(
                context,
                PlaybackRequest(channel.playlistId, ContentKind.CATCHUP, channel.id, contextId = selected, startMs = p.startMs, endMs = p.stopMs, titleHint = p.title),
            )
        }
    }
    val onChannel: (Channel) -> Unit = { channel ->
        if (preview.channel?.id == channel.id && preview.error == null) openFullScreen(channel) else vm.preview(channel)
    }
    val order = { items.itemSnapshotList.items }

    // Portrait only: landscape and wide screens show the TV guide instead of this screen.
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            PreviewPane(previewPlayer, preview, onBounds, onFullScreen = { preview.channel?.let(openFullScreen) }, onRetry = { preview.channel?.let(vm::preview) }, onStep = { vm.previewNeighbour(order(), it) })
        }
        if (preview.programmes.isNotEmpty()) {
            Box(Modifier.padding(horizontal = 16.dp)) {
                NowNext(preview.programmes, showDescription = false, channel = preview.channel, onCatchUp = playCatchUp, maxHeight = 150.dp)
            }
        }
        CategoryBrowser(allGroups, activeId, selected, vm::selectIn, wide = false, modifier = Modifier.weight(1f), showContent = showChannels) { contentModifier ->
            Box(contentModifier) {
                ChannelListOrLocked(locked, selected, items, preview, nowPlaying, favorites, onChannel, vm::toggleFavorite, onLongPress = { channelMenu = it }, scrollTo = scrollTo, onScrolled = { scrollTo = null }, onVisible = vm::showChannels) { askPin = true }
            }
        }
    }
    if (askPin) PinDialog(title = "Parental control", onDismiss = { askPin = false }, onSubmit = { vm.unlock(it) })
    channelMenu?.let { c -> ChannelOptionsSheet(c, onWatch = { openFullScreen(c) }, onDismiss = { channelMenu = null }) }
}

@Composable
private fun ChannelListOrLocked(
    locked: Boolean,
    selected: String,
    items: LazyPagingItems<Channel>,
    preview: LivePreviewState,
    nowPlaying: Map<String, Programme>,
    favorites: Set<String>,
    onChannel: (Channel) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onLongPress: (Channel) -> Unit = {},
    scrollTo: String? = null,
    onScrolled: () -> Unit = {},
    /** The channels in view (portals that send the guide per channel are asked for them). */
    onVisible: (List<Channel>) -> Unit = {},
    onUnlock: () -> Unit,
) {
    if (locked) {
        LockedContent(onUnlock = onUnlock)
        return
    }
    // Fresh scroll state per category: otherwise LazyColumn keeps the previous first item by key.
    val listState = remember(selected) { LazyListState() }
    if (items.itemCount == 0 && items.loadState.refresh !is LoadState.Loading) {
        EmptyMessage(emptyTitle(selected, "channels"), emptyBody(selected))
        return
    }
    // Back from the player: scroll to the channel once its group has loaded.
    LaunchedEffect(scrollTo, items.itemCount) {
        val id = scrollTo ?: return@LaunchedEffect
        val index = items.itemSnapshotList.items.indexOfFirst { it.id == id }
        if (index >= 0) {
            listState.scrollToItem((index - 2).coerceAtLeast(0))
            onScrolled()
        }
    }
    LaunchedEffect(listState, items) {
        androidx.compose.runtime.snapshotFlow { listState.firstVisibleItemIndex to listState.layoutInfo.visibleItemsInfo.size }.collect { (first, count) ->
            kotlinx.coroutines.delay(250)
            val list = items.itemSnapshotList.items
            if (list.isNotEmpty()) onVisible(list.subList(first.coerceIn(0, list.size), (first + count + 8).coerceIn(0, list.size)))
        }
    }
    LazyColumn(state = listState, contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
        items(count = items.itemCount, key = items.itemKey { it.id }) { index ->
            val channel = items[index] ?: return@items
            LiveChannelRow(
                channel = channel,
                nowPlaying = channel.epgChannelId?.let { nowPlaying[it] },
                playing = preview.channel?.id == channel.id,
                favorite = channel.id in favorites,
                onClick = { onChannel(channel) },
                onLongClick = { onLongPress(channel) },
                onToggleFavorite = { onToggleFavorite(channel.id) },
            )
        }
    }
}

/** The video window: playing channel, idle art before a channel is chosen, loading and error states. */
@OptIn(UnstableApi::class)
@Composable
private fun PreviewPane(
    player: Player?,
    state: LivePreviewState,
    onBounds: (androidx.compose.ui.geometry.Rect) -> Unit,
    onFullScreen: () -> Unit,
    onRetry: () -> Unit,
    onStep: (Int) -> Unit,
    /** Landscape: the name and programme are shown under the preview, so the video keeps only the buttons. */
    nameBelow: Boolean = false,
) {
    val extras = StreamsThemeExtras.current
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(top.iptv18.streams.core.designsystem.StreamsDimens.RadiusCard)
    Column {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .onGloballyPositioned { onBounds(it.boundsInWindow()) }
            .clip(shape)
            .background(Color.Black)
            .border(1.dp, extras.divider, shape)
            .clickable(enabled = state.channel != null && state.error == null, onClickLabel = "Full screen", onClick = onFullScreen),
    ) {
        if (state.channel != null && player != null && !state.elsewhere) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setKeepContentOnPlayerReset(true) // kept across hand-overs; PictureGuard blanks it when another channel starts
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
            label = "preview",
        ) { mode ->
            Box(Modifier.fillMaxSize()) {
                when (mode) {
                    "idle" -> Column(
                        Modifier.fillMaxSize().background(extras.surfaces.container),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(Modifier.size(56.dp).clip(CircleShape).background(extras.primary), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = extras.onPrimary, modifier = Modifier.size(30.dp))
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("Choose a channel to start watching", style = MaterialTheme.typography.bodyMedium, color = extras.textSecondary)
                    }
                    "error" -> Column(
                        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(state.error.orEmpty(), color = Color.White, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        StreamsTextButton("Retry", onClick = onRetry)
                    }
                    "elsewhere" -> androidx.compose.foundation.layout.BoxWithConstraints(
                        Modifier.fillMaxSize().background(extras.surfaces.container),
                    ) {
                        // Above the channel bar at the bottom; a short card keeps only one line so nothing overlaps.
                        val roomy = maxHeight >= 170.dp
                        Column(
                            Modifier.fillMaxSize().padding(bottom = 52.dp, start = 12.dp, end = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            if (roomy) {
                                Icon(StreamsIcons.FullScreen, contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(24.dp))
                                Spacer(Modifier.height(6.dp))
                            }
                            Text("Playing in the player", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f), maxLines = 1)
                            if (roomy) Text("Channels you pick here play there", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f), maxLines = 1)
                        }
                    }
                    "loading" -> {
                        // The previous channel's last picture stays briefly (set-top box feel), then fades to
                        // dark so it is never mistaken for the new channel.
                        var veil by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) {
                            kotlinx.coroutines.delay(1_500)
                            veil = true
                        }
                        val alpha by animateFloatAsState(if (veil) 0.85f else 0f, tween(500), label = "veil")
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = alpha)))
                        Box(Modifier.align(Alignment.Center)) { top.iptv18.streams.core.designsystem.ShowWhenSlow { CircularProgressIndicator(Modifier.size(34.dp), color = extras.primary, strokeWidth = 3.dp) } }
                    }
                    else -> Unit
                }
            }
        }
        state.warning?.let { warning ->
            Text(
                "🔇  $warning",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                maxLines = 2,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        if (state.channel != null && !state.elsewhere && state.error == null) {
            top.iptv18.streams.core.designsystem.LiveBadge("Live", Modifier.align(Alignment.TopStart).padding(10.dp))
        }
        state.channel?.let { channel ->
            // Bottom bar: channel name and what is on, with previous/next buttons for quick switching.
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                    .padding(start = 12.dp, end = 4.dp, top = 22.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {

                Column(Modifier.weight(1f)) {
                    if (!nameBelow) {
                        Text(channel.name, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        state.programmes.firstOrNull { it.isOnAt(System.currentTimeMillis()) }?.let {
                            Text(it.title, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                IconButton(onClick = { onStep(-1) }) { Icon(top.iptv18.streams.core.designsystem.StreamsLineIcons.ChevronRight, contentDescription = "Previous channel", tint = Color.White, modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = 180f }) }
                IconButton(onClick = { onStep(1) }) { Icon(top.iptv18.streams.core.designsystem.StreamsLineIcons.ChevronRight, contentDescription = "Next channel", tint = Color.White, modifier = Modifier.size(22.dp)) }
                IconButton(onClick = onFullScreen) { Icon(StreamsIcons.FullScreen, contentDescription = "Full screen", tint = Color.White, modifier = Modifier.size(22.dp)) }
            }
        }
    }
    if (nameBelow) {
        state.channel?.let { channel ->
            val now = System.currentTimeMillis()
            val current = state.programmes.firstOrNull { it.isOnAt(now) }
            val context = LocalContext.current
            val timeFormat = remember { DateFormat.getTimeFormat(context) }
            Spacer(Modifier.height(12.dp))
            Text(channel.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            current?.let { p ->
                Text(
                    "${p.title}, ${timeFormat.format(Date(p.startMs))} – ${timeFormat.format(Date(p.stopMs))}",
                    style = MaterialTheme.typography.bodyMedium, color = StreamsThemeExtras.current.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    }
}

/**
 * Guide for the previewed channel: the programme on air (with progress), then — scrolling down — the next 5, then
 * the 5 before it ("Earlier"), which play as catch-up when the channel has an archive.
 * [maxHeight]: the list scrolls inside this height (portrait, under the preview); null = full height.
 */
@Composable
private fun NowNext(
    programmes: List<Programme>,
    showDescription: Boolean,
    channel: Channel?,
    onCatchUp: (Programme) -> Unit,
    maxHeight: androidx.compose.ui.unit.Dp? = null,
) {
    val extras = StreamsThemeExtras.current
    val context = LocalContext.current
    val timeFormat = remember { DateFormat.getTimeFormat(context) }
    val now = System.currentTimeMillis()
    val current = programmes.firstOrNull { it.isOnAt(now) }
    val upcoming = programmes.filter { it.startMs >= (current?.stopMs ?: now) }.take(5)
    val earlier = programmes.filter { it.stopMs <= (current?.startMs ?: now) }.takeLast(5).reversed()
    if (current == null && upcoming.isEmpty() && earlier.isEmpty()) return

    val scroll = rememberScrollState()
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (maxHeight != null) Modifier.heightIn(max = maxHeight).verticalScroll(scroll) else Modifier)
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        current?.let { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tag("Now", extras.primary, extras.onPrimary)
                Spacer(Modifier.width(8.dp))
                Text(p.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${timeFormat.format(Date(p.startMs))}–${timeFormat.format(Date(p.stopMs))}", style = MaterialTheme.typography.labelSmall, color = extras.textSecondary)
            }
            ProgressBar((now - p.startMs).toFloat() / p.durationMs.coerceAtLeast(1), Modifier.fillMaxWidth())
            if (showDescription) p.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = extras.textSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis) }
        }
        upcoming.forEachIndexed { i, p ->
            GuideRow(
                time = timeFormat.format(Date(p.startMs)),
                title = p.title,
                tag = if (i == 0) "Next" else null,
                tagColor = extras.surfaces.containerMid,
            )
        }
        if (earlier.isNotEmpty()) {
            Text(
                if (channel != null && channel.catchupDays > 0) "Earlier · tap to watch" else "Earlier",
                style = MaterialTheme.typography.labelSmall,
                color = extras.textMuted,
                modifier = Modifier.padding(top = 6.dp),
            )
            earlier.forEach { p ->
                val playable = channel != null && channel.canCatchUp(p, now)
                GuideRow(
                    time = timeFormat.format(Date(p.startMs)),
                    title = p.title,
                    tag = if (playable) "▶" else null,
                    tagColor = extras.selected,
                    dim = !playable,
                    onClick = if (playable) ({ onCatchUp(p) }) else null,
                )
            }
        }
    }
}

@Composable
private fun GuideRow(time: String, title: String, tag: String?, tagColor: Color, dim: Boolean = false, onClick: (() -> Unit)? = null) {
    val extras = StreamsThemeExtras.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = "Watch from the start", onClick = onClick) else Modifier)
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(time, style = MaterialTheme.typography.labelMedium, color = extras.textMuted, modifier = Modifier.width(68.dp))
        if (tag != null) {
            Tag(tag, tagColor)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            color = if (dim) extras.textMuted else extras.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun Tag(text: String, color: Color, textColor: Color = StreamsThemeExtras.current.text) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = textColor,
        modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(top.iptv18.streams.core.designsystem.StreamsDimens.RadiusBadge)).background(color).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Channel row; the channel playing in the preview is highlighted with an accent bar and animated level bars. */
@Composable
private fun LiveChannelRow(
    channel: Channel,
    nowPlaying: Programme?,
    playing: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onLongClick: () -> Unit = {},
) {
    val extras = StreamsThemeExtras.current
    // Playing channel: the selected style (14 % tint, accent text), fading in and out.
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(top.iptv18.streams.core.designsystem.StreamsDimens.RadiusCard)
    val bg by androidx.compose.animation.animateColorAsState(if (playing) extras.selected else Color.Transparent, top.iptv18.streams.core.designsystem.controlTween(), label = "chBg")
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(shape)
            .background(bg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .heightIn(min = top.iptv18.streams.core.designsystem.StreamsDimens.RowHeightTwoLines)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LogoBadge(channel.logo, channel.name, if (LocalConfiguration.current.screenHeightDp < 500) 40.dp else 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                channel.number?.let {
                    Text("$it", style = MaterialTheme.typography.bodySmall, color = extras.textMuted, modifier = Modifier.padding(end = 8.dp))
                }
                Text(
                    channel.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (playing) extras.accentText else extras.text,
                    // Two lines, so long names ("PB | BINGE TV …") are readable in narrow columns.
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (playing) {
                    Spacer(Modifier.width(8.dp))
                    LevelBars()
                }
            }
            if (nowPlaying != null) {
                Text(nowPlaying.title, style = MaterialTheme.typography.bodySmall, color = extras.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val now = System.currentTimeMillis()
                ProgressBar((now - nowPlaying.startMs).toFloat() / nowPlaying.durationMs.coerceAtLeast(1), Modifier.fillMaxWidth(0.6f).padding(top = 4.dp))
            } else if (channel.catchupDays > 0) {
                Text("Catch-up ${channel.catchupDays} days", style = MaterialTheme.typography.bodySmall, color = extras.textSecondary)
            }
        }
        IconButton(onClick = onToggleFavorite) {
            // Outline heart; filled in accent when a favourite (the change pops slightly).
            val pop by androidx.compose.animation.core.animateFloatAsState(if (favorite) 1f else 0.9f, androidx.compose.animation.core.spring(dampingRatio = 0.45f), label = "heart")
            Icon(
                if (favorite) Icons.Filled.Favorite else top.iptv18.streams.core.designsystem.StreamsLineIcons.Heart,
                contentDescription = if (favorite) "Remove from favourites" else "Add to favourites",
                tint = if (favorite) extras.accentText else extras.textSecondary,
                modifier = Modifier.size(22.dp).graphicsLayer { scaleX = pop; scaleY = pop },
            )
        }
    }
}

/** Three small bars that bounce: "this channel is playing". */
@Composable
private fun LevelBars() {
    val color = StreamsThemeExtras.current.accentText
    val t = rememberInfiniteTransition(label = "bars")
    Row(Modifier.height(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        listOf(0, 180, 360).forEach { delay ->
            val h by t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(520, delayMillis = delay), RepeatMode.Reverse), label = "bar$delay")
            Box(Modifier.width(3.dp).fillMaxHeight(h).clip(CircleShape).background(color))
        }
    }
}

/** Vertical category list for wide layouts (Live TV, Movies, Series). */
@Composable
internal fun CategoryColumn(categories: List<CategoryItem>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val extras = StreamsThemeExtras.current
    LazyColumn(modifier.background(extras.surfaces.container), contentPadding = PaddingValues(vertical = 8.dp)) {
        items(categories, key = { it.id }) { c ->
            val isSelected = c.id == selected
            Text(
                (if (c.locked) "🔒 " else "") + c.name,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                color = if (isSelected) extras.accentText else extras.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(if (isSelected) extras.selected else Color.Transparent)
                    .clickable { onSelect(c.id) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}
