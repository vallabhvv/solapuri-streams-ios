package top.iptv18.streams.core.player

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.media3.exoplayer.util.EventLogger
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import top.iptv18.streams.core.data.appGraph
import top.iptv18.streams.core.data.Opt
import top.iptv18.streams.core.model.PlayableItem
import top.iptv18.streams.core.model.StreamDrm

/** Builds ExoPlayer instances configured for IPTV streams (shared by the full-screen player and multi-screen). */
@OptIn(UnstableApi::class)
object StreamsPlayers {

    /**
     * [handleAudioFocus]: true for the single full-screen player. Multi-screen passes false, because several players
     * requesting audio focus would pause each other; it mutes all but one instead.
     */
    fun create(context: Context, handleAudioFocus: Boolean = true, preferSoftwareAudio: Boolean = false, deinterlace: Boolean = false): ExoPlayer {
        val graph = context.appGraph
        // Network streams through the app's HTTP client (tapped for recordings), with each stream's own headers and
        // DRM licence from the playlist; DASH and HLS. MPEG-TS (also inside HLS): playback starts at a real keyframe,
        // H.264 frames are split the right way for each stream and interlaced fields are joined (see
        // StreamsTsReaders). What the readers learn about the stream is kept per player ([scanOf]).
        val scan = StreamScan()
        val mediaSources = StreamsMediaSourceFactory(context, graph.httpClient, scan)
        // Extension renderers (the FFmpeg audio decoders, when the app is built with them) are used only when the
        // device has no decoder of its own for a format, e.g. AC3/DTS on phones where those are disabled, unless
        // the user picked the software audio decoder for this stream (player options).
        val options = graph.options.options.value
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink? {
                // Settings › Playback › Audio passthrough off: always decode to PCM (no Dolby/DTS bitstream to the TV/AVR).
                val sink = if (options.bool(Opt.PASSTHROUGH)) {
                    super.buildAudioSink(context, enableFloatOutput, enableAudioOutputPlaybackParams)
                } else {
                    @Suppress("DEPRECATION")
                    androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                        .setAudioCapabilities(androidx.media3.exoplayer.audio.AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
                        .setEnableFloatOutput(enableFloatOutput)
                        .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                        .build()
                }
                return sink?.let(::DelayedAudioSink)
            }
        }
            .setEnableDecoderFallback(true)
            // Settings › Playback › Video decoder: Software tries the device's software video decoders first.
            .setMediaCodecSelector { mime, secure, tunneling ->
                val infos = androidx.media3.exoplayer.mediacodec.MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)
                if (options.softwareVideo && MimeTypes.isVideo(mime)) infos.sortedBy { it.hardwareAccelerated } else infos
            }
            .setExtensionRendererMode(
                // Settings › Playback › Audio decoder: Software prefers the FFmpeg decoders everywhere.
                if (preferSoftwareAudio || graph.options.options.value.softwareAudio) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON,
            )
        // Start playing after 0.5 s of buffered video (ExoPlayer's default waits for 2.5 s), and after 1.5 s when it
        // had to rebuffer (default 5 s): channel changes feel like a set-top box. Up to 50 s is buffered ahead.
        val loadControl = DefaultLoadControl.Builder()
            // Settings › Playback › Buffer size (Small = 0.5 s / 1.5 s, the set-top-box feel).
            .setBufferDurationsMs(15_000, 50_000, graph.options.options.value.bufferSize.startMs, graph.options.options.value.bufferSize.rebufferMs)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        val player = ExoPlayer.Builder(context, renderers)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSources)
            .setAudioAttributes(audioAttributes, handleAudioFocus)
            .setHandleAudioBecomingNoisy(handleAudioFocus)
            // Movies and shows: a seek lands on the nearest keyframe, so it plays at once (no decoding up to an exact frame).
            .setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
            .build()
        // Debug builds log formats, codecs, decoder choice, errors and timings (logcat tag "StreamsPlayer").
        // Written at info level: some phones (vivo, for example) drop apps' debug-level log lines.
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            ScanLog.enabled = true
            player.addAnalyticsListener(object : EventLogger("StreamsPlayer") {
                override fun logd(msg: String) {
                    android.util.Log.i("StreamsPlayer", msg)
                }
            })
        }
        // Deinterlacing runs in Media3's video effects pipeline, which has to be set up before the first prepare.
        val effect = if (deinterlace && !effectsBroken) DeinterlaceEffect() else null
        val withEffect = effect != null && runCatching { player.setVideoEffects(listOf(effect)) }.isSuccess
        if (effect != null && !withEffect) effectsBroken = true
        engines[player] = Engine(scan, if (withEffect) effect else null)
        return player
    }

    /** What [create] set up for a player: its stream scan and, for a deinterlacing player, the effect. */
    private class Engine(val scan: StreamScan, val deinterlace: DeinterlaceEffect?)

    private val engines: MutableMap<ExoPlayer, Engine> = java.util.Collections.synchronizedMap(java.util.WeakHashMap())

    /** What the stream readers learned about the stream in [player] (scan type, joined fields, time jumps). */
    fun scanOf(player: Player?): StreamScan? = (player as? ExoPlayer)?.let { engines[it] }?.scan

    /** True when [player] plays through the deinterlacing pipeline. */
    fun deinterlacing(player: Player?): Boolean = (player as? ExoPlayer)?.let { engines[it] }?.deinterlace != null

    /** True when the deinterlacing shader is working on the picture right now. */
    fun deinterlaceActive(player: Player?): Boolean = (player as? ExoPlayer)?.let { engines[it] }?.deinterlace?.enabled == true

    /**
     * Set when this device's video effects pipeline failed (it could not be set up, or a player reported a video
     * processing error): deinterlacing stays off until the app restarts, so playback simply continues without it.
     */
    @Volatile
    var effectsBroken = false
        private set

    /** A player failed with [error]: true (and deinterlacing off from now on) when the effects pipeline caused it. */
    fun isEffectsFailure(player: Player?, error: PlaybackException): Boolean {
        if (!deinterlacing(player)) return false
        val failed = error.errorCode == PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSOR_INIT_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED
        if (failed) effectsBroken = true
        return failed
    }

    private fun deinterlaceMode(context: Context): String =
        if (effectsBroken) "off" else context.appGraph.options.options.value.string(Opt.DEINTERLACE).ifBlank { "auto" }

    /**
     * Settings › Playback › Deinterlace: whether [item] should start in a deinterlacing player. On: every stream;
     * Auto: streams already seen to be interlaced (like VLC's automatic mode); never for DRM streams (the effects
     * pipeline cannot show protected video).
     */
    fun wantsDeinterlace(context: Context, item: PlayableItem): Boolean {
        if (item.drm != null) return false
        return when (deinterlaceMode(context)) {
            "on" -> true
            "off" -> false
            else -> !isTvDevice(context) && isKnownInterlaced(context, item)
        }
    }

    /**
     * Auto deinterlacing is for phones and tablets: TV boxes (Fire TV, Amlogic, Realtek…) deinterlace in their video
     * hardware, and on a Fire TV Stick 3rd gen the effects pipeline itself cost about 10 frames a second even at
     * 24 fps 1080p, so Auto leaves TV devices on their normal (hardware) path. "On" still forces it.
     */
    private fun isTvDevice(context: Context): Boolean = top.iptv18.streams.core.data.DeviceKind.isTv(context)

    /**
     * False when [item] needs another kind of player than [player]: a DRM stream (or Deinterlace Off) needs one without
     * the effects pipeline; a stream to deinterlace needs one with it. Other streams always go back to a normal
     * player: the pipeline costs frames on weak devices (a Fire TV Stick 3rd gen dropped about a third of the frames
     * of 1080p 60 fps video through it, none without it).
     */
    fun suits(context: Context, player: Player?, item: PlayableItem): Boolean =
        deinterlacing(player) == wantsDeinterlace(context, item)

    /**
     * Call regularly while [item] plays in [player]: turns the deinterlacing effect on or off for the stream (Auto:
     * when the readers found it interlaced) and remembers interlaced streams. Returns true when the stream turned out
     * interlaced in a player without the pipeline: the caller should move it to a deinterlacing player (once per
     * stream; afterwards it starts in one).
     */
    fun updateDeinterlace(context: Context, player: Player?, item: PlayableItem?): Boolean {
        val engine = (player as? ExoPlayer)?.let { engines[it] } ?: return false
        val interlaced = engine.scan.interlaced
        if (item != null && interlaced) rememberInterlaced(context, item)
        val mode = deinterlaceMode(context)
        engine.deinterlace?.enabled = mode == "on" || (mode == "auto" && interlaced)
        return item != null && item.drm == null && engine.deinterlace == null && interlaced && mode == "auto" && !isTvDevice(context)
    }

    private var interlacedStreams: MutableSet<String>? = null

    private fun interlacedKey(item: PlayableItem) = "${item.request.playlistId}|${PlayerHandoff.mediaIdFor(item.request).substringBefore('@')}"

    private fun interlacedSet(context: Context): MutableSet<String> = interlacedStreams ?: run {
        val stored = context.getSharedPreferences(SCAN_PREFS, Context.MODE_PRIVATE).getStringSet(SCAN_INTERLACED, emptySet()).orEmpty()
        java.util.Collections.synchronizedSet(LinkedHashSet(stored)).also { interlacedStreams = it }
    }

    private fun isKnownInterlaced(context: Context, item: PlayableItem): Boolean = interlacedKey(item) in interlacedSet(context)

    private fun rememberInterlaced(context: Context, item: PlayableItem) {
        val set = interlacedSet(context)
        if (!set.add(interlacedKey(item))) return
        val copy = synchronized(set) {
            if (set.size > 600) set.iterator().let { repeat(set.size - 600) { _ -> it.next(); it.remove() } }
            HashSet(set)
        }
        context.getSharedPreferences(SCAN_PREFS, Context.MODE_PRIVATE).edit().putStringSet(SCAN_INTERLACED, copy).apply()
    }

    private const val SCAN_PREFS = "stream_scan"
    private const val SCAN_INTERLACED = "interlaced"

    /**
     * Audio delay in milliseconds for all players (player options → Audio delay). Positive: the sound comes later
     * than the picture; negative: earlier. Applied immediately, also to a stream that is already playing.
     */
    @Volatile
    var audioDelayMs: Int = 0

    /** True when the app includes the FFmpeg audio decoders (software decoding of AC3, E-AC3, DTS, TrueHD). */
    val hasSoftwareAudio: Boolean by lazy {
        runCatching { Class.forName("androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer") }.isSuccess
    }

    /**
     * Shifts the audio clock that video frames are synchronised to. Reporting a later audio position makes the
     * picture run ahead, so the sound is heard later relative to it (and the other way round).
     */
    private class DelayedAudioSink(sink: AudioSink) : ForwardingAudioSink(sink) {
        override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
            val position = super.getCurrentPositionUs(sourceEnded)
            if (position == AudioSink.CURRENT_POSITION_NOT_SET) return position
            return (position + audioDelayMs * 1_000L).coerceAtLeast(0L)
        }
    }

    /** One selectable track in the player options (video quality, audio language, subtitles). */
    data class TrackChoice(val label: String, val detail: String?, val group: Tracks.Group?, val index: Int, val selected: Boolean)

    /** Readable choices for [type] (C.TRACK_TYPE_VIDEO / AUDIO / TEXT) from the tracks playing now. */
    fun trackChoices(tracks: Tracks, type: Int): List<TrackChoice> = buildList {
        tracks.groups.filter { it.type == type }.forEach { group ->
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val f = group.getTrackFormat(i)
                val (label, detail) = when (type) {
                    C.TRACK_TYPE_VIDEO -> {
                        val size = if (f.width > 0 && f.height > 0) "${f.width} × ${f.height}" else "Video"
                        val extras = listOfNotNull(
                            f.frameRate.takeIf { it > 0 }?.let { "${it.toInt()} fps" },
                            f.bitrate.takeIf { it > 0 }?.let { String.format(java.util.Locale.US, "%.1f Mbps", it / 1_000_000f) },
                            codecName(f.sampleMimeType),
                        )
                        size to extras.joinToString(" · ").ifBlank { null }
                    }
                    C.TRACK_TYPE_AUDIO -> {
                        val name = languageName(f.language) ?: f.label ?: "Audio ${size + 1}"
                        val extras = listOfNotNull(channelsName(f.channelCount), audioCodecName(f.sampleMimeType))
                        name to extras.joinToString(" · ").ifBlank { null }
                    }
                    else -> (languageName(f.language) ?: f.label ?: "Subtitles ${size + 1}") to f.label?.takeIf { languageName(f.language) != null }
                }
                add(TrackChoice(label, detail, group, i, group.isTrackSelected(i)))
            }
        }
    }

    fun languageName(code: String?): String? {
        if (code.isNullOrBlank() || code == "und") return null
        val name = java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.getDefault())
        return name.takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) }?.replaceFirstChar { it.uppercase() } ?: code
    }

    fun channelsName(count: Int): String? = when {
        count <= 0 -> null
        count == 1 -> "Mono"
        count == 2 -> "Stereo"
        count == 6 -> "5.1 surround"
        count == 8 -> "7.1 surround"
        else -> "$count channels"
    }

    private fun audioCodecName(mime: String?): String? = when (mime) {
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_AC3 -> "Dolby Digital"
        MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital Plus"
        MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_EXPRESS -> "DTS"
        MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_MPEG_L2 -> "MPEG"
        MimeTypes.AUDIO_OPUS -> "Opus"
        else -> null
    }

    private fun codecName(mime: String?): String? = when (mime) {
        MimeTypes.VIDEO_H264 -> "H.264"
        MimeTypes.VIDEO_H265 -> "HEVC"
        MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
        MimeTypes.VIDEO_VP9 -> "VP9"
        MimeTypes.VIDEO_AV1 -> "AV1"
        else -> null
    }

    /**
     * Stream badges shown on every stream (live, movies, episodes, catch-up): resolution, frame rate and audio
     * layout, e.g. "1080p", "25 fps", "5.1". Missing values (no video, unknown frame rate) are left out.
     */
    fun badges(tracks: Tracks): List<String> {
        val video = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
        val audio = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
        val vf = video?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let(g::getTrackFormat) }
        val af = audio?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let(g::getTrackFormat) }
        return listOfNotNull(
            vf?.height?.takeIf { it > 0 }?.let { h -> if (h >= 2000) "4K" else "${h}p" },
            vf?.frameRate?.takeIf { it > 0 }?.let { "${Math.round(it)} fps" },
            af?.channelCount?.takeIf { it > 0 }?.let { n ->
                when (n) {
                    1 -> "Mono"
                    2 -> "Stereo"
                    6 -> "5.1"
                    8 -> "7.1"
                    else -> "$n ch"
                }
            },
        )
    }

    val audioAttributes: AudioAttributes =
        AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()

    /** A short, user-facing explanation of a playback error. */
    fun describe(error: PlaybackException): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Cannot connect to the stream."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "The stream is unavailable (the server refused it)."
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "This stream no longer exists."
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED -> "This stream format is not supported."
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "This device cannot decode this stream."
        PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED -> "This device does not support this stream's protection."
        in PlaybackException.ERROR_CODE_DRM_UNSPECIFIED..PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED ->
            "This protected stream could not be unlocked (the licence was refused or is missing)."
        else -> "Playback failed (${error.errorCodeName})."
    }

    /** Network and HTTP problems that are often temporary (provider refusing a connection, timeouts). */
    fun isRetryable(error: PlaybackException): Boolean =
        error.errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED..PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS

    /**
     * When a stream has audio but the device can decode none of its audio tracks (for example Dolby Digital on
     * phones whose AC3 decoder is disabled), returns a readable name of that audio format; otherwise null.
     */
    fun unsupportedAudio(tracks: Tracks): String? {
        val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (audio.isEmpty() || audio.any { it.isSupported }) return null
        return audioFormatName(audio.first().getTrackFormat(0).sampleMimeType)
    }

    /** Readable audio format names for messages. */
    fun audioFormatName(mimeType: String?): String = when (mimeType) {
        MimeTypes.AUDIO_AC3 -> "Dolby Digital (AC3) audio"
        MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital Plus (E-AC3) audio"
        MimeTypes.AUDIO_AC4 -> "Dolby AC-4 audio"
        MimeTypes.AUDIO_TRUEHD -> "Dolby TrueHD audio"
        MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_EXPRESS, MimeTypes.AUDIO_DTS_X -> "DTS audio"
        MimeTypes.AUDIO_MPEGH_MHA1, MimeTypes.AUDIO_MPEGH_MHM1 -> "MPEG-H audio"
        null -> "this audio format"
        else -> "this audio format ($mimeType)"
    }

    fun mediaItem(item: PlayableItem): MediaItem =
        MediaItem.Builder()
            .setUri(item.url)
            .setMediaId(PlayerHandoff.mediaIdFor(item.request))
            .apply { item.mimeTypeHint?.let { setMimeType(it) } }
            // The playlist's headers and licence details, for StreamsMediaSourceFactory.
            .setTag(StreamTag(item.headers, item.drm))
            .apply { item.drm?.let { setDrmConfiguration(drmConfiguration(it)) } }
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).setSubtitle(item.subtitle).build())
            .build()

    /** DRM settings for a stream: the scheme and licence server the playlist gives (ClearKey keys: see StreamsMediaSourceFactory). */
    private fun drmConfiguration(drm: StreamDrm): MediaItem.DrmConfiguration {
        val uuid = when (drm.scheme) {
            StreamDrm.WIDEVINE -> C.WIDEVINE_UUID
            StreamDrm.PLAYREADY -> C.PLAYREADY_UUID
            else -> C.CLEARKEY_UUID
        }
        return MediaItem.DrmConfiguration.Builder(uuid)
            .apply { drm.licenseUrl?.let { setLicenseUri(it); setForceDefaultLicenseUri(true) } }
            .setLicenseRequestHeaders(drm.licenseHeaders)
            .setPlayClearContentWithoutKey(true)
            .build()
    }
}
