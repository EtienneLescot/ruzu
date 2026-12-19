package com.agydots.dot.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

enum class WsConnectionState {
    CONNECTING,
    CONNECTED,
    DISCONNECTED
}

class HubWebSocketClient(
    private val api: HubApiClient,
    private val scope: CoroutineScope,
    private val onDisconnectDiagnostic: ((code: Int?, reason: String?) -> Unit)? = null
) {
    private val _events = MutableSharedFlow<WsEvent>(extraBufferCapacity = 128)
    val events: SharedFlow<WsEvent> = _events.asSharedFlow()

    private val _state = MutableStateFlow(WsConnectionState.DISCONNECTED)
    val state: StateFlow<WsConnectionState> = _state.asStateFlow()

    private var activeSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var shouldRun = false
    private var backoffMs = 1_000L

    fun start() {
        shouldRun = true
        if (activeSocket == null && reconnectJob?.isActive != true) {
            connectInternal()
        }
    }

    fun ensureConnected() {
        shouldRun = true
        if (_state.value == WsConnectionState.CONNECTED && activeSocket != null) return
        reconnectJob?.cancel()
        reconnectJob = null
        backoffMs = 1_000L
        if (activeSocket == null) {
            connectInternal()
        }
    }

    fun restart() {
        stopSocketOnly()
        backoffMs = 1_000L
        if (shouldRun) {
            connectInternal()
        }
    }

    fun stop() {
        shouldRun = false
        reconnectJob?.cancel()
        stopSocketOnly()
        _state.value = WsConnectionState.DISCONNECTED
    }

    private fun stopSocketOnly() {
        activeSocket?.close(1000, "reconnect")
        activeSocket = null
    }

    private fun connectInternal() {
        if (!shouldRun) return
        _state.value = WsConnectionState.CONNECTING
        val cfg = api.config
        val url = HubApiClient.deriveWsUrl(cfg.serverUrl, cfg.authToken)
        val reqBuilder = Request.Builder().url(url)
        if (cfg.authToken.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${cfg.authToken.trim()}")
        }

        val socket = api.httpClient.newWebSocket(reqBuilder.build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (activeSocket !== webSocket) return
                backoffMs = 1_000L
                _state.value = WsConnectionState.CONNECTED
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { parseWsEvent(text) }
                    .onSuccess { _events.tryEmit(it) }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (code != 1000 && code != 1001) {
                    onDisconnectDiagnostic?.invoke(code, reason.ifBlank { "closed($code)" })
                }
                handleDisconnect(webSocket)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onDisconnectDiagnostic?.invoke(response?.code, t.message ?: t::class.simpleName)
                handleDisconnect(webSocket)
            }
        })
        activeSocket = socket
    }

    private fun handleDisconnect(socket: WebSocket) {
        if (activeSocket !== socket) return
        activeSocket = null
        _state.value = WsConnectionState.DISCONNECTED
        if (!shouldRun) return
        scheduleReconnect()
    }

    private fun scheduleReconnect() {
        if (reconnectJob?.isActive == true) return
        val delayMs = backoffMs
        backoffMs = (backoffMs * 2).coerceAtMost(15_000L)
        reconnectJob = scope.launch {
            delay(delayMs)
            if (isActive && shouldRun) {
                connectInternal()
            }
        }
    }
}
