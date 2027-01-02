package com.agydots.dot.data

import com.agydots.dot.ui.L10n
import com.agydots.dot.vault.ConnectedSiteRecord
import com.agydots.dot.vault.ConnectorView
import com.agydots.dot.vault.GpmExtensionConfig
import com.agydots.dot.vault.VaultApprovalRequest
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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
    val fcmConfigured: Boolean = false,
    val relayConfigured: Boolean = false,
    val webPushConfigured: Boolean = false,
    val registeredDevices: Int = 0,
    val webSubscriptions: Int = 0
)

@Serializable
data class PushTestSentCounts(
    val fcm: Int = 0,
    val apns: Int = 0,
    val web: Int = 0,
    val telegram: Int = 0,
    val webhook: Int = 0
) {
    val total: Int
        get() = fcm + apns + web + telegram + webhook
}

@Serializable
data class PushTestResponse(
    val ok: Boolean = true,
    val sent: PushTestSentCounts = PushTestSentCounts(),
    val relayConfigured: Boolean = false,
    val details: JsonElement? = null,
    val error: String? = null
) {
    fun detailsText(): String? = when (details) {
        is JsonPrimitive -> details.contentOrNull?.takeIf { it.isNotBlank() }
        is JsonArray -> details.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
            .joinToString(" · ")
            .takeIf { it.isNotBlank() }
        else -> null
    }
}

@Serializable
data class HealthResponse(
    val ok: Boolean = false,
    val serverName: String = "Ruzu",
    val serverVersion: String? = null,
    val acpReady: Boolean = false,
    val browserReady: Boolean = false,
    val authMode: String = "tailnet",
    val sessionId: String? = null,
    val push: PushStatus = PushStatus()
)

@Serializable
data class ClientDiagnosticRequest(
    val kind: String = "client_error",
    val name: String? = null,
    val tag: String? = null,
    val screen: String? = null,
    val threadId: String? = null,
    val source: String = "android",
    val appVersion: String? = null,
    val osVersion: String? = null,
    val statusCode: Int? = null,
    val durationMs: Long? = null,
    val message: String,
    val metadata: Map<String, String>? = null
)

@Serializable
data class ClientDiagnosticResponse(
    val ok: Boolean = false,
    val id: Long = 0L,
    val createdAt: Long = 0L,
    val error: String? = null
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
    val url: String? = null,
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
    val durationMs: Long? = null,
    val summary: String? = null
)

@Serializable
data class ArtifactRecord(
    val id: String,
    val threadId: String = "main",
    val title: String = "",
    val filename: String,
    val mimeType: String = "application/octet-stream",
    val sizeBytes: Long = 0L,
    val downloadUrl: String = "",
    val createdAt: Long = 0L
)

@Serializable
data class ArtifactsResponse(
    val artifacts: List<ArtifactRecord> = emptyList()
)

@Serializable
data class ArtifactMutationResponse(
    val ok: Boolean = true,
    val artifacts: List<ArtifactRecord> = emptyList()
)

@Serializable
data class RichBlockMetric(
    val label: String = "",
    val value: String = "",
    val delta: String? = null,
    val tone: String = "neutral"
)

@Serializable
data class RichBlockChartPoint(
    val label: String = "",
    val value: Double = 0.0,
    val color: String = "positive"
)

@Serializable
data class RichBlockCardItem(
    val label: String = "",
    val value: String? = null,
    val detail: String? = null,
    val badge: String? = null,
    val checked: Boolean? = null
)

@Serializable
data class RichBlock(
    val id: String = "",
    val kind: String = "card",
    val title: String? = null,
    val subtitle: String? = null,
    val badge: String? = null,
    val caption: String? = null,
    val imageUrl: String? = null,
    val mimeType: String? = null,
    val artifactId: String? = null,
    val metrics: List<RichBlockMetric> = emptyList(),
    val headers: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList(),
    val chartType: String = "bar",
    val unit: String? = null,
    val series: List<RichBlockChartPoint> = emptyList(),
    val items: List<RichBlockCardItem> = emptyList(),
    val actionLabel: String? = null,
    val actionUrl: String? = null,
    val openBrowser: Boolean = false,
    val html: String? = null,
    val height: Int? = null,
    val createdAt: Long = 0L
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
    @SerialName("client_message_id") val clientMessageId: String? = null,
    @SerialName("delivery_status") val deliveryStatus: String? = null,
    @SerialName("created_at") val createdAt: Long = 0L,
    val artifacts: List<ArtifactRecord> = emptyList(),
    @SerialName("rich_blocks") val richBlocks: List<RichBlock> = emptyList()
)

@Serializable
data class ActiveRunSnapshot(
    val runId: String = "",
    val threadId: String = "main",
    val startedAt: Long = 0L,
    val text: String = "",
    val thought: String = "",
    val tools: List<ToolEventRecord> = emptyList()
)

@Serializable
data class QueuedMessageItem(
    val id: String,
    val threadId: String = "main",
    val messageId: Long = 0L,
    val clientMessageId: String? = null,
    val text: String = "",
    val status: String = "queued",
    val position: Int = 1,
    val createdAt: Long = 0L
)

@Serializable
data class MessagesResponse(
    val messages: List<ChatMessage> = emptyList(),
    val threadId: String = "main",
    val hasMore: Boolean = false,
    val nextBeforeId: Long? = null,
    val activeRun: ActiveRunSnapshot? = null,
    val queuedMessages: List<QueuedMessageItem> = emptyList(),
    val steeringCapability: String = "none"
)

@Serializable
data class SendMessageRequest(
    val text: String,
    val images: List<ImageAttachment> = emptyList(),
    val threadId: String = "main",
    val clientMessageId: String? = null,
    val async: Boolean = false
)

@Serializable
data class AcceptMessageResponse(
    val accepted: Boolean = true,
    val delivery: String = "started",
    val runId: String? = null,
    val userMessage: ChatMessage,
    val assistantMessage: ChatMessage? = null,
    val queueId: String? = null,
    val queuePosition: Int? = null,
    val steeringCapability: String = "none",
    val deduplicated: Boolean = false
)

@Serializable
data class TakeoverDoneRequest(
    val threadId: String = "main"
)

@Serializable
data class SendMessageResponse(
    val userMessage: ChatMessage,
    val assistantMessage: ChatMessage
)

@Serializable
data class ThreadRecord(
    val id: String,
    val title: String,
    val kind: String = "chat",
    val status: String = "active",
    val goalSummary: String = "",
    val pinned: Boolean = false,
    val messageCount: Int = 0,
    val lastMessagePreview: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

@Serializable
data class ThreadsResponse(
    val threads: List<ThreadRecord> = emptyList()
)

@Serializable
data class CreateThreadRequest(
    val title: String,
    val kind: String = "chat",
    val goalSummary: String = ""
)

@Serializable
data class PatchThreadRequest(
    val title: String? = null,
    val status: String? = null,
    val goalSummary: String? = null,
    val pinned: Boolean? = null
)

@Serializable
data class ThreadMutationResponse(
    val ok: Boolean = true,
    val thread: ThreadRecord? = null,
    val threads: List<ThreadRecord> = emptyList()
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
    val cron: String = "",
    val prompt: String,
    val enabled: Boolean = true,
    val kind: String = "recurring",
    @SerialName("run_at") val runAt: Long? = null,
    @SerialName("notify_only_if_relevant") val notifyOnlyIfRelevant: Boolean = false,
    @SerialName("thread_id") val threadId: String = "main",
    @SerialName("last_run_at") val lastRunAt: Long? = null,
    @SerialName("last_status") val lastStatus: String? = null,
    @SerialName("created_at") val createdAt: Long = 0L
)

@Serializable
data class RoutinePreset(
    val id: String,
    val name: String,
    val description: String = "",
    val kind: String = "watcher",
    val cron: String = "",
    val notifyOnlyIfRelevant: Boolean = false,
    val prompt: String = "",
    val icon: String = "notifications"
)

@Serializable
data class RoutinePresetsResponse(
    val presets: List<RoutinePreset> = emptyList()
)

@Serializable
data class RoutinesResponse(
    val routines: List<RoutineRecord> = emptyList()
)

@Serializable
data class CreateRoutineRequest(
    val name: String,
    val cron: String = "",
    val prompt: String,
    val enabled: Boolean = true,
    val kind: String = "recurring",
    @SerialName("run_at") val runAt: Long? = null,
    @SerialName("notify_only_if_relevant") val notifyOnlyIfRelevant: Boolean = false,
    @SerialName("thread_id") val threadId: String = "main"
)

@Serializable
data class UpdateRoutineRequest(
    val name: String? = null,
    val cron: String? = null,
    val prompt: String? = null,
    val enabled: Boolean? = null,
    val kind: String? = null,
    @SerialName("run_at") val runAt: Long? = null,
    @SerialName("notify_only_if_relevant") val notifyOnlyIfRelevant: Boolean? = null,
    @SerialName("thread_id") val threadId: String? = null
)

@Serializable
data class RoutineSingleResponse(
    val routine: RoutineRecord
)

@Serializable
data class AcpEngineInfo(
    val id: String,
    val name: String,
    val command: String = "",
    val installed: Boolean = false,
    val description: String = "",
    val installable: Boolean = false,
    val installing: Boolean = false,
    val packageName: String? = null,
    val envKeyName: String? = null,
    val hasCredentials: Boolean = false,
    val credentialHint: String? = null,
    val authMethod: String = "none",
    val supportsOAuth: Boolean = false,
    val oauthLabel: String? = null
)

@Serializable
data class EnginesResponse(
    val ok: Boolean = true,
    val code: String? = null,
    val engineId: String? = null,
    val active: String = "",
    val engines: List<AcpEngineInfo> = emptyList(),
    val engine: AcpEngineInfo? = null,
    val hasCredentials: Boolean? = null,
    val credentialHint: String? = null,
    val envKeyName: String? = null,
    val message: String? = null,
    val error: String? = null
)

@Serializable
data class SetActiveEngineRequest(
    val id: String,
    val force: Boolean = false
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class EngineCredentialsRequest(
    val apiKey: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val activate: Boolean = true
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class EngineAuthStartRequest(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val openInBrowser: Boolean = false
)

@Serializable
data class EngineAuthStartResponse(
    val ok: Boolean = false,
    val sessionId: String? = null,
    val engineId: String? = null,
    val authUrl: String? = null,
    val openedInBrowser: Boolean = false,
    val browserAvailable: Boolean = false,
    val status: String = "pending",
    val instructions: String? = null,
    val error: String? = null
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class EngineAuthCompleteRequest(
    val sessionId: String,
    val callbackUrlOrCode: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val activate: Boolean = true
)

@Serializable
data class EngineAuthCompleteResponse(
    val ok: Boolean = false,
    val active: String? = null,
    val engine: AcpEngineInfo? = null,
    val engines: List<AcpEngineInfo> = emptyList(),
    val error: String? = null
)

@Serializable
data class EngineAuthStatusResponse(
    val ok: Boolean = false,
    val sessionId: String? = null,
    val engineId: String? = null,
    val status: String = "pending",
    val error: String? = null,
    val active: String? = null,
    val engine: AcpEngineInfo? = null,
    val engines: List<AcpEngineInfo> = emptyList()
)

@Serializable
data class EngineAuthCancelRequest(
    val sessionId: String? = null
)

data class EngineAuthRequiredNotice(
    val engineId: String,
    val engineName: String,
    val supportsOAuth: Boolean = false,
    val oauthLabel: String? = null,
    val envKeyName: String? = null
)

data class EngineAuthSessionUi(
    val engineId: String,
    val sessionId: String? = null,
    val authUrl: String? = null,
    val openedInBrowser: Boolean = false,
    val browserAvailable: Boolean = true,
    val instructions: String? = null,
    val status: String = "idle",
    val error: String? = null,
    val loopbackRelayActive: Boolean = false,
    val loopbackRelayPort: Int? = null,
    val loopbackRelayError: String? = null
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class PushTokenRequest(
    val token: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val platform: String = "android",
    val deviceId: String? = null
)

@Serializable
data class ExternalChannelView(
    val id: String,
    val kind: String,
    val displayName: String,
    val enabled: Boolean = true,
    val connected: Boolean = false,
    val botUsername: String? = null,
    val pairedChatsCount: Int = 0,
    val ownerLinked: Boolean = false,
    val ownerLabel: String? = null,
    val pairingCode: String? = null,
    val pairingExpiresAt: Long? = null,
    val webhookUrl: String? = null,
    val inboundPath: String? = null,
    val hasSecret: Boolean = false,
    val forwardWatchers: Boolean = true,
    val forwardSentinel: Boolean = true,
    val lastActivityAt: Long? = null,
    val lastError: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    val isOwnerPaired: Boolean
        get() = ownerLinked || pairedChatsCount > 0
}

@Serializable
data class ChannelsListResponse(
    val channels: List<ExternalChannelView> = emptyList()
)

@Serializable
data class TelegramSetupRequest(
    val botToken: String,
    val displayName: String? = null,
    val forwardWatchers: Boolean = true,
    val forwardSentinel: Boolean = true
)

@Serializable
data class TelegramSetupResponse(
    val ok: Boolean = true,
    val channel: ExternalChannelView? = null,
    val pairingCode: String? = null,
    val pairingExpiresAt: Long? = null,
    val channels: List<ExternalChannelView> = emptyList(),
    val error: String? = null
)

@Serializable
data class WebhookSetupRequest(
    val displayName: String,
    val webhookUrl: String,
    val secret: String? = null,
    val forwardWatchers: Boolean = true,
    val forwardSentinel: Boolean = true
)

@Serializable
data class WebhookSetupResponse(
    val ok: Boolean = true,
    val channel: ExternalChannelView? = null,
    val signingSecret: String? = null,
    val inboundPath: String? = null,
    val channels: List<ExternalChannelView> = emptyList(),
    val error: String? = null
)

@Serializable
data class ChannelPatchRequest(
    val enabled: Boolean? = null,
    val forwardWatchers: Boolean? = null,
    val forwardSentinel: Boolean? = null
)

@Serializable
data class ChannelMutationResponse(
    val ok: Boolean = true,
    val channel: ExternalChannelView? = null,
    val channels: List<ExternalChannelView> = emptyList(),
    val error: String? = null
)

@Serializable
data class MemoryRecord(
    val id: String,
    val category: String = "fact",
    val content: String,
    val source: String = "agent",
    val pinned: Boolean = false,
    val confidence: Double = 1.0,
    val lastAccessedAt: Long? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

@Serializable
data class MemoriesResponse(
    val memories: List<MemoryRecord> = emptyList(),
    val total: Int = 0
)

@Serializable
data class CreateMemoryRequest(
    val content: String,
    val category: String = "fact"
)

@Serializable
data class UpdateMemoryRequest(
    val content: String? = null,
    val category: String? = null,
    val pinned: Boolean? = null
)

@Serializable
data class ConsolidateMemoriesResponse(
    val ok: Boolean = true,
    val mergedCount: Int = 0,
    val removedIds: List<String> = emptyList(),
    val memories: List<MemoryRecord> = emptyList()
)

@Serializable
data class UserProfile(
    val displayName: String = "",
    val tone: String = "",
    val language: String = "fr",
    val timezone: String = "Europe/Paris",
    val emailSignature: String = "",
    val workContext: String = "",
    val preferencesSummary: String = "",
    val updatedAt: Long = 0L
)

@Serializable
data class ProfileResponse(
    val ok: Boolean = true,
    val profile: UserProfile = UserProfile()
)

@Serializable
data class UpdateProfileRequest(
    val displayName: String? = null,
    val tone: String? = null,
    val language: String? = null,
    val timezone: String? = null,
    val emailSignature: String? = null,
    val workContext: String? = null,
    val preferencesSummary: String? = null
)

@Serializable
data class CrossThreadSearchHit(
    val messageId: Long = 0L,
    val threadId: String = "main",
    val threadTitle: String = "",
    val role: String = "assistant",
    val snippet: String = "",
    val createdAt: Long = 0L
)

@Serializable
data class CrossThreadSearchResponse(
    val results: List<CrossThreadSearchHit> = emptyList()
)

@Serializable
data class MemoryMutationResponse(
    val ok: Boolean = false,
    val memory: MemoryRecord? = null,
    val memories: List<MemoryRecord> = emptyList()
)

@Serializable
data class ActivityLogRecord(
    val id: Long,
    val category: String = "connector",
    val toolName: String = "",
    val title: String,
    val detail: String = "",
    val status: String = "ok",
    val createdAt: Long = 0L,
    val threadId: String? = null,
    val engineId: String? = null,
    val durationMs: Long? = null
)

@Serializable
data class ActivityLogResponse(
    val items: List<ActivityLogRecord> = emptyList(),
    val total: Int = 0
)

@Serializable
data class SentinelSessionView(
    val connectorId: String,
    val displayName: String = "",
    val expiresAt: Long = 0L,
    val remainingSeconds: Int = 0
)

@Serializable
data class SentinelSessionsResponse(
    val sessions: List<SentinelSessionView> = emptyList()
)

@Serializable
data class SentinelRevokeResponse(
    val ok: Boolean = true,
    val sessions: List<SentinelSessionView> = emptyList()
)

@Serializable
data class QuietHoursConfig(
    val enabled: Boolean = false,
    val startHour: Int = 22,
    val startMinute: Int = 30,
    val endHour: Int = 7,
    val endMinute: Int = 30,
    val timezone: String = "Europe/Paris",
    val allowSentinelUrgent: Boolean = true,
    val digestPendingCount: Int = 0
)

@Serializable
data class NotificationPrefsResponse(
    val ok: Boolean = true,
    val preferences: QuietHoursConfig = QuietHoursConfig()
)

@Serializable
data class UpdateNotificationPrefsRequest(
    val enabled: Boolean? = null,
    val startHour: Int? = null,
    val startMinute: Int? = null,
    val endHour: Int? = null,
    val endMinute: Int? = null,
    val timezone: String? = null,
    val allowSentinelUrgent: Boolean? = null
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class RoutineRunRecord(
    val id: Long = 0L,
    @JsonNames("routine_id") val routineId: String = "",
    val status: String = "ok",
    val suppressed: Boolean = false,
    val summary: String = "",
    @JsonNames("duration_ms") val durationMs: Long? = null,
    @JsonNames("created_at") val createdAt: Long = 0L
)

@Serializable
data class RoutineRunStats(
    val total: Int = 0,
    val alerts: Int = 0,
    val silent: Int = 0
)

@Serializable
data class RoutineRunsResponse(
    val runs: List<RoutineRunRecord> = emptyList(),
    val stats: RoutineRunStats = RoutineRunStats()
)

@Serializable
data class SnoozeRoutineRequest(
    val minutes: Int? = null,
    val untilTomorrowMorning: Boolean? = null
)

@Serializable
data class SnoozeRoutineResponse(
    val ok: Boolean = true,
    val routine: RoutineRecord? = null,
    val routines: List<RoutineRecord> = emptyList()
)

sealed interface WsEvent {
    data class Ready(val acpReady: Boolean, val steeringCapability: String = "none") : WsEvent
    data class ChatUserMessage(val message: ChatMessage, val threadId: String = "main") : WsEvent
    data class ChatDelivery(
        val messageId: Long?,
        val clientMessageId: String?,
        val delivery: String,
        val queueId: String? = null,
        val queuePosition: Int? = null,
        val runId: String? = null,
        val threadId: String = "main"
    ) : WsEvent
    data class ChatQueueUpdated(val items: List<QueuedMessageItem>, val threadId: String = "main") : WsEvent
    data class ChatCancelled(val runId: String, val threadId: String = "main") : WsEvent
    data class ChatStart(val runId: String, val userMessage: ChatMessage?, val threadId: String = "main") : WsEvent
    data class ChatDelta(val runId: String, val delta: String, val threadId: String = "main") : WsEvent
    data class ChatThought(val runId: String, val delta: String, val threadId: String = "main") : WsEvent
    data class ChatTool(val runId: String, val tool: ToolEventRecord, val threadId: String = "main") : WsEvent
    data class ChatVisual(val block: RichBlock, val threadId: String = "main") : WsEvent
    data class ChatDone(val runId: String, val message: ChatMessage, val threadId: String = "main") : WsEvent
    data class ChatError(val runId: String, val error: String, val threadId: String = "main") : WsEvent
    data class RoutineDone(val message: ChatMessage, val routine: RoutineRecord?) : WsEvent
    data class VaultApprovalRequested(val approval: VaultApprovalRequest) : WsEvent
    data class VaultApprovalResolved(val approvalId: String, val status: String, val domain: String) : WsEvent
    data class GpmExtensionUpdated(val gpm: GpmExtensionConfig) : WsEvent
    data class ConnectionsUpdated(val sites: List<ConnectedSiteRecord>) : WsEvent
    data class ConnectorsUpdated(val connectors: List<ConnectorView>) : WsEvent
    data class ChannelsUpdated(val channels: List<ExternalChannelView>) : WsEvent
    data class MemoriesUpdated(val memories: List<MemoryRecord>) : WsEvent
    data class ProfileUpdated(val profile: UserProfile) : WsEvent
    data class SentinelSessionsUpdated(val sessions: List<SentinelSessionView>) : WsEvent
    data class NotificationPrefsUpdated(val preferences: QuietHoursConfig) : WsEvent
    data class RoutinesUpdated(val routines: List<RoutineRecord>) : WsEvent
    data class ActivityUpdated(val items: List<ActivityLogRecord>) : WsEvent
    data class ThreadsUpdated(val threads: List<ThreadRecord>) : WsEvent
    data class ArtifactsUpdated(val artifacts: List<ArtifactRecord>) : WsEvent
    data class EnginesUpdated(val active: String, val engines: List<AcpEngineInfo>) : WsEvent
    data class EngineAuthRequired(
        val engineId: String,
        val engineName: String,
        val supportsOAuth: Boolean = false,
        val oauthLabel: String? = null,
        val envKeyName: String? = null
    ) : WsEvent
    data class EngineAuthCompleted(
        val engineId: String,
        val active: String = "",
        val engines: List<AcpEngineInfo> = emptyList()
    ) : WsEvent
    data class ThreadReset(val threadId: String = "main") : WsEvent
    data class Unknown(val type: String) : WsEvent
}

fun parseWsEvent(raw: String): WsEvent {
    val obj: JsonObject = hubJson.parseToJsonElement(raw).jsonObject
    val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return WsEvent.Unknown("")
    val threadIdField = obj["threadId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    return when (type) {
        "ready" -> WsEvent.Ready(
            acpReady = obj["acpReady"]?.jsonPrimitive?.booleanOrNull ?: false,
            steeringCapability = obj["steeringCapability"]?.jsonPrimitive?.contentOrNull ?: "none"
        )
        "chat:user_message" -> {
            val msg = hubJson.decodeFromJsonElement<ChatMessage>(obj.getValue("message"))
            WsEvent.ChatUserMessage(
                message = msg,
                threadId = threadIdField ?: msg.threadId.takeIf { it.isNotBlank() } ?: "main"
            )
        }
        "chat:delivery" -> WsEvent.ChatDelivery(
            messageId = obj["messageId"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
            clientMessageId = obj["clientMessageId"]?.jsonPrimitive?.contentOrNull,
            delivery = obj["delivery"]?.jsonPrimitive?.contentOrNull ?: "sent",
            queueId = obj["queueId"]?.jsonPrimitive?.contentOrNull,
            queuePosition = obj["queuePosition"]?.jsonPrimitive?.contentOrNull?.toIntOrNull(),
            runId = obj["runId"]?.jsonPrimitive?.contentOrNull,
            threadId = threadIdField ?: "main"
        )
        "chat:queue_updated" -> WsEvent.ChatQueueUpdated(
            items = obj["items"]?.let { hubJson.decodeFromJsonElement<List<QueuedMessageItem>>(it) } ?: emptyList(),
            threadId = threadIdField ?: "main"
        )
        "chat:cancelled" -> WsEvent.ChatCancelled(
            runId = obj["runId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            threadId = threadIdField ?: "main"
        )
        "chat:start" -> {
            val userMsg = obj["userMessage"]?.let { hubJson.decodeFromJsonElement<ChatMessage>(it) }
            WsEvent.ChatStart(
                runId = obj["runId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                userMessage = userMsg,
                threadId = threadIdField ?: userMsg?.threadId?.takeIf { it.isNotBlank() } ?: "main"
            )
        }
        "chat:delta" -> WsEvent.ChatDelta(
            runId = obj["runId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            delta = obj["delta"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            threadId = threadIdField ?: "main"
        )
        "chat:thought" -> WsEvent.ChatThought(
            runId = obj["runId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            delta = obj["delta"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            threadId = threadIdField ?: "main"
        )
        "chat:tool" -> WsEvent.ChatTool(
            runId = obj["runId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            tool = hubJson.decodeFromJsonElement<ToolEventRecord>(obj.getValue("tool")),
            threadId = threadIdField ?: "main"
        )
        "chat:visual" -> WsEvent.ChatVisual(
            block = hubJson.decodeFromJsonElement<RichBlock>(obj.getValue("block")),
            threadId = threadIdField ?: "main"
        )
        "chat:done" -> {
            val msg = hubJson.decodeFromJsonElement<ChatMessage>(obj.getValue("message"))
            WsEvent.ChatDone(
                runId = obj["runId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                message = msg,
                threadId = threadIdField ?: msg.threadId.takeIf { it.isNotBlank() } ?: "main"
            )
        }
        "chat:error" -> WsEvent.ChatError(
            runId = obj["runId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            error = obj["error"]?.jsonPrimitive?.contentOrNull ?: L10n.tr("Erreur inconnue", "Unknown error"),
            threadId = threadIdField ?: "main"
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
        "channels:updated" -> WsEvent.ChannelsUpdated(
            channels = hubJson.decodeFromJsonElement<List<ExternalChannelView>>(obj.getValue("channels"))
        )
        "memories:updated" -> WsEvent.MemoriesUpdated(
            memories = hubJson.decodeFromJsonElement<List<MemoryRecord>>(obj.getValue("memories"))
        )
        "profile:updated" -> WsEvent.ProfileUpdated(
            profile = hubJson.decodeFromJsonElement<UserProfile>(obj.getValue("profile"))
        )
        "sentinel:sessions" -> WsEvent.SentinelSessionsUpdated(
            sessions = hubJson.decodeFromJsonElement<List<SentinelSessionView>>(obj.getValue("sessions"))
        )
        "notifications:prefs_updated" -> WsEvent.NotificationPrefsUpdated(
            preferences = hubJson.decodeFromJsonElement<QuietHoursConfig>(obj.getValue("preferences"))
        )
        "routines:updated" -> WsEvent.RoutinesUpdated(
            routines = hubJson.decodeFromJsonElement<List<RoutineRecord>>(obj.getValue("routines"))
        )
        "activity:updated" -> WsEvent.ActivityUpdated(
            items = hubJson.decodeFromJsonElement<List<ActivityLogRecord>>(obj.getValue("items"))
        )
        "threads:updated" -> WsEvent.ThreadsUpdated(
            threads = hubJson.decodeFromJsonElement<List<ThreadRecord>>(obj.getValue("threads"))
        )
        "artifacts:updated" -> WsEvent.ArtifactsUpdated(
            artifacts = hubJson.decodeFromJsonElement<List<ArtifactRecord>>(obj.getValue("artifacts"))
        )
        "engines:updated" -> WsEvent.EnginesUpdated(
            active = obj["active"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            engines = hubJson.decodeFromJsonElement<List<AcpEngineInfo>>(obj.getValue("engines"))
        )
        "engine:auth_required" -> WsEvent.EngineAuthRequired(
            engineId = obj["engineId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            engineName = obj["engineName"]?.jsonPrimitive?.contentOrNull
                ?: obj["engineId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            supportsOAuth = obj["supportsOAuth"]?.jsonPrimitive?.booleanOrNull ?: false,
            oauthLabel = obj["oauthLabel"]?.jsonPrimitive?.contentOrNull,
            envKeyName = obj["envKeyName"]?.jsonPrimitive?.contentOrNull
        )
        "engine:auth_completed" -> WsEvent.EngineAuthCompleted(
            engineId = obj["engineId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            active = obj["active"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            engines = obj["engines"]?.let { hubJson.decodeFromJsonElement<List<AcpEngineInfo>>(it) } ?: emptyList()
        )
        "thread:reset" -> WsEvent.ThreadReset(threadId = threadIdField ?: "main")
        else -> WsEvent.Unknown(type)
    }
}
