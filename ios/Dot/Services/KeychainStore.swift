import Foundation
import Security

public struct HubConfig: Equatable, Sendable {
    public var serverUrl: String
    public var authToken: String
    public var isConfigured: Bool
    public var isDemoMode: Bool
    public var deviceId: String?
    public var pushE2eKey: String?

    public static let defaultServerUrl = ""

    public init(
        serverUrl: String,
        authToken: String,
        isConfigured: Bool = false,
        isDemoMode: Bool = false,
        deviceId: String? = nil,
        pushE2eKey: String? = nil
    ) {
        self.serverUrl = serverUrl
        self.authToken = authToken
        self.isConfigured = isConfigured
        self.isDemoMode = isDemoMode
        self.deviceId = deviceId
        self.pushE2eKey = pushE2eKey
    }
}

public struct ParsedPairingUri: Equatable, Sendable {
    public let serverUrl: String
    public let bootstrapToken: String
}

public enum PairingUriParser {
    public static func parse(_ raw: String) -> ParsedPairingUri? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let comps = URLComponents(string: trimmed),
              let scheme = comps.scheme?.lowercased() else {
            return nil
        }
        let host = (comps.host ?? "").lowercased()
        let path = comps.path.lowercased().trimmingCharacters(in: CharacterSet(charactersIn: "/"))

        let isCustomPair = (scheme == "ruzu") && (host == "pair" || (host.isEmpty && path == "pair"))
        let isUniversalPair = (scheme == "https") &&
            (host == "ruzu.me" || host == "www.ruzu.me") &&
            (path == "pair" || path == "open/pair")
        guard isCustomPair || isUniversalPair else { return nil }

        let items = comps.queryItems ?? []
        let rawUrl = items.first(where: { $0.name == "u" || $0.name == "url" })?.value?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let token = items.first(where: { $0.name == "t" || $0.name == "token" })?.value?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !rawUrl.isEmpty, !token.isEmpty else { return nil }

        let normalized = HubUrlHelper.normalizeBaseUrl(rawUrl)
        guard isValidVmUrl(normalized) else { return nil }
        return ParsedPairingUri(serverUrl: normalized, bootstrapToken: token)
    }

    public static func isValidVmUrl(_ rawUrl: String) -> Bool {
        guard let comps = URLComponents(string: rawUrl.trimmingCharacters(in: .whitespacesAndNewlines)),
              let scheme = comps.scheme?.lowercased(),
              let host = comps.host?.lowercased(),
              !host.isEmpty else {
            return false
        }
        if scheme == "https" { return true }
        if scheme == "http" {
            return host == "localhost" ||
                host == "127.0.0.1" ||
                host.hasPrefix("10.") ||
                host.hasPrefix("192.168.") ||
                host.hasPrefix("100.")
        }
        return false
    }
}

public final class KeychainStore: @unchecked Sendable {
    private let service = "me.ruzu.app"
    private let tokenAccount = "hub_auth_token"
    private let pushKeyAccount = "push_e2e_key"
    private let serverUrlKey = "dot_hub_server_url"
    private let configuredKey = "ruzu_is_configured"
    private let demoModeKey = "ruzu_is_demo_mode"
    private let deviceIdKey = "ruzu_device_id"
    private let notifRationaleKey = "ruzu_notif_rationale_shown"

    public init() {}

    public func load() -> HubConfig {
        let savedUrl = UserDefaults.standard.string(forKey: serverUrlKey)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let hasConfigured = UserDefaults.standard.object(forKey: configuredKey) as? Bool ?? !savedUrl.isEmpty
        let isDemo = UserDefaults.standard.bool(forKey: demoModeKey)
        let url = savedUrl.isEmpty ? HubConfig.defaultServerUrl : savedUrl
        let token = readKeychainValue(account: tokenAccount) ?? ""
        let deviceId = UserDefaults.standard.string(forKey: deviceIdKey)
        let pushE2eKey = readKeychainValue(account: pushKeyAccount)
        return HubConfig(
            serverUrl: url,
            authToken: token,
            isConfigured: hasConfigured,
            isDemoMode: isDemo,
            deviceId: deviceId,
            pushE2eKey: pushE2eKey
        )
    }

    public func save(
        serverUrl: String,
        authToken: String,
        deviceId: String? = nil,
        pushE2eKey: String? = nil
    ) {
        let cleanUrl = HubUrlHelper.normalizeBaseUrl(serverUrl.isEmpty ? HubConfig.defaultServerUrl : serverUrl)
        UserDefaults.standard.set(cleanUrl, forKey: serverUrlKey)
        UserDefaults.standard.set(true, forKey: configuredKey)
        UserDefaults.standard.set(false, forKey: demoModeKey)
        if let deviceId { UserDefaults.standard.set(deviceId, forKey: deviceIdKey) }

        let cleanToken = authToken.trimmingCharacters(in: .whitespacesAndNewlines)
        if cleanToken.isEmpty {
            deleteKeychainValue(account: tokenAccount)
        } else {
            writeKeychainValue(cleanToken, account: tokenAccount)
        }
        if let pushE2eKey, !pushE2eKey.isEmpty {
            writeKeychainValue(pushE2eKey, account: pushKeyAccount)
        }
    }

    public func setDemoMode(_ enabled: Bool) {
        UserDefaults.standard.set(enabled, forKey: demoModeKey)
    }

    public func clearToOnboarding() {
        UserDefaults.standard.set(false, forKey: configuredKey)
        UserDefaults.standard.set(false, forKey: demoModeKey)
    }

    public func hasShownNotificationRationale() -> Bool {
        UserDefaults.standard.bool(forKey: notifRationaleKey)
    }

    public func setShownNotificationRationale(_ shown: Bool) {
        UserDefaults.standard.set(shown, forKey: notifRationaleKey)
    }

    private func writeKeychainValue(_ value: String, account: String) {
        guard let data = value.data(using: .utf8) else { return }
        deleteKeychainValue(account: account)
        let query: [CFString: Any] = [
            kSecClass: kSecClassGenericPassword,
            kSecAttrService: service,
            kSecAttrAccount: account,
            kSecValueData: data,
            kSecAttrAccessible: kSecAttrAccessibleAfterFirstUnlock
        ]
        SecItemAdd(query as CFDictionary, nil)
    }

    private func readKeychainValue(account: String) -> String? {
        let query: [CFString: Any] = [
            kSecClass: kSecClassGenericPassword,
            kSecAttrService: service,
            kSecAttrAccount: account,
            kSecReturnData: true,
            kSecMatchLimit: kSecMatchLimitOne
        ]
        var result: AnyObject?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        guard status == errSecSuccess, let data = result as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    private func deleteKeychainValue(account: String) {
        let query: [CFString: Any] = [
            kSecClass: kSecClassGenericPassword,
            kSecAttrService: service,
            kSecAttrAccount: account
        ]
        SecItemDelete(query as CFDictionary)
    }
}

public enum HubUrlHelper {
    public static func normalizeBaseUrl(_ raw: String) -> String {
        var trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        while trimmed.hasSuffix("/") {
            trimmed.removeLast()
        }
        if trimmed.hasPrefix("http://") || trimmed.hasPrefix("https://") {
            return trimmed
        }
        return "https://\(trimmed)"
    }

    public static func deriveWsUrl(serverUrl: String, token: String) -> URL? {
        let base = normalizeBaseUrl(serverUrl)
        let wsBase: String
        if base.hasPrefix("https://") {
            wsBase = "wss://" + base.dropFirst("https://".count)
        } else if base.hasPrefix("http://") {
            wsBase = "ws://" + base.dropFirst("http://".count)
        } else {
            wsBase = "wss://\(base)"
        }
        let cleanToken = token.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanToken.isEmpty else {
            return URL(string: "\(wsBase)/ws")
        }
        var comps = URLComponents(string: "\(wsBase)/ws")
        comps?.queryItems = [URLQueryItem(name: "token", value: cleanToken)]
        return comps?.url
    }

    public static func buildLiveBrowserUrl(serverUrl: String, token: String) -> URL? {
        let base = normalizeBaseUrl(serverUrl)
        let cleanToken = token.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanToken.isEmpty else {
            return URL(string: "\(base)/live-browser/")
        }
        var comps = URLComponents(string: "\(base)/live-browser/")
        comps?.queryItems = [URLQueryItem(name: "token", value: cleanToken)]
        return comps?.url
    }
}
