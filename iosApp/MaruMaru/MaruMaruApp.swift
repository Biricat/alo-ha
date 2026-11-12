import SwiftUI
import Shared

/** MaruMaru on iOS: the shared Kotlin and Compose code, full screen. */
@main
struct MaruMaruApp: App {
    // Apple's on-device models, before anything (background checks included) needs them.
    init() {
        OnDevice.shared.install(bridge: AppleIntelligenceBridge())
        Classify.shared.install(e: IosClassifier(bridge: ClassifyBridgeImpl()))
    }

    var body: some Scene {
        WindowGroup {
            ComposeView().ignoresSafeArea()
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController { MainViewControllerKt.MainViewController() }
    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
