package com.agydots.dot.data

import com.agydots.dot.vault.ConnectedSiteRecord
import com.agydots.dot.vault.ConnectorView
import com.agydots.dot.vault.GpmExtensionConfig
import com.agydots.dot.vault.VaultApprovalRequest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

val hubJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

@Serializable
data class PushStatus(
    val apnsConfigured: Boolean = false,
    val fcmConfigured: Boolean = false
)

@Serializable
data class HealthResponse(
    val ok: Boolean = false,
    val serverName: String = "Ruzu",
    val acpReady: Boolean = false,
    val browserReady: Boolean = false,
    val authMode: String = "tailnet",
    val sessionId: String? = null,
    val push: PushStatus = PushStatus()
)

@Serializable
data class PairExchangeRequest(
    val bootstrapToken: String,
    val deviceName: String,
    val platform: String = "android",
    val devicePubkey: String? = null
)

@Serializable
data class PairExchangeResponse(
    val ok: Boolean = false,
    val serverName: String = "Ruzu",
    val authMode: String = "token",
    val deviceId: String = "",
    val deviceName: String = "",
    val deviceToken: String = "",
    val pushE2eKey: String = ""
)

@Serializable
data class ImageAttachment(
    val data: String,
    val mimeType: String
)

@Serializable
data class ToolEventRecord(
    val id: String,
    val name: String,
    val status: String,
    val url: String? = null
)

@Serializable
data class ChatMessage(
    val id: Long,
    @SerialName("thread_id") val threadId: String = "main",
    val role: String,
    val text: String,
    val images: List<ImageAttachment> = emptyList(),
    @SerialName("tool_events") val toolEvents: List<ToolEventRecord> = emptyList(),
    @SerialName("browser_url") val browserUrl: String? = null,
    @SerialName("takeover_requested") val takeoverRequested: Boolean = false,
    @SerialName("created_at") val createdAt: Long = 0L
)

@Serializable
data class MessagesResponse(
    val messages: List<ChatMessage> = emptyList()
)

@Serializable
data class SendMessageRequest(
    val text: String,
    val images: List<ImageAttachment> = emptyList()
)

@Serializable
data class SendMessageResponse(
    val userMessage: ChatMessage,
    val assistantMessage: ChatMessage
)

@Serializable
data class BrowserTab(
    val id: String,
    val title: String = "",
    val url: String = ""
)

@Serializable
data class BrowserTabsResponse(
    val tabs: List<BrowserTab> = emptyList()
)

@Serializable
data class RoutineRecord(
    val id: String,
    val name: String,
    val cron: String,
    val prompt: String,
    val enabled: Boolean = true,
    @SerialName("last_run_at") val lastRunAt: Long? = null,
    @SerialName("last_status") val lastStatus: String? = null,
    @SerialName("created_at") val createdAt: Long = 0L
)

@Serializable
data class RoutinesResponse(
    val routines: List<RoutineRecord> = emptyList()
)

@Serializable
data class CreateRoutineRequest(
    val name: String,
    val cron: String,
    val prompt: String,
    val enabled: Boolean = true
)

@Serializable
data class UpdateRoutineRequest(
    val name: String? = null,
    val cron: String? = null,
    val prompt: String? = null,
    val enabled: Boolean? = null
)

@Serializable
data class RoutineSingleResponse(
    val routine: RoutineRecord
)

@Serializable
data class PushTokenRequest(
    val token: String,
    val platform: String = "android"
)

sealed interface WsEvent {
    data class Ready(val acpReady: Boolean) : WsEvent
    data class ChatStart(val runId: String, val userMessage: ChatMessage?) : WsEvent
    data class ChatDelta(val runId: String, val delta: String) : WsEvent
    data class ChatThought(val runId: String, val delta: String) : WsEvent
    data class ChatTool(val runId: String, val tool: ToolEventRecord) : WsEvent
    data class ChatDone(val runId: String, val message: ChatMessage) : WsEvent
    data class ChatError(val runId: String, val error: String) : WsEvent
    data class RoutineDone(val message: ChatMessage, val routine: RoutineRecord?) : WsEvent
    data class VaultApprovalRequested(val approval: VaultApprovalRequest) : WsEvent
    data class VaultApprovalResolved(val approvalId: String, val status: String, val domain: String) : WsEvent
    data class GpmExtensionUpdated(val gpm: GpmExtensionConfig) : WsEvent
    data class ConnectionsUpdated(val sites: List<ConnectedSiteRecord>) : WsEvent
    data class ConnectorsUpdated(val connectors: List<ConnectorView>) : WsEvent
    data object ThreadReset : WsEvent
    data class Unknown(val type: String) : WsEvent
}

fun parseWsEvent(raw: String): WsEvent {
    val obj: JsonObject = hubJson.parseToJsonElement(raw).jsonObject
    val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return WsEvent.Unknown("")
    return when (type) {
        "ready" -> WsEvent.Ready(
            acpReady = obj["acpReady"]?.jsonPrimitive?.booleanOrNull ?: false
        )
        "chat:start" -> WsEvent.ChatStart(
            runId = obj["runId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            userMessage = obj["userMessage"]?.let { hubJson.decodeFromJsonElement<ChatMessage>(it) }
        )
        "chat:delta" -> WsEvent.ChatDelta(
            runId = obj["runId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            delta = obj["delta"]?.jsonPrimitive?.contentOrNull.orEmpty()
        )
        "chat:thought" -> WsEvent.ChatThought(
            runId = obj["runId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            delta = obj["delta"]?.jsonPrimitive?.contentOrNull.orEmpty()
        )
        "chat:tool" -> WsEvent.ChatTool(
            runId = obj["runId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            tool = hubJson.decodeFromJsonElement<ToolEventRecord>(obj.getValue("tool"))
        )
        "chat:done" -> WsEvent.ChatDone(
            runId = obj["runId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            message = hubJson.decodeFromJsonElement<ChatMessage>(obj.getValue("message"))
        )
        "chat:error" -> WsEvent.ChatError(
            runId = obj["runId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            error = obj["error"]?.jsonPrimitive?.contentOrNull ?: "Erreur inconnue"
        )
        "routine:done" -> WsEvent.RoutineDone(
            message = hubJson.decodeFromJsonElement<ChatMessage>(obj.getValue("message")),
            routine = obj["routine"]?.let { hubJson.decodeFromJsonElement<RoutineRecord>(it) }
        )
        "vault:approval_request" -> WsEvent.VaultApprovalRequested(
            approval = hubJson.decodeFromJsonElement<VaultApprovalRequest>(obj.getValue("approval"))
        )
        "vault:approval_resolved" -> WsEvent.VaultApprovalResolved(
            approvalId = obj["approvalId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            status = obj["status"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            domain = obj["domain"]?.jsonPrimitive?.contentOrNull.orEmpty()
        )
        "extensions:gpm_updated" -> WsEvent.GpmExtensionUpdated(
            gpm = hubJson.decodeFromJsonElement<GpmExtensionConfig>(obj.getValue("gpm"))
        )
        "connections:updated" -> WsEvent.ConnectionsUpdated(
            sites = hubJson.decodeFromJsonElement<List<ConnectedSiteRecord>>(obj.getValue("sites"))
        )
        "connectors:updated" -> WsEvent.ConnectorsUpdated(
            connectors = hubJson.decodeFromJsonElement<List<ConnectorView>>(obj.getValue("connectors"))
        )
        "thread:reset" -> WsEvent.ThreadReset
        else -> WsEvent.Unknown(type)
    }
}
