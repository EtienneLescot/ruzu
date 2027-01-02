import Darwin
import Foundation

/// Parsed loopback OAuth redirect target extracted from an authorization URL's `redirect_uri` query item.
public struct LoopbackRedirectTarget: Equatable, Sendable {
    public let port: UInt16
    public let path: String
    public let host: String

    public init(port: UInt16, path: String, host: String = "localhost") {
        self.port = port
        self.path = path
        self.host = host
    }
}

public enum LoopbackRelayError: LocalizedError, Equatable {
    case invalidPort(Int)
    case bindFailed(port: UInt16, errno: Int32)

    public var errorDescription: String? {
        switch self {
        case let .invalidPort(port):
            return tr(
                "Port de redirection local invalide (\(port)).",
                "Invalid local redirect port (\(port))."
            )
        case let .bindFailed(port, _):
            return tr(
                "Impossible d'ouvrir le retour direct sur cet iPhone (port \(port) occupé). Utilise « Autre méthode → Passer par le navigateur du serveur ».",
                "Could not open direct return on this iPhone (port \(port) busy). Use \"Other options → Use server browser instead\"."
            )
        }
    }
}

/// Ephemeral, strictly loopback-only (`127.0.0.1` + best-effort `::1`) POSIX BSD HTTP relay
/// for capturing OAuth `http://localhost:<port>/auth/callback?code=...&state=...` redirects
/// inside `SFSafariViewController` without triggering iOS Local Network permissions or exposing
/// any wildcard (`0.0.0.0` / `::`) network listener.
public final class LoopbackOAuthRelay: @unchecked Sendable {
    private let queue = DispatchQueue(label: "me.ruzu.loopback-oauth-relay", qos: .userInitiated)
    private var ipv4Source: DispatchSourceRead?
    private var ipv6Source: DispatchSourceRead?
    private var timeoutWorkItem: DispatchWorkItem?
    private var expectedPath: String = "/auth/callback"
    private var activePort: UInt16 = 0
    private var didDeliverCallback = false
    private var isStopped = true
    private var onCallback: (@Sendable (String) -> Void)?

    public init() {}

    deinit {
        timeoutWorkItem?.cancel()
        ipv4Source?.cancel()
        ipv6Source?.cancel()
    }

    /// Actual bound loopback port (useful when starting with an ephemeral test port).
    public var boundPort: UInt16 {
        queue.sync { activePort }
    }

    /// Extracts and strictly validates a loopback `redirect_uri` from an OAuth authorization URL.
    /// Rejects non-HTTP schemes, non-loopback hosts, and privileged ports (`<= 1024`).
    public static func parseRedirectTarget(from authUrlString: String) -> LoopbackRedirectTarget? {
        guard let comps = URLComponents(string: authUrlString),
              let rawRedirect = comps.queryItems?.first(where: { $0.name.lowercased() == "redirect_uri" })?.value,
              let redirectComps = URLComponents(string: rawRedirect),
              redirectComps.scheme?.lowercased() == "http",
              let rawHost = redirectComps.host?.lowercased(),
              rawHost == "localhost" || rawHost == "127.0.0.1" || rawHost == "::1" || rawHost == "[::1]",
              let port = redirectComps.port,
              (1025 ... 65535).contains(port) else {
            return nil
        }
        let normalizedPath = redirectComps.path.isEmpty ? "/" : redirectComps.path
        return LoopbackRedirectTarget(port: UInt16(port), path: normalizedPath, host: rawHost)
    }

    /// Starts the strictly loopback HTTP relay for a validated `LoopbackRedirectTarget`.
    public func start(
        target: LoopbackRedirectTarget,
        timeoutSeconds: TimeInterval = 600,
        onCallback: @escaping @Sendable (String) -> Void
    ) throws {
        try startInternal(
            port: target.port,
            expectedPath: target.path,
            allowEphemeralZeroPort: false,
            timeoutSeconds: timeoutSeconds,
            onCallback: onCallback
        )
    }

    /// Internal test helper allowing `port == 0` so unit tests bind an ephemeral OS-chosen loopback port.
    internal func startForTesting(
        port: UInt16 = 0,
        expectedPath: String = "/auth/callback",
        timeoutSeconds: TimeInterval = 30,
        onCallback: @escaping @Sendable (String) -> Void
    ) throws {
        try startInternal(
            port: port,
            expectedPath: expectedPath,
            allowEphemeralZeroPort: port == 0,
            timeoutSeconds: timeoutSeconds,
            onCallback: onCallback
        )
    }

    /// Stops all listening sockets and cancels timers cleanly. Safe to call multiple times.
    public func stop() {
        queue.sync {
            stopLocked()
        }
    }

    private func startInternal(
        port: UInt16,
        expectedPath: String,
        allowEphemeralZeroPort: Bool,
        timeoutSeconds: TimeInterval,
        onCallback: @escaping @Sendable (String) -> Void
    ) throws {
        if !allowEphemeralZeroPort && port <= 1024 {
            throw LoopbackRelayError.invalidPort(Int(port))
        }

        try queue.sync {
            stopLocked()

            let (v4Fd, actualPort) = try Self.createIPv4LoopbackListener(port: port)
            let v6Fd = Self.createIPv6LoopbackListener(port: actualPort)

            self.expectedPath = expectedPath.isEmpty ? "/" : expectedPath
            self.activePort = actualPort
            self.didDeliverCallback = false
            self.isStopped = false
            self.onCallback = onCallback

            self.ipv4Source = makeAcceptSource(listenFd: v4Fd)
            if let v6Fd {
                self.ipv6Source = makeAcceptSource(listenFd: v6Fd)
            }

            let timeoutItem = DispatchWorkItem { [weak self] in
                self?.stopLocked()
            }
            self.timeoutWorkItem = timeoutItem
            queue.asyncAfter(deadline: .now() + max(5, timeoutSeconds), execute: timeoutItem)
        }
    }

    private func makeAcceptSource(listenFd: Int32) -> DispatchSourceRead {
        let source = DispatchSource.makeReadSource(fileDescriptor: listenFd, queue: queue)
        source.setEventHandler { [weak self] in
            self?.drainAcceptQueue(listenFd: listenFd)
        }
        source.setCancelHandler {
            Darwin.close(listenFd)
        }
        source.resume()
        return source
    }

    private func drainAcceptQueue(listenFd: Int32) {
        while !isStopped && !didDeliverCallback {
            let clientFd = Darwin.accept(listenFd, nil, nil)
            if clientFd < 0 {
                if errno == EWOULDBLOCK || errno == EAGAIN || errno == EINTR {
                    break
                }
                break
            }
            handleClient(fd: clientFd)
        }
    }

    private func handleClient(fd: Int32) {
        defer { Darwin.close(fd) }

        // On Darwin/XNU, accept() inherits O_NONBLOCK from listenFd; clear it so SO_RCVTIMEO/SO_SNDTIMEO work reliably.
        let clientFlags = fcntl(fd, F_GETFL, 0)
        if clientFlags >= 0 && (clientFlags & O_NONBLOCK) != 0 {
            _ = fcntl(fd, F_SETFL, clientFlags & ~O_NONBLOCK)
        }

        var noSigPipe: Int32 = 1
        _ = setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, &noSigPipe, socklen_t(MemoryLayout<Int32>.size))

        var tv = timeval(tv_sec: 2, tv_usec: 0)
        _ = setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))
        _ = setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))

        var rawData = Data()
        var buffer = [UInt8](repeating: 0, count: 4096)
        let headerTerminator = Data("\r\n\r\n".utf8)

        while rawData.count < 8192 {
            let n = Darwin.recv(fd, &buffer, buffer.count, 0)
            if n < 0 && errno == EINTR { continue }
            if n <= 0 { break }
            rawData.append(buffer, count: n)
            if rawData.range(of: headerTerminator) != nil { break }
        }

        guard let requestText = String(data: rawData, encoding: .utf8),
              let firstLine = requestText.components(separatedBy: "\r\n").first else {
            Self.sendResponse(fd: fd, status: "400 Bad Request", contentType: "text/plain; charset=utf-8", body: "Bad Request")
            return
        }

        let parts = firstLine.split(separator: " ", maxSplits: 2, omittingEmptySubsequences: true)
        guard parts.count >= 2 else {
            Self.sendResponse(fd: fd, status: "400 Bad Request", contentType: "text/plain; charset=utf-8", body: "Bad Request")
            return
        }

        let method = String(parts[0]).uppercased()
        let rawTarget = String(parts[1])

        guard method == "GET" else {
            Self.sendResponse(fd: fd, status: "405 Method Not Allowed", contentType: "text/plain; charset=utf-8", body: "Method Not Allowed")
            return
        }

        guard rawTarget.hasPrefix("/"),
              let comps = URLComponents(string: "http://localhost:\(activePort)\(rawTarget)") else {
            Self.sendResponse(fd: fd, status: "400 Bad Request", contentType: "text/plain; charset=utf-8", body: "Invalid target")
            return
        }

        let reqPath = comps.path.isEmpty ? "/" : comps.path
        if reqPath == "/favicon.ico" || reqPath != expectedPath {
            Self.sendResponse(fd: fd, status: "404 Not Found", contentType: "text/plain; charset=utf-8", body: "Not Found")
            return
        }

        let queryItems = comps.queryItems ?? []
        let hasOAuthParam = queryItems.contains { item in
            let k = item.name.lowercased()
            return (k == "code" || k == "error") && !(item.value ?? "").isEmpty
        }
        guard hasOAuthParam, let rawQuery = comps.percentEncodedQuery, !rawQuery.isEmpty else {
            Self.sendResponse(fd: fd, status: "400 Bad Request", contentType: "text/plain; charset=utf-8", body: "Missing callback parameters")
            return
        }

        let capturedUrl = "http://localhost:\(activePort)\(expectedPath)?\(rawQuery)"
        Self.sendResponse(fd: fd, status: "200 OK", contentType: "text/html; charset=utf-8", body: Self.successHtml)

        didDeliverCallback = true
        let callback = onCallback
        stopLocked()

        if let callback {
            DispatchQueue.main.async {
                callback(capturedUrl)
            }
        }
    }

    private func stopLocked() {
        isStopped = true
        timeoutWorkItem?.cancel()
        timeoutWorkItem = nil
        onCallback = nil
        ipv4Source?.cancel()
        ipv4Source = nil
        ipv6Source?.cancel()
        ipv6Source = nil
    }

    // MARK: - POSIX Loopback Socket Factories

    private static func createIPv4LoopbackListener(port: UInt16) throws -> (Int32, UInt16) {
        let fd = Darwin.socket(AF_INET, SOCK_STREAM, 0)
        guard fd >= 0 else {
            throw LoopbackRelayError.bindFailed(port: port, errno: errno)
        }

        var reuse: Int32 = 1
        _ = setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, &reuse, socklen_t(MemoryLayout<Int32>.size))
        var noSigPipe: Int32 = 1
        _ = setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, &noSigPipe, socklen_t(MemoryLayout<Int32>.size))

        var addr = sockaddr_in()
        addr.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = port.bigEndian
        addr.sin_addr = in_addr(s_addr: UInt32(INADDR_LOOPBACK).bigEndian)

        let bindResult = withUnsafePointer(to: &addr) { ptr in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sockPtr in
                Darwin.bind(fd, sockPtr, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }
        guard bindResult == 0 else {
            let err = errno
            Darwin.close(fd)
            throw LoopbackRelayError.bindFailed(port: port, errno: err)
        }

        guard Darwin.listen(fd, 8) == 0 else {
            let err = errno
            Darwin.close(fd)
            throw LoopbackRelayError.bindFailed(port: port, errno: err)
        }

        let flags = fcntl(fd, F_GETFL, 0)
        if flags >= 0 {
            _ = fcntl(fd, F_SETFL, flags | O_NONBLOCK)
        }

        var resolvedAddr = sockaddr_in()
        var resolvedLen = socklen_t(MemoryLayout<sockaddr_in>.size)
        let resolvedPort: UInt16
        let nameResult = withUnsafeMutablePointer(to: &resolvedAddr) { ptr in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sockPtr in
                Darwin.getsockname(fd, sockPtr, &resolvedLen)
            }
        }
        if nameResult == 0 {
            resolvedPort = UInt16(bigEndian: resolvedAddr.sin_port)
        } else {
            resolvedPort = port
        }
        return (fd, resolvedPort)
    }

    private static func createIPv6LoopbackListener(port: UInt16) -> Int32? {
        guard port > 0 else { return nil }
        let fd = Darwin.socket(AF_INET6, SOCK_STREAM, 0)
        guard fd >= 0 else { return nil }

        var reuse: Int32 = 1
        _ = setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, &reuse, socklen_t(MemoryLayout<Int32>.size))
        var noSigPipe: Int32 = 1
        _ = setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, &noSigPipe, socklen_t(MemoryLayout<Int32>.size))
        var v6Only: Int32 = 1
        _ = setsockopt(fd, IPPROTO_IPV6, IPV6_V6ONLY, &v6Only, socklen_t(MemoryLayout<Int32>.size))

        var v6Loopback = in6_addr()
        v6Loopback.__u6_addr.__u6_addr8.15 = 1
        var addr6 = sockaddr_in6()
        addr6.sin6_len = UInt8(MemoryLayout<sockaddr_in6>.size)
        addr6.sin6_family = sa_family_t(AF_INET6)
        addr6.sin6_port = port.bigEndian
        addr6.sin6_addr = v6Loopback

        let bindResult = withUnsafePointer(to: &addr6) { ptr in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sockPtr in
                Darwin.bind(fd, sockPtr, socklen_t(MemoryLayout<sockaddr_in6>.size))
            }
        }
        guard bindResult == 0 else {
            Darwin.close(fd)
            return nil
        }

        guard Darwin.listen(fd, 8) == 0 else {
            Darwin.close(fd)
            return nil
        }

        let flags = fcntl(fd, F_GETFL, 0)
        if flags >= 0 {
            _ = fcntl(fd, F_SETFL, flags | O_NONBLOCK)
        }
        return fd
    }

    private static func sendResponse(fd: Int32, status: String, contentType: String, body: String) {
        let bodyData = Data(body.utf8)
        let header = "HTTP/1.1 \(status)\r\nContent-Type: \(contentType)\r\nContent-Length: \(bodyData.count)\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        var payload = Data(header.utf8)
        payload.append(bodyData)

        payload.withUnsafeBytes { rawBuf in
            guard let base = rawBuf.baseAddress else { return }
            var totalSent = 0
            while totalSent < payload.count {
                let sent = Darwin.send(fd, base.advanced(by: totalSent), payload.count - totalSent, 0)
                if sent < 0 && errno == EINTR { continue }
                if sent <= 0 { break }
                totalSent += sent
            }
        }
    }

    private static let successHtml: String = """
    <!doctype html>
    <html lang="fr">
    <head>
      <meta charset="utf-8" />
      <meta name="viewport" content="width=device-width,initial-scale=1" />
      <title>Ruzu</title>
      <style>
        body { margin:0; min-height:100vh; display:flex; align-items:center; justify-content:center;
               font-family:-apple-system,BlinkMacSystemFont,sans-serif; background:#101A12; color:#EEF0E6; padding:24px; }
        .card { max-width:340px; text-align:center; background:#18241B; border:1px solid rgba(238,240,230,.12);
                border-radius:20px; padding:28px 24px; }
        .check { width:48px; height:48px; border-radius:24px; margin:0 auto 14px; display:flex;
                 align-items:center; justify-content:center; background:rgba(168,198,156,.18); color:#A8C69C; font-size:24px; }
        h1 { font-size:19px; margin:0 0 8px; }
        p { font-size:14px; color:#ACB5A6; margin:0; line-height:1.45; }
      </style>
    </head>
    <body>
      <div class="card">
        <div class="check">✓</div>
        <h1>Connecté à Ruzu !</h1>
        <p>Validation en cours… Retour automatique dans l’application.</p>
      </div>
    </body>
    </html>
    """
}
