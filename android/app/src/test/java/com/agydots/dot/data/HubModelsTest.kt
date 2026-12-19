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
