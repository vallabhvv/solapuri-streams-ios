package top.iptv18.streams.mobile.ui

import top.iptv18.streams.brand.Brand
import top.iptv18.streams.brand.logoRes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.feature.catalog.RootState
import top.iptv18.streams.feature.catalog.RootViewModel
import top.iptv18.streams.feature.catalog.graphViewModel

@Composable
fun MobileRoot() {
    val root = graphViewModel { RootViewModel(it) }
    val state by root.state.collectAsStateWithLifecycle()
    val background = StreamsThemeExtras.current.surfaces.background

    // Start animation with the logo, name and tagline (each opening of the app; it also covers the loading).
    var intro by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(top.iptv18.streams.feature.catalog.BrandIntro.takePending()) }

    Box(Modifier.fillMaxSize().background(background)) {
        when (val s = state) {
            RootState.Loading -> if (!intro) CircularProgressIndicator(Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.primary)
            RootState.NoPlaylists -> OnboardingScreen(firstRun = true, onDone = {}, onCancel = null)
            is RootState.Ready -> MainNavigation(
                s, root,
                updateBubble = { UpdateBubble(it) },
                reminderPopups = { onWatch -> top.iptv18.streams.core.player.ReminderPopupHost(onWatch = onWatch) },
            )
        }
        if (intro) {
            top.iptv18.streams.feature.catalog.BrandIntro(
                logoImage = androidx.compose.ui.res.painterResource(Brand.logoRes),
                name = top.iptv18.streams.brand.Brand.DISPLAY_NAME,
                tagline = top.iptv18.streams.brand.Brand.TAGLINE,
                tv = false,
                onContentGone = { 0L },
                onFinished = { intro = false },
            )
        }
    }
}
