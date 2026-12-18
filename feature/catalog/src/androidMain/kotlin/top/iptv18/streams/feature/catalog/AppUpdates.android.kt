package top.iptv18.streams.feature.catalog

import androidx.compose.runtime.Composable

@Composable
actual fun rememberAppUpdates(): AppUpdates = graphViewModel(key = "update") { UpdateViewModel(it) }