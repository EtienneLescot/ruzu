import CryptoKit
import XCTest
@testable import Dot

final class HubModelsTests: XCTestCase {
    func testDecodesHealthResponseWithPushStatus() throws {
        let json = """
        {
          "ok": true,
          "acpReady": true,
          "browserReady": true,
          "authMode": "tailnet",
          "sessionId": "sess-ios",
          "push": { "apnsConfigured": true, "fcmConfigured": false }
        }
        """
        let decoded = try JSONDecoder().decode(HealthResponse.self, from: Data(json.utf8))
        XCTAssertTrue(decoded.ok)
        XCTAssertTrue(decoded.acpReady)
        XCTAssertEqual(decoded.push, PushStatus(apnsConfigured: true, fcmConfigured: false))
    }

    func testParsesWsEvents() {
        XCTAssertEqual(WsEvent.parse(from: #"{"type":"ready","acpReady":true}"#), .ready(acpReady: true))
        XCTAssertEqual(
            WsEvent.parse(from: #"{"type":"chat:delta","runId":"r1","delta":"Salut"}"#),
            .chatDelta(runId: "r1", delta: "Salut")
        )
        XCTAssertEqual(WsEvent.parse(from: #"{"type":"thread:reset"}"#), .threadReset)
    }

    func testDerivesWebSocketAndBrowserUrls() {
        XCTAssertEqual(
            HubUrlHelper.deriveWsUrl(serverUrl: "https://desktop-p9n59g5.tail7f967f.ts.net:8444/", token: "")?.absoluteString,
            "wss://desktop-p9n59g5.tail7f967f.ts.net:8444/ws"
        )
        XCTAssertEqual(
            HubUrlHelper.buildLiveBrowserUrl(serverUrl: "https://hub.example.ts.net", token: "tok")?.absoluteString,
            "https://hub.example.ts.net/live-browser/?token=tok"
        )
    }

    func testGpmExtensionAndCryptoKitRoundTrip() throws {
        let json = """
        {
          "gpm": {
            "enabled": true,
            "googleConnected": true,
            "accountHint": "et***@gmail.com",
            "autoApproveLogins": false,
            "allowAccountCreation": true,
            "updatedAt": 12345
          }
        }
        """
        let decoded = try JSONDecoder().decode(GpmExtensionResponse.self, from: Data(json.utf8))
        XCTAssertTrue(decoded.gpm.enabled)
        XCTAssertTrue(decoded.gpm.googleConnected)

        let hubPriv = P256.KeyAgreement.PrivateKey()
        let hubRawB64 = hubPriv.publicKey.x963Representation.base64EncodedString()
        let sealed = try VaultCrypto.sealForHub(
            hubPublicKeyRawB64: hubRawB64,
            approvalId: "appr-ios-1",
            approvedDomain: "accounts.google.com",
            secret: VaultSecretPayload(username: "u", password: "p", totpSecret: nil)
        )
        XCTAssertEqual(sealed.approvedDomain, "accounts.google.com")
        XCTAssertFalse(sealed.ciphertextB64.isEmpty)
    }

    func testParsesRuzuPairingUri() {
        let parsed = PairingUriParser.parse("ruzu://pair?u=https%3A%2F%2F203-0-113-42.sslip.io&t=boot_xyz")
        XCTAssertEqual(parsed?.serverUrl, "https://203-0-113-42.sslip.io")
        XCTAssertEqual(parsed?.bootstrapToken, "boot_xyz")
        XCTAssertNil(PairingUriParser.parse("ruzu://pair?u=http%3A%2F%2Fpublic.insecure.com&t=abc"))
    }
}
