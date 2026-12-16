package top.iptv18.streams.mobile.ui

import android.content.res.Configuration
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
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
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.feature.catalog.MultiScreenViewModel
import top.iptv18.streams.feature.catalog.MultiSlot
import top.iptv18.streams.feature.catalog.graphViewModel

/** Phone/tablet multi-screen: 2–4 live channels; tap a window to give it the sound. */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiScreenScreen(onBack: () -> Unit) {
    val vm = graphViewModel(key = "multi") { MultiScreenViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val extras = StreamsThemeExtras.current
    var pickerFor by remember { mutableStateOf<Int?>(null) }

    // Stop using provider connections while the screen is not visible; keep the display on while watching.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.pauseAll() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.resumeAll() }
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                title = { Text("Multi-screen", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = {
                    SingleChoiceSegmentedButtonRow(Modifier.padding(end = 8.dp).width(168.dp)) {
                        (2..4).forEachIndexed { i, n ->
                            SegmentedButton(
                                selected = state.slotCount == n,
                                onClick = { vm.setSlotCount(n) },
                                shape = SegmentedButtonDefaults.itemShape(i, 3),
                                icon = {},
                            ) { Text("$n") }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = extras.surfaces.background),
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.overConnectionLimit) {
                Text(
                    "Your provider allows ${state.maxConnections} connection${if (state.maxConnections == 1) "" else "s"} at a time. Some windows may not play.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().background(extras.surfaces.background).padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
            val slot: @Composable RowScope.(Int) -> Unit = { i ->
                SlotView(
                    slot = state.slots[i],
                    player = vm.player(i),
                    hasAudio = state.audioSlot == i,
                    showAudioMark = state.activeStreams > 1,
                    onSelect = { vm.selectAudio(i) },
                    onPick = { pickerFor = i },
                    onRetry = { vm.retry(i) },
                    onRemove = { vm.clear(i) },
                    modifier = Modifier.weight(1f).fillMaxHeight().padding(2.dp),
                )
            }
            when {
                state.slotCount == 2 && !landscape -> {
                    Row(Modifier.weight(1f)) { slot(0) }
                    Row(Modifier.weight(1f)) { slot(1) }
                }
                state.slotCount == 2 -> Row(Modifier.weight(1f)) { slot(0); slot(1) }
                else -> {
                    Row(Modifier.weight(1f)) { slot(0); slot(1) }
                    Row(Modifier.weight(1f)) {
                        slot(2)
                        if (state.slotCount == 4) slot(3)
                    }
                }
            }
        }
    }

    pickerFor?.let { target ->
        ChannelPickerSheet(
            vm = vm,
            onPick = { channel ->
                vm.assign(target, channel)
                pickerFor = null
            },
            onDismiss = { pickerFor = null },
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun SlotView(
    slot: MultiSlot,
    player: Player?,
    hasAudio: Boolean,
    showAudioMark: Boolean,
    onSelect: () -> Unit,
    onPick: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = StreamsThemeExtras.current
    val channel = slot.channel
    val shape = MaterialTheme.shapes.small
    Box(
        modifier
            .clip(shape)
            .background(Color.Black)
            .border(
                width = if (hasAudio && channel != null) 2.dp else 1.dp,
                color = if (hasAudio && channel != null) extras.focusRing else Color.White.copy(alpha = 0.12f),
                shape = shape,
            )
            .clickable(onClickLabel = if (channel == null) "Add channel" else "Turn sound on") { if (channel == null) onPick() else onSelect() },
    ) {
        if (channel != null && player != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        isClickable = false
                        isFocusable = false
                    }
                },
                update = { it.player = player },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize(),
            )
        }
        when {
            channel == null -> Text(
                "+  Add channel",
                style = MaterialTheme.typography.titleSmall,
                color = extras.textSecondary,
                modifier = Modifier.align(Alignment.Center),
            )
            slot.error != null -> Column(
                Modifier.align(Alignment.Center).padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(slot.error!!, style = MaterialTheme.typography.bodySmall, color = Color.White, textAlign = TextAlign.Center)
                TextButton(onClick = onRetry) { Text("Retry") }
            }
            slot.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(32.dp), color = extras.focusRing)
        }
        if (channel != null) {
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    (if (hasAudio && showAudioMark) "🔊 " else "") + channel.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onPick, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Edit, contentDescription = "Change channel", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove channel", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChannelPickerSheet(vm: MultiScreenViewModel, onPick: (Channel) -> Unit, onDismiss: () -> Unit) {
    val categories by vm.pickerCategories.collectAsStateWithLifecycle()
    val selected by vm.selectedPickerCategory.collectAsStateWithLifecycle()
    val channels by vm.pickerChannels.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val extras = StreamsThemeExtras.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = extras.surfaces.container,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f)) {
            Text("Choose a channel", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
            OutlinedTextField(
                value = query,
                onValueChange = vm::setQuery,
                singleLine = true,
                label = { Text("Search channels") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (query.trim().length < 2) CategoryChips(categories, selected, vm::selectPickerCategory)
            Spacer(Modifier.height(4.dp))
            if (channels.isEmpty()) {
                Text(
                    "No channels",
                    color = extras.textSecondary,
                    modifier = Modifier.padding(24.dp).align(Alignment.CenterHorizontally),
                )
            }
            LazyColumn(Modifier.fillMaxWidth()) {
                items(channels, key = { it.id }) { c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(c) }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        LogoBadge(c.logo, c.name, 40.dp)
                        Text(c.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
