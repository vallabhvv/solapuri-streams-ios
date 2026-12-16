package top.iptv18.streams.tv.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import android.view.KeyEvent
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import top.iptv18.streams.brand.Brand
import top.iptv18.streams.core.data.update.AppRelease
import top.iptv18.streams.core.data.update.UpdateState
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.UpdateViewModel
import top.iptv18.streams.feature.catalog.graphViewModel
import top.iptv18.streams.tv.BuildConfig

private val UpdateState.release: AppRelease?
    get() = when (this) {
        is UpdateState.Available -> release
        is UpdateState.Downloading -> release
        is UpdateState.NeedsPermission -> release
        is UpdateState.Installing -> release
        is UpdateState.Failed -> release
        else -> null
    }

private fun UpdateState.percent(): String = (this as? UpdateState.Downloading)?.progress?.let { " ${(it * 100).toInt()}%" } ?: ""

/**
 * Floating "Update available" bubble on the TV dashboard (direct builds). It is focusable: move down/right with the
 * remote and press OK to update; the × next to it hides it until the next app start.
 */
@Composable
internal fun TvUpdateBubble(modifier: Modifier = Modifier) {
    val vm = graphViewModel(key = "update") { UpdateViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val dismissed by vm.bubbleDismissed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val extras = StreamsThemeExtras.current
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.checkIfDue()
        vm.resumeIfPermitted()
        resumes++
    }
    // TV apps can stay open for days on the guide: look for updates again every half hour while shown.
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30 * 60_000L)
            vm.checkIfDue()
        }
    }
    val s = state
    val release = if (s is UpdateState.Failed) null else s.release
    val visible = release != null && !dismissed

    // When the bubble appears (after the start animation), "Update" takes the highlight first, once per opening of
    // the app; Up, Left or Back then return to the screen.
    val updateFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val introShowing by top.iptv18.streams.feature.catalog.BrandIntro.showing.collectAsStateWithLifecycle()
    var highlighted by rememberSaveable { mutableStateOf(false) }
    var hasFocus by remember { mutableStateOf(false) }
    val leftByUser = remember { booleanArrayOf(false) }
    LaunchedEffect(visible, introShowing, resumes) {
        if (!visible || introShowing || highlighted) return@LaunchedEffect
        // After the screen has placed its own highlight (for example the guide on its channel).
        delay(900)
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        if (!runCatching { updateFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        highlighted = true
        // A screen still loading may take the highlight back: give it to the bubble once more.
        delay(1_200)
        if (!hasFocus && !leftByUser[0]) runCatching { updateFocus.requestFocus() }
    }
    val leave: () -> Unit = {
        leftByUser[0] = true
        if (!focusManager.moveFocus(FocusDirection.Up) && !focusManager.moveFocus(FocusDirection.Left)) focusManager.clearFocus()
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(300)) + slideInVertically(tween(420)) { it },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(260)) { it },
        modifier = modifier,
    ) {
        val pill = RoundedCornerShape(50)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .onFocusChanged { hasFocus = it.hasFocus }
                .onPreviewKeyEvent { e ->
                    val k = e.nativeKeyEvent
                    when (k.keyCode) {
                        // Back on the bubble returns to the screen (it does not close the app or open the menu).
                        KeyEvent.KEYCODE_BACK -> {
                            if (k.action == KeyEvent.ACTION_UP) leave()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            leftByUser[0] = true
                            false
                        }
                        else -> false
                    }
                },
        ) {
            Surface(
                onClick = { if (s is UpdateState.Available || s is UpdateState.NeedsPermission) release?.let { vm.update(context, it) } },
                modifier = Modifier
                    .focusRequester(updateFocus)
                    .onKeyEvent { e ->
                        // Up and Left leave the bubble for the screen (Right goes to ×).
                        val k = e.nativeKeyEvent
                        if (k.action == KeyEvent.ACTION_DOWN && (k.keyCode == KeyEvent.KEYCODE_DPAD_UP || k.keyCode == KeyEvent.KEYCODE_DPAD_LEFT)) {
                            leave()
                            true
                        } else {
                            false
                        }
                    },
                shape = ClickableSurfaceDefaults.shape(pill),
                colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
                border = ClickableSurfaceDefaults.border(
                    border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)), shape = pill),
                    focusedBorder = Border(BorderStroke(3.dp, extras.focusRing), shape = pill),
                ),
                glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(elevationColor = extras.glow, elevation = 16.dp)),
            ) {
                Row(
                    Modifier.background(extras.accentGradient).padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (s) {
                        is UpdateState.Downloading -> CircularProgressIndicator(progress = { s.progress ?: 0f }, modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White, trackColor = Color.White.copy(alpha = 0.3f))
                        is UpdateState.Installing -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                        else -> Box(Modifier.size(9.dp).clip(CircleShape).background(Color.White))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            when (s) {
                                is UpdateState.Downloading -> "Downloading update…${s.percent()}"
                                is UpdateState.Installing -> "Installing update…"
                                is UpdateState.NeedsPermission -> "Allow installs, then press OK"
                                else -> "Update available · press OK"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                        release?.let { Text("Version ${it.versionName}", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f)) }
                    }
                }
            }
            Surface(
                onClick = vm::dismissBubble,
                shape = ClickableSurfaceDefaults.shape(CircleShape),
                colors = ClickableSurfaceDefaults.colors(containerColor = Color.Black.copy(alpha = 0.45f), focusedContainerColor = extras.surfaces.containerHigh),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
                border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, extras.focusRing), shape = CircleShape)),
                modifier = Modifier.size(36.dp),
            ) {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Close, contentDescription = "Hide", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
