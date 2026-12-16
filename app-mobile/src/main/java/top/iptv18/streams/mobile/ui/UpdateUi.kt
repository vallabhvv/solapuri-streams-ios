package top.iptv18.streams.mobile.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.iptv18.streams.brand.Brand
import top.iptv18.streams.core.data.update.UpdateState
import top.iptv18.streams.core.designsystem.StreamsMotion
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.feature.catalog.Texts
import top.iptv18.streams.feature.catalog.UpdateViewModel
import top.iptv18.streams.feature.catalog.graphViewModel
import top.iptv18.streams.mobile.BuildConfig

/**
 * Small floating "Update available" bubble on the home screen (direct builds). Tap to update; it shows the
 * download progress; × hides it until the next app start.
 */
@Composable
internal fun UpdateBubble(modifier: Modifier = Modifier) {
    val vm = graphViewModel(key = "update") { UpdateViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val dismissed by vm.bubbleDismissed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val extras = StreamsThemeExtras.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.checkIfDue()
        vm.resumeIfPermitted()
    }
    val release = when (val s = state) {
        is UpdateState.Available -> s.release
        is UpdateState.Downloading -> s.release
        is UpdateState.NeedsPermission -> s.release
        is UpdateState.Installing -> s.release
        else -> null
    }
    AnimatedVisibility(
        visible = release != null && !dismissed,
        enter = fadeIn(tween(300)) + slideInVertically(tween(420, easing = StreamsMotion.Standard)) { it } + scaleIn(tween(420), initialScale = 0.9f),
        exit = fadeOut(tween(200)) + slideOutVertically(tween(260)) { it },
        modifier = modifier,
    ) {
        // A gentle "breathing" glow so the bubble is noticed without being loud.
        val pulse by rememberInfiniteTransition(label = "bubble").animateFloat(1f, 1.04f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "pulse")
        val s = state
        Row(
            Modifier
                .scale(if (s is UpdateState.Available) pulse else 1f)
                .clip(RoundedCornerShape(50))
                .background(extras.accentGradient)
                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(50))
                .clickable(enabled = s is UpdateState.Available || s is UpdateState.NeedsPermission) { release?.let { vm.update(context, it) } }
                .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (s) {
                is UpdateState.Downloading -> CircularProgressIndicator(progress = { s.progress ?: 0f }, modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White, trackColor = Color.White.copy(alpha = 0.3f))
                is UpdateState.Installing -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                else -> Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White))
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    when (s) {
                        is UpdateState.Downloading -> "Downloading update… ${s.progress?.let { "${(it * 100).toInt()}%" } ?: ""}"
                        is UpdateState.Installing -> "Installing update…"
                        is UpdateState.NeedsPermission -> "Allow installs, then tap"
                        else -> "Update available"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
                release?.let { Text("Version ${it.versionName}", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f)) }
            }
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier.size(32.dp).clip(CircleShape).clickable(onClickLabel = "Hide") { vm.dismissBubble() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Hide", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
            }
        }
    }
}
