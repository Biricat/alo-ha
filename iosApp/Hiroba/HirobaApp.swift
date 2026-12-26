import SwiftUI
import Shared

/** Hiroba on iOS: the shared Kotlin and Compose code, full screen. */
@main
struct HirobaApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate
    // Apple's on-device models and the bundled ones, before anything needs them.
    init() {
        OnDevice.shared.install(bridge: AppleIntelligenceBridge())
        Models.shared.install(e: IosClassifier(bridge: ClassifyBridgeImpl()))
    }

    var body: some Scene {
        WindowGroup {
            ComposeView().ignoresSafeArea()
                // Browser sign-ins return here (marumaru://auth).
                .onOpenURL { url in MainViewControllerKt.openUrl(url: url.absoluteString) }
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController { MainViewControllerKt.MainViewController() }
    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
