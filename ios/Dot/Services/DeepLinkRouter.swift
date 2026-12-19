import Foundation

public enum RuzuDestination: Equatable, Sendable {
    case pair(rawUri: String)
    case oauthCallback(url: URL)
    case thread(id: String)
    case approval(id: String)
    case liveBrowser
    case routines
    case extensions
    case memory(tabIndex: Int)
    case settings(focusEngines: Bool)
    case permissions
    case share(text: String)
    case voice
}

public enum DeepLinkRouter {
    public static func parse(_ raw: String) -> RuzuDestination? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, let url = URL(string: trimmed) else { return nil }
        return parse(url)
    }

    public static func parse(_ url: URL) -> RuzuDestination? {
        guard let comps = URLComponents(url: url, resolvingAgainstBaseURL: false),
              let scheme = comps.scheme?.lowercased() else {
            return nil
        }

        if scheme == "ruzu" {
            return parseCustomScheme(url: url, comps: comps)
        }

        if scheme == "https",
           let host = comps.host?.lowercased(),
           host == "ruzu.me" || host == "www.ruzu.me" {
            return parseUniversalLink(url: url, comps: comps)
        }

        return nil
    }

    private static func parseCustomScheme(url: URL, comps: URLComponents) -> RuzuDestination? {
        let host = (comps.host ?? "").lowercased()
        let pathSegments = comps.path
            .split(separator: "/")
            .map { String($0).trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        let items = comps.queryItems ?? []

        if host == "open" {
            return parseRoute(segments: pathSegments, queryItems: items, originalUrl: url)
        }

        if host.isEmpty {
            return parseRoute(segments: pathSegments, queryItems: items, originalUrl: url)
        }

        var segments = [host]
        segments.append(contentsOf: pathSegments)
        return parseRoute(segments: segments, queryItems: items, originalUrl: url)
    }

    private static func parseUniversalLink(url: URL, comps: URLComponents) -> RuzuDestination? {
        let rawSegments = comps.path
            .split(separator: "/")
            .map { String($0).trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        guard let first = rawSegments.first?.lowercased() else { return nil }
        let items = comps.queryItems ?? []

        if first == "open" {
            return parseRoute(segments: Array(rawSegments.dropFirst()), queryItems: items, originalUrl: url)
        }

        if first == "pair" || first == "oauth-callback" || first == "share" {
            return parseRoute(segments: rawSegments, queryItems: items, originalUrl: url)
        }

        return nil
    }

    private static func parseRoute(
        segments: [String],
        queryItems: [URLQueryItem],
        originalUrl: URL
    ) -> RuzuDestination? {
        guard let route = segments.first?.lowercased(), !route.isEmpty else {
            return nil
        }
        let arg = segments.count > 1 ? segments[1].trimmingCharacters(in: .whitespacesAndNewlines) : ""

        switch route {
        case "pair":
            guard PairingUriParser.parse(originalUrl.absoluteString) != nil else { return nil }
            return .pair(rawUri: originalUrl.absoluteString)

        case "oauth-callback":
            return .oauthCallback(url: originalUrl)

        case "thread":
            let threadId = !arg.isEmpty
                ? arg
                : (queryValue("id", in: queryItems) ?? queryValue("threadId", in: queryItems) ?? "")
            guard !threadId.isEmpty else { return nil }
            return .thread(id: threadId)

        case "approval":
            let approvalId = !arg.isEmpty
                ? arg
                : (queryValue("id", in: queryItems) ?? queryValue("approvalId", in: queryItems) ?? "")
            guard !approvalId.isEmpty else { return nil }
            return .approval(id: approvalId)

        case "browser", "takeover", "live-browser":
            return .liveBrowser

        case "routines", "watchers":
            return .routines

        case "extensions", "connectors", "channels":
            return .extensions

        case "memory":
            let tab = parseMemoryTab(queryValue("tab", in: queryItems), defaultIndex: 0)
            return .memory(tabIndex: tab)

        case "activity":
            return .memory(tabIndex: 1)

        case "artifacts", "files":
            return .memory(tabIndex: 2)

        case "settings":
            let focus = queryValue("focus", in: queryItems)?.lowercased() == "engines"
            return .settings(focusEngines: focus)

        case "engines":
            return .settings(focusEngines: true)

        case "permissions":
            return .permissions

        case "share":
            let text = buildShareText(queryItems: queryItems) ?? ""
            return .share(text: text)

        case "voice", "dictate", "mic":
            return .voice

        default:
            return nil
        }
    }

    private static func queryValue(_ name: String, in items: [URLQueryItem]) -> String? {
        items.first(where: { $0.name.lowercased() == name.lowercased() })?.value?
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func parseMemoryTab(_ raw: String?, defaultIndex: Int) -> Int {
        guard let raw = raw?.lowercased(), !raw.isEmpty else { return defaultIndex }
        switch raw {
        case "0", "memory": return 0
        case "1", "activity": return 1
        case "2", "artifacts", "files": return 2
        default: return defaultIndex
        }
    }

    private static func buildShareText(queryItems: [URLQueryItem]) -> String? {
        let title = queryValue("title", in: queryItems) ?? ""
        let text = queryValue("text", in: queryItems) ?? ""
        let sharedUrl = queryValue("url", in: queryItems) ?? ""

        var parts: [String] = []
        if !title.isEmpty && !text.contains(title) {
            parts.append(title)
        }
        if !text.isEmpty {
            parts.append(text)
        }
        if !sharedUrl.isEmpty && !text.contains(sharedUrl) {
            parts.append(sharedUrl)
        }

        let joined = parts.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
        return joined.isEmpty ? nil : joined
    }
}
