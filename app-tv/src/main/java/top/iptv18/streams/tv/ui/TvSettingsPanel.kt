package top.iptv18.streams.tv.ui

import androidx.tv.material3.Icon
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.iptv18.streams.brand.Brand
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.player.OpenSourceNotices
import top.iptv18.streams.feature.catalog.AccountViewModel
import top.iptv18.streams.feature.catalog.ParentalViewModel
import top.iptv18.streams.feature.catalog.PinDialog
import top.iptv18.streams.feature.catalog.PinSetupDialog
import top.iptv18.streams.feature.catalog.PinSetupMode
import top.iptv18.streams.feature.catalog.SetAction
import top.iptv18.streams.feature.catalog.SetChoice
import top.iptv18.streams.feature.catalog.SetHeader
import top.iptv18.streams.feature.catalog.SetInfo
import top.iptv18.streams.feature.catalog.SetLink
import top.iptv18.streams.feature.catalog.SetMove
import androidx.compose.ui.input.key.onPreviewKeyEvent
import top.iptv18.streams.feature.catalog.SetText
import top.iptv18.streams.feature.catalog.SetToggle
import top.iptv18.streams.feature.catalog.SettingItem
import top.iptv18.streams.feature.catalog.SettingsBuilder
import top.iptv18.streams.feature.catalog.SettingsHost
import top.iptv18.streams.feature.catalog.SettingsViewModel
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.graphViewModel
import top.iptv18.streams.feature.catalog.rememberSettingsTree
import top.iptv18.streams.tv.BuildConfig

/**
 * TV Settings (analysis/tv-interface-spec.md › Settings): a panel on the right, drawn over whatever is on screen
 * (the guide with its preview, or the full-screen player), so the stream keeps playing behind it. OK opens a page,
 * a choice list (radio buttons) or an edit box; Back goes up one step, and at the top closes Settings ([onClose]).
 */
@Composable
fun TvSettingsPanel(onAddPlaylist: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val extras = StreamsThemeExtras.current
    val settingsVm = graphViewModel { SettingsViewModel(it) }
    val parental = graphViewModel { ParentalViewModel(it) }
    val updateVm = graphViewModel(key = "update") { top.iptv18.streams.feature.catalog.UpdateViewModel(it) }
    val message by settingsVm.message.collectAsStateWithLifecycle()
    // Results (backup saved, restore summary, errors) stay on screen until OK: toasts are easy to miss on a TV.
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(message) {
        message?.let {
            notice = it
            settingsVm.clearMessage()
        }
    }
    notice?.let { text ->
        AlertDialog(
            onDismissRequest = { notice = null },
            title = { androidx.compose.material3.Text(if (text.startsWith("Restored")) "Restore complete" else if (text.startsWith("Backup saved")) "Backup complete" else "Settings") },
            text = { androidx.compose.material3.Text(text) },
            confirmButton = { TextButton(onClick = { notice = null }) { androidx.compose.material3.Text("OK") } },
        )
    }

    var pinMode by remember { mutableStateOf<PinSetupMode?>(null) }
    var askUnlock by remember { mutableStateOf(false) }
    var accountFor by remember { mutableStateOf<Long?>(null) }
    var showLicences by remember { mutableStateOf(false) }
    // Back up / restore: a file in Download/Solapuri/Backup (TV boxes often have no file picker).
    var askBackup by remember { mutableStateOf(false) }
    var askRestore by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val withStorage = rememberTvSavePermissions()
    val storage = remember { top.iptv18.streams.core.data.media.MediaStorage(context.applicationContext) }
    val host = remember(onAddPlaylist) {
        object : SettingsHost {
            override fun addPlaylist() = onAddPlaylist()
            override fun showAccount(playlistId: Long) { accountFor = playlistId }
            override fun pinSetup(mode: PinSetupMode) { pinMode = mode }
            override fun unlockPin() { askUnlock = true }
            override fun licences() { showLicences = true }
            override fun openWebsite(url: String) = top.iptv18.streams.feature.catalog.openWebsite(context, url)
            override fun installUpdate(release: top.iptv18.streams.core.data.update.AppRelease) = updateVm.update(context, release)
            override val backup: (() -> Unit) = { askBackup = true }
            override val restore: (() -> Unit) = { askRestore = true }
            override val clearImageCache: (() -> Unit) = {
                val loader = coil3.SingletonImageLoader.get(context)
                loader.memoryCache?.clear()
                scope.launch(kotlinx.coroutines.Dispatchers.IO) { loader.diskCache?.clear() }
                settingsVm.report("Logos cache cleared")
            }
            override val isTv: Boolean = true
        }
    }
    val doBackup: (Boolean) -> Unit = { logins ->
        withStorage {
            scope.launch {
                try {
                    val text = settingsVm.exportBackup(logins, "${Brand.DISPLAY_NAME} ${BuildConfig.VERSION_NAME}")
                    val stamp = java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm", java.util.Locale.US).format(java.util.Date())
                    val name = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        storage.writeText(top.iptv18.streams.core.data.media.MediaStorage.BACKUP, "solapuri-backup-$stamp.json", "application/json", text)
                    }
                    settingsVm.report("Backup saved to Download/Solapuri/Backup/$name" + if (logins) " (includes logins: keep it private)" else "")
                } catch (e: Exception) {
                    settingsVm.reportError(e)
                }
            }
        }
    }
    val doRestore: () -> Unit = {
        withStorage {
            scope.launch {
                try {
                    val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val uri = storage.newest(top.iptv18.streams.core.data.media.MediaStorage.BACKUP, ".json")
                            ?: throw top.iptv18.streams.core.data.UserFacingException("No backup found in Download/Solapuri/Backup.")
                        storage.readText(uri)
                    }
                    settingsVm.restoreBackup(text)
                } catch (e: Exception) {
                    settingsVm.reportError(e)
                }
            }
        }
    }
    val (inputs, builder) = rememberSettingsTree("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", Brand.WEBSITE, host)

    val stack = remember { mutableStateListOf(SettingsBuilder.ROOT) }
    var choice by remember { mutableStateOf<SetChoice?>(null) }
    var editing by remember { mutableStateOf<SetText?>(null) }
    var confirming by remember { mutableStateOf<SetAction?>(null) }
    // Reorder groups: the row picked up with OK (Up/Down move it, OK drops it).
    var moving by remember { mutableStateOf<String?>(null) }
    val firstFocus = remember { FocusRequester() }
    val page = builder.page(stack.last(), inputs)
    // Settings locked by the parental PIN (Settings › Parental controls › Require PIN to open Settings).
    val locked = inputs.options.requirePinForSettings && inputs.pinSet && !inputs.unlocked

    androidx.activity.compose.BackHandler {
        when {
            moving != null -> moving = null
            choice != null -> choice = null
            stack.size > 1 -> stack.removeAt(stack.lastIndex)
            else -> onClose()
        }
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(stack.size, stack.last(), choice?.id, locked) {
        // Every page opens at its top, so the row that takes the highlight is on screen (otherwise the highlight
        // could fall through to the guide behind Settings).
        listState.scrollToItem(0)
        delay(60)
        runCatching { firstFocus.requestFocus() }
    }
    // Reorder groups: the list follows the group being moved, keeping two rows above and below it in view.
    val movingIndex = moving?.let { id -> page.items.indexOfFirst { it.id == id } } ?: -1
    LaunchedEffect(movingIndex) {
        if (movingIndex < 0) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        val info = listState.layoutInfo
        val row = info.visibleItemsInfo.firstOrNull { it.index == movingIndex }
        if (row == null) {
            listState.scrollToItem((movingIndex - 2).coerceAtLeast(0))
            return@LaunchedEffect
        }
        val upper = info.viewportStartOffset + row.size * 2
        val lower = info.viewportEndOffset - row.size * 2
        val by = when {
            row.offset < upper -> row.offset - upper
            row.offset + row.size > lower -> row.offset + row.size - lower
            else -> 0
        }
        if (by != 0) {
            listState.animateScrollBy(
                by.toFloat(),
                androidx.compose.animation.core.tween(top.iptv18.streams.core.designsystem.StreamsMotion.FAST, easing = top.iptv18.streams.core.designsystem.StreamsMotion.Standard),
            )
        }
    }

    // Settings › Appearance › User interface transparency: 100 = solid panel.
    val panelAlpha = inputs.options.uiOpacity / 100f
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f))) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .width(top.iptv18.streams.core.designsystem.StreamsDimens.TvSettingsPanelWidth)
                .fillMaxHeight()
                .background(extras.surfaces.container.copy(alpha = panelAlpha.coerceAtLeast(0.55f)))
                // The D-pad stays inside the panel (the guide behind it is not focusable while Settings is open).
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                // Slides in from the right when Settings opens.
                .enterAnimation(Unit, fromX = 80.dp, durationMs = 220),
        ) {
            Text(
                choice?.title ?: if (locked) "Settings" else page.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth().padding(start = 28.dp, end = 22.dp, top = 24.dp, bottom = 12.dp),
            )
            val c = choice
            // Pages slide in from the right when opened and from the left when going back.
            val depth = stack.size + if (c != null) 1 else 0
            val lastDepth = remember { intArrayOf(depth) }
            val forward = depth >= lastDepth[0]
            SideEffect { lastDepth[0] = depth }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.enterAnimation(stack.last() + "|" + c?.id, fromX = if (forward) 36.dp else (-36).dp, durationMs = 180),
            ) {
                when {
                    locked -> item {
                        SettingRow("Settings are locked", "Enter the parental PIN", Modifier.focusRequester(firstFocus)) { askUnlock = true }
                    }
                    c != null -> {
                        itemsIndexed(c.options, key = { _, o -> o.first }) { index, (value, label) ->
                            SettingRow(label, null, if (index == 0) Modifier.focusRequester(firstFocus) else Modifier, trailing = { Radio(value == c.selected) }) {
                                c.onPick(value)
                                choice = null
                            }
                        }
                        c.note?.let { note -> item { Text(note, style = MaterialTheme.typography.bodySmall, color = extras.textMuted, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp)) } }
                    }
                    else -> itemsIndexed(page.items, key = { _, it -> page.id + it.id }) { index, item ->
                        // The first row that can take the highlight (a page may start with a switch that is off limits,
                        // like "Enable playlist" for the playlist in use).
                        val focus = if (index == page.items.indexOfFirst { it.takesFocus }) Modifier.focusRequester(firstFocus) else Modifier
                        // Reorder groups: the other rows slide aside as a group moves.
                        val slide = if (item is SetMove) Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null) else Modifier
                        SettingItemRow(item, slide.then(focus), moving, onMoving = { moving = it }, onOpen = { stack.add(it) }, onChoice = { choice = it }, onEdit = { editing = it }, onConfirm = { confirming = it })
                    }
                }
            }
        }
    }

    editing?.let { t -> TextEditDialog(t, onDismiss = { editing = null }) }
    confirming?.let { a ->
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = { androidx.compose.material3.Text(a.title) },
            text = { androidx.compose.material3.Text(a.confirm.orEmpty()) },
            confirmButton = { TextButton(onClick = { confirming = null; a.onClick(); if (a.destructive) stack.removeAt(stack.lastIndex) }) { androidx.compose.material3.Text(if (a.destructive) "Delete" else "OK") } },
            dismissButton = { TextButton(onClick = { confirming = null }) { androidx.compose.material3.Text("Cancel") } },
        )
    }
    if (askBackup) {
        AlertDialog(
            onDismissRequest = { askBackup = false },
            title = { androidx.compose.material3.Text("Back up data") },
            text = { androidx.compose.material3.Text("Saves playlists, favourites, watch positions, locked groups and settings to Download/Solapuri/Backup. The PIN is never included. Logins are stored unencrypted if you include them.") },
            confirmButton = { TextButton(onClick = { askBackup = false; doBackup(true) }) { androidx.compose.material3.Text("With logins") } },
            dismissButton = { TextButton(onClick = { askBackup = false; doBackup(false) }) { androidx.compose.material3.Text("Without logins") } },
        )
    }
    if (askRestore) {
        AlertDialog(
            onDismissRequest = { askRestore = false },
            title = { androidx.compose.material3.Text("Restore data") },
            text = { androidx.compose.material3.Text("Restores the newest backup in Download/Solapuri/Backup. Playlists already on this device are kept.") },
            confirmButton = { TextButton(onClick = { askRestore = false; doRestore() }) { androidx.compose.material3.Text("Restore") } },
            dismissButton = { TextButton(onClick = { askRestore = false }) { androidx.compose.material3.Text("Cancel") } },
        )
    }
    pinMode?.let { mode -> PinSetupDialog(mode, parental, onDismiss = { pinMode = null }) }
    if (askUnlock) PinDialog(title = "Parental controls", onDismiss = { askUnlock = false }, onSubmit = { parental.unlock(it) }, onSuccess = { askUnlock = false })
    accountFor?.let { id -> TvAccountDialog(id) { accountFor = null } }
    if (showLicences) {
        AlertDialog(
            onDismissRequest = { showLicences = false },
            title = { androidx.compose.material3.Text("Open-source licences") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OpenSourceNotices.all.forEach { n -> androidx.compose.material3.Text("${n.name} · ${n.licence}") }
                }
            },
            confirmButton = { TextButton(onClick = { showLicences = false }) { androidx.compose.material3.Text("Close") } },
        )
    }
}

/** Whether the row can take the highlight (headers and rows that are off limits cannot). */
private val SettingItem.takesFocus: Boolean
    get() = when (this) {
        is SetHeader -> false
        is SetLink -> enabled
        is SetToggle -> enabled
        is SetChoice -> enabled
        else -> true
    }

@Composable
private fun SettingItemRow(
    item: SettingItem,
    modifier: Modifier,
    moving: String?,
    onMoving: (String?) -> Unit,
    onOpen: (String) -> Unit,
    onChoice: (SetChoice) -> Unit,
    onEdit: (SetText) -> Unit,
    onConfirm: (SetAction) -> Unit,
) {
    val extras = StreamsThemeExtras.current
    when (item) {
        is SetHeader -> Text(item.text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = extras.accentText, modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 4.dp))
        is SetLink -> SettingRow(item.title, item.subtitle, modifier, enabled = item.enabled, trailing = { Icon(top.iptv18.streams.core.designsystem.StreamsLineIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp)) }) { onOpen(item.target) }
        is SetToggle -> SettingRow(item.title, item.subtitle, modifier, enabled = item.enabled, trailing = { TvSwitch(item.checked) }) { item.onChange(!item.checked) }
        is SetChoice -> SettingRow(item.title, item.selectedLabel, modifier, enabled = item.enabled) { onChoice(item) }
        is SetText -> SettingRow(item.title, item.display ?: if (item.secret) "••••••" else item.value.ifEmpty { item.hint ?: "Not set" }, modifier) { onEdit(item) }
        is SetAction -> SettingRow(item.title, item.subtitle, modifier, danger = item.destructive, accent = item.highlight) { if (item.confirm != null) onConfirm(item) else item.onClick() }
        is SetInfo -> SettingRow(item.title, item.value, modifier) {}
        is SetMove -> {
            val active = moving == item.id
            SettingRow(
                item.title,
                if (active) "▲ ▼ to move · OK to drop" else null,
                modifier.onPreviewKeyEvent { e ->
                    if (!active || e.nativeKeyEvent.action != android.view.KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                    when (e.nativeKeyEvent.keyCode) {
                        android.view.KeyEvent.KEYCODE_DPAD_UP -> { item.onMove(-1); true }
                        android.view.KeyEvent.KEYCODE_DPAD_DOWN -> { item.onMove(1); true }
                        else -> false
                    }
                },
                accent = active,
                trailing = { Text("⇅", color = extras.textMuted) },
            ) { onMoving(if (active) null else item.id) }
        }
    }
}

/** One settings row: title, small grey value under it, optional control on the right; brand fill when focused. */
@Composable
private fun SettingRow(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    accent: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    TvRowSurface(
        onClick = onClick,
        enabled = enabled,
        // The fill follows the row's content: one-line rows get a snug highlight, two-line rows grow with the text.
        modifier = modifier.fillMaxWidth().padding(horizontal = 14.dp),
        colors = tvRowColors(selected = accent, content = if (danger) StreamsThemeExtras.current.live else StreamsThemeExtras.current.text),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = androidx.tv.material3.LocalContentColor.current.copy(alpha = 0.7f), maxLines = 3, overflow = TextOverflow.Ellipsis) }
            }
            trailing?.let {
                Spacer(Modifier.width(10.dp))
                it()
            }
        }
    }
}

@Composable
private fun Radio(on: Boolean) {
    val extras = StreamsThemeExtras.current
    // Ring and dot follow the row colour, so they stay visible on the focused (primary) fill.
    val content = androidx.tv.material3.LocalContentColor.current
    val ring = if (on) (if (content == TvFocusText) content else extras.primary) else content.copy(alpha = 0.6f)
    Box(Modifier.size(20.dp).border(1.75.dp, ring, CircleShape), contentAlignment = Alignment.Center) {
        if (on) Box(Modifier.size(10.dp).clip(CircleShape).background(ring))
    }
}

/** Edit box for a text setting; the keyboard opens on OK in the field. */
@Composable
private fun TextEditDialog(item: SetText, onDismiss: () -> Unit) {
    var value by remember(item.id) { mutableStateOf(if (item.secret) "" else item.value) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { androidx.compose.material3.Text(item.title) },
        text = {
            TvEditable(Modifier.fillMaxWidth()) { m ->
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    placeholder = { item.hint?.let { androidx.compose.material3.Text(it) } },
                    visualTransformation = if (item.secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                    modifier = m.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { item.onSave(value.trim()); onDismiss() }) { androidx.compose.material3.Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { androidx.compose.material3.Text("Cancel") } },
    )
}

/** Account information of a playlist (connections, expiry, status), asked from the server. */
@Composable
private fun TvAccountDialog(playlistId: Long, onDismiss: () -> Unit) {
    val vm = graphViewModel(key = "account-$playlistId") { AccountViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(playlistId) { vm.load(playlistId) }
    val info = state.info
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { androidx.compose.material3.Text(info?.name ?: "Account") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                when {
                    state.loading -> androidx.compose.material3.Text("Loading…")
                    info == null -> androidx.compose.material3.Text(state.error ?: "No details.")
                    else -> {
                        androidx.compose.material3.Text("${info.type} · ${info.server}")
                        info.username?.let { androidx.compose.material3.Text("User: $it") }
                        info.status?.let { androidx.compose.material3.Text("Status: $it") }
                        info.expiresAtMs?.let { androidx.compose.material3.Text("Expires: ${Texts.date(it)}") }
                        val conn = when {
                            info.activeConnections != null && info.maxConnections != null -> "${info.activeConnections} / ${info.maxConnections} in use"
                            info.maxConnections != null -> "${info.maxConnections} allowed"
                            else -> null
                        }
                        conn?.let { androidx.compose.material3.Text("Connections: $it") }
                        info.error?.let { androidx.compose.material3.Text(it) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { androidx.compose.material3.Text("Close") } },
    )
}
