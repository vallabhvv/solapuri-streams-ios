package top.iptv18.streams.mobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import top.iptv18.streams.core.designsystem.StreamsThemeExtras

/**
 * Shown in place of a locked category's content: message and "Enter PIN" centred together, so the button is
 * never pushed below the visible area. (PIN dialogs live in feature:catalog.)
 */
@Composable
fun LockedContent(onUnlock: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Text("🔒 This category is locked", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            "Enter the parental PIN to view it.",
            style = MaterialTheme.typography.bodyMedium,
            color = StreamsThemeExtras.current.textSecondary,
            textAlign = TextAlign.Center,
        )
        GradientButton("Enter PIN", onClick = onUnlock, modifier = Modifier.padding(top = 16.dp).widthIn(max = 360.dp).fillMaxWidth())
    }
}
