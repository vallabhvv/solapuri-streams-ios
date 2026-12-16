package top.iptv18.streams.mobile.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import top.iptv18.streams.core.designsystem.GrabHandle
import top.iptv18.streams.core.designsystem.ProgressLine
import top.iptv18.streams.core.designsystem.RatingBadge
import top.iptv18.streams.core.designsystem.StreamsDimens
import top.iptv18.streams.core.designsystem.StreamsLineIcons
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.designsystem.controlTween
import top.iptv18.streams.core.model.SyncState
import top.iptv18.streams.feature.catalog.CategoryItem
import top.iptv18.streams.feature.catalog.Texts

// ---------------------------------------------------------------------------------------------------------------
// Chips
// ---------------------------------------------------------------------------------------------------------------

/** Chip, 32 high, fully round. Raised fill with text2; selected: primary fill with onPrimary text. */
@Composable
fun StreamsChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val x = StreamsThemeExtras.current
    val fill by animateColorAsState(if (selected) x.primary else x.surfaces.containerMid, controlTween(), label = "chipFill")
    val text by animateColorAsState(if (selected) x.onPrimary else x.textSecondary, controlTween(), label = "chipText")
    Box(
        modifier
            .height(StreamsDimens.ChipHeight)
            .clip(CircleShape)
            .background(fill)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = text, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun CategoryChips(categories: List<CategoryItem>, selected: String, onSelect: (String) -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(categories.size) { if (categories.isNotEmpty()) state.scrollToItem(0) }
    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = StreamsDimens.ScreenMargin, vertical = StreamsDimens.Space8),
        horizontalArrangement = Arrangement.spacedBy(StreamsDimens.Space8),
    ) {
        items(categories, key = { it.id }) { c ->
            StreamsChip(if (c.locked) "🔒 ${c.name}" else c.name, selected = c.id == selected, onClick = { onSelect(c.id) })
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Artwork and posters
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun rememberMobileArtworkModel(url: String, decodeSize: androidx.compose.ui.unit.IntSize?): Any {
    if (decodeSize == null) return url
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(url, decodeSize) {
        coil3.request.ImageRequest.Builder(context).data(url).size(decodeSize.width, decodeSize.height).build()
    }
}

/** Remote image; while missing or failed, falls back to [fallbackUrl] or the item's initials in text3. */
@Composable
fun Artwork(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    decodeSize: androidx.compose.ui.unit.IntSize? = null,
    fallbackUrl: String? = null,
) {
    val extras = StreamsThemeExtras.current
    val failedPrimary = remember(url) { androidx.compose.runtime.mutableStateOf(false) }
    val loadedPrimary = remember(url) { androidx.compose.runtime.mutableStateOf(false) }
    val failedFallback = remember(fallbackUrl) { androidx.compose.runtime.mutableStateOf(false) }
    val primaryUrl = url?.takeIf { it.isNotBlank() && !failedPrimary.value }
    val fallback = fallbackUrl?.takeIf { it.isNotBlank() && it != url && !failedFallback.value && (primaryUrl == null || !loadedPrimary.value) }
    Box(modifier.background(extras.surfaces.containerMid), contentAlignment = Alignment.Center) {
        if (primaryUrl == null && fallback == null) {
            Text(initials(title), style = MaterialTheme.typography.titleMedium, color = extras.textMuted)
        } else {
            if (fallback != null) {
                AsyncImage(
                    model = rememberMobileArtworkModel(fallback, decodeSize),
                    contentDescription = null,
                    contentScale = contentScale,
                    modifier = Modifier.fillMaxSize(),
                    onError = { failedFallback.value = true },
                )
            }
            if (primaryUrl != null) {
                AsyncImage(
                    model = rememberMobileArtworkModel(primaryUrl, decodeSize),
                    contentDescription = null,
                    contentScale = contentScale,
                    modifier = Modifier.fillMaxSize(),
                    onSuccess = { loadedPrimary.value = true },
                    onError = { failedPrimary.value = true },
                )
            }
        }
    }
}

/**
 * Poster, 2:3, radius 8: rating badge top-left, favourite mark top-right, progress line at the bottom of the
 * artwork; title (card title) and an optional subtitle (caption, text3) below.
 */
@Composable
fun PosterCard(
    title: String,
    image: String?,
    subtitle: String?,
    favorite: Boolean,
    onLongClick: (() -> Unit)? = null,
    rating: String? = null,
    progress: Float? = null,
    onClick: () -> Unit,
) {
    val x = StreamsThemeExtras.current
    val shape = RoundedCornerShape(StreamsDimens.RadiusPoster)
    Column(
        Modifier
            .clip(RoundedCornerShape(StreamsDimens.RadiusCard))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(StreamsDimens.PosterAspect).clip(shape)) {
            Artwork(image, title, Modifier.fillMaxSize())
            rating?.let { RatingBadge(it, Modifier.align(Alignment.TopStart).padding(6.dp)) }
            if (favorite) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.78f)),
                    contentAlignment = Alignment.Center,
                ) { Text("♥", color = x.accentText, style = MaterialTheme.typography.labelSmall) }
            }
            progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter)) }
        }
        Spacer(Modifier.height(6.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = x.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun LogoBadge(url: String?, title: String, size: Dp) {
    Artwork(url, title, Modifier.size(size).clip(RoundedCornerShape(StreamsDimens.RadiusBadge)), contentScale = ContentScale.Fit)
}

private fun initials(title: String): String = Texts.initials(title)

// ---------------------------------------------------------------------------------------------------------------
// Buttons
// ---------------------------------------------------------------------------------------------------------------

/** Primary button, 48 high, radius 10: primary fill, onPrimary text; pressed darker; disabled surface + text3. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
    val x = StreamsThemeExtras.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val fill by animateColorAsState(
        when { !enabled -> x.surfaces.container; pressed -> x.primaryPressed; else -> x.primary }, controlTween(), label = "btnFill",
    )
    val content = if (enabled) x.onPrimary else x.textMuted
    ButtonBox(fill, content, text, icon, enabled, interaction, onClick, modifier)
}

/** Kept name for existing call sites: the design has no gradients, so this is the primary button. */
@Composable
fun GradientButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    PrimaryButton(text, onClick, modifier, enabled)

/** Secondary button: raised fill, text colour. */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
    val x = StreamsThemeExtras.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val fill by animateColorAsState(if (pressed) x.surfaces.containerHigh else x.surfaces.containerMid, controlTween(), label = "btn2Fill")
    ButtonBox(fill, if (enabled) x.text else x.textMuted, text, icon, enabled, interaction, onClick, modifier)
}

@Composable
private fun ButtonBox(
    fill: Color,
    content: Color,
    text: String,
    icon: ImageVector?,
    enabled: Boolean,
    interaction: MutableInteractionSource,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    Row(
        modifier
            .height(StreamsDimens.ButtonHeight)
            .clip(RoundedCornerShape(StreamsDimens.RadiusControl))
            .background(fill)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(StreamsDimens.IconList))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = content, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Text button: accent text, no fill. */
@Composable
fun StreamsTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier) {
        Text(text, color = if (enabled) StreamsThemeExtras.current.accentText else StreamsThemeExtras.current.textMuted, style = MaterialTheme.typography.labelLarge)
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Bars and navigation
// ---------------------------------------------------------------------------------------------------------------

/** App bar, 56 high: leading icon button, title (20) with an optional subtitle (12), trailing actions. */
@Composable
fun StreamsTopBar(
    title: String,
    subtitle: String? = null,
    navigationIcon: ImageVector? = null,
    navigationDescription: String? = null,
    onNavigation: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** Landscape phones: a slimmer bar with smaller titles, so the content below gets more height. */
    dense: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val x = StreamsThemeExtras.current
    Row(
        modifier.fillMaxWidth().heightIn(min = if (dense) 48.dp else StreamsDimens.AppBarHeight).padding(start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (navigationIcon != null && onNavigation != null) {
            IconButton(onClick = onNavigation) {
                Icon(navigationIcon, contentDescription = navigationDescription, tint = x.text, modifier = Modifier.size(StreamsDimens.IconBar))
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(title, style = if (dense) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = if (dense) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium, color = x.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** Icon button for app bars (22 dp icon, text colour). */
@Composable
fun BarIconButton(icon: ImageVector, description: String, onClick: () -> Unit, enabled: Boolean = true) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon, contentDescription = description, tint = if (enabled) StreamsThemeExtras.current.text else StreamsThemeExtras.current.textMuted, modifier = Modifier.size(StreamsDimens.IconBar))
    }
}

/** One destination of the bottom bar or rail. */
data class NavItem(val label: String, val icon: ImageVector)

/**
 * Bottom navigation, 72 high, on surface with a 1 dp divider. Active tab: a 56 × 30 selected pill slides behind its
 * icon; icon and label in the text colour (others text3).
 */
@Composable
fun StreamsNavigationBar(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit) {
    val x = StreamsThemeExtras.current
    Column(Modifier.fillMaxWidth().background(x.surfaces.container)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(x.divider))
        BoxWithConstraints(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).height(StreamsDimens.BottomNavHeight)) {
            val slot = maxWidth / items.size
            // No pill when no tab is selected (the bar on Home).
            val pillX by animateDpAsState(slot * selected.coerceAtLeast(0) + (slot - StreamsDimens.NavPillWidth) / 2, controlTween(), label = "pill")
            Box(
                Modifier
                    .graphicsLayer { alpha = if (selected in items.indices) 1f else 0f }
                    .offset(x = pillX, y = 12.dp)
                    .size(StreamsDimens.NavPillWidth, StreamsDimens.NavPillHeight)
                    .clip(CircleShape)
                    .background(x.selected),
            )
            Row(Modifier.fillMaxSize()) {
                items.forEachIndexed { i, item ->
                    val active = i == selected
                    val tint by animateColorAsState(if (active) x.text else x.textMuted, controlTween(), label = "navTint")
                    val iconTint by animateColorAsState(if (active) x.accentText else x.textMuted, controlTween(), label = "navIcon")
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(i) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.padding(top = 12.dp).height(StreamsDimens.NavPillHeight), contentAlignment = Alignment.Center) {
                            Icon(item.icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(StreamsDimens.IconBar))
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(item.label, color = tint, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Landscape / tablet rail: same items stacked, selected pill behind the icon, label under it. */
@Composable
fun StreamsNavigationRail(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val x = StreamsThemeExtras.current
    Row(modifier.fillMaxHeight()) {
        Column(
            Modifier.width(80.dp).fillMaxHeight().background(x.surfaces.container),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            items.forEachIndexed { i, item ->
                val active = i == selected
                val pill by animateColorAsState(if (active) x.selected else Color.Transparent, controlTween(), label = "railPill")
                val iconTint by animateColorAsState(if (active) x.accentText else x.textMuted, controlTween(), label = "railIcon")
                val tint by animateColorAsState(if (active) x.text else x.textMuted, controlTween(), label = "railText")
                Column(
                    Modifier.clip(RoundedCornerShape(StreamsDimens.RadiusCard)).clickable { onSelect(i) }.padding(vertical = 6.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(StreamsDimens.NavPillWidth, StreamsDimens.NavPillHeight).clip(CircleShape).background(pill),
                        contentAlignment = Alignment.Center,
                    ) { Icon(item.icon, contentDescription = item.label, tint = iconTint, modifier = Modifier.size(StreamsDimens.IconBar)) }
                    Spacer(Modifier.height(4.dp))
                    Text(item.label, color = tint, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(x.divider))
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Rows, inputs, tabs, sheets
// ---------------------------------------------------------------------------------------------------------------

/**
 * List row: 52 high (one line) or 64 (two lines). Selected: 14 % primary background inset 8 with radius 10, title in
 * accent text. [leading] and [trailing] are optional slots.
 */
@Composable
fun StreamsListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    titleColor: Color? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val x = StreamsThemeExtras.current
    val bg by animateColorAsState(if (selected) x.selected else Color.Transparent, controlTween(), label = "rowBg")
    val titleTint by animateColorAsState(titleColor ?: if (!enabled) x.textMuted else if (selected) x.accentText else x.text, controlTween(), label = "rowText")
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = StreamsDimens.SelectedRowInset)
            .clip(RoundedCornerShape(StreamsDimens.RadiusControl))
            .background(bg)
            .then(if (onClick != null || onLongClick != null) Modifier.combinedClickable(enabled = enabled, onClick = { onClick?.invoke() }, onLongClick = onLongClick) else Modifier)
            .heightIn(min = if (subtitle != null) StreamsDimens.RowHeightTwoLines else StreamsDimens.RowHeight)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = titleTint, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal))
            if (subtitle != null) {
                Text(subtitle, color = x.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/** Shape and colours for text fields: surface fill, 1 dp divider border, primary border when focused, radius 10. */
val FieldShape = RoundedCornerShape(StreamsDimens.RadiusControl)

@Composable
fun streamsFieldColors() = StreamsThemeExtras.current.let { x ->
    OutlinedTextFieldDefaults.colors(
        focusedContainerColor = x.surfaces.container,
        unfocusedContainerColor = x.surfaces.container,
        disabledContainerColor = x.surfaces.container,
        focusedBorderColor = x.primary,
        unfocusedBorderColor = x.divider,
        disabledBorderColor = x.divider,
        cursorColor = x.primary,
        focusedLabelColor = x.accentText,
        unfocusedLabelColor = x.textSecondary,
        focusedPlaceholderColor = x.textMuted,
        unfocusedPlaceholderColor = x.textMuted,
        focusedTextColor = x.text,
        unfocusedTextColor = x.text,
    )
}

/** Segmented tabs: surface track, the selected segment is a raised pill that slides; text2 / text. */
@Composable
fun SegmentedTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val x = StreamsThemeExtras.current
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(StreamsDimens.ButtonHeight)
            .clip(RoundedCornerShape(StreamsDimens.RadiusCard))
            .background(x.surfaces.container)
            .padding(4.dp),
    ) {
        val segment = maxWidth / labels.size
        val offsetX by animateDpAsState(segment * selected, controlTween(), label = "segment")
        Box(Modifier.offset(x = offsetX).width(segment).fillMaxHeight().clip(RoundedCornerShape(StreamsDimens.RadiusControl - 2.dp)).background(x.surfaces.containerMid))
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { i, label ->
                val tint by animateColorAsState(if (i == selected) x.text else x.textSecondary, controlTween(), label = "segText")
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(StreamsDimens.RadiusControl - 2.dp)).clickable(enabled = enabled) { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = tint, style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** Bottom sheet: surface, radius 16 on top, 36 × 4 grab handle, 55 % black scrim. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamsBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val x = StreamsThemeExtras.current
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = x.surfaces.container,
        contentColor = x.text,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        shape = RoundedCornerShape(topStart = StreamsDimens.RadiusSheet, topEnd = StreamsDimens.RadiusSheet),
        dragHandle = { GrabHandle() },
        content = content,
    )
}

// ---------------------------------------------------------------------------------------------------------------
// Status
// ---------------------------------------------------------------------------------------------------------------

/** Thin banner for a running or failed sync. */
@Composable
fun SyncBanner(sync: SyncState, onRetry: () -> Unit) {
    val extras = StreamsThemeExtras.current
    when (sync) {
        is SyncState.Running -> Column(
            Modifier
                .fillMaxWidth()
                .background(extras.surfaces.container)
                .padding(horizontal = StreamsDimens.ScreenMargin, vertical = 8.dp),
        ) {
            Text(Texts.sync(sync), style = MaterialTheme.typography.bodySmall, color = extras.textSecondary)
            Spacer(Modifier.height(6.dp))
            androidx.compose.material3.LinearProgressIndicator(
                Modifier.fillMaxWidth().height(StreamsDimens.ProgressHeight).clip(CircleShape),
                color = extras.primary,
                trackColor = extras.surfaces.containerHigh,
            )
        }
        is SyncState.Failed -> Row(
            Modifier
                .fillMaxWidth()
                .background(extras.live.copy(alpha = 0.14f))
                .padding(horizontal = StreamsDimens.ScreenMargin, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(Texts.sync(sync), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            StreamsTextButton("Retry", onClick = onRetry)
        }
        else -> Unit
    }
}

@Composable
fun EmptyMessage(title: String, body: String? = null, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxSize()
            .padding(StreamsDimens.Space32),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.height(8.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = StreamsThemeExtras.current.textSecondary, textAlign = TextAlign.Center)
        }
    }
}

/** Progress (kept name): 3 dp raised2 track with a primary fill. */
@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = StreamsDimens.ProgressHeight) {
    ProgressLine(fraction, modifier, height)
}

