import Foundation
import XCTest
@testable import Dot

final class LoopbackOAuthRelayTests: XCTestCase {
    func testParsesValidLoopbackRedirectAndRejectsUnsafeTargets() {
        let codexAuthUrl = "https://auth.openai.com/oauth/authorize?response_type=code&client_id=app_123&redirect_uri=http%3A%2F%2Flocalhost%3A1455%2Fauth%2Fcallback&state=st_abc"
        let target = LoopbackOAuthRelay.parseRedirectTarget(from: codexAuthUrl)
        XCTAssertEqual(target, LoopbackRedirectTarget(port: 1455, path: "/auth/callback", host: "localhost"))

        let ipv4Url = "https://auth.example.com/authorize?redirect_uri=http%3A%2F%2F127.0.0.1%3A9876%2Fcb"
        XCTAssertEqual(
            LoopbackOAuthRelay.parseRedirectTarget(from: ipv4Url),
            LoopbackRedirectTarget(port: 9876, path: "/cb", host: "127.0.0.1")
        )

        // Reject non-loopback host, HTTPS scheme, privileged port, or missing redirect_uri
        XCTAssertNil(LoopbackOAuthRelay.parseRedirectTarget(from: "https://auth.openai.com/oauth/authorize?redirect_uri=http%3A%2F%2Fevil.com%3A1455%2Fauth%2Fcallback"))
        XCTAssertNil(LoopbackOAuthRelay.parseRedirectTarget(from: "https://auth.openai.com/oauth/authorize?redirect_uri=http%3A%2F%2F0.0.0.0%3A1455%2Fauth%2Fcallback"))
        XCTAssertNil(LoopbackOAuthRelay.parseRedirectTarget(from: "https://auth.openai.com/oauth/authorize?redirect_uri=http%3A%2F%2Flocalhost%3A80%2Fauth%2Fcallback"))
        XCTAssertNil(LoopbackOAuthRelay.parseRedirectTarget(from: "https://auth.openai.com/oauth/authorize?redirect_uri=https%3A%2F%2Flocalhost%3A1455%2Fauth%2Fcallback"))
        XCTAssertNil(LoopbackOAuthRelay.parseRedirectTarget(from: "https://auth.openai.com/oauth/authorize?client_id=abc"))
    }

    private final class CapturedBox: @unchecked Sendable {
        private let lock = NSLock()
        private var storage: String?

        var value: String? {
            get {
                lock.lock()
                defer { lock.unlock() }
                return storage
            }
            set {
                lock.lock()
                defer { lock.unlock() }
                storage = newValue
            }
        }
    }

    func testLoopbackRelayIgnoresFaviconCapturesCallbackAndStopsCleanly() async throws {
        let relay = LoopbackOAuthRelay()
        defer { relay.stop() }

        let callbackExpectation = expectation(description: "OAuth callback captured on loopback")
        let captured = CapturedBox()

        try relay.startForTesting(port: 0, expectedPath: "/auth/callback") { url in
            captured.value = url
            callbackExpectation.fulfill()
        }

        let port = relay.boundPort
        XCTAssertGreaterThan(port, 1024, "Expected OS-assigned high loopback port")

        // 1. Browser /favicon.ico probe must return 404 and keep the relay alive
        let faviconUrl = try XCTUnwrap(URL(string: "http://127.0.0.1:\(port)/favicon.ico"))
        let (_, faviconResp) = try await URLSession.shared.data(from: faviconUrl)
        let faviconHttp = try XCTUnwrap(faviconResp as? HTTPURLResponse)
        XCTAssertEqual(faviconHttp.statusCode, 404)

        // 2. Real OAuth callback must return HTML 200 OK and deliver exact reconstructed URL
        let callbackRequestUrl = try XCTUnwrap(
            URL(string: "http://127.0.0.1:\(port)/auth/callback?code=codex_code_99&state=st_xyz")
        )
        let (bodyData, cbResp) = try await URLSession.shared.data(from: callbackRequestUrl)
        let cbHttp = try XCTUnwrap(cbResp as? HTTPURLResponse)
        XCTAssertEqual(cbHttp.statusCode, 200)
        let html = String(data: bodyData, encoding: .utf8) ?? ""
        XCTAssertTrue(html.contains("Connecté à Ruzu"), "Expected branded confirmation HTML page")

        await fulfillment(of: [callbackExpectation], timeout: 5.0)
        XCTAssertEqual(
            captured.value,
            "http://localhost:\(port)/auth/callback?code=codex_code_99&state=st_xyz"
        )

        // 3. Socket must be cleanly closed after callback capture (re-binding same port succeeds)
        try await Task.sleep(for: .milliseconds(80))
        let secondRelay = LoopbackOAuthRelay()
        defer { secondRelay.stop() }
        try secondRelay.start(target: LoopbackRedirectTarget(port: port, path: "/auth/callback")) { _ in }
        XCTAssertEqual(secondRelay.boundPort, port)
        secondRelay.stop()
    }
}
