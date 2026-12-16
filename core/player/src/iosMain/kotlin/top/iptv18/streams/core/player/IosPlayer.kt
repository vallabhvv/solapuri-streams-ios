package top.iptv18.streams.core.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.outputVolume
import platform.UIKit.UIScreen
import top.iptv18.streams.core.data.StreamsGraph
import top.iptv18.streams.core.data.nowMs
import top.iptv18.streams.core.data.userMessage
import top.iptv18.streams.core.model.CategoryIds
import top.iptv18.streams.core.model.ContentKind
import top.iptv18.streams.core.model.PlayableItem
import top.iptv18.streams.core.model.PlaybackRequest

/** The full-screen iOS player: the engine's picture with the shared overlay on top. */
@Composable
fun IosPlayerScreen(graph: StreamsGraph, engine: VideoEngine, request: PlaybackRequest, onClose: () -> Unit) {
    val player = remember(engine) { IosPlayer(graph, engine, onClose).also { it.start(request) } }
    DisposableEffect(player) { onDispose { player.release() } }
    CompositionLocalProvider(LocalPlayerGraph provides graph) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            UIKitView(factory = { engine.view }, modifier = Modifier.fillMaxSize())
            PlayerOverlay(player.ui, player, castButton = null)
        }
    }
}

/**
 * The iOS player: fills the shared overlay ([PlayerUiState]) and carries out its [PlayerActions] on [VideoEngine].
 * It follows Android's PlayerActivity (kept separate on purpose, so the Android player stays untouched): spinner only
 * when slow (2.5 s on open, 1 s on a stall), the old picture kept until the new first frame, resume positions saved.
 * shortcut: no picture-in-picture, multiview, downloads, recording, Cast/AirPlay or screen jumps yet (phases 4-5);
 * those actions show a short message.
 */
class IosPlayer(
    private val graph: StreamsGraph,
    private val engine: VideoEngine,
    private val onClose: () -> Unit,
) : PlayerActions, VideoEngineListener {
    internal val ui = PlayerUiState().apply {
        isTv = false
        canPip = false
    }
    private val scope = MainScope()
    private var request: PlaybackRequest? = null
    private var item: PlayableItem? = null
    private var triedFallback = false
    private var slow: Job? = null
    private var sleep: Job? = null
    private var guide: Job? = null
    private var released = false
    private var lastSaveMs = 0L

    fun start(first: PlaybackRequest) {
        engine.setListener(this)
        open(first)
        scope.launch {
            while (true) {
                tick()
                delay(500)
            }
        }
    }

    fun release() {
        if (released) return
        released = true
        saveProgress()
        engine.setListener(null)
        engine.stop()
        scope.cancel()
    }

    private fun open(next: PlaybackRequest) {
        saveProgress()
        request = next
        triedFallback = false
        ui.ended = false
        ui.awaitingPicture = true
        ui.message = null
        whenSlow(2_500)
        scope.launch {
            val playable = try {
                graph.playback.resolve(next)
            } catch (e: Exception) {
                fail(e.userMessage())
                return@launch
            }
            item = playable
            ui.title = playable.title
            ui.subtitle = playable.subtitle
            ui.isLive = playable.isLive
            ui.catchup = next.kind == ContentKind.CATCHUP
            if (playable.drm != null) {
                fail("This stream is protected (DRM) and cannot play on iPhone or iPad.")
                return@launch
            }
            engine.open(playable.url, playable.headers, if (playable.isLive) 0L else playable.resumePositionMs)
            ui.favourite = graph.catalog.favoriteIds(next.playlistId, favouriteKind(next)).first().contains(next.itemId)
            if (next.kind == ContentKind.LIVE || next.kind == ContentKind.CATCHUP) loadChannel(next)
        }
    }

    private suspend fun loadChannel(r: PlaybackRequest) {
        val channel = graph.catalog.channel(r.playlistId, r.itemId) ?: return
        ui.channel = channel
        ui.catchupAvailable = channel.catchupDays > 0
        if (ui.channels.isEmpty() || ui.channels.none { it.id == channel.id }) {
            val includeLocked = graph.parental.includeLocked.first()
            ui.channels = graph.catalog.guideChannels(r.playlistId, r.contextId ?: channel.categoryId ?: CategoryIds.ALL, includeLocked)
        }
        guide?.cancel()
        guide = scope.launch { graph.epg.nowPlaying(r.playlistId).collect { ui.nowPlaying = it } }
        val key = channel.epgChannelId ?: return
        val now = nowMs()
        val programmes = graph.epg.schedule(r.playlistId, key, now - 6 * 3_600_000L, now + 24 * 3_600_000L)
        ui.programmes = programmes
        if (r.kind == ContentKind.LIVE) programmes.firstOrNull { it.isOnAt(now) }?.let { ui.subtitle = it.title }
    }

    private fun tick() {
        ui.positionMs = engine.positionMs()
        ui.durationMs = engine.durationMs()
        ui.playing = engine.isPlaying()
        if (nowMs() - lastSaveMs > 30_000) saveProgress()
    }

    private fun saveProgress() {
        val playing = item ?: return
        if (playing.isLive) return
        val position = engine.positionMs()
        val duration = engine.durationMs()
        if (position <= 0 || duration <= 0) return
        lastSaveMs = nowMs()
        graph.appScope.launch { graph.playback.saveProgress(playing, position, duration) }
    }

    /** The spinner only shows when the picture is slow to come. */
    private fun whenSlow(afterMs: Long) {
        slow?.cancel()
        slow = scope.launch {
            delay(afterMs)
            ui.buffering = true
        }
    }

    private fun settled() {
        slow?.cancel()
        ui.buffering = false
    }

    private fun fail(text: String) {
        settled()
        ui.awaitingPicture = false
        say(text)
    }

    private fun say(text: String) {
        ui.message = PlayerMessage(text, listOf("OK" to { ui.message = null }))
    }

    private fun favouriteKind(r: PlaybackRequest) = when (r.kind) {
        ContentKind.CATCHUP -> ContentKind.LIVE
        else -> r.kind
    }

    // --- VideoEngineListener ---------------------------------------------------------------------

    override fun onOpening() {
        ui.awaitingPicture = true
    }

    override fun onBuffering(buffering: Boolean) {
        if (buffering) {
            if (slow?.isActive != true && !ui.buffering) whenSlow(1_000)
        } else {
            settled()
        }
    }

    override fun onPlaying(playing: Boolean) {
        ui.playing = playing
        if (playing) settled()
    }

    override fun onFirstFrame() {
        ui.awaitingPicture = false
        settled()
    }

    override fun onEnded() {
        ui.playing = false
        ui.ended = true
        saveProgress()
    }

    override fun onError(message: String) {
        val fallback = item?.fallbackUrl
        if (!triedFallback && fallback != null) {
            triedFallback = true
            engine.open(fallback, item?.headers.orEmpty(), 0L)
            return
        }
        fail("The stream could not be played.")
    }

    // --- PlayerActions ---------------------------------------------------------------------------

    override fun close() {
        release()
        onClose()
    }

    override fun enterPip() = say("Picture-in-picture comes in a later update.")

    override fun togglePlay() {
        ui.touch++
        if (engine.isPlaying()) engine.pause() else engine.play()
    }

    override fun seekBy(deltaMs: Long) {
        val duration = engine.durationMs()
        val target = (engine.positionMs() + deltaMs).coerceAtLeast(0L).let { if (duration > 0) it.coerceAtMost(duration) else it }
        engine.seekTo(target)
        ui.positionMs = target
    }

    override fun seekTo(positionMs: Long) {
        engine.seekTo(positionMs.coerceAtLeast(0L))
        ui.positionMs = positionMs
    }

    override fun playChannel(channel: top.iptv18.streams.core.model.Channel) {
        val current = request ?: return
        open(PlaybackRequest(channel.playlistId, ContentKind.LIVE, channel.id, contextId = ui.groupId ?: current.contextId))
    }

    override fun nextEpisode() {
        val current = request ?: return
        val seriesId = current.contextId ?: return
        scope.launch {
            graph.playback.followingEpisodes(current.playlistId, seriesId, current.itemId).firstOrNull()?.let { open(it.request) }
        }
    }

    override fun toggleFavourite() {
        val current = request ?: return
        scope.launch {
            graph.catalog.toggleFavorite(current.playlistId, favouriteKind(current), current.itemId)
            ui.favourite = !ui.favourite
        }
    }

    override fun openMultiview() = say("Multiview comes in a later update.")

    override fun openSettings() = say("Settings open from the app's menu on iPhone and iPad.")

    override fun loadGroups() {
        val current = request ?: return
        scope.launch {
            val groups = graph.catalog.categories(current.playlistId, ContentKind.LIVE).first()
            ui.groups = listOf(CategoryIds.ALL to "All channels", CategoryIds.FAVORITES to "Favourites") + groups.map { it.id to it.name }
        }
    }

    override fun openGroup(groupId: String) {
        val current = request ?: return
        ui.groupId = groupId
        scope.launch {
            ui.channels = graph.catalog.guideChannels(current.playlistId, groupId, graph.parental.includeLocked.first())
            ui.listLevel = 0
        }
    }

    override fun openSection(destination: PlayerHooks.Destination) = openInApp(destination)

    override fun playRequest(request: PlaybackRequest) = open(request)

    override fun openInApp(destination: PlayerHooks.Destination) {
        PlayerHooks.request(destination)
        close()
    }

    override fun setAudioDelay(ms: Int) {
        ui.audioDelayMs = ms
        engine.setAudioDelayMs(ms)
    }

    override fun choices(sheet: Sheet): List<Choice> = when (sheet) {
        Sheet.AUDIO -> engine.audioTracks().let { names ->
            val current = engine.currentAudio()
            names.mapIndexed { i, name ->
                Choice(name, selected = i == current, radio = true) {
                    engine.selectAudio(i)
                    ui.audioLabel = name
                    ui.sheet = null
                }
            }
        }
        Sheet.SUBTITLES -> engine.subtitleTracks().let { names ->
            val current = engine.currentSubtitle()
            names.mapIndexed { i, name ->
                Choice(name, selected = i == current, radio = true) {
                    engine.selectSubtitle(i)
                    ui.subtitleLabel = if (i == 0) "Off" else name
                    ui.sheet = null
                }
            }
        }
        Sheet.ASPECT -> listOf("Normal" to "fit", "Fill screen" to "fill", "16:9" to "16:9", "4:3" to "4:3").map { (label, mode) ->
            Choice(label, selected = ui.aspectLabel == label, radio = true) {
                engine.setAspect(mode)
                ui.aspectLabel = label
                ui.sheet = null
            }
        }
        Sheet.SPEED -> listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).map { rate ->
            Choice(if (rate == 1f) "Normal" else "${rate}x", selected = ui.speed == rate, radio = true) {
                engine.setRate(rate)
                ui.speed = rate
                ui.sheet = null
            }
        }
        Sheet.SLEEP -> listOf(0, 15, 30, 60, 90, 120).map { minutes ->
            val label = if (minutes == 0) "Off" else "$minutes min"
            Choice(label, selected = ui.sleepLabel == label, radio = true) {
                sleepIn(minutes)
                ui.sheet = null
            }
        }
        else -> emptyList()
    }

    private fun sleepIn(minutes: Int) {
        sleep?.cancel()
        ui.sleepLabel = if (minutes == 0) "Off" else "$minutes min"
        if (minutes == 0) return
        sleep = scope.launch {
            for (left in minutes downTo 1) {
                ui.sleepLabel = "$left min"
                delay(60_000)
            }
            close()
        }
    }

    override fun goLive() {
        val channel = ui.channel ?: return
        open(PlaybackRequest(channel.playlistId, ContentKind.LIVE, channel.id, contextId = request?.contextId))
    }

    override fun timeshift(atMs: Long) {
        val channel = ui.channel ?: return
        if (atMs >= nowMs() - 5_000) return goLive()
        val programme = ui.programmes.firstOrNull { it.isOnAt(atMs) }
        open(
            PlaybackRequest(
                channel.playlistId, ContentKind.CATCHUP, channel.id, contextId = request?.contextId,
                startMs = atMs, endMs = programme?.stopMs ?: (atMs + 3_600_000L), titleHint = programme?.title,
            ),
        )
    }

    override fun jumpToLive() {
        if (ui.catchup) goLive()
    }

    override fun adjustBrightness(delta: Float): Float {
        val screen = UIScreen.mainScreen
        val level = (screen.brightness.toFloat() + delta).coerceIn(0f, 1f)
        screen.brightness = level.toDouble()
        return level
    }

    // shortcut: iOS lets only the system volume controls change the volume; this shows the current level.
    override fun adjustVolume(delta: Float): Float = AVAudioSession.sharedInstance().outputVolume

    override fun download() = say("Downloads come in a later update.")
}
