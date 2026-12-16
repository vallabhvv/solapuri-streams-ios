package top.iptv18.streams.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.iptv18.streams.core.designsystem.StreamsMotion
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.feature.catalog.CategoryItem

/**
 * Category navigation for Live TV, Movies and Series: the category list comes first; picking a category hides the
 * list so the channels or posters get the room; Back (or the ☰ button / the header) brings the list back.
 *
 * [content] draws the channels or posters of the selected category.
 */
@Composable
internal fun CategoryBrowser(
    groups: List<top.iptv18.streams.feature.catalog.PlaylistGroups>,
    activePlaylistId: Long?,
    selected: String,
    onSelect: (Long, String) -> Unit,
    wide: Boolean,
    modifier: Modifier = Modifier,
    /** Changing this shows the channels / posters (hides the category list), for example after Back from the player. */
    showContent: Int = 0,
    content: @Composable (Modifier) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(true) }
    // Portrait: the group list keeps its scroll position while a group's channels or posters are open.
    val groupListState = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(showContent) { if (showContent > 0) open = false }
    // Landscape shows the selected group's content beside the list: turning the phone back to portrait stays in that
    // group (its content, not the list).
    androidx.compose.runtime.LaunchedEffect(wide) { if (wide) open = false }
    // Portrait only: Back returns from the content to the list (in landscape the list stays on screen).
    BackHandler(enabled = !open && !wide) { open = true }
    val pick: (Long, String) -> Unit = { pid, id ->
        onSelect(pid, id)
        open = false
    }
    val name = if (selected == top.iptv18.streams.core.model.CategoryIds.ALL_FAVORITES) "All favourites"
    else groups.firstOrNull { it.playlist.id == activePlaylistId }?.groups?.firstOrNull { it.id == selected }?.name ?: "All"

    if (wide) {
        // Landscape and tablets work like the TV app: the groups stay beside the content, the selected one tinted;
        // picking another group swaps the content with a short cross-fade.
        Row(modifier.fillMaxSize()) {
            // Landscape phones: a narrow, compact list aligned to the left, so the content gets the room.
            val phoneLandscape = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 500
            PlaylistCategoryColumn(groups, activePlaylistId, selected, { pid, id -> onSelect(pid, id) }, Modifier.width(if (phoneLandscape) 176.dp else 260.dp).fillMaxHeight(), compact = phoneLandscape)
            Box(Modifier.width(1.dp).fillMaxHeight().background(StreamsThemeExtras.current.divider))
            AnimatedContent(
                targetState = selected,
                transitionSpec = { fadeIn(tween(StreamsMotion.MEDIUM)) togetherWith fadeOut(tween(StreamsMotion.FAST)) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
                label = "groupContent",
            ) { _ -> content(Modifier.fillMaxSize()) }
        }
    } else {
        AnimatedContent(
            targetState = open,
            transitionSpec = {
                val dir = if (targetState) -1 else 1
                (slideInHorizontally(tween(StreamsMotion.MEDIUM, easing = StreamsMotion.Standard)) { it / 4 * dir } + fadeIn(tween(StreamsMotion.MEDIUM))) togetherWith
                    (slideOutHorizontally(tween(StreamsMotion.MEDIUM, easing = StreamsMotion.Standard)) { -it / 4 * dir } + fadeOut(tween(StreamsMotion.FAST)))
            },
            modifier = modifier.fillMaxSize(),
            label = "categories",
        ) { showList ->
            if (showList) {
                PlaylistCategoryColumn(groups, activePlaylistId, selected, pick, Modifier.fillMaxSize(), listState = groupListState)
            } else {
                Column(Modifier.fillMaxSize()) {
                    CategoryHeader(name) { open = true }
                    content(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

/** "‹ Category" above the content in portrait: tap to go back to the category list. */
@Composable
private fun CategoryHeader(name: String, onBack: () -> Unit) {
    val extras = StreamsThemeExtras.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Categories", onClick = onBack)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Categories", tint = extras.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
