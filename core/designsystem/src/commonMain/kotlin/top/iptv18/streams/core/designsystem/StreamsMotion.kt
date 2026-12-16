package top.iptv18.streams.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Motion tokens taken from the brand website (easing curves and durations). */
object StreamsMotion {
    /** Website `cubic-bezier(0.22, 0.68, 0, 1)`: fast start, soft landing. */
    val Standard = CubicBezierEasing(0.22f, 0.68f, 0f, 1f)

    /** Website `cubic-bezier(0.34, 1.56, 0.64, 1)`: slight overshoot. */
    val Overshoot = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

    const val FAST = 200
    const val MEDIUM = 400
    const val SLOW = 700

    /** Delay between items of a staggered entrance. */
    const val STAGGER = 55

    /** Spring used for press and focus scaling. */
    fun <T> bouncy() = spring<T>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
}

/**
 * Fades the element in and lifts it into place once, [index] steps after the screen appears.
 * Used for dashboard tiles and rows so the screen builds up smoothly instead of popping in.
 */
fun Modifier.staggeredEnter(index: Int): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * StreamsMotion.STAGGER.toLong())
        progress.animateTo(1f, tween(StreamsMotion.SLOW, easing = StreamsMotion.Standard))
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 28.dp.toPx()
        val s = 0.96f + 0.04f * progress.value
        scaleX = s
        scaleY = s
    }
}

/** Shrinks slightly while pressed and springs back: tactile feedback for touch screens. */
fun Modifier.pressScale(interactionSource: InteractionSource, pressedScale: Float = 0.96f): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) pressedScale else 1f, StreamsMotion.bouncy(), label = "pressScale")
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
