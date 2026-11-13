import Core
import UserNotifications

/**
 * Runs when a push arrives: the relay's wake-up carries only which account it's for, so this asks that account's
 * server what's new (the app's own check: comment rules, blocks and mutes apply) and shows it. Nothing new, or
 * only hidden things: the notification is dropped (Apple's filtering entitlement).
 */
final class NotificationService: UNNotificationServiceExtension {
    private var handler: ((UNNotificationContent) -> Void)?

    override func didReceive(_ request: UNNotificationRequest, withContentHandler contentHandler: @escaping (UNNotificationContent) -> Void) {
        handler = contentHandler
        guard let account = request.content.userInfo["account"] as? String else { contentHandler(UNNotificationContent()); return }
        Task {
            let shown = try? await IosPush.shared.check(tag: account, room: request.content.userInfo["room"] as? String)
            guard let shown, shown.count == 2 else { finish(UNNotificationContent()); return }
            let c = UNMutableNotificationContent()
            c.title = shown[0]
            c.body = shown[1]
            c.sound = .default
            c.threadIdentifier = account
            finish(c)
        }
    }

    /** Out of time: nothing could be checked, so nothing is shown. */
    override func serviceExtensionTimeWillExpire() { finish(UNNotificationContent()) }

    private func finish(_ c: UNNotificationContent) {
        handler?(c)
        handler = nil
    }
}
