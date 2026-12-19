package top.iptv18.streams.core.player

import platform.UIKit.UIView

/**
 * The iOS video engine: MobileVLCKit (libVLC 3), written in Swift (iosApp/iosApp/VlcEngine.swift) so no Kotlin bindings
 * to VLC are needed. All calls come on the main thread; [VideoEngineListener] calls are made on it too.
 */
interface VideoEngine {
    /** The view the picture is drawn into. */
    val view: UIView

    fun setListener(listener: VideoEngineListener?)

    /**
     * Plays [url] with the playlist's [headers] (User-Agent and Referer; libVLC 3 has no other headers) from [startMs].
     * The picture on screen stays until the new stream shows its first frame (set-top-box style zapping).
     */
    fun open(url: String, headers: Map<String, String>, startMs: Long)
    fun play()
    fun pause()
    fun stop()
    fun seekTo(positionMs: Long)
    fun positionMs(): Long
    /** 0 for live streams. */
    fun durationMs(): Long
    fun isPlaying(): Boolean

    fun audioTracks(): List<String>
    /** Index in [audioTracks], -1 if unknown. */
    fun currentAudio(): Int
    fun selectAudio(index: Int)
    /** Subtitle tracks as VLC names them (the first is usually "Disable"). */
    fun subtitleTracks(): List<String>
    fun currentSubtitle(): Int
    fun selectSubtitle(index: Int)

    /** Multi-screen: only the window with the sound is heard. */
    fun setMuted(muted: Boolean)
    fun setRate(rate: Float)
    fun setAudioDelayMs(ms: Int)
    /** "fit" (normal), "fill" (crop to the screen), "16:9" or "4:3". */
    fun setAspect(mode: String)
}

/** Makes engines for the previews and multi-screen windows (set from Swift at start: `{ VlcEngine() }`). */
object VideoEngines {
    lateinit var create: () -> VideoEngine
}

interface VideoEngineListener {
    fun onOpening()
    fun onBuffering(buffering: Boolean)
    fun onPlaying(playing: Boolean)
    /** The new stream's first picture is on screen. */
    fun onFirstFrame()
    fun onEnded()
    fun onError(message: String)
}
