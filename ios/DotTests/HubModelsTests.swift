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
            .chatDelta(runId: "r1", threadId: "main", delta: "Salut")
        )
        XCTAssertEqual(
            WsEvent.parse(from: #"{"type":"chat:delta","runId":"r2","threadId":"goal_1","delta":"Bonjour"}"#),
            .chatDelta(runId: "r2", threadId: "goal_1", delta: "Bonjour")
        )
        XCTAssertEqual(
            WsEvent.parse(from: #"{"type":"thread:reset"}"#),
            .threadReset(threadId: "main")
        )
        XCTAssertEqual(
            WsEvent.parse(from: #"{"type":"thread:reset","threadId":"goal_1"}"#),
            .threadReset(threadId: "goal_1")
        )
    }

    func testParsesNewThreadsAndArtifactsWsEvents() {
        let threadsRaw = """
        {
          "type": "threads:updated",
          "threads": [
            {
              "id": "main",
              "title": "Fil principal",
              "kind": "chat",
              "status": "active",
              "goalSummary": "",
              "pinned": true,
              "messageCount": 4,
              "lastMessagePreview": "Bonjour",
              "createdAt": 1700000000000,
              "updatedAt": 1700000010000
            }
          ]
        }
        """
        if case let .threadsUpdated(threads) = WsEvent.parse(from: threadsRaw) {
            XCTAssertEqual(threads.count, 1)
            XCTAssertEqual(threads[0].id, "main")
            XCTAssertTrue(threads[0].pinned)
            XCTAssertEqual(threads[0].messageCount, 4)
        } else {
            XCTFail("Expected threadsUpdated WS event")
        }

        let artifactsRaw = """
        {
          "type": "artifacts:updated",
          "artifacts": [
            {
              "id": "art_1",
              "threadId": "goal_japan",
              "title": "Comparatif vols",
              "filename": "comparatif-vols.csv",
              "mimeType": "text/csv",
              "sizeBytes": 1240,
              "downloadUrl": "/api/artifacts/art_1/download",
              "createdAt": 1700000020000
            }
          ]
        }
        """
        if case let .artifactsUpdated(artifacts) = WsEvent.parse(from: artifactsRaw) {
            XCTAssertEqual(artifacts.count, 1)
            XCTAssertEqual(artifacts[0].id, "art_1")
            XCTAssertEqual(artifacts[0].filename, "comparatif-vols.csv")
            XCTAssertEqual(artifacts[0].sizeBytes, 1240)
        } else {
            XCTFail("Expected artifactsUpdated WS event")
        }

        let enginesRaw = """
        {
          "type": "engines:updated",
          "active": "claude",
          "engines": [
            { "id": "agy", "name": "AGY", "command": "agy", "installed": true, "description": "Default" },
            { "id": "claude", "name": "Claude Code", "command": "claude", "installed": true, "description": "Claude" }
          ]
        }
        """
        if case let .enginesUpdated(active, engines) = WsEvent.parse(from: enginesRaw) {
            XCTAssertEqual(active, "claude")
            XCTAssertEqual(engines.count, 2)
        } else {
            XCTFail("Expected enginesUpdated WS event")
        }
    }

    func testDecodesThreadRecordAndMutationResponse() throws {
        let json = """
        {
          "ok": true,
          "thread": {
            "id": "th_japan",
            "title": "Veille voyage Japon",
            "kind": "goal",
            "status": "active",
            "goalSummary": "Trouver un vol direct Paris-Tokyo",
            "pinned": false,
            "messageCount": 3,
            "lastMessagePreview": "Vol JAL 780 EUR",
            "createdAt": 1700000000000,
            "updatedAt": 1700000500000
          },
          "threads": [
            {
              "id": "main",
              "title": "Fil principal"
            },
            {
              "id": "th_japan",
              "title": "Veille voyage Japon",
              "kind": "goal",
              "status": "active",
              "goalSummary": "Trouver un vol direct Paris-Tokyo",
              "pinned": false,
              "messageCount": 3,
              "lastMessagePreview": "Vol JAL 780 EUR",
              "createdAt": 1700000000000,
              "updatedAt": 1700000500000
            }
          ]
        }
        """
        let resp = try JSONDecoder().decode(ThreadMutationResponse.self, from: Data(json.utf8))
        XCTAssertTrue(resp.ok)
        XCTAssertEqual(resp.thread?.kind, "goal")
        XCTAssertEqual(resp.threads.count, 2)
        XCTAssertEqual(resp.threads[0].kind, "chat")
        XCTAssertEqual(resp.threads[0].status, "active")
    }

    func testDecodesLegacyAndProactiveRoutineRecordsAndPresets() throws {
        // Legacy v1.2 payload without new columns
        let legacyJson = """
        {
          "id": "r_old",
          "name": "Brief matinal",
          "cron": "0 8 * * 1-5",
          "prompt": "Résume mes emails",
          "enabled": true,
          "last_run_at": null,
          "last_status": null,
          "created_at": 1700000000000
        }
        """
        let legacy = try JSONDecoder().decode(RoutineRecord.self, from: Data(legacyJson.utf8))
        XCTAssertEqual(legacy.kind, "recurring")
        XCTAssertFalse(legacy.notifyOnlyIfRelevant)
        XCTAssertNil(legacy.runAt)
        XCTAssertEqual(legacy.threadId, "main")

        // New v1.3 watcher + one-shot payload
        let v13Json = """
        {
          "routines": [
            {
              "id": "r_watch",
              "name": "Veille Emails importants",
              "cron": "*/15 * * * *",
              "prompt": "Vérifie mes emails urgents",
              "enabled": true,
              "kind": "watcher",
              "run_at": null,
              "notify_only_if_relevant": true,
              "thread_id": "main",
              "last_status": "silent"
            },
            {
              "id": "r_once",
              "name": "Relancer Paul",
              "cron": "",
              "prompt": "Rappelle-moi de relancer Paul",
              "enabled": true,
              "kind": "once",
              "run_at": 1766160000000,
              "notify_only_if_relevant": false,
              "thread_id": "th_work"
            }
          ]
        }
        """
        let listResp = try JSONDecoder().decode(RoutinesResponse.self, from: Data(v13Json.utf8))
        XCTAssertEqual(listResp.routines.count, 2)
        XCTAssertEqual(listResp.routines[0].kind, "watcher")
        XCTAssertTrue(listResp.routines[0].notifyOnlyIfRelevant)
        XCTAssertEqual(listResp.routines[1].kind, "once")
        XCTAssertEqual(listResp.routines[1].runAt, 1_766_160_000_000)
        XCTAssertEqual(listResp.routines[1].threadId, "th_work")

        let presetsJson = """
        {
          "presets": [
            {
              "id": "proactive_inbox",
              "name": "Veille Emails importants",
              "description": "Alerte uniquement si urgent.",
              "kind": "watcher",
              "cron": "*/15 * * * *",
              "notifyOnlyIfRelevant": true,
              "prompt": "Check urgent emails",
              "icon": "mail"
            }
          ]
        }
        """
        let presetsResp = try JSONDecoder().decode(RoutinePresetsResponse.self, from: Data(presetsJson.utf8))
        XCTAssertEqual(presetsResp.presets.count, 1)
        XCTAssertEqual(presetsResp.presets[0].id, "proactive_inbox")
        XCTAssertTrue(presetsResp.presets[0].notifyOnlyIfRelevant)
        XCTAssertEqual(presetsResp.presets[0].icon, "mail")
    }

    func testDecodesRemoteMcpPresetsAndConnectors() throws {
        let json = """
        {
          "connectors": [
            {
              "id": "mcp_notion",
              "kind": "remote_mcp",
              "displayName": "Notion",
              "description": "Serveur MCP Notion",
              "connected": true,
              "enabled": true,
              "autonomy": "ask_before_write",
              "accountLabel": "https://mcp.notion.com/mcp",
              "authMode": "bearer",
              "remoteUrl": "https://mcp.notion.com/mcp",
              "capabilities": ["search", "create_page"],
              "toolsCount": 2,
              "updatedAt": 1700000000000
            }
          ],
          "emailPresets": [],
          "remoteMcpPresets": [
            {
              "id": "notion",
              "name": "Notion",
              "description": "Pages et bases Notion",
              "defaultUrl": "https://mcp.notion.com/mcp",
              "authHint": "Token d'intégration Notion",
              "docsUrl": "https://developers.notion.com"
            }
          ]
        }
        """
        let decoded = try JSONDecoder().decode(ConnectorsListResponse.self, from: Data(json.utf8))
        XCTAssertEqual(decoded.connectors.count, 1)
        XCTAssertEqual(decoded.connectors[0].kind, "remote_mcp")
        XCTAssertEqual(decoded.connectors[0].remoteUrl, "https://mcp.notion.com/mcp")
        XCTAssertEqual(decoded.remoteMcpPresets?.count, 1)
        XCTAssertEqual(decoded.remoteMcpPresets?.first?.id, "notion")
    }

    func testDecodesArtifactsAndAcpEngines() throws {
        let artifactsJson = """
        {
          "artifacts": [
            {
              "id": "art_42",
              "threadId": "main",
              "title": "Synthèse emails",
              "filename": "synthese-mails.md",
              "mimeType": "text/markdown",
              "sizeBytes": 2048,
              "downloadUrl": "/api/artifacts/art_42/download",
              "createdAt": 1700000000000
            }
          ]
        }
        """
        let artifactsResp = try JSONDecoder().decode(ArtifactsResponse.self, from: Data(artifactsJson.utf8))
        XCTAssertEqual(artifactsResp.artifacts.count, 1)
        XCTAssertEqual(artifactsResp.artifacts[0].downloadUrl, "/api/artifacts/art_42/download")

        let enginesJson = """
        {
          "active": "claude",
          "engines": [
            {
              "id": "agy",
              "name": "AGY",
              "command": "agy",
              "installed": true,
              "description": "Moteur par défaut"
            },
            {
              "id": "claude",
              "name": "Claude Code",
              "command": "claude",
              "installed": true,
              "description": "Agent Anthropic"
            }
          ]
        }
        """
        let enginesResp = try JSONDecoder().decode(EnginesResponse.self, from: Data(enginesJson.utf8))
        XCTAssertEqual(enginesResp.active, "claude")
        XCTAssertEqual(enginesResp.engines.count, 2)
        XCTAssertTrue(enginesResp.engines[1].installed)
    }

    func testCleansMarkdownForVoiceSpeech() {
        let cleaned = VoiceSpeaker.cleanMarkdownForSpeech("**Bonjour** [Ruzu](https://ruzu.me) `code`")
        XCTAssertEqual(cleaned, "Bonjour Ruzu code")
    }

    func testDerivesWebSocketAndBrowserUrls() {
        XCTAssertEqual(
            HubUrlHelper.deriveWsUrl(serverUrl: "https://vm-node.example.ts.net:8444/", token: "")?.absoluteString,
            "wss://vm-node.example.ts.net:8444/ws"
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
