import Foundation

public struct PushStatus: Codable, Equatable, Sendable {
    public let apnsConfigured: Bool
    public let fcmConfigured: Bool

    public init(apnsConfigured: Bool = false, fcmConfigured: Bool = false) {
        self.apnsConfigured = apnsConfigured
        self.fcmConfigured = fcmConfigured
    }
}

public struct HealthResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let serverName: String?
    public let acpReady: Bool
    public let browserReady: Bool
    public let authMode: String
    public let sessionId: String?
    public let push: PushStatus?

    public init(
        ok: Bool,
        serverName: String? = "Ruzu",
        acpReady: Bool,
        browserReady: Bool,
        authMode: String,
        sessionId: String?,
        push: PushStatus?
    ) {
        self.ok = ok
        self.serverName = serverName
        self.acpReady = acpReady
        self.browserReady = browserReady
        self.authMode = authMode
        self.sessionId = sessionId
        self.push = push
    }
}

public struct PairExchangeRequest: Codable, Sendable {
    public let bootstrapToken: String
    public let deviceName: String
    public let platform: String
    public let devicePubkey: String?

    public init(bootstrapToken: String, deviceName: String, platform: String = "ios", devicePubkey: String? = nil) {
        self.bootstrapToken = bootstrapToken
        self.deviceName = deviceName
        self.platform = platform
        self.devicePubkey = devicePubkey
    }
}

public struct PairExchangeResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let serverName: String?
    public let authMode: String?
    public let deviceId: String
    public let deviceName: String?
    public let deviceToken: String
    public let pushE2eKey: String
}

public struct ImageAttachment: Codable, Equatable, Hashable, Sendable {
    public let data: String
    public let mimeType: String

    public init(data: String, mimeType: String) {
        self.data = data
        self.mimeType = mimeType
    }
}

public struct ToolEventRecord: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let name: String
    public let status: String
    public let url: String?
}

public struct ChatMessage: Codable, Equatable, Identifiable, Sendable {
    public let id: Int64
    public let threadId: String
    public let role: String
    public let text: String
    public let images: [ImageAttachment]
    public let toolEvents: [ToolEventRecord]
    public let browserUrl: String?
    public let takeoverRequested: Bool
    public let createdAt: Int64
    public let artifacts: [ArtifactRecord]?

    enum CodingKeys: String, CodingKey {
        case id
        case threadId = "thread_id"
        case role
        case text
        case images
        case toolEvents = "tool_events"
        case browserUrl = "browser_url"
        case takeoverRequested = "takeover_requested"
        case createdAt = "created_at"
        case artifacts
    }

    public init(
        id: Int64,
        threadId: String,
        role: String,
        text: String,
        images: [ImageAttachment] = [],
        toolEvents: [ToolEventRecord] = [],
        browserUrl: String? = nil,
        takeoverRequested: Bool = false,
        createdAt: Int64,
        artifacts: [ArtifactRecord]? = nil
    ) {
        self.id = id
        self.threadId = threadId
        self.role = role
        self.text = text
        self.images = images
        self.toolEvents = toolEvents
        self.browserUrl = browserUrl
        self.takeoverRequested = takeoverRequested
        self.createdAt = createdAt
        self.artifacts = artifacts
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.id = try c.decode(Int64.self, forKey: .id)
        self.threadId = try c.decodeIfPresent(String.self, forKey: .threadId) ?? "main"
        self.role = try c.decode(String.self, forKey: .role)
        self.text = try c.decodeIfPresent(String.self, forKey: .text) ?? ""
        self.images = try c.decodeIfPresent([ImageAttachment].self, forKey: .images) ?? []
        self.toolEvents = try c.decodeIfPresent([ToolEventRecord].self, forKey: .toolEvents) ?? []
        self.browserUrl = try c.decodeIfPresent(String.self, forKey: .browserUrl)
        self.takeoverRequested = try c.decodeIfPresent(Bool.self, forKey: .takeoverRequested) ?? false
        self.createdAt = try c.decodeIfPresent(Int64.self, forKey: .createdAt) ?? 0
        self.artifacts = try c.decodeIfPresent([ArtifactRecord].self, forKey: .artifacts)
    }
}

public struct MessagesResponse: Codable, Sendable {
    public let messages: [ChatMessage]
}

public struct SendMessageRequest: Codable, Sendable {
    public let text: String
    public let images: [ImageAttachment]
    public let threadId: String?

    public init(text: String, images: [ImageAttachment], threadId: String? = nil) {
        self.text = text
        self.images = images
        self.threadId = threadId
    }
}

public struct SendMessageResponse: Codable, Sendable {
    public let userMessage: ChatMessage
    public let assistantMessage: ChatMessage
}

public struct ThreadRecord: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public var title: String
    public var kind: String
    public var status: String
    public var goalSummary: String
    public var pinned: Bool
    public var messageCount: Int
    public var lastMessagePreview: String
    public var createdAt: Int64
    public var updatedAt: Int64

    enum CodingKeys: String, CodingKey {
        case id, title, kind, status, goalSummary, pinned, messageCount, lastMessagePreview, createdAt, updatedAt
    }

    public init(
        id: String,
        title: String,
        kind: String = "chat",
        status: String = "active",
        goalSummary: String = "",
        pinned: Bool = false,
        messageCount: Int = 0,
        lastMessagePreview: String = "",
        createdAt: Int64 = 0,
        updatedAt: Int64 = 0
    ) {
        self.id = id
        self.title = title
        self.kind = kind
        self.status = status
        self.goalSummary = goalSummary
        self.pinned = pinned
        self.messageCount = messageCount
        self.lastMessagePreview = lastMessagePreview
        self.createdAt = createdAt
        self.updatedAt = updatedAt
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.id = try c.decode(String.self, forKey: .id)
        self.title = try c.decode(String.self, forKey: .title)
        self.kind = try c.decodeIfPresent(String.self, forKey: .kind) ?? "chat"
        self.status = try c.decodeIfPresent(String.self, forKey: .status) ?? "active"
        self.goalSummary = try c.decodeIfPresent(String.self, forKey: .goalSummary) ?? ""
        self.pinned = try c.decodeIfPresent(Bool.self, forKey: .pinned) ?? false
        self.messageCount = try c.decodeIfPresent(Int.self, forKey: .messageCount) ?? 0
        self.lastMessagePreview = try c.decodeIfPresent(String.self, forKey: .lastMessagePreview) ?? ""
        self.createdAt = try c.decodeIfPresent(Int64.self, forKey: .createdAt) ?? 0
        self.updatedAt = try c.decodeIfPresent(Int64.self, forKey: .updatedAt) ?? 0
    }
}

public struct ThreadsResponse: Codable, Equatable, Sendable {
    public let threads: [ThreadRecord]
}

public struct CreateThreadRequest: Codable, Sendable {
    public let title: String
    public let kind: String?
    public let goalSummary: String?

    public init(title: String, kind: String? = "chat", goalSummary: String? = nil) {
        self.title = title
        self.kind = kind
        self.goalSummary = goalSummary
    }
}

public struct PatchThreadRequest: Codable, Sendable {
    public var title: String?
    public var status: String?
    public var goalSummary: String?
    public var pinned: Bool?

    public init(title: String? = nil, status: String? = nil, goalSummary: String? = nil, pinned: Bool? = nil) {
        self.title = title
        self.status = status
        self.goalSummary = goalSummary
        self.pinned = pinned
    }
}

public struct ThreadMutationResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let thread: ThreadRecord?
    public let threads: [ThreadRecord]
}

public struct BrowserTab: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let title: String
    public let url: String
}

public struct BrowserTabsResponse: Codable, Sendable {
    public let tabs: [BrowserTab]
}

public struct RoutineRecord: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let name: String
    public let cron: String
    public let prompt: String
    public let enabled: Bool
    public let lastRunAt: Int64?
    public let lastStatus: String?
    public let createdAt: Int64?
    public let kind: String
    public let runAt: Int64?
    public let notifyOnlyIfRelevant: Bool
    public let threadId: String

    enum CodingKeys: String, CodingKey {
        case id, name, cron, prompt, enabled, kind
        case lastRunAt = "last_run_at"
        case lastStatus = "last_status"
        case createdAt = "created_at"
        case runAt = "run_at"
        case notifyOnlyIfRelevant = "notify_only_if_relevant"
        case threadId = "thread_id"
    }

    private enum FallbackKeys: String, CodingKey {
        case runAt
        case notifyOnlyIfRelevant
        case threadId
    }

    public init(
        id: String,
        name: String,
        cron: String,
        prompt: String,
        enabled: Bool,
        lastRunAt: Int64? = nil,
        lastStatus: String? = nil,
        createdAt: Int64? = nil,
        kind: String = "recurring",
        runAt: Int64? = nil,
        notifyOnlyIfRelevant: Bool = false,
        threadId: String = "main"
    ) {
        self.id = id
        self.name = name
        self.cron = cron
        self.prompt = prompt
        self.enabled = enabled
        self.lastRunAt = lastRunAt
        self.lastStatus = lastStatus
        self.createdAt = createdAt
        self.kind = kind
        self.runAt = runAt
        self.notifyOnlyIfRelevant = notifyOnlyIfRelevant
        self.threadId = threadId
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let fb = try decoder.container(keyedBy: FallbackKeys.self)
        self.id = try c.decode(String.self, forKey: .id)
        self.name = try c.decode(String.self, forKey: .name)
        self.cron = try c.decodeIfPresent(String.self, forKey: .cron) ?? ""
        self.prompt = try c.decode(String.self, forKey: .prompt)
        self.enabled = try c.decodeIfPresent(Bool.self, forKey: .enabled) ?? true
        self.lastRunAt = try c.decodeIfPresent(Int64.self, forKey: .lastRunAt)
        self.lastStatus = try c.decodeIfPresent(String.self, forKey: .lastStatus)
        self.createdAt = try c.decodeIfPresent(Int64.self, forKey: .createdAt)
        self.kind = try c.decodeIfPresent(String.self, forKey: .kind) ?? "recurring"
        self.runAt = try c.decodeIfPresent(Int64.self, forKey: .runAt)
            ?? fb.decodeIfPresent(Int64.self, forKey: .runAt)
        if let flag = try? c.decodeIfPresent(Bool.self, forKey: .notifyOnlyIfRelevant) {
            self.notifyOnlyIfRelevant = flag
        } else if let intFlag = try? c.decodeIfPresent(Int.self, forKey: .notifyOnlyIfRelevant) {
            self.notifyOnlyIfRelevant = intFlag != 0
        } else if let fbFlag = try? fb.decodeIfPresent(Bool.self, forKey: .notifyOnlyIfRelevant) {
            self.notifyOnlyIfRelevant = fbFlag
        } else {
            self.notifyOnlyIfRelevant = false
        }
        self.threadId = try c.decodeIfPresent(String.self, forKey: .threadId)
            ?? fb.decodeIfPresent(String.self, forKey: .threadId)
            ?? "main"
    }
}

public struct CreateRoutineRequest: Encodable, Sendable {
    public let name: String
    public let cron: String
    public let prompt: String
    public let enabled: Bool
    public let kind: String
    public let runAt: Int64?
    public let notifyOnlyIfRelevant: Bool
    public let threadId: String

    enum CodingKeys: String, CodingKey {
        case name, cron, prompt, enabled, kind
        case runAt = "run_at"
        case notifyOnlyIfRelevant = "notify_only_if_relevant"
        case threadId = "thread_id"
    }

    public init(
        name: String,
        cron: String,
        prompt: String,
        enabled: Bool = true,
        kind: String = "recurring",
        runAt: Int64? = nil,
        notifyOnlyIfRelevant: Bool = false,
        threadId: String = "main"
    ) {
        self.name = name
        self.cron = cron
        self.prompt = prompt
        self.enabled = enabled
        self.kind = kind
        self.runAt = runAt
        self.notifyOnlyIfRelevant = notifyOnlyIfRelevant
        self.threadId = threadId
    }
}

public struct RoutinePreset: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let name: String
    public let description: String
    public let kind: String
    public let cron: String
    public let notifyOnlyIfRelevant: Bool
    public let prompt: String
    public let icon: String?

    enum CodingKeys: String, CodingKey {
        case id, name, description, kind, cron, notifyOnlyIfRelevant, prompt, icon
    }

    public init(
        id: String,
        name: String,
        description: String,
        kind: String = "watcher",
        cron: String,
        notifyOnlyIfRelevant: Bool = true,
        prompt: String,
        icon: String? = nil
    ) {
        self.id = id
        self.name = name
        self.description = description
        self.kind = kind
        self.cron = cron
        self.notifyOnlyIfRelevant = notifyOnlyIfRelevant
        self.prompt = prompt
        self.icon = icon
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.id = try c.decode(String.self, forKey: .id)
        self.name = try c.decode(String.self, forKey: .name)
        self.description = try c.decodeIfPresent(String.self, forKey: .description) ?? ""
        self.kind = try c.decodeIfPresent(String.self, forKey: .kind) ?? "watcher"
        self.cron = try c.decodeIfPresent(String.self, forKey: .cron) ?? "*/15 * * * *"
        self.notifyOnlyIfRelevant = try c.decodeIfPresent(Bool.self, forKey: .notifyOnlyIfRelevant) ?? false
        self.prompt = try c.decode(String.self, forKey: .prompt)
        self.icon = try c.decodeIfPresent(String.self, forKey: .icon)
    }
}

public struct RoutinePresetsResponse: Codable, Equatable, Sendable {
    public let presets: [RoutinePreset]

    enum CodingKeys: String, CodingKey {
        case presets
    }

    public init(presets: [RoutinePreset]) {
        self.presets = presets
    }

    public init(from decoder: Decoder) throws {
        if let container = try? decoder.container(keyedBy: CodingKeys.self),
           let list = try? container.decode([RoutinePreset].self, forKey: .presets) {
            self.presets = list
        } else {
            let single = try decoder.singleValueContainer()
            self.presets = try single.decode([RoutinePreset].self)
        }
    }
}

public struct RoutinesResponse: Codable, Sendable {
    public let routines: [RoutineRecord]
}

public struct RoutineSingleResponse: Codable, Sendable {
    public let routine: RoutineRecord
}

public struct ArtifactRecord: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let threadId: String
    public let title: String
    public let filename: String
    public let mimeType: String
    public let sizeBytes: Int64
    public let downloadUrl: String
    public let createdAt: Int64

    enum CodingKeys: String, CodingKey {
        case id, threadId, title, filename, mimeType, sizeBytes, downloadUrl, createdAt
    }

    public init(
        id: String,
        threadId: String = "main",
        title: String,
        filename: String,
        mimeType: String = "application/octet-stream",
        sizeBytes: Int64 = 0,
        downloadUrl: String,
        createdAt: Int64 = 0
    ) {
        self.id = id
        self.threadId = threadId
        self.title = title
        self.filename = filename
        self.mimeType = mimeType
        self.sizeBytes = sizeBytes
        self.downloadUrl = downloadUrl
        self.createdAt = createdAt
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.id = try c.decode(String.self, forKey: .id)
        self.threadId = try c.decodeIfPresent(String.self, forKey: .threadId) ?? "main"
        self.filename = try c.decode(String.self, forKey: .filename)
        self.title = try c.decodeIfPresent(String.self, forKey: .title) ?? self.filename
        self.mimeType = try c.decodeIfPresent(String.self, forKey: .mimeType) ?? "application/octet-stream"
        self.sizeBytes = try c.decodeIfPresent(Int64.self, forKey: .sizeBytes) ?? 0
        self.downloadUrl = try c.decodeIfPresent(String.self, forKey: .downloadUrl) ?? "/api/artifacts/\(self.id)/download"
        self.createdAt = try c.decodeIfPresent(Int64.self, forKey: .createdAt) ?? 0
    }
}

public struct ArtifactsResponse: Codable, Equatable, Sendable {
    public let artifacts: [ArtifactRecord]
}

public struct ArtifactMutationResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let artifacts: [ArtifactRecord]?
}

public struct AcpEngineInfo: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let name: String
    public let command: String
    public let installed: Bool
    public let description: String

    enum CodingKeys: String, CodingKey {
        case id, name, command, installed, description
    }

    public init(
        id: String,
        name: String,
        command: String,
        installed: Bool,
        description: String
    ) {
        self.id = id
        self.name = name
        self.command = command
        self.installed = installed
        self.description = description
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.id = try c.decode(String.self, forKey: .id)
        self.name = try c.decode(String.self, forKey: .name)
        self.command = try c.decodeIfPresent(String.self, forKey: .command) ?? ""
        self.installed = try c.decodeIfPresent(Bool.self, forKey: .installed) ?? false
        self.description = try c.decodeIfPresent(String.self, forKey: .description) ?? ""
    }
}

public struct EnginesResponse: Codable, Equatable, Sendable {
    public let active: String
    public let engines: [AcpEngineInfo]
}

public struct SetActiveEngineRequest: Codable, Sendable {
    public let id: String

    public init(id: String) {
        self.id = id
    }
}

public struct SetActiveEngineResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let active: String
    public let engines: [AcpEngineInfo]
}

public struct MemoryRecord: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let category: String
    public let content: String
    public let source: String
    public let createdAt: Int64
    public let updatedAt: Int64

    public init(id: String, category: String = "fact", content: String, source: String = "agent", createdAt: Int64 = 0, updatedAt: Int64 = 0) {
        self.id = id
        self.category = category
        self.content = content
        self.source = source
        self.createdAt = createdAt
        self.updatedAt = updatedAt
    }
}

public struct MemoriesResponse: Codable, Sendable {
    public let memories: [MemoryRecord]
}

public struct CreateMemoryRequest: Codable, Sendable {
    public let content: String
    public let category: String
}

public struct MemoryMutationResponse: Codable, Sendable {
    public let ok: Bool
    public let memory: MemoryRecord?
    public let memories: [MemoryRecord]
}

public struct ActivityLogRecord: Codable, Equatable, Identifiable, Sendable {
    public let id: Int64
    public let category: String
    public let toolName: String
    public let title: String
    public let detail: String
    public let status: String
    public let createdAt: Int64

    public init(id: Int64, category: String = "connector", toolName: String = "", title: String, detail: String = "", status: String = "ok", createdAt: Int64 = 0) {
        self.id = id
        self.category = category
        self.toolName = toolName
        self.title = title
        self.detail = detail
        self.status = status
        self.createdAt = createdAt
    }
}

public struct ActivityLogResponse: Codable, Sendable {
    public let items: [ActivityLogRecord]
}

public enum WsEvent: Equatable, Sendable {
    case ready(acpReady: Bool)
    case chatStart(runId: String, threadId: String, userMessage: ChatMessage?)
    case chatDelta(runId: String, threadId: String, delta: String)
    case chatThought(runId: String, threadId: String, delta: String)
    case chatTool(runId: String, threadId: String, tool: ToolEventRecord)
    case chatDone(runId: String, threadId: String, message: ChatMessage)
    case chatError(runId: String, threadId: String, error: String)
    case routineDone(message: ChatMessage, routine: RoutineRecord?)
    case vaultApprovalRequested(approval: VaultApprovalRequest)
    case vaultApprovalResolved(approvalId: String, status: String, domain: String)
    case gpmExtensionUpdated(gpm: GpmExtensionConfig)
    case connectionsUpdated(sites: [ConnectedSiteRecord])
    case connectorsUpdated(connectors: [ConnectorView])
    case memoriesUpdated(memories: [MemoryRecord])
    case routinesUpdated(routines: [RoutineRecord])
    case activityUpdated(items: [ActivityLogRecord])
    case threadsUpdated(threads: [ThreadRecord])
    case artifactsUpdated(artifacts: [ArtifactRecord])
    case enginesUpdated(active: String, engines: [AcpEngineInfo])
    case threadReset(threadId: String)
    case unknown(String)

    public static func parse(from raw: String) -> WsEvent? {
        guard let data = raw.data(using: .utf8),
              let dict = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let type = dict["type"] as? String else {
            return nil
        }

        let decoder = JSONDecoder()

        func decodeField<T: Decodable>(_ key: String, as _: T.Type) -> T? {
            guard let sub = dict[key], !(sub is NSNull),
                  let subData = try? JSONSerialization.data(withJSONObject: sub) else {
                return nil
            }
            return try? decoder.decode(T.self, from: subData)
        }

        let eventThreadId = (dict["threadId"] as? String)
            ?? (dict["thread_id"] as? String)
            ?? "main"

        switch type {
        case "ready":
            return .ready(acpReady: (dict["acpReady"] as? Bool) ?? false)
        case "chat:start":
            let userMsg = decodeField("userMessage", as: ChatMessage.self)
            let tid = (dict["threadId"] as? String)
                ?? (dict["thread_id"] as? String)
                ?? userMsg?.threadId
                ?? "main"
            return .chatStart(
                runId: (dict["runId"] as? String) ?? "",
                threadId: tid,
                userMessage: userMsg
            )
        case "chat:delta":
            return .chatDelta(
                runId: (dict["runId"] as? String) ?? "",
                threadId: eventThreadId,
                delta: (dict["delta"] as? String) ?? ""
            )
        case "chat:thought":
            return .chatThought(
                runId: (dict["runId"] as? String) ?? "",
                threadId: eventThreadId,
                delta: (dict["delta"] as? String) ?? ""
            )
        case "chat:tool":
            guard let tool = decodeField("tool", as: ToolEventRecord.self) else { return .unknown(type) }
            return .chatTool(
                runId: (dict["runId"] as? String) ?? "",
                threadId: eventThreadId,
                tool: tool
            )
        case "chat:done":
            guard let message = decodeField("message", as: ChatMessage.self) else { return .unknown(type) }
            let tid = (dict["threadId"] as? String)
                ?? (dict["thread_id"] as? String)
                ?? message.threadId
            return .chatDone(
                runId: (dict["runId"] as? String) ?? "",
                threadId: tid,
                message: message
            )
        case "chat:error":
            return .chatError(
                runId: (dict["runId"] as? String) ?? "",
                threadId: eventThreadId,
                error: (dict["error"] as? String) ?? "Erreur inconnue"
            )
        case "routine:done":
            guard let message = decodeField("message", as: ChatMessage.self) else { return .unknown(type) }
            return .routineDone(message: message, routine: decodeField("routine", as: RoutineRecord.self))
        case "vault:approval_request":
            guard let approval = decodeField("approval", as: VaultApprovalRequest.self) else { return .unknown(type) }
            return .vaultApprovalRequested(approval: approval)
        case "vault:approval_resolved":
            return .vaultApprovalResolved(
                approvalId: (dict["approvalId"] as? String) ?? "",
                status: (dict["status"] as? String) ?? "",
                domain: (dict["domain"] as? String) ?? ""
            )
        case "extensions:gpm_updated":
            guard let gpm = decodeField("gpm", as: GpmExtensionConfig.self) else { return .unknown(type) }
            return .gpmExtensionUpdated(gpm: gpm)
        case "connections:updated":
            guard let sites = decodeField("sites", as: [ConnectedSiteRecord].self) else { return .unknown(type) }
            return .connectionsUpdated(sites: sites)
        case "connectors:updated":
            guard let connectors = decodeField("connectors", as: [ConnectorView].self) else { return .unknown(type) }
            return .connectorsUpdated(connectors: connectors)
        case "memories:updated":
            guard let memories = decodeField("memories", as: [MemoryRecord].self) else { return .unknown(type) }
            return .memoriesUpdated(memories: memories)
        case "routines:updated":
            guard let routines = decodeField("routines", as: [RoutineRecord].self) else { return .unknown(type) }
            return .routinesUpdated(routines: routines)
        case "activity:updated":
            guard let items = decodeField("items", as: [ActivityLogRecord].self) else { return .unknown(type) }
            return .activityUpdated(items: items)
        case "threads:updated":
            guard let threads = decodeField("threads", as: [ThreadRecord].self) else { return .unknown(type) }
            return .threadsUpdated(threads: threads)
        case "artifacts:updated":
            guard let artifacts = decodeField("artifacts", as: [ArtifactRecord].self) else { return .unknown(type) }
            return .artifactsUpdated(artifacts: artifacts)
        case "engines:updated":
            guard let engines = decodeField("engines", as: [AcpEngineInfo].self) else { return .unknown(type) }
            let active = (dict["active"] as? String) ?? "agy"
            return .enginesUpdated(active: active, engines: engines)
        case "thread:reset":
            return .threadReset(threadId: eventThreadId)
        default:
            return .unknown(type)
        }
    }
}
