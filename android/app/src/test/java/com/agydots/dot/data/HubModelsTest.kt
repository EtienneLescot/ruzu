package com.agydots.dot.data

import com.agydots.dot.vault.ConnectorsListResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HubModelsTest {
    @Test
    fun decodesHealthWithPushStatus() {
        val raw = """
            {
              "ok": true,
              "acpReady": true,
              "browserReady": true,
              "authMode": "tailnet",
              "sessionId": "sess-1",
              "push": { "apnsConfigured": true, "fcmConfigured": false }
            }
        """.trimIndent()
        val parsed = hubJson.decodeFromString<HealthResponse>(raw)
        assertTrue(parsed.ok)
        assertTrue(parsed.acpReady)
        assertTrue(parsed.browserReady)
        assertTrue(parsed.push.apnsConfigured)
        assertFalse(parsed.push.fcmConfigured)
    }

    @Test
    fun parsesAllWsEventVariants() {
        assertEquals(
            WsEvent.Ready(true),
            parseWsEvent("""{"type":"ready","acpReady":true}""")
        )
        val delta = parseWsEvent("""{"type":"chat:delta","runId":"r1","delta":"Bonjour","threadId":"goal-1"}""")
        assertEquals(WsEvent.ChatDelta("r1", "Bonjour", "goal-1"), delta)

        val thought = parseWsEvent("""{"type":"chat:thought","runId":"r1","delta":"Analyse"}""")
        assertEquals(WsEvent.ChatThought("r1", "Analyse", "main"), thought)

        val tool = parseWsEvent(
            """{"type":"chat:tool","runId":"r1","threadId":"goal-1","tool":{"id":"t1","name":"browser_navigate","status":"completed","url":"https://example.com"}}"""
        )
        assertTrue(tool is WsEvent.ChatTool)
        assertEquals("goal-1", (tool as WsEvent.ChatTool).threadId)

        val done = parseWsEvent(
            """{"type":"chat:done","runId":"r1","threadId":"main","message":{"id":42,"thread_id":"main","role":"assistant","text":"OK","browser_url":"https://example.com","takeover_requested":true,"created_at":123}}"""
        )
        assertTrue(done is WsEvent.ChatDone)
        assertTrue((done as WsEvent.ChatDone).message.takeoverRequested)
        assertEquals("main", done.threadId)

        val routineDone = parseWsEvent(
            """{"type":"routine:done","message":{"id":43,"thread_id":"main","role":"routine","text":"Brief prêt"},"routine":{"id":"rt1","name":"Matin","cron":"0 8 * * *","prompt":"Brief","enabled":true,"kind":"watcher","notify_only_if_relevant":true,"thread_id":"main"}}"""
        )
        assertTrue(routineDone is WsEvent.RoutineDone)
        assertEquals("watcher", (routineDone as WsEvent.RoutineDone).routine?.kind)
        assertTrue(routineDone.routine?.notifyOnlyIfRelevant == true)

        val threadsUpdated = parseWsEvent(
            """{"type":"threads:updated","threads":[{"id":"main","title":"Fil principal","kind":"chat","status":"active","goalSummary":"","pinned":true,"messageCount":4,"lastMessagePreview":"Salut","createdAt":100,"updatedAt":200}]}"""
        )
        assertTrue(threadsUpdated is WsEvent.ThreadsUpdated)
        assertEquals(1, (threadsUpdated as WsEvent.ThreadsUpdated).threads.size)
        assertEquals("Fil principal", threadsUpdated.threads.first().title)

        val artifactsUpdated = parseWsEvent(
            """{"type":"artifacts:updated","artifacts":[{"id":"a1","threadId":"main","title":"Rapport","filename":"rapport.md","mimeType":"text/markdown","sizeBytes":1024,"downloadUrl":"/api/artifacts/a1/download","createdAt":500}]}"""
        )
        assertTrue(artifactsUpdated is WsEvent.ArtifactsUpdated)
        assertEquals("rapport.md", (artifactsUpdated as WsEvent.ArtifactsUpdated).artifacts.first().filename)

        val enginesUpdated = parseWsEvent(
            """{"type":"engines:updated","active":"claude","engines":[{"id":"agy","name":"AGY","command":"agy","installed":true,"description":"Default"},{"id":"claude","name":"Claude Code","command":"claude","installed":true,"description":"Anthropic"}]}"""
        )
        assertTrue(enginesUpdated is WsEvent.EnginesUpdated)
        assertEquals("claude", (enginesUpdated as WsEvent.EnginesUpdated).active)
        assertEquals(2, enginesUpdated.engines.size)

        assertEquals(WsEvent.ThreadReset("main"), parseWsEvent("""{"type":"thread:reset"}"""))
        assertEquals(WsEvent.ThreadReset("goal-1"), parseWsEvent("""{"type":"thread:reset","threadId":"goal-1"}"""))
    }

    @Test
    fun decodesV130ModelsAndPresets() {
        val routinesRaw = """
            {
              "routines": [
                {
                  "id": "r-once",
                  "name": "Rappel",
                  "cron": "",
                  "prompt": "Appeler Paul",
                  "enabled": true,
                  "kind": "once",
                  "run_at": 1760000000000,
                  "notify_only_if_relevant": false,
                  "thread_id": "goal-1"
                }
              ]
            }
        """.trimIndent()
        val routines = hubJson.decodeFromString<RoutinesResponse>(routinesRaw).routines
        assertEquals(1, routines.size)
        assertEquals("once", routines[0].kind)
        assertEquals(1760000000000L, routines[0].runAt)
        assertEquals("goal-1", routines[0].threadId)

        val presetsRaw = """
            {
              "presets": [
                {
                  "id": "proactive_inbox",
                  "name": "Veille Emails importants",
                  "description": "Emails urgents",
                  "kind": "watcher",
                  "cron": "*/15 * * * *",
                  "notifyOnlyIfRelevant": true,
                  "prompt": "Check unread",
                  "icon": "mail"
                }
              ]
            }
        """.trimIndent()
        val presets = hubJson.decodeFromString<RoutinePresetsResponse>(presetsRaw).presets
        assertEquals(1, presets.size)
        assertTrue(presets[0].notifyOnlyIfRelevant)

        val connectorsRaw = """
            {
              "connectors": [
                {
                  "id": "mcp_notion",
                  "kind": "remote_mcp",
                  "displayName": "Notion",
                  "connected": true,
                  "enabled": true,
                  "autonomy": "ask_before_write",
                  "remoteUrl": "https://mcp.notion.com/mcp",
                  "capabilities": ["search_pages", "create_page"],
                  "toolsCount": 2
                }
              ],
              "remoteMcpPresets": [
                {
                  "id": "notion",
                  "name": "Notion",
                  "description": "Pages Notion",
                  "defaultUrl": "https://mcp.notion.com/mcp",
                  "authHint": "Token Notion"
                }
              ]
            }
        """.trimIndent()
        val connResp = hubJson.decodeFromString<ConnectorsListResponse>(connectorsRaw)
        assertEquals("https://mcp.notion.com/mcp", connResp.connectors.first().remoteUrl)
        assertEquals(1, connResp.remoteMcpPresets.size)
        assertNull(connResp.remoteMcpPresets.first().docsUrl)

        val enginesRaw = """
            {
              "active": "agy",
              "engines": [
                {"id": "agy", "name": "AGY", "command": "agy", "installed": true, "description": "Default"},
                {"id": "claude", "name": "Claude Code", "command": "claude", "installed": false, "description": "Anthropic"}
              ]
            }
        """.trimIndent()
        val engines = hubJson.decodeFromString<EnginesResponse>(enginesRaw)
        assertEquals("agy", engines.active)
        assertEquals(2, engines.engines.size)
        assertTrue(engines.engines[0].installed)
        assertFalse(engines.engines[1].installed)
    }

    @Test
    fun decodesV140ChannelsEnginesInstallerAndPushTestModels() {
        val channelsRaw = """
            {
              "channels": [
                {
                  "id": "telegram",
                  "kind": "telegram",
                  "displayName": "Telegram · @ruzu_bot",
                  "enabled": true,
                  "connected": true,
                  "botUsername": "ruzu_bot",
                  "pairedChatsCount": 1,
                  "pairingCode": "RUZU-84K2M9",
                  "pairingExpiresAt": 1760000600000,
                  "forwardWatchers": true,
                  "forwardSentinel": true
                },
                {
                  "id": "wh_1",
                  "kind": "webhook",
                  "displayName": "WhatsApp Bridge",
                  "enabled": true,
                  "webhookUrl": "https://hooks.example.com/ruzu",
                  "inboundPath": "/api/channels/webhook/wh_1/inbound",
                  "forwardWatchers": true,
                  "forwardSentinel": false
                }
              ]
            }
        """.trimIndent()
        val channels = hubJson.decodeFromString<ChannelsListResponse>(channelsRaw).channels
        assertEquals(2, channels.size)
        assertEquals("RUZU-84K2M9", channels[0].pairingCode)
        assertEquals("ruzu_bot", channels[0].botUsername)
        assertEquals(1, channels[0].pairedChatsCount)
        assertTrue(channels[0].isOwnerPaired)
        assertEquals("/api/channels/webhook/wh_1/inbound", channels[1].inboundPath)

        val wsChannels = parseWsEvent("""{"type":"channels:updated","channels":[{"id":"telegram","kind":"telegram","displayName":"Telegram","enabled":true,"pairedChatsCount":2}]}""")
        assertTrue(wsChannels is WsEvent.ChannelsUpdated)
        assertEquals(2, (wsChannels as WsEvent.ChannelsUpdated).channels.first().pairedChatsCount)
        assertTrue(wsChannels.channels.first().isOwnerPaired)

        val enginesV14Raw = """
            {
              "ok": true,
              "active": "claude",
              "engines": [
                {
                  "id": "claude",
                  "name": "Claude Code",
                  "command": "claude-code-acp",
                  "installed": true,
                  "installable": true,
                  "installing": false,
                  "packageName": "@zed-industries/claude-code-acp",
                  "envKeyName": "ANTHROPIC_API_KEY",
                  "hasCredentials": true,
                  "credentialHint": "sk-a…9f2b"
                }
              ]
            }
        """.trimIndent()
        val enginesV14 = hubJson.decodeFromString<EnginesResponse>(enginesV14Raw)
        assertEquals(1, enginesV14.engines.size)
        assertTrue(enginesV14.engines[0].installable)
        assertTrue(enginesV14.engines[0].hasCredentials)
        assertEquals("sk-a…9f2b", enginesV14.engines[0].credentialHint)
        assertEquals("ANTHROPIC_API_KEY", enginesV14.engines[0].envKeyName)

        val pushTestRaw = """
            {
              "ok": true,
              "sent": { "fcm": 1, "apns": 0, "web": 1, "telegram": 1, "webhook": 0 },
              "relayConfigured": true,
              "details": ["Relais push.ruzu.me actif", "1 abonné Web Push"]
            }
        """.trimIndent()
        val pushTest = hubJson.decodeFromString<PushTestResponse>(pushTestRaw)
        assertTrue(pushTest.ok)
        assertEquals(3, pushTest.sent.total)
        assertEquals(1, pushTest.sent.fcm)
        assertEquals("Relais push.ruzu.me actif · 1 abonné Web Push", pushTest.detailsText())

        val healthV14 = hubJson.decodeFromString<HealthResponse>(
            """{"ok":true,"push":{"apnsConfigured":false,"fcmConfigured":false,"relayConfigured":true,"webPushConfigured":true,"registeredDevices":2,"webSubscriptions":1}}"""
        )
        assertTrue(healthV14.push.relayConfigured)
        assertTrue(healthV14.push.webPushConfigured)
        assertEquals(2, healthV14.push.registeredDevices)
        assertEquals(1, healthV14.push.webSubscriptions)
    }

    @Test
    fun decodesV150MemoryProfileSentinelQuietHoursAndAuditModels() {
        val profileRaw = """
            {
              "ok": true,
              "profile": {
                "displayName": "Étienne",
                "tone": "Direct et concis",
                "language": "fr",
                "timezone": "Europe/Paris",
                "emailSignature": "Bien cordialement,\nÉtienne",
                "workContext": "Fondateur produit",
                "preferencesSummary": "Vols directs le matin",
                "updatedAt": 1760000100000
              }
            }
        """.trimIndent()
        val profileResp = hubJson.decodeFromString<ProfileResponse>(profileRaw)
        assertTrue(profileResp.ok)
        assertEquals("Étienne", profileResp.profile.displayName)
        assertEquals("Direct et concis", profileResp.profile.tone)
        assertEquals("Europe/Paris", profileResp.profile.timezone)

        val wsProfile = parseWsEvent("""{"type":"profile:updated","profile":{"displayName":"Alice","tone":"Chaleureux"}}""")
        assertTrue(wsProfile is WsEvent.ProfileUpdated)
        assertEquals("Alice", (wsProfile as WsEvent.ProfileUpdated).profile.displayName)

        val memRaw = """
            {
              "memories": [
                {
                  "id": "m1",
                  "category": "instruction",
                  "content": "Toujours demander Sentinel",
                  "source": "user",
                  "pinned": true,
                  "confidence": 0.95,
                  "lastAccessedAt": 1760000200000,
                  "createdAt": 1760000000000,
                  "updatedAt": 1760000100000
                }
              ],
              "total": 1
            }
        """.trimIndent()
        val memResp = hubJson.decodeFromString<MemoriesResponse>(memRaw)
        assertEquals(1, memResp.total)
        assertTrue(memResp.memories.first().pinned)
        assertEquals(0.95, memResp.memories.first().confidence, 0.001)
        assertEquals(1760000200000L, memResp.memories.first().lastAccessedAt)

        val consolidateRaw = """{"ok":true,"mergedCount":2,"removedIds":["m2","m3"],"memories":[]}"""
        val consolidated = hubJson.decodeFromString<ConsolidateMemoriesResponse>(consolidateRaw)
        assertEquals(2, consolidated.mergedCount)
        assertEquals(listOf("m2", "m3"), consolidated.removedIds)

        val searchRaw = """
            {
              "results": [
                {
                  "messageId": 91,
                  "threadId": "demo_goal_japan",
                  "threadTitle": "Veille voyage Japon",
                  "role": "assistant",
                  "snippet": "Meilleur tarif : 812 € (ANA NH216)",
                  "createdAt": 1760000300000
                }
              ]
            }
        """.trimIndent()
        val searchHits = hubJson.decodeFromString<CrossThreadSearchResponse>(searchRaw).results
        assertEquals(1, searchHits.size)
        assertEquals("demo_goal_japan", searchHits.first().threadId)
        assertEquals(91L, searchHits.first().messageId)

        val sentinelSessionsRaw = """
            {
              "sessions": [
                {
                  "connectorId": "google_workspace",
                  "displayName": "Gmail",
                  "expiresAt": 1760001800000,
                  "remainingSeconds": 1440
                }
              ]
            }
        """.trimIndent()
        val sessions = hubJson.decodeFromString<SentinelSessionsResponse>(sentinelSessionsRaw).sessions
        assertEquals(1, sessions.size)
        assertEquals("Gmail", sessions.first().displayName)
        assertEquals(1440, sessions.first().remainingSeconds)

        val wsSentinel = parseWsEvent("""{"type":"sentinel:sessions","sessions":[{"connectorId":"email_imap","displayName":"Email","expiresAt":1760002000000,"remainingSeconds":900}]}""")
        assertTrue(wsSentinel is WsEvent.SentinelSessionsUpdated)
        assertEquals("email_imap", (wsSentinel as WsEvent.SentinelSessionsUpdated).sessions.first().connectorId)

        val quietRaw = """
            {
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
        """.trimIndent()
        val quietPrefs = hubJson.decodeFromString<NotificationPrefsResponse>(quietRaw).preferences
        assertTrue(quietPrefs.enabled)
        assertEquals(22, quietPrefs.startHour)
        assertEquals(30, quietPrefs.startMinute)
        assertEquals(7, quietPrefs.endHour)
        assertEquals(3, quietPrefs.digestPendingCount)

        val wsNotifPrefs = parseWsEvent("""{"type":"notifications:prefs_updated","preferences":{"enabled":true,"startHour":23,"startMinute":0,"endHour":8,"endMinute":0,"allowSentinelUrgent":true,"digestPendingCount":1}}""")
        assertTrue(wsNotifPrefs is WsEvent.NotificationPrefsUpdated)
        assertEquals(23, (wsNotifPrefs as WsEvent.NotificationPrefsUpdated).preferences.startHour)
        assertEquals(1, wsNotifPrefs.preferences.digestPendingCount)

        val runsRaw = """
            {
              "runs": [
                {
                  "id": 7,
                  "routine_id": "rt-1",
                  "status": "silent",
                  "suppressed": true,
                  "summary": "Rien à signaler",
                  "duration_ms": 540,
                  "created_at": 1760000400000
                },
                {
                  "id": 8,
                  "routineId": "rt-1",
                  "status": "ok",
                  "suppressed": false,
                  "summary": "Tarif en baisse",
                  "durationMs": 1220,
                  "createdAt": 1760000500000
                }
              ],
              "stats": { "total": 12, "alerts": 2, "silent": 10 }
            }
        """.trimIndent()
        val runsResp = hubJson.decodeFromString<RoutineRunsResponse>(runsRaw)
        assertEquals(2, runsResp.runs.size)
        assertEquals("rt-1", runsResp.runs[0].routineId)
        assertEquals(540L, runsResp.runs[0].durationMs)
        assertTrue(runsResp.runs[0].suppressed)
        assertEquals("rt-1", runsResp.runs[1].routineId)
        assertEquals(1220L, runsResp.runs[1].durationMs)
        assertEquals(12, runsResp.stats.total)
        assertEquals(10, runsResp.stats.silent)
        assertEquals(2, runsResp.stats.alerts)

        val extTool = hubJson.decodeFromString<ToolEventRecord>(
            """{"id":"t9","name":"browser_navigate","status":"done","url":"https://ana.co.jp","startedAt":1000,"finishedAt":2450,"durationMs":1450,"summary":"Page ANA chargée"}"""
        )
        assertEquals(1450L, extTool.durationMs)
        assertEquals("Page ANA chargée", extTool.summary)
        assertEquals(1000L, extTool.startedAt)
        assertEquals(2450L, extTool.finishedAt)

        val extAct = hubJson.decodeFromString<ActivityLogRecord>(
            """{"id":501,"category":"browser","toolName":"browser_navigate","title":"Navigation ANA","detail":"OK","status":"ok","createdAt":1760000600000,"threadId":"demo_goal_japan","engineId":"claude","durationMs":1820}"""
        )
        assertEquals("demo_goal_japan", extAct.threadId)
        assertEquals("claude", extAct.engineId)
        assertEquals(1820L, extAct.durationMs)
    }

    @Test
    fun parsesContinuousMessagingEventsAndResponses() {
        assertEquals(
            WsEvent.Ready(true, "meta_steering"),
            parseWsEvent("""{"type":"ready","acpReady":true,"steeringCapability":"meta_steering"}""")
        )
        val userMsgEvt = parseWsEvent(
            """{"type":"chat:user_message","threadId":"main","message":{"id":77,"thread_id":"main","role":"user","text":"Plutôt mardi","client_message_id":"cid-9","delivery_status":"steered","created_at":999}}"""
        )
        assertTrue(userMsgEvt is WsEvent.ChatUserMessage)
        assertEquals("steered", (userMsgEvt as WsEvent.ChatUserMessage).message.deliveryStatus)
        assertEquals("cid-9", userMsgEvt.message.clientMessageId)

        val deliveryEvt = parseWsEvent(
            """{"type":"chat:delivery","threadId":"main","messageId":77,"clientMessageId":"cid-9","delivery":"queued","queueId":"q-1","queuePosition":2}"""
        )
        assertEquals(
            WsEvent.ChatDelivery(
                messageId = 77L,
                clientMessageId = "cid-9",
                delivery = "queued",
                queueId = "q-1",
                queuePosition = 2,
                runId = null,
                threadId = "main"
            ),
            deliveryEvt
        )

        val queueEvt = parseWsEvent(
            """{"type":"chat:queue_updated","threadId":"main","items":[{"id":"q-1","threadId":"main","messageId":77,"clientMessageId":"cid-9","text":"Plutôt mardi","status":"queued","position":1,"createdAt":999}]}"""
        )
        assertTrue(queueEvt is WsEvent.ChatQueueUpdated)
        assertEquals(1, (queueEvt as WsEvent.ChatQueueUpdated).items.size)
        assertEquals("q-1", queueEvt.items.first().id)

        assertEquals(
            WsEvent.ChatCancelled("r-stop", "main"),
            parseWsEvent("""{"type":"chat:cancelled","runId":"r-stop","threadId":"main"}""")
        )

        val accepted = hubJson.decodeFromString<AcceptMessageResponse>(
            """{"accepted":true,"delivery":"queued","runId":"r1","userMessage":{"id":77,"thread_id":"main","role":"user","text":"Suite","delivery_status":"queued","created_at":100},"queueId":"q-1","queuePosition":1,"steeringCapability":"none"}"""
        )
        assertTrue(accepted.accepted)
        assertEquals("queued", accepted.delivery)
        assertEquals("q-1", accepted.queueId)
        assertEquals(1, accepted.queuePosition)

        val page = hubJson.decodeFromString<MessagesResponse>(
            """{"messages":[],"threadId":"main","hasMore":false,"activeRun":{"runId":"r1","threadId":"main","startedAt":100,"text":"En cours","thought":"","tools":[]},"queuedMessages":[{"id":"q-1","threadId":"main","messageId":77,"text":"Suite","status":"queued","position":1,"createdAt":100}],"steeringCapability":"meta_steering"}"""
        )
        assertEquals("r1", page.activeRun?.runId)
        assertEquals(1, page.queuedMessages.size)
        assertEquals("meta_steering", page.steeringCapability)
    }

    @Test
    fun serializesPushTokenRequestWithExplicitAndroidPlatform() {
        val encoded = hubJson.encodeToString(
            PushTokenRequest.serializer(),
            PushTokenRequest(token = "fcm-token-abc:APA91bXYZ", deviceId = "dev-1")
        )
        assertTrue("Expected platform=android to always be serialized: $encoded", encoded.contains("\"platform\":\"android\""))
        assertTrue(encoded.contains("\"token\":\"fcm-token-abc:APA91bXYZ\""))
        assertTrue(encoded.contains("\"deviceId\":\"dev-1\""))
    }

    @Test
    fun decodesV184GuidedEngineAuthModelsAndWsEvents() {
        val enrichedEnginesRaw = """
            {
              "ok": false,
              "code": "AUTH_REQUIRED",
              "engineId": "codex",
              "active": "agy",
              "error": "Connecte ton compte OpenAI Codex avant de l'activer.",
              "engines": [
                {
                  "id": "agy",
                  "name": "AGY (Antigravity)",
                  "installed": true,
                  "hasCredentials": true,
                  "authMethod": "oauth",
                  "credentialHint": "Google ✓",
                  "supportsOAuth": true,
                  "oauthLabel": "Compte Google (AGY)"
                },
                {
                  "id": "codex",
                  "name": "Codex CLI",
                  "installed": true,
                  "hasCredentials": false,
                  "authMethod": "none",
                  "supportsOAuth": true,
                  "oauthLabel": "ChatGPT (Plus / Pro)",
                  "envKeyName": "OPENAI_API_KEY"
                },
                {
                  "id": "legacy",
                  "name": "Legacy Engine",
                  "installed": true
                }
              ]
            }
        """.trimIndent()
        val conflictResp = hubJson.decodeFromString<EnginesResponse>(enrichedEnginesRaw)
        assertFalse(conflictResp.ok)
        assertEquals("AUTH_REQUIRED", conflictResp.code)
        assertEquals("codex", conflictResp.engineId)
        assertEquals("agy", conflictResp.active)
        assertEquals(3, conflictResp.engines.size)
        assertEquals("oauth", conflictResp.engines[0].authMethod)
        assertEquals("Google ✓", conflictResp.engines[0].credentialHint)
        assertTrue(conflictResp.engines[1].supportsOAuth)
        assertEquals("ChatGPT (Plus / Pro)", conflictResp.engines[1].oauthLabel)
        // Backward-compatible defaults for older servers
        assertEquals("none", conflictResp.engines[2].authMethod)
        assertFalse(conflictResp.engines[2].supportsOAuth)
        assertNull(conflictResp.engines[2].oauthLabel)

        val partialMutationResp = hubJson.decodeFromString<EnginesResponse>("""{"ok":true,"engines":[]}""")
        assertEquals("", partialMutationResp.active)

        val credEncoded = hubJson.encodeToString(
            EngineCredentialsRequest.serializer(),
            EngineCredentialsRequest(apiKey = "sk-test-1234")
        )
        assertTrue("Expected activate=true to always be serialized: $credEncoded", credEncoded.contains("\"activate\":true"))

        val startReqEncoded = hubJson.encodeToString(
            EngineAuthStartRequest.serializer(),
            EngineAuthStartRequest(openInBrowser = false)
        )
        assertTrue("Expected openInBrowser=false to always be serialized: $startReqEncoded", startReqEncoded.contains("\"openInBrowser\":false"))

        val completeReqEncoded = hubJson.encodeToString(
            EngineAuthCompleteRequest.serializer(),
            EngineAuthCompleteRequest(sessionId = "s-1", callbackUrlOrCode = "http://localhost:1455/auth/callback?code=abc")
        )
        assertTrue("Expected activate=true to always be serialized: $completeReqEncoded", completeReqEncoded.contains("\"activate\":true"))

        val startResp = hubJson.decodeFromString<EngineAuthStartResponse>(
            """{"ok":true,"sessionId":"sess-99","engineId":"codex","authUrl":"https://auth.openai.com/oauth/authorize?client_id=1","openedInBrowser":true,"browserAvailable":true,"status":"pending","instructions":"Sign in"}"""
        )
        assertTrue(startResp.ok)
        assertEquals("sess-99", startResp.sessionId)
        assertTrue(startResp.openedInBrowser)
        assertTrue(startResp.browserAvailable)

        val statusResp = hubJson.decodeFromString<EngineAuthStatusResponse>(
            """{"ok":true,"sessionId":"sess-99","engineId":"codex","status":"completed","active":"codex","engines":[]}"""
        )
        assertTrue(statusResp.ok)
        assertEquals("completed", statusResp.status)
        assertEquals("codex", statusResp.active)

        val completeResp = hubJson.decodeFromString<EngineAuthCompleteResponse>(
            """{"ok":true,"active":"codex","engines":[]}"""
        )
        assertTrue(completeResp.ok)
        assertEquals("codex", completeResp.active)

        val wsAuthReq = parseWsEvent(
            """{"type":"engine:auth_required","engineId":"codex","engineName":"Codex CLI","supportsOAuth":true,"oauthLabel":"ChatGPT (Plus / Pro)","envKeyName":"OPENAI_API_KEY"}"""
        )
        assertEquals(
            WsEvent.EngineAuthRequired(
                engineId = "codex",
                engineName = "Codex CLI",
                supportsOAuth = true,
                oauthLabel = "ChatGPT (Plus / Pro)",
                envKeyName = "OPENAI_API_KEY"
            ),
            wsAuthReq
        )

        val wsAuthDone = parseWsEvent(
            """{"type":"engine:auth_completed","engineId":"codex","active":"codex","engines":[{"id":"codex","name":"Codex CLI","installed":true,"hasCredentials":true,"authMethod":"oauth","credentialHint":"ChatGPT ✓"}]}"""
        )
        assertTrue(wsAuthDone is WsEvent.EngineAuthCompleted)
        assertEquals("codex", (wsAuthDone as WsEvent.EngineAuthCompleted).active)
        assertEquals("ChatGPT ✓", wsAuthDone.engines.first().credentialHint)
    }

    @Test
    fun derivesUrlsCorrectly() {
        assertEquals(
            "wss://my-vm.tail12345.ts.net:8444/ws",
            HubApiClient.deriveWsUrl("https://my-vm.tail12345.ts.net:8444/", "")
        )
        assertEquals(
            "ws://192.168.1.10:8787/ws?token=abc%20def",
            HubApiClient.deriveWsUrl("http://192.168.1.10:8787", "abc def")
        )
    }
}
