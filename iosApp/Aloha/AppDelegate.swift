import BackgroundTasks
import Shared
import UIKit
import UserNotifications
#if canImport(FirebaseMessaging)
import FirebaseCore
import FirebaseMessaging
#endif

/** Launch work SwiftUI has no place for: the background check's task. */
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: IosBackground.shared.TASK, using: nil) { task in
            func complete(_ success: Bool) {
                task.expirationHandler = nil
                task.setTaskCompleted(success: success)
            }
            let refresh = IosBackground.shared.makeRefresh(success: { complete(true) }, failure: { complete(false) })
            task.expirationHandler = { refresh.expire() }
            refresh.start()
        }
        UNUserNotificationCenter.current().delegate = self
        #if canImport(FirebaseMessaging)
        IosBackground.shared.installPush(register: { [weak self] in
            if FirebaseApp.app() == nil { FirebaseApp.configure() }
            Messaging.messaging().delegate = self
            application.registerForRemoteNotifications()
        }, unregister: {
            application.unregisterForRemoteNotifications()
            if FirebaseApp.app() != nil { Messaging.messaging().unregister { _ in } }
        })
        #endif
        return true
    }
}

#if canImport(FirebaseMessaging)
extension AppDelegate: MessagingDelegate {
    func application(_ app: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken token: Data) {
        guard IosBackground.shared.pushEnabled(), FirebaseApp.app() != nil else { return }
        Messaging.messaging().apnsToken = token
        Messaging.messaging().register { _ in }
    }

    func messaging(_ messaging: Messaging, didReceiveRegistration fid: String?) {
        if let fid { IosBackground.shared.registered(fid: fid) }
    }

    func application(_ application: UIApplication, didReceiveRemoteNotification userInfo: [AnyHashable: Any],
                     fetchCompletionHandler completion: @escaping (UIBackgroundFetchResult) -> Void) {
        guard userInfo["inbox"] as? String == "1", IosBackground.shared.pushEnabled() else {
            completion(.noData)
            return
        }
        IosBackground.shared.wakeInbox { completion(.newData) }
    }

}
#endif

extension AppDelegate: UNUserNotificationCenterDelegate {
    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                withCompletionHandler completion: @escaping () -> Void) {
        if response.notification.request.content.categoryIdentifier == "inbox" {
            let target = response.notification.request.identifier
            DispatchQueue.main.async { IosBackground.shared.openInbox = target }
        }
        completion()
    }
}
