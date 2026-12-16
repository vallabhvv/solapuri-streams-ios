package top.iptv18.streams.tv.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.focusable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.model.SyncState
import top.iptv18.streams.feature.catalog.Texts

@Composable
private fun rememberArtworkModel(url: String, decodeSize: androidx.compose.ui.unit.IntSize?): Any {
    if (decodeSize == null) return url
    val context = androidx.compose.ui.platform.LocalContext.current
    return androidx.compose.runtime.remember(url, decodeSize) {
        coil3.request.ImageRequest.Builder(context).data(url).size(decodeSize.width, decodeSize.height).build()
    }
}

@Composable
fun TvArtwork(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    /** Backdrops: without a picture the area simply stays empty (no initials, no grey block). */
    backdrop: Boolean = false,
    /** Decode size in pixels (the same as a prefetch of the picture, so the prefetched bitmap is used). */
    decodeSize: androidx.compose.ui.unit.IntSize? = null,
    /** Shown when [url] is blank or fails to load (for example series cover/backdrop on episode rows). */
    fallbackUrl: String? = null,
) {
    val extras = StreamsThemeExtras.current
    var failedPrimary by androidx.compose.runtime.remember(url) { androidx.compose.runtime.mutableStateOf(false) }
    var loadedPrimary by androidx.compose.runtime.remember(url) { androidx.compose.runtime.mutableStateOf(false) }
    var failedFallback by androidx.compose.runtime.remember(fallbackUrl) { androidx.compose.runtime.mutableStateOf(false) }
    val primaryUrl = url?.takeIf { it.isNotBlank() && !failedPrimary }
    val fallback = fallbackUrl?.takeIf { it.isNotBlank() && it != url && !failedFallback && (primaryUrl == null || !loadedPrimary) }
    val nothingLeft = primaryUrl == null && fallback == null
    Box(if (backdrop) modifier else modifier.background(extras.surfaces.containerMid), contentAlignment = Alignment.Center) {
        if (!backdrop && nothingLeft) {
            Text(
                Texts.initials(title),
                style = MaterialTheme.typography.titleMedium,
                color = extras.textMuted,
            )
        }
        if (fallback != null) {
            AsyncImage(
                model = rememberArtworkModel(fallback, decodeSize),
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                onError = { failedFallback = true },
            )
        }
        if (primaryUrl != null) {
            AsyncImage(
                model = rememberArtworkModel(primaryUrl, decodeSize),
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { loadedPrimary = true },
                onError = { failedPrimary = true },
            )
        }
    }
}

/**
 * The highlighted item's name, when it does not fit: after a short pause it scrolls smoothly to its end and back
 * to the start twice, then stops. Inactive (not highlighted) names end with "…".
 */
internal fun Modifier.tvTitleMarquee(active: Boolean): Modifier =
    if (active) this.basicMarquee(iterations = 2, initialDelayMillis = 700, repeatDelayMillis = 1_000, velocity = 42.dp) else this

/** Poster, 2:3, radius 8. Focused: 2 dp focus outline and a slight scale (no fill, no glow). */
@Composable
fun TvPosterCard(
    title: String,
    image: String?,
    subtitle: String?,
    favorite: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val extras = StreamsThemeExtras.current
    val shape = RoundedCornerShape(top.iptv18.streams.core.designsystem.StreamsDimens.RadiusPoster)
    // Same look as a tv-material Card (scale and focus outline when focused) without its animations and layers,
    // so grids of posters scroll smoothly on slow TV sticks. OK opens; held OK = [onLongClick].
    var focused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val longFired = androidx.compose.runtime.remember { booleanArrayOf(false) }
    val ring = extras.focusRing
    val density = androidx.compose.ui.platform.LocalDensity.current
    val outline = with(density) { top.iptv18.streams.core.designsystem.StreamsDimens.TvFocusOutline.toPx() }
    val radius = with(density) { top.iptv18.streams.core.designsystem.StreamsDimens.RadiusPoster.toPx() }
    val scale = top.iptv18.streams.core.designsystem.StreamsDimens.TvFocusScale
    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .graphicsLayer { val s = if (focused) scale else 1f; scaleX = s; scaleY = s }
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { e ->
                    val k = e.nativeKeyEvent
                    if (k.keyCode != android.view.KeyEvent.KEYCODE_DPAD_CENTER && k.keyCode != android.view.KeyEvent.KEYCODE_ENTER) return@onKeyEvent false
                    if (k.action == android.view.KeyEvent.ACTION_DOWN && k.repeatCount == 0) longFired[0] = false
                    if (k.action == android.view.KeyEvent.ACTION_DOWN && k.repeatCount > 0 && !longFired[0] && onLongClick != null) {
                        longFired[0] = true
                        onLongClick()
                    } else if (k.action == android.view.KeyEvent.ACTION_UP) {
                        if (!longFired[0]) onClick()
                        longFired[0] = false
                    }
                    true
                }
                .focusable()
                .drawWithContent {
                    drawContent()
                    if (focused) {
                        val half = outline / 2f
                        drawRoundRect(
                            ring,
                            topLeft = androidx.compose.ui.geometry.Offset(half, half),
                            size = androidx.compose.ui.geometry.Size(size.width - outline, size.height - outline),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(outline),
                        )
                    }
                },
        ) {
            Box(Modifier.fillMaxSize().clip(shape)) {
                val posterPx = with(density) { androidx.compose.ui.unit.IntSize(120.dp.roundToPx(), 180.dp.roundToPx()) }
                TvArtwork(image, title, Modifier.fillMaxSize(), decodeSize = posterPx)
                if (favorite) {
                    Text(
                        "♥",
                        color = extras.accentText,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.78f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        // One line; the highlighted poster's full name scrolls (see tvTitleMarquee).
        Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.tvTitleMarquee(focused))
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = extras.textMuted, maxLines = 1) }
    }
}

/** TV list rows: transparent; focused = primary fill with onPrimary text; selected (not focused) = 14 % tint, accent text. */
@Composable
fun tvListColors() = StreamsThemeExtras.current.let { x ->
    ListItemDefaults.colors(
        containerColor = Color.Transparent,
        contentColor = x.text,
        focusedContainerColor = TvFocusFill,
        focusedContentColor = TvFocusText,
        selectedContainerColor = x.selected,
        selectedContentColor = x.accentText,
        pressedContainerColor = x.primaryPressed,
        pressedContentColor = TvFocusText,
    )
}

/** TV buttons: raised fill with text; focused = primary fill, onPrimary text (with [tvButtonBorder] and [tvButtonScale]). */
@Composable
fun tvButtonColors() = StreamsThemeExtras.current.let { x ->
    ButtonDefaults.colors(
        containerColor = x.surfaces.containerMid,
        contentColor = x.text,
        focusedContainerColor = TvFocusFill,
        focusedContentColor = TvFocusText,
        pressedContainerColor = x.primaryPressed,
        pressedContentColor = TvFocusText,
        disabledContainerColor = x.surfaces.container,
        disabledContentColor = x.textMuted,
    )
}

/** Shape of TV rows, buttons and menu items (control radius 10). */
val TvRowShape = RoundedCornerShape(top.iptv18.streams.core.designsystem.StreamsDimens.RadiusControl)

/** 2 dp focus outline for TV buttons. */
@Composable
fun tvButtonBorder(shape: androidx.compose.ui.graphics.Shape = TvRowShape) =
    ButtonDefaults.border(focusedBorder = Border(BorderStroke(top.iptv18.streams.core.designsystem.StreamsDimens.TvFocusOutline, StreamsThemeExtras.current.focusRing), shape = shape))

fun tvButtonScale() = ButtonDefaults.scale(focusedScale = top.iptv18.streams.core.designsystem.StreamsDimens.TvFocusScale)

/** Clickable TV surfaces (rows, menu items): [selected] uses the 14 % tint and accent text; focus = primary fill. */
@Composable
fun tvSurfaceColors(selected: Boolean = false, content: Color? = null) = StreamsThemeExtras.current.let { x ->
    androidx.tv.material3.ClickableSurfaceDefaults.colors(
        containerColor = if (selected) x.selected else Color.Transparent,
        contentColor = content ?: if (selected) x.accentText else x.text,
        focusedContainerColor = TvFocusFill,
        focusedContentColor = TvFocusText,
        pressedContainerColor = x.primaryPressed,
        pressedContentColor = TvFocusText,
        disabledContentColor = x.textMuted,
    )
}

@Composable
fun tvSurfaceBorder(shape: androidx.compose.ui.graphics.Shape = TvRowShape) =
    androidx.tv.material3.ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(top.iptv18.streams.core.designsystem.StreamsDimens.TvFocusOutline, StreamsThemeExtras.current.focusRing), shape = shape))

/** Slight scale for focused rows (kept small so rows in narrow columns do not overlap their neighbours). */
fun tvSurfaceScale(focusedScale: Float = 1.02f) = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = focusedScale)

/** Colours of a [TvRowSurface]: the resting fill and text (focus always uses the focus fill and text). */
class TvRowColors(val container: Color, val content: Color, val disabledContent: Color)

/** Like [tvSurfaceColors]: [selected] uses the 14 % tint and accent text. */
@Composable
fun tvRowColors(selected: Boolean = false, content: Color? = null): TvRowColors = StreamsThemeExtras.current.let { x ->
    TvRowColors(if (selected) x.selected else Color.Transparent, content ?: if (selected) x.accentText else x.text, x.textMuted)
}

/**
 * Clickable TV row (lists, menus, settings) with the same look as a tv-material Surface using [tvSurfaceColors],
 * [tvSurfaceBorder] and [tvSurfaceScale] (focus fill, 2 dp focus outline, slight scale), but light: focus changes
 * apply at once, with no colour / border / scale animations and no extra drawing layers, so scrolling a long list
 * stays smooth on slow TV sticks.
 */
@Composable
fun TvRowSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: TvRowColors = tvRowColors(),
    focusedScale: Float = 1.02f,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    var focused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val fill = TvFocusFill
    val focusText = TvFocusText
    val ring = StreamsThemeExtras.current.focusRing
    val density = androidx.compose.ui.platform.LocalDensity.current
    val outline = with(density) { top.iptv18.streams.core.designsystem.StreamsDimens.TvFocusOutline.toPx() }
    val radius = androidx.compose.ui.geometry.CornerRadius(with(density) { top.iptv18.streams.core.designsystem.StreamsDimens.RadiusControl.toPx() })
    Box(
        modifier
            .graphicsLayer { val s = if (focused) focusedScale else 1f; scaleX = s; scaleY = s }
            .onFocusChanged { focused = it.isFocused }
            .clickable(enabled = enabled, interactionSource = null, indication = null, onClick = onClick)
            .drawBehind {
                val c = if (focused) fill else colors.container
                if (c.alpha > 0f) drawRoundRect(c, cornerRadius = radius)
                if (focused) {
                    val half = outline / 2f
                    drawRoundRect(
                        ring,
                        topLeft = androidx.compose.ui.geometry.Offset(half, half),
                        size = androidx.compose.ui.geometry.Size(size.width - outline, size.height - outline),
                        cornerRadius = radius,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(outline),
                    )
                }
            },
        propagateMinConstraints = true,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.tv.material3.LocalContentColor provides when {
                !enabled -> colors.disabledContent
                focused -> focusText
                else -> colors.content
            },
        ) { content() }
    }
}

/** Selectable option built on the stable TV Button: selected = tint + accent text; focused = primary fill. */
@Composable
fun TvToggle(text: String, selected: Boolean, onClick: () -> Unit) {
    val x = StreamsThemeExtras.current
    val colors = ButtonDefaults.colors(
        containerColor = if (selected) x.selected else x.surfaces.containerMid,
        contentColor = if (selected) x.accentText else x.textSecondary,
        focusedContainerColor = TvFocusFill,
        focusedContentColor = TvFocusText,
        pressedContainerColor = x.primaryPressed,
    )
    Button(onClick = onClick, colors = colors, shape = ButtonDefaults.shape(androidx.compose.foundation.shape.CircleShape), border = tvButtonBorder(androidx.compose.foundation.shape.CircleShape), scale = tvButtonScale()) { Text(text) }
}

/** On/off switch for TV rows; follows the row's content colour so it stays visible on the focused (primary) fill. */
@Composable
fun TvSwitch(on: Boolean) {
    val x = StreamsThemeExtras.current
    val content = androidx.tv.material3.LocalContentColor.current
    val onFocusedRow = content == TvFocusText
    val track by androidx.compose.animation.animateColorAsState(
        when { on && onFocusedRow -> content; on -> x.primary; else -> x.surfaces.containerHigh },
        top.iptv18.streams.core.designsystem.controlTween(), label = "tvTrack",
    )
    val thumb by androidx.compose.animation.animateColorAsState(
        when { on && onFocusedRow -> TvFocusFill; on -> x.onPrimary; else -> x.textSecondary },
        top.iptv18.streams.core.designsystem.controlTween(), label = "tvThumb",
    )
    val offset by androidx.compose.animation.core.animateDpAsState(if (on) 20.dp else 3.dp, top.iptv18.streams.core.designsystem.controlTween(), label = "tvThumbX")
    Box(Modifier.width(42.dp).height(24.dp).clip(CircleShape).background(track), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.offset(x = offset).size(18.dp).clip(CircleShape).background(thumb))
    }
}
@Composable
fun TvSyncLine(sync: SyncState) {
    if (sync is SyncState.Idle || sync is SyncState.Done) return
    Text(
        Texts.sync(sync),
        style = MaterialTheme.typography.bodySmall,
        color = if (sync is SyncState.Failed) MaterialTheme.colorScheme.error else StreamsThemeExtras.current.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun TvEmpty(title: String, body: String? = null) {
    Column(
        Modifier.fillMaxSize().padding(48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        body?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = StreamsThemeExtras.current.textSecondary, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun TvLogo(url: String?, title: String, size: Dp) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val px = androidx.compose.runtime.remember(density, size) { with(density) { size.roundToPx() }.let { androidx.compose.ui.unit.IntSize(it, it) } }
    TvArtwork(url, title, Modifier.size(size).clip(RoundedCornerShape(top.iptv18.streams.core.designsystem.StreamsDimens.RadiusBadge)), contentScale = ContentScale.Fit, decodeSize = px)
}

/**
 * Small entrance animation, replayed whenever [key] changes: the content slides in by [fromX] and fades in.
 * Drawn with a graphics layer only (no re-layout), so it stays cheap on TV boxes.
 */
@androidx.compose.runtime.Composable
internal fun Modifier.enterAnimation(key: Any?, fromX: androidx.compose.ui.unit.Dp = 24.dp, durationMs: Int = 200): Modifier {
    val progress = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }
    androidx.compose.runtime.LaunchedEffect(key) {
        progress.snapTo(1f)
        progress.animateTo(0f, androidx.compose.animation.core.tween(durationMs, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { fromX.toPx() }
    return this.graphicsLayer {
        translationX = progress.value * px
        alpha = 1f - progress.value * 0.85f
    }
}