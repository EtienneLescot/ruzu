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
    }
}

public struct MessagesResponse: Codable, Sendable {
    public let messages: [ChatMessage]
}

public struct SendMessageRequest: Codable, Sendable {
    public let text: String
    public let images: [ImageAttachment]
}

public struct SendMessageResponse: Codable, Sendable {
    public let userMessage: ChatMessage
    public let assistantMessage: ChatMessage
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

    enum CodingKeys: String, CodingKey {
        case id, name, cron, prompt, enabled
        case lastRunAt = "last_run_at"
        case lastStatus = "last_status"
        case createdAt = "created_at"
    }
}

public struct RoutinesResponse: Codable, Sendable {
    public let routines: [RoutineRecord]
}

public struct RoutineSingleResponse: Codable, Sendable {
    public let routine: RoutineRecord
}

public enum WsEvent: Equatable, Sendable {
    case ready(acpReady: Bool)
    case chatStart(runId: String, userMessage: ChatMessage?)
    case chatDelta(runId: String, delta: String)
    case chatThought(runId: String, delta: String)
    case chatTool(runId: String, tool: ToolEventRecord)
    case chatDone(runId: String, message: ChatMessage)
    case chatError(runId: String, error: String)
    case routineDone(message: ChatMessage, routine: RoutineRecord?)
    case vaultApprovalRequested(approval: VaultApprovalRequest)
    case vaultApprovalResolved(approvalId: String, status: String, domain: String)
    case gpmExtensionUpdated(gpm: GpmExtensionConfig)
    case connectionsUpdated(sites: [ConnectedSiteRecord])
    case connectorsUpdated(connectors: [ConnectorView])
    case threadReset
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

        switch type {
        case "ready":
            return .ready(acpReady: (dict["acpReady"] as? Bool) ?? false)
        case "chat:start":
            return .chatStart(
                runId: (dict["runId"] as? String) ?? "",
                userMessage: decodeField("userMessage", as: ChatMessage.self)
            )
        case "chat:delta":
            return .chatDelta(
                runId: (dict["runId"] as? String) ?? "",
                delta: (dict["delta"] as? String) ?? ""
            )
        case "chat:thought":
            return .chatThought(
                runId: (dict["runId"] as? String) ?? "",
                delta: (dict["delta"] as? String) ?? ""
            )
        case "chat:tool":
            guard let tool = decodeField("tool", as: ToolEventRecord.self) else { return .unknown(type) }
            return .chatTool(runId: (dict["runId"] as? String) ?? "", tool: tool)
        case "chat:done":
            guard let message = decodeField("message", as: ChatMessage.self) else { return .unknown(type) }
            return .chatDone(runId: (dict["runId"] as? String) ?? "", message: message)
        case "chat:error":
            return .chatError(
                runId: (dict["runId"] as? String) ?? "",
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
        case "thread:reset":
            return .threadReset
        default:
            return .unknown(type)
        }
    }
}
