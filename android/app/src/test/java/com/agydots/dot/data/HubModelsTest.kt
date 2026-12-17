package com.agydots.dot.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        val delta = parseWsEvent("""{"type":"chat:delta","runId":"r1","delta":"Bonjour"}""")
        assertEquals(WsEvent.ChatDelta("r1", "Bonjour"), delta)

        val thought = parseWsEvent("""{"type":"chat:thought","runId":"r1","delta":"Analyse"}""")
        assertEquals(WsEvent.ChatThought("r1", "Analyse"), thought)

        val tool = parseWsEvent(
            """{"type":"chat:tool","runId":"r1","tool":{"id":"t1","name":"browser_navigate","status":"completed","url":"https://example.com"}}"""
        )
        assertTrue(tool is WsEvent.ChatTool)

        val done = parseWsEvent(
            """{"type":"chat:done","runId":"r1","message":{"id":42,"thread_id":"main","role":"assistant","text":"OK","browser_url":"https://example.com","takeover_requested":true,"created_at":123}}"""
        )
        assertTrue(done is WsEvent.ChatDone)
        assertTrue((done as WsEvent.ChatDone).message.takeoverRequested)

        val routineDone = parseWsEvent(
            """{"type":"routine:done","message":{"id":43,"thread_id":"main","role":"routine","text":"Brief prêt"},"routine":{"id":"rt1","name":"Matin","cron":"0 8 * * *","prompt":"Brief","enabled":true}}"""
        )
        assertTrue(routineDone is WsEvent.RoutineDone)

        assertEquals(WsEvent.ThreadReset, parseWsEvent("""{"type":"thread:reset"}"""))
    }

    @Test
    fun derivesUrlsCorrectly() {
        assertEquals(
            "wss://desktop-p9n59g5.tail7f967f.ts.net:8444/ws",
            HubApiClient.deriveWsUrl("https://desktop-p9n59g5.tail7f967f.ts.net:8444/", "")
        )
        assertEquals(
            "ws://192.168.1.10:8787/ws?token=abc%20def",
            HubApiClient.deriveWsUrl("http://192.168.1.10:8787", "abc def")
        )
    }
}
