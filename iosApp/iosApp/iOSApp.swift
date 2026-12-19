import AVFoundation
import SwiftUI
import Shared

@main
struct iOSApp: App {
    init() {
        // Video app sound: plays with the silent switch on and can go to AirPlay speakers.
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    }

    var body: some Scene {
        WindowGroup {
            ComposeView().ignoresSafeArea()
        }
    }
}

/// Hosts the shared Compose UI (app-ios: MainViewController.kt).
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        VideoEngines.shared.create = { VlcEngine() }
        return MainViewControllerKt.MainViewController(engine: VlcEngine())
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
