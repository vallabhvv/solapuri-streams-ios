package top.iptv18.streams.feature.catalog

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import top.iptv18.streams.core.designsystem.StreamsThemeExtras

/**
 * The start animation (phone and TV): the logo, the brand name and the tagline appear, a thin accent line fills,
 * then everything leaves smoothly. It plays once per opening of the app (not when the screen is only recreated).
 * On TV the last channel opens in the background meanwhile, so it starts at once when the animation ends.
 */
object BrandIntro {
    /** The whole animation, appearance to exit. */
    const val DURATION_MS = 5_000

    /** Set by the main activity when it is created for a new opening of the app. */
    @Volatile
    var pending = false

    /** True while the animation is on screen (TV: remote keys skip it; the update bubble waits for it). */
    val showing = MutableStateFlow(false)

    /** A key or tap asks to end the animation now. */
    internal val skipRequests = MutableStateFlow(0)

    fun skip() {
        skipRequests.value++
    }

    /** True once, for a new opening of the app. */
    fun takePending(): Boolean {
        val p = pending
        pending = false
        return p
    }
}

private const val EXIT_MS = 700
private const val BACKDROP_OUT_MS = 380

/**
 * Full-screen start animation. [onContentGone] runs when the logo and texts have left (TV starts the channel
 * there) and returns how long the background should stay (for the player to cover it); [onFinished] runs when the
 * background is gone.
 */
@Composable
fun BrandIntro(
    logoImage: Painter,
    name: String,
    tagline: String,
    tv: Boolean,
    onContentGone: () -> Long,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = StreamsThemeExtras.current
    val logo = remember { Animatable(0f) }
    val title = remember { Animatable(0f) }
    val line = remember { Animatable(0f) }
    val fill = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    val backdrop = remember { Animatable(1f) }
    val contentGone by rememberUpdatedState(onContentGone)
    val finished by rememberUpdatedState(onFinished)

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { BrandIntro.showing.value = false }
    }
    LaunchedEffect(Unit) {
        BrandIntro.showing.value = true
        val skipAt = BrandIntro.skipRequests.value
        // Appearance: the logo grows in, then the name and the tagline rise into place.
        val enter = launch {
            launch { logo.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
            launch { delay(350); title.animateTo(1f, tween(750, easing = FastOutSlowInEasing)) }
            launch { delay(700); line.animateTo(1f, tween(750, easing = FastOutSlowInEasing)) }
            launch { delay(900); fill.animateTo(1f, tween(BrandIntro.DURATION_MS - EXIT_MS - 900, easing = LinearEasing)) }
        }
        // Holds until the exit is due, or a key / tap asks to finish sooner.
        withTimeoutOrNull((BrandIntro.DURATION_MS - EXIT_MS).toLong()) { BrandIntro.skipRequests.first { it != skipAt } }
        enter.cancel()
        // Exit: the content lifts, grows a little and fades.
        exit.animateTo(1f, tween(EXIT_MS, easing = FastOutSlowInEasing))
        val keep = contentGone()
        if (keep > 0) delay(keep)
        backdrop.animateTo(0f, tween(BACKDROP_OUT_MS, easing = FastOutSlowInEasing))
        BrandIntro.showing.value = false
        finished()
    }

    val glow = extras.primary
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer { alpha = backdrop.value }
            .background(extras.surfaces.background)
            // A soft brand-coloured light behind the logo.
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(glow.copy(alpha = 0.22f * logo.value * (1f - exit.value)), glow.copy(alpha = 0f)),
                        center = Offset(size.width / 2f, size.height * 0.44f),
                        radius = size.minDimension * 0.7f,
                    ),
                )
            }
            // Taps (phone) are kept from the screen underneath; a tap ends the animation sooner.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { BrandIntro.skip() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .graphicsLayer {
                    val e = exit.value
                    alpha = 1f - e
                    val s = 1f + 0.06f * e
                    scaleX = s
                    scaleY = s
                    translationY = -24.dp.toPx() * e
                },
        ) {
            Image(
                logoImage,
                contentDescription = null,
                modifier = Modifier
                    .size(if (tv) 128.dp else 112.dp)
                    .graphicsLayer {
                        val v = logo.value
                        alpha = v
                        val s = 0.8f + 0.2f * v
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape),
            )
            Spacer(Modifier.height(if (tv) 28.dp else 24.dp))
            Text(
                name,
                style = if (tv) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = extras.text,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    val v = title.value
                    alpha = v
                    translationY = 18.dp.toPx() * (1f - v)
                },
            )
            Spacer(Modifier.height(10.dp))
            Text(
                tagline,
                style = if (tv) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                color = extras.accentText,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    val v = line.value
                    alpha = v
                    translationY = 12.dp.toPx() * (1f - v)
                },
            )
            Spacer(Modifier.height(if (tv) 34.dp else 28.dp))
            // A thin accent line that fills while the app gets ready.
            val track = extras.text.copy(alpha = 0.10f)
            val bar = extras.primary
            Box(
                Modifier
                    .width(if (tv) 200.dp else 160.dp)
                    .height(3.dp)
                    .graphicsLayer { alpha = line.value }
                    .clip(CircleShape)
                    .drawBehind {
                        drawRect(track)
                        drawRect(bar, size = size.copy(width = size.width * fill.value))
                    },
            )
        }
    }
}
