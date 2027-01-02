package com.agydots.dot.data

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean

data class LoopbackRedirectTarget(
    val host: String,
    val port: Int,
    val path: String
)

/**
 * Ephemeral strictly-loopback HTTP relay (`127.0.0.1` + best-effort `::1`, NEVER `0.0.0.0`/`::`)
 * for native phone OAuth flows whose provider enforces a `http://localhost:<port>/auth/callback`
 * `redirect_uri` (such as OpenAI Codex CLI on port 1455).
 *
 * Captures the first callback GET request containing `code=` or `error=`, replies with a clean
 * `200 OK` HTML page that auto-returns to `ruzu://engines?auth=relay`, forwards the full callback
 * URL to [onCallbackCaptured], and immediately tears down all listening sockets.
 */
class LoopbackOAuthRelay {

    private val stopped = AtomicBoolean(false)
    private val captured = AtomicBoolean(false)
    private val socketsLock = Any()
    private val serverSockets = mutableListOf<ServerSocket>()
    private val workerThreads = mutableListOf<Thread>()

    val isRunning: Boolean
        get() = !stopped.get() && !captured.get()

    fun start(
        target: LoopbackRedirectTarget,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        onCallbackCaptured: (callbackUrl: String) -> Unit,
        onTimeout: () -> Unit = {}
    ): Result<Int> {
        if (target.port !in MIN_LOOPBACK_PORT..MAX_LOOPBACK_PORT) {
            return Result.failure(IllegalArgumentException("Port out of allowed loopback range: ${target.port}"))
        }
        if (stopped.get()) {
            return Result.failure(IllegalStateException("Relay already stopped"))
        }

        val ipv4Addr = InetAddress.getByName("127.0.0.1")
        val ipv4Socket = try {
            ServerSocket().apply {
                reuseAddress = true
                soTimeout = ACCEPT_POLL_MS
                bind(InetSocketAddress(ipv4Addr, target.port))
            }
        } catch (err: IOException) {
            return Result.failure(err)
        }

        // Best-effort IPv6 loopback (`::1`) so browsers resolving `localhost` to IPv6 also connect.
        // Never fall back to any wildcard address (`0.0.0.0` or `::`).
        val ipv6Socket: ServerSocket? = runCatching {
            val ipv6Addr = InetAddress.getByName("::1")
            ServerSocket().apply {
                reuseAddress = true
                soTimeout = ACCEPT_POLL_MS
                bind(InetSocketAddress(ipv6Addr, target.port))
            }
        }.getOrNull()

        synchronized(socketsLock) {
            if (stopped.get()) {
                runCatching { ipv4Socket.close() }
                runCatching { ipv6Socket?.close() }
                return Result.failure(IllegalStateException("Relay stopped during bind"))
            }
            serverSockets.add(ipv4Socket)
            if (ipv6Socket != null) {
                serverSockets.add(ipv6Socket)
            }
        }

        val deadlineMs = System.currentTimeMillis() + timeoutMs.coerceAtLeast(1_000L)
        val timeoutNotified = AtomicBoolean(false)

        fun spawnAcceptLoop(server: ServerSocket, label: String, trackTimeout: Boolean) {
            val thread = Thread({
                try {
                    while (!stopped.get() && !captured.get()) {
                        if (System.currentTimeMillis() >= deadlineMs) {
                            if (trackTimeout && timeoutNotified.compareAndSet(false, true) && !captured.get()) {
                                stop()
                                runCatching { onTimeout() }
                            }
                            break
                        }
                        val client = try {
                            server.accept()
                        } catch (_: SocketTimeoutException) {
                            continue
                        } catch (_: IOException) {
                            break
                        }
                        handleClient(client, target, onCallbackCaptured)
                    }
                } finally {
                    runCatching { server.close() }
                }
            }, "ruzu-oauth-relay-$label-${target.port}").apply {
                isDaemon = true
                start()
            }
            synchronized(socketsLock) {
                workerThreads.add(thread)
            }
        }

        spawnAcceptLoop(ipv4Socket, "v4", trackTimeout = true)
        if (ipv6Socket != null) {
            spawnAcceptLoop(ipv6Socket, "v6", trackTimeout = false)
        }

        return Result.success(target.port)
    }

    fun stop() {
        if (!stopped.compareAndSet(false, true)) return
        val toClose: List<ServerSocket>
        synchronized(socketsLock) {
            toClose = serverSockets.toList()
            serverSockets.clear()
            workerThreads.clear()
        }
        toClose.forEach { sock ->
            runCatching { sock.close() }
        }
    }

    private fun handleClient(
        client: Socket,
        target: LoopbackRedirectTarget,
        onCallbackCaptured: (String) -> Unit
    ) {
        try {
            client.soTimeout = CLIENT_READ_TIMEOUT_MS
            val requestLine = readHttpRequestLine(client) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) {
                writeHttpResponse(client, 400, "Bad Request", "text/plain; charset=utf-8", "Bad Request")
                return
            }
            val method = parts[0].uppercase()
            val rawTarget = parts[1]
            if (method != "GET") {
                writeHttpResponse(client, 405, "Method Not Allowed", "text/plain; charset=utf-8", "Method Not Allowed")
                return
            }

            val qIdx = rawTarget.indexOf('?')
            val reqPath = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
            val reqQuery = if (qIdx >= 0) rawTarget.substring(qIdx + 1) else ""

            if (reqPath.equals("/favicon.ico", ignoreCase = true) || !pathsMatch(reqPath, target.path)) {
                writeHttpResponse(client, 404, "Not Found", "text/plain; charset=utf-8", "Not Found")
                return
            }

            if (!hasOAuthCallbackParam(reqQuery)) {
                writeHttpResponse(
                    client,
                    400,
                    "Bad Request",
                    "text/plain; charset=utf-8",
                    "Missing OAuth code or error parameter"
                )
                return
            }

            if (!captured.compareAndSet(false, true)) {
                writeHttpResponse(client, 200, "OK", "text/html; charset=utf-8", SUCCESS_HTML)
                return
            }

            val normalizedHost = if (target.host == "127.0.0.1" || target.host == "localhost") {
                target.host
            } else {
                "localhost"
            }
            val fullCallbackUrl = "http://$normalizedHost:${target.port}$reqPath?$reqQuery"

            writeHttpResponse(client, 200, "OK", "text/html; charset=utf-8", SUCCESS_HTML)
            runCatching { client.close() }
            stop()
            runCatching { onCallbackCaptured(fullCallbackUrl) }
        } catch (_: IOException) {
            // Client closed early or timed out — stay resilient.
        } finally {
            runCatching { client.close() }
        }
    }

    private fun readHttpRequestLine(client: Socket): String? {
        val input = BufferedInputStream(client.getInputStream())
        val lineBuf = ByteArrayOutputStream(256)
        var totalRead = 0
        var firstLine: String? = null
        var prevWasCr = false
        var consecutiveNewlines = 0

        while (totalRead < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) break
            totalRead += 1

            if (firstLine == null) {
                if (b == '\n'.code) {
                    val bytes = lineBuf.toByteArray()
                    val len = if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) {
                        bytes.size - 1
                    } else {
                        bytes.size
                    }
                    firstLine = String(bytes, 0, len, StandardCharsets.UTF_8).trim()
                    if (firstLine.isEmpty()) return null
                    consecutiveNewlines = 1
                } else {
                    if (lineBuf.size() >= MAX_REQUEST_LINE_BYTES) return null
                    lineBuf.write(b)
                }
            } else {
                if (b == '\r'.code) {
                    prevWasCr = true
                } else if (b == '\n'.code) {
                    consecutiveNewlines += 1
                    prevWasCr = false
                    if (consecutiveNewlines >= 2) break
                } else {
                    consecutiveNewlines = 0
                    prevWasCr = false
                }
            }
        }
        return firstLine
    }

    private fun writeHttpResponse(
        client: Socket,
        statusCode: Int,
        statusText: String,
        contentType: String,
        body: String
    ) {
        val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 ").append(statusCode).append(' ').append(statusText).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            append("Cache-Control: no-store, no-cache\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }.toByteArray(StandardCharsets.US_ASCII)
        val out = client.getOutputStream()
        out.write(headers)
        out.write(bodyBytes)
        out.flush()
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 600_000L
        const val MIN_LOOPBACK_PORT = 1025
        const val MAX_LOOPBACK_PORT = 65535
        const val RETURN_DEEP_LINK = "ruzu://engines?auth=relay"

        private const val ACCEPT_POLL_MS = 400
        private const val CLIENT_READ_TIMEOUT_MS = 5_000
        private const val MAX_REQUEST_LINE_BYTES = 8 * 1024
        private const val MAX_HEADER_BYTES = 16 * 1024

        private val ALLOWED_LOOPBACK_HOSTS = setOf("localhost", "127.0.0.1", "::1", "[::1]")

        private val SUCCESS_HTML = """
            <!doctype html>
            <html lang="fr">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>Ruzu · Connexion réussie</title>
              <style>
                :root { color-scheme: light dark; }
                body {
                  margin: 0; min-height: 100vh; display: flex; align-items: center; justify-content: center;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                  background: #FBFBFA; color: #16442A; padding: 24px; box-sizing: border-box;
                }
                @media (prefers-color-scheme: dark) {
                  body { background: #101A12; color: #F5F2E9; }
                  .card { background: #17241A; border-color: rgba(245,242,233,0.14); }
                  .sub { color: rgba(245,242,233,0.72); }
                  .btn { background: #F5F2E9; color: #101A12; }
                }
                .card {
                  max-width: 380px; width: 100%; border-radius: 20px; padding: 28px 24px; text-align: center;
                  background: #FFFFFF; border: 1px solid rgba(22,68,42,0.14);
                  box-shadow: 0 12px 32px rgba(0,0,0,0.08);
                }
                .badge {
                  width: 52px; height: 52px; border-radius: 999px; margin: 0 auto 14px;
                  display: flex; align-items: center; justify-content: center;
                  background: rgba(22,163,74,0.14); color: #16A34A; font-size: 26px; font-weight: 700;
                }
                h1 { margin: 0 0 8px; font-size: 20px; font-weight: 600; }
                .sub { margin: 0 0 20px; font-size: 14px; line-height: 1.45; color: #4A6355; }
                .btn {
                  display: inline-block; width: 100%; box-sizing: border-box; text-decoration: none;
                  background: #16442A; color: #F5F2E9; font-weight: 600; font-size: 15px;
                  padding: 13px 18px; border-radius: 12px;
                }
              </style>
            </head>
            <body>
              <div class="card">
                <div class="badge">✓</div>
                <h1>Connexion transmise à Ruzu !</h1>
                <p class="sub">Retour automatique vers l’application en cours…<br/>Sign-in sent to Ruzu! Returning automatically…</p>
                <a class="btn" href="$RETURN_DEEP_LINK">Retourner dans Ruzu</a>
              </div>
              <script>
                setTimeout(function () {
                  window.location.href = "$RETURN_DEEP_LINK";
                }, 220);
              </script>
            </body>
            </html>
        """.trimIndent()

        /**
         * Extracts and strictly validates a loopback `redirect_uri` (`http://localhost:<port>/...`
         * or `http://127.0.0.1:<port>/...`, port `1025..65535`) from an OAuth authorization URL.
         */
        fun parseLoopbackRedirectTarget(authUrl: String?): LoopbackRedirectTarget? {
            val raw = authUrl?.trim().orEmpty()
            if (raw.isEmpty()) return null
            val outer = runCatching { URI(raw) }.getOrNull() ?: return null
            val rawQuery = outer.rawQuery.orEmpty()
            if (rawQuery.isBlank()) return null

            var redirectUriValue: String? = null
            for (part in rawQuery.split('&')) {
                val eq = part.indexOf('=')
                if (eq <= 0) continue
                val key = decodeComponent(part.substring(0, eq)).trim()
                if (key == "redirect_uri") {
                    redirectUriValue = decodeComponent(part.substring(eq + 1)).trim()
                    break
                }
            }
            if (redirectUriValue.isNullOrBlank()) return null

            val redirect = runCatching { URI(redirectUriValue) }.getOrNull() ?: return null
            if (!redirect.scheme.equals("http", ignoreCase = true)) return null
            val host = redirect.host?.lowercase()?.trim().orEmpty()
            if (host !in ALLOWED_LOOPBACK_HOSTS) return null
            val port = redirect.port
            if (port !in MIN_LOOPBACK_PORT..MAX_LOOPBACK_PORT) return null
            val path = redirect.rawPath?.takeIf { it.isNotBlank() && it.startsWith("/") } ?: "/"

            return LoopbackRedirectTarget(
                host = if (host == "[::1]") "::1" else host,
                port = port,
                path = path
            )
        }

        private fun pathsMatch(actualPath: String, expectedPath: String): Boolean {
            val a = actualPath.trimEnd('/').ifEmpty { "/" }
            val b = expectedPath.trimEnd('/').ifEmpty { "/" }
            return a == b
        }

        private fun hasOAuthCallbackParam(rawQuery: String): Boolean {
            if (rawQuery.isBlank()) return false
            for (part in rawQuery.split('&')) {
                val eq = part.indexOf('=')
                if (eq <= 0) continue
                val key = decodeComponent(part.substring(0, eq)).trim()
                val value = decodeComponent(part.substring(eq + 1)).trim()
                if ((key == "code" || key == "error") && value.isNotEmpty()) {
                    return true
                }
            }
            return false
        }

        private fun decodeComponent(value: String): String =
            runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
    }
}
