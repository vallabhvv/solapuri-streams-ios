// Saves PNG frames spread evenly over a video (CI: the iOS start animation) and prints its length.
// simctl records a frame only when the screen changes, so positions are fractions of the real length.
// Usage: swift tools/ci/video-frames.swift <video.mp4> <output-prefix> <frame count>
import AVFoundation
import CoreGraphics
import ImageIO
import UniformTypeIdentifiers

let args = CommandLine.arguments
let asset = AVURLAsset(url: URL(fileURLWithPath: args[1]))
let duration = CMTimeGetSeconds(asset.duration)
let count = Int(args[3])!
print("Video length: \(duration) s")
let generator = AVAssetImageGenerator(asset: asset)
generator.appliesPreferredTrackTransform = true
generator.requestedTimeToleranceBefore = .zero
generator.requestedTimeToleranceAfter = .zero
for i in 0..<count {
    let seconds = duration * Double(i) / Double(count)
    var actual = CMTime.zero
    let image = try generator.copyCGImage(at: CMTime(seconds: seconds, preferredTimescale: 600), actualTime: &actual)
    let url = URL(fileURLWithPath: String(format: "%@-%02d.png", args[2], i))
    let destination = CGImageDestinationCreateWithURL(url as CFURL, UTType.png.identifier as CFString, 1, nil)!
    CGImageDestinationAddImage(destination, image, nil)
    CGImageDestinationFinalize(destination)
    print("Frame \(i): \(CMTimeGetSeconds(actual)) s -> \(url.lastPathComponent)")
}