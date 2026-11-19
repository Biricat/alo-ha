import SwiftUI
import Shared

/** Hiroba on iOS: the shared Kotlin and Compose code, full screen. */
@main
struct HirobaApp: App {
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
