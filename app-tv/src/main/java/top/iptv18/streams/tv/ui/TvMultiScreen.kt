package top.iptv18.streams.tv.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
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
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.feature.catalog.MultiScreenViewModel
import top.iptv18.streams.feature.catalog.MultiSlot
import top.iptv18.streams.feature.catalog.graphViewModel

/**
 * TV multi-screen: 2–4 live channels. OK on a window gives it the sound (or adds a channel to an empty one);
 * holding OK changes the channel. Streams stop when this section is left.
 */
@Composable
fun TvMultiScreen() {
    val vm = graphViewModel(key = "tv-multi") { MultiScreenViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val extras = StreamsThemeExtras.current
    var pickerFor by remember { mutableStateOf<Int?>(null) }

    // The view model outlives this section on TV, so release the provider connections when it is left.
    DisposableEffect(Unit) {
        vm.resumeAll()
        onDispose { vm.pauseAll() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.pauseAll() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.resumeAll() }
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    pickerFor?.let { target ->
        TvChannelPicker(
            vm = vm,
            current = state.slots[target].channel,
            onPick = { vm.assign(target, it); pickerFor = null },
            onRemove = { vm.clear(target); pickerFor = null },
            onClose = { pickerFor = null },
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Windows", style = MaterialTheme.typography.titleSmall, color = extras.textSecondary)
            (2..4).forEach { n -> TvToggle("$n", selected = state.slotCount == n, onClick = { vm.setSlotCount(n) }) }
            Spacer(Modifier.width(12.dp))
            Text(
                if (state.overConnectionLimit) {
                    "Your provider allows ${state.maxConnections} connection${if (state.maxConnections == 1) "" else "s"}. Some windows may not play."
                } else {
                    "OK: sound on this window · Hold OK: change channel"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (state.overConnectionLimit) MaterialTheme.colorScheme.error else extras.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.padding(top = 12.dp))
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
        val window: @Composable RowScope.(Int) -> Unit = { i ->
            TvSlot(
                slot = state.slots[i],
                player = vm.player(i),
                hasAudio = state.audioSlot == i && state.activeStreams > 1,
                onClick = { if (state.slots[i].channel == null) pickerFor = i else if (state.slots[i].error != null) vm.retry(i) else vm.selectAudio(i) },
                onLongClick = { pickerFor = i },
                modifier = Modifier.weight(1f).fillMaxHeight().padding(4.dp).then(if (i == 0) Modifier.focusRequester(first) else Modifier),
            )
        }
        Column(Modifier.weight(1f).padding(bottom = 24.dp)) {
            if (state.slotCount == 2) {
                Row(Modifier.weight(1f)) { window(0); window(1) }
            } else {
                Row(Modifier.weight(1f)) { window(0); window(1) }
                Row(Modifier.weight(1f)) {
                    window(2)
                    if (state.slotCount == 4) window(3) else Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun TvSlot(
    slot: MultiSlot,
    player: Player?,
    hasAudio: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = StreamsThemeExtras.current
    val shape = MaterialTheme.shapes.small
    val channel = slot.channel
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Black, focusedContainerColor = Color.Black),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(if (hasAudio) 2.dp else 1.dp, if (hasAudio) extras.focusRing.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.12f)), shape = shape),
            focusedBorder = Border(BorderStroke(3.dp, extras.focusRing), shape = shape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Box(Modifier.fillMaxSize()) {
            if (channel != null && player != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShutterBackgroundColor(android.graphics.Color.BLACK)
                            isFocusable = false
                            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        }
                    },
                    update = { it.player = player },
                    onRelease = { it.player = null },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            when {
                channel == null -> Text("+  Add channel", style = MaterialTheme.typography.titleMedium, color = extras.textSecondary, modifier = Modifier.align(Alignment.Center))
                slot.error != null -> Text(
                    slot.error + "\nOK to retry",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(16.dp),
                )
                slot.loading -> Text("Loading…", color = extras.textSecondary, modifier = Modifier.align(Alignment.Center))
            }
            if (channel != null) {
                Text(
                    (if (hasAudio) "🔊 " else "") + channel.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun TvChannelPicker(vm: MultiScreenViewModel, current: Channel?, onPick: (Channel) -> Unit, onRemove: () -> Unit, onClose: () -> Unit) {
    val categories by vm.pickerCategories.collectAsStateWithLifecycle()
    val selected by vm.selectedPickerCategory.collectAsStateWithLifecycle()
    val channels by vm.pickerChannels.collectAsStateWithLifecycle()
    val extras = StreamsThemeExtras.current
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { vm.setQuery("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Column(Modifier.fillMaxSize()) {
        Text("Choose a channel", style = MaterialTheme.typography.titleLarge)
        Text("Back closes this list.", style = MaterialTheme.typography.bodySmall, color = extras.textSecondary)
        Spacer(Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.width(260.dp).fillMaxHeight()) {
                items(categories, key = { it.id }) { c ->
                    ListItem(
                        selected = c.id == selected,
                        onClick = { vm.selectPickerCategory(c.id) },
                        headlineContent = { Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        colors = tvListColors(),
                    )
                }
            }
            Spacer(Modifier.width(16.dp))
            LazyColumn(Modifier.weight(1f).fillMaxHeight()) {
                if (current != null) {
                    item(key = "remove") {
                        ListItem(
                            selected = false,
                            onClick = onRemove,
                            headlineContent = { Text("Remove ${current.name} from this window", color = MaterialTheme.colorScheme.error) },
                            colors = tvListColors(),
                            modifier = Modifier.focusRequester(focus),
                        )
                    }
                }
                if (channels.isEmpty()) {
                    item(key = "empty") { Text("No channels", color = extras.textSecondary, modifier = Modifier.padding(16.dp)) }
                }
                items(channels, key = { it.id }) { c ->
                    ListItem(
                        selected = c.id == current?.id,
                        onClick = { onPick(c) },
                        headlineContent = { Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = { TvLogo(c.logo, c.name, 40.dp) },
                        colors = tvListColors(),
                        modifier = if (current == null && c == channels.first()) Modifier.focusRequester(focus) else Modifier,
                    )
                }
            }
        }
    }
}
