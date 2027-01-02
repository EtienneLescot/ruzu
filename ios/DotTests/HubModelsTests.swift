import CryptoKit
import UserNotifications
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
        XCTAssertEqual(
            WsEvent.parse(from: #"{"type":"ready","acpReady":true}"#),
            .ready(acpReady: true, steeringCapability: "none")
        )
        XCTAssertEqual(
            WsEvent.parse(from: #"{"type":"ready","acpReady":true,"steeringCapability":"meta_steering"}"#),
            .ready(acpReady: true, steeringCapability: "meta_steering")
        )
        XCTAssertEqual(
            WsEvent.parse(from: #"{"type":"chat:delivery","threadId":"main","messageId":42,"clientMessageId":"cid-1","delivery":"steered"}"#),
            .chatDelivery(threadId: "main", messageId: 42, clientMessageId: "cid-1", delivery: "steered")
        )
        XCTAssertEqual(
            WsEvent.parse(from: #"{"type":"chat:cancelled","runId":"r9","threadId":"main"}"#),
            .chatCancelled(runId: "r9", threadId: "main")
        )
        if case let .chatQueueUpdated(threadId, items) = WsEvent.parse(
            from: #"{"type":"chat:queue_updated","threadId":"main","items":[{"id":"q1","threadId":"main","messageId":7,"text":"Plus tard","status":"queued","position":1,"createdAt":100}]}"#
        ) {
            XCTAssertEqual(threadId, "main")
            XCTAssertEqual(items.count, 1)
            XCTAssertEqual(items[0].id, "q1")
            XCTAssertEqual(items[0].status, "queued")
        } else {
            XCTFail("Expected .chatQueueUpdated")
        }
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

        let universal = PairingUriParser.parse("https://ruzu.me/pair?u=https%3A%2F%2F203-0-113-42.sslip.io&t=boot_univ")
        XCTAssertEqual(universal?.serverUrl, "https://203-0-113-42.sslip.io")
        XCTAssertEqual(universal?.bootstrapToken, "boot_univ")

        XCTAssertNil(PairingUriParser.parse("ruzu://pair?u=http%3A%2F%2Fpublic.insecure.com&t=abc"))
        XCTAssertNil(PairingUriParser.parse("https://evil.example.com/pair?u=https%3A%2F%2F203-0-113-42.sslip.io&t=abc"))
    }

    func testDeepLinkRouterParsesCustomSchemeAndUniversalLinks() {
        let pairCustom = "ruzu://pair?u=https%3A%2F%2Fvm.sslip.io&t=tok123"
        XCTAssertEqual(DeepLinkRouter.parse(pairCustom), .pair(rawUri: pairCustom))

        let pairUniversal = "https://ruzu.me/pair?u=https%3A%2F%2Fvm.sslip.io&t=tok456"
        XCTAssertEqual(DeepLinkRouter.parse(pairUniversal), .pair(rawUri: pairUniversal))
        XCTAssertNil(DeepLinkRouter.parse("https://ruzu.me/pair"))

        if case let .oauthCallback(cbUrl) = DeepLinkRouter.parse("ruzu://oauth-callback?code=c1&state=s1") {
            XCTAssertEqual(cbUrl.scheme, "ruzu")
        } else {
            XCTFail("Expected oauthCallback for custom scheme")
        }
        if case let .oauthCallback(univCbUrl) = DeepLinkRouter.parse("https://ruzu.me/oauth-callback?status=connected") {
            XCTAssertEqual(univCbUrl.host, "ruzu.me")
        } else {
            XCTFail("Expected oauthCallback for universal link")
        }

        XCTAssertEqual(DeepLinkRouter.parse("ruzu://thread/goal_japan"), .thread(id: "goal_japan"))
        XCTAssertEqual(DeepLinkRouter.parse("https://ruzu.me/open/thread/goal_japan"), .thread(id: "goal_japan"))

        XCTAssertEqual(DeepLinkRouter.parse("ruzu://approval/appr_42"), .approval(id: "appr_42"))
        XCTAssertEqual(DeepLinkRouter.parse("https://ruzu.me/open/approval/appr_42"), .approval(id: "appr_42"))

        XCTAssertEqual(DeepLinkRouter.parse("ruzu://browser"), .liveBrowser)
        XCTAssertEqual(DeepLinkRouter.parse("ruzu://takeover"), .liveBrowser)
        XCTAssertEqual(DeepLinkRouter.parse("https://ruzu.me/open/browser"), .liveBrowser)

        XCTAssertEqual(DeepLinkRouter.parse("ruzu://routines"), .routines)
        XCTAssertEqual(DeepLinkRouter.parse("ruzu://watchers"), .routines)
        XCTAssertEqual(DeepLinkRouter.parse("https://ruzu.me/open/routines"), .routines)

        XCTAssertEqual(DeepLinkRouter.parse("ruzu://extensions"), .extensions)
        XCTAssertEqual(DeepLinkRouter.parse("ruzu://connectors"), .extensions)
        XCTAssertEqual(DeepLinkRouter.parse("ruzu://channels"), .extensions)
        XCTAssertEqual(DeepLinkRouter.parse("https://ruzu.me/open/extensions"), .extensions)

        XCTAssertEqual(DeepLinkRouter.parse("ruzu://memory"), .memory(tabIndex: 0))
        XCTAssertEqual(DeepLinkRouter.parse("ruzu://activity"), .memory(tabIndex: 1))
        XCTAssertEqual(DeepLinkRouter.parse("ruzu://artifacts"), .memory(tabIndex: 2))
        XCTAssertEqual(DeepLinkRouter.parse("https://ruzu.me/open/memory"), .memory(tabIndex: 0))
        XCTAssertEqual(DeepLinkRouter.parse("https://ruzu.me/open/activity"), .memory(tabIndex: 1))
        XCTAssertEqual(DeepLinkRouter.parse("https://ruzu.me/open/artifacts"), .memory(tabIndex: 2))

        XCTAssertEqual(DeepLinkRouter.parse("ruzu://settings"), .settings(focusEngines: false))
        XCTAssertEqual(DeepLinkRouter.parse("ruzu://engines"), .settings(focusEngines: true))
        XCTAssertEqual(DeepLinkRouter.parse("https://ruzu.me/open/settings"), .settings(focusEngines: false))
        XCTAssertEqual(DeepLinkRouter.parse("https://ruzu.me/open/engines"), .settings(focusEngines: true))

        XCTAssertEqual(DeepLinkRouter.parse("ruzu://permissions"), .permissions)
        XCTAssertEqual(DeepLinkRouter.parse("https://ruzu.me/open/permissions"), .permissions)

        XCTAssertEqual(
            DeepLinkRouter.parse("ruzu://share?text=Hello%20Ruzu&url=https%3A%2F%2Fruzu.me"),
            .share(text: "Hello Ruzu\nhttps://ruzu.me")
        )
        XCTAssertEqual(
            DeepLinkRouter.parse("https://ruzu.me/share?text=Resume%20ce%20lien&url=https%3A%2F%2Fexample.com"),
            .share(text: "Resume ce lien\nhttps://example.com")
        )

        XCTAssertNil(DeepLinkRouter.parse("https://example.com/open/routines"))
        XCTAssertNil(DeepLinkRouter.parse("ruzu://unknown-route"))
    }

    func testPushCryptoAesGcmRoundTripAndTamperRejection() throws {
        let keyData = SymmetricKey(size: .bits256).withUnsafeBytes { Data($0) }
        let keyB64 = keyData.base64EncodedString()

        let original = DecryptedPushPayload(
            title: "Validation Sentinel",
            body: "Confirme l'envoi de l'email à Alex",
            type: "sentinel",
            channel: "sentinel",
            deepLink: "ruzu://approval/appr_77",
            threadId: "main",
            approvalId: "appr_77"
        )

        let sealed = try PushCrypto.encrypt(pushE2eKeyB64: keyB64, payload: original)
        let decrypted = try PushCrypto.decrypt(
            pushE2eKeyB64: keyB64,
            ivB64: sealed.ivB64,
            ciphertextB64: sealed.ciphertextB64
        )
        XCTAssertEqual(decrypted, original)

        // Verify AppDelegate resolves encrypted ruzu_enc APNs payload into exact deep link
        let resolvedUrl = AppDelegate.resolveDeepLinkUrl(
            userInfo: [
                "ruzu_enc": ["iv": sealed.ivB64, "ct": sealed.ciphertextB64],
                "type": "sentinel"
            ],
            actionIdentifier: UNNotificationDefaultActionIdentifier,
            pushE2eKey: keyB64
        )
        XCTAssertEqual(resolvedUrl?.absoluteString, "ruzu://approval/appr_77")

        // Tamper 1 byte in ciphertext -> must fail GCM authentication
        var tamperedBytes = try XCTUnwrap(Data(base64Encoded: sealed.ciphertextB64))
        tamperedBytes[0] ^= 0xFF
        XCTAssertThrowsError(
            try PushCrypto.decrypt(
                pushE2eKeyB64: keyB64,
                ivB64: sealed.ivB64,
                ciphertextB64: tamperedBytes.base64EncodedString()
            )
        ) { error in
            XCTAssertEqual(error as? PushCryptoError, .authenticationFailed)
        }

        // Wrong key -> must fail authentication
        let wrongKeyB64 = SymmetricKey(size: .bits256).withUnsafeBytes { Data($0) }.base64EncodedString()
        XCTAssertThrowsError(
            try PushCrypto.decrypt(
                pushE2eKeyB64: wrongKeyB64,
                ivB64: sealed.ivB64,
                ciphertextB64: sealed.ciphertextB64
            )
        )
    }

    func testDecodesExternalChannelsExtendedEnginesPushTestAndChannelsWsEvent() throws {
        let channelsJson = """
        {
          "channels": [
            {
              "id": "telegram",
              "kind": "telegram",
              "displayName": "Telegram · @ruzu_bot",
              "enabled": true,
              "forwardWatchers": true,
              "forwardSentinel": true,
              "botUsername": "@ruzu_bot",
              "pairedChatsCount": 1,
              "pairingCode": "RUZU-9A4K2M",
              "pairingExpiresAt": 1766200000000,
              "webhookUrl": null,
              "inboundPath": null,
              "lastActivityAt": 1766100000000,
              "lastError": null,
              "createdAt": 1766000000000,
              "updatedAt": 1766100000000
            },
            {
              "id": "wh_1",
              "kind": "webhook",
              "displayName": "WhatsApp Bridge",
              "enabled": true,
              "forwardWatchers": true,
              "forwardSentinel": false,
              "botUsername": null,
              "pairedChatsCount": 0,
              "pairingCode": null,
              "pairingExpiresAt": null,
              "webhookUrl": "https://hooks.exemple.fr/wa",
              "inboundPath": "/api/channels/webhook/wh_1/inbound",
              "lastActivityAt": null,
              "lastError": null,
              "createdAt": 1766000000000,
              "updatedAt": 1766000000000
            }
          ]
        }
        """
        let chResp = try JSONDecoder().decode(ChannelsListResponse.self, from: Data(channelsJson.utf8))
        XCTAssertEqual(chResp.channels.count, 2)
        XCTAssertEqual(chResp.channels[0].botUsername, "@ruzu_bot")
        XCTAssertEqual(chResp.channels[0].pairedChatsCount, 1)
        XCTAssertTrue(chResp.channels[0].paired)
        XCTAssertEqual(chResp.channels[0].pairingCode, "RUZU-9A4K2M")
        XCTAssertEqual(chResp.channels[1].webhookUrl, "https://hooks.exemple.fr/wa")
        XCTAssertEqual(chResp.channels[1].inboundPath, "/api/channels/webhook/wh_1/inbound")

        let wsChannelsRaw = """
        {
          "type": "channels:updated",
          "channels": [
            {
              "id": "telegram",
              "kind": "telegram",
              "displayName": "Telegram",
              "enabled": true,
              "forwardWatchers": true,
              "forwardSentinel": true,
              "pairedChatsCount": 2
            }
          ]
        }
        """
        if case let .channelsUpdated(wsChannels) = WsEvent.parse(from: wsChannelsRaw) {
            XCTAssertEqual(wsChannels.count, 1)
            XCTAssertEqual(wsChannels[0].pairedChatsCount, 2)
            XCTAssertTrue(wsChannels[0].paired)
        } else {
            XCTFail("Expected channelsUpdated WS event")
        }

        let v14EnginesJson = """
        {
          "active": "claude",
          "engines": [
            {
              "id": "claude",
              "name": "Claude Code",
              "command": "/data/engines/node_modules/.bin/claude-code-acp",
              "installed": true,
              "description": "Agent Anthropic",
              "installable": true,
              "installing": false,
              "packageName": "@zed-industries/claude-code-acp",
              "envKeyName": "ANTHROPIC_API_KEY",
              "hasCredentials": true,
              "credentialHint": "sk-a…9f2b"
            }
          ]
        }
        """
        let v14Engines = try JSONDecoder().decode(EnginesResponse.self, from: Data(v14EnginesJson.utf8))
        XCTAssertEqual(v14Engines.engines.count, 1)
        XCTAssertTrue(v14Engines.engines[0].installable)
        XCTAssertFalse(v14Engines.engines[0].installing)
        XCTAssertEqual(v14Engines.engines[0].packageName, "@zed-industries/claude-code-acp")
        XCTAssertEqual(v14Engines.engines[0].envKeyName, "ANTHROPIC_API_KEY")
        XCTAssertTrue(v14Engines.engines[0].hasCredentials)
        XCTAssertEqual(v14Engines.engines[0].credentialHint, "sk-a…9f2b")

        let pushTestJson = """
        {
          "ok": true,
          "sent": { "fcm": 1, "apns": 1, "web": 0, "telegram": 1, "webhook": 0 },
          "relayConfigured": true,
          "details": ["apns(relay): 1/1 (e2ee=1)", "telegram: 1"]
        }
        """
        let pushTest = try JSONDecoder().decode(PushTestResponse.self, from: Data(pushTestJson.utf8))
        XCTAssertTrue(pushTest.ok)
        XCTAssertEqual(pushTest.sent.apns, 1)
        XCTAssertEqual(pushTest.sent.telegram, 1)
        XCTAssertEqual(pushTest.sent.total, 3)
        XCTAssertTrue(pushTest.relayConfigured)
        XCTAssertEqual(pushTest.details, "apns(relay): 1/1 (e2ee=1) · telegram: 1")
    }

    func testDecodesV15ProfileMemoryConsolidationAndCrossThreadSearch() throws {
        let profileJson = """
        {
          "ok": true,
          "profile": {
            "displayName": "Étienne",
            "tone": "Direct et concis",
            "language": "fr",
            "timezone": "Europe/Paris",
            "emailSignature": "Bien cordialement,\\nÉtienne",
            "workContext": "Produit & Tech",
            "preferencesSummary": "Vols directs le matin",
            "updatedAt": 1766200000000
          }
        }
        """
        let profileResp = try JSONDecoder().decode(ProfileResponse.self, from: Data(profileJson.utf8))
        XCTAssertEqual(profileResp.ok, true)
        XCTAssertEqual(profileResp.profile.displayName, "Étienne")
        XCTAssertEqual(profileResp.profile.timezone, "Europe/Paris")
        XCTAssertEqual(profileResp.profile.tone, "Direct et concis")

        let wsProfileRaw = """
        {
          "type": "profile:updated",
          "profile": {
            "displayName": "Camille",
            "tone": "Chaleureux",
            "language": "fr",
            "timezone": "Europe/Paris"
          }
        }
        """
        if case let .profileUpdated(wsProfile) = WsEvent.parse(from: wsProfileRaw) {
            XCTAssertEqual(wsProfile.displayName, "Camille")
            XCTAssertEqual(wsProfile.tone, "Chaleureux")
        } else {
            XCTFail("Expected profileUpdated WS event")
        }

        let consolidateJson = """
        {
          "ok": true,
          "mergedCount": 2,
          "removedIds": ["m_dup_1", "m_dup_2"],
          "memories": [
            {
              "id": "m_1",
              "category": "preference",
              "content": "Vols directs Paris-Tokyo le matin",
              "source": "user",
              "createdAt": 1766000000000,
              "updatedAt": 1766200000000,
              "pinned": true,
              "confidence": 0.96,
              "lastAccessedAt": 1766210000000
            },
            {
              "id": "m_legacy",
              "category": "fact",
              "content": "Habite à Paris",
              "source": "agent",
              "created_at": 1765000000000,
              "updated_at": 1765000000000,
              "pinned": 1,
              "last_accessed_at": 1765100000000
            }
          ]
        }
        """
        let consolidated = try JSONDecoder().decode(ConsolidateMemoriesResponse.self, from: Data(consolidateJson.utf8))
        XCTAssertTrue(consolidated.ok)
        XCTAssertEqual(consolidated.mergedCount, 2)
        XCTAssertEqual(consolidated.removedIds, ["m_dup_1", "m_dup_2"])
        XCTAssertEqual(consolidated.memories.count, 2)
        XCTAssertTrue(consolidated.memories[0].pinned)
        XCTAssertEqual(consolidated.memories[0].confidence, 0.96, accuracy: 0.001)
        XCTAssertEqual(consolidated.memories[0].lastAccessedAt, 1_766_210_000_000)
        XCTAssertTrue(consolidated.memories[1].pinned)
        XCTAssertEqual(consolidated.memories[1].lastAccessedAt, 1_765_100_000_000)

        let searchJson = """
        {
          "results": [
            {
              "messageId": 42,
              "threadId": "goal_japan",
              "threadTitle": "Veille voyage Japon",
              "role": "assistant",
              "snippet": "Vols directs Paris-Tokyo dès 780 EUR",
              "createdAt": 1766200000000
            }
          ]
        }
        """
        let searchResp = try JSONDecoder().decode(CrossThreadSearchResponse.self, from: Data(searchJson.utf8))
        XCTAssertEqual(searchResp.results.count, 1)
        XCTAssertEqual(searchResp.results[0].threadId, "goal_japan")
        XCTAssertEqual(searchResp.results[0].messageId, 42)
        XCTAssertEqual(searchResp.results[0].id, "goal_japan-42")
    }

    func testDecodesV15SentinelSessionsExtendedToolEventsAndActivityLog() throws {
        let wsSentinelRaw = """
        {
          "type": "sentinel:sessions",
          "sessions": [
            {
              "connectorId": "google_workspace",
              "displayName": "Google Workspace (Gmail)",
              "expiresAt": 1766300000000,
              "remainingSeconds": 1620
            }
          ]
        }
        """
        if case let .sentinelSessionsUpdated(sessions) = WsEvent.parse(from: wsSentinelRaw) {
            XCTAssertEqual(sessions.count, 1)
            XCTAssertEqual(sessions[0].connectorId, "google_workspace")
            XCTAssertEqual(sessions[0].remainingSeconds, 1620)
        } else {
            XCTFail("Expected sentinelSessionsUpdated WS event")
        }

        let toolJson = """
        {
          "id": "t_1",
          "name": "browser_navigate",
          "status": "done",
          "url": "https://ruzu.me",
          "startedAt": 1766200000000,
          "finishedAt": 1766200001450,
          "durationMs": 1450,
          "summary": "Ouverture de ruzu.me"
        }
        """
        let tool = try JSONDecoder().decode(ToolEventRecord.self, from: Data(toolJson.utf8))
        XCTAssertEqual(tool.durationMs, 1450)
        XCTAssertEqual(tool.summary, "Ouverture de ruzu.me")
        XCTAssertEqual(tool.status, "done")

        let actJson = """
        {
          "items": [
            {
              "id": 99,
              "category": "browser",
              "toolName": "browser_navigate",
              "title": "Navigation",
              "detail": "https://ruzu.me",
              "status": "ok",
              "createdAt": 1766200001450,
              "threadId": "goal_japan",
              "engineId": "claude",
              "durationMs": 1450
            }
          ],
          "total": 1
        }
        """
        let actResp = try JSONDecoder().decode(ActivityLogResponse.self, from: Data(actJson.utf8))
        XCTAssertEqual(actResp.total, 1)
        XCTAssertEqual(actResp.items.first?.threadId, "goal_japan")
        XCTAssertEqual(actResp.items.first?.engineId, "claude")
        XCTAssertEqual(actResp.items.first?.durationMs, 1450)
    }

    func testDecodesV15QuietHoursRoutineRunsAndDirectPushPayload() throws {
        let prefsJson = """
        {
          "ok": true,
          "preferences": {
            "enabled": true,
            "startHour": 22,
            "startMinute": 30,
            "endHour": 7,
            "endMinute": 30,
            "timezone": "Europe/Paris",
            "allowSentinelUrgent": true,
            "digestPendingCount": 3
          }
        }
        """
        let prefsResp = try JSONDecoder().decode(NotificationPreferencesResponse.self, from: Data(prefsJson.utf8))
        XCTAssertTrue(prefsResp.preferences.enabled)
        XCTAssertEqual(prefsResp.preferences.startHour, 22)
        XCTAssertEqual(prefsResp.preferences.startMinute, 30)
        XCTAssertEqual(prefsResp.preferences.endHour, 7)
        XCTAssertTrue(prefsResp.preferences.allowSentinelUrgent)
        XCTAssertEqual(prefsResp.preferences.digestPendingCount, 3)

        let wsPrefsRaw = """
        {
          "type": "notifications:prefs_updated",
          "preferences": {
            "enabled": true,
            "startHour": 23,
            "startMinute": 0,
            "endHour": 7,
            "endMinute": 0,
            "timezone": "Europe/Paris",
            "allowSentinelUrgent": true,
            "digestPendingCount": 1
          }
        }
        """
        if case let .notificationPrefsUpdated(wsPrefs) = WsEvent.parse(from: wsPrefsRaw) {
            XCTAssertTrue(wsPrefs.enabled)
            XCTAssertEqual(wsPrefs.startHour, 23)
            XCTAssertEqual(wsPrefs.digestPendingCount, 1)
        } else {
            XCTFail("Expected notificationPrefsUpdated WS event")
        }

        let runsJson = """
        {
          "runs": [
            {
              "id": 501,
              "routineId": "r_watch",
              "status": "silent",
              "suppressed": true,
              "summary": "Rien de nouveau",
              "durationMs": 740,
              "createdAt": 1766200000000
            },
            {
              "id": 500,
              "routine_id": "r_watch",
              "status": "ok",
              "suppressed": 0,
              "summary": "Email urgent détecté",
              "duration_ms": 1220,
              "created_at": 1766190000000
            }
          ],
          "stats": {
            "total": 10,
            "alerts": 2,
            "silent": 8
          }
        }
        """
        let runsResp = try JSONDecoder().decode(RoutineRunsResponse.self, from: Data(runsJson.utf8))
        XCTAssertEqual(runsResp.runs.count, 2)
        XCTAssertTrue(runsResp.runs[0].suppressed)
        XCTAssertFalse(runsResp.runs[1].suppressed)
        XCTAssertEqual(runsResp.runs[1].durationMs, 1220)
        XCTAssertEqual(runsResp.stats.total, 10)
        XCTAssertEqual(runsResp.stats.silent, 8)
        XCTAssertEqual(runsResp.stats.alerts, 2)

        // Verify E2EE push decryption preserves routineId for Direct-Action Snooze
        let keyB64 = SymmetricKey(size: .bits256).withUnsafeBytes { Data($0) }.base64EncodedString()
        let watcherPayload = DecryptedPushPayload(
            title: "Veille Emails",
            body: "Nouvel email urgent",
            type: "watcher",
            deepLink: "ruzu://thread/main",
            threadId: "main",
            routineId: "r_watch"
        )
        let sealed = try PushCrypto.encrypt(pushE2eKeyB64: keyB64, payload: watcherPayload)
        let resolved = AppDelegate.resolvePayload(
            userInfo: ["ruzu_enc": ["iv": sealed.ivB64, "ct": sealed.ciphertextB64]],
            pushE2eKey: keyB64
        )
        XCTAssertEqual(resolved.routineId, "r_watch")
        XCTAssertEqual(resolved.threadId, "main")
    }

    func testVoiceDeepLinkAndSharedInboxStore() throws {
        XCTAssertEqual(DeepLinkRouter.parse("ruzu://voice"), .voice)
        XCTAssertEqual(DeepLinkRouter.parse("https://ruzu.me/open/voice"), .voice)
        XCTAssertEqual(DeepLinkRouter.parse("ruzu://share"), .share(text: ""))

        let suiteName = "me.ruzu.tests.\(UUID().uuidString)"
        let isolatedDefaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer { isolatedDefaults.removePersistentDomain(forName: suiteName) }

        let store = SharedInboxStore(defaults: isolatedDefaults)
        let item = SharedInboxItem(
            text: "Résume cet article",
            url: "https://ruzu.me/blog",
            attachmentNames: ["capture.jpg"]
        )
        XCTAssertTrue(item.composedPrompt.contains("Résume cet article"))
        XCTAssertTrue(item.composedPrompt.contains("https://ruzu.me/blog"))
        XCTAssertTrue(item.composedPrompt.contains("capture.jpg"))

        store.enqueueInboxItem(item)
        XCTAssertEqual(store.peekInboxItems().count, 1)
        let consumed = store.consumeAllInboxItems()
        XCTAssertEqual(consumed.count, 1)
        XCTAssertEqual(consumed[0].url, "https://ruzu.me/blog")
        XCTAssertTrue(store.peekInboxItems().isEmpty)

        let snap = RuzuWidgetSnapshot(
            activeWatchersCount: 3,
            lastSummary: "3 veilles actives",
            connected: true,
            activeSentinelCount: 1,
            updatedAt: 1_766_200_000_000
        )
        store.saveWidgetSnapshot(snap)
        XCTAssertEqual(store.loadWidgetSnapshot(), snap)

        let intentAction = PendingIntentAction(deepLink: "ruzu://voice", autoSendPrompt: nil)
        store.setPendingIntentAction(intentAction)
        XCTAssertEqual(store.consumePendingIntentAction()?.deepLink, "ruzu://voice")
        XCTAssertNil(store.consumePendingIntentAction())
    }

    func testDecodesGuidedEngineAuthModelsAndWsEvents() throws {
        // 1. Enriched AcpEngineInfo + backward-compatible legacy entry
        let enginesJson = """
        {
          "active": "agy",
          "engines": [
            {
              "id": "agy",
              "name": "Gemini / AGY",
              "command": "agy",
              "installed": true,
              "description": "Default"
            },
            {
              "id": "codex",
              "name": "OpenAI Codex",
              "command": "codex-acp",
              "installed": true,
              "description": "OpenAI Codex",
              "installable": true,
              "envKeyName": "OPENAI_API_KEY",
              "hasCredentials": false,
              "authMethod": "none",
              "supportsOAuth": true,
              "oauthLabel": "ChatGPT (Plus / Pro)"
            }
          ]
        }
        """
        let enginesResp = try JSONDecoder().decode(EnginesResponse.self, from: Data(enginesJson.utf8))
        XCTAssertEqual(enginesResp.engines.count, 2)
        XCTAssertEqual(enginesResp.engines[0].authMethod, "none")
        XCTAssertFalse(enginesResp.engines[0].supportsOAuth)
        XCTAssertNil(enginesResp.engines[0].oauthLabel)
        XCTAssertTrue(enginesResp.engines[1].supportsOAuth)
        XCTAssertEqual(enginesResp.engines[1].oauthLabel, "ChatGPT (Plus / Pro)")
        XCTAssertFalse(enginesResp.engines[1].hasCredentials)

        // 2. HTTP 409 AUTH_REQUIRED payload on PATCH /api/engines/active
        let conflictJson = """
        {
          "ok": false,
          "code": "AUTH_REQUIRED",
          "engineId": "codex",
          "error": "Connecte ton compte OpenAI Codex avant de l'activer."
        }
        """
        let conflict = try JSONDecoder().decode(SetActiveEngineResponse.self, from: Data(conflictJson.utf8))
        XCTAssertFalse(conflict.ok)
        XCTAssertEqual(conflict.code, "AUTH_REQUIRED")
        XCTAssertEqual(conflict.engineId, "codex")
        XCTAssertNotNil(conflict.error)

        // 3. OAuth Start / Status / Complete payloads
        let startJson = """
        {
          "ok": true,
          "sessionId": "sess-oauth-1",
          "engineId": "codex",
          "authUrl": "https://auth.openai.com/oauth/authorize?client_id=test",
          "openedInBrowser": true,
          "browserAvailable": true,
          "status": "pending",
          "instructions": "Sign in to ChatGPT"
        }
        """
        let startResp = try JSONDecoder().decode(EngineAuthStartResponse.self, from: Data(startJson.utf8))
        XCTAssertTrue(startResp.ok)
        XCTAssertEqual(startResp.sessionId, "sess-oauth-1")
        XCTAssertTrue(startResp.openedInBrowser)
        XCTAssertTrue(startResp.browserAvailable)
        XCTAssertEqual(startResp.status, "pending")

        let statusJson = """
        {
          "ok": true,
          "sessionId": "sess-oauth-1",
          "engineId": "codex",
          "status": "completed",
          "active": "codex"
        }
        """
        let statusResp = try JSONDecoder().decode(EngineAuthStatusResponse.self, from: Data(statusJson.utf8))
        XCTAssertTrue(statusResp.ok)
        XCTAssertEqual(statusResp.status, "completed")
        XCTAssertEqual(statusResp.active, "codex")

        // 4. WebSocket engine:auth_required and engine:auth_completed
        let wsReqRaw = """
        {
          "type": "engine:auth_required",
          "engineId": "codex",
          "engineName": "OpenAI Codex",
          "supportsOAuth": true,
          "oauthLabel": "ChatGPT (Plus / Pro)",
          "envKeyName": "OPENAI_API_KEY"
        }
        """
        if case let .engineAuthRequired(alert) = WsEvent.parse(from: wsReqRaw) {
            XCTAssertEqual(alert.engineId, "codex")
            XCTAssertEqual(alert.engineName, "OpenAI Codex")
            XCTAssertTrue(alert.supportsOAuth)
            XCTAssertEqual(alert.oauthLabel, "ChatGPT (Plus / Pro)")
            XCTAssertEqual(alert.envKeyName, "OPENAI_API_KEY")
        } else {
            XCTFail("Expected engineAuthRequired WS event")
        }

        let wsDoneRaw = """
        {
          "type": "engine:auth_completed",
          "engineId": "codex",
          "active": "codex"
        }
        """
        if case let .engineAuthCompleted(engineId, active, _, _) = WsEvent.parse(from: wsDoneRaw) {
            XCTAssertEqual(engineId, "codex")
            XCTAssertEqual(active, "codex")
        } else {
            XCTFail("Expected engineAuthCompleted WS event")
        }
    }
}
