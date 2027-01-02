package com.agydots.dot.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class LoopbackOAuthRelayTest {

    @Test
    fun parsesAndValidatesLoopbackRedirectTargetsStrictly() {
        val codexAuthUrl =
            "https://auth.openai.com/oauth/authorize?response_type=code&client_id=app_1&redirect_uri=http%3A%2F%2Flocalhost%3A1455%2Fauth%2Fcallback&state=abc"
        val parsed = LoopbackOAuthRelay.parseLoopbackRedirectTarget(codexAuthUrl)
        assertNotNull(parsed)
        assertEquals("localhost", parsed?.host)
        assertEquals(1455, parsed?.port)
        assertEquals("/auth/callback", parsed?.path)

        val ipv4Url =
            "https://accounts.example.com/auth?redirect_uri=http%3A%2F%2F127.0.0.1%3A8455%2Fcallback"
        val parsedV4 = LoopbackOAuthRelay.parseLoopbackRedirectTarget(ipv4Url)
        assertEquals(LoopbackRedirectTarget("127.0.0.1", 8455, "/callback"), parsedV4)

        // Reject remote hosts, privileged ports, HTTPS redirect_uri, or missing redirect_uri
        assertNull(
            LoopbackOAuthRelay.parseLoopbackRedirectTarget(
                "https://auth.openai.com/oauth/authorize?redirect_uri=https%3A%2F%2Fevil.example.com%2Fauth%2Fcallback"
            )
        )
        assertNull(
            LoopbackOAuthRelay.parseLoopbackRedirectTarget(
                "https://auth.openai.com/oauth/authorize?redirect_uri=http%3A%2F%2Flocalhost%3A80%2Fauth%2Fcallback"
            )
        )
        assertNull(
            LoopbackOAuthRelay.parseLoopbackRedirectTarget(
                "https://auth.openai.com/oauth/authorize?redirect_uri=http%3A%2F%2F0.0.0.0%3A1455%2Fauth%2Fcallback"
            )
        )
        assertNull(LoopbackOAuthRelay.parseLoopbackRedirectTarget("https://auth.openai.com/oauth/authorize?client_id=1"))
    }

    @Test
    fun ignoresFaviconCapturesCallbackReturnsDeepLinkAndClosesCleanly() {
        val freePort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val target = LoopbackRedirectTarget(host = "localhost", port = freePort, path = "/auth/callback")

        val capturedUrl = AtomicReference<String?>(null)
        val latch = CountDownLatch(1)
        val relay = LoopbackOAuthRelay()

        val startResult = relay.start(
            target = target,
            timeoutMs = 15_000L,
            onCallbackCaptured = { url ->
                capturedUrl.set(url)
                latch.countDown()
            }
        )
        assertTrue("Relay should bind cleanly on free loopback port $freePort", startResult.isSuccess)
        assertTrue(relay.isRunning)

        try {
            // 1. /favicon.ico must return 404 and keep the relay listening
            val faviconResponse = sendRawHttpGet(freePort, "/favicon.ico")
            assertTrue("Expected 404 for favicon, got: $faviconResponse", faviconResponse.startsWith("HTTP/1.1 404"))
            assertNull(capturedUrl.get())
            assertTrue(relay.isRunning)

            // 2. Callback path missing code/error must return 400 and keep listening
            val invalidResponse = sendRawHttpGet(freePort, "/auth/callback?foo=bar")
            assertTrue("Expected 400 for missing code, got: $invalidResponse", invalidResponse.startsWith("HTTP/1.1 400"))
            assertNull(capturedUrl.get())
            assertTrue(relay.isRunning)

            // 3. Valid OAuth callback must return 200 OK with ruzu://engines?auth=relay and trigger capture
            val validResponse = sendRawHttpGet(freePort, "/auth/callback?code=code_xyz_99&state=st_abc_42")
            assertTrue("Expected 200 OK, got: $validResponse", validResponse.startsWith("HTTP/1.1 200 OK"))
            assertTrue("Expected ruzu://engines return link in HTML", validResponse.contains("ruzu://engines?auth=relay"))

            assertTrue("Callback should fire quickly", latch.await(5, TimeUnit.SECONDS))
            assertEquals(
                "http://localhost:$freePort/auth/callback?code=code_xyz_99&state=st_abc_42",
                capturedUrl.get()
            )
            assertFalse("Relay should stop right after capturing callback", relay.isRunning)

            // 4. Verify socket is cleanly closed so loopback port can be rebound immediately
            ServerSocket().use { rebind ->
                rebind.reuseAddress = true
                rebind.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), freePort))
            }
        } finally {
            relay.stop()
        }
    }

    @Test
    fun parsesEnginesAuthRelayDeepLinkWithoutResetFlagLoss() {
        val dest = DeepLinkRouter.parse("ruzu://engines?auth=relay")
        assertEquals(
            RuzuDestination.Settings(focusEngines = true, isAuthRelayReturn = true),
            dest
        )
        val regular = DeepLinkRouter.parse("ruzu://engines")
        assertEquals(
            RuzuDestination.Settings(focusEngines = true, isAuthRelayReturn = false),
            regular
        )
    }

    private fun sendRawHttpGet(port: Int, requestTarget: String): String {
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 4_000
            val req = "GET $requestTarget HTTP/1.1\r\nHost: localhost:$port\r\nConnection: close\r\n\r\n"
            socket.getOutputStream().write(req.toByteArray(StandardCharsets.US_ASCII))
            socket.getOutputStream().flush()
            return BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).readText()
        }
    }
}
