import UIKit
import MobileVLCKit
import Shared

/// MobileVLCKit (libVLC 3) behind the shared player's `VideoEngine` (core/player, VideoEngine.kt).
/// Plays what Apple's player cannot: raw MPEG-TS live channels, MKV/AVI, AC3/E-AC3/DTS audio.
final class VlcEngine: NSObject, VideoEngine, VLCMediaPlayerDelegate {
    let view = UIView()
    private let player = VLCMediaPlayer()
    private weak var listener: VideoEngineListener?
    /// The last picture of the previous stream, kept until the new stream's first frame (set-top-box zapping).
    private var held: UIView?
    private var sawFrame = false
    private var aspect: UnsafeMutablePointer<CChar>?
    private var crop: UnsafeMutablePointer<CChar>?

    override init() {
        super.init()
        view.backgroundColor = .black
        player.drawable = view
        player.delegate = self
    }

    func setListener(listener: VideoEngineListener?) {
        self.listener = listener
    }

    func open(url: String, headers: [String: String], startMs: Int64) {
        guard let address = URL(string: url) else {
            listener?.onError(message: "Invalid address")
            return
        }
        holdPicture()
        let media = VLCMedia(url: address)
        if let agent = headers.first(where: { $0.key.caseInsensitiveCompare("User-Agent") == .orderedSame })?.value {
            media.addOption(":http-user-agent=\(agent)")
        }
        if let referer = headers.first(where: { $0.key.caseInsensitiveCompare("Referer") == .orderedSame })?.value {
            media.addOption(":http-referrer=\(referer)")
        }
        media.addOption(":network-caching=1500")
        if startMs > 0 { media.addOption(":start-time=\(Double(startMs) / 1000)") }
        sawFrame = false
        player.media = media
        player.play()
        listener?.onOpening()
    }

    /// A snapshot of the current picture over the video view; removed at the first new frame, or after 3 s.
    private func holdPicture() {
        releasePicture()
        guard sawFrame, let snapshot = view.snapshotView(afterScreenUpdates: false) else { return }
        snapshot.frame = view.bounds
        snapshot.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(snapshot)
        held = snapshot
        DispatchQueue.main.asyncAfter(deadline: .now() + 3) { [weak self, weak snapshot] in
            guard let self, let snapshot, self.held === snapshot else { return }
            UIView.animate(withDuration: 0.3, animations: { snapshot.alpha = 0 }, completion: { _ in self.releasePicture() })
        }
    }

    private func releasePicture() {
        held?.removeFromSuperview()
        held = nil
    }

    func play() { player.play() }
    func pause() { player.pause() }

    func stop() {
        releasePicture()
        player.stop()
    }

    func seekTo(positionMs: Int64) {
        player.time = VLCTime(number: NSNumber(value: positionMs))
    }

    func positionMs() -> Int64 { Int64(player.time.intValue) }

    func durationMs() -> Int64 { Int64(player.media?.length.intValue ?? 0) }

    func isPlaying() -> Bool { player.isPlaying }

    func audioTracks() -> [String] { (player.audioTrackNames as? [String]) ?? [] }

    func currentAudio() -> Int32 {
        let ids = (player.audioTrackIndexes as? [NSNumber]) ?? []
        return Int32(ids.firstIndex(of: NSNumber(value: player.currentAudioTrackIndex)) ?? -1)
    }

    func selectAudio(index: Int32) {
        let ids = (player.audioTrackIndexes as? [NSNumber]) ?? []
        if index >= 0 && Int(index) < ids.count { player.currentAudioTrackIndex = ids[Int(index)].int32Value }
    }

    func subtitleTracks() -> [String] { (player.videoSubTitlesNames as? [String]) ?? [] }

    func currentSubtitle() -> Int32 {
        let ids = (player.videoSubTitlesIndexes as? [NSNumber]) ?? []
        return Int32(ids.firstIndex(of: NSNumber(value: player.currentVideoSubTitleIndex)) ?? -1)
    }

    func selectSubtitle(index: Int32) {
        let ids = (player.videoSubTitlesIndexes as? [NSNumber]) ?? []
        if index >= 0 && Int(index) < ids.count { player.currentVideoSubTitleIndex = ids[Int(index)].int32Value }
    }

    func setMuted(muted: Bool) { player.audio?.isMuted = muted }

    func setRate(rate: Float) { player.rate = rate }

    func setAudioDelayMs(ms: Int32) { player.currentAudioPlaybackDelay = Int(ms) * 1000 }

    func setAspect(mode: String) {
        free(aspect); aspect = nil
        free(crop); crop = nil
        switch mode {
        case "16:9", "4:3":
            aspect = strdup(mode)
        case "fill":
            crop = strdup("\(Int(view.bounds.width)):\(Int(view.bounds.height))")
        default:
            break
        }
        player.videoAspectRatio = aspect
        player.videoCropGeometry = crop
    }

    // MARK: VLCMediaPlayerDelegate

    func mediaPlayerStateChanged(_ aNotification: Notification) {
        switch player.state {
        case .opening: listener?.onOpening()
        case .buffering: listener?.onBuffering(buffering: !player.isPlaying)
        case .playing: listener?.onPlaying(playing: true)
        case .paused: listener?.onPlaying(playing: false)
        case .ended: listener?.onEnded() // not .stopped: switching channels stops the old stream
        case .error: listener?.onError(message: "Playback error")
        default: break
        }
    }

    func mediaPlayerTimeChanged(_ aNotification: Notification) {
        listener?.onBuffering(buffering: false)
        if !sawFrame && (player.hasVideoOut || player.media?.tracksInformation.isEmpty == false) {
            sawFrame = true
            releasePicture()
            listener?.onFirstFrame()
        }
    }
}
