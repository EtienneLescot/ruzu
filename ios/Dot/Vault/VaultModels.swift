import Foundation

public struct GpmExtensionConfig: Codable, Equatable, Sendable {
    public var enabled: Bool
    public var googleConnected: Bool
    public var passwordsSyncEnabled: Bool?
    public var accountHint: String?
    public var autoApproveLogins: Bool
    public var allowAccountCreation: Bool
    public var updatedAt: Int64

    public init(
        enabled: Bool = false,
        googleConnected: Bool = false,
        passwordsSyncEnabled: Bool? = false,
        accountHint: String? = nil,
        autoApproveLogins: Bool = false,
        allowAccountCreation: Bool = true,
        updatedAt: Int64 = 0
    ) {
        self.enabled = enabled
        self.googleConnected = googleConnected
        self.passwordsSyncEnabled = passwordsSyncEnabled
        self.accountHint = accountHint
        self.autoApproveLogins = autoApproveLogins
        self.allowAccountCreation = allowAccountCreation
        self.updatedAt = updatedAt
    }
}

public struct ActivateGpmResponse: Codable, Sendable {
    public let ok: Bool
    public let mode: String?
    public let gpm: GpmExtensionConfig
}

public struct GpmExtensionResponse: Codable, Sendable {
    public let gpm: GpmExtensionConfig
}

public struct ConnectedSiteRecord: Codable, Equatable, Identifiable, Sendable {
    public var id: String { domain }
    public let domain: String
    public let lastUrl: String
    public let connectedAt: Int64
}

public struct ActiveTabInfo: Codable, Equatable, Sendable {
    public let domain: String
    public let url: String
}

public struct ConnectionsResponse: Codable, Sendable {
    public let sites: [ConnectedSiteRecord]
    public let activeTab: ActiveTabInfo?
}

public struct DisconnectSiteResponse: Codable, Sendable {
    public let ok: Bool
    public let removedCookies: Int?
    public let sites: [ConnectedSiteRecord]
}

public struct GpmExtensionPatch: Encodable, Sendable {
    public var enabled: Bool?
    public var googleConnected: Bool?
    public var accountHint: String?
    public var autoApproveLogins: Bool?
    public var allowAccountCreation: Bool?
}

public struct StartAgentConnectionResponse: Codable, Sendable {
    public let ok: Bool
    public let mode: String?
    public let domain: String?
    public let targetUrl: String?
}

public struct VaultChoiceOption: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let label: String
    public let description: String?
    public let secondary: Bool?
}

public struct VaultPreviewField: Codable, Equatable, Hashable, Sendable {
    public let label: String
    public let value: String

    public init(label: String, value: String) {
        self.label = label
        self.value = value
    }
}

public struct VaultApprovalRequest: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let kind: String
    public let domain: String
    public let tabUrl: String
    public let title: String?
    public let reason: String
    public let promptHint: String?
    public let matchCode: String?
    public let digits: Int?
    public let choices: [VaultChoiceOption]?
    public let previewFields: [VaultPreviewField]?
    public let secondaryLabel: String?
    public let allowCancel: Bool?
    public let suggestedEmail: String?
    public let gpmEnabled: Bool
    public let hubPublicKeySpkiB64: String
    public let hubPublicKeyRawB64: String
    public let createdAt: Int64
    public let expiresAt: Int64
}

public struct ConnectorView: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let kind: String
    public let displayName: String
    public let description: String
    public var connected: Bool
    public var enabled: Bool
    public var autonomy: String
    public var accountLabel: String?
    public var authMode: String?
    public var remoteUrl: String?
    public let capabilities: [String]
    public let toolsCount: Int
    public let updatedAt: Int64

    public init(
        id: String,
        kind: String,
        displayName: String,
        description: String,
        connected: Bool,
        enabled: Bool,
        autonomy: String,
        accountLabel: String? = nil,
        authMode: String? = nil,
        remoteUrl: String? = nil,
        capabilities: [String] = [],
        toolsCount: Int = 0,
        updatedAt: Int64 = 0
    ) {
        self.id = id
        self.kind = kind
        self.displayName = displayName
        self.description = description
        self.connected = connected
        self.enabled = enabled
        self.autonomy = autonomy
        self.accountLabel = accountLabel
        self.authMode = authMode
        self.remoteUrl = remoteUrl
        self.capabilities = capabilities
        self.toolsCount = toolsCount
        self.updatedAt = updatedAt
    }
}

public struct EmailPreset: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let label: String
    public let imapHost: String
    public let imapPort: Int
    public let imapSecure: Bool
    public let smtpHost: String
    public let smtpPort: Int
    public let smtpSecure: Bool
}

public struct RemoteMcpPreset: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let name: String
    public let description: String
    public let defaultUrl: String
    public let authHint: String
    public let docsUrl: String?
    public let supportsOAuth: Bool?

    enum CodingKeys: String, CodingKey {
        case id, name, description, defaultUrl, authHint, docsUrl, supportsOAuth
    }

    public init(
        id: String,
        name: String,
        description: String,
        defaultUrl: String,
        authHint: String,
        docsUrl: String? = nil,
        supportsOAuth: Bool? = nil
    ) {
        self.id = id
        self.name = name
        self.description = description
        self.defaultUrl = defaultUrl
        self.authHint = authHint
        self.docsUrl = docsUrl
        self.supportsOAuth = supportsOAuth
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.id = try c.decode(String.self, forKey: .id)
        self.name = try c.decode(String.self, forKey: .name)
        self.description = try c.decodeIfPresent(String.self, forKey: .description) ?? ""
        self.defaultUrl = try c.decodeIfPresent(String.self, forKey: .defaultUrl) ?? ""
        self.authHint = try c.decodeIfPresent(String.self, forKey: .authHint) ?? ""
        self.docsUrl = try c.decodeIfPresent(String.self, forKey: .docsUrl)
        self.supportsOAuth = try c.decodeIfPresent(Bool.self, forKey: .supportsOAuth)
    }
}

public struct McpOAuthStartRequest: Encodable, Sendable {
    public let preset: String?
    public let name: String?
    public let url: String?
    public let autonomy: String

    public init(preset: String? = nil, name: String? = nil, url: String? = nil, autonomy: String = "ask_before_write") {
        self.preset = preset
        self.name = name
        self.url = url
        self.autonomy = autonomy
    }
}

public struct McpOAuthStartResponse: Codable, Sendable {
    public let ok: Bool?
    public let authorizeUrl: String
    public let state: String?
    public let mode: String?
    public let displayName: String?
    public let error: String?
}

public struct EnginePluginEntry: Codable, Equatable, Identifiable, Sendable {
    public var id: String { "\(engineId):\(name)" }
    public let engineId: String
    public let name: String
    public let enabled: Bool
    public let version: String?
}

public struct EngineMcpEntry: Codable, Equatable, Identifiable, Sendable {
    public var id: String { "\(engineId):\(name)" }
    public let engineId: String
    public let name: String
    public let transport: String
    public let url: String?
    public let command: String?
    public let alreadyShared: Bool
}

public struct EngineGatewayInventory: Codable, Equatable, Identifiable, Sendable {
    public var id: String { engineId }
    public let engineId: String
    public let engineName: String
    public let installed: Bool
    public let active: Bool
    public let plugins: [EnginePluginEntry]
    public let mcpServers: [EngineMcpEntry]
}

public struct BridgedStdioRecord: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let name: String
    public let sourceEngine: String
    public let command: String
}

public struct GatewayOverviewResponse: Codable, Equatable, Sendable {
    public let ok: Bool?
    public let activeEngineId: String
    public let engines: [EngineGatewayInventory]
    public let bridgedStdio: [BridgedStdioRecord]
}

public struct GatewayActionResponse: Codable, Sendable {
    public let ok: Bool?
    public let overview: GatewayOverviewResponse?
    public let error: String?
}

public struct ConnectorsListResponse: Codable, Equatable, Sendable {
    public let connectors: [ConnectorView]
    public let emailPresets: [EmailPreset]
    public let remoteMcpPresets: [RemoteMcpPreset]?

    public init(
        connectors: [ConnectorView],
        emailPresets: [EmailPreset],
        remoteMcpPresets: [RemoteMcpPreset]? = nil
    ) {
        self.connectors = connectors
        self.emailPresets = emailPresets
        self.remoteMcpPresets = remoteMcpPresets
    }
}

public struct AddRemoteMcpRequest: Encodable, Sendable {
    public let name: String
    public let url: String
    public var authToken: String?
    public var headerName: String?
    public var autonomy: String?
    public var skipVerify: Bool?

    public init(
        name: String,
        url: String,
        authToken: String? = nil,
        headerName: String? = nil,
        autonomy: String? = nil,
        skipVerify: Bool? = nil
    ) {
        self.name = name
        self.url = url
        self.authToken = authToken
        self.headerName = headerName
        self.autonomy = autonomy
        self.skipVerify = skipVerify
    }
}

public struct ConnectorPatchRequest: Encodable, Sendable {
    public var enabled: Bool?
    public var autonomy: String?
}

public struct ConnectorMutationResponse: Codable, Sendable {
    public let ok: Bool
    public let connector: ConnectorView?
    public let connectors: [ConnectorView]?
    public let error: String?
}

public struct GoogleOAuthStartRequest: Encodable, Sendable {
    public var clientId: String?
    public var clientSecret: String?
}

public struct GoogleOAuthStartResponse: Codable, Sendable {
    public let ok: Bool
    public let authUrl: String
    public let state: String
    public let mode: String
    public let redirectUri: String
}

public struct GoogleOAuthExchangeRequest: Encodable, Sendable {
    public let state: String
    public let code: String
}

public struct EmailImapConfigRequest: Encodable, Sendable {
    public var preset: String?
    public let email: String
    public let password: String
    public var imapHost: String?
    public var imapPort: Int?
    public var imapSecure: Bool?
    public var smtpHost: String?
    public var smtpPort: Int?
    public var smtpSecure: Bool?
    public var displayName: String?
    public var autonomy: String?
}

public struct StartGoogleAuthResponse: Codable, Sendable {
    public let approval: VaultApprovalRequest
    public let tabUrl: String
}

public struct SingleApprovalResponse: Codable, Sendable {
    public let approval: VaultApprovalRequest
}

public struct VaultApprovalsResponse: Codable, Sendable {
    public let approvals: [VaultApprovalRequest]
}

public struct VaultApproveGpmOutcome: Codable, Sendable {
    public let ok: Bool
    public let needsMobileAuth: Bool?
    public let error: String?
}

public struct VaultFulfillRequest: Codable, Sendable {
    public let clientPublicKeyRawB64: String
    public let ivB64: String
    public let ciphertextB64: String
    public let approvedDomain: String
}

public struct SessionCookieEntry: Codable, Equatable, Sendable {
    public let name: String
    public let value: String
    public let domain: String?
    public let path: String?
    public let secure: Bool?
    public let httpOnly: Bool?
    public let sameSite: String?
    public let url: String?

    public init(
        name: String,
        value: String,
        domain: String? = nil,
        path: String? = nil,
        secure: Bool? = nil,
        httpOnly: Bool? = nil,
        sameSite: String? = nil,
        url: String? = nil
    ) {
        self.name = name
        self.value = value
        self.domain = domain
        self.path = path
        self.secure = secure
        self.httpOnly = httpOnly
        self.sameSite = sameSite
        self.url = url
    }
}

public struct CapturedMobileSession: Sendable {
    public let sessionUrl: String
    public let cookies: [SessionCookieEntry]
    public let localStorage: [String: String]
    public let sessionStorage: [String: String]
}

public struct VaultFulfillResponse: Codable, Sendable {
    public let ok: Bool
    public let nextStep: String?
    public let promptHint: String?
    public let nextApproval: VaultApprovalRequest?
    public let error: String?
}

public struct VaultApprovalStatusResponse: Codable, Sendable {
    public let ok: Bool
    public let nextStep: String?
    public let promptHint: String?
    public let error: String?
}

public struct VaultSecretPayload: Codable, Equatable, Sendable {
    public let username: String
    public let password: String
    public let totpSecret: String?
    public let mode: String?
    public let otpCode: String?
    public let sessionUrl: String?
    public let cookies: [SessionCookieEntry]?
    public let localStorage: [String: String]?
    public let sessionStorage: [String: String]?

    public init(
        username: String = "",
        password: String = "",
        totpSecret: String? = nil,
        mode: String? = nil,
        otpCode: String? = nil,
        sessionUrl: String? = nil,
        cookies: [SessionCookieEntry]? = nil,
        localStorage: [String: String]? = nil,
        sessionStorage: [String: String]? = nil
    ) {
        self.username = username
        self.password = password
        self.totpSecret = totpSecret
        self.mode = mode
        self.otpCode = otpCode
        self.sessionUrl = sessionUrl
        self.cookies = cookies
        self.localStorage = localStorage
        self.sessionStorage = sessionStorage
    }
}

public enum VaultDomainHelper {
    public static func normalize(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !trimmed.isEmpty else { return "" }
        let candidate = trimmed.contains("://") ? trimmed : "https://\(trimmed)"
        if let host = URL(string: candidate)?.host?.lowercased(), !host.isEmpty {
            return host.hasPrefix("www.") ? String(host.dropFirst(4)) : host
        }
        let cleaned = trimmed
            .replacingOccurrences(of: "https://", with: "")
            .replacingOccurrences(of: "http://", with: "")
            .split(separator: "/").first.map(String.init) ?? ""
        return cleaned.hasPrefix("www.") ? String(cleaned.dropFirst(4)) : cleaned
    }

    public static func maskUsername(_ username: String) -> String {
        let clean = username.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return "" }
        if let atIdx = clean.firstIndex(of: "@") {
            let local = String(clean[..<atIdx])
            let domain = String(clean[atIdx...])
            let prefix = String(local.prefix(local.count <= 2 ? 1 : 2))
            return "\(prefix)***\(domain)"
        }
        return clean.count <= 2 ? "\(clean.prefix(1))***" : "\(clean.prefix(2))***"
    }
}
