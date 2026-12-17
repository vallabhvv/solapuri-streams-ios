package top.iptv18.streams.tv.ui

import top.iptv18.streams.brand.Brand
import top.iptv18.streams.brand.logoRes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.SyncState
import top.iptv18.streams.feature.catalog.OnboardingMode
import top.iptv18.streams.feature.catalog.OnboardingViewModel
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.graphViewModel

/**
 * TV add-playlist screen: a compact header with the playlist types, then the fields in two columns
 * (Xtream Codes, Stalker portal, M3U link or M3U file; files are browsed in the app, see [TvFileChooser]).
 */
@Composable
fun TvOnboardingScreen(firstRun: Boolean, onDone: () -> Unit, onCancel: (() -> Unit)?) {
    val vm = graphViewModel(key = "onboarding") { OnboardingViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()
    val extras = StreamsThemeExtras.current
    val context = LocalContext.current

    LaunchedEffect(firstRun) { if (firstRun && vm.state.value.addedPlaylistId != null) vm.reset() }
    LaunchedEffect(s.finished) { if (s.finished) onDone() }

    val enabled = !s.busy && s.addedPlaylistId == null
    var choosing by remember { mutableStateOf(false) }
    val tabFocus = remember { FocusRequester() }
    val fileFocus = remember { FocusRequester() }
    // The remote starts on the selected playlist type; after the file browser closes it returns to the file button.
    LaunchedEffect(Unit) { delay(120); runCatching { tabFocus.requestFocus() } }
    LaunchedEffect(choosing) { if (!choosing && s.mode == OnboardingMode.M3U_FILE) { delay(80); runCatching { fileFocus.requestFocus() } } }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 760.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 40.dp, vertical = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Header: brand mark, title, playlist type.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(Brand.logoRes), contentDescription = null, modifier = Modifier.size(40.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Add playlist", style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (firstRun) "Sign in with your provider's details to start watching." else "Add another playlist from your provider.",
                        style = MaterialTheme.typography.bodySmall, color = extras.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)) {
                listOf(
                    OnboardingMode.XTREAM to "Xtream Codes", OnboardingMode.STALKER to "Stalker portal",
                    OnboardingMode.M3U_URL to "M3U link", OnboardingMode.M3U_FILE to "M3U file",
                ).forEach { (mode, label) ->
                    ModeTab(label, s.mode == mode, if (s.mode == mode) Modifier.focusRequester(tabFocus) else Modifier) { vm.setMode(mode) }
                }
            }

            when (s.mode) {
                OnboardingMode.STALKER -> {
                    FieldRow(
                        { CompactField("Server address", s.portal, vm::setPortal, enabled, "http://example.com:8080/c/", keyboard = KeyboardType.Uri) },
                        { CompactField("MAC address", s.mac, vm::setMac, enabled, "00:1A:79:12:34:56", keyboard = KeyboardType.Ascii) },
                    )
                    FieldRow(
                        { CompactField("Username (optional)", s.stalkerLogin, vm::setStalkerLogin, enabled) },
                        { CompactField("Password (optional)", s.stalkerPassword, vm::setStalkerPassword, enabled, secret = true) },
                    )
                    FieldRow(
                        { CompactField("Device ID (optional)", s.deviceId, vm::setDeviceId, enabled, keyboard = KeyboardType.Ascii) },
                        { CompactField("Device ID 2 (optional)", s.deviceId2, vm::setDeviceId2, enabled, keyboard = KeyboardType.Ascii) },
                    )
                    FieldRow(
                        { CompactField("Serial number (optional)", s.serial, vm::setSerial, enabled, keyboard = KeyboardType.Ascii) },
                        { CompactField("Playlist name (optional)", s.name, vm::setName, enabled, "My portal", last = true) },
                    )
                }
                OnboardingMode.M3U_FILE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Playlist file", style = MaterialTheme.typography.labelMedium, color = extras.textSecondary, modifier = Modifier.padding(start = 2.dp))
                        Button(
                            onClick = { choosing = true },
                            enabled = enabled,
                            colors = tvButtonColors(),
                            shape = ButtonDefaults.shape(FieldShape),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            scale = ButtonDefaults.scale(focusedScale = 1.02f),
                            border = ButtonDefaults.border(focusedBorder = Border(BorderStroke(2.dp, extras.focusRing))),
                            modifier = Modifier.fillMaxWidth().focusRequester(fileFocus),
                        ) {
                            Text(s.fileName ?: "Choose an .m3u file…", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(if (s.fileName == null) "Browse" else "Change", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    CompactField("Playlist name (optional)", s.name, vm::setName, enabled, "My playlist", last = true)
                }
                OnboardingMode.M3U_URL -> {
                    CompactField("Playlist URL", s.m3uUrl, vm::setM3uUrl, enabled, "http://…/playlist.m3u", keyboard = KeyboardType.Uri)
                    CompactField("Playlist name (optional)", s.name, vm::setName, enabled, "My playlist", last = true)
                }
                else -> {
                    CompactField("Server address", s.server, vm::setServer, enabled, "http://host:port", keyboard = KeyboardType.Uri)
                    FieldRow(
                        { CompactField("Username", s.username, vm::setUsername, enabled) },
                        { CompactField("Password", s.password, vm::setPassword, enabled, secret = true) },
                    )
                    CompactField("Playlist name (optional)", s.name, vm::setName, enabled, "My playlist", last = true)
                }
            }

            run {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 2.dp)) {
                    CheckTile("Include TV channels", s.includeLive, enabled) { vm.setIncludeLive(!s.includeLive) }
                    CheckTile("Include VOD", s.includeVod, enabled) { vm.setIncludeVod(!s.includeVod) }
                }
            }

            if (s.mode == OnboardingMode.STALKER) {
                Hint("Use the MAC address your provider registered. Leave the optional fields empty unless your provider gave them to you.")
            }
            if (s.usesHttp) Hint("This address uses http://, so your details are not encrypted in transit.")
            s.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            s.info?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = extras.focusRing) }
            when (val sync = s.sync) {
                is SyncState.Running -> {
                    Text(Texts.sync(sync), style = MaterialTheme.typography.bodyMedium, color = extras.textSecondary)
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = extras.focusRing)
                }
                is SyncState.Failed -> {
                    Text(Texts.sync(sync), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    Button(onClick = vm::retrySync, colors = tvButtonColors()) { Text("Try the import again") }
                }
                else -> Unit
            }
            if (s.addedPlaylistId == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Button(onClick = vm::submit, enabled = s.canSubmit, colors = tvButtonColors()) {
                        Text(if (s.busy) "Checking…" else "Add playlist")
                    }
                    if (onCancel != null) OutlinedButton(onClick = onCancel) { Text("Cancel") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "For best IPTV experience check out ",
                    style = MaterialTheme.typography.labelSmall,
                    color = extras.textMuted,
                )
                TvRowSurface(
                    onClick = { top.iptv18.streams.feature.catalog.openWebsite(context, Brand.WEBSITE) },
                    colors = tvRowColors(content = extras.accentText),
                ) {
                    Text(
                        Brand.WEBSITE,
                        style = MaterialTheme.typography.labelSmall.copy(textDecoration = TextDecoration.Underline),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
        if (choosing) {
            TvFileChooser(onPicked = { uri, name -> vm.setFile(uri, name); choosing = false }, onDismiss = { choosing = false })
        }
    }
}

private val FieldShape = RoundedCornerShape(8.dp)

@Composable
private fun FieldRow(left: @Composable () -> Unit, right: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.weight(1f)) { left() }
        Box(Modifier.weight(1f)) { right() }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = StreamsThemeExtras.current.textMuted)
}

/** Playlist type tab: a small pill; the selected one is filled. */
@Composable
private fun ModeTab(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val extras = StreamsThemeExtras.current
    val colors = if (selected) {
        ButtonDefaults.colors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            focusedContainerColor = MaterialTheme.colorScheme.primary,
            focusedContentColor = MaterialTheme.colorScheme.onPrimary,
        )
    } else {
        // Only the selected type is filled; a focused other type is lighter with the ring.
        ButtonDefaults.colors(
            containerColor = extras.surfaces.containerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            focusedContainerColor = Color.White.copy(alpha = 0.18f),
            focusedContentColor = Color.White,
        )
    }
    Button(
        onClick = onClick,
        modifier = modifier,
        colors = colors,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        scale = ButtonDefaults.scale(focusedScale = 1.04f),
        border = ButtonDefaults.border(focusedBorder = Border(BorderStroke(2.dp, extras.focusRing))),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

/** A checkbox the remote can reach: the whole tile toggles on OK. */
@Composable
private fun CheckTile(text: String, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val extras = StreamsThemeExtras.current
    Button(
        onClick = onToggle,
        enabled = enabled,
        colors = tvButtonColors(),
        contentPadding = PaddingValues(start = 8.dp, end = 14.dp, top = 2.dp, bottom = 2.dp),
        scale = ButtonDefaults.scale(focusedScale = 1.03f),
        border = ButtonDefaults.border(focusedBorder = Border(BorderStroke(2.dp, extras.focusRing))),
    ) {
        val c = LocalContentColor.current
        Checkbox(
            checked = checked, onCheckedChange = null,
            colors = CheckboxDefaults.colors(
                checkedColor = c, uncheckedColor = c.copy(alpha = 0.7f),
                checkmarkColor = if (c.luminance() > 0.5f) Color.Black else Color.White,
            ),
            modifier = Modifier.size(32.dp),
        )
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * A compact field: small caption above a 44dp box. The remote highlight (from [TvEditable]) has the box's shape;
 * the keyboard opens on OK. [secret] hides the text.
 */
@Composable
private fun CompactField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean,
    placeholder: String? = null,
    secret: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    last: Boolean = false,
) {
    val extras = StreamsThemeExtras.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = extras.textSecondary, modifier = Modifier.padding(start = 2.dp))
        TvEditable(Modifier.fillMaxWidth(), shape = FieldShape) { fieldModifier ->
            val interaction = remember { MutableInteractionSource() }
            val typing by interaction.collectIsFocusedAsState()
            val textColor = MaterialTheme.colorScheme.onSurface
            BasicTextField(
                value = value,
                onValueChange = onChange,
                enabled = enabled,
                singleLine = true,
                interactionSource = interaction,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = if (enabled) textColor else textColor.copy(alpha = 0.5f)),
                cursorBrush = SolidColor(extras.focusRing),
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (secret) KeyboardType.Password else keyboard,
                    imeAction = if (last) ImeAction.Done else ImeAction.Next,
                    autoCorrectEnabled = false,
                ),
                modifier = fieldModifier.fillMaxWidth(),
                decorationBox = { inner ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .background(extras.surfaces.containerLow, FieldShape)
                            .border(1.dp, if (typing) extras.focusRing else Color.White.copy(alpha = 0.14f), FieldShape)
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = extras.textMuted, maxLines = 1)
                        }
                        inner()
                    }
                },
            )
        }
    }
}
