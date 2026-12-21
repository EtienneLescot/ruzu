import Foundation
import UIKit
import UserNotifications

enum RuzuNotificationCategory {
    static let sentinel = "RUZU_SENTINEL"
    static let takeover = "RUZU_TAKEOVER"
    static let watcher = "RUZU_WATCHER"
    static let routine = "RUZU_ROUTINE"
}

enum RuzuNotificationAction {
    static let approveSentinel = "APPROVE_SENTINEL"
    static let denySentinel = "DENY_SENTINEL"
    static let openApproval = "OPEN_APPROVAL"
    static let openBrowser = "OPEN_BROWSER"
    static let openThread = "OPEN_THREAD"
    static let snooze15m = "SNOOZE_15M"
    static let snooze1h = "SNOOZE_1H"
    static let quickReply = "QUICK_REPLY"
}

struct ResolvedNotificationPayload: Equatable, Sendable {
    let deepLink: String?
    let threadId: String?
    let approvalId: String?
    let routineId: String?
    let notifType: String?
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
        let approveSentinelAction = UNNotificationAction(
            identifier: RuzuNotificationAction.approveSentinel,
            title: tr("Autoriser", "Approve"),
            options: [.authenticationRequired]
        )
        let denySentinelAction = UNNotificationAction(
            identifier: RuzuNotificationAction.denySentinel,
            title: tr("Refuser", "Deny"),
            options: [.destructive, .authenticationRequired]
        )
        let openApprovalAction = UNNotificationAction(
            identifier: RuzuNotificationAction.openApproval,
            title: tr("Voir", "View"),
            options: [.foreground]
        )
        let sentinelCategory = UNNotificationCategory(
            identifier: RuzuNotificationCategory.sentinel,
            actions: [approveSentinelAction, denySentinelAction, openApprovalAction],
            intentIdentifiers: [],
            options: []
        )

        let openBrowserAction = UNNotificationAction(
            identifier: RuzuNotificationAction.openBrowser,
            title: tr("Prendre la main", "Take control"),
            options: [.foreground]
        )
        let takeoverCategory = UNNotificationCategory(
            identifier: RuzuNotificationCategory.takeover,
            actions: [openBrowserAction],
            intentIdentifiers: [],
            options: []
        )

        let snooze15mAction = UNNotificationAction(
            identifier: RuzuNotificationAction.snooze15m,
            title: "+15 min",
            options: []
        )
        let snooze1hAction = UNNotificationAction(
            identifier: RuzuNotificationAction.snooze1h,
            title: tr("+1 h", "+1 hr"),
            options: []
        )
        let quickReplyAction = UNTextInputNotificationAction(
            identifier: RuzuNotificationAction.quickReply,
            title: tr("Répondre", "Reply"),
            options: [],
            textInputButtonTitle: tr("Envoyer", "Send"),
            textInputPlaceholder: tr("Réponse rapide à Ruzu…", "Quick reply to Ruzu…")
        )
        let openThreadAction = UNNotificationAction(
            identifier: RuzuNotificationAction.openThread,
            title: tr("Ouvrir le fil", "Open thread"),
            options: [.foreground]
        )
        let watcherCategory = UNNotificationCategory(
            identifier: RuzuNotificationCategory.watcher,
            actions: [quickReplyAction, snooze15mAction, snooze1hAction, openThreadAction],
            intentIdentifiers: [],
            options: []
        )
        let routineCategory = UNNotificationCategory(
            identifier: RuzuNotificationCategory.routine,
            actions: [quickReplyAction, snooze15mAction, snooze1hAction, openThreadAction],
            intentIdentifiers: [],
            options: []
        )

        center.setNotificationCategories([
            sentinelCategory,
            takeoverCategory,
            watcherCategory,
            routineCategory
        ])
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
        let cfg = KeychainStore().load()
        let actionIdentifier = response.actionIdentifier
        let userText = (response as? UNTextInputNotificationResponse)?.userText
        let payload = Self.resolvePayload(
            userInfo: response.notification.request.content.userInfo,
            pushE2eKey: cfg.pushE2eKey
        )

        let handledInBackground = await Self.executeDirectActionIfNeeded(
            actionIdentifier: actionIdentifier,
            payload: payload,
            userText: userText,
            config: cfg
        )
        if handledInBackground {
            return
        }

        let targetUrl = Self.resolveDeepLinkUrl(
            payload: payload,
            actionIdentifier: actionIdentifier
        )
        guard let targetUrl else { return }
        await MainActor.run {
            self.dispatchDeepLink(targetUrl)
        }
    }

    nonisolated private static func executeDirectActionIfNeeded(
        actionIdentifier: String,
        payload: ResolvedNotificationPayload,
        userText: String?,
        config: HubConfig
    ) async -> Bool {
        guard config.isConfigured && !config.isDemoMode && !config.serverUrl.isEmpty else {
            return false
        }
        let client = HubClient(config: config)
        switch actionIdentifier {
        case RuzuNotificationAction.approveSentinel:
            guard let approvalId = payload.approvalId, !approvalId.isEmpty else { return false }
            try? await client.submitChoiceApproval(id: approvalId, choiceId: "approve")
            return true
        case RuzuNotificationAction.denySentinel:
            guard let approvalId = payload.approvalId, !approvalId.isEmpty else { return false }
            try? await client.rejectVaultApproval(id: approvalId)
            return true
        case RuzuNotificationAction.snooze15m:
            guard let routineId = payload.routineId, !routineId.isEmpty else { return false }
            _ = try? await client.snoozeRoutine(id: routineId, minutes: 15)
            return true
        case RuzuNotificationAction.snooze1h:
            guard let routineId = payload.routineId, !routineId.isEmpty else { return false }
            _ = try? await client.snoozeRoutine(id: routineId, minutes: 60)
            return true
        case RuzuNotificationAction.quickReply:
            let cleanReply = userText?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            guard !cleanReply.isEmpty else { return false }
            let targetThread = (payload.threadId?.isEmpty == false) ? payload.threadId! : "main"
            _ = try? await client.sendMessage(text: cleanReply, images: [], threadId: targetThread)
            return true
        default:
            return false
        }
    }

    nonisolated static func resolvePayload(
        userInfo: [AnyHashable: Any],
        pushE2eKey: String?
    ) -> ResolvedNotificationPayload {
        var deepLink = userInfo["deepLink"] as? String
        var threadId = userInfo["threadId"] as? String
        var approvalId = userInfo["approvalId"] as? String
        var routineId = userInfo["routineId"] as? String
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
                if let dRoutine = decrypted.routineId, !dRoutine.isEmpty { routineId = dRoutine }
                if let dType = decrypted.type, !dType.isEmpty { notifType = dType }
            }
        }

        return ResolvedNotificationPayload(
            deepLink: deepLink,
            threadId: threadId,
            approvalId: approvalId,
            routineId: routineId,
            notifType: notifType
        )
    }

    nonisolated static func resolveDeepLinkUrl(
        userInfo: [AnyHashable: Any],
        actionIdentifier: String,
        pushE2eKey: String?
    ) -> URL? {
        let payload = resolvePayload(userInfo: userInfo, pushE2eKey: pushE2eKey)
        return resolveDeepLinkUrl(payload: payload, actionIdentifier: actionIdentifier)
    }

    nonisolated static func resolveDeepLinkUrl(
        payload: ResolvedNotificationPayload,
        actionIdentifier: String
    ) -> URL? {
        switch actionIdentifier {
        case RuzuNotificationAction.openBrowser:
            return URL(string: "ruzu://browser")
        case RuzuNotificationAction.openApproval:
            if let approvalId = payload.approvalId, !approvalId.isEmpty {
                return URL(string: "ruzu://approval/\(approvalId)")
            }
        case RuzuNotificationAction.openThread:
            if let threadId = payload.threadId, !threadId.isEmpty {
                return URL(string: "ruzu://thread/\(threadId)")
            }
        default:
            break
        }

        if let deepLink = payload.deepLink, !deepLink.isEmpty, let parsedUrl = URL(string: deepLink) {
            return parsedUrl
        }
        if let approvalId = payload.approvalId, !approvalId.isEmpty {
            return URL(string: "ruzu://approval/\(approvalId)")
        }
        if payload.notifType == "takeover" {
            return URL(string: "ruzu://browser")
        }
        if let threadId = payload.threadId, !threadId.isEmpty {
            return URL(string: "ruzu://thread/\(threadId)")
        }
        if payload.notifType == "routine" || payload.notifType == "watcher" {
            return URL(string: "ruzu://routines")
        }
        if payload.notifType == "test" {
            return URL(string: "ruzu://permissions")
        }
        return nil
    }
}
