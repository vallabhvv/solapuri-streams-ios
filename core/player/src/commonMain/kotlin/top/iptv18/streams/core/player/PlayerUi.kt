package top.iptv18.streams.core.player

import androidx.compose.animation.animateContentSize
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import top.iptv18.streams.core.model.canCatchUp
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.iptv18.streams.core.data.nowMs
import top.iptv18.streams.core.designsystem.ActiveTheme
import top.iptv18.streams.core.designsystem.StreamsFonts
import top.iptv18.streams.core.designsystem.toColor
import top.iptv18.streams.core.designsystem.StreamsMotion
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.Programme

// ---------------------------------------------------------------------------------------------------------------
// State and actions
// ---------------------------------------------------------------------------------------------------------------

internal enum class Overlay { NONE, INFO, OPTIONS }

enum class Sheet(val title: String) {
    VIDEO("Video quality"), AUDIO("Audio track"), AUDIO_DELAY("Audio delay"), SUBTITLES("Subtitles"),
    ASPECT("Display mode"), SLEEP("Sleep timer"), SPEED("Playback speed"), STREAM_OPTIONS("Stream options"),
    CATCH_UP("Catch-up"), CHANNELS("Channels"), RECENT("Recently watched"), RECORD("Record"),
}

/** Brightness or volume level shown while swiping (0..1). */
internal data class LevelState(val brightness: Boolean, val level: Float)

/** One row in a side sheet. [onPick] null: information only. */
/** A row of a player sheet. [radio]: drawn with a radio button (one of a set), else a tick when selected. */
data class Choice(val label: String, val detail: String? = null, val selected: Boolean = false, val radio: Boolean = false, val onPick: (() -> Unit)? = null)

internal data class PlayerMessage(val text: String, val actions: List<Pair<String, () -> Unit>>)

/** Everything the overlay shows. Written by [PlayerActivity], read by the composables. */
internal class PlayerUiState {
    var overlay by mutableStateOf(Overlay.NONE)
    var sheet by mutableStateOf<Sheet?>(null)
    /** Bumped on every interaction; the overlay hides a few seconds after the last one. */
    var touch by mutableIntStateOf(0)

    var isLive by mutableStateOf(false)
    var isTv = false
    var canPip = false
    var title by mutableStateOf("")
    var subtitle by mutableStateOf<String?>(null)
    var channel by mutableStateOf<Channel?>(null)
    var programmes by mutableStateOf<List<Programme>>(emptyList())
    var channels by mutableStateOf<List<Channel>>(emptyList())
    var nowPlaying by mutableStateOf<Map<String, Programme>>(emptyMap())
    var recent by mutableStateOf<List<Channel>>(emptyList())

    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    var bufferedMs by mutableLongStateOf(0L)
    var hasNext by mutableStateOf(false)
    var nextEpisodeLabel by mutableStateOf<String?>(null)
    var showNextPromptPref by mutableStateOf(true)
    var ended by mutableStateOf(false)

    val nextRemainingMs: Long
        get() = if (durationMs > 0L && positionMs > 0L) (durationMs - positionMs) else Long.MAX_VALUE

    val nextPromptAvailable: Boolean
        get() = !isLive && !ended && showNextPromptPref && nextEpisodeLabel != null &&
            durationMs > 0L && positionMs > 0L && nextRemainingMs in 1L..10_000L

    val nextPromptVisible: Boolean
        get() = nextPromptAvailable && overlay == Overlay.NONE && sheet == null &&
            message == null && !settingsOpen && !locked

    var badges by mutableStateOf<List<String>>(emptyList())
    var favourite by mutableStateOf(false)
    var videoLabel by mutableStateOf("Auto")
    var audioLabel by mutableStateOf("Default")
    var subtitleLabel by mutableStateOf("Off")
    var aspectLabel by mutableStateOf("Normal")
    var sleepLabel by mutableStateOf("Off")
    var speed by mutableFloatStateOf(1f)
    var audioDelayMs by mutableIntStateOf(0)

    var message by mutableStateOf<PlayerMessage?>(null)
    var pill by mutableStateOf<String?>(null)
    /** Seeking with the remote while the controls are hidden: a short "+10 s" hint with the new time, no controls. */
    var seekLabel by mutableStateOf<String?>(null)
    var seekTick by mutableIntStateOf(0)
    fun seekHint(label: String) {
        seekLabel = label
        seekTick++
    }
    var number by mutableStateOf<String?>(null)
    /** The channel with the typed number when it is in another group of the playlist. */
    var numberChannel by mutableStateOf<Channel?>(null)

    /** Playing a past programme of the channel (catch-up); "Go live" returns to the channel. */
    var catchup by mutableStateOf(false)
    /** The channel playing (or last played) has an archive. */
    var catchupAvailable by mutableStateOf(false)
    /** Touch controls locked: only the lock button (shown on tap) works. */
    var locked by mutableStateOf(false)
    var lockHint by mutableIntStateOf(0)
    /** Brightness / volume indicator while swiping. */
    var level by mutableStateOf<LevelState?>(null)
    /** A new stream is opening and its first picture has not been shown yet. */
    var awaitingPicture by mutableStateOf(false)
    /** The live channel on screen is being recorded. */
    var recording by mutableStateOf(false)
    /** Skip step for movies, shows and catch-up (Settings › Playback › Skip step). */
    var skipMs = 10_000L
    /** The title playing can be saved to the device (movie, episode, catch-up). */
    var downloadable by mutableStateOf(false)
    /** Settings is open over the picture (TV); the stream keeps playing. */
    var settingsOpen by mutableStateOf(false)
    /** Live picture behind the live edge (rewindable streams), in ms; 0 = live. */
    var liveBehindMs by mutableLongStateOf(0L)
    /** Channel list (TV): 0 = channels + programmes, 1 = groups + channels, 2 = menu + groups. */
    var listLevel by mutableIntStateOf(0)
    var groups by mutableStateOf<List<Pair<String, String>>>(emptyList())
    var groupId by mutableStateOf<String?>(null)
    /** Info panel: "Playlist · Group" line, and the card look (Settings › Appearance › Player › Info panel). */
    var groupLabel by mutableStateOf("")
    var infoGroup by mutableStateOf(true)
    var infoCard by mutableStateOf(false)
    /** Settings › Appearance › Player › Panels timeout, seconds (info panel auto-hide). */
    var panelsTimeoutSec = 5
    /** Settings › Appearance › Player › Menu: buttons the user hid (ids from [menuIdOf]). */
    var menuHidden by mutableStateOf<Set<String>>(emptySet())
    /** Settings › Appearance › Player › Info panel. */
    var infoClock by mutableStateOf(true)
    var infoMedia by mutableStateOf(true)
    var infoNext by mutableStateOf(true)
    /** Settings › Appearance › Player › Clock: an always-on clock in a corner ("" = off). */
    var cornerClock by mutableStateOf("")
    /** Settings › Appearance › Player › Show black screen when switching channels. */
    var blackOnSwitch = false
    /** Settings › Appearance › Player › Channels list. */
    var listPrograms = true
    var listAutoplay = false
    var listStay = false
    /** Info panel › Show program description / only when switching channels. */
    var programText = true
    var programTextOnSwitchOnly = false
    var switchedAt = 0L
    /** Which action button had the remote last (-1: the channel row), to return there when a choice card closes. */
    var railFocus = -1

    fun show(overlay: Overlay) {
        this.overlay = overlay
        touch++
    }
}

interface PlayerActions {
    fun close()
    fun enterPip()
    fun togglePlay()
    fun seekBy(deltaMs: Long)
    fun seekTo(positionMs: Long)
    fun playChannel(channel: Channel)
    fun nextEpisode()
    fun toggleFavourite()
    fun openMultiview()
    fun openSettings()
    fun loadGroups()
    fun openGroup(groupId: String)
    fun openSection(destination: PlayerHooks.Destination)
    /** Plays another item in this player (a reminder's channel). */
    fun playRequest(request: top.iptv18.streams.core.model.PlaybackRequest)
    /** Closes the player and opens an app screen. */
    fun openInApp(destination: PlayerHooks.Destination)
    fun setAudioDelay(ms: Int)
    /** Rows for a side sheet, built from the player's current state. */
    fun choices(sheet: Sheet): List<Choice>
    /** From catch-up back to the channel's live stream. */
    fun goLive()
    /** Live seek bar: play the channel from [atMs] (rewind window or catch-up). */
    fun timeshift(atMs: Long)
    /** LIVE button. */
    fun jumpToLive()
    /** Changes screen brightness / media volume by [delta] (fraction of the full range); returns the new level 0..1. */
    fun adjustBrightness(delta: Float): Float
    fun adjustVolume(delta: Float): Float
    /** Saves the movie, episode or catch-up programme playing to Download/Solapuri. */
    fun download()
}

// ---------------------------------------------------------------------------------------------------------------
// Look
// ---------------------------------------------------------------------------------------------------------------

/**
 * Player palette from the theme tokens (Dusty Amethyst or the user's colours, see [ActiveTheme]): text on dark glass,
 * the accent text colour for focus and selection, primary for progress and filled buttons.
 */
private object Ui {
    private val t get() = ActiveTheme.tokens
    val Text get() = t.text.toColor()
    val TextDim get() = t.text2.toColor()
    val TextFaint get() = t.text3.toColor()
    val Accent get() = t.accentText.toColor()
    val Primary get() = t.primary.toColor()
    val OnPrimary get() = t.onPrimary.toColor()
    val Selected get() = t.primary.toColor().copy(alpha = t.selectedAlpha)
    val Glass get() = t.surface.toColor().copy(alpha = 0.80f)
    val GlassStrong get() = t.surface.toColor().copy(alpha = 0.95f)
    val Panel get() = t.background.toColor().copy(alpha = 0.92f)
    val Solid get() = t.surface.toColor()
    val Raised get() = t.raised.toColor()
    val Hairline get() = t.divider.toColor()
    val Hover get() = Color(0x1AFFFFFF)
    val Live get() = t.live.toColor()
    val Warning get() = t.warning.toColor()
    val easing = StreamsMotion.Standard

    fun style(size: Int, weight: FontWeight = FontWeight.Normal, color: Color = Text) =
        TextStyle(fontFamily = StreamsFonts.family, fontSize = size.sp, fontWeight = weight, color = color, lineHeight = (size + 4).sp)
}

private val topScrim = Brush.verticalGradient(listOf(Color(0xD9000000), Color(0x8C000000), Color.Transparent))
private val bottomScrim = Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000), Color(0xE6000000)))

// ---------------------------------------------------------------------------------------------------------------
// Root
// ---------------------------------------------------------------------------------------------------------------

@Composable
internal fun PlayerOverlay(state: PlayerUiState, actions: PlayerActions, castButton: (@Composable () -> Unit)?) {
    // Auto-hide: the info overlay after 5 s, the options bar after 8 s without interaction (not while a sheet is open).
    LaunchedEffect(state.overlay, state.touch, state.sheet) {
        if (state.sheet != null || state.overlay == Overlay.NONE) return@LaunchedEffect
        delay(if (state.overlay == Overlay.OPTIONS) 8_000 else state.panelsTimeoutSec.coerceAtLeast(1) * 1_000L)
        if (state.sheet == null) state.overlay = Overlay.NONE
    }

    Box(Modifier.fillMaxSize()) {
        // While a new stream opens, the last picture stays (set-top-box style) until the new channel's first frame;
        // if that takes longer than 3 s, or the stream fails, it fades to dark so the previous channel's frame is never
        // mistaken for the new one.
        var veil by remember { mutableStateOf(false) }
        LaunchedEffect(state.awaitingPicture) {
            veil = false
            if (state.awaitingPicture) {
                delay(if (state.blackOnSwitch) 0 else 3_000)
                veil = true
            }
        }
        val failed = state.awaitingPicture && state.message != null
        val veilAlpha by animateFloatAsState(if ((veil || failed) && state.awaitingPicture) (if (state.blackOnSwitch || failed) 1f else 0.85f) else 0f, tween(if (veil || failed) 400 else 150), label = "veil")
        if (veilAlpha > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = veilAlpha)))

        // Gestures on the video: tap shows or hides the info, long press opens the options, double tap seeks (VOD),
        // vertical swipe on the left half sets brightness and on the right half volume. Locked: tap shows the lock.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(state.isLive, state.locked) {
                    detectTapGestures(
                        onTap = {
                            if (state.locked) {
                                state.lockHint++
                                return@detectTapGestures
                            }
                            state.sheet = null
                            state.show(if (state.overlay == Overlay.NONE) Overlay.INFO else Overlay.NONE)
                        },
                        onLongPress = { if (!state.locked) state.show(Overlay.OPTIONS) },
                        onDoubleTap = { offset ->
                            if (state.locked) {
                                state.lockHint++
                            } else if (!state.isLive) {
                                val forward = offset.x > size.width / 2
                                actions.seekBy(if (forward) state.skipMs else -state.skipMs)
                                state.pill = if (forward) "+${state.skipMs / 1000} s" else "−${state.skipMs / 1000} s"
                            } else {
                                state.show(if (state.overlay == Overlay.NONE) Overlay.INFO else Overlay.NONE)
                            }
                        },
                    )
                }
                .pointerInput(state.locked, state.isTv) {
                    if (state.locked || state.isTv) return@pointerInput
                    var brightness = false
                    var active = false
                    detectVerticalDragGestures(
                        onDragStart = { o ->
                            // Edges belong to the system gestures (status bar, navigation).
                            active = o.y > size.height * 0.08f && o.y < size.height * 0.92f
                            brightness = o.x < size.width / 2
                            if (active) {
                                state.sheet = null
                                state.overlay = Overlay.NONE
                            }
                        },
                        onDragEnd = { state.level = null },
                        onDragCancel = { state.level = null },
                        onVerticalDrag = { change, dy ->
                            if (!active) return@detectVerticalDragGestures
                            change.consume()
                            val delta = -dy / (size.height * 0.7f) // a swipe over ~70% of the height covers the range
                            val level = if (brightness) actions.adjustBrightness(delta) else actions.adjustVolume(delta)
                            state.level = LevelState(brightness, level)
                        },
                    )
                },
        )

        LevelIndicator(state)
        LockButton(state)

        // Settings › Appearance › Player › Clock: always shown in the chosen corner.
        if (state.cornerClock.isNotEmpty() && !state.settingsOpen) {
            val corner = when (state.cornerClock) {
                "TOP_LEFT" -> Alignment.TopStart
                "BOTTOM_LEFT" -> Alignment.BottomStart
                "BOTTOM_RIGHT" -> Alignment.BottomEnd
                else -> Alignment.TopEnd
            }
            Box(Modifier.align(corner).padding(horizontal = 24.dp, vertical = 16.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 4.dp)) { Clock() }
        }

        // Recording: a small breathing red dot stays on the picture (also in picture-in-picture); the top bar's
        // REC chip takes over while the info overlay is shown.
        AnimatedVisibility(
            visible = state.recording && state.overlay != Overlay.INFO,
            enter = fadeIn(tween(300)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 16.dp),
        ) {
            RecordingDot()
        }

        // Buffering: a small, quiet spinner, only when it takes long (a slow connection). Opening a channel or a video
        // shows none for 2.5 s, like a set-top box; a stall while playing shows one after a second.
        var slowBuffering by remember { mutableStateOf(false) }
        LaunchedEffect(state.buffering, state.awaitingPicture) {
            slowBuffering = false
            if (state.buffering) {
                delay(if (state.awaitingPicture) 2_500 else 1_000)
                slowBuffering = true
            }
        }
        AnimatedVisibility(
            visible = slowBuffering && state.buffering && state.message == null,
            enter = fadeIn(tween(300)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            CircularProgressIndicator(Modifier.size(34.dp), color = Ui.Text, strokeWidth = 2.dp, trackColor = Color(0x33FFFFFF))
        }

        // Info overlay: top bar + live card and channel strip, or VOD controls.
        AnimatedVisibility(
            // A choice card (Display mode, Audio…) opens over the info, like the design; the channel list hides it.
            visible = state.overlay == Overlay.INFO && (state.sheet == null || state.sheet?.isCard == true) && !state.locked,
            enter = fadeIn(tween(220, easing = Ui.easing)),
            exit = fadeOut(tween(200, easing = Ui.easing)),
        ) {
            Box(Modifier.fillMaxSize()) {
                TopBar(state, actions, castButton, Modifier.align(Alignment.TopCenter))
                if (state.isLive) {
                    LiveBottom(state, actions, Modifier.align(Alignment.BottomCenter).animateEnter())
                } else {
                    VodControls(state, actions)
                }
            }
        }

        // Next episode bubble (last 10 s of a non-final series episode when VOD controls are hidden).
        NextEpisodeBubble(
            state = state,
            actions = actions,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(end = if (state.isTv) 40.dp else 22.dp, bottom = if (state.isTv) 36.dp else 24.dp),
        )

        // Options bar (long press / Menu key).
        AnimatedVisibility(
            visible = state.overlay == Overlay.OPTIONS && (state.sheet == null || state.sheet?.isCard == true) && !state.locked,
            enter = fadeIn(tween(220)) + slideInVertically(tween(320, easing = Ui.easing)) { it / 3 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(240, easing = Ui.easing)) { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            OptionsBar(state, actions)
        }

        // Side sheets: choices on the right; the channel list on the left.
        val sheet = state.sheet
        // Channel list: a dark scrim from the left edge (the video stays visible on the right). Choice cards: no
        // dimming; a tap outside closes the card.
        val listScrim by animateFloatAsState(if (sheet != null && !sheet.isCard) 1f else 0f, tween(240, easing = Ui.easing), label = "listScrim")
        if (listScrim > 0f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = listScrim }
                    .background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.92f), 0.45f to Color.Black.copy(alpha = 0.78f), 0.8f to Color.Black.copy(alpha = 0.35f), 1f to Color.Black.copy(alpha = 0.2f))),
            )
        }
        if (sheet != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { state.sheet = null },
            )
        }
        AnimatedVisibility(
            visible = sheet != null && sheet.isCard,
            enter = fadeIn(tween(180)) + scaleIn(tween(260, easing = Ui.easing), initialScale = 0.9f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f)),
            exit = fadeOut(tween(160)) + scaleOut(tween(200, easing = Ui.easing), targetScale = 0.94f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(end = if (state.isTv) 48.dp else 28.dp, bottom = if (state.isTv) 100.dp else 84.dp),
        ) {
            val shown = remember { mutableStateOf(Sheet.VIDEO) }
            if (sheet != null && sheet.isCard) shown.value = sheet
            ChoiceCard(shown.value, state, actions)
        }
        AnimatedVisibility(
            visible = sheet == Sheet.CHANNELS || sheet == Sheet.RECENT,
            enter = slideInHorizontally(tween(300, easing = Ui.easing)) { -it } + fadeIn(tween(200)),
            exit = slideOutHorizontally(tween(240, easing = Ui.easing)) { -it } + fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            val recent = remember { mutableStateOf(false) }
            if (sheet == Sheet.CHANNELS || sheet == Sheet.RECENT) recent.value = sheet == Sheet.RECENT
            ChannelSheet(state, actions, recent.value)
        }

        // Messages (errors, unsupported audio), feedback pill, number entry. A message with buttons closes an open
        // channel list or side sheet first, so its Retry / Close buttons get the remote's focus.
        LaunchedEffect(state.message) {
            if (state.message?.actions?.isNotEmpty() == true && state.sheet != null) state.sheet = null
        }
        AnimatedVisibility(
            visible = state.message != null,
            enter = fadeIn(tween(220)) + scaleIn(tween(260, easing = Ui.easing), initialScale = 0.94f),
            exit = fadeOut(tween(180)) + scaleOut(tween(200), targetScale = 0.96f),
            modifier = Modifier.align(Alignment.Center),
        ) {
            val last = remember { mutableStateOf<PlayerMessage?>(null) }
            state.message?.let { last.value = it }
            last.value?.let { MessageCard(it) }
        }
        Pill(state, Modifier.align(Alignment.TopCenter).padding(top = 72.dp))
        SeekHint(state, Modifier.align(Alignment.TopCenter).padding(top = 36.dp)) // top: clear of the subtitles
        NumberEntry(state, Modifier.align(Alignment.BottomStart).padding(start = 28.dp, bottom = 28.dp))

        // Programme reminders set in the guide (Watch switches to that channel here).
        if (!state.settingsOpen) PlayerReminderPopups(onWatch = { actions.playRequest(it) })

        // Settings over the playing stream (TV).
        val panel = PlayerHooks.settingsPanel
        if (state.settingsOpen && panel != null) {
            panel({ state.settingsOpen = false }, { destination -> actions.openInApp(destination) })
        }
    }
}

private fun Modifier.animateEnter(): Modifier = this

// ---------------------------------------------------------------------------------------------------------------
// Top bar
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun TopBar(state: PlayerUiState, actions: PlayerActions, castButton: (@Composable () -> Unit)?, modifier: Modifier) {
    // TV live: only the Live badge and the clock (the info block below says the rest); everything else keeps its
    // title on the left and the buttons on the right.
    val liveTv = state.isLive && state.isTv
    Row(
        modifier
            .fillMaxWidth()
            .background(topScrim)
            .padding(start = if (state.isTv) 36.dp else 14.dp, end = if (state.isTv) 40.dp else 16.dp, top = if (state.isTv) 22.dp else 12.dp, bottom = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!liveTv) {
            RoundIcon(PlayerIcons.Close, "Close player", size = 44.dp) { actions.close() }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            if (!state.isLive) {
                Text(state.title, style = Ui.style(18, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    state.subtitle?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = Ui.style(14, color = Ui.TextDim), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    }
                    if (state.infoMedia) state.badges.forEach { b ->
                        Spacer(Modifier.width(8.dp))
                        Badge(b)
                    }
                }
            }
        }
        if (state.recording) {
            RecChip()
            Spacer(Modifier.width(10.dp))
        }
        if (state.isLive) {
            LiveChip()
            Spacer(Modifier.width(16.dp))
        } else if (state.catchup) {
            Focusable({ actions.goLive() }, Modifier, RoundedCornerShape(50), Color(0x33000000), fill = true) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(Ui.Live))
                    Spacer(Modifier.width(7.dp))
                    Text("Go live", style = Ui.style(13, FontWeight.SemiBold, fg(Ui.Text)))
                }
            }
            Spacer(Modifier.width(14.dp))
        }
        if (castButton != null) {
            castButton()
            Spacer(Modifier.width(4.dp))
        }
        if (state.infoClock) Clock()
        if (!state.isTv) {
            Spacer(Modifier.width(6.dp))
            if (!state.isLive) {
                // Phone movies and episodes: the most used options as icons (the same as in the options row).
                RoundIcon(PlayerIcons.Subtitles, "Subtitles", size = 44.dp) { state.sheet = Sheet.SUBTITLES }
                RoundIcon(PlayerIcons.Audio, "Audio", size = 44.dp) { state.sheet = Sheet.AUDIO }
                RoundIcon(PlayerIcons.Aspect, "Display mode", size = 44.dp) { state.sheet = Sheet.ASPECT }
                RoundIcon(PlayerIcons.Lock, "Lock", size = 44.dp) {
                    state.sheet = null
                    state.overlay = Overlay.NONE
                    state.locked = true
                    state.lockHint++
                }
            }
            if (state.canPip) RoundIcon(PlayerIcons.Pip, "Picture-in-picture", size = 44.dp) { actions.enterPip() }
            if (!state.isLive) RoundIcon(PlayerIcons.More, "Player options", size = 44.dp) { state.show(Overlay.OPTIONS) }
        } else if (!state.isLive) {
            Spacer(Modifier.width(6.dp))
            RoundIcon(PlayerIcons.More, "Player options", size = 44.dp) { state.show(Overlay.OPTIONS) }
        }
    }
}

@Composable
private fun LiveChip() {
    Row(
        Modifier
            .height(26.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(Ui.Live)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White))
        Spacer(Modifier.width(6.dp))
        Text("Live", style = Ui.style(13, FontWeight.SemiBold, Color.White))
    }
}

/** Breathing red dot with a soft glow: the stream on screen is being recorded. */
@Composable
private fun RecordingDot() {
    val transition = rememberInfiniteTransition(label = "recDot")
    val alpha by transition.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "alpha")
    val glow by transition.animateFloat(1f, 1.9f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "glow")
    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(10.dp)
                .graphicsLayer { scaleX = glow; scaleY = glow; this.alpha = (1.9f - glow) * 0.5f }
                .clip(CircleShape)
                .background(Ui.Live),
        )
        Box(Modifier.size(10.dp).clip(CircleShape).background(Ui.Live.copy(alpha = alpha)))
    }
}

/** Shown while the channel on screen is being recorded. */
@Composable
private fun RecChip() {
    val pulse by rememberInfiniteTransition(label = "rec").animateFloat(
        0.35f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "dot",
    )
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Ui.Live.copy(alpha = 0.2f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(Ui.Live.copy(alpha = pulse)))
        Spacer(Modifier.width(5.dp))
        Text("REC", style = Ui.style(10, FontWeight.Bold))
    }
}

@Composable
private fun Clock() {
    val format = rememberClockFormat()
    var now by remember { mutableLongStateOf(nowMs()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = nowMs()
            delay(15_000)
        }
    }
    Text(format.format(now), style = Ui.style(17, FontWeight.Medium, Ui.Text))
}

// ---------------------------------------------------------------------------------------------------------------
// Live: programme card + channel strip
// ---------------------------------------------------------------------------------------------------------------

/**
 * Live info (TV and phone): channel logo, "number, group", the channel name, the programme with its time and
 * progress, the next programme on the right; then a row of nearby channels and a row of round action buttons.
 */
@Composable
private fun LiveBottom(state: PlayerUiState, actions: PlayerActions, modifier: Modifier) {
    val format = rememberClockFormat()
    val now = nowMs()
    val current = state.programmes.firstOrNull { it.startMs <= now && it.stopMs > now }
    val next = state.programmes.firstOrNull { it.startMs >= (current?.stopMs ?: now) }
    val channel = state.channel
    val tv = state.isTv
    val side = if (tv) 40.dp else 22.dp
    Column(
        modifier
            .fillMaxWidth()
            .then(
                if (state.infoCard) {
                    // Card style: a rounded panel with a margin, the picture visible around it.
                    Modifier.padding(horizontal = 28.dp, vertical = 18.dp).clip(RoundedCornerShape(16.dp)).background(Ui.GlassStrong).padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 14.dp)
                } else {
                    Modifier.background(bottomScrim)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(start = side, end = side, top = if (tv) 40.dp else 24.dp, bottom = if (tv) 18.dp else 8.dp)
                },
            ),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Logo(channel, if (tv) 48.dp else 38.dp, corner = if (tv) 10.dp else 8.dp)
            Spacer(Modifier.width(if (tv) 14.dp else 12.dp))
            Column(Modifier.weight(1f)) {
                val line = listOfNotNull(channel?.number?.toString(), state.groupLabel.takeIf { state.infoGroup && it.isNotEmpty() }).joinToString(", ")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (line.isNotEmpty()) Text(line, style = Ui.style(12, color = Ui.TextDim), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (state.infoMedia) state.badges.forEach { b ->
                        Spacer(Modifier.width(8.dp))
                        Badge(b)
                    }
                }
                Text(
                    channel?.name ?: state.title,
                    style = Ui.style(if (tv) 22 else 17, FontWeight.SemiBold).copy(lineHeight = (if (tv) 28 else 21).sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (current != null) {
                        Text(current.title, style = Ui.style(14, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).widthIn(min = 120.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("${format.format(current.startMs)} – ${format.format(current.stopMs)}", style = Ui.style(13, color = Ui.TextDim), maxLines = 1)
                        Spacer(Modifier.width(12.dp))
                        ThinProgress((now - current.startMs).toFloat() / (current.stopMs - current.startMs).coerceAtLeast(1), Modifier.width(if (tv) 120.dp else 96.dp))
                    }
                }
            }
            if (next != null && state.infoNext) {
                Spacer(Modifier.width(16.dp))
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.widthIn(max = if (tv) 300.dp else 240.dp)) {
                    Text("Next", style = Ui.style(12, color = Ui.TextDim))
                    Text("${next.title}, ${format.format(next.startMs)}", style = Ui.style(14, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        val description = current?.description?.takeIf { it.isNotBlank() && state.programText && (!state.programTextOnSwitchOnly || now - state.switchedAt < 8_000) }
        if (description != null) Text(description, style = Ui.style(if (tv) 13 else 12, color = Ui.TextDim), maxLines = if (tv) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = if (tv) 62.dp else 50.dp, top = if (tv) 6.dp else 3.dp))

        // TV: programme progress with a LIVE button, hidden until Up is pressed on the channel row.
        var seekShown by remember { mutableStateOf(tv && state.liveBehindMs > 5_000) }
        val seekFocus = remember { FocusRequester() }
        LaunchedEffect(seekShown) {
            if (seekShown) {
                delay(60)
                runCatching { seekFocus.requestFocus() }
            }
        }
        if (tv) {
            AnimatedVisibility(seekShown, enter = fadeIn(tween(160)) + expandVertically(tween(180)), exit = fadeOut(tween(120)) + shrinkVertically(tween(160))) {
                Column {
                    Spacer(Modifier.height(10.dp))
                    LiveSeekRow(state, actions, current, seekFocus)
                }
            }
        }
        Spacer(Modifier.height(if (tv) 10.dp else 8.dp))
        Box(
            Modifier.onPreviewKeyEvent { e ->
                if (tv && !seekShown && e.key == Key.DirectionUp && e.type == KeyEventType.KeyDown) {
                    state.touch++
                    seekShown = true
                    true
                } else {
                    false
                }
            },
        ) { ChannelStrip(state, actions) }
        Spacer(Modifier.height(if (tv) 10.dp else 6.dp))
        if (tv) {
            Box(
                Modifier.onPreviewKeyEvent { e ->
                    if (state.sheet == null && e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
                        state.show(Overlay.OPTIONS)
                        true
                    } else {
                        false
                    }
                },
            ) { TvPlayerActionRail(state, actions) }
        } else {
            ActionRow(phoneLiveActions(state, actions), state, focusFirst = false)
        }
    }
}

/**
 * Live progress bar (TV): the programme on air from start to end and where the picture is. It only shows progress;
 * Left/Right do not seek on live channels. The LIVE button (the one focusable item) returns to live when the picture
 * is behind it (after a rewind with the RW key or a catch-up jump).
 */
@Composable
private fun LiveSeekRow(state: PlayerUiState, actions: PlayerActions, programme: Programme?, liveFocus: FocusRequester) {
    val format = rememberClockFormat()
    val now = nowMs()
    val start = programme?.startMs ?: (now - 60 * 60_000L)
    val end = programme?.stopMs?.coerceAtLeast(now) ?: now
    val shown = now - state.liveBehindMs
    val fraction = { t: Long -> ((t - start).toFloat() / (end - start).coerceAtLeast(1)).coerceIn(0f, 1f) }
    val live = state.liveBehindMs < 5_000
    Row(verticalAlignment = Alignment.CenterVertically) {
        Focusable(
            onClick = { state.touch++; actions.jumpToLive() },
            modifier = Modifier.height(26.dp).width(62.dp).focusRequester(liveFocus),
            shape = RoundedCornerShape(6.dp),
            background = if (live) Ui.Live.copy(alpha = 0.85f) else Color(0x33FFFFFF),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("● LIVE", style = Ui.style(10, FontWeight.Bold)) }
        }
        Spacer(Modifier.width(12.dp))
        Text(format.format(start), style = Ui.style(10, color = Ui.TextFaint))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).height(22.dp), contentAlignment = Alignment.CenterStart) {
            Canvas(Modifier.fillMaxWidth().height(3.dp)) {
                val r = CornerRadius(size.height / 2, size.height / 2)
                drawRoundRect(Color(0x33FFFFFF), cornerRadius = r)
                drawRoundRect(Color(0x55FFFFFF), size = Size(size.width * fraction(now), size.height), cornerRadius = r)
                drawRoundRect(Ui.Text, size = Size(size.width * fraction(shown), size.height), cornerRadius = r)
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (!live) "−" + (state.liveBehindMs / 60_000).toString() + " min · " + format.format(shown) else format.format(end),
            style = Ui.style(10, color = Ui.TextFaint),
        )
    }
}
/** TV live action buttons (same actions as before): round icons, the focused one widens to show its label. */
@Composable
private fun TvPlayerActionRail(state: PlayerUiState, actions: PlayerActions) {
    val openApp = rememberOpenApp()
    val items = buildList {
        add(ActionItem(PlayerIcons.Channels, "Guide") {
            openApp(PlayerHooks.Destination.GUIDE)
            actions.close()
        })
        add(ActionItem(PlayerIcons.Recent, "Recent", state.sheet == Sheet.RECENT) { state.sheet = Sheet.RECENT })
        add(ActionItem(PlayerIcons.Multiview, "Multiview") { actions.openMultiview() })
        if (state.catchupAvailable) add(ActionItem(PlayerIcons.History, "Catch-up", state.sheet == Sheet.CATCH_UP) { state.sheet = Sheet.CATCH_UP })
        add(ActionItem(PlayerIcons.Record, if (state.recording) "Recording" else "Record", state.sheet == Sheet.RECORD) { state.sheet = Sheet.RECORD })
        add(ActionItem(PlayerIcons.Video, "Video", state.sheet == Sheet.VIDEO) { state.sheet = Sheet.VIDEO })
        add(ActionItem(PlayerIcons.Audio, "Audio", state.sheet == Sheet.AUDIO) { state.sheet = Sheet.AUDIO })
        add(ActionItem(PlayerIcons.Subtitles, "Subtitles", state.sheet == Sheet.SUBTITLES) { state.sheet = Sheet.SUBTITLES })
        add(ActionItem(PlayerIcons.Aspect, "Display mode", state.sheet == Sheet.ASPECT) { state.sheet = Sheet.ASPECT })
        add(ActionItem(PlayerIcons.Sleep, "Sleep", state.sheet == Sheet.SLEEP) { state.sheet = Sheet.SLEEP })
        add(ActionItem(PlayerIcons.Lock, "Lock") { state.sheet = null; state.overlay = Overlay.NONE; state.locked = true; state.lockHint++ })
        add(ActionItem(PlayerIcons.Settings, "Settings") { actions.openSettings() })
    }.filterNot { menuIdOf(it.label) in state.menuHidden }
    ActionRow(items, state, focusFirst = false)
}

/** One round action button: icon, a label when it is focused (TV) or the active / first one (phone). */
private data class ActionItem(val icon: ImageVector, val label: String, val active: Boolean = false, val onClick: () -> Unit)

@Composable
private fun ActionRow(items: List<ActionItem>, state: PlayerUiState, focusFirst: Boolean) {
    val requesters = remember(items.size) { List(items.size) { FocusRequester() } }
    LaunchedEffect(Unit) {
        if (focusFirst && requesters.isNotEmpty()) {
            delay(60)
            runCatching { requesters[0].requestFocus() }
        }
    }
    // A choice card opened from this row closes: the remote goes back to the button that opened it.
    val cardOpen = state.sheet != null
    LaunchedEffect(cardOpen) {
        if (state.isTv && !cardOpen && state.railFocus in requesters.indices) {
            delay(80)
            runCatching { requesters[state.railFocus].requestFocus() }
        }
    }
    val anyActive = items.any { it.active }
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        contentPadding = PaddingValues(vertical = 4.dp, horizontal = 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        itemsIndexed(items, key = { _, it -> it.label }) { index, item ->
            ActionButton(
                item,
                labelled = if (state.isTv) null else (item.active || (!anyActive && index == 0)),
                size = if (state.isTv) 42.dp else 38.dp,
                modifier = Modifier.focusRequester(requesters[index]),
                onFocus = { if (it) state.railFocus = index },
            ) {
                state.touch++
                item.onClick()
            }
        }
    }
}

@Composable
private fun ActionButton(item: ActionItem, labelled: Boolean?, size: Dp, modifier: Modifier, onFocus: (Boolean) -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val expanded = labelled ?: (focused || item.active)
    Focusable(
        onClick,
        modifier.height(size),
        CircleShape,
        background = if (labelled == true) Ui.Primary else Color.Black.copy(alpha = 0.5f),
        fill = true,
        onFocus = { focused = it; onFocus(it) },
    ) {
        val tint = if (labelled == true) Ui.OnPrimary else fg(Ui.Text)
        Row(
            Modifier
                .fillMaxHeight()
                .animateContentSize(tween(220, easing = Ui.easing))
                .then(if (expanded) Modifier.padding(horizontal = 16.dp) else Modifier.width(size)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(item.icon, item.label, tint = tint, modifier = Modifier.size(19.dp))
            if (expanded) {
                Spacer(Modifier.width(8.dp))
                Text(item.label, style = Ui.style(14, FontWeight.Medium, tint), maxLines = 1)
            }
        }
    }
}

/** Phone live: the channel list and recent channels first, then every player option (the same as the options row). */
private fun phoneLiveActions(state: PlayerUiState, actions: PlayerActions): List<ActionItem> =
    listOf(
        ActionItem(PlayerIcons.Channels, "Channels", state.sheet == Sheet.CHANNELS) { state.sheet = Sheet.CHANNELS },
        ActionItem(PlayerIcons.Recent, "Recent", state.sheet == Sheet.RECENT) { state.sheet = Sheet.RECENT },
    ) + optionActions(state, actions)

@Composable
private fun ChannelStrip(state: PlayerUiState, actions: PlayerActions) {
    val channels = state.channels
    val currentIndex = channels.indexOfFirst { it.id == state.channel?.id }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 2).coerceAtLeast(0))
    val focus = remember { FocusRequester() }
    LaunchedEffect(state.channel?.id) {
        if (currentIndex >= 0) listState.animateScrollToItem((currentIndex - 2).coerceAtLeast(0))
    }
    LaunchedEffect(Unit) {
        if (state.isTv) {
            delay(80)
            runCatching { focus.requestFocus() }
        }
    }
    // A card closed while the remote was on this row: back to the playing channel.
    val cardOpen = state.sheet != null
    LaunchedEffect(cardOpen) {
        if (state.isTv && !cardOpen && state.railFocus == -1) {
            delay(80)
            runCatching { focus.requestFocus() }
        }
    }
    val cardWidth = if (state.isTv) 150.dp else 160.dp
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 2.dp),
    ) {
        itemsIndexed(channels, key = { _, c -> c.id }) { _, c ->
            val playing = c.id == state.channel?.id
            ChannelCard(
                height = if (state.isTv) 46.dp else 40.dp,
                channel = c,
                now = c.epgChannelId?.let { state.nowPlaying[it] }?.title,
                playing = playing,
                width = cardWidth,
                modifier = (if (playing) Modifier.focusRequester(focus) else Modifier).onFocusChanged { if (it.isFocused) state.railFocus = -1 },
            ) {
                state.touch++
                actions.playChannel(c)
            }
        }
    }
}

@Composable
private fun ChannelCard(channel: Channel, now: String?, playing: Boolean, width: Dp, modifier: Modifier, height: Dp = 46.dp, onClick: () -> Unit) {
    Focusable(
        onClick,
        modifier.size(width = width, height = height),
        shape = RoundedCornerShape(10.dp),
        background = if (playing) Ui.Primary.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.5f),
        selected = playing,
        fill = true,
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(channel, 28.dp, corner = 6.dp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(channel.name, style = Ui.style(13, FontWeight.Medium, fg(Ui.Text)).copy(lineHeight = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(now ?: "No information", style = Ui.style(11, color = fg(if (now == null) Ui.TextFaint else Ui.TextDim, dim = true)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Logo(channel: Channel?, size: Dp, corner: Dp = 10.dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(Color(0x14FFFFFF)),
        contentAlignment = Alignment.Center,
    ) {
        val initials = channel?.name.orEmpty().split(' ', '-', '|', '.', ':')
            .mapNotNull { w -> w.firstOrNull { it.isLetterOrDigit() } }.take(2).joinToString("") { it.uppercase() }
        Text(initials, style = Ui.style(if (size > 40.dp) 15 else 9, FontWeight.SemiBold, Ui.TextFaint))
        channel?.logo?.takeIf { it.isNotBlank() }?.let { url ->
            AsyncImage(url, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(size / 10))
        }
    }
}

@Composable
private fun Badge(text: String) {
    Text(
        text,
        style = Ui.style(11, FontWeight.Medium, Ui.TextDim).copy(lineHeight = 14.sp),
        modifier = Modifier
            .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(5.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

@Composable
private fun ThinProgress(fraction: Float, modifier: Modifier) {
    Canvas(modifier.height(3.dp)) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(Color(0x40FFFFFF), cornerRadius = r)
        drawRoundRect(Ui.Primary, size = Size(size.width * fraction.coerceIn(0f, 1f), size.height), cornerRadius = r)
    }
}

// ---------------------------------------------------------------------------------------------------------------
// VOD controls
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun VodControls(state: PlayerUiState, actions: PlayerActions) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { focus.requestFocus() }
    }
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
            SkipButton(PlayerIcons.Rewind, "Back ${state.skipMs / 1000} seconds") { actions.seekBy(-state.skipMs); state.touch++ }
            Spacer(Modifier.width(44.dp))
            Focusable(
                onClick = { actions.togglePlay(); state.touch++ },
                modifier = Modifier.size(60.dp).focusRequester(focus),
                shape = CircleShape,
                background = Color.Black.copy(alpha = 0.45f),
                fill = true,
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(if (state.playing) PlayerIcons.Pause else PlayerIcons.Play, if (state.playing) "Pause" else "Play", tint = fg(Ui.Text), modifier = Modifier.size(28.dp))
                }
            }
            Spacer(Modifier.width(44.dp))
            SkipButton(PlayerIcons.Forward, "Forward ${state.skipMs / 1000} seconds") { actions.seekBy(state.skipMs); state.touch++ }
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(bottomScrim)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = if (state.isTv) 40.dp else 22.dp, end = if (state.isTv) 40.dp else 22.dp, top = 32.dp, bottom = if (state.isTv) 18.dp else 10.dp),
        ) {
            if (state.hasNext) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Focusable({ actions.nextEpisode() }, Modifier, shape = RoundedCornerShape(50), background = Color.Black.copy(alpha = 0.5f), fill = true) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(PlayerIcons.Next, null, tint = fg(Ui.Text), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(state.nextEpisodeLabel ?: "Next episode", style = Ui.style(14, FontWeight.Medium, fg(Ui.Text)))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            // Quick options under the seek bar (the same actions as in the options row).
            val chips = buildList {
                add(Triple(PlayerIcons.Speed, "Speed", if (state.speed == 1f) "Normal" else "${state.speed}×") to { state.sheet = Sheet.SPEED })
                add(Triple(PlayerIcons.Sleep, "Sleep timer", state.sleepLabel) to { state.sheet = Sheet.SLEEP })
                add(Triple(if (state.favourite) PlayerIcons.HeartFilled else PlayerIcons.Heart, "Favourite", null) to { actions.toggleFavourite() })
                if (state.downloadable) add(Triple(PlayerIcons.Download, "Download", null) to { actions.download() })
            }.filterNot { menuIdOf(it.first.second) in state.menuHidden }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatPlayTime(state.positionMs), style = Ui.style(13, FontWeight.Medium))
                Spacer(Modifier.width(12.dp))
                SeekBar(
                    state = state,
                    actions = actions,
                    modifier = Modifier.weight(1f).let { base ->
                        if (chips.isEmpty()) {
                            base.onPreviewKeyEvent { e ->
                                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
                                    state.sheet = null
                                    state.show(Overlay.OPTIONS)
                                    true
                                } else {
                                    false
                                }
                            }
                        } else {
                            base
                        }
                    },
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    if (state.durationMs > 0) "−" + formatPlayTime((state.durationMs - state.positionMs).coerceAtLeast(0)) else "--:--",
                    style = Ui.style(13, FontWeight.Medium),
                )
            }
            if (chips.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
                            state.sheet = null
                            state.show(Overlay.OPTIONS)
                            true
                        } else {
                            false
                        }
                    },
                ) {
                    chips.forEach { (info, onClick) ->
                        val (icon, label, value) = info
                        Focusable({ state.touch++; onClick() }, Modifier.height(36.dp), RoundedCornerShape(50), Color.Black.copy(alpha = 0.5f), fill = true) {
                            Row(Modifier.fillMaxHeight().padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(icon, null, tint = fg(Ui.Text), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(label, style = Ui.style(13, FontWeight.Medium, fg(Ui.Text)), maxLines = 1)
                                if (value != null) {
                                    Spacer(Modifier.width(7.dp))
                                    Text(value, style = Ui.style(13, color = fg(Ui.TextDim, dim = true)), maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NextEpisodeBubble(state: PlayerUiState, actions: PlayerActions, modifier: Modifier) {
    val visible = state.nextPromptVisible
    var lastLabel by remember { mutableStateOf("") }
    state.nextEpisodeLabel?.let { lastLabel = it }

    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val progress = remember { androidx.compose.animation.core.Animatable(0f) }
    var seekVersion by remember { mutableIntStateOf(0) }

    LaunchedEffect(visible) {
        if (visible) {
            delay(60)
            runCatching { focus.requestFocus() }
        }
    }
    LaunchedEffect(visible, state.playing, state.nextEpisodeLabel, seekVersion) {
        if (!visible) {
            progress.snapTo(0f)
            return@LaunchedEffect
        }
        val rem = state.nextRemainingMs.coerceIn(1L, 10_000L)
        val start = ((10_000L - rem).toFloat() / 10_000f).coerceIn(0f, 1f)
        progress.snapTo(start)
        if (state.playing) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = rem.toInt(), easing = androidx.compose.animation.core.LinearEasing),
            )
        }
    }
    LaunchedEffect(state.positionMs, visible) {
        if (!visible) return@LaunchedEffect
        val expected = ((10_000L - state.nextRemainingMs).toFloat() / 10_000f).coerceIn(0f, 1f)
        if (kotlin.math.abs(progress.value - expected) > 0.08f) seekVersion++
    }

    AnimatedVisibility(
        visible = visible && lastLabel.isNotEmpty(),
        enter = fadeIn(tween(220)) + scaleIn(tween(260, easing = Ui.easing), initialScale = 0.92f),
        exit = fadeOut(tween(180)) + scaleOut(tween(200, easing = Ui.easing), targetScale = 0.94f),
        modifier = modifier,
    ) {
        val shape = RoundedCornerShape(50)
        val scale by animateFloatAsState(if (focused) 1.04f else 1f, tween(160, easing = Ui.easing), label = "nextBubbleScale")
        Box(
            Modifier
                .scale(scale)
                .clip(shape)
                .background(Ui.GlassStrong)
                .border(if (focused) 2.dp else 1.5.dp, if (focused) Ui.Accent else Ui.Hairline, shape)
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = androidx.compose.material3.ripple(color = Color.White),
                ) { actions.nextEpisode() },
        ) {
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(PlayerIcons.Next, null, tint = Ui.Text, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(lastLabel, style = Ui.style(14, FontWeight.SemiBold, Ui.Text))
            }
            Row(
                Modifier
                    .matchParentSize()
                    .drawWithContent {
                        val right = size.width * progress.value.coerceIn(0f, 1f)
                        if (right > 0f) {
                            clipRect(right = right) {
                                drawRect(Ui.Primary)
                                this@drawWithContent.drawContent()
                            }
                        }
                    }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(PlayerIcons.Next, null, tint = Ui.OnPrimary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(lastLabel, style = Ui.style(14, FontWeight.SemiBold, Ui.OnPrimary))
            }
        }
    }
}

@Composable
private fun SkipButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Focusable(onClick, Modifier.size(50.dp), shape = CircleShape, background = Color.Transparent, fill = true) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, description, tint = fg(Ui.Text), modifier = Modifier.size(30.dp))
            Text("10", style = Ui.style(8, FontWeight.SemiBold, fg(Ui.Text)), modifier = Modifier.padding(top = 3.dp))
        }
    }
}

/** Thin seek bar: 3 dp line, small thumb that grows while dragging; Left/Right keys seek 10 s on TV. */
@Composable
private fun SeekBar(state: PlayerUiState, actions: PlayerActions, modifier: Modifier) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var focused by remember { mutableStateOf(false) }
    val duration = state.durationMs.coerceAtLeast(1)
    val fraction = dragFraction ?: (state.positionMs.toFloat() / duration)
    val thumb by animateFloatAsState(if (dragFraction != null || focused) 6f else 4f, tween(160), label = "thumb")
    Canvas(
        modifier
            .height(18.dp)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> { actions.seekBy(-state.skipMs); state.touch++; true }
                    Key.DirectionRight -> { actions.seekBy(state.skipMs); state.touch++; true }
                    else -> false
                }
            }
            .focusable()
            .pointerInput(duration) {
                detectTapGestures { o ->
                    actions.seekTo((o.x / size.width * duration).toLong())
                    state.touch++
                }
            }
            .pointerInput(duration) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragFraction = (o.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        dragFraction?.let { actions.seekTo((it * duration).toLong()) }
                        dragFraction = null
                    },
                    onDragCancel = { dragFraction = null },
                    onHorizontalDrag = { change, _ ->
                        dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        state.positionMs = ((dragFraction ?: 0f) * duration).toLong()
                        state.touch++
                    },
                )
            },
    ) {
        val h = 3.dp.toPx()
        val y = size.height / 2
        val r = CornerRadius(h / 2, h / 2)
        drawRoundRect(Color(0x2EFFFFFF), topLeft = Offset(0f, y - h / 2), size = Size(size.width, h), cornerRadius = r)
        val buffered = (state.bufferedMs.toFloat() / duration).coerceIn(0f, 1f)
        drawRoundRect(Color(0x4DFFFFFF), topLeft = Offset(0f, y - h / 2), size = Size(size.width * buffered, h), cornerRadius = r)
        drawRoundRect(Ui.Primary, topLeft = Offset(0f, y - h / 2), size = Size(size.width * fraction.coerceIn(0f, 1f), h), cornerRadius = r)
        drawCircle(if (focused) Ui.Accent else Ui.Primary, radius = thumb.dp.toPx(), center = Offset(size.width * fraction.coerceIn(0f, 1f), y))
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Options bar
// ---------------------------------------------------------------------------------------------------------------

/**
 * Player menu buttons that Settings › Appearance › Player › Menu can hide (id to label). Settings itself always
 * stays, so Settings can always be reached.
 */
val PlayerMenuButtons: List<Pair<String, String>> = listOf(
    "guide" to "TV guide", "recent" to "Recently watched", "multiview" to "Multiview", "pip" to "Picture-in-picture",
    "record" to "Record", "download" to "Download", "catchup" to "Catch-up", "lock" to "Lock", "video" to "Video tracks",
    "audio" to "Audio tracks", "audiodelay" to "Audio offset", "subtitles" to "Subtitles", "picture" to "Display mode",
    "speed" to "Speed", "sleep" to "Sleep timer", "favourite" to "Change favourite status", "options" to "Channel options",
)

internal fun menuIdOf(label: String): String = when (label) {
    "Guide" -> "guide"
    "Recent" -> "recent"
    "Multiview" -> "multiview"
    "Picture-in-picture" -> "pip"
    "Record", "Recording" -> "record"
    "Download" -> "download"
    "Catch-up" -> "catchup"
    "Lock" -> "lock"
    "Video" -> "video"
    "Audio" -> "audio"
    "Audio delay" -> "audiodelay"
    "Subtitles" -> "subtitles"
    "Picture" -> "picture"
    "Speed" -> "speed"
    "Sleep timer", "Sleep" -> "sleep"
    "Favourite" -> "favourite"
    "Channel options", "Stream options" -> "options"
    else -> label
}



/** Every player option for the options row (long press / Menu key; the phone live row uses the same list). */
private fun optionActions(state: PlayerUiState, actions: PlayerActions): List<ActionItem> = buildList {
    if (state.isLive) add(ActionItem(PlayerIcons.Multiview, "Multiview") { actions.openMultiview() })
    if (state.canPip) add(ActionItem(PlayerIcons.Pip, "Picture-in-picture") { actions.enterPip() })
    if (state.isLive) add(ActionItem(PlayerIcons.Record, if (state.recording) "Recording" else "Record", state.sheet == Sheet.RECORD) { state.sheet = Sheet.RECORD })
    if (state.downloadable) add(ActionItem(PlayerIcons.Download, "Download") { actions.download() })
    if (state.catchupAvailable && (state.isLive || state.catchup)) add(ActionItem(PlayerIcons.History, "Catch-up", state.sheet == Sheet.CATCH_UP) { state.sheet = Sheet.CATCH_UP })
    add(ActionItem(PlayerIcons.Lock, "Lock") {
        state.sheet = null
        state.overlay = Overlay.NONE
        state.locked = true
        state.lockHint++
    })
    add(ActionItem(PlayerIcons.Video, "Video", state.sheet == Sheet.VIDEO) { state.sheet = Sheet.VIDEO })
    add(ActionItem(PlayerIcons.Audio, "Audio", state.sheet == Sheet.AUDIO) { state.sheet = Sheet.AUDIO })
    add(ActionItem(PlayerIcons.AudioDelay, "Audio delay", state.sheet == Sheet.AUDIO_DELAY) { state.sheet = Sheet.AUDIO_DELAY })
    add(ActionItem(PlayerIcons.Subtitles, "Subtitles", state.sheet == Sheet.SUBTITLES) { state.sheet = Sheet.SUBTITLES })
    add(ActionItem(PlayerIcons.Aspect, "Display mode", state.sheet == Sheet.ASPECT) { state.sheet = Sheet.ASPECT })
    if (!state.isLive) add(ActionItem(PlayerIcons.Speed, "Speed", state.sheet == Sheet.SPEED) { state.sheet = Sheet.SPEED })
    add(ActionItem(PlayerIcons.Sleep, "Sleep timer", state.sheet == Sheet.SLEEP) { state.sheet = Sheet.SLEEP })
    add(ActionItem(if (state.favourite) PlayerIcons.HeartFilled else PlayerIcons.Heart, "Favourite") { actions.toggleFavourite() })
    add(ActionItem(PlayerIcons.Tune, if (state.isLive) "Channel options" else "Stream options", state.sheet == Sheet.STREAM_OPTIONS) { state.sheet = Sheet.STREAM_OPTIONS })
    add(ActionItem(PlayerIcons.Settings, "Settings") { actions.openSettings() })
}.filterNot { menuIdOf(it.label) in state.menuHidden }

@Composable
private fun OptionsBar(state: PlayerUiState, actions: PlayerActions) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(bottomScrim)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = if (state.isTv) 48.dp else 28.dp, end = if (state.isTv) 48.dp else 28.dp, top = 64.dp, bottom = if (state.isTv) 24.dp else 14.dp)
            .onPreviewKeyEvent { e ->
                if (state.sheet == null && e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) {
                    state.show(Overlay.INFO)
                    true
                } else {
                    false
                }
            },
    ) {
        ActionRow(optionActions(state, actions), state, focusFirst = true)
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Side sheets
// ---------------------------------------------------------------------------------------------------------------

/** Header and width of the side panels beside the channel list (TV and phone); no box, the scrim is behind. */
@Composable
private fun SheetFrame(title: String, modifier: Modifier, wide: Boolean = false, content: @Composable () -> Unit) {
    // Explicit width (inside the slide animation the panel gets unbounded width).
    val screen = screenWidthDp()
    val width = minOf(if (wide) 320 else 280, (screen * 0.45f).toInt())
    Column(
        modifier
            .fillMaxHeight()
            .width(width.dp)
            .padding(top = 28.dp),
    ) {
        Text(title, style = Ui.style(16, color = Ui.TextDim), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp))
        Spacer(Modifier.height(12.dp))
        content()
    }
}

private val Sheet.isCard: Boolean get() = this != Sheet.CHANNELS && this != Sheet.RECENT

/** A compact card in the bottom-right corner for one option (Display mode, Audio, Subtitles…), the video around it. */
@Composable
private fun ChoiceCard(sheet: Sheet, state: PlayerUiState, actions: PlayerActions) {
    val screenH = screenHeightDp()
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .width(300.dp)
            .heightIn(max = (screenH - if (state.isTv) 170 else 130).coerceAtLeast(200).dp)
            .clip(shape)
            .background(Ui.Solid)
            .border(1.dp, Ui.Hairline, shape)
            // The remote stays in the card while it is open (Back closes it).
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup()
            .padding(top = 16.dp, bottom = 10.dp),
    ) {
        Text(sheet.title, style = Ui.style(18, FontWeight.SemiBold), modifier = Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(8.dp))
        if (sheet == Sheet.AUDIO_DELAY) {
            AudioDelayContent(state, actions)
            Spacer(Modifier.height(8.dp))
            return@Column
        }
        // Rebuilt when the player state the rows depend on changes.
        val choices = remember(sheet, state.videoLabel, state.audioLabel, state.subtitleLabel, state.aspectLabel, state.sleepLabel, state.speed, state.touch) { actions.choices(sheet) }
        val focus = remember { FocusRequester() }
        val first = choices.indexOfFirst { it.selected }.coerceAtLeast(0)
        LaunchedEffect(sheet) {
            delay(80)
            runCatching { focus.requestFocus() }
        }
        // After a set of radio rows, an action row ("Apply to all…") sits below a divider.
        val hasRadio = choices.any { it.radio }
        val dividerAt = if (hasRadio) choices.indexOfFirst { !it.radio } else -1
        LazyColumn(contentPadding = PaddingValues(bottom = 4.dp)) {
            itemsIndexed(choices) { index, c ->
                if (index == dividerAt && index > 0) {
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(Ui.Hairline))
                }
                ChoiceRow(c, if (index == first) Modifier.focusRequester(focus) else Modifier) {
                    c.onPick?.invoke()
                    state.touch++
                }
            }
        }
    }
}

@Composable
private fun SideSheet(sheet: Sheet, state: PlayerUiState, actions: PlayerActions) = ChoiceCard(sheet, state, actions)

@Composable
private fun ChoiceRow(choice: Choice, modifier: Modifier, onClick: () -> Unit) {
    val enabled = choice.onPick != null
    Focusable(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp),
        shape = RoundedCornerShape(12.dp),
        background = Color.Transparent,
        enabled = enabled,
        fill = true,
        scaleOnFocus = 1.02f,
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (choice.radio) {
                val ring = fg(if (choice.selected) Ui.Primary else Ui.TextDim)
                Box(Modifier.size(20.dp).border(1.75.dp, ring, CircleShape), contentAlignment = Alignment.Center) {
                    if (choice.selected) Box(Modifier.size(10.dp).background(ring, CircleShape))
                }
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    choice.label,
                    style = Ui.style(16, if (choice.selected) FontWeight.SemiBold else FontWeight.Normal, fg(when { choice.selected -> Ui.Accent; enabled -> Ui.Text; else -> Ui.TextDim })),
                )
                if (!choice.radio) choice.detail?.let { Text(it, style = Ui.style(12, color = fg(Ui.TextFaint, dim = true))) }
            }
            if (choice.selected) Icon(PlayerIcons.Check, "Selected", tint = fg(Ui.Accent), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun AudioDelayContent(state: PlayerUiState, actions: PlayerActions) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { focus.requestFocus() }
    }
    Column(Modifier.padding(horizontal = 22.dp)) {
        Text("Use when the sound is ahead of or behind the picture.", style = Ui.style(12, color = Ui.TextDim))
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
            Focusable({ actions.setAudioDelay(state.audioDelayMs - 50) }, Modifier.size(44.dp).focusRequester(focus), CircleShape, Ui.Hover) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("−", style = Ui.style(20, FontWeight.Medium)) }
            }
            Text(
                "${if (state.audioDelayMs > 0) "+" else ""}${state.audioDelayMs} ms",
                style = Ui.style(20, FontWeight.SemiBold),
                modifier = Modifier.width(130.dp).padding(horizontal = 8.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Focusable({ actions.setAudioDelay(state.audioDelayMs + 50) }, Modifier.size(44.dp), CircleShape, Ui.Hover) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("+", style = Ui.style(20, FontWeight.Medium)) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("+ delays the sound, − brings it forward", style = Ui.style(11, color = Ui.TextFaint), modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        if (state.audioDelayMs != 0) {
            Focusable({ actions.setAudioDelay(0) }, Modifier.align(Alignment.CenterHorizontally), RoundedCornerShape(50), Ui.Hover) {
                Text("Reset", style = Ui.style(13, FontWeight.Medium), modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
            }
        }
    }
}

@Composable
private fun ChannelSheet(state: PlayerUiState, actions: PlayerActions, recent: Boolean) {
    val list = if (recent) state.recent else state.channels
    val currentIndex = list.indexOfFirst { it.id == state.channel?.id }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 3).coerceAtLeast(0))
    val focus = remember { FocusRequester() }
    // Each channel row can be focused again from the programmes beside it (Left).
    val rowFocus = remember { HashMap<String, FocusRequester>() }
    val programmesFocus = remember { FocusRequester() }
    LaunchedEffect(recent) {
        delay(80)
        runCatching { focus.requestFocus() }
    }
    // The highlighted channel: its programmes show on the right (TV); with Autoplay channels it also starts playing
    // once the highlight rests on it.
    var highlighted by remember { mutableStateOf<Channel?>(list.getOrNull(currentIndex)) }
    LaunchedEffect(highlighted) {
        val c = highlighted ?: return@LaunchedEffect
        if (!state.listAutoplay || c.id == state.channel?.id) return@LaunchedEffect
        delay(700)
        actions.playChannel(c)
    }
    DisposableEffect(Unit) { onDispose { state.listLevel = 0 } }
    // Phone in landscape: groups and programmes beside the channel list, like on TV.
    val wideTouch = !state.isTv && !recent && screenWidthDp() >= 600
    val level = if (recent) 0 else state.listLevel
    val groupsFocus = remember { FocusRequester() }
    val menuFocus = remember { FocusRequester() }
    // Which pane holds the remote's highlight (0 list, 1 groups, 2 menu).
    var focusedPane by remember { mutableStateOf(-1) }
    LaunchedEffect(level) {
        // The pane (and on first use its group list, loaded in the background) may need a while on slower TV boxes:
        // keep asking until the highlight has really arrived there (up to 3 s), instead of leaving it behind.
        delay(60)
        repeat(50) {
            if (focusedPane == level) return@LaunchedEffect
            runCatching {
                when (level) {
                    2 -> menuFocus.requestFocus()
                    1 -> groupsFocus.requestFocus()
                    else -> rowFocus[state.channel?.id]?.requestFocus() ?: focus.requestFocus()
                }
            }
            delay(60)
        }
    }
    // Menu and groups slide in from the left by moving the whole row (drawing only): changing pane widths on every
    // animation frame re-measured all lists each frame, which stuttered on slower TV boxes.
    val menu = rememberPane(level >= 2)
    val groups = rememberPane(level >= 1)
    val density = androidx.compose.ui.platform.LocalDensity.current
    Row(
        Modifier.fillMaxHeight().graphicsLayer {
            val hiddenMenu = if (menu.composed) (1f - menu.progress.value) * with(density) { MENU_PANE_WIDTH.toPx() } else 0f
            val hiddenGroups = if (groups.composed) (1f - groups.progress.value) * with(density) { GROUPS_PANE_WIDTH.toPx() } else 0f
            translationX = -(hiddenMenu + hiddenGroups)
        },
    ) {
        if (menu.composed) Box(Modifier.graphicsLayer { alpha = menu.progress.value }.onFocusChanged { if (it.hasFocus) focusedPane = 2 }) { ListMenuPane(state, actions, menuFocus) }
        if (groups.composed) Box(Modifier.graphicsLayer { alpha = groups.progress.value }.onFocusChanged { if (it.hasFocus) focusedPane = 1 }) { GroupsPane(state, actions, groupsFocus) }
        // The channel list fades while the menu is open (it stays in place, so nothing moves under it).
        Box(Modifier.graphicsLayer { alpha = 1f - menu.progress.value }.onFocusChanged { if (it.hasFocus) focusedPane = 0 }) {
        SheetFrame(if (recent) Sheet.RECENT.title else state.groups.firstOrNull { it.first == state.groupId }?.second ?: Sheet.CHANNELS.title, Modifier, wide = true) {
            // Phone: a Groups button opens the playlist's groups beside the list (the TV uses Left).
            if (!state.isTv && !recent) {
                Text(
                    "☰  Groups",
                    style = Ui.style(15, FontWeight.Medium, Ui.Accent),
                    modifier = Modifier.padding(horizontal = 20.dp).clip(RoundedCornerShape(10.dp))
                        .clickable { actions.loadGroups(); state.listLevel = if (state.listLevel >= 1) 0 else 1 }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            if (list.isEmpty()) {
                Text(if (recent) "Channels you watch in this session appear here." else "No channels.", style = Ui.style(14, color = Ui.TextDim), modifier = Modifier.padding(horizontal = 24.dp))
                return@SheetFrame
            }
            LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 20.dp)) {
                itemsIndexed(list, key = { _, c -> c.id }) { index, c ->
                    val playing = c.id == state.channel?.id
                    val requester = remember(c.id) { FocusRequester() }
                    DisposableEffect(c.id) {
                        rowFocus[c.id] = requester
                        onDispose { if (rowFocus[c.id] === requester) rowFocus.remove(c.id) }
                    }
                    Focusable(
                        onClick = {
                            // Phone in landscape: the first tap shows the channel's programmes beside the list,
                            // a tap on the highlighted channel plays it.
                            if (wideTouch && highlighted?.id != c.id && !playing) {
                                highlighted = c
                            } else {
                                actions.playChannel(c)
                                if (!state.listStay && !wideTouch) state.sheet = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp)
                            .focusRequester(requester)
                            .onFocusChanged { if (it.isFocused) highlighted = c }
                            .onPreviewKeyEvent { e ->
                                val down = e.type == KeyEventType.KeyDown
                                when {
                                    // Right: into this channel's programmes.
                                    state.isTv && down && e.key == Key.DirectionRight -> {
                                        state.touch++
                                        runCatching { programmesFocus.requestFocus() }
                                        true
                                    }
                                    // Left: the groups slide in, the programmes go.
                                    state.isTv && !recent && down && e.key == Key.DirectionLeft -> {
                                        state.touch++
                                        actions.loadGroups()
                                        state.listLevel = 1
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .then(if (index == currentIndex) Modifier.focusRequester(focus) else Modifier),
                        shape = RoundedCornerShape(14.dp),
                        background = Color.Transparent,
                        fill = true,
                        scaleOnFocus = 1.02f,
                    ) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(c.number?.toString() ?: "${index + 1}", style = Ui.style(14, color = fg(Ui.TextFaint, dim = true)), maxLines = 1, modifier = Modifier.width(48.dp))
                            Logo(c, 34.dp, corner = 7.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                // Full channel name, up to two lines.
                                Text(c.name, style = Ui.style(16, FontWeight.Medium, fg(if (playing) Ui.Accent else Ui.Text)), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val now = c.epgChannelId?.let { state.nowPlaying[it] }?.title
                                if (now != null && state.listPrograms) Text(now, style = Ui.style(13, color = fg(Ui.TextDim, dim = true)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (playing) Icon(PlayerIcons.Audio, "Playing", tint = fg(Ui.Accent), modifier = Modifier.padding(start = 8.dp).size(20.dp))
                            if (c.catchupDays > 0) Text("⟲", style = Ui.style(13, color = fg(Ui.TextFaint, dim = true)), modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }
        }
        val h = highlighted
        // Last pane in the row: fading is enough (nothing sits to its right that would need to move).
        AnimatedVisibility((state.isTv || wideTouch) && h != null && level == 0, enter = fadeIn(tween(200)), exit = fadeOut(tween(160))) {
            val shown = remember { mutableStateOf(h) }
            if (h != null) shown.value = h
            shown.value?.let { c -> ProgrammesPane(c, state, actions, programmesFocus, onBack = { rowFocus[c.id]?.let { runCatching { it.requestFocus() } } }) }
        }
    }
}

private val MENU_PANE_WIDTH = 240.dp
private val GROUPS_PANE_WIDTH = 250.dp

/** A side pane of the channel list: composed while shown or animating out, [progress] 0 (hidden) to 1 (shown). */
private class Pane(shown: Boolean) {
    val progress = androidx.compose.animation.core.Animatable(if (shown) 1f else 0f)
    var shown by mutableStateOf(shown)
    var exiting by mutableStateOf(false)
    val composed: Boolean get() = shown || exiting
}

@Composable
private fun rememberPane(shown: Boolean): Pane {
    val pane = remember { Pane(shown) }
    // Updated in this composition (not one frame later in an effect), so a pane that opens is there at once for
    // the remote's focus, and one that closes stays until its animation ends.
    if (pane.shown != shown) {
        if (!shown) pane.exiting = true
        pane.shown = shown
    }
    LaunchedEffect(shown) {
        if (shown) {
            pane.exiting = false
            pane.progress.animateTo(1f, tween(220, easing = Ui.easing))
        } else {
            pane.progress.animateTo(0f, tween(200, easing = Ui.easing))
            pane.exiting = false
        }
    }
    return pane
}

/** Channel list › groups (TV): OK or Right shows that group's channels; Left opens the menu. */
@Composable
private fun GroupsPane(state: PlayerUiState, actions: PlayerActions, focus: FocusRequester) {
    val groups = state.groups
    val current = groups.indexOfFirst { it.first == state.groupId }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (current - 3).coerceAtLeast(0))
    // The groups load in the background the first time: once they are there, bring the group in use into view, so
    // its row exists and takes the remote's highlight (otherwise it stayed on the channel list).
    LaunchedEffect(current, groups.isNotEmpty()) {
        if (groups.isNotEmpty()) listState.scrollToItem((current - 3).coerceAtLeast(0))
    }
    Column(Modifier.fillMaxHeight().width(GROUPS_PANE_WIDTH).padding(top = 28.dp)) {
        Text("Groups", style = Ui.style(16, color = Ui.TextDim), modifier = Modifier.padding(horizontal = 24.dp))
        Spacer(Modifier.height(12.dp))
        if (groups.isEmpty()) {
            Text("Loading…", style = Ui.style(14, color = Ui.TextDim), modifier = Modifier.padding(horizontal = 24.dp))
            return@Column
        }
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 20.dp)) {
            itemsIndexed(groups, key = { _, g -> g.first }) { index, (id, name) ->
                val inUse = id == state.groupId
                Focusable(
                    onClick = { state.touch++; actions.openGroup(id) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp)
                        .then(if (index == current) Modifier.focusRequester(focus) else Modifier)
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            state.touch++
                            when (e.key) {
                                Key.DirectionRight -> { actions.openGroup(id); true }
                                Key.DirectionLeft -> { state.listLevel = 2; true }
                                else -> false
                            }
                        },
                    shape = RoundedCornerShape(12.dp),
                    background = if (inUse) Ui.Selected else Color.Transparent,
                    fill = true,
                    scaleOnFocus = 1.02f,
                ) {
                    Text(
                        name,
                        style = Ui.style(16, if (inUse) FontWeight.SemiBold else FontWeight.Normal, fg(if (inUse) Ui.Accent else Ui.TextDim)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                    )
                }
            }
        }
    }
}

/** Channel list › menu (TV): the app's sections; choosing one leaves full screen (Settings opens over it). */
@Composable
private fun ListMenuPane(state: PlayerUiState, actions: PlayerActions, focus: FocusRequester) {
    val items = listOf(
        Triple(PlayerHooks.Destination.SEARCH, "Search", top.iptv18.streams.core.designsystem.StreamsLineIcons.Search),
        Triple(PlayerHooks.Destination.GUIDE, "TV guide", top.iptv18.streams.core.designsystem.StreamsLineIcons.Calendar),
        Triple(PlayerHooks.Destination.MOVIES, "Movies", top.iptv18.streams.core.designsystem.StreamsLineIcons.Film),
        Triple(PlayerHooks.Destination.SHOWS, "Shows", top.iptv18.streams.core.designsystem.StreamsLineIcons.Library),
        Triple(PlayerHooks.Destination.DOWNLOADS, "Recordings", top.iptv18.streams.core.designsystem.StreamsLineIcons.Download),
        Triple(PlayerHooks.Destination.MYLIST, "My list", top.iptv18.streams.core.designsystem.StreamsLineIcons.Heart),
        Triple(PlayerHooks.Destination.SETTINGS, "Settings", top.iptv18.streams.core.designsystem.StreamsLineIcons.Settings),
    )
    Column(Modifier.fillMaxHeight().width(MENU_PANE_WIDTH).padding(top = 28.dp)) {
        Text("Menu", style = Ui.style(16, color = Ui.TextDim), modifier = Modifier.padding(horizontal = 24.dp))
        Spacer(Modifier.height(12.dp))
        items.forEachIndexed { index, (destination, label, icon) ->
            Focusable(
                onClick = { state.touch++; actions.openSection(destination) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 1.dp)
                    // The remote starts on TV guide (Search is above it, as in the main menu).
                    .then(if (destination == PlayerHooks.Destination.GUIDE) Modifier.focusRequester(focus) else Modifier)
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown) state.touch++
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight) { state.listLevel = 1; true } else false
                    },
                shape = RoundedCornerShape(12.dp),
                background = Color.Transparent,
                fill = true,
                scaleOnFocus = 1.02f,
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, label, tint = fg(Ui.Text), modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(label, style = Ui.style(17, FontWeight.Medium, fg(Ui.Text)))
                }
            }
        }
    }
}

/**
 * The highlighted channel's programmes beside the channel list (TV): the past days its archive keeps, now, and the
 * next day. Up/Down browse; OK plays the programme on air, or a past one from catch-up (or says why it cannot).
 */
@Composable
private fun ProgrammesPane(channel: Channel, state: PlayerUiState, actions: PlayerActions, focus: FocusRequester, onBack: () -> Unit) {
    val format = rememberClockFormat()
    val epgRepository = rememberPlayerEpg()
    // Rows: a day title whenever the day changes, then that day's programmes (one per start time). Built off the main
    // thread: 7 days of a busy channel are thousands of rows.
    var loaded by remember(channel.id) { mutableStateOf<List<Any>?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(channel.id) {
        delay(220) // only once the highlight settles on a channel
        val key = channel.epgChannelId
        val epg = epgRepository
        suspend fun load() {
            val now = nowMs()
            // The last 7 days (what the guide has; the whole archive when longer), whether or not the channel keeps
            // an archive to play them.
            val back = maxOf(7, channel.catchupDays) * 86_400_000L
            val programmes = if (key == null) emptyList() else runCatching {
                epg.schedule(channel.playlistId, key, now - back, now + 24 * 3_600_000L)
            }.getOrDefault(emptyList())
            loaded = withContext(Dispatchers.Default) {
                // Archive hours without a programme name play by time.
                val all = if (channel.catchupDays > 0) {
                    top.iptv18.streams.core.data.withArchiveSlots(programmes.distinctBy { it.startMs }, key ?: channel.id, channel.name, now - channel.catchupDays * 86_400_000L, now)
                } else {
                    programmes.distinctBy { it.startMs }
                }
                buildList<Any> {
                    var day = ""
                    all.forEach { p ->
                        val d = dayLabel(p.startMs)
                        if (d != day) { add(d); day = d }
                        add(p)
                    }
                }
            }
        }
        load()
        // Past days the guide lacks come from the channel's archive listing; shown once stored.
        if (channel.catchupDays > 0 && runCatching { epg.ensureArchive(channel.playlistId, listOf(channel)) }.getOrDefault(false)) load()
    }
    val list = loaded
    val rows = list.orEmpty()
    val now = nowMs()
    val currentRow = remember(rows) {
        rows.indexOfFirst { it is Programme && it.isOnAt(now) }.let { if (it < 0) rows.indexOfFirst { r -> r is Programme && r.startMs > now } else it }
    }
    LaunchedEffect(rows) { if (currentRow > 0) listState.scrollToItem((currentRow - 2).coerceAtLeast(0)) }
    Column(
        Modifier
            .fillMaxHeight()
            .width(330.dp)
            .padding(top = 28.dp),
    ) {
        Text(channel.name, style = Ui.style(16, color = Ui.TextDim), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp))
        Text(if (channel.catchupDays > 0) "Catch-up · ${channel.catchupDays} days" else "No catch-up", style = Ui.style(13, color = Ui.TextFaint), modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp))
        Spacer(Modifier.height(10.dp))
        when {
            list == null -> Text("Loading…", style = Ui.style(14, color = Ui.TextDim), modifier = Modifier.padding(horizontal = 24.dp))
            rows.isEmpty() -> Text("No guide information for this channel.", style = Ui.style(14, color = Ui.TextDim), modifier = Modifier.padding(horizontal = 24.dp))
            else -> LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 20.dp)) {
                itemsIndexed(rows, key = { i, r -> if (r is Programme) "p${r.startMs}" else "d$i" }) { index, r ->
                    if (r is String) {
                        Text(r, style = Ui.style(13, FontWeight.SemiBold, Ui.Accent), modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 4.dp))
                        return@itemsIndexed
                    }
                    val p = r as Programme
                    val onAir = p.isOnAt(now)
                    val past = p.stopMs <= now
                    val archive = past && channel.canCatchUp(p, now)
                    Focusable(
                        onClick = {
                            state.touch++
                            when {
                                onAir -> { actions.playChannel(channel); state.sheet = null }
                                archive -> {
                                    actions.playRequest(
                                        top.iptv18.streams.core.model.PlaybackRequest(
                                            playlistId = channel.playlistId, kind = top.iptv18.streams.core.model.ContentKind.CATCHUP, itemId = channel.id,
                                            startMs = p.startMs, endMs = p.stopMs, titleHint = p.title,
                                        ),
                                    )
                                    state.sheet = null
                                }
                                past -> state.pill = if (channel.catchupDays > 0) "Older than this channel's catch-up" else "Catch-up is not available on this channel"
                                else -> state.pill = "Starts at ${format.format(p.startMs)}"
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                            .then(if (index == currentRow) Modifier.focusRequester(focus) else Modifier)
                            .onPreviewKeyEvent { e ->
                                if (e.key == Key.DirectionLeft && e.type == KeyEventType.KeyDown) {
                                    onBack()
                                    true
                                } else {
                                    if (e.type == KeyEventType.KeyDown) state.touch++
                                    false
                                }
                            },
                        shape = RoundedCornerShape(14.dp),
                        background = if (onAir) Color.White.copy(alpha = 0.08f) else Color.Transparent,
                        fill = true,
                        scaleOnFocus = 1.02f,
                    ) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(format.format(p.startMs), style = Ui.style(14, color = fg(if (onAir) Ui.Accent else Ui.TextFaint, dim = true)), modifier = Modifier.width(78.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    p.title,
                                    style = Ui.style(16, if (onAir) FontWeight.SemiBold else FontWeight.Normal, fg(when { onAir -> Ui.Text; past && !archive -> Ui.TextFaint; else -> Ui.TextDim })),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (onAir) {
                                    val f = ((now - p.startMs).toFloat() / (p.stopMs - p.startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
                                    ThinProgress(f, Modifier.fillMaxWidth().padding(top = 3.dp))
                                }
                            }
                            when {
                                onAir -> Text("Live", style = Ui.style(12, FontWeight.SemiBold, Color.White), modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(5.dp)).background(Ui.Live).padding(horizontal = 6.dp, vertical = 1.dp))
                                archive -> Text("⟲", style = Ui.style(14, color = fg(Ui.Accent)), modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
// ---------------------------------------------------------------------------------------------------------------
// Messages, pill, number entry
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun MessageCard(message: PlayerMessage) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(message) {
        delay(80)
        runCatching { focus.requestFocus() }
    }
    Column(
        Modifier
            .widthIn(max = 440.dp)
            .padding(24.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Ui.GlassStrong)
            .border(1.dp, Ui.Hairline, RoundedCornerShape(16.dp))
            .padding(20.dp),
    ) {
        Text(message.text, style = Ui.style(14))
        if (message.actions.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                message.actions.forEachIndexed { i, (label, action) ->
                    Focusable(action, if (i == 0) Modifier.focusRequester(focus) else Modifier, RoundedCornerShape(50), if (i == 0) Color(0x33FFFFFF) else Ui.Hover) {
                        Text(label, style = Ui.style(13, FontWeight.Medium), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                }
            }
        }
    }
}

/** "+10 s" with the new position and a thin progress line, shown briefly while seeking with the controls hidden. */
@Composable
private fun SeekHint(state: PlayerUiState, modifier: Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(state.seekTick) {
        if (state.seekTick > 0) {
            visible = true
            delay(1_300)
            visible = false
        }
    }
    AnimatedVisibility(
        visible && state.overlay == Overlay.NONE && state.sheet == null,
        modifier,
        enter = fadeIn(tween(140)) + scaleIn(tween(180), initialScale = 0.94f),
        exit = fadeOut(tween(220)),
    ) {
        val duration = state.durationMs.coerceAtLeast(1)
        val fraction by animateFloatAsState((state.positionMs.toFloat() / duration).coerceIn(0f, 1f), tween(180), label = "seekHint")
        Column(Modifier.width(280.dp).clip(RoundedCornerShape(12.dp)).background(Ui.GlassStrong).padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(state.seekLabel.orEmpty(), style = Ui.style(14, FontWeight.SemiBold, Ui.Accent))
                Spacer(Modifier.weight(1f))
                Text(
                    formatPlayTime(state.positionMs) + if (state.durationMs > 0) " / " + formatPlayTime(state.durationMs) else "",
                    style = Ui.style(13, FontWeight.Medium, Ui.TextDim),
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(Ui.Hairline)) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Ui.Primary))
            }
        }
    }
}

@Composable
private fun Pill(state: PlayerUiState, modifier: Modifier) {
    val text = state.pill
    LaunchedEffect(text) {
        if (text != null) {
            delay(1_300)
            state.pill = null
        }
    }
    AnimatedVisibility(text != null, modifier, enter = fadeIn(tween(160)) + scaleIn(tween(200), initialScale = 0.9f), exit = fadeOut(tween(220))) {
        val last = remember { mutableStateOf("") }
        text?.let { last.value = it }
        Text(
            last.value,
            style = Ui.style(13, FontWeight.Medium),
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Ui.Glass).padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

/** Number typed on the remote, with the channel it will open (logo, name, programme on now). */
@Composable
private fun NumberEntry(state: PlayerUiState, modifier: Modifier) {
    AnimatedVisibility(state.number != null, modifier, enter = fadeIn(tween(140)) + scaleIn(tween(180), initialScale = 0.9f), exit = fadeOut(tween(200))) {
        val last = remember { mutableStateOf("") }
        state.number?.let { last.value = it }
        val n = last.value.toIntOrNull()
        // The channel with that number in the playlist (this group first; numbers are 1–N per playlist).
        val target = n?.let { num -> state.channels.firstOrNull { it.number == num } ?: state.numberChannel?.takeIf { it.number == num } }
        val now = target?.epgChannelId?.let { state.nowPlaying[it] }
        val format = rememberClockFormat()
        Column(Modifier.widthIn(max = 340.dp).clip(RoundedCornerShape(10.dp)).background(Ui.GlassStrong).padding(14.dp)) {
            Text(last.value, style = Ui.style(30, FontWeight.SemiBold))
            if (target != null) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Logo(target, 34.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(target.name, style = Ui.style(13, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        now?.let {
                            Text(it.title, style = Ui.style(12, color = Ui.TextDim), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${format.format(it.startMs)} – ${format.format(it.stopMs)}", style = Ui.style(11, color = Ui.TextFaint))
                        }
                    }
                }
            } else if (n != null && state.channels.isNotEmpty()) {
                Text("No channel $n in this playlist", style = Ui.style(12, color = Ui.TextDim))
            }
        }
    }
}

/** Brightness (left) or volume (right) level while swiping: a slim vertical bar with an icon. */
@Composable
private fun BoxScope.LevelIndicator(state: PlayerUiState) {
    val shown = state.level
    val last = remember { mutableStateOf(LevelState(true, 0.5f)) }
    if (shown != null) last.value = shown
    AnimatedVisibility(
        visible = shown != null,
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(400, delayMillis = 300)),
        modifier = Modifier.align(if (last.value.brightness) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 40.dp),
    ) {
        val level by animateFloatAsState(last.value.level, tween(90), label = "level")
        Column(
            Modifier.clip(RoundedCornerShape(50)).background(Ui.Glass).padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("${(last.value.level * 100).toInt()}", style = Ui.style(11, FontWeight.SemiBold))
            Spacer(Modifier.height(8.dp))
            Canvas(Modifier.width(4.dp).height(120.dp)) {
                val r = CornerRadius(size.width / 2, size.width / 2)
                drawRoundRect(Color(0x33FFFFFF), cornerRadius = r)
                val h = size.height * level.coerceIn(0f, 1f)
                drawRoundRect(Ui.Text, topLeft = Offset(0f, size.height - h), size = Size(size.width, h), cornerRadius = r)
            }
            Spacer(Modifier.height(10.dp))
            Icon(if (last.value.brightness) PlayerIcons.Brightness else PlayerIcons.Audio, null, tint = Ui.Text, modifier = Modifier.size(18.dp))
        }
    }
}

/** While locked, a tap shows this button for a few seconds; tapping it unlocks the controls. */
@Composable
private fun BoxScope.LockButton(state: PlayerUiState) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(state.lockHint, state.locked) {
        if (!state.locked) {
            visible = false
            return@LaunchedEffect
        }
        if (state.lockHint == 0) return@LaunchedEffect
        visible = true
        delay(3_000)
        visible = false
    }
    AnimatedVisibility(
        visible = state.locked && visible,
        enter = fadeIn(tween(180)) + scaleIn(tween(220, easing = Ui.easing), initialScale = 0.9f),
        exit = fadeOut(tween(220)),
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 28.dp),
    ) {
        Focusable({ state.locked = false; state.pill = "Controls unlocked" }, Modifier, RoundedCornerShape(50), Ui.GlassStrong, border = Ui.Hairline) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(PlayerIcons.Lock, null, tint = Ui.Text, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Locked · tap to unlock", style = Ui.style(13, FontWeight.Medium))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Building blocks
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun RoundIcon(icon: ImageVector, description: String, size: Dp, onClick: () -> Unit) {
    Focusable(onClick, Modifier.size(size), CircleShape, Color.Transparent, fill = true) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, description, tint = fg(Ui.Text), modifier = Modifier.size(size * 0.52f))
        }
    }
}

/** True inside a [Focusable] while it is focused with the primary fill: its text and icons switch to onPrimary. */
private val LocalFocusFill = androidx.compose.runtime.compositionLocalOf { false }

/** Colour for text and icons in the overlay: onPrimary on a focused (filled) item, else [c]. */
@Composable
private fun fg(c: Color, dim: Boolean = false): Color = if (LocalFocusFill.current) Ui.OnPrimary.copy(alpha = if (dim) 0.75f else 1f) else c

/**
 * Clickable surface with the overlay's focus style. Focused with a D-pad: a 2 dp outline and a slight scale, and
 * with [fill] the primary fill (content switches to onPrimary, see [fg]). [selected]: a softer outline.
 */
@Composable
private fun Focusable(
    onClick: () -> Unit,
    modifier: Modifier,
    shape: androidx.compose.ui.graphics.Shape,
    background: Color,
    border: Color? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    fill: Boolean = false,
    scaleOnFocus: Float = 1.04f,
    onFocus: (Boolean) -> Unit = {},
    content: @Composable () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    // Read only while drawing (graphicsLayer / drawBehind): the highlight animates without rebuilding the row.
    val scale = animateFloatAsState(if (focused) scaleOnFocus else 1f, tween(160, easing = Ui.easing), label = "focusScale")
    val bg = androidx.compose.animation.animateColorAsState(
        when {
            focused && fill -> Ui.Primary
            focused -> Color(0x2EFFFFFF)
            else -> background
        },
        tween(160, easing = Ui.easing),
        label = "focusBg",
    )
    val outline = when {
        focused -> Ui.Accent
        selected -> Ui.Accent.copy(alpha = 0.75f)
        else -> border
    }
    Box(
        modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                this.shape = shape
                clip = true
            }
            .drawBehind { drawRect(bg.value) }
            .then(if (outline != null) Modifier.border(if (focused) 2.dp else 1.5.dp, outline, shape) else Modifier)
            .onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }
            .clickable(enabled = enabled, interactionSource = interaction, indication = androidx.compose.material3.ripple(color = Color.White), onClick = onClick),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalFocusFill provides (focused && fill)) { content() }
    }
}

