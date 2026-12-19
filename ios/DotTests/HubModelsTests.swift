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
}
