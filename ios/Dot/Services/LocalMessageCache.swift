import Foundation

public struct CachedMessageSnapshot: Codable, Sendable {
    public let serverUrl: String
    public let threadId: String
    public let messages: [ChatMessage]
    public let hasMore: Bool
    public let nextBeforeId: Int64?
    public let savedAt: Int64

    public init(
        serverUrl: String,
        threadId: String,
        messages: [ChatMessage],
        hasMore: Bool,
        nextBeforeId: Int64?,
        savedAt: Int64
    ) {
        self.serverUrl = serverUrl
        self.threadId = threadId
        self.messages = messages
        self.hasMore = hasMore
        self.nextBeforeId = nextBeforeId
        self.savedAt = savedAt
    }
}

public final class LocalMessageCache: Sendable {
    private static let fileName = "ruzu_message_cache_v1.json"
    private static let maxCachedMessages = 50
    private static let maxInlineImageChars = 131_072
    private static let maxCacheBytes = 4 * 1024 * 1024

    public init() {}

    private func cacheFileUrl() -> URL? {
        guard let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first else {
            return nil
        }
        let dir = base.appendingPathComponent("Ruzu", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir.appendingPathComponent(Self.fileName)
    }

    private func normalizeKey(_ url: String) -> String {
        url.trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "/"))
            .lowercased()
    }

    public func load(serverUrl: String, threadId: String = "main") -> CachedMessageSnapshot? {
        let cleanUrl = normalizeKey(serverUrl)
        let cleanTid = threadId.isEmpty ? "main" : threadId
        guard !cleanUrl.isEmpty, let fileUrl = cacheFileUrl() else { return nil }
        guard let attrs = try? FileManager.default.attributesOfItem(atPath: fileUrl.path),
              let size = attrs[.size] as? Int,
              size > 0 && size <= Self.maxCacheBytes,
              let data = try? Data(contentsOf: fileUrl),
              let snap = try? JSONDecoder().decode(CachedMessageSnapshot.self, from: data) else {
            return nil
        }
        guard normalizeKey(snap.serverUrl) == cleanUrl && snap.threadId == cleanTid else {
            return nil
        }
        return snap
    }

    public func save(
        serverUrl: String,
        threadId: String,
        messages: [ChatMessage],
        hasMore: Bool,
        nextBeforeId: Int64?
    ) {
        let cleanUrl = normalizeKey(serverUrl)
        let cleanTid = threadId.isEmpty ? "main" : threadId
        guard !cleanUrl.isEmpty, let fileUrl = cacheFileUrl() else { return }

        let tailSlice = Array(messages.suffix(Self.maxCachedMessages)).map { msg -> ChatMessage in
            if msg.images.isEmpty { return msg }
            let slim = msg.images.filter { $0.data.count <= Self.maxInlineImageChars }
            if slim.count == msg.images.count { return msg }
            return ChatMessage(
                id: msg.id,
                threadId: msg.threadId,
                role: msg.role,
                text: msg.text,
                images: slim,
                toolEvents: msg.toolEvents,
                browserUrl: msg.browserUrl,
                takeoverRequested: msg.takeoverRequested,
                createdAt: msg.createdAt,
                artifacts: msg.artifacts
            )
        }
        let effectiveHasMore = hasMore || messages.count > tailSlice.count
        let effectiveNextBefore = effectiveHasMore ? (tailSlice.first?.id ?? nextBeforeId) : nil
        let snap = CachedMessageSnapshot(
            serverUrl: cleanUrl,
            threadId: cleanTid,
            messages: tailSlice,
            hasMore: effectiveHasMore,
            nextBeforeId: effectiveNextBefore,
            savedAt: Int64(Date().timeIntervalSince1970 * 1000)
        )
        if let data = try? JSONEncoder().encode(snap) {
            try? data.write(to: fileUrl, options: [.atomic])
        }
    }

    public func clear() {
        guard let fileUrl = cacheFileUrl() else { return }
        try? FileManager.default.removeItem(at: fileUrl)
    }
}
