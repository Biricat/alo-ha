import SwiftUI
import Shared

/** MaruMaru on iOS: the shared Kotlin and Compose code, full screen. */
@main
struct MaruMaruApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate
    // Apple's on-device models, before anything (background checks included) needs them.
    init() {
        OnDevice.shared.install(bridge: AppleIntelligenceBridge())
        // Open models through llama.cpp, after Apple Intelligence (used when the iPhone has none).
        IosLlama.shared.install(b: LlamaBridgeImpl())
        Classify.shared.install(e: IosClassifier(bridge: ClassifyBridgeImpl()))
    }

    var body: some Scene {
        WindowGroup {
            ComposeView().ignoresSafeArea()
                // Browser sign-ins return here (marumaru://auth, io.gitlab.2d2cat:/auth).
                .onOpenURL { url in Redirects.shared.open(url: url.absoluteString) }
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController { MainViewControllerKt.MainViewController() }
    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
