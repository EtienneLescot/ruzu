import Foundation
import UIKit
import UserNotifications

enum RuzuNotificationCategory {
    static let sentinel = "RUZU_SENTINEL"
    static let takeover = "RUZU_TAKEOVER"
    static let watcher = "RUZU_WATCHER"
}

enum RuzuNotificationAction {
    static let openApproval = "OPEN_APPROVAL"
    static let openBrowser = "OPEN_BROWSER"
    static let openThread = "OPEN_THREAD"
}

final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    var onApnsToken: ((String) -> Void)? {
        didSet {
            if let token = pendingApnsToken, let handler = onApnsToken {
                pendingApnsToken = nil
                handler(token)
            }
        }
    }

    var onDeepLink: ((URL) -> Void)? {
        didSet {
            if let url = pendingDeepLink, let handler = onDeepLink {
                pendingDeepLink = nil
                handler(url)
            }
        }
    }

    private var pendingApnsToken: String?
    private var pendingDeepLink: URL?

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        let center = UNUserNotificationCenter.current()
        center.delegate = self
        registerNotificationCategories(on: center)

        // Apple HIG: never cold-prompt notification permissions at launch.
        // Only register for remote notifications if the user has already granted permission.
        Task { @MainActor in
            let settings = await UNUserNotificationCenter.current().notificationSettings()
            if settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional {
                UIApplication.shared.registerForRemoteNotifications()
            }
        }
        return true
    }

    func application(
        _ application: UIApplication,
        didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data
    ) {
        let hex = deviceToken.map { String(format: "%02.2hhx", $0) }.joined()
        if let handler = onApnsToken {
            handler(hex)
        } else {
            pendingApnsToken = hex
        }
    }

    private func registerNotificationCategories(on center: UNUserNotificationCenter) {
        let openApprovalAction = UNNotificationAction(
            identifier: RuzuNotificationAction.openApproval,
            title: "Ouvrir la validation",
            options: [.foreground]
        )
        let sentinelCategory = UNNotificationCategory(
            identifier: RuzuNotificationCategory.sentinel,
            actions: [openApprovalAction],
            intentIdentifiers: [],
            options: []
        )

        let openBrowserAction = UNNotificationAction(
            identifier: RuzuNotificationAction.openBrowser,
            title: "Prendre la main",
            options: [.foreground]
        )
        let takeoverCategory = UNNotificationCategory(
            identifier: RuzuNotificationCategory.takeover,
            actions: [openBrowserAction],
            intentIdentifiers: [],
            options: []
        )

        let openThreadAction = UNNotificationAction(
            identifier: RuzuNotificationAction.openThread,
            title: "Ouvrir le fil",
            options: [.foreground]
        )
        let watcherCategory = UNNotificationCategory(
            identifier: RuzuNotificationCategory.watcher,
            actions: [openThreadAction],
            intentIdentifiers: [],
            options: []
        )

        center.setNotificationCategories([sentinelCategory, takeoverCategory, watcherCategory])
    }

    private func dispatchDeepLink(_ url: URL) {
        if let handler = onDeepLink {
            handler(url)
        } else {
            pendingDeepLink = url
        }
    }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions {
        [.banner, .list, .sound]
    }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse
    ) async {
        let pushKey = KeychainStore().load().pushE2eKey
        let targetUrl = Self.resolveDeepLinkUrl(
            userInfo: response.notification.request.content.userInfo,
            actionIdentifier: response.actionIdentifier,
            pushE2eKey: pushKey
        )
        guard let targetUrl else { return }
        await MainActor.run {
            self.dispatchDeepLink(targetUrl)
        }
    }

    nonisolated static func resolveDeepLinkUrl(
        userInfo: [AnyHashable: Any],
        actionIdentifier: String,
        pushE2eKey: String?
    ) -> URL? {
        var deepLink = userInfo["deepLink"] as? String
        var threadId = userInfo["threadId"] as? String
        var approvalId = userInfo["approvalId"] as? String
        var notifType = userInfo["type"] as? String

        // Decrypt zero-knowledge E2EE payload (`ruzu_enc: { iv, ct }`) if present
        if let key = pushE2eKey, !key.isEmpty {
            let encDict = userInfo["ruzu_enc"] as? [AnyHashable: Any]
            let iv = (encDict?["iv"] as? String)
                ?? (encDict?["ivB64"] as? String)
                ?? (userInfo["iv"] as? String)
                ?? (userInfo["ivB64"] as? String)
            let ct = (encDict?["ct"] as? String)
                ?? (encDict?["ciphertextB64"] as? String)
                ?? (userInfo["ct"] as? String)
                ?? (userInfo["ciphertextB64"] as? String)

            if let iv, let ct, !iv.isEmpty, !ct.isEmpty,
               let decrypted = try? PushCrypto.decrypt(pushE2eKeyB64: key, ivB64: iv, ciphertextB64: ct) {
                if let dLink = decrypted.deepLink, !dLink.isEmpty { deepLink = dLink }
                if let dThread = decrypted.threadId, !dThread.isEmpty { threadId = dThread }
                if let dApproval = decrypted.approvalId, !dApproval.isEmpty { approvalId = dApproval }
                if let dType = decrypted.type, !dType.isEmpty { notifType = dType }
            }
        }

        switch actionIdentifier {
        case RuzuNotificationAction.openBrowser:
            return URL(string: "ruzu://browser")
        case RuzuNotificationAction.openApproval:
            if let approvalId, !approvalId.isEmpty {
                return URL(string: "ruzu://approval/\(approvalId)")
            }
        case RuzuNotificationAction.openThread:
            if let threadId, !threadId.isEmpty {
                return URL(string: "ruzu://thread/\(threadId)")
            }
        default:
            break
        }

        if let deepLink, !deepLink.isEmpty, let parsedUrl = URL(string: deepLink) {
            return parsedUrl
        }
        if let approvalId, !approvalId.isEmpty {
            return URL(string: "ruzu://approval/\(approvalId)")
        }
        if notifType == "takeover" {
            return URL(string: "ruzu://browser")
        }
        if let threadId, !threadId.isEmpty {
            return URL(string: "ruzu://thread/\(threadId)")
        }
        if notifType == "routine" || notifType == "watcher" {
            return URL(string: "ruzu://routines")
        }
        if notifType == "test" {
            return URL(string: "ruzu://permissions")
        }
        return nil
    }
}
