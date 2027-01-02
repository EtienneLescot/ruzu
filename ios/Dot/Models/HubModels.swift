import Foundation

public struct PushStatus: Codable, Equatable, Sendable {
    public let apnsConfigured: Bool
    public let fcmConfigured: Bool
    public let relayConfigured: Bool?
    public let webPushConfigured: Bool?
    public let registeredDevices: Int?
    public let webSubscriptions: Int?

    enum CodingKeys: String, CodingKey {
        case apnsConfigured
        case fcmConfigured
        case relayConfigured
        case webPushConfigured
        case registeredDevices
        case webSubscriptions
    }

    public init(
        apnsConfigured: Bool = false,
        fcmConfigured: Bool = false,
        relayConfigured: Bool? = nil,
        webPushConfigured: Bool? = nil,
        registeredDevices: Int? = nil,
        webSubscriptions: Int? = nil
    ) {
        self.apnsConfigured = apnsConfigured
        self.fcmConfigured = fcmConfigured
        self.relayConfigured = relayConfigured
        self.webPushConfigured = webPushConfigured
        self.registeredDevices = registeredDevices
        self.webSubscriptions = webSubscriptions
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.apnsConfigured = try c.decodeIfPresent(Bool.self, forKey: .apnsConfigured) ?? false
        self.fcmConfigured = try c.decodeIfPresent(Bool.self, forKey: .fcmConfigured) ?? false
        self.relayConfigured = try c.decodeIfPresent(Bool.self, forKey: .relayConfigured)
        self.webPushConfigured = try c.decodeIfPresent(Bool.self, forKey: .webPushConfigured)
        self.registeredDevices = try c.decodeIfPresent(Int.self, forKey: .registeredDevices)
        self.webSubscriptions = try c.decodeIfPresent(Int.self, forKey: .webSubscriptions)
    }
}

public struct PushTestSentCounts: Codable, Equatable, Sendable {
    public let fcm: Int
    public let apns: Int
    public let web: Int
    public let telegram: Int
    public let webhook: Int

    enum CodingKeys: String, CodingKey {
        case fcm, apns, web, telegram, webhook
    }

    public init(fcm: Int = 0, apns: Int = 0, web: Int = 0, telegram: Int = 0, webhook: Int = 0) {
        self.fcm = fcm
        self.apns = apns
        self.web = web
        self.telegram = telegram
        self.webhook = webhook
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.fcm = try c.decodeIfPresent(Int.self, forKey: .fcm) ?? 0
        self.apns = try c.decodeIfPresent(Int.self, forKey: .apns) ?? 0
        self.web = try c.decodeIfPresent(Int.self, forKey: .web) ?? 0
        self.telegram = try c.decodeIfPresent(Int.self, forKey: .telegram) ?? 0
        self.webhook = try c.decodeIfPresent(Int.self, forKey: .webhook) ?? 0
    }

    public var total: Int { fcm + apns + web + telegram + webhook }
}

public struct PushTestResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let sent: PushTestSentCounts
    public let relayConfigured: Bool
    public let details: String?

    enum CodingKeys: String, CodingKey {
        case ok, sent, relayConfigured, details
    }

    public init(
        ok: Bool,
        sent: PushTestSentCounts = PushTestSentCounts(),
        relayConfigured: Bool = false,
        details: String? = nil
    ) {
        self.ok = ok
        self.sent = sent
        self.relayConfigured = relayConfigured
        self.details = details
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.ok = try c.decodeIfPresent(Bool.self, forKey: .ok) ?? false
        self.sent = try c.decodeIfPresent(PushTestSentCounts.self, forKey: .sent) ?? PushTestSentCounts()
        self.relayConfigured = try c.decodeIfPresent(Bool.self, forKey: .relayConfigured) ?? false
        if let str = try? c.decodeIfPresent(String.self, forKey: .details) {
            self.details = str
        } else if let arr = try? c.decodeIfPresent([String].self, forKey: .details) {
            self.details = arr.joined(separator: " · ")
        } else {
            self.details = nil
        }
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
    public let startedAt: Int64?
    public let finishedAt: Int64?
    public let durationMs: Int64?
    public let summary: String?

    enum CodingKeys: String, CodingKey {
        case id, name, status, url, startedAt, finishedAt, durationMs, summary
    }

    private enum FallbackKeys: String, CodingKey {
        case started_at
        case finished_at
        case duration_ms
    }

    public init(
        id: String,
        name: String,
        status: String,
        url: String? = nil,
        startedAt: Int64? = nil,
        finishedAt: Int64? = nil,
        durationMs: Int64? = nil,
        summary: String? = nil
    ) {
        self.id = id
        self.name = name
        self.status = status
        self.url = url
        self.startedAt = startedAt
        self.finishedAt = finishedAt
        self.durationMs = durationMs
        self.summary = summary
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let fb = try decoder.container(keyedBy: FallbackKeys.self)
        self.id = try c.decodeIfPresent(String.self, forKey: .id) ?? UUID().uuidString
        self.name = try c.decodeIfPresent(String.self, forKey: .name) ?? "tool"
        self.status = try c.decodeIfPresent(String.self, forKey: .status) ?? "running"
        self.url = try c.decodeIfPresent(String.self, forKey: .url)
        self.startedAt = try c.decodeIfPresent(Int64.self, forKey: .startedAt)
            ?? fb.decodeIfPresent(Int64.self, forKey: .started_at)
        self.finishedAt = try c.decodeIfPresent(Int64.self, forKey: .finishedAt)
            ?? fb.decodeIfPresent(Int64.self, forKey: .finished_at)
        self.durationMs = try c.decodeIfPresent(Int64.self, forKey: .durationMs)
            ?? fb.decodeIfPresent(Int64.self, forKey: .duration_ms)
        self.summary = try c.decodeIfPresent(String.self, forKey: .summary)
    }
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
    public let clientMessageId: String?
    public var deliveryStatus: String?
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
        case clientMessageId = "client_message_id"
        case deliveryStatus = "delivery_status"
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
        clientMessageId: String? = nil,
        deliveryStatus: String? = nil,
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
        self.clientMessageId = clientMessageId
        self.deliveryStatus = deliveryStatus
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
        self.clientMessageId = try c.decodeIfPresent(String.self, forKey: .clientMessageId)
        self.deliveryStatus = try c.decodeIfPresent(String.self, forKey: .deliveryStatus)
        self.createdAt = try c.decodeIfPresent(Int64.self, forKey: .createdAt) ?? 0
        self.artifacts = try c.decodeIfPresent([ArtifactRecord].self, forKey: .artifacts)
    }
}

public struct ActiveRunSnapshot: Codable, Equatable, Sendable {
    public let runId: String
    public let threadId: String
    public let startedAt: Int64
    public let text: String
    public let thought: String
    public let tools: [ToolEventRecord]

    public init(
        runId: String = "",
        threadId: String = "main",
        startedAt: Int64 = 0,
        text: String = "",
        thought: String = "",
        tools: [ToolEventRecord] = []
    ) {
        self.runId = runId
        self.threadId = threadId
        self.startedAt = startedAt
        self.text = text
        self.thought = thought
        self.tools = tools
    }
}

public struct QueuedMessageItem: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let threadId: String
    public let messageId: Int64
    public let clientMessageId: String?
    public let text: String
    public let status: String
    public let position: Int
    public let createdAt: Int64

    public init(
        id: String,
        threadId: String = "main",
        messageId: Int64 = 0,
        clientMessageId: String? = nil,
        text: String = "",
        status: String = "queued",
        position: Int = 1,
        createdAt: Int64 = 0
    ) {
        self.id = id
        self.threadId = threadId
        self.messageId = messageId
        self.clientMessageId = clientMessageId
        self.text = text
        self.status = status
        self.position = position
        self.createdAt = createdAt
    }
}

public struct MessagesResponse: Codable, Sendable {
    public let messages: [ChatMessage]
    public let threadId: String?
    public let hasMore: Bool?
    public let nextBeforeId: Int64?
    public let activeRun: ActiveRunSnapshot?
    public let queuedMessages: [QueuedMessageItem]?
    public let steeringCapability: String?

    public init(
        messages: [ChatMessage],
        threadId: String? = nil,
        hasMore: Bool? = nil,
        nextBeforeId: Int64? = nil,
        activeRun: ActiveRunSnapshot? = nil,
        queuedMessages: [QueuedMessageItem]? = nil,
        steeringCapability: String? = nil
    ) {
        self.messages = messages
        self.threadId = threadId
        self.hasMore = hasMore
        self.nextBeforeId = nextBeforeId
        self.activeRun = activeRun
        self.queuedMessages = queuedMessages
        self.steeringCapability = steeringCapability
    }
}

public struct SendMessageRequest: Codable, Sendable {
    public let text: String
    public let images: [ImageAttachment]
    public let threadId: String?
    public let clientMessageId: String?
    public let async: Bool?

    public init(
        text: String,
        images: [ImageAttachment],
        threadId: String? = nil,
        clientMessageId: String? = nil,
        async: Bool? = nil
    ) {
        self.text = text
        self.images = images
        self.threadId = threadId
        self.clientMessageId = clientMessageId
        self.async = async
    }
}

public struct AcceptMessageResponse: Codable, Sendable {
    public let accepted: Bool?
    public let delivery: String
    public let runId: String?
    public let userMessage: ChatMessage
    public let assistantMessage: ChatMessage?
    public let queueId: String?
    public let queuePosition: Int?
    public let steeringCapability: String?
    public let deduplicated: Bool?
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

public struct UpdateRoutineRequest: Encodable, Sendable {
    public var name: String?
    public var cron: String?
    public var prompt: String?
    public var enabled: Bool?
    public var kind: String?
    public var runAt: Int64?
    public var notifyOnlyIfRelevant: Bool?
    public var threadId: String?

    public init(
        name: String? = nil,
        cron: String? = nil,
        prompt: String? = nil,
        enabled: Bool? = nil,
        kind: String? = nil,
        runAt: Int64? = nil,
        notifyOnlyIfRelevant: Bool? = nil,
        threadId: String? = nil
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

public struct RoutineRunRecord: Codable, Equatable, Identifiable, Sendable {
    public let id: Int64
    public let routineId: String
    public let status: String
    public let suppressed: Bool
    public let summary: String
    public let durationMs: Int64?
    public let createdAt: Int64

    enum CodingKeys: String, CodingKey {
        case id, routineId, status, suppressed, summary, durationMs, createdAt
    }

    private enum FallbackKeys: String, CodingKey {
        case routine_id
        case duration_ms
        case created_at
    }

    public init(
        id: Int64,
        routineId: String,
        status: String = "ok",
        suppressed: Bool = false,
        summary: String = "",
        durationMs: Int64? = nil,
        createdAt: Int64 = 0
    ) {
        self.id = id
        self.routineId = routineId
        self.status = status
        self.suppressed = suppressed
        self.summary = summary
        self.durationMs = durationMs
        self.createdAt = createdAt
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let fb = try decoder.container(keyedBy: FallbackKeys.self)
        if let intId = try? c.decode(Int64.self, forKey: .id) {
            self.id = intId
        } else if let strId = try? c.decode(String.self, forKey: .id), let parsed = Int64(strId) {
            self.id = parsed
        } else {
            self.id = 0
        }
        self.routineId = try c.decodeIfPresent(String.self, forKey: .routineId)
            ?? fb.decodeIfPresent(String.self, forKey: .routine_id)
            ?? ""
        self.status = try c.decodeIfPresent(String.self, forKey: .status) ?? "ok"
        if let boolSup = try? c.decodeIfPresent(Bool.self, forKey: .suppressed) {
            self.suppressed = boolSup
        } else if let intSup = try? c.decodeIfPresent(Int.self, forKey: .suppressed) {
            self.suppressed = intSup != 0
        } else {
            self.suppressed = false
        }
        self.summary = try c.decodeIfPresent(String.self, forKey: .summary) ?? ""
        self.durationMs = try c.decodeIfPresent(Int64.self, forKey: .durationMs)
            ?? fb.decodeIfPresent(Int64.self, forKey: .duration_ms)
        self.createdAt = try c.decodeIfPresent(Int64.self, forKey: .createdAt)
            ?? fb.decodeIfPresent(Int64.self, forKey: .created_at)
            ?? 0
    }
}

public struct RoutineRunStats: Codable, Equatable, Sendable {
    public let total: Int
    public let alerts: Int
    public let silent: Int

    public init(total: Int = 0, alerts: Int = 0, silent: Int = 0) {
        self.total = total
        self.alerts = alerts
        self.silent = silent
    }

    enum CodingKeys: String, CodingKey {
        case total, alerts, silent
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.total = try c.decodeIfPresent(Int.self, forKey: .total) ?? 0
        self.alerts = try c.decodeIfPresent(Int.self, forKey: .alerts) ?? 0
        self.silent = try c.decodeIfPresent(Int.self, forKey: .silent) ?? 0
    }
}

public struct RoutineRunsResponse: Codable, Equatable, Sendable {
    public let runs: [RoutineRunRecord]
    public let stats: RoutineRunStats

    public init(runs: [RoutineRunRecord] = [], stats: RoutineRunStats = RoutineRunStats()) {
        self.runs = runs
        self.stats = stats
    }

    enum CodingKeys: String, CodingKey {
        case runs, stats
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let decodedRuns = try c.decodeIfPresent([RoutineRunRecord].self, forKey: .runs) ?? []
        self.runs = decodedRuns
        if let decodedStats = try c.decodeIfPresent(RoutineRunStats.self, forKey: .stats) {
            self.stats = decodedStats
        } else {
            let silentCount = decodedRuns.filter { $0.suppressed || $0.status == "silent" }.count
            self.stats = RoutineRunStats(
                total: decodedRuns.count,
                alerts: max(0, decodedRuns.count - silentCount),
                silent: silentCount
            )
        }
    }
}

public struct SnoozeRoutineRequest: Encodable, Sendable {
    public let minutes: Int?
    public let untilTomorrowMorning: Bool?

    public init(minutes: Int? = nil, untilTomorrowMorning: Bool? = nil) {
        self.minutes = minutes
        self.untilTomorrowMorning = untilTomorrowMorning
    }
}

public struct SnoozeRoutineResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let routine: RoutineRecord?
    public let routines: [RoutineRecord]?

    enum CodingKeys: String, CodingKey {
        case ok, routine, routines
    }

    public init(ok: Bool = true, routine: RoutineRecord? = nil, routines: [RoutineRecord]? = nil) {
        self.ok = ok
        self.routine = routine
        self.routines = routines
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.ok = try c.decodeIfPresent(Bool.self, forKey: .ok) ?? true
        self.routine = try c.decodeIfPresent(RoutineRecord.self, forKey: .routine)
        self.routines = try c.decodeIfPresent([RoutineRecord].self, forKey: .routines)
    }
}

public struct QuietHoursConfig: Codable, Equatable, Sendable {
    public var enabled: Bool
    public var startHour: Int
    public var startMinute: Int
    public var endHour: Int
    public var endMinute: Int
    public var timezone: String
    public var allowSentinelUrgent: Bool
    public var digestPendingCount: Int

    enum CodingKeys: String, CodingKey {
        case enabled, startHour, startMinute, endHour, endMinute, timezone, allowSentinelUrgent, digestPendingCount
    }

    public init(
        enabled: Bool = false,
        startHour: Int = 22,
        startMinute: Int = 30,
        endHour: Int = 7,
        endMinute: Int = 30,
        timezone: String = "Europe/Paris",
        allowSentinelUrgent: Bool = true,
        digestPendingCount: Int = 0
    ) {
        self.enabled = enabled
        self.startHour = startHour
        self.startMinute = startMinute
        self.endHour = endHour
        self.endMinute = endMinute
        self.timezone = timezone
        self.allowSentinelUrgent = allowSentinelUrgent
        self.digestPendingCount = digestPendingCount
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.enabled = try c.decodeIfPresent(Bool.self, forKey: .enabled) ?? false
        self.startHour = try c.decodeIfPresent(Int.self, forKey: .startHour) ?? 22
        self.startMinute = try c.decodeIfPresent(Int.self, forKey: .startMinute) ?? 30
        self.endHour = try c.decodeIfPresent(Int.self, forKey: .endHour) ?? 7
        self.endMinute = try c.decodeIfPresent(Int.self, forKey: .endMinute) ?? 30
        self.timezone = try c.decodeIfPresent(String.self, forKey: .timezone) ?? "Europe/Paris"
        self.allowSentinelUrgent = try c.decodeIfPresent(Bool.self, forKey: .allowSentinelUrgent) ?? true
        self.digestPendingCount = try c.decodeIfPresent(Int.self, forKey: .digestPendingCount) ?? 0
    }
}

public struct NotificationPreferencesResponse: Codable, Equatable, Sendable {
    public let ok: Bool?
    public let preferences: QuietHoursConfig

    public init(ok: Bool? = true, preferences: QuietHoursConfig) {
        self.ok = ok
        self.preferences = preferences
    }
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
    public let installable: Bool
    public let installing: Bool
    public let packageName: String?
    public let envKeyName: String?
    public let hasCredentials: Bool
    public let credentialHint: String?
    public let authMethod: String
    public let supportsOAuth: Bool
    public let oauthLabel: String?

    enum CodingKeys: String, CodingKey {
        case id, name, command, installed, description
        case installable, installing, packageName, envKeyName, hasCredentials, credentialHint
        case authMethod, supportsOAuth, oauthLabel
    }

    public init(
        id: String,
        name: String,
        command: String,
        installed: Bool,
        description: String,
        installable: Bool = false,
        installing: Bool = false,
        packageName: String? = nil,
        envKeyName: String? = nil,
        hasCredentials: Bool = false,
        credentialHint: String? = nil,
        authMethod: String = "none",
        supportsOAuth: Bool = false,
        oauthLabel: String? = nil
    ) {
        self.id = id
        self.name = name
        self.command = command
        self.installed = installed
        self.description = description
        self.installable = installable
        self.installing = installing
        self.packageName = packageName
        self.envKeyName = envKeyName
        self.hasCredentials = hasCredentials
        self.credentialHint = credentialHint
        self.authMethod = authMethod
        self.supportsOAuth = supportsOAuth
        self.oauthLabel = oauthLabel
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.id = try c.decode(String.self, forKey: .id)
        self.name = try c.decode(String.self, forKey: .name)
        self.command = try c.decodeIfPresent(String.self, forKey: .command) ?? ""
        self.installed = try c.decodeIfPresent(Bool.self, forKey: .installed) ?? false
        self.description = try c.decodeIfPresent(String.self, forKey: .description) ?? ""
        self.installable = try c.decodeIfPresent(Bool.self, forKey: .installable) ?? false
        self.installing = try c.decodeIfPresent(Bool.self, forKey: .installing) ?? false
        self.packageName = try c.decodeIfPresent(String.self, forKey: .packageName)
        self.envKeyName = try c.decodeIfPresent(String.self, forKey: .envKeyName)
        self.hasCredentials = try c.decodeIfPresent(Bool.self, forKey: .hasCredentials) ?? false
        self.credentialHint = try c.decodeIfPresent(String.self, forKey: .credentialHint)
        self.authMethod = try c.decodeIfPresent(String.self, forKey: .authMethod) ?? "none"
        self.supportsOAuth = try c.decodeIfPresent(Bool.self, forKey: .supportsOAuth) ?? false
        self.oauthLabel = try c.decodeIfPresent(String.self, forKey: .oauthLabel)
    }
}

public struct EnginesResponse: Codable, Equatable, Sendable {
    public let active: String
    public let engines: [AcpEngineInfo]
}

public struct SetActiveEngineRequest: Codable, Sendable {
    public let id: String
    public let force: Bool?

    public init(id: String, force: Bool? = nil) {
        self.id = id
        self.force = force
    }
}

public struct SetActiveEngineResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let code: String?
    public let engineId: String?
    public let active: String?
    public let engine: AcpEngineInfo?
    public let engines: [AcpEngineInfo]?
    public let error: String?

    enum CodingKeys: String, CodingKey {
        case ok, code, engineId, active, engine, engines, error
    }

    public init(
        ok: Bool,
        code: String? = nil,
        engineId: String? = nil,
        active: String? = nil,
        engine: AcpEngineInfo? = nil,
        engines: [AcpEngineInfo]? = nil,
        error: String? = nil
    ) {
        self.ok = ok
        self.code = code
        self.engineId = engineId
        self.active = active
        self.engine = engine
        self.engines = engines
        self.error = error
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.ok = try c.decodeIfPresent(Bool.self, forKey: .ok) ?? false
        self.code = try c.decodeIfPresent(String.self, forKey: .code)
        self.engineId = try c.decodeIfPresent(String.self, forKey: .engineId)
        self.active = try c.decodeIfPresent(String.self, forKey: .active)
        self.engine = try c.decodeIfPresent(AcpEngineInfo.self, forKey: .engine)
        self.engines = try c.decodeIfPresent([AcpEngineInfo].self, forKey: .engines)
        self.error = try c.decodeIfPresent(String.self, forKey: .error)
    }
}

public struct EngineCredentialsRequest: Encodable, Sendable {
    public let apiKey: String
    public let activate: Bool?

    public init(apiKey: String, activate: Bool = true) {
        self.apiKey = apiKey
        self.activate = activate
    }
}

public struct EngineAuthStartRequest: Encodable, Sendable {
    public let openInBrowser: Bool

    public init(openInBrowser: Bool = false) {
        self.openInBrowser = openInBrowser
    }
}

public struct EngineAuthStartResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let sessionId: String?
    public let engineId: String?
    public let authUrl: String?
    public let openedInBrowser: Bool
    public let browserAvailable: Bool
    public let status: String
    public let instructions: String?
    public let error: String?

    enum CodingKeys: String, CodingKey {
        case ok, sessionId, engineId, authUrl, openedInBrowser, browserAvailable, status, instructions, error
    }

    public init(
        ok: Bool,
        sessionId: String? = nil,
        engineId: String? = nil,
        authUrl: String? = nil,
        openedInBrowser: Bool = false,
        browserAvailable: Bool = false,
        status: String = "pending",
        instructions: String? = nil,
        error: String? = nil
    ) {
        self.ok = ok
        self.sessionId = sessionId
        self.engineId = engineId
        self.authUrl = authUrl
        self.openedInBrowser = openedInBrowser
        self.browserAvailable = browserAvailable
        self.status = status
        self.instructions = instructions
        self.error = error
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.ok = try c.decodeIfPresent(Bool.self, forKey: .ok) ?? false
        self.sessionId = try c.decodeIfPresent(String.self, forKey: .sessionId)
        self.engineId = try c.decodeIfPresent(String.self, forKey: .engineId)
        self.authUrl = try c.decodeIfPresent(String.self, forKey: .authUrl)
        self.openedInBrowser = try c.decodeIfPresent(Bool.self, forKey: .openedInBrowser) ?? false
        self.browserAvailable = try c.decodeIfPresent(Bool.self, forKey: .browserAvailable) ?? false
        self.status = try c.decodeIfPresent(String.self, forKey: .status) ?? "pending"
        self.instructions = try c.decodeIfPresent(String.self, forKey: .instructions)
        self.error = try c.decodeIfPresent(String.self, forKey: .error)
    }
}

public struct EngineAuthCompleteRequest: Encodable, Sendable {
    public let sessionId: String
    public let callbackUrlOrCode: String
    public let activate: Bool

    public init(sessionId: String, callbackUrlOrCode: String, activate: Bool = true) {
        self.sessionId = sessionId
        self.callbackUrlOrCode = callbackUrlOrCode
        self.activate = activate
    }
}

public struct EngineAuthCompleteResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let active: String?
    public let engine: AcpEngineInfo?
    public let engines: [AcpEngineInfo]?
    public let error: String?

    enum CodingKeys: String, CodingKey {
        case ok, active, engine, engines, error
    }

    public init(
        ok: Bool,
        active: String? = nil,
        engine: AcpEngineInfo? = nil,
        engines: [AcpEngineInfo]? = nil,
        error: String? = nil
    ) {
        self.ok = ok
        self.active = active
        self.engine = engine
        self.engines = engines
        self.error = error
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.ok = try c.decodeIfPresent(Bool.self, forKey: .ok) ?? false
        self.active = try c.decodeIfPresent(String.self, forKey: .active)
        self.engine = try c.decodeIfPresent(AcpEngineInfo.self, forKey: .engine)
        self.engines = try c.decodeIfPresent([AcpEngineInfo].self, forKey: .engines)
        self.error = try c.decodeIfPresent(String.self, forKey: .error)
    }
}

public struct EngineAuthStatusResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let sessionId: String?
    public let engineId: String?
    public let status: String
    public let error: String?
    public let active: String?
    public let engine: AcpEngineInfo?
    public let engines: [AcpEngineInfo]?

    enum CodingKeys: String, CodingKey {
        case ok, sessionId, engineId, status, error, active, engine, engines
    }

    public init(
        ok: Bool,
        sessionId: String? = nil,
        engineId: String? = nil,
        status: String = "pending",
        error: String? = nil,
        active: String? = nil,
        engine: AcpEngineInfo? = nil,
        engines: [AcpEngineInfo]? = nil
    ) {
        self.ok = ok
        self.sessionId = sessionId
        self.engineId = engineId
        self.status = status
        self.error = error
        self.active = active
        self.engine = engine
        self.engines = engines
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.ok = try c.decodeIfPresent(Bool.self, forKey: .ok) ?? false
        self.sessionId = try c.decodeIfPresent(String.self, forKey: .sessionId)
        self.engineId = try c.decodeIfPresent(String.self, forKey: .engineId)
        self.status = try c.decodeIfPresent(String.self, forKey: .status) ?? "pending"
        self.error = try c.decodeIfPresent(String.self, forKey: .error)
        self.active = try c.decodeIfPresent(String.self, forKey: .active)
        self.engine = try c.decodeIfPresent(AcpEngineInfo.self, forKey: .engine)
        self.engines = try c.decodeIfPresent([AcpEngineInfo].self, forKey: .engines)
    }
}

public struct EngineAuthCancelRequest: Encodable, Sendable {
    public let sessionId: String?

    public init(sessionId: String? = nil) {
        self.sessionId = sessionId
    }
}

public struct EngineAuthRequiredAlert: Equatable, Sendable {
    public let engineId: String
    public let engineName: String
    public let supportsOAuth: Bool
    public let oauthLabel: String?
    public let envKeyName: String?

    public init(
        engineId: String,
        engineName: String,
        supportsOAuth: Bool = false,
        oauthLabel: String? = nil,
        envKeyName: String? = nil
    ) {
        self.engineId = engineId
        self.engineName = engineName
        self.supportsOAuth = supportsOAuth
        self.oauthLabel = oauthLabel
        self.envKeyName = envKeyName
    }
}

public struct EngineMutationResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let active: String?
    public let engine: AcpEngineInfo?
    public let engines: [AcpEngineInfo]?
    public let credentialHint: String?
    public let error: String?

    enum CodingKeys: String, CodingKey {
        case ok, active, engine, engines, credentialHint, error
    }

    public init(
        ok: Bool,
        active: String? = nil,
        engine: AcpEngineInfo? = nil,
        engines: [AcpEngineInfo]? = nil,
        credentialHint: String? = nil,
        error: String? = nil
    ) {
        self.ok = ok
        self.active = active
        self.engine = engine
        self.engines = engines
        self.credentialHint = credentialHint
        self.error = error
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.ok = try c.decodeIfPresent(Bool.self, forKey: .ok) ?? false
        self.active = try c.decodeIfPresent(String.self, forKey: .active)
        self.engine = try c.decodeIfPresent(AcpEngineInfo.self, forKey: .engine)
        self.engines = try c.decodeIfPresent([AcpEngineInfo].self, forKey: .engines)
        self.credentialHint = try c.decodeIfPresent(String.self, forKey: .credentialHint)
        self.error = try c.decodeIfPresent(String.self, forKey: .error)
    }
}

// MARK: - Omnichannel External Channels (Telegram, Webhook / WhatsApp)

public struct ExternalChannelView: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let kind: String
    public let displayName: String
    public var enabled: Bool
    public var forwardWatchers: Bool
    public var forwardSentinel: Bool
    public let botUsername: String?
    public let pairedChatsCount: Int
    public let paired: Bool
    public let pairedChatLabel: String?
    public var pairingCode: String?
    public var pairingExpiresAt: Int64?
    public let webhookUrl: String?
    public let inboundPath: String?
    public let lastActivityAt: Int64?
    public let lastError: String?
    public let createdAt: Int64
    public let updatedAt: Int64

    enum CodingKeys: String, CodingKey {
        case id, kind, displayName, enabled
        case forwardWatchers, forwardSentinel
        case botUsername, pairedChatsCount, paired, pairedChatLabel
        case pairingCode, pairingExpiresAt
        case webhookUrl, inboundPath
        case lastActivityAt, lastError
        case createdAt, updatedAt
        case config
    }

    private enum FallbackKeys: String, CodingKey {
        case display_name
        case forward_watchers
        case forward_sentinel
        case ownerPaired
        case ownerChatId
        case pairedChatId
        case last_activity_at
        case last_error
        case created_at
        case updated_at
    }

    private struct ConfigFallback: Decodable, Sendable {
        let botUsername: String?
        let webhookUrl: String?
        let inboundPath: String?
        let pairedChatsCount: Int?
        let paired: Bool?
        let ownerPaired: Bool?
        let pairedChatLabel: String?
        let ownerChatId: String?
        let pairingCode: String?
        let pairingExpiresAt: Int64?

        enum CodingKeys: String, CodingKey {
            case botUsername, webhookUrl, inboundPath
            case pairedChatsCount, paired, ownerPaired, pairedChatLabel, ownerChatId
            case pairingCode, pairingExpiresAt
        }
    }

    public init(
        id: String,
        kind: String,
        displayName: String,
        enabled: Bool = true,
        forwardWatchers: Bool = true,
        forwardSentinel: Bool = true,
        botUsername: String? = nil,
        pairedChatsCount: Int = 0,
        paired: Bool? = nil,
        pairedChatLabel: String? = nil,
        pairingCode: String? = nil,
        pairingExpiresAt: Int64? = nil,
        webhookUrl: String? = nil,
        inboundPath: String? = nil,
        lastActivityAt: Int64? = nil,
        lastError: String? = nil,
        createdAt: Int64 = 0,
        updatedAt: Int64 = 0
    ) {
        self.id = id
        self.kind = kind
        self.displayName = displayName
        self.enabled = enabled
        self.forwardWatchers = forwardWatchers
        self.forwardSentinel = forwardSentinel
        self.botUsername = botUsername
        self.pairedChatsCount = pairedChatsCount
        self.paired = paired ?? (pairedChatsCount > 0)
        self.pairedChatLabel = pairedChatLabel
        self.pairingCode = pairingCode
        self.pairingExpiresAt = pairingExpiresAt
        self.webhookUrl = webhookUrl
        self.inboundPath = inboundPath
        self.lastActivityAt = lastActivityAt
        self.lastError = lastError
        self.createdAt = createdAt
        self.updatedAt = updatedAt
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let fb = try decoder.container(keyedBy: FallbackKeys.self)
        let cfg = try? c.decodeIfPresent(ConfigFallback.self, forKey: .config)

        self.id = try c.decode(String.self, forKey: .id)
        self.kind = try c.decode(String.self, forKey: .kind)
        self.displayName = try c.decodeIfPresent(String.self, forKey: .displayName)
            ?? fb.decodeIfPresent(String.self, forKey: .display_name)
            ?? self.kind.capitalized
        self.enabled = try c.decodeIfPresent(Bool.self, forKey: .enabled) ?? true
        self.forwardWatchers = try c.decodeIfPresent(Bool.self, forKey: .forwardWatchers)
            ?? fb.decodeIfPresent(Bool.self, forKey: .forward_watchers)
            ?? true
        self.forwardSentinel = try c.decodeIfPresent(Bool.self, forKey: .forwardSentinel)
            ?? fb.decodeIfPresent(Bool.self, forKey: .forward_sentinel)
            ?? true
        self.botUsername = try c.decodeIfPresent(String.self, forKey: .botUsername) ?? cfg?.botUsername
        let count = try c.decodeIfPresent(Int.self, forKey: .pairedChatsCount)
            ?? cfg?.pairedChatsCount
            ?? 0
        let topPaired = try c.decodeIfPresent(Bool.self, forKey: .paired)
            ?? fb.decodeIfPresent(Bool.self, forKey: .ownerPaired)
            ?? cfg?.paired
            ?? cfg?.ownerPaired
        let chatLabel = try c.decodeIfPresent(String.self, forKey: .pairedChatLabel)
            ?? cfg?.pairedChatLabel
            ?? fb.decodeIfPresent(String.self, forKey: .ownerChatId)
            ?? fb.decodeIfPresent(String.self, forKey: .pairedChatId)
            ?? cfg?.ownerChatId
        self.pairedChatLabel = chatLabel
        self.pairedChatsCount = count > 0 ? count : ((topPaired == true || (chatLabel != nil && !(chatLabel?.isEmpty ?? true))) ? 1 : 0)
        self.paired = self.pairedChatsCount > 0 || (topPaired ?? false)
        self.pairingCode = try c.decodeIfPresent(String.self, forKey: .pairingCode) ?? cfg?.pairingCode
        self.pairingExpiresAt = try c.decodeIfPresent(Int64.self, forKey: .pairingExpiresAt) ?? cfg?.pairingExpiresAt
        self.webhookUrl = try c.decodeIfPresent(String.self, forKey: .webhookUrl) ?? cfg?.webhookUrl
        self.inboundPath = try c.decodeIfPresent(String.self, forKey: .inboundPath) ?? cfg?.inboundPath
        self.lastActivityAt = try c.decodeIfPresent(Int64.self, forKey: .lastActivityAt)
            ?? fb.decodeIfPresent(Int64.self, forKey: .last_activity_at)
        self.lastError = try c.decodeIfPresent(String.self, forKey: .lastError)
            ?? fb.decodeIfPresent(String.self, forKey: .last_error)
        self.createdAt = try c.decodeIfPresent(Int64.self, forKey: .createdAt)
            ?? fb.decodeIfPresent(Int64.self, forKey: .created_at)
            ?? 0
        self.updatedAt = try c.decodeIfPresent(Int64.self, forKey: .updatedAt)
            ?? fb.decodeIfPresent(Int64.self, forKey: .updated_at)
            ?? 0
    }

    public func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(id, forKey: .id)
        try c.encode(kind, forKey: .kind)
        try c.encode(displayName, forKey: .displayName)
        try c.encode(enabled, forKey: .enabled)
        try c.encode(forwardWatchers, forKey: .forwardWatchers)
        try c.encode(forwardSentinel, forKey: .forwardSentinel)
        try c.encodeIfPresent(botUsername, forKey: .botUsername)
        try c.encode(pairedChatsCount, forKey: .pairedChatsCount)
        try c.encode(paired, forKey: .paired)
        try c.encodeIfPresent(pairedChatLabel, forKey: .pairedChatLabel)
        try c.encodeIfPresent(pairingCode, forKey: .pairingCode)
        try c.encodeIfPresent(pairingExpiresAt, forKey: .pairingExpiresAt)
        try c.encodeIfPresent(webhookUrl, forKey: .webhookUrl)
        try c.encodeIfPresent(inboundPath, forKey: .inboundPath)
        try c.encodeIfPresent(lastActivityAt, forKey: .lastActivityAt)
        try c.encodeIfPresent(lastError, forKey: .lastError)
        try c.encode(createdAt, forKey: .createdAt)
        try c.encode(updatedAt, forKey: .updatedAt)
    }
}

public struct ChannelsListResponse: Codable, Equatable, Sendable {
    public let channels: [ExternalChannelView]

    enum CodingKeys: String, CodingKey {
        case channels
    }

    public init(channels: [ExternalChannelView]) {
        self.channels = channels
    }
}

public struct TelegramSetupRequest: Encodable, Sendable {
    public let botToken: String
    public var displayName: String?
    public var forwardWatchers: Bool?
    public var forwardSentinel: Bool?

    public init(
        botToken: String,
        displayName: String? = nil,
        forwardWatchers: Bool? = true,
        forwardSentinel: Bool? = true
    ) {
        self.botToken = botToken
        self.displayName = displayName
        self.forwardWatchers = forwardWatchers
        self.forwardSentinel = forwardSentinel
    }
}

public struct TelegramSetupResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let channel: ExternalChannelView?
    public let pairingCode: String?
    public let pairingExpiresAt: Int64?
    public let channels: [ExternalChannelView]?
    public let error: String?

    enum CodingKeys: String, CodingKey {
        case ok, channel, pairingCode, pairingExpiresAt, channels, error
    }

    public init(
        ok: Bool,
        channel: ExternalChannelView? = nil,
        pairingCode: String? = nil,
        pairingExpiresAt: Int64? = nil,
        channels: [ExternalChannelView]? = nil,
        error: String? = nil
    ) {
        self.ok = ok
        self.channel = channel
        self.pairingCode = pairingCode
        self.pairingExpiresAt = pairingExpiresAt
        self.channels = channels
        self.error = error
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.ok = try c.decodeIfPresent(Bool.self, forKey: .ok) ?? false
        self.channel = try c.decodeIfPresent(ExternalChannelView.self, forKey: .channel)
        self.pairingCode = try c.decodeIfPresent(String.self, forKey: .pairingCode)
        self.pairingExpiresAt = try c.decodeIfPresent(Int64.self, forKey: .pairingExpiresAt)
        self.channels = try c.decodeIfPresent([ExternalChannelView].self, forKey: .channels)
        self.error = try c.decodeIfPresent(String.self, forKey: .error)
    }
}

public struct WebhookSetupRequest: Encodable, Sendable {
    public let displayName: String
    public let webhookUrl: String
    public var secret: String?
    public var forwardWatchers: Bool?
    public var forwardSentinel: Bool?

    public init(
        displayName: String,
        webhookUrl: String,
        secret: String? = nil,
        forwardWatchers: Bool? = true,
        forwardSentinel: Bool? = true
    ) {
        self.displayName = displayName
        self.webhookUrl = webhookUrl
        self.secret = secret
        self.forwardWatchers = forwardWatchers
        self.forwardSentinel = forwardSentinel
    }
}

public struct WebhookSetupResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let channel: ExternalChannelView?
    public let signingSecret: String?
    public let inboundPath: String?
    public let channels: [ExternalChannelView]?
    public let error: String?

    enum CodingKeys: String, CodingKey {
        case ok, channel, signingSecret, inboundPath, channels, error
    }

    public init(
        ok: Bool,
        channel: ExternalChannelView? = nil,
        signingSecret: String? = nil,
        inboundPath: String? = nil,
        channels: [ExternalChannelView]? = nil,
        error: String? = nil
    ) {
        self.ok = ok
        self.channel = channel
        self.signingSecret = signingSecret
        self.inboundPath = inboundPath
        self.channels = channels
        self.error = error
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.ok = try c.decodeIfPresent(Bool.self, forKey: .ok) ?? false
        self.channel = try c.decodeIfPresent(ExternalChannelView.self, forKey: .channel)
        self.signingSecret = try c.decodeIfPresent(String.self, forKey: .signingSecret)
        self.inboundPath = try c.decodeIfPresent(String.self, forKey: .inboundPath)
        self.channels = try c.decodeIfPresent([ExternalChannelView].self, forKey: .channels)
        self.error = try c.decodeIfPresent(String.self, forKey: .error)
    }
}

public struct ChannelPatchRequest: Encodable, Sendable {
    public var enabled: Bool?
    public var forwardWatchers: Bool?
    public var forwardSentinel: Bool?

    public init(enabled: Bool? = nil, forwardWatchers: Bool? = nil, forwardSentinel: Bool? = nil) {
        self.enabled = enabled
        self.forwardWatchers = forwardWatchers
        self.forwardSentinel = forwardSentinel
    }
}

public struct ChannelMutationResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let channel: ExternalChannelView?
    public let channels: [ExternalChannelView]?
    public let error: String?

    enum CodingKeys: String, CodingKey {
        case ok, channel, channels, error
    }

    public init(
        ok: Bool,
        channel: ExternalChannelView? = nil,
        channels: [ExternalChannelView]? = nil,
        error: String? = nil
    ) {
        self.ok = ok
        self.channel = channel
        self.channels = channels
        self.error = error
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.ok = try c.decodeIfPresent(Bool.self, forKey: .ok) ?? false
        self.channel = try c.decodeIfPresent(ExternalChannelView.self, forKey: .channel)
        self.channels = try c.decodeIfPresent([ExternalChannelView].self, forKey: .channels)
        self.error = try c.decodeIfPresent(String.self, forKey: .error)
    }
}

public struct UserProfile: Codable, Equatable, Sendable {
    public var displayName: String
    public var tone: String
    public var language: String
    public var timezone: String
    public var emailSignature: String
    public var workContext: String
    public var preferencesSummary: String
    public var updatedAt: Int64

    enum CodingKeys: String, CodingKey {
        case displayName, tone, language, timezone, emailSignature, workContext, preferencesSummary, updatedAt
    }

    public init(
        displayName: String = "",
        tone: String = "",
        language: String = L10n.isFr ? "fr" : "en",
        timezone: String = "Europe/Paris",
        emailSignature: String = "",
        workContext: String = "",
        preferencesSummary: String = "",
        updatedAt: Int64 = 0
    ) {
        self.displayName = displayName
        self.tone = tone
        self.language = language
        self.timezone = timezone
        self.emailSignature = emailSignature
        self.workContext = workContext
        self.preferencesSummary = preferencesSummary
        self.updatedAt = updatedAt
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.displayName = try c.decodeIfPresent(String.self, forKey: .displayName) ?? ""
        self.tone = try c.decodeIfPresent(String.self, forKey: .tone) ?? ""
        self.language = try c.decodeIfPresent(String.self, forKey: .language) ?? (L10n.isFr ? "fr" : "en")
        self.timezone = try c.decodeIfPresent(String.self, forKey: .timezone) ?? "Europe/Paris"
        self.emailSignature = try c.decodeIfPresent(String.self, forKey: .emailSignature) ?? ""
        self.workContext = try c.decodeIfPresent(String.self, forKey: .workContext) ?? ""
        self.preferencesSummary = try c.decodeIfPresent(String.self, forKey: .preferencesSummary) ?? ""
        self.updatedAt = try c.decodeIfPresent(Int64.self, forKey: .updatedAt) ?? 0
    }
}

public struct ProfileResponse: Codable, Equatable, Sendable {
    public let ok: Bool?
    public let profile: UserProfile

    public init(ok: Bool? = true, profile: UserProfile) {
        self.ok = ok
        self.profile = profile
    }
}

public struct UpdateProfileRequest: Encodable, Sendable {
    public var displayName: String?
    public var tone: String?
    public var language: String?
    public var timezone: String?
    public var emailSignature: String?
    public var workContext: String?
    public var preferencesSummary: String?

    public init(
        displayName: String? = nil,
        tone: String? = nil,
        language: String? = nil,
        timezone: String? = nil,
        emailSignature: String? = nil,
        workContext: String? = nil,
        preferencesSummary: String? = nil
    ) {
        self.displayName = displayName
        self.tone = tone
        self.language = language
        self.timezone = timezone
        self.emailSignature = emailSignature
        self.workContext = workContext
        self.preferencesSummary = preferencesSummary
    }
}

public struct MemoryRecord: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let category: String
    public let content: String
    public let source: String
    public let createdAt: Int64
    public let updatedAt: Int64
    public let pinned: Bool
    public let confidence: Double
    public let lastAccessedAt: Int64?

    enum CodingKeys: String, CodingKey {
        case id, category, content, source, createdAt, updatedAt, pinned, confidence, lastAccessedAt
    }

    private enum FallbackKeys: String, CodingKey {
        case created_at
        case updated_at
        case last_accessed_at
    }

    public init(
        id: String,
        category: String = "fact",
        content: String,
        source: String = "agent",
        createdAt: Int64 = 0,
        updatedAt: Int64 = 0,
        pinned: Bool = false,
        confidence: Double = 1.0,
        lastAccessedAt: Int64? = nil
    ) {
        self.id = id
        self.category = category
        self.content = content
        self.source = source
        self.createdAt = createdAt
        self.updatedAt = updatedAt
        self.pinned = pinned
        self.confidence = confidence
        self.lastAccessedAt = lastAccessedAt
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let fb = try decoder.container(keyedBy: FallbackKeys.self)
        self.id = try c.decode(String.self, forKey: .id)
        self.category = try c.decodeIfPresent(String.self, forKey: .category) ?? "fact"
        self.content = try c.decodeIfPresent(String.self, forKey: .content) ?? ""
        self.source = try c.decodeIfPresent(String.self, forKey: .source) ?? "agent"
        self.createdAt = try c.decodeIfPresent(Int64.self, forKey: .createdAt)
            ?? fb.decodeIfPresent(Int64.self, forKey: .created_at)
            ?? 0
        self.updatedAt = try c.decodeIfPresent(Int64.self, forKey: .updatedAt)
            ?? fb.decodeIfPresent(Int64.self, forKey: .updated_at)
            ?? 0
        if let boolPin = try? c.decodeIfPresent(Bool.self, forKey: .pinned) {
            self.pinned = boolPin
        } else if let intPin = try? c.decodeIfPresent(Int.self, forKey: .pinned) {
            self.pinned = intPin != 0
        } else {
            self.pinned = false
        }
        self.confidence = try c.decodeIfPresent(Double.self, forKey: .confidence) ?? 1.0
        self.lastAccessedAt = try c.decodeIfPresent(Int64.self, forKey: .lastAccessedAt)
            ?? fb.decodeIfPresent(Int64.self, forKey: .last_accessed_at)
    }
}

public struct MemoriesResponse: Codable, Sendable {
    public let memories: [MemoryRecord]
    public let total: Int?

    public init(memories: [MemoryRecord], total: Int? = nil) {
        self.memories = memories
        self.total = total
    }
}

public struct CreateMemoryRequest: Codable, Sendable {
    public let content: String
    public let category: String
}

public struct UpdateMemoryRequest: Encodable, Sendable {
    public var content: String?
    public var category: String?
    public var pinned: Bool?

    public init(content: String? = nil, category: String? = nil, pinned: Bool? = nil) {
        self.content = content
        self.category = category
        self.pinned = pinned
    }
}

public struct ConsolidateMemoriesResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let mergedCount: Int
    public let removedIds: [String]
    public let memories: [MemoryRecord]

    enum CodingKeys: String, CodingKey {
        case ok, mergedCount, removedIds, memories
    }

    public init(
        ok: Bool = true,
        mergedCount: Int = 0,
        removedIds: [String] = [],
        memories: [MemoryRecord] = []
    ) {
        self.ok = ok
        self.mergedCount = mergedCount
        self.removedIds = removedIds
        self.memories = memories
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.ok = try c.decodeIfPresent(Bool.self, forKey: .ok) ?? true
        self.mergedCount = try c.decodeIfPresent(Int.self, forKey: .mergedCount) ?? 0
        self.removedIds = try c.decodeIfPresent([String].self, forKey: .removedIds) ?? []
        self.memories = try c.decodeIfPresent([MemoryRecord].self, forKey: .memories) ?? []
    }
}

public struct CrossThreadSearchHit: Codable, Equatable, Identifiable, Sendable {
    public let messageId: Int64
    public let threadId: String
    public let threadTitle: String
    public let role: String
    public let snippet: String
    public let createdAt: Int64

    public var id: String { "\(threadId)-\(messageId)" }

    enum CodingKeys: String, CodingKey {
        case messageId, threadId, threadTitle, role, snippet, createdAt
    }

    private enum FallbackKeys: String, CodingKey {
        case message_id
        case thread_id
        case thread_title
        case text
        case created_at
    }

    public init(
        messageId: Int64,
        threadId: String,
        threadTitle: String,
        role: String = "assistant",
        snippet: String,
        createdAt: Int64 = 0
    ) {
        self.messageId = messageId
        self.threadId = threadId
        self.threadTitle = threadTitle
        self.role = role
        self.snippet = snippet
        self.createdAt = createdAt
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let fb = try decoder.container(keyedBy: FallbackKeys.self)
        if let mid = try? c.decode(Int64.self, forKey: .messageId) {
            self.messageId = mid
        } else if let mid = try? fb.decode(Int64.self, forKey: .message_id) {
            self.messageId = mid
        } else if let str = try? c.decode(String.self, forKey: .messageId), let parsed = Int64(str) {
            self.messageId = parsed
        } else {
            self.messageId = 0
        }
        self.threadId = try c.decodeIfPresent(String.self, forKey: .threadId)
            ?? fb.decodeIfPresent(String.self, forKey: .thread_id)
            ?? "main"
        self.threadTitle = try c.decodeIfPresent(String.self, forKey: .threadTitle)
            ?? fb.decodeIfPresent(String.self, forKey: .thread_title)
            ?? tr("Fil", "Thread")
        self.role = try c.decodeIfPresent(String.self, forKey: .role) ?? "assistant"
        self.snippet = try c.decodeIfPresent(String.self, forKey: .snippet)
            ?? fb.decodeIfPresent(String.self, forKey: .text)
            ?? ""
        self.createdAt = try c.decodeIfPresent(Int64.self, forKey: .createdAt)
            ?? fb.decodeIfPresent(Int64.self, forKey: .created_at)
            ?? 0
    }
}

public struct CrossThreadSearchResponse: Codable, Equatable, Sendable {
    public let results: [CrossThreadSearchHit]

    public init(results: [CrossThreadSearchHit] = []) {
        self.results = results
    }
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
    public let threadId: String?
    public let engineId: String?
    public let durationMs: Int64?

    enum CodingKeys: String, CodingKey {
        case id, category, toolName, title, detail, status, createdAt, threadId, engineId, durationMs
    }

    private enum FallbackKeys: String, CodingKey {
        case tool_name
        case created_at
        case thread_id
        case engine_id
        case duration_ms
    }

    public init(
        id: Int64,
        category: String = "connector",
        toolName: String = "",
        title: String,
        detail: String = "",
        status: String = "ok",
        createdAt: Int64 = 0,
        threadId: String? = nil,
        engineId: String? = nil,
        durationMs: Int64? = nil
    ) {
        self.id = id
        self.category = category
        self.toolName = toolName
        self.title = title
        self.detail = detail
        self.status = status
        self.createdAt = createdAt
        self.threadId = threadId
        self.engineId = engineId
        self.durationMs = durationMs
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let fb = try decoder.container(keyedBy: FallbackKeys.self)
        self.id = try c.decodeIfPresent(Int64.self, forKey: .id) ?? 0
        self.category = try c.decodeIfPresent(String.self, forKey: .category) ?? "connector"
        self.toolName = try c.decodeIfPresent(String.self, forKey: .toolName)
            ?? fb.decodeIfPresent(String.self, forKey: .tool_name)
            ?? ""
        self.title = try c.decodeIfPresent(String.self, forKey: .title) ?? ""
        self.detail = try c.decodeIfPresent(String.self, forKey: .detail) ?? ""
        self.status = try c.decodeIfPresent(String.self, forKey: .status) ?? "ok"
        self.createdAt = try c.decodeIfPresent(Int64.self, forKey: .createdAt)
            ?? fb.decodeIfPresent(Int64.self, forKey: .created_at)
            ?? 0
        self.threadId = try c.decodeIfPresent(String.self, forKey: .threadId)
            ?? fb.decodeIfPresent(String.self, forKey: .thread_id)
        self.engineId = try c.decodeIfPresent(String.self, forKey: .engineId)
            ?? fb.decodeIfPresent(String.self, forKey: .engine_id)
        self.durationMs = try c.decodeIfPresent(Int64.self, forKey: .durationMs)
            ?? fb.decodeIfPresent(Int64.self, forKey: .duration_ms)
    }
}

public struct ActivityLogResponse: Codable, Sendable {
    public let items: [ActivityLogRecord]
    public let total: Int?

    public init(items: [ActivityLogRecord], total: Int? = nil) {
        self.items = items
        self.total = total
    }
}

public struct SentinelSessionView: Codable, Equatable, Identifiable, Sendable {
    public let connectorId: String
    public let displayName: String
    public let expiresAt: Int64
    public let remainingSeconds: Int

    public var id: String { connectorId }

    enum CodingKeys: String, CodingKey {
        case connectorId, displayName, expiresAt, remainingSeconds
    }

    public init(
        connectorId: String,
        displayName: String,
        expiresAt: Int64,
        remainingSeconds: Int = 0
    ) {
        self.connectorId = connectorId
        self.displayName = displayName
        self.expiresAt = expiresAt
        self.remainingSeconds = remainingSeconds
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.connectorId = try c.decode(String.self, forKey: .connectorId)
        self.displayName = try c.decodeIfPresent(String.self, forKey: .displayName) ?? self.connectorId
        self.expiresAt = try c.decodeIfPresent(Int64.self, forKey: .expiresAt) ?? 0
        self.remainingSeconds = try c.decodeIfPresent(Int.self, forKey: .remainingSeconds) ?? 0
    }
}

public struct SentinelSessionsResponse: Codable, Equatable, Sendable {
    public let ok: Bool?
    public let sessions: [SentinelSessionView]

    public init(ok: Bool? = true, sessions: [SentinelSessionView] = []) {
        self.ok = ok
        self.sessions = sessions
    }
}

public enum BrowserScreenshotOutcome: Equatable, Sendable {
    case image(Data)
    case redacted
    case unavailable
}

public enum WsEvent: Equatable, Sendable {
    case ready(acpReady: Bool, steeringCapability: String)
    case chatUserMessage(threadId: String, message: ChatMessage)
    case chatDelivery(threadId: String, messageId: Int64?, clientMessageId: String?, delivery: String)
    case chatQueueUpdated(threadId: String, items: [QueuedMessageItem])
    case chatCancelled(runId: String, threadId: String)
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
    case engineAuthRequired(alert: EngineAuthRequiredAlert)
    case engineAuthCompleted(engineId: String, active: String?, engine: AcpEngineInfo?, engines: [AcpEngineInfo]?)
    case channelsUpdated(channels: [ExternalChannelView])
    case profileUpdated(profile: UserProfile)
    case sentinelSessionsUpdated(sessions: [SentinelSessionView])
    case notificationPrefsUpdated(preferences: QuietHoursConfig)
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
            return .ready(
                acpReady: (dict["acpReady"] as? Bool) ?? false,
                steeringCapability: (dict["steeringCapability"] as? String) ?? "none"
            )
        case "chat:user_message":
            guard let message = decodeField("message", as: ChatMessage.self) else { return .unknown(type) }
            let tid = (dict["threadId"] as? String)
                ?? (dict["thread_id"] as? String)
                ?? message.threadId
            return .chatUserMessage(threadId: tid, message: message)
        case "chat:delivery":
            let msgId: Int64? = {
                if let n = dict["messageId"] as? NSNumber { return n.int64Value }
                if let s = dict["messageId"] as? String { return Int64(s) }
                return nil
            }()
            return .chatDelivery(
                threadId: eventThreadId,
                messageId: msgId,
                clientMessageId: dict["clientMessageId"] as? String,
                delivery: (dict["delivery"] as? String) ?? "sent"
            )
        case "chat:queue_updated":
            let items = decodeField("items", as: [QueuedMessageItem].self) ?? []
            return .chatQueueUpdated(threadId: eventThreadId, items: items)
        case "chat:cancelled":
            return .chatCancelled(
                runId: (dict["runId"] as? String) ?? "",
                threadId: eventThreadId
            )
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
                error: (dict["error"] as? String) ?? tr("Erreur inconnue", "Unknown error")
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
        case "engine:auth_required":
            let engineId = (dict["engineId"] as? String) ?? ""
            guard !engineId.isEmpty else { return .unknown(type) }
            let alert = EngineAuthRequiredAlert(
                engineId: engineId,
                engineName: (dict["engineName"] as? String) ?? engineId,
                supportsOAuth: (dict["supportsOAuth"] as? Bool) ?? false,
                oauthLabel: dict["oauthLabel"] as? String,
                envKeyName: dict["envKeyName"] as? String
            )
            return .engineAuthRequired(alert: alert)
        case "engine:auth_completed":
            let engineId = (dict["engineId"] as? String) ?? ""
            let active = dict["active"] as? String
            let engine = decodeField("engine", as: AcpEngineInfo.self)
            let engines = decodeField("engines", as: [AcpEngineInfo].self)
            return .engineAuthCompleted(engineId: engineId, active: active, engine: engine, engines: engines)
        case "channels:updated":
            guard let channels = decodeField("channels", as: [ExternalChannelView].self) else { return .unknown(type) }
            return .channelsUpdated(channels: channels)
        case "profile:updated":
            guard let profile = decodeField("profile", as: UserProfile.self) else { return .unknown(type) }
            return .profileUpdated(profile: profile)
        case "sentinel:sessions":
            guard let sessions = decodeField("sessions", as: [SentinelSessionView].self) else { return .unknown(type) }
            return .sentinelSessionsUpdated(sessions: sessions)
        case "notifications:prefs_updated":
            guard let prefs = decodeField("preferences", as: QuietHoursConfig.self) else { return .unknown(type) }
            return .notificationPrefsUpdated(preferences: prefs)
        case "thread:reset":
            return .threadReset(threadId: eventThreadId)
        default:
            return .unknown(type)
        }
    }
}
