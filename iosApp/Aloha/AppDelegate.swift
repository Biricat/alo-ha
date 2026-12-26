import BackgroundTasks
import Shared
import UIKit

/** Launch work SwiftUI has no place for: the background check's task. */
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: IosBackground.shared.TASK, using: nil) { task in
            task.expirationHandler = { task.setTaskCompleted(success: false) }
            IosBackground.shared.run { task.setTaskCompleted(success: true) }
        }
        return true
    }
}
