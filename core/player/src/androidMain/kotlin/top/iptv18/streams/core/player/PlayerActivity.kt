package top.iptv18.streams.core.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.fragment.app.FragmentActivity
import androidx.activity.addCallback
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.iptv18.streams.core.data.appGraph
import top.iptv18.streams.core.data.Opt
import top.iptv18.streams.core.data.PlayerKeyAction
import top.iptv18.streams.core.data.RemoteKey
import top.iptv18.streams.core.data.RemoteMap
import top.iptv18.streams.core.data.RemotePress
import top.iptv18.streams.core.data.userMessage
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.Channel
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlayableItem
import top.iptv18.streams.core.model.PlaybackRequest
import top.iptv18.streams.core.model.Programme
import top.iptv18.streams.core.model.canCatchUp
import java.util.Locale

/**
 * Full-screen player shared by the phone and TV apps.
 *
 * - Continues the live preview's stream when opened from it (no reload), and hands it back when closed.
 * - Tap: info overlay (programme, quality, channel strip) or VOD controls. Long press / Menu: options bar
 *   (picture-in-picture, video quality, audio track and delay, subtitles, picture format, speed, sleep timer,
 *   favourite, stream options, settings, multiview).
 * - Back on phones: picture-in-picture while playing (✕ in the top bar closes the player).
 * - Live: automatic reconnects, channel up/down and number zapping. VOD: resume and auto-play next episode.
 */
@OptIn(UnstableApi::class)
// FragmentActivity (not just ComponentActivity): the Cast button opens its device picker as a dialog fragment.
class PlayerActivity : FragmentActivity(), PlayerActions {

    private val graph by lazy { appGraph }
    private val ui = PlayerUiState()
    private lateinit var root: FrameLayout
    private lateinit var playerView: PlayerView
    private var castButton: View? = null

    /** What the UI and session control: the local player, or a wrapper that can move playback to a Cast device. */
    private var player: Player? = null

    /** The local ExoPlayer inside [player]. */
    private var engine: ExoPlayer? = null
    private var softwareAudio = false

    private val casting: Boolean get() = player?.deviceInfo?.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE
    private var session: MediaSession? = null

    private var current: PlayableItem? = null
    private var upNext: ArrayDeque<top.iptv18.streams.core.data.PlaybackRepository.NextEpisode> = ArrayDeque()

    /** Channels of the category the live channel was opened from, for zapping, the strip and the list. */
    private var channelList: List<Channel> = emptyList()

    private var aspectIndex = 0
    private var sleepMinutes = 0
    private var sleepJob: Job? = null
    private var numberBuffer = ""
    private var numberJob: Job? = null
    private var liveRetries = 0
    private var loadJob: Job? = null
    private var favouriteJob: Job? = null
    private var guideJob: Job? = null
    private var handedBack = false

    private val isTv by lazy { top.iptv18.streams.core.data.DeviceKind.isTv(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        playerView = PlayerView(this).apply {
            setBackgroundColor(Color.BLACK)
            useController = false
            keepScreenOn = true
            setKeepContentOnPlayerReset(true)
        }
        castButton = StreamsCast.castButton(this)
        ui.isTv = isTv
        ui.canPip = pipSupported && !isTv
        ui.audioDelayMs = StreamsPlayers.audioDelayMs
        // Settings that change the player's look and behaviour (also while Settings is open over the picture).
        lifecycleScope.launch {
            graph.options.options.collect { o ->
                ui.skipMs = o.skipSeconds * 1000L
                ui.panelsTimeoutSec = o.int(Opt.PANELS_TIMEOUT)
                ui.menuHidden = o.menuHidden
                ui.infoClock = o.bool(Opt.INFO_CLOCK)
                ui.infoMedia = o.bool(Opt.INFO_MEDIA)
                ui.infoNext = o.bool(Opt.INFO_DESCRIPTION)
                ui.cornerClock = o.string(Opt.CLOCK)
                ui.blackOnSwitch = o.bool(Opt.BLACK_ON_SWITCH)
                ui.listPrograms = o.bool(Opt.LIST_PROGRAMS)
                ui.infoGroup = o.bool(Opt.INFO_GROUP)
                ui.infoCard = o.bool(Opt.INFO_CARD)
                ui.listAutoplay = o.bool(Opt.LIST_AUTOPLAY)
                ui.listStay = o.bool(Opt.LIST_STAY)
                ui.programText = o.bool(Opt.INFO_PROGRAM_TEXT)
                ui.programTextOnSwitchOnly = o.bool(Opt.INFO_TEXT_ON_SWITCH_ONLY)
                ui.showNextPromptPref = o.bool(Opt.AUTOPLAY_NEXT)
                resolutionNumbers = o.bool(Opt.INFO_RESOLUTION)
                updateBadges()
            }
        }

        val overlay = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { PlayerOverlay(ui, this@PlayerActivity, castSlot(castButton)) }
        }
        root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(playerView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
            addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        setContentView(root)

        val request = requestFrom(intent) ?: run {
            finish()
            return
        }
        // Opened from the live preview: continue its stream (same player, no reload).
        val handed = PlayerHandoff.take(PlayerHandoff.mediaIdFor(request))
        attach(handed?.player ?: StreamsPlayers.create(this))
        PlayerHandoff.setFullPlayerOpen(true)
        PlayerHandoff.switchChannel = { r -> play(r) }

        onBackPressedDispatcher.addCallback(this) { onBackKey() }
        play(request)

        // Subtitles move up (smoothly) while the controls or a panel are on screen, so they never sit on the seek
        // bar, the buttons or the live info; they return to the bottom when the controls hide.
        lifecycleScope.launch {
            var lift: android.animation.ValueAnimator? = null
            var fraction = androidx.media3.ui.SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION
            androidx.compose.runtime.snapshotFlow {
                val shown = ui.overlay != Overlay.NONE || ui.sheet != null
                when {
                    !shown -> androidx.media3.ui.SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION
                    ui.isLive -> 0.55f
                    else -> 0.19f
                }
            }.collect { target ->
                lift?.cancel()
                lift = android.animation.ValueAnimator.ofFloat(fraction, target).apply {
                    duration = 220
                    addUpdateListener { a ->
                        fraction = a.animatedValue as Float
                        playerView.subtitleView?.setBottomPaddingFraction(fraction)
                    }
                    start()
                }
            }
        }

        // REC badge: whether the channel on screen is being recorded.
        lifecycleScope.launch {
            graph.media.recordingChannels.collect { ids ->
                recordingIds = ids
                val r = current?.request
                ui.recording = r?.kind == ContentKind.LIVE && r.itemId in ids
            }
        }
        lifecycleScope.launch {
            connectionLimit = runCatching { graph.playlists.get(request.playlistId)?.maxConnections }.getOrNull()
        }

        // The app was closed (Back out of it, or swiped away): a floating player closes with it.
        lifecycleScope.launch {
            PlayerHooks.appClosed.collect {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode) closeTask()
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                var ticks = 0
                while (true) {
                    refreshProgress()
                    delay(500)
                    if (++ticks % 20 == 0) saveProgress()
                }
            }
        }
    }

    // ---- Player wiring ----

    /** Keeps the Cast wrapper from releasing our ExoPlayer, so it can be handed back to the live preview. */
    private class KeepAlive(player: ExoPlayer) : ForwardingPlayer(player) {
        override fun isCommandAvailable(command: Int): Boolean = command != Player.COMMAND_RELEASE && super.isCommandAvailable(command)
        override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon().remove(Player.COMMAND_RELEASE).build()
        override fun release() = Unit
    }

    private fun attach(exo: ExoPlayer) {
        engine = exo
        val controller = StreamsCast.wrap(this, KeepAlive(exo))
        controller.addListener(listener)
        player = controller
        PictureGuard.setPlayer(playerView, controller)
        session = MediaSession.Builder(this, controller).setId("streams-${System.identityHashCode(this)}-${System.nanoTime()}").build()
        exo.setPlaybackParameters(PlaybackParameters(ui.speed))
        syncFromPlayer()
    }

    /** Disconnects the UI, session and Cast wrapper from [engine] and returns it (still playing). */
    private fun detach(): ExoPlayer? {
        session?.release()
        session = null
        player?.removeListener(listener)
        PictureGuard.setPlayer(playerView, null)
        player?.release() // the Cast part only; KeepAlive ignores release
        player = null
        return engine.also { engine = null }
    }

    private fun syncFromPlayer() {
        val p = player ?: return
        ui.playing = p.isPlaying
        ui.buffering = p.playbackState == Player.STATE_BUFFERING
        onTracks(p.currentTracks)
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            ui.playing = isPlaying
            updatePipParams()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = updatePipParams()

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            updatePipParams()
            applyAspect()
        }

        override fun onTracksChanged(tracks: Tracks) = onTracks(tracks)

        override fun onRenderedFirstFrame() {
            pictureShown = true
            ui.awaitingPicture = false
            noSignalJob?.cancel()
            if (ui.message?.text?.startsWith(NO_SIGNAL) == true) ui.message = null
        }

        override fun onPlaybackStateChanged(state: Int) {
            updatePipParams()
            ui.buffering = state == Player.STATE_BUFFERING
            when (state) {
                Player.STATE_READY -> {
                    ui.ended = false
                    liveRetries = 0
                    if (ui.message?.text?.startsWith("Reconnecting") == true) ui.message = null
                }
                Player.STATE_ENDED -> {
                    saveProgress()
                    ui.ended = true
                    ui.buffering = false
                    ui.awaitingPicture = false
                    noSignalJob?.cancel()
                    if (current?.isLive != true) {
                        player?.playWhenReady = false
                    }
                }
                else -> Unit
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val item = current ?: return
            // The device's video effects pipeline failed: continue without deinterlacing (off until the app restarts).
            if (StreamsPlayers.isEffectsFailure(engine, error)) {
                val position = player?.currentPosition ?: 0L
                detach()?.release()
                attach(StreamsPlayers.create(this@PlayerActivity, preferSoftwareAudio = softwareAudio))
                player?.setMediaItem(StreamsPlayers.mediaItem(item), if (item.isLive) C.TIME_UNSET else position)
                player?.prepare()
                player?.playWhenReady = true
                return
            }
            val p = player ?: return
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                p.seekToDefaultPosition()
                p.prepare()
                return
            }
            if (!item.isLive) {
                val timeline = catchupTimelineMs()
                val dur = if (timeline > 0) timeline else p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: ui.durationMs
                val pos = if (timeline > 0) ui.positionMs else p.currentPosition.coerceAtLeast(ui.positionMs)
                val nearEnd = dur > 0 && (dur - pos <= 15_000L || pos >= (dur * 0.97).toLong())
                if (pictureShown && nearEnd) {
                    noSignalJob?.cancel()
                    ui.ended = true
                    ui.buffering = false
                    ui.awaitingPicture = false
                    ui.playing = false
                    lifecycleScope.launch { runCatching { graph.playback.saveProgress(item, dur, dur) } }
                    p.playWhenReady = false
                    p.stop()
                    return
                }
            }
            if (item.isLive && liveRetries < MAX_LIVE_RETRIES) {
                liveRetries++
                ui.message = PlayerMessage("Reconnecting… ($liveRetries/$MAX_LIVE_RETRIES)", emptyList())
                lifecycleScope.launch {
                    delay(1_500L * liveRetries)
                    p.prepare()
                    p.play()
                }
                return
            }
            showError(StreamsPlayers.describe(error))
        }
    }

    // ---- Frame rate: many IPTV streams do not declare it, so it is measured from the frames shown ----

    private var fpsSampleAt = 0L
    private var fpsSampleCount = 0
    private var measuredFps = 0

    /** Settings › Appearance › Player › Info panel › Show video resolution instead of labels ("1920x1080", not "FHD"). */
    private var resolutionNumbers = false

    private var afrKey: String? = null

    /**
     * Settings › Playback › Auto frame rate: switches the display to a refresh rate that is a whole multiple of the
     * video's frame rate (25 fps → 50 Hz, 23.976 → 23.976/24 Hz…), optionally also the resolution. Devices that do
     * not offer such modes keep their current one.
     */
    private fun applyAutoFrameRate() {
        val o = graph.options.options.value
        val item = current ?: return
        if (!(if (item.isLive) o.bool(Opt.AFR_TV) else o.bool(Opt.AFR_VOD))) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val format = engine?.videoFormat
        val fps = format?.frameRate?.takeIf { it > 1f } ?: measuredFps.toFloat().takeIf { it > 1f } ?: return
        if (o.bool(Opt.AFR_50_60) && !(fps in 24.5f..25.5f || fps in 29.5f..30.5f || fps in 49f..51f || fps in 59f..61f)) return
        val key = "${item.title}|${fps.toInt()}"
        if (afrKey == key) return
        afrKey = key
        val display = window.decorView.display ?: return
        val now = display.mode
        val wantW = if (o.bool(Opt.AFR_RESOLUTION) && (format?.width ?: 0) > 0) format!!.width else now.physicalWidth
        val wantH = if (o.bool(Opt.AFR_RESOLUTION) && (format?.height ?: 0) > 0) format!!.height else now.physicalHeight
        val sameSize = display.supportedModes.filter { it.physicalWidth == wantW && it.physicalHeight == wantH }
            .ifEmpty { display.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight } }
        val best = sameSize.minByOrNull { m ->
            val multiple = kotlin.math.round(m.refreshRate / fps).coerceAtLeast(1f)
            kotlin.math.abs(m.refreshRate - fps * multiple) + multiple * 0.01f
        } ?: return
        val multiple = kotlin.math.round(best.refreshRate / fps).coerceAtLeast(1f)
        if (kotlin.math.abs(best.refreshRate - fps * multiple) > 0.6f || best.modeId == now.modeId) return
        lifecycleScope.launch {
            delay(o.int(Opt.AFR_DELAY) * 1_000L)
            window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
        }
    }

    private fun updateBadges() {
        val labels = StreamsPlayers.badges(player?.currentTracks ?: Tracks.EMPTY)
        val size = engine?.videoSize
        val base = if (resolutionNumbers && size != null && size.width > 0) {
            val i = labels.indexOfFirst { it.endsWith("p") || it == "4K" || it == "8K" || it == "HD" || it == "FHD" || it == "UHD" || it == "SD" }
            if (i >= 0) labels.toMutableList().apply { set(i, "${size.width}x${size.height}") } else listOf("${size.width}x${size.height}") + labels
        } else {
            labels
        }
        ui.badges = if (measuredFps > 0 && base.none { it.endsWith("fps") }) {
            val at = if (base.isNotEmpty() && base[0].let { it.endsWith("p") || it == "4K" }) 1 else 0
            base.toMutableList().apply { add(at, "$measuredFps fps") }
        } else {
            base
        }
        applyAutoFrameRate()
    }

    private fun measureFps() {
        val exo = engine ?: return
        if (!exo.isPlaying) {
            fpsSampleAt = 0L
            return
        }
        val counters = exo.videoDecoderCounters ?: return
        counters.ensureUpdated()
        val count = counters.renderedOutputBufferCount
        val now = android.os.SystemClock.elapsedRealtime()
        if (fpsSampleAt == 0L || count < fpsSampleCount) {
            fpsSampleAt = now
            fpsSampleCount = count
            return
        }
        val elapsed = now - fpsSampleAt
        if (elapsed < 3_000) return
        val fps = (count - fpsSampleCount) * 1000.0 / elapsed
        fpsSampleAt = now
        fpsSampleCount = count
        // Snap to the usual broadcast rates; skip readings far from all of them (stalls, dropped frames).
        val rate = listOf(24, 25, 30, 50, 60).minByOrNull { kotlin.math.abs(it - fps) } ?: return
        if (kotlin.math.abs(rate - fps) > 3 || rate == measuredFps) return
        measuredFps = rate
        updateBadges()
    }

    /** Media item for which the surround preference was already applied (once per title or channel). */
    private var surroundAppliedFor: String? = null

    /** Settings › Playback › surround by default: picks the audio track with the most channels (5.1 / 7.1). */
    private fun preferSurround(tracks: Tracks) {
        val p = player ?: return
        val id = p.currentMediaItem?.mediaId ?: return
        if (!graph.options.options.value.surroundFirst || surroundAppliedFor == id) return
        val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (audio.isEmpty()) return
        surroundAppliedFor = id
        if (p.trackSelectionParameters.overrides.keys.any { it.type == C.TRACK_TYPE_AUDIO }) return // the user chose a track
        val best = audio.flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { g to it } }
            .maxByOrNull { (g, i) -> g.getTrackFormat(i).channelCount } ?: return
        if (best.first.getTrackFormat(best.second).channelCount <= 2 || best.first.isTrackSelected(best.second)) return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(best.first.mediaTrackGroup, best.second))
            .build()
    }

    private fun onTracks(tracks: Tracks) {
        preferSurround(tracks)
        updateBadges()
        ui.videoLabel = StreamsPlayers.trackChoices(tracks, C.TRACK_TYPE_VIDEO).firstOrNull { it.selected }?.label?.takeIf { videoOverridden() } ?: "Auto"
        ui.audioLabel = StreamsPlayers.trackChoices(tracks, C.TRACK_TYPE_AUDIO).firstOrNull { it.selected }?.label ?: "Default"
        ui.subtitleLabel = StreamsPlayers.trackChoices(tracks, C.TRACK_TYPE_TEXT).firstOrNull { it.selected }?.label ?: "Off"
        StreamsPlayers.unsupportedAudio(tracks)?.let(::showUnsupportedAudio)
    }

    private fun videoOverridden(): Boolean =
        player?.trackSelectionParameters?.overrides?.keys?.any { it.type == C.TRACK_TYPE_VIDEO } == true

    private fun refreshProgress() {
        val p = player ?: return
        val timeline = catchupTimelineMs()
        if (timeline > 0) {
            ui.positionMs = pendingSeekMs ?: (catchupOffsetMs + p.currentPosition.coerceAtLeast(0)).coerceAtMost(timeline)
            ui.durationMs = timeline
            ui.bufferedMs = (catchupOffsetMs + p.bufferedPosition.coerceAtLeast(0)).coerceAtMost(timeline)
        } else {
            ui.positionMs = p.currentPosition.coerceAtLeast(0)
            ui.durationMs = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
            ui.bufferedMs = p.bufferedPosition.coerceAtLeast(0)
        }
        // Live streams with a rewind window (HLS): how far behind live the picture is.
        ui.liveBehindMs = if (p.isCurrentMediaItemDynamic && p.isCurrentMediaItemSeekable) p.currentLiveOffset.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0) ?: 0 else 0
        measureFps()
        // Deinterlace Auto: on for interlaced streams; the first time a stream turns out interlaced in a player
        // without the effects pipeline, it continues in one (remembered, so next time it starts there).
        if (!casting && StreamsPlayers.updateDeinterlace(this, engine, current)) moveToDeinterlacingPlayer()
    }

    private fun moveToDeinterlacingPlayer() {
        val item = current ?: return
        val position = player?.currentPosition ?: 0L
        detach()?.release()
        attach(StreamsPlayers.create(this, preferSoftwareAudio = softwareAudio, deinterlace = true))
        player?.setMediaItem(StreamsPlayers.mediaItem(item), if (item.isLive) C.TIME_UNSET else position)
        player?.prepare()
        player?.playWhenReady = true
    }

    // ---- Catch-up timeline ----
    // The seek bar covers the whole programme ([catchupStartMs]..[catchupEndMs]), whether or not the stream knows its
    // length or can seek. A seek the stream cannot do asks the archive again from the new time; [catchupOffsetMs] is
    // where the stream playing now starts on the programme's timeline. Quick presses add up and seek once.

    /** The catch-up request as first opened (its programme), or null when not watching catch-up. */
    private var catchupRequest: PlaybackRequest? = null
    private var catchupStartMs = 0L
    private var catchupEndMs = 0L
    private var catchupOffsetMs = 0L

    /** The next play() continues the open catch-up from another time (a seek), not a new programme. */
    private var catchupRestart = false
    private var pendingSeekMs: Long? = null
    private var seekJob: Job? = null

    private fun catchupTimelineMs(): Long =
        if (catchupRequest != null && current?.request?.kind == ContentKind.CATCHUP && catchupEndMs > catchupStartMs) catchupEndMs - catchupStartMs else 0L

    private fun seekCatchup(targetMs: Long) {
        val timeline = catchupTimelineMs()
        val target = targetMs.coerceIn(0, (timeline - 1_000).coerceAtLeast(0))
        pendingSeekMs = target
        ui.positionMs = target
        ui.ended = false
        seekJob?.cancel()
        seekJob = lifecycleScope.launch {
            delay(CATCHUP_SEEK_SETTLE_MS)
            val at = pendingSeekMs ?: return@launch
            val p = player ?: return@launch
            val local = at - catchupOffsetMs
            val streamLength = p.duration.takeIf { it != C.TIME_UNSET && it > 0 }
            if (p.isCurrentMediaItemSeekable && streamLength != null && local in 0..streamLength) {
                pendingSeekMs = null
                p.seekTo(local)
                p.playWhenReady = true
                refreshProgress()
            } else {
                // The archive is asked by the minute: the stream starts at the minute of the chosen time.
                val original = catchupRequest ?: return@launch
                val startAt = ((catchupStartMs + at) / 60_000 * 60_000).coerceAtLeast(catchupStartMs)
                catchupRestart = true
                pendingSeekMs = null
                play(original.copy(startMs = startAt, endMs = catchupEndMs))
            }
        }
    }

    // ---- Playing ----

    private fun play(request: PlaybackRequest) {
        loadJob?.cancel()
        // A seek inside the open catch-up keeps its programme; anything else starts afresh.
        val restart = catchupRestart && request.kind == ContentKind.CATCHUP && request.itemId == catchupRequest?.itemId
        catchupRestart = false
        seekJob?.cancel()
        pendingSeekMs = null
        loadJob = lifecycleScope.launch {
            saveProgress()
            val item = try {
                graph.playback.resolve(request)
            } catch (e: Exception) {
                showError(e.userMessage())
                return@launch
            }
            if (request.kind == ContentKind.LIVE) LastChannel.watching(request)
            if (request.kind != ContentKind.CATCHUP) {
                catchupRequest = null
            } else if (restart) {
                catchupOffsetMs = (request.startMs ?: catchupStartMs) - catchupStartMs
            } else {
                catchupRequest = request
                catchupStartMs = request.startMs ?: 0L
                catchupEndMs = request.endMs ?: 0L
                catchupOffsetMs = 0L
            }
            current = item
            restoreAspect(request)
            liveRetries = 0
            ui.ended = false
            ui.message = null
            ui.isLive = item.isLive
            ui.catchup = request.kind == ContentKind.CATCHUP
            ui.downloadable = request.kind == ContentKind.MOVIE || request.kind == ContentKind.EPISODE || request.kind == ContentKind.CATCHUP
            ui.recording = request.kind == ContentKind.LIVE && request.itemId in recordingIds
            ui.title = item.title
            ui.subtitle = item.subtitle
            ui.nextEpisodeLabel = null
            ui.hasNext = false
            if (request.kind != ContentKind.CATCHUP) ui.programmes = emptyList()
            if (request.kind != ContentKind.LIVE && request.kind != ContentKind.CATCHUP) {
                ui.catchupAvailable = false
                ui.channel = null
            }
            val p = player ?: return@launch
            // Already playing this item (handed over from the preview, or picked again): keep going.
            if (p.currentMediaItem?.mediaId != PlayerHandoff.mediaIdFor(request) || p.playbackState == Player.STATE_IDLE) {
                // DRM streams need a player without the deinterlacing pipeline; known interlaced streams one with it.
                val target = if (!casting && !StreamsPlayers.suits(this@PlayerActivity, engine, item)) {
                    detach()?.release()
                    attach(StreamsPlayers.create(this@PlayerActivity, preferSoftwareAudio = softwareAudio, deinterlace = StreamsPlayers.wantsDeinterlace(this@PlayerActivity, item)))
                    player ?: return@launch
                } else {
                    p
                }
                measuredFps = 0
                fpsSampleAt = 0L
                ui.positionMs = if (request.kind == ContentKind.CATCHUP) catchupOffsetMs else 0L
                ui.durationMs = catchupTimelineMs()
                ui.bufferedMs = ui.positionMs
                ui.awaitingPicture = true
                watchForNoSignal(item)
                target.setMediaItem(StreamsPlayers.mediaItem(item), item.resumePositionMs)
                target.prepare()
            }
            if (request.kind == ContentKind.LIVE || request.kind == ContentKind.CATCHUP) {
                PlayerHandoff.channelInPlayer.value = channelList.firstOrNull { it.id == request.itemId } ?: PlayerHandoff.channelInPlayer.value
            }
            player?.playWhenReady = true
            watchFavourite(request)

            when (request.kind) {
                ContentKind.LIVE -> {
                    onLive(request, item)
                    prefetchNeighbours(request)
                }
                ContentKind.CATCHUP -> {
                    ui.hasNext = false
                    if (ui.channel?.id != request.itemId) {
                        ui.channel = channelList.firstOrNull { it.id == request.itemId } ?: graph.catalog.channel(request.playlistId, request.itemId)
                        ui.channel?.let(::loadArchive)
                    }
                    if (!restart) ui.pill = "Catch-up · ${request.titleHint ?: item.title}" + (request.startMs?.let { " · " + android.text.format.DateFormat.format("EEE d MMM, HH:mm", it) } ?: "")
                }
                ContentKind.EPISODE -> {
                    val seriesId = item.request.contextId
                    upNext = if (seriesId != null) {
                        ArrayDeque(graph.playback.followingEpisodes(request.playlistId, seriesId, request.itemId))
                    } else {
                        ArrayDeque()
                    }
                    val next = upNext.firstOrNull()
                    ui.nextEpisodeLabel = next?.label
                    ui.hasNext = next != null
                    resumeText(item)?.let { ui.pill = it }
                }
                else -> {
                    upNext.clear()
                    ui.nextEpisodeLabel = null
                    ui.hasNext = false
                    resumeText(item)?.let { ui.pill = it }
                }
            }
        }
    }

    /** The channel's own stream for [channel] (zapping, the strip, "Go live"); keeps the category for zapping. */
    private fun liveRequest(channel: Channel): PlaybackRequest {
        val r = current?.request
        return PlaybackRequest(channel.playlistId, ContentKind.LIVE, channel.id, contextId = r?.contextId.takeIf { r?.kind == ContentKind.LIVE || r?.kind == ContentKind.CATCHUP })
    }

    /** Past programmes of [channel] that its archive still has (newest first), plus the one on air (start over). */
    private var archive: List<Programme> = emptyList()

    private fun loadArchive(channel: Channel) {
        archive = emptyList()
        ui.catchupAvailable = channel.catchupDays > 0
        if (channel.catchupDays <= 0) return
        val key = channel.epgChannelId
        lifecycleScope.launch {
            suspend fun load() {
                val now = System.currentTimeMillis()
                val list = key?.let { runCatching { graph.epg.schedule(channel.playlistId, it, now - channel.catchupDays * 86_400_000L, now + 1) }.getOrNull() }.orEmpty()
                // The whole archive: hours without a programme name play by time.
                val all = withContext(kotlinx.coroutines.Dispatchers.Default) {
                    top.iptv18.streams.core.data.withArchiveSlots(list.distinctBy { it.startMs }, key ?: channel.id, channel.name, now - channel.catchupDays * 86_400_000L, now)
                        .filter { channel.canCatchUp(it, now) || it.isOnAt(now) }.sortedByDescending { it.startMs }
                }
                if (ui.channel?.id == channel.id) archive = all
            }
            load()
            if (runCatching { graph.epg.ensureArchive(channel.playlistId, listOf(channel)) }.getOrDefault(false)) load()
        }
    }

    private fun catchupChoices(): List<Choice> {
        val channel = ui.channel ?: return emptyList()
        if (archive.isEmpty()) {
            return listOf(Choice(if (channel.epgChannelId == null) "No guide for this channel" else "No past programmes in the guide", "Catch-up needs the TV guide to find programmes"))
        }
        val now = System.currentTimeMillis()
        val day = java.text.SimpleDateFormat("EEE d MMM", Locale.getDefault())
        val time = android.text.format.DateFormat.getTimeFormat(this)
        val playingStart = catchupRequest?.takeIf { current?.request?.kind == ContentKind.CATCHUP }?.startMs
        return archive.map { p ->
            val onAir = p.isOnAt(now)
            val whenText = (if (android.text.format.DateUtils.isToday(p.startMs)) "Today" else day.format(java.util.Date(p.startMs))) +
                "  ${time.format(java.util.Date(p.startMs))} – ${time.format(java.util.Date(p.stopMs))}"
            Choice(if (onAir) "Start over · ${p.title}" else p.title, whenText, selected = p.startMs == playingStart) {
                ui.sheet = null
                ui.overlay = Overlay.NONE
                play(PlaybackRequest(channel.playlistId, ContentKind.CATCHUP, channel.id, contextId = current?.request?.contextId, startMs = p.startMs, endMs = p.stopMs, titleHint = p.title))
            }
        }
    }

    override fun goLive() {
        val channel = ui.channel ?: return
        play(liveRequest(channel))
    }

    /**
     * Live seek bar: plays the channel from [atMs]. Streams with their own rewind window (HLS) seek inside it (no new
     * connection, so no waiting); otherwise the channel's catch-up archive plays from that time.
     */
    override fun timeshift(atMs: Long) {
        val item = current ?: return
        val channel = ui.channel ?: return
        val p = player
        val now = System.currentTimeMillis()
        if (p != null && item.isLive && p.isCurrentMediaItemDynamic && p.isCurrentMediaItemSeekable) {
            val offset = p.currentLiveOffset.takeIf { it != C.TIME_UNSET } ?: 0L
            val target = p.currentPosition - ((now - atMs) - offset)
            if (target >= 0) {
                p.seekTo(target)
                ui.pill = "−${(now - atMs) / 60_000} min"
                return
            }
        }
        if (!ui.catchupAvailable) {
            ui.pill = "Rewinding needs catch-up on this channel"
            return
        }
        val programme = ui.programmes.firstOrNull { it.startMs <= atMs && it.stopMs > atMs }
        play(
            PlaybackRequest(
                playlistId = item.request.playlistId, kind = ContentKind.CATCHUP, itemId = channel.id,
                startMs = atMs, endMs = programme?.stopMs?.coerceAtLeast(atMs + 60_000) ?: now,
                titleHint = programme?.title ?: channel.name,
            ),
        )
    }

    /** LIVE button: back to the live picture (from catch-up, or from behind live on a rewindable stream). */
    override fun jumpToLive() {
        val p = player ?: return
        when {
            ui.catchup -> goLive()
            p.isCurrentMediaItemDynamic && ui.liveBehindMs > 5_000 -> { p.seekToDefaultPosition(); p.play() }
            else -> ui.pill = "Live"
        }
    }

    // ---- Recording and downloads (saved to Download/Solapuri) ----

    /** Channel ids being recorded now. */
    private var recordingIds: Set<String> = emptySet()

    /** Record sheet: stop, or record until the programme ends / for a set time. */
    private fun recordChoices(): List<Choice> {
        val request = current?.request?.takeIf { it.kind == ContentKind.LIVE } ?: return emptyList()
        val job = graph.media.jobs.value.firstOrNull { it.kind == top.iptv18.streams.core.data.media.MediaKind.RECORDING && it.active && it.itemId == request.itemId }
        val format = android.text.format.DateFormat.getTimeFormat(this)
        if (job != null) {
            return listOf(
                Choice("Recording to Download/Solapuri/Recordings", job.stopAtMs?.let { "Until ${format.format(java.util.Date(it))}" }),
                Choice("Stop recording", "Keeps what was recorded") {
                    graph.media.stopRecording(job.id)
                    ui.pill = "Recording saved"
                    ui.sheet = null
                },
            )
        }
        val now = System.currentTimeMillis()
        val programme = ui.programmes.firstOrNull { it.startMs <= now && it.stopMs > now }
        val options = buildList {
            if (programme != null) add(Triple("Until this programme ends", "${programme.title} · ends ${format.format(java.util.Date(programme.stopMs))}", programme.stopMs))
            add(Triple("30 minutes", null, now + 30 * 60_000L))
            add(Triple("1 hour", null, now + 60 * 60_000L))
            add(Triple("2 hours", null, now + 2 * 60 * 60_000L))
            add(Triple("Until I stop it", "Up to 4 hours", now + 4 * 60 * 60_000L))
        }
        val maxConnections = connectionLimit
        val note = if (maxConnections == 1) {
            listOf(Choice("Your account allows 1 connection: recording uses this stream, so switching channel stops live TV or the recording."))
        } else {
            emptyList()
        }
        return note + options.map { (label, detail, stopAt) ->
            // Settings › Other › Recording › Stop recording after program end: extra minutes at the programme's end.
            val pad = if (programme != null && stopAt == programme.stopMs) graph.options.options.value.int(Opt.RECORD_AFTER) * 60_000L else 0L
            Choice(label, detail) { startRecording(request, stopAt + pad, programme?.title) }
        }
    }

    private var connectionLimit: Int? = null

    private fun startRecording(request: PlaybackRequest, stopAt: Long, programme: String?) {
        ui.sheet = null
        askNotificationPermission()
        lifecycleScope.launch {
            try {
                graph.media.record(request.playlistId, request.itemId, stopAt, programme)
                ui.pill = "Recording started"
            } catch (e: Exception) {
                ui.pill = e.userMessage()
            }
        }
    }

    override fun download() {
        val request = current?.request ?: return
        askNotificationPermission()
        lifecycleScope.launch {
            try {
                when (request.kind) {
                    ContentKind.MOVIE -> graph.media.downloadMovie(request.playlistId, request.itemId)
                    ContentKind.EPISODE -> graph.media.downloadEpisode(request.playlistId, request.itemId)
                    // The whole programme, also after seeking inside it.
                    ContentKind.CATCHUP -> (catchupRequest ?: request).let { graph.media.downloadCatchUp(it, it.titleHint ?: ui.title, ui.channel?.name ?: "Catch-up") }
                    else -> return@launch
                }
                ui.pill = "Downloading to Download/Solapuri"
            } catch (e: Exception) {
                ui.pill = e.userMessage()
            }
        }
    }

    /**
     * Android 13+: the progress notification needs permission. Android 9 and older: saving to the Download
     * folder needs the storage permission.
     */
    private fun askNotificationPermission() {
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(android.Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) add(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) requestPermissions(wanted.toTypedArray(), 41)
    }

    private suspend fun onLive(request: PlaybackRequest, item: PlayableItem) {
        ui.hasNext = false
        // The strip, the channel list and channel up/down use the channel's own group (like a set-top box), also
        // when it was opened from All, Favourites, Recently watched, search or the home screen; switching to a
        // channel of another group (for example from Recent) loads that group.
        if (channelList.none { it.id == request.itemId }) {
            val includeLocked = graph.parental.includeLocked.first()
            val here = graph.catalog.channel(request.playlistId, request.itemId)
            // Opened from Favourites: zapping stays in Favourites; otherwise the channel's own group.
            val group = request.contextId?.takeIf { (it == CategoryIds.FAVORITES || it == here?.categoryId) && channelList.isEmpty() }
                ?: here?.categoryId
                ?: CategoryIds.ALL
            channelList = graph.catalog.guideChannels(request.playlistId, group, includeLocked, limit = 100_000)
            ui.channels = channelList
            ui.groupId = group
            updateGroupLabel(request.playlistId, group)
            rememberGroup(request.playlistId, group)
            if (guideJob == null) {
                guideJob = lifecycleScope.launch { graph.epg.nowPlaying(request.playlistId).collect { ui.nowPlaying = it } }
            }
        }
        // "Recently watched" channels, after Settings › Appearance › Player › History › Delay before adding to history.
        val historyDelay = graph.options.options.value.int(Opt.HISTORY_DELAY) * 1_000L
        if (historyDelay <= 0) {
            graph.playback.saveProgress(item, 0, 0)
        } else {
            lifecycleScope.launch {
                delay(historyDelay)
                if (current?.request == item.request) runCatching { graph.playback.saveProgress(item, 0, 0) }
            }
        }
        val channel = channelList.firstOrNull { it.id == request.itemId } ?: graph.catalog.channel(request.playlistId, request.itemId)
        ui.channel = channel
        if (channel != null) {
            PlayerHandoff.channelInPlayer.value = channel
            loadArchive(channel)
            // Recent channels (Right / the Recent list): count and delay from Settings › Appearance › Player › History.
            val o = graph.options.options.value
            val recentDelay = o.int(Opt.RECENT_DELAY) * 1_000L
            val addRecent = { ui.recent = (listOf(channel) + ui.recent.filter { it.id != channel.id }).take(o.int(Opt.RECENT_COUNT).coerceAtLeast(1)) }
            if (recentDelay <= 0) addRecent() else lifecycleScope.launch { delay(recentDelay); if (current?.request?.itemId == channel.id) addRecent() }
            // A channel change shows the info overlay briefly (not over the options or a sheet).
            // Settings › Appearance › Player › Info panel › Show info panel when switching channels.
            ui.switchedAt = System.currentTimeMillis()
            if (ui.overlay == Overlay.NONE && graph.options.options.value.bool(Opt.INFO_ON_SWITCH)) ui.show(Overlay.INFO)
            val key = channel.epgChannelId ?: return
            // Portals that send the guide per channel: this channel (and its neighbours in the strip) first.
            runCatching { graph.epg.ensureChannels(request.playlistId, listOf(key)) }
            channelList.indexOfFirst { it.id == channel.id }.takeIf { it >= 0 }?.let { i ->
                graph.epg.requestChannels(request.playlistId, channelList.subList((i - 6).coerceAtLeast(0), (i + 7).coerceAtMost(channelList.size)).mapNotNull { it.epgChannelId })
            }
            val now = System.currentTimeMillis()
            val programmes = runCatching { graph.epg.schedule(request.playlistId, key, now - 3 * 3_600_000L, now + 8 * 3_600_000L) }.getOrDefault(emptyList())
            if (current?.request?.itemId == channel.id) {
                ui.programmes = programmes
                programmes.firstOrNull { it.isOnAt(now) }?.let { ui.subtitle = it.title }
            }
        }
    }

    private fun watchFavourite(request: PlaybackRequest) {
        favouriteJob?.cancel()
        favouriteJob = lifecycleScope.launch {
            graph.catalog.isFavorite(request.playlistId, request.kind.favouriteKind(), request.itemId).collect { ui.favourite = it }
        }
    }

    /** Favourites are stored per content kind; episodes count as their series. */
    private fun ContentKind.favouriteKind(): ContentKind = this

    // ---- PlayerActions (called by the overlay) ----

    /** Back to the guide: the picture shrinks into the preview window (a fade when the guide has no preview). */
    private fun closeToGuide() {
        if (!graph.options.options.value.bool(Opt.GUIDE_PREVIEW)) return close()
        handBackIfLive()
        if (Build.VERSION.SDK_INT >= 34) overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.streams_hold, R.anim.streams_zoom_out)
        finish()
        if (Build.VERSION.SDK_INT < 34) {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.streams_hold, R.anim.streams_zoom_out)
        }
    }

    override fun close() {
        markReturn()
        handBackIfLive()
        // A short fade back to the guide / app.
        if (Build.VERSION.SDK_INT >= 34) overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.streams_fade_in, R.anim.streams_fade_out)
        finish()
        if (Build.VERSION.SDK_INT < 34) {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.streams_fade_in, R.anim.streams_fade_out)
        }
    }

    override fun enterPip() {
        if (!pipSupported || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        ui.overlay = Overlay.NONE
        ui.sheet = null
        runCatching { enterPictureInPictureMode(pipParams()) }
    }

    override fun togglePlay() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else {
            if (p.playbackState == Player.STATE_ENDED) {
                ui.ended = false
                p.seekTo(0)
            }
            p.play()
        }
    }

    override fun seekBy(deltaMs: Long) {
        val p = player ?: return
        if (current?.isLive == true) return
        if (catchupTimelineMs() > 0) {
            seekCatchup((pendingSeekMs ?: ui.positionMs) + deltaMs)
            return
        }
        val duration = p.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        ui.ended = false
        p.seekTo((p.currentPosition + deltaMs).coerceIn(0, duration))
        refreshProgress()
    }

    override fun seekTo(positionMs: Long) {
        if (catchupTimelineMs() > 0) {
            seekCatchup(positionMs)
            return
        }
        ui.ended = false
        player?.seekTo(positionMs.coerceAtLeast(0))
        refreshProgress()
    }

    override fun playChannel(channel: Channel) {
        val request = current?.request ?: return
        if (channel.id == request.itemId && request.kind == ContentKind.LIVE) return
        play(liveRequest(channel))
    }

    // ---- Swipe gestures: brightness (this window only) and media volume ----

    override fun adjustBrightness(delta: Float): Float {
        val lp = window.attributes
        var current = lp.screenBrightness
        if (current < 0f) {
            // Following the system setting: start from it (0..255 on most devices).
            current = runCatching { android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(0.5f).coerceIn(0.05f, 1f)
        }
        val next = (current + delta).coerceIn(0.01f, 1f)
        lp.screenBrightness = next
        window.attributes = lp
        return next
    }

    private var volumeFraction = -1f

    override fun adjustVolume(delta: Float): Float {
        val audio = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
        val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        if (volumeFraction < 0f) volumeFraction = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / max
        volumeFraction = (volumeFraction + delta).coerceIn(0f, 1f)
        val index = Math.round(volumeFraction * max)
        if (index != audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)) {
            audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, index, 0)
        }
        return volumeFraction
    }

    override fun nextEpisode() {
        upNext.removeFirstOrNull()?.let { play(it.request) }
    }

    override fun toggleFavourite() {
        val request = current?.request ?: return
        lifecycleScope.launch {
            graph.catalog.toggleFavorite(request.playlistId, request.kind.favouriteKind(), request.itemId)
            ui.pill = if (ui.favourite) "Added to favourites" else "Removed from favourites"
        }
    }

    override fun openMultiview() {
        PlayerHooks.open(this, PlayerHooks.Destination.MULTIVIEW)
        close()
    }

    /**
     * Settings keeps the stream playing: on TV it opens over the picture; on phones it opens in the app while the
     * stream continues in picture-in-picture.
     */
    override fun openSettings() {
        if (isTv && PlayerHooks.settingsPanel != null) {
            ui.sheet = null
            ui.overlay = Overlay.NONE
            ui.settingsOpen = true
            return
        }
        if (pipSupported && ui.canPip && wantsPip() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            enterPip()
            PlayerHooks.open(this, PlayerHooks.Destination.SETTINGS)
        } else {
            PlayerHooks.open(this, PlayerHooks.Destination.SETTINGS)
            close()
        }
    }

    /** The group the live channel is watched in: the next app start (last channel) zaps in it and Back shows it. */
    private fun rememberGroup(playlistId: Long, groupId: String) {
        lifecycleScope.launch { graph.options.set(Opt.P_LAST_LIVE_GROUP + playlistId, groupId) }
    }

    /** Back / close on a live channel: the app's channel list opens its group and highlights it (TV guide, phone). */
    private fun markReturn() {
        val channel = ui.channel ?: return
        if (current?.isLive != true) return
        PlayerHooks.returnTo.value = PlayerHooks.ReturnTarget(channel.playlistId, channel.id, ui.groupId ?: channel.categoryId)
    }

    /** Settings › Appearance › Player › Info panel › Show playlist and group name: "Playlist · Group". */
    private fun updateGroupLabel(playlistId: Long, groupId: String) {
        lifecycleScope.launch {
            val playlist = runCatching { graph.playlists.get(playlistId)?.name }.getOrNull()
            val group = when (groupId) {
                CategoryIds.ALL -> "All channels"
                CategoryIds.FAVORITES -> "Favourites"
                else -> runCatching { graph.catalog.allCategories(playlistId, ContentKind.LIVE).first().firstOrNull { it.id == groupId }?.name }.getOrNull()
            }
            ui.groupLabel = listOfNotNull(playlist, group).joinToString("  ·  ")
        }
    }

    /** Channel list › groups (TV): All, Favourites and the playlist's live groups. */
    override fun loadGroups() {
        val pid = current?.request?.playlistId ?: return
        if (ui.groups.isNotEmpty()) return
        lifecycleScope.launch {
            val groups = runCatching { graph.catalog.categories(pid, ContentKind.LIVE).first() }.getOrDefault(emptyList())
            ui.groups = listOf(CategoryIds.ALL to "All channels", CategoryIds.FAVORITES to "Favourites") + groups.map { it.id to it.name }
        }
    }

    /** Channel list › a group: its channels fill the list (and channel up/down follow it). */
    override fun openGroup(groupId: String) {
        val pid = current?.request?.playlistId ?: return
        lifecycleScope.launch {
            val include = graph.parental.includeLocked.first()
            val list = runCatching { graph.catalog.guideChannels(pid, groupId, include, limit = 100_000) }.getOrDefault(emptyList())
            if (list.isEmpty()) {
                ui.pill = "No channels in this group"
                return@launch
            }
            channelList = list
            ui.channels = list
            ui.groupId = groupId
            ui.listLevel = 0
            updateGroupLabel(pid, groupId)
            rememberGroup(pid, groupId)
        }
    }

    /** Channel list › menu: leaves full screen for an app section. */
    override fun openSection(destination: PlayerHooks.Destination) {
        ui.sheet = null
        if (destination == PlayerHooks.Destination.SETTINGS) {
            openSettings()
            return
        }
        PlayerHooks.open(this, destination)
        close()
    }

    override fun playRequest(request: PlaybackRequest) {
        if (request.kind == ContentKind.SERIES) {
            // A show reminder opens the show's page in the app.
            PlayerHooks.pendingSeries = request.playlistId to request.itemId
            openInApp(PlayerHooks.Destination.SERIES)
            return
        }
        play(request)
    }

    override fun openInApp(destination: PlayerHooks.Destination) {
        ui.settingsOpen = false
        PlayerHooks.open(this, destination)
        close()
    }

    override fun setAudioDelay(ms: Int) {
        val value = ms.coerceIn(-2_000, 2_000)
        StreamsPlayers.audioDelayMs = value
        ui.audioDelayMs = value
    }

    override fun choices(sheet: Sheet): List<Choice> {
        val p = player
        val tracks = p?.currentTracks ?: Tracks.EMPTY
        return when (sheet) {
            Sheet.VIDEO -> {
                val list = StreamsPlayers.trackChoices(tracks, C.TRACK_TYPE_VIDEO)
                val overridden = videoOverridden()
                listOf(Choice("Auto", "Best quality for the connection", selected = !overridden) { clearOverride(C.TRACK_TYPE_VIDEO); ui.videoLabel = "Auto" }) +
                    list.map { c -> Choice(c.label, c.detail, selected = overridden && c.selected) { select(c); ui.videoLabel = c.label } }
            }
            Sheet.AUDIO -> {
                val list = StreamsPlayers.trackChoices(tracks, C.TRACK_TYPE_AUDIO)
                if (list.isEmpty()) listOf(Choice("No audio tracks")) else list.map { c -> Choice(c.label, c.detail, c.selected) { select(c); ui.audioLabel = c.label } }
            }
            Sheet.SUBTITLES -> {
                val list = StreamsPlayers.trackChoices(tracks, C.TRACK_TYPE_TEXT)
                val off = p?.trackSelectionParameters?.disabledTrackTypes?.contains(C.TRACK_TYPE_TEXT) == true || list.none { it.selected }
                listOf(Choice("Off", selected = off) {
                    player?.let { it.trackSelectionParameters = it.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build() }
                    ui.subtitleLabel = "Off"
                }) + list.map { c ->
                    Choice(c.label, c.detail, !off && c.selected) {
                        player?.let { it.trackSelectionParameters = it.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build() }
                        select(c)
                        ui.subtitleLabel = c.label
                    }
                }
            }
            Sheet.ASPECT -> ASPECTS.mapIndexed { i, a -> Choice(a.label, a.detail, i == aspectIndex, radio = true) { setAspect(i) } } +
                Choice(
                    if (ui.isLive || ui.catchup) "Apply to all channels" else "Apply to all movies and episodes",
                    "Use ${ASPECTS[aspectIndex].label} by default",
                ) { applyAspectToAll() }
            Sheet.SLEEP -> listOf(0, 15, 30, 45, 60, 90, 120).map { m ->
                Choice(if (m == 0) "Off" else "$m minutes", selected = m == sleepMinutes) { setSleep(m) }
            }
            Sheet.SPEED -> listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).map { s ->
                Choice(if (s == 1f) "Normal" else "$s×", selected = ui.speed == s) {
                    ui.speed = s
                    player?.playbackParameters = PlaybackParameters(s)
                }
            }
            Sheet.STREAM_OPTIONS -> streamOptions(tracks)
            Sheet.CATCH_UP -> catchupChoices()
            Sheet.RECORD -> recordChoices()
            Sheet.AUDIO_DELAY, Sheet.CHANNELS, Sheet.RECENT -> emptyList()
        }
    }

    private fun streamOptions(tracks: Tracks): List<Choice> = buildList {
        val request = current?.request
        if (StreamsPlayers.hasSoftwareAudio) {
            add(Choice("Audio decoder", if (softwareAudio) "Software (FFmpeg)" else "Device (hardware)", onPick = { switchAudioDecoder() }))
        }
        add(Choice("Video decoder", "Device (hardware)"))
        if (request != null) add(Choice("Open in another player", "Hand this stream to an installed video app", onPick = {
            player?.pause()
            Playback.openExternal(this@PlayerActivity, request)
        }))
        add(Choice("Reload stream", "Reconnect to the provider", onPick = {
            ui.sheet = null
            player?.let { p ->
                p.stop()
                p.prepare()
                p.play()
            }
        }))
        // Playback health (also used to diagnose stutter): how much is buffered ahead, frames dropped so far.
        engine?.let { exo ->
            val ahead = (exo.bufferedPosition - exo.currentPosition).coerceAtLeast(0) / 1000f
            val counters = exo.videoDecoderCounters?.also { it.ensureUpdated() }
            add(Choice("Buffer", String.format(Locale.US, "%.1f s ahead", ahead)))
            if (counters != null) {
                add(Choice("Frames", "${counters.renderedOutputBufferCount} shown · ${counters.droppedBufferCount} dropped · ${counters.skippedOutputBufferCount} skipped"))
            }
        }
        // Stream information.
        val video = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
        val audio = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
        val vf = video?.let { g -> (0 until g.length).firstOrNull(g::isTrackSelected)?.let(g::getTrackFormat) }
        val af = audio?.let { g -> (0 until g.length).firstOrNull(g::isTrackSelected)?.let(g::getTrackFormat) }
        vf?.let { f ->
            add(Choice("Video", listOfNotNull(
                if (f.width > 0) "${f.width} × ${f.height}" else null,
                StreamsPlayers.scanOf(engine)?.scan,
                StreamsPlayers.scanOf(engine)?.mergedFields?.takeIf { it > 0 }?.let { "$it field pairs joined" },
                f.frameRate.takeIf { it > 0 }?.let { "${Math.round(it)} fps" },
                f.sampleMimeType?.substringAfter('/'),
            ).joinToString(" · ")))
            add(Choice("Deinterlace", when {
                StreamsPlayers.deinterlaceActive(engine) -> "On"
                current?.drm != null -> "Off (protected stream)"
                else -> "Off"
            }))
        }
        StreamsPlayers.scanOf(engine)?.timeJumps?.takeIf { it > 0 }?.let { add(Choice("Time jumps", "$it smoothed over")) }
        StreamsPlayers.scanOf(engine)?.parameterChanges?.takeIf { it > 0 }?.let { add(Choice("Video setup changes", "$it (decoder updated)")) }
        current?.drm?.let { add(Choice("Protection", it.scheme.replaceFirstChar(Char::uppercase))) }
        af?.let { f ->
            add(Choice("Audio", listOfNotNull(
                f.sampleMimeType?.substringAfter('/'),
                StreamsPlayers.channelsName(f.channelCount),
                f.sampleRate.takeIf { it > 0 }?.let { "${it / 1000} kHz" },
            ).joinToString(" · ")))
        }
    }

    private fun select(choice: StreamsPlayers.TrackChoice) {
        val p = player ?: return
        val group = choice.group ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, choice.index))
            .build()
    }

    private fun clearOverride(type: Int) {
        val p = player ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().clearOverridesOfType(type).build()
    }

    /** Rebuilds the player with the other audio decoder preference and continues where it was. */
    private fun switchAudioDecoder() {
        val request = current?.request ?: return
        val position = player?.currentPosition ?: 0L
        softwareAudio = !softwareAudio
        detach()?.release()
        attach(StreamsPlayers.create(this, preferSoftwareAudio = softwareAudio, deinterlace = StreamsPlayers.deinterlacing(engine)))
        val item = current ?: return
        player?.setMediaItem(StreamsPlayers.mediaItem(item), if (item.isLive) C.TIME_UNSET else position)
        player?.prepare()
        player?.play()
        ui.pill = if (softwareAudio) "Software audio decoder" else "Device audio decoder"
        ui.sheet = null
        play(request)
    }

    private fun setSleep(minutes: Int) {
        sleepMinutes = minutes
        sleepJob?.cancel()
        if (minutes == 0) {
            ui.sleepLabel = "Off"
            ui.pill = "Sleep timer off"
            return
        }
        ui.pill = "Stops in $minutes minutes"
        sleepJob = lifecycleScope.launch {
            for (left in minutes downTo 1) {
                ui.sleepLabel = "${left} min"
                delay(60_000)
            }
            player?.pause()
            ui.message = PlayerMessage("Sleep timer: playback stopped.", listOf("Close" to { close() }, "Keep watching" to { ui.message = null; player?.play() }))
        }
    }

    // ---- Picture format ----

    /**
     * A display mode. [ratio]: the picture is stretched into a frame of that shape. [band]: the picture is enlarged
     * until a band of that shape inside it (a letterboxed film) fills the screen. [scale]: the fitted picture is shrunk.
     */
    private data class AspectMode(
        val id: String, val label: String, val detail: String, val mode: Int,
        val ratio: Float? = null, val band: Float? = null, val scale: Float = 1f,
    )

    private fun aspectKey(request: PlaybackRequest): String {
        val group = if (request.kind == ContentKind.LIVE || request.kind == ContentKind.CATCHUP) "live" else request.kind.name.lowercase()
        return "${request.playlistId}/$group/${request.itemId}"
    }

    private fun isLiveKind(request: PlaybackRequest) = request.kind == ContentKind.LIVE || request.kind == ContentKind.CATCHUP

    private fun aspectItems(): org.json.JSONObject =
        runCatching { org.json.JSONObject(graph.options.options.value.string(Opt.ASPECT_ITEMS)) }.getOrElse { org.json.JSONObject() }

    /** The display mode saved for this channel or video, else the default for channels / videos. */
    private fun restoreAspect(request: PlaybackRequest) {
        val o = graph.options.options.value
        val id = aspectItems().optString(aspectKey(request)).ifEmpty { o.string(if (isLiveKind(request)) Opt.ASPECT_LIVE else Opt.ASPECT_VOD) }
        val index = ASPECTS.indexOfFirst { it.id == id }.coerceAtLeast(0)
        if (index != aspectIndex) {
            aspectIndex = index
            applyAspect()
        }
        ui.aspectLabel = ASPECTS[aspectIndex].label
    }

    /** Picked in the Display mode sheet: used now and remembered for this channel or video. */
    private fun setAspect(index: Int) {
        aspectIndex = index
        ui.aspectLabel = ASPECTS[index].label
        applyAspect()
        val request = current?.request ?: return
        val key = aspectKey(request)
        val defaultId = graph.options.options.value.string(if (isLiveKind(request)) Opt.ASPECT_LIVE else Opt.ASPECT_VOD).ifEmpty { ASPECTS[0].id }
        lifecycleScope.launch {
            val items = aspectItems()
            items.remove(key)
            if (ASPECTS[index].id != defaultId) items.put(key, ASPECTS[index].id)
            // Keeps the newest few hundred choices.
            val keys = items.keys().asSequence().toList()
            if (keys.size > 400) keys.take(keys.size - 400).forEach(items::remove)
            graph.options.set(Opt.ASPECT_ITEMS, items.toString())
        }
    }

    /** Makes the current mode the default for every channel (or every video) and drops their own choices. */
    private fun applyAspectToAll() {
        val request = current?.request ?: return
        val live = isLiveKind(request)
        val id = ASPECTS[aspectIndex].id
        lifecycleScope.launch {
            graph.options.set(if (live) Opt.ASPECT_LIVE else Opt.ASPECT_VOD, id)
            val items = aspectItems()
            items.keys().asSequence().toList().filter { k -> k.contains("/live/") == live }.forEach(items::remove)
            graph.options.set(Opt.ASPECT_ITEMS, items.toString())
            ui.pill = "${ASPECTS[aspectIndex].label} for all " + if (live) "channels" else "movies and episodes"
        }
        ui.sheet = null
    }

    private fun applyAspect() {
        val a = ASPECTS[aspectIndex]
        val lp = playerView.layoutParams as? FrameLayout.LayoutParams ?: return
        val w = root.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val h = root.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        lp.gravity = Gravity.CENTER
        playerView.resizeMode = a.mode
        val ratio = a.ratio
        val band = a.band
        when {
            ratio != null -> {
                if (w.toFloat() / h > ratio) {
                    lp.height = h
                    lp.width = (h * ratio).toInt()
                } else {
                    lp.width = w
                    lp.height = (w / ratio).toInt()
                }
            }
            band != null -> {
                // The fitted picture, enlarged until its band covers the screen; the view is larger than the screen
                // and centred, so the edges (the black bars and a little of the sides) are cut off.
                val size = player?.videoSize
                val video = if (size != null && size.width > 0 && size.height > 0) size.width * size.pixelWidthHeightRatio / size.height else 16f / 9f
                val fw: Float
                val fh: Float
                if (w.toFloat() / h > video) { fh = h.toFloat(); fw = fh * video } else { fw = w.toFloat(); fh = fw / video }
                val bh = minOf(fh, fw / band)
                val k = maxOf(w / fw, h / bh, 1f)
                lp.width = (fw * k).toInt()
                lp.height = (fh * k).toInt()
            }
            a.scale != 1f -> {
                lp.width = (w * a.scale).toInt()
                lp.height = (h * a.scale).toInt()
            }
            else -> {
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                lp.height = ViewGroup.LayoutParams.MATCH_PARENT
            }
        }
        playerView.layoutParams = lp
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        root.post { applyAspect() }
    }

    // ---- Keys (TV remotes, keyboards) ----

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        heldOk.onKey(event)
        val item = current
        val down = event.action == KeyEvent.ACTION_DOWN
        // Settings over the picture: every key belongs to the panel (Back is handled by the panel itself).
        if (ui.settingsOpen) return super.dispatchKeyEvent(event)
        // The remote's Search key: the app's own search (the player closes, like the Guide key).
        if (event.keyCode == KeyEvent.KEYCODE_SEARCH) {
            if (event.action == KeyEvent.ACTION_UP) {
                PlayerHooks.open(this, PlayerHooks.Destination.SEARCH)
                close()
            }
            return true
        }
        // A remote's number keys are a direct channel-entry affordance.  Handle them before the
        // overlay/sheet routing so typing "101" continues to work even while the programme card
        // or controls are visible.
        if (down && item?.isLive == true) {
            val digit = when (event.keyCode) {
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> event.keyCode - KeyEvent.KEYCODE_0
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> event.keyCode - KeyEvent.KEYCODE_NUMPAD_0
                else -> -1
            }
            if (digit >= 0) {
                onDigit(digit)
                return true
            }
        }
        val key = RemoteKey.of(event.keyCode) ?: return super.dispatchKeyEvent(event)
        val o = graph.options.options.value
        val overlayOpen = ui.overlay != Overlay.NONE || ui.sheet != null || ui.message?.actions?.isNotEmpty() == true
        // After a held OK opened the menu, the rest of that press (repeats and the release) is swallowed, so it
        // does not also pick the menu's first option. A new press starts clean.
        if (key == RemoteKey.OK) {
            if (down && event.repeatCount == 0) okHeld = false
            if (okHeld) {
                if (!down) okHeld = false
                return true
            }
        }
        // Held OK opens the menu on everything (live, movies, episodes), even while the controls are shown;
        // the rest of that press (repeats and the release) is swallowed so it does not also click a control.
        if (key == RemoteKey.OK && (overlayOpen || ui.nextPromptVisible) && ui.sheet == null && !ui.locked) {
            if (down && event.repeatCount == 1) {
                okHeld = true
                perform(RemoteMap.player(o, RemoteKey.OK, true, isTv), item)
                return true
            }
            if (okHeld) {
                if (!down) okHeld = false
                return true
            }
            if (!overlayOpen && ui.nextPromptVisible) {
                if (!down && event.repeatCount == 0) nextEpisode()
                return true
            }
        }
        // Overlay or sheet open: the D-pad, OK and Back move inside it; other keys keep their actions.
        if (overlayOpen && (key.navigation || ui.locked)) {
            if (down) ui.touch++
            return super.dispatchKeyEvent(event)
        }
        // Movies, episodes and catch-up: the D-pad and RW/FF seek (Settings › Remote control › Seeking options).
        if (item?.isLive == false && down) {
            val catchup = ui.catchup
            val arrows = !catchup || o.bool(Opt.SEEK_LEFT_RIGHT)
            val mediaKeys = !catchup || o.bool(Opt.SEEK_MEDIA_KEYS)
            val upDown = catchup && o.bool(Opt.SEEK_UP_DOWN)
            val big = ui.skipMs * 6
            val delta = when {
                key == RemoteKey.LEFT && arrows -> -ui.skipMs
                key == RemoteKey.REWIND && mediaKeys -> -ui.skipMs
                key == RemoteKey.RIGHT && arrows -> ui.skipMs
                key == RemoteKey.FAST_FORWARD && mediaKeys -> ui.skipMs
                key == RemoteKey.UP && upDown -> big
                key == RemoteKey.DOWN && upDown -> -big
                else -> 0L
            }
            if (delta != 0L) {
                seekBy(delta)
                remoteSeekFeedback((if (delta > 0) "+" else "−") + "${kotlin.math.abs(delta) / 1000} s")
                return true
            }
            if (key == RemoteKey.OK && event.repeatCount == 0 && !overlayOpen) {
                ui.show(Overlay.INFO)
                return true
            }
        }
        // Settings › Remote control › Player: each key's short and long press.
        val long = RemoteMap.player(o, key, true, isTv)
        // Back keeps the system's own handling when it simply goes back.
        if (key == RemoteKey.BACK && long == PlayerKeyAction.NONE && RemoteMap.player(o, key, false, isTv) == PlayerKeyAction.BACK) {
            return super.dispatchKeyEvent(event)
        }
        val used = keyPress.handle(event, hasLong = long != PlayerKeyAction.NONE) { isLong ->
            if (isLong && key == RemoteKey.OK) okHeld = true
            perform(if (isLong) long else RemoteMap.player(o, key, false, isTv), item)
        }
        return used || super.dispatchKeyEvent(event)
    }

    private val keyPress = RemotePress()

    // Held OK works the same on remotes that send no key repeats.
    private val heldOk = top.iptv18.streams.core.data.HeldOkRepeat { dispatchKeyEvent(it) }

    /**
     * Seeking with the remote only seeks: the play/pause controls do not open. With the controls already on screen
     * they stay (the seek bar moves); otherwise a small "+10 s" hint with the new time shows briefly.
     */
    private fun remoteSeekFeedback(label: String) {
        if (ui.overlay == Overlay.INFO && ui.sheet == null) {
            ui.touch++
            ui.pill = label
        } else {
            ui.seekHint(label)
        }
    }
    /** Runs a remote control action; false when it does not apply here (the key then does its usual thing). */
    private fun perform(action: PlayerKeyAction, item: PlayableItem?): Boolean {
        val live = item?.isLive == true
        when (action) {
            PlayerKeyAction.NONE -> return false
            PlayerKeyAction.INFO -> { ui.sheet = null; ui.show(Overlay.INFO) }
            PlayerKeyAction.MENU -> { ui.sheet = null; ui.show(Overlay.OPTIONS) }
            PlayerKeyAction.BACK -> onBackKey()
            PlayerKeyAction.STOP -> close()
            PlayerKeyAction.CHANNELS -> if (live) ui.sheet = Sheet.CHANNELS else return false
            PlayerKeyAction.RECENT -> if (live) ui.sheet = Sheet.RECENT else return false
            PlayerKeyAction.LAST_CHANNEL -> {
                if (!live) return false
                val previous = previousLive
                if (previous != null) play(previous) else ui.pill = "No previous channel"
            }
            PlayerKeyAction.NEXT_CHANNEL -> if (live && channelList.size > 1) zap(item!!, 1) else return false
            PlayerKeyAction.PREV_CHANNEL -> if (live && channelList.size > 1) zap(item!!, -1) else return false
            PlayerKeyAction.GUIDE -> { PlayerHooks.open(this, PlayerHooks.Destination.GUIDE); close() }
            PlayerKeyAction.PLAY_PAUSE -> togglePlay()
            PlayerKeyAction.SEEK_BACK -> if (live) rewindLive() else { seekBy(-ui.skipMs); remoteSeekFeedback("−${ui.skipMs / 1000} s") }
            PlayerKeyAction.SEEK_FORWARD -> if (live) {
                if (ui.liveBehindMs > 5_000) timeshift(System.currentTimeMillis() - ui.liveBehindMs + ui.skipMs) else ui.pill = "Live"
            } else {
                seekBy(ui.skipMs); remoteSeekFeedback("+${ui.skipMs / 1000} s")
            }
            PlayerKeyAction.GO_LIVE -> jumpToLive()
            PlayerKeyAction.RECORD -> if (live) ui.sheet = Sheet.RECORD else return false
            PlayerKeyAction.FAVOURITE -> toggleFavourite()
            PlayerKeyAction.CATCHUP -> if (ui.catchupAvailable) ui.sheet = Sheet.CATCH_UP else ui.pill = "No catch-up on this channel"
            PlayerKeyAction.SETTINGS -> openSettings()
            PlayerKeyAction.MULTIVIEW -> openMultiview()
            PlayerKeyAction.AUDIO -> ui.sheet = Sheet.AUDIO
            PlayerKeyAction.SUBTITLES -> ui.sheet = Sheet.SUBTITLES
            PlayerKeyAction.ASPECT -> ui.sheet = Sheet.ASPECT
            PlayerKeyAction.SLEEP -> ui.sheet = Sheet.SLEEP
        }
        return true
    }

    /** Rewind on a live channel: back one skip step (rewind window or catch-up). */
    private fun rewindLive() {
        val at = System.currentTimeMillis() - ui.liveBehindMs - maxOf(ui.skipMs, 30_000L)
        timeshift(at)
    }
    /**
     * Back: close a sheet, then the overlay. Phone live channels go back to the app's preview (the stream continues
     * there); other phone playback goes to picture-in-picture while playing; else close.
     */
    private fun onBackKey() {
        when {
            ui.locked -> ui.lockHint++
            ui.sheet == Sheet.CHANNELS && ui.listLevel > 0 -> ui.listLevel--
            ui.sheet != null -> ui.sheet = null
            ui.overlay != Overlay.NONE -> ui.overlay = Overlay.NONE
            !isTv && current?.isLive == true -> close()
            ui.canPip && wantsPip() -> { markReturn(); enterPip() }
            // TV, live: Back opens the guide; the channel keeps playing in its preview, and the picture zooms
            // back into it.
            isTv && current?.isLive == true && PlayerHooks.returnToCaller -> {
                PlayerHooks.returnToCaller = false
                close()
            }
            isTv && current?.isLive == true -> {
                // The guide opens this channel's group and highlights it.
                markReturn()
                if (isTaskRoot) PlayerHooks.open(this, PlayerHooks.Destination.GUIDE) else PlayerHooks.request(PlayerHooks.Destination.GUIDE)
                closeToGuide()
            }
            else -> close()
        }
    }

    /** OK is being held (the options opened); the rest of the press is ignored. */
    private var okHeld = false

    /** The live channel watched before the current one (Right on the remote returns to it); kept across players. */
    private val previousLive: PlaybackRequest? get() = LastChannel.previous

    private var zapJob: Job? = null

    /** The channels above and below get their stream links now, so channel up/down starts at once. */
    private fun prefetchNeighbours(request: PlaybackRequest) {
        val index = channelList.indexOfFirst { it.id == request.itemId }
        if (index < 0 || channelList.size < 2) return
        listOf(1, -1).map { channelList[(index + it).mod(channelList.size)] }.distinctBy { it.id }.forEach { c ->
            lifecycleScope.launch { runCatching { graph.playback.prefetch(liveRequest(c)) } }
        }
    }

    /**
     * Channel up/down like a set-top box: the info card shows the next channel at once; the stream opens when the
     * user stops pressing (so flicking through five channels opens one stream, not five).
     */
    private fun zap(item: PlayableItem, step: Int) {
        val from = ui.channel?.id ?: item.request.itemId
        val index = channelList.indexOfFirst { it.id == from }
        if (index < 0) return
        val target = channelList[(index + step).mod(channelList.size)]
        ui.channel = target
        ui.title = target.name
        ui.subtitle = target.epgChannelId?.let { ui.nowPlaying[it] }?.title
        ui.programmes = emptyList()
        if (ui.overlay == Overlay.NONE) ui.show(Overlay.INFO) else ui.touch++
        zapJob?.cancel()
        zapJob = lifecycleScope.launch {
            delay(ZAP_SETTLE_MS)
            play(liveRequest(target))
        }
    }

    /** Number keys on a remote: collect digits, then jump to that channel number after a short pause. */
    private fun onDigit(digit: Int) {
        if (numberBuffer.length >= 5) return
        numberBuffer += digit
        ui.number = numberBuffer
        numberJob?.cancel()
        numberJob = lifecycleScope.launch {
            // The channel with that number in the playlist being watched (numbers are 1–N per playlist): this group
            // first, otherwise any group (shown while typing). A channel of another group switches the channel list
            // and zapping to its group.
            val request = current?.request
            val typed = numberBuffer.toIntOrNull()
            ui.numberChannel = typed?.takeIf { n -> channelList.none { it.number == n } }?.let { n ->
                request?.let { r -> runCatching { graph.catalog.channelByNumber(r.playlistId, n, graph.parental.includeLocked.first()) }.getOrNull() }
            }
            delay(1_600)
            val number = numberBuffer.toIntOrNull()
            numberBuffer = ""
            ui.number = null
            val target = number?.let { n -> channelList.firstOrNull { it.number == n } ?: ui.numberChannel?.takeIf { it.number == n } }
            ui.numberChannel = null
            if (target != null && request != null) play(request.copy(itemId = target.id)) else ui.pill = "No channel $number in this playlist"
        }
    }

    // ---- No signal: a live channel that sends no picture ----

    private var pictureShown = false
    private var noSignalJob: Job? = null

    /**
     * Some channels connect but send nothing (off air at the provider). Instead of a spinner until the network
     * timeout, say so after a while, like a set-top box, and keep trying in the background.
     */
    private fun watchForNoSignal(item: PlayableItem) {
        pictureShown = false
        noSignalJob?.cancel()
        noSignalJob = lifecycleScope.launch {
            // Live: no picture within 15 s. Catch-up and videos: nothing within 20 s (they would otherwise keep
            // loading without a word when the provider doesn't send them).
            val fallback = item.fallbackUrl
            delay(if (item.isLive) NO_SIGNAL_MS else if (fallback != null) FALLBACK_MS else NO_START_MS)
            if (pictureShown || current?.request != item.request) return@launch
            // Catch-up: the provider may use the other address format; try it once before giving up.
            if (fallback != null) {
                val next = item.copy(url = fallback, fallbackUrl = null)
                current = next
                player?.let { p ->
                    p.setMediaItem(StreamsPlayers.mediaItem(next))
                    p.prepare()
                    p.play()
                }
                watchForNoSignal(next)
                return@launch
            }
            val text = when {
                item.isLive -> "$NO_SIGNAL: this channel isn't sending a picture right now. It may be off air at the provider."
                item.request.kind == ContentKind.CATCHUP -> "This catch-up recording isn't starting. The provider may not have it, or catch-up may not work for this channel."
                else -> "This video isn't starting. The provider isn't sending it right now."
            }
            ui.message = PlayerMessage(
                text,
                listOf(
                    "Retry" to { ui.message = null; player?.let { it.stop(); it.prepare(); it.play() }; current?.let(::watchForNoSignal) },
                    "Close" to { close() },
                ),
            )
        }
    }

    // ---- Messages ----

    private fun showError(text: String) {
        ui.message = PlayerMessage(text, listOf("Retry" to { ui.message = null; current?.request?.let { play(it) } ?: player?.prepare() }, "Close" to { close() }))
    }

    /**
     * The video plays but no audio track can be decoded on this device: say so, and offer to continue in another
     * installed player.
     */
    private fun showUnsupportedAudio(format: String) {
        val request = current?.request ?: return
        ui.message = PlayerMessage(
            "No sound: $format is not supported on this device.",
            listOf(
                "Open in another player" to { ui.message = null; player?.pause(); Playback.openExternal(this, request) },
                "Dismiss" to { ui.message = null },
            ),
        )
    }

    private fun resumeText(item: PlayableItem): String? =
        if (item.resumePositionMs > 0) "Resumed at ${formatTime(item.resumePositionMs)}" else null

    private fun saveProgress() {
        val item = current ?: return
        val p = player ?: return
        if (item.isLive) return
        val position = p.currentPosition
        val duration = p.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        if (position <= 0) return
        lifecycleScope.launch { runCatching { graph.playback.saveProgress(item, position, duration) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // singleTask: a new title chosen while this player is open (for example in picture-in-picture).
        val request = requestFrom(intent) ?: return
        setIntent(intent)
        if (request.contextId != current?.request?.contextId || request.kind != ContentKind.LIVE) {
            channelList = emptyList()
            ui.channels = emptyList()
        }
        ui.sheet = null
        upNext.clear()
        play(request)
    }

    // ---- Picture-in-picture ----

    private val pipSupported by lazy {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun pipParams(): PictureInPictureParams {
        val size = player?.videoSize
        val builder = PictureInPictureParams.Builder()
        if (size != null && size.width > 0 && size.height > 0) {
            builder.setAspectRatio(pipAspect(size.width, (size.height * size.pixelWidthHeightRatio).toInt().coerceAtLeast(1)))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Android 12+: the system shrinks the player smoothly when the user goes home during playback.
            builder.setAutoEnterEnabled(wantsPip() && graph.options.options.value.pipOnHome)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    /** Playback is wanted (playing, or still buffering towards playing) and nothing has ended or failed. */
    private fun wantsPip(): Boolean {
        val p = player ?: return false
        if (casting || isTv) return false
        return p.playWhenReady && p.playerError == null && (p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_BUFFERING)
    }

    private fun updatePipParams() {
        if (pipSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { setPictureInPictureParams(pipParams()) }
        }
    }

    /** Set when the user leaves (Home, Recents, another app); cleared when the player is visible again. */
    private var userLeft = false

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        userLeft = true
        // Going home during playback shrinks the player into picture-in-picture: show only the video there.
        ui.overlay = Overlay.NONE
        ui.sheet = null
        // Switch to picture-in-picture when the user goes home during playback. Android 12+ also auto-enters,
        // but some launchers (for example vivo's) skip it, so ask explicitly on every version.
        if (pipSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && ui.canPip && wantsPip() && graph.options.options.value.pipOnHome && !isInPictureInPictureMode) {
            runCatching { enterPictureInPictureMode(pipParams()) }
        }
    }

    override fun onResume() {
        super.onResume()
        userLeft = false
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipActivity = if (isInPictureInPictureMode) java.lang.ref.WeakReference(this) else null
        if (isInPictureInPictureMode) {
            ui.overlay = Overlay.NONE
            ui.sheet = null
            ui.message = null
        } else if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            // The floating window was closed (not expanded): end playback.
            closeTask()
        }
    }

    override fun onStart() {
        super.onStart()
        player?.play()
    }

    override fun onPause() {
        // Leaving for good (Back, ✕): give the stream back to the live preview before the screen below starts.
        if (isFinishing) handBackIfLive()
        heldOk.cancel()
        super.onPause()
    }

    override fun onStop() {
        saveProgress()
        if (!casting) player?.pause() // a Cast device keeps playing while the phone app is in the background
        super.onStop()
        // If the user left without picture-in-picture, close the player so it does not linger out of sight;
        // progress is saved. Interruptions such as a phone call do not set userLeft.
        // TV: the player is out of sight (Home, another app, the device going to sleep) without being closed: close
        // it and remember a live channel, so reopening the app continues it full screen in the same group. The
        // stream stops now (it is not handed to the guide preview, so no sound continues out of sight).
        if (isTv && !isFinishing && !isChangingConfigurations && !casting) {
            val item = current
            if (item?.isLive == true && graph.options.options.value.lastChannelOnStart) {
                PlayerHooks.resumeOnReturn = item.request.copy(contextId = ui.groupId ?: item.request.contextId)
                handedBack = true
            }
            closeTask()
            return
        }
        if (userLeft && !isChangingConfigurations && !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode)) {
            closeTask()
        }
    }

    override fun onDestroy() {
        if (pipActivity?.get() === this) pipActivity = null
        handBackIfLive()
        detach()?.release()
        PlayerHandoff.setFullPlayerOpen(false)
        super.onDestroy()
    }

    /** In picture-in-picture the player has a task of its own; otherwise it shares the app's task. */
    private fun closeTask() {
        if (isTaskRoot) finishAndRemoveTask() else finish()
    }

    /** Live channel playing locally: park the player for the live preview so the stream continues there. */
    private fun handBackIfLive() {
        if (handedBack) return
        val item = current ?: return
        val exo = engine ?: return
        if (!item.isLive || casting || exo.playerError != null || exo.playbackState == Player.STATE_IDLE) return
        handedBack = true
        val channel = ui.channel
        detach()
        exo.playWhenReady = true
        PlayerHandoff.park(exo, PlayerHandoff.mediaIdFor(item.request), channel)
        PlayerHandoff.setFullPlayerOpen(false)
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    companion object {
        private const val EXTRA_PLAYLIST = "playlistId"
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_ITEM = "itemId"
        private const val EXTRA_CONTEXT = "contextId"
        private const val EXTRA_START = "startMs"
        private const val EXTRA_END = "endMs"
        private const val EXTRA_TITLE = "titleHint"
        private const val MAX_LIVE_RETRIES = 3

        /** Catch-up: seek presses closer together than this add up into one seek. */
        private const val CATCHUP_SEEK_SETTLE_MS = 450L
        private const val ZAP_SETTLE_MS = 250L
        private const val NO_SIGNAL_MS = 15_000L
        private const val NO_START_MS = 20_000L
        private const val FALLBACK_MS = 12_000L
        private const val NO_SIGNAL = "No signal"

        /** The player while it is in picture-in-picture (Playback closes it before opening a movie). */
        @Volatile internal var pipActivity: java.lang.ref.WeakReference<PlayerActivity>? = null

        private val ASPECTS = listOf(
            AspectMode("normal", "Normal", "Whole picture, original shape", AspectRatioFrameLayout.RESIZE_MODE_FIT),
            AspectMode("full", "Full", "Fills the screen, picture stretched", AspectRatioFrameLayout.RESIZE_MODE_FILL),
            AspectMode("zoom", "Zoom", "Fills the screen, edges cut off", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
            AspectMode("zoom235", "Zoom - 2.35:1", "Removes the black bars of wide films", AspectRatioFrameLayout.RESIZE_MODE_FIT, band = 2.35f),
            AspectMode("reduced", "Reduced", "Slightly smaller, for TVs that cut the edges", AspectRatioFrameLayout.RESIZE_MODE_FIT, scale = 0.9f),
            AspectMode("r43", "4:3", "Picture shown in a 4:3 frame", AspectRatioFrameLayout.RESIZE_MODE_FILL, ratio = 4f / 3f),
            AspectMode("r169", "16:9", "Picture shown in a 16:9 frame", AspectRatioFrameLayout.RESIZE_MODE_FILL, ratio = 16f / 9f),
            AspectMode("r235", "2.35:1", "Picture shown in a 2.35:1 frame", AspectRatioFrameLayout.RESIZE_MODE_FILL, ratio = 2.35f),
        )

        fun intent(context: Context, request: PlaybackRequest): Intent =
            Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_PLAYLIST, request.playlistId)
                .putExtra(EXTRA_KIND, request.kind.name)
                .putExtra(EXTRA_ITEM, request.itemId)
                .putExtra(EXTRA_CONTEXT, request.contextId)
                .putExtra(EXTRA_START, request.startMs ?: -1L)
                .putExtra(EXTRA_END, request.endMs ?: -1L)
                .putExtra(EXTRA_TITLE, request.titleHint)

        private fun requestFrom(intent: Intent): PlaybackRequest? {
            val playlistId = intent.getLongExtra(EXTRA_PLAYLIST, -1).takeIf { it >= 0 } ?: return null
            val kind = intent.getStringExtra(EXTRA_KIND)?.let { runCatching { ContentKind.valueOf(it) }.getOrNull() } ?: return null
            val item = intent.getStringExtra(EXTRA_ITEM) ?: return null
            return PlaybackRequest(
                playlistId = playlistId,
                kind = kind,
                itemId = item,
                contextId = intent.getStringExtra(EXTRA_CONTEXT),
                startMs = intent.getLongExtra(EXTRA_START, -1L).takeIf { it >= 0 },
                endMs = intent.getLongExtra(EXTRA_END, -1L).takeIf { it >= 0 },
                titleHint = intent.getStringExtra(EXTRA_TITLE),
            )
        }

        /** Picture-in-picture aspect ratio, clamped to the range Android accepts (1:2.39 to 2.39:1). */
        fun pipAspect(width: Int, height: Int): Rational {
            val max = 2.39
            val ratio = width.toDouble() / height
            return when {
                ratio > max -> Rational(239, 100)
                ratio < 1 / max -> Rational(100, 239)
                else -> Rational(width, height)
            }
        }

        fun formatTime(ms: Long): String {
            val total = ms / 1000
            val h = total / 3600
            val m = (total % 3600) / 60
            val s = total % 60
            return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
        }
    }
}
