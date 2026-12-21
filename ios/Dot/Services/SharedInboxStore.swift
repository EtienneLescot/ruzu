import Foundation

public struct SharedInboxItem: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let text: String
    public let url: String?
    public let attachmentNames: [String]
    public let createdAt: Int64

    public init(
        id: String = UUID().uuidString,
        text: String,
        url: String? = nil,
        attachmentNames: [String] = [],
        createdAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) {
        self.id = id
        self.text = text
        self.url = url
        self.attachmentNames = attachmentNames
        self.createdAt = createdAt
    }

    public var composedPrompt: String {
        var parts: [String] = []
        let cleanText = text.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanUrl = url?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !cleanText.isEmpty {
            parts.append(cleanText)
        }
        if !cleanUrl.isEmpty && !cleanText.contains(cleanUrl) {
            parts.append(cleanUrl)
        }
        let cleanFiles = attachmentNames
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        if !cleanFiles.isEmpty {
            let label = cleanFiles.count == 1
                ? tr("Pièce jointe partagée", "Shared attachment")
                : tr("Pièces jointes partagées", "Shared attachments")
            parts.append(L10n.isFr ? "\(label) : \(cleanFiles.joined(separator: ", "))" : "\(label): \(cleanFiles.joined(separator: ", "))")
        }
        return parts.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

public struct RuzuWidgetSnapshot: Codable, Equatable, Sendable {
    public let activeWatchersCount: Int
    public let lastSummary: String
    public let connected: Bool
    public let activeSentinelCount: Int
    public let updatedAt: Int64

    public static var placeholder: RuzuWidgetSnapshot {
        RuzuWidgetSnapshot(
            activeWatchersCount: 2,
            lastSummary: tr("Veilles actives · tout est calme", "Watchers active · all quiet"),
            connected: true,
            activeSentinelCount: 0,
            updatedAt: 0
        )
    }

    public init(
        activeWatchersCount: Int = 0,
        lastSummary: String = tr("Ruzu est prêt", "Ruzu is ready"),
        connected: Bool = false,
        activeSentinelCount: Int = 0,
        updatedAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) {
        self.activeWatchersCount = activeWatchersCount
        self.lastSummary = lastSummary
        self.connected = connected
        self.activeSentinelCount = activeSentinelCount
        self.updatedAt = updatedAt
    }

    enum CodingKeys: String, CodingKey {
        case activeWatchersCount
        case lastSummary
        case connected
        case activeSentinelCount
        case updatedAt
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.activeWatchersCount = try c.decodeIfPresent(Int.self, forKey: .activeWatchersCount) ?? 0
        self.lastSummary = try c.decodeIfPresent(String.self, forKey: .lastSummary) ?? tr("Ruzu est prêt", "Ruzu is ready")
        self.connected = try c.decodeIfPresent(Bool.self, forKey: .connected) ?? false
        self.activeSentinelCount = try c.decodeIfPresent(Int.self, forKey: .activeSentinelCount) ?? 0
        self.updatedAt = try c.decodeIfPresent(Int64.self, forKey: .updatedAt) ?? 0
    }
}

public struct PendingIntentAction: Codable, Equatable, Sendable {
    public let deepLink: String
    public let autoSendPrompt: String?
    public let createdAt: Int64

    public init(
        deepLink: String,
        autoSendPrompt: String? = nil,
        createdAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) {
        self.deepLink = deepLink
        self.autoSendPrompt = autoSendPrompt
        self.createdAt = createdAt
    }
}

/// Shared App Group container store bridging `Dot`, `RuzuShareExtension`, `RuzuWidget`, and `AppIntents`.
/// Falls back gracefully to `UserDefaults.standard` in Simulator or unit test environments
/// when the App Group entitlement container is unavailable.
public final class SharedInboxStore: @unchecked Sendable {
    public static let appGroupId = "group.me.ruzu.app"
    public static let shared = SharedInboxStore()

    private let inboxDefaultsName = "ruzu_shared_inbox_v1"
    private let widgetSnapshotDefaultsName = "ruzu_widget_snapshot_v1"
    private let pendingIntentDefaultsName = "ruzu_pending_intent_v1"
    private let maxQueuedItems = 20

    private let defaults: UserDefaults
    private let lock = NSLock()

    public init(suiteName: String? = SharedInboxStore.appGroupId) {
        if let suiteName, !suiteName.isEmpty, let suiteDefaults = UserDefaults(suiteName: suiteName) {
            self.defaults = suiteDefaults
        } else {
            self.defaults = .standard
        }
    }

    public init(defaults: UserDefaults) {
        self.defaults = defaults
    }

    public func enqueueInboxItem(_ item: SharedInboxItem) {
        guard !item.composedPrompt.isEmpty else { return }
        lock.lock()
        defer { lock.unlock() }
        var items = readInboxLocked()
        items.append(item)
        if items.count > maxQueuedItems {
            items = Array(items.suffix(maxQueuedItems))
        }
        writeInboxLocked(items)
    }

    public func peekInboxItems() -> [SharedInboxItem] {
        lock.lock()
        defer { lock.unlock() }
        return readInboxLocked()
    }

    public func consumeAllInboxItems() -> [SharedInboxItem] {
        lock.lock()
        defer { lock.unlock() }
        let items = readInboxLocked()
        if !items.isEmpty {
            defaults.removeObject(forKey: inboxDefaultsName)
        }
        return items
    }

    public func saveWidgetSnapshot(_ snapshot: RuzuWidgetSnapshot) {
        lock.lock()
        defer { lock.unlock() }
        if let data = try? JSONEncoder().encode(snapshot) {
            defaults.set(data, forKey: widgetSnapshotDefaultsName)
        }
    }

    public func loadWidgetSnapshot() -> RuzuWidgetSnapshot {
        lock.lock()
        defer { lock.unlock() }
        guard let data = defaults.data(forKey: widgetSnapshotDefaultsName),
              let snapshot = try? JSONDecoder().decode(RuzuWidgetSnapshot.self, from: data) else {
            return RuzuWidgetSnapshot()
        }
        return snapshot
    }

    public func setPendingIntentAction(_ action: PendingIntentAction) {
        lock.lock()
        defer { lock.unlock() }
        if let data = try? JSONEncoder().encode(action) {
            defaults.set(data, forKey: pendingIntentDefaultsName)
        }
    }

    public func consumePendingIntentAction() -> PendingIntentAction? {
        lock.lock()
        defer { lock.unlock() }
        guard let data = defaults.data(forKey: pendingIntentDefaultsName),
              let action = try? JSONDecoder().decode(PendingIntentAction.self, from: data) else {
            return nil
        }
        defaults.removeObject(forKey: pendingIntentDefaultsName)
        return action
    }

    private func readInboxLocked() -> [SharedInboxItem] {
        guard let data = defaults.data(forKey: inboxDefaultsName),
              let items = try? JSONDecoder().decode([SharedInboxItem].self, from: data) else {
            return []
        }
        return items
    }

    private func writeInboxLocked(_ items: [SharedInboxItem]) {
        if let data = try? JSONEncoder().encode(items) {
            defaults.set(data, forKey: inboxDefaultsName)
        }
    }
}
