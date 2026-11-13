import BackgroundTasks
import CryptoKit
import Shared
import UIKit

/** Launch work SwiftUI has no place for: the background check's task, and the push token for the relay. */
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: IosBackground.shared.TASK, using: nil) { task in
            task.expirationHandler = { task.setTaskCompleted(success: false) }
            IosBackground.shared.run { task.setTaskCompleted(success: true) }
        }
        IosPush.shared.install(k: WebPushKeys())
        IosPush.shared.shareAccounts()
        if IosPush.shared.enabled { application.registerForRemoteNotifications() }
        return true
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        let hex = deviceToken.map { String(format: "%02x", $0) }.joined()
        Task { try? await IosPush.shared.deviceTokenForSavedAccounts(hex: hex) }
    }
}

/** Web Push keys for a server's subscription (P-256 public key and auth secret); the relay never decrypts with them. */
final class WebPushKeys: NSObject, IosPushKeys {
    func makeKeys() -> [String] {
        let key = P256.KeyAgreement.PrivateKey()
        var auth = [UInt8](repeating: 0, count: 16)
        _ = SecRandomCopyBytes(kSecRandomDefault, 16, &auth)
        return [b64url(key.publicKey.x963Representation), b64url(Data(auth))]
    }

    private func b64url(_ d: Data) -> String {
        d.base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
    }
}
