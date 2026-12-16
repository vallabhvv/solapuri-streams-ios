package top.iptv18.streams.mobile.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.iptv18.streams.brand.Brand
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.SyncState
import top.iptv18.streams.feature.catalog.OnboardingMode
import top.iptv18.streams.feature.catalog.OnboardingViewModel
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.graphViewModel

@Composable
fun OnboardingScreen(firstRun: Boolean, onDone: () -> Unit, onCancel: (() -> Unit)?) {
    val vm = graphViewModel(key = "onboarding") { OnboardingViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()
    val extras = StreamsThemeExtras.current
    val context = LocalContext.current

    LaunchedEffect(firstRun) {
        // Shown again after all playlists were removed: start from an empty form.
        if (firstRun && vm.state.value.addedPlaylistId != null) vm.reset()
    }
    LaunchedEffect(s.finished) { if (s.finished) onDone() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
            vm.setFile(uri, name)
        }
    }

    // No Surface behind this screen, so text would default to black: use the theme's light text colour.
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(Brand.logoRes), contentDescription = null, modifier = Modifier.size(56.dp))
                Spacer(Modifier.size(12.dp))
                Column {
                    Text(Brand.DISPLAY_NAME, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        if (firstRun) "Add your playlist to start watching" else "Add another playlist",
                        style = MaterialTheme.typography.bodyMedium,
                        color = extras.textSecondary,
                    )
                }
            }

            val modes = listOf(OnboardingMode.XTREAM to "Xtream", OnboardingMode.STALKER to "Stalker", OnboardingMode.M3U_URL to "M3U link", OnboardingMode.M3U_FILE to "M3U file")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                modes.forEachIndexed { index, (mode, label) ->
                    SegmentedButton(
                        selected = s.mode == mode,
                        onClick = { vm.setMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                        enabled = !s.busy,
                    ) { Text(label, maxLines = 1) }
                }
            }

            OutlinedTextField(
                value = s.name, onValueChange = vm::setName, enabled = !s.busy, singleLine = true,
                label = { Text("Name (optional)") }, modifier = Modifier.fillMaxWidth(),
            )
            when (s.mode) {
                OnboardingMode.XTREAM -> {
                    OutlinedTextField(
                        value = s.server, onValueChange = vm::setServer, enabled = !s.busy, singleLine = true,
                        label = { Text("Server address") }, placeholder = { Text("http://example.com:8080") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = s.username, onValueChange = vm::setUsername, enabled = !s.busy, singleLine = true,
                        label = { Text("Username") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val passwordState = rememberTextFieldState(s.password)
                    LaunchedEffect(passwordState) {
                        snapshotFlow { passwordState.text.toString() }.collect { vm.setPassword(it) }
                    }
                    OutlinedSecureTextField(
                        state = passwordState, enabled = !s.busy,
                        label = { Text("Password") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OnboardingMode.M3U_URL -> OutlinedTextField(
                    value = s.m3uUrl, onValueChange = vm::setM3uUrl, enabled = !s.busy,
                    label = { Text("Playlist URL (.m3u / .m3u8)") }, placeholder = { Text("https://example.com/playlist.m3u") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(), maxLines = 3,
                )
                OnboardingMode.STALKER -> {
                    OutlinedTextField(
                        value = s.portal, onValueChange = vm::setPortal, enabled = !s.busy, singleLine = true,
                        label = { Text("Server address") }, placeholder = { Text("http://example.com:8080/c/") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = s.mac, onValueChange = vm::setMac, enabled = !s.busy, singleLine = true,
                        label = { Text("MAC address") }, placeholder = { Text("00:1A:79:12:34:56") },
                        supportingText = { Text("The MAC address your provider registered for your subscription.") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // Optional login fields, folded away: most MAC portals need only the address and MAC.
                    var more by rememberSaveable {
                        mutableStateOf(listOf(s.stalkerLogin, s.stalkerPassword, s.serial, s.deviceId, s.deviceId2).any { it.isNotBlank() })
                    }
                    TextButton(onClick = { more = !more }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text(if (more) "Hide optional fields  ▴" else "Username, password, device IDs (optional)  ▾")
                    }
                    AnimatedVisibility(visible = more) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                SmallField("Username", s.stalkerLogin, vm::setStalkerLogin, !s.busy, Modifier.weight(1f))
                                SmallField("Password", s.stalkerPassword, vm::setStalkerPassword, !s.busy, Modifier.weight(1f), secret = true)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                SmallField("Device ID", s.deviceId, vm::setDeviceId, !s.busy, Modifier.weight(1f))
                                SmallField("Device ID 2", s.deviceId2, vm::setDeviceId2, !s.busy, Modifier.weight(1f))
                            }
                            SmallField("Serial number", s.serial, vm::setSerial, !s.busy, Modifier.fillMaxWidth(), last = true)
                        }
                    }
                }
                OnboardingMode.M3U_FILE -> OutlinedButton(
                    onClick = { picker.launch(arrayOf("*/*")) }, enabled = !s.busy, modifier = Modifier.fillMaxWidth(),
                ) { Text(s.fileName ?: "Choose an .m3u file") }
            }

            run {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CheckLine("Include TV channels", s.includeLive, !s.busy) { vm.setIncludeLive(it) }
                    CheckLine("Include VOD", s.includeVod, !s.busy) { vm.setIncludeVod(it) }
                }
            }

            if (s.usesHttp) {
                Text(
                    "This address uses http://, so your login and viewing are not encrypted in transit. Use https:// if your provider supports it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extras.textMuted,
                )
            }
            s.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            s.info?.let { Text(it, color = extras.focusRing, style = MaterialTheme.typography.bodyMedium) }

            when (val sync = s.sync) {
                is SyncState.Running -> {
                    Text(Texts.sync(sync), style = MaterialTheme.typography.bodyMedium, color = extras.textSecondary)
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = extras.focusRing, trackColor = extras.surfaces.containerHigh)
                }
                is SyncState.Failed -> {
                    Text(Texts.sync(sync), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    GradientButton("Try the import again", onClick = vm::retrySync, modifier = Modifier.fillMaxWidth())
                }
                else -> Unit
            }

            if (s.addedPlaylistId == null) {
                GradientButton(
                    text = if (s.busy) "Checking…" else "Add playlist",
                    onClick = vm::submit,
                    enabled = s.canSubmit,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (onCancel != null && s.addedPlaylistId == null) {
                TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Cancel") }
            }
            Spacer(Modifier.height(8.dp))
            val promo = buildAnnotatedString {
                append("For best IPTV experience check out ")
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "website",
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = extras.accentText,
                                fontWeight = FontWeight.Medium,
                                textDecoration = TextDecoration.Underline,
                            ),
                        ),
                    ) { top.iptv18.streams.feature.catalog.openWebsite(context, Brand.WEBSITE) },
                ) {
                    append(Brand.WEBSITE)
                }
            }
            Text(
                text = promo,
                style = MaterialTheme.typography.bodySmall,
                color = extras.textMuted,
            )
        }
    }
    }
}

@Composable
private fun SmallField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean,
    modifier: Modifier,
    secret: Boolean = false,
    last: Boolean = false,
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, enabled = enabled, singleLine = true,
        label = { Text(label, maxLines = 1) },
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (secret) KeyboardType.Password else KeyboardType.Ascii,
            imeAction = if (last) ImeAction.Done else ImeAction.Next,
            autoCorrectEnabled = false,
        ),
        modifier = modifier,
    )
}

@Composable
private fun CheckLine(text: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.size(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}