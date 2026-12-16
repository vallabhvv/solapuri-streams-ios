package top.iptv18.streams.mobile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.feature.catalog.ParentalViewModel
import top.iptv18.streams.feature.catalog.graphViewModel

/** Choose which categories are hidden behind the PIN (opened only when unlocked). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParentalCategoriesScreen(onBack: () -> Unit) {
    val vm = graphViewModel { ParentalViewModel(it) }
    val categories by vm.categories.collectAsStateWithLifecycle()
    val unlocked by vm.unlocked.collectAsStateWithLifecycle()
    val pinSet by vm.pinSet.collectAsStateWithLifecycle()
    val extras = StreamsThemeExtras.current

    Scaffold(
        containerColor = extras.surfaces.background,
        topBar = {
            TopAppBar(
                title = { Text("Locked categories") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = extras.surfaces.background),
            )
        },
    ) { padding ->
        if (pinSet && !unlocked) {
            Column(Modifier.padding(padding)) { EmptyMessage("Locked", "Go back and enter the PIN first.") }
            return@Scaffold
        }
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
            item {
                Text(
                    "Locked categories are hidden everywhere (lists, favourites, search, guide, channel zapping) until the PIN is entered.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extras.textSecondary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            items(categories, key = { it.kind.name + ":" + it.id }) { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${kindLabel(c.kind)} · ${c.name}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = c.locked, onCheckedChange = { vm.toggle(c) })
                }
            }
        }
    }
}

internal fun kindLabel(kind: ContentKind) = when (kind) {
    ContentKind.LIVE -> "Live"
    ContentKind.MOVIE -> "Movies"
    else -> "Series"
}
