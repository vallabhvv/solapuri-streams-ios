package top.iptv18.streams.mobile.ui

import top.iptv18.streams.core.data.nowMs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.data.AccountInfo
import top.iptv18.streams.feature.catalog.AccountViewModel
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.sharedViewModel

/**
 * Account information of a playlist: connections in use, status, expiry, server, user name and the password
 * (hidden until the eye is pressed). Asks the server when opened; the refresh button asks again.
 */
@Composable
fun AccountDialog(playlistId: Long, onDismiss: () -> Unit) {
    val vm = sharedViewModel("account-$playlistId") { AccountViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(playlistId) { vm.load(playlistId) }
    val extras = StreamsThemeExtras.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Account", modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.load(playlistId) }, enabled = !state.loading) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when {
                    state.loading && state.info == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Asking the server…", color = extras.textSecondary)
                    }
                    state.info != null -> AccountRows(state.info!!)
                    else -> Text(state.error ?: "Account details are not available.", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun AccountRows(info: AccountInfo) {
    val extras = StreamsThemeExtras.current
    var showPassword by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        info.error?.let {
            Text("$it Showing the details from the last update.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (info.activeConnections != null || info.maxConnections != null) {
            // Some providers send only the limit, not how many are in use right now.
            val text = when {
                info.activeConnections != null && info.maxConnections != null -> "${info.activeConnections} / ${info.maxConnections} in use"
                info.activeConnections != null -> "${info.activeConnections} in use"
                else -> "${info.maxConnections} allowed"
            }
            Field("Connections", text, emphasis = true)
        }
        info.status?.let { Field("Status", it + if (info.isTrial == true) " · trial" else "") }
        info.expiresAtMs?.let { Field("Expires", Texts.date(it) + daysLeft(it)) } ?: if (info.type == "Xtream Codes") Field("Expires", "Never (unlimited)") else Unit
        HorizontalDivider(color = extras.surfaces.containerHigh)
        Field("Playlist", info.name)
        Field("Type", info.type)
        Field(if (info.type == "Xtream Codes") "Server" else "Source", info.server, mono = true)
        info.username?.let { Field("Username", it, mono = true) }
        info.password?.let { pass ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Password", style = MaterialTheme.typography.labelMedium, color = extras.textSecondary)
                    Text(
                        if (showPassword) pass else "•".repeat(pass.length.coerceIn(6, 12)),
                        style = MaterialTheme.typography.bodyLarge,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(if (showPassword) EyeOff else Eye, contentDescription = if (showPassword) "Hide password" else "Show password")
                }
            }
        }
        HorizontalDivider(color = extras.surfaces.containerHigh)
        info.createdAtMs?.let { Field("Created", Texts.date(it)) }
        if (info.formats.isNotEmpty()) Field("Allowed formats", info.formats.joinToString(", ") { it.uppercase() })
        info.timezone?.let { Field("Server time zone", it + (info.serverTime?.let { t -> " · $t" } ?: "")) }
        info.lastSyncedAtMs?.let { Field("Last updated", Texts.dateTime(it)) }
    }
}

private fun daysLeft(expiresAtMs: Long): String {
    val days = ((expiresAtMs - nowMs()) / 86_400_000L)
    return when {
        days < 0 -> " · expired"
        days == 0L -> " · ends today"
        else -> " · $days days left"
    }
}

@Composable
private fun Field(label: String, value: String, mono: Boolean = false, emphasis: Boolean = false) {
    val extras = StreamsThemeExtras.current
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = extras.textSecondary)
        Text(
            value,
            style = if (emphasis) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            fontWeight = if (emphasis) FontWeight.SemiBold else FontWeight.Normal,
            fontFamily = if (mono) FontFamily.Monospace else null,
        )
    }
}

private val Eye: ImageVector by lazy {
    ImageVector.Builder("Eye", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.White), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(2.5f, 12f); curveTo(5f, 7f, 8.5f, 5f, 12f, 5f); curveTo(15.5f, 5f, 19f, 7f, 21.5f, 12f)
            curveTo(19f, 17f, 15.5f, 19f, 12f, 19f); curveTo(8.5f, 19f, 5f, 17f, 2.5f, 12f); close()
        }
        path(fill = null, stroke = SolidColor(Color.White), strokeLineWidth = 1.8f) {
            moveTo(9f, 12f); arcToRelative(3f, 3f, 0f, true, true, 6f, 0f); arcToRelative(3f, 3f, 0f, true, true, -6f, 0f); close()
        }
    }.build()
}

private val EyeOff: ImageVector by lazy {
    ImageVector.Builder("EyeOff", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.White), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(2.5f, 12f); curveTo(5f, 7f, 8.5f, 5f, 12f, 5f); curveTo(15.5f, 5f, 19f, 7f, 21.5f, 12f)
            curveTo(19f, 17f, 15.5f, 19f, 12f, 19f); curveTo(8.5f, 19f, 5f, 17f, 2.5f, 12f); close()
            moveTo(4f, 4f); lineTo(20f, 20f)
        }
    }.build()
}
