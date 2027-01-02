package com.agydots.dot.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.agydots.dot.BuildConfig
import com.agydots.dot.data.AcpEngineInfo
import com.agydots.dot.data.ActivityLogRecord
import com.agydots.dot.data.ArtifactRecord
import com.agydots.dot.data.BrowserScreenshotResult
import com.agydots.dot.data.BrowserTab
import com.agydots.dot.data.ChannelPatchRequest
import com.agydots.dot.data.ChatMessage
import com.agydots.dot.data.ClientDiagnosticRequest
import com.agydots.dot.data.CrossThreadSearchHit
import com.agydots.dot.data.EngineAuthRequiredNotice
import com.agydots.dot.data.EngineAuthSessionUi
import com.agydots.dot.data.EngineAuthStatusResponse
import com.agydots.dot.data.ExternalChannelView
import com.agydots.dot.data.HealthResponse
import com.agydots.dot.data.HubApiClient
import com.agydots.dot.data.HubConfig
import com.agydots.dot.data.HubConfigStore
import com.agydots.dot.data.HubWebSocketClient
import com.agydots.dot.data.ImageAttachment
import com.agydots.dot.data.LocalMessageCache
import com.agydots.dot.data.LoopbackOAuthRelay
import com.agydots.dot.data.MemoryRecord
import com.agydots.dot.data.MessagesResponse
import com.agydots.dot.data.PairingUriParser
import com.agydots.dot.data.PatchThreadRequest
import com.agydots.dot.data.QueuedMessageItem
import com.agydots.dot.data.QuietHoursConfig
import com.agydots.dot.data.RichBlock
import com.agydots.dot.data.RoutinePreset
import com.agydots.dot.data.RoutineRecord
import com.agydots.dot.data.RoutineRunRecord
import com.agydots.dot.data.RoutineRunStats
import com.agydots.dot.data.RoutineRunsResponse
import com.agydots.dot.data.RuzuDestination
import com.agydots.dot.data.SentinelSessionView
import com.agydots.dot.data.TelegramSetupRequest
import com.agydots.dot.data.ThreadRecord
import com.agydots.dot.data.ToolEventRecord
import com.agydots.dot.data.UpdateMemoryRequest
import com.agydots.dot.data.UpdateNotificationPrefsRequest
import com.agydots.dot.data.UpdateProfileRequest
import com.agydots.dot.data.UpdateRoutineRequest
import com.agydots.dot.data.UserProfile
import com.agydots.dot.data.WebhookSetupRequest
import com.agydots.dot.data.WsConnectionState
import com.agydots.dot.data.WsEvent
import com.agydots.dot.data.hubJson
import kotlinx.serialization.encodeToString
import com.agydots.dot.notifications.DotNotifications
import com.agydots.dot.vault.ActiveTabInfo
import com.agydots.dot.vault.CapturedMobileSession
import com.agydots.dot.vault.ConnectedSiteRecord
import com.agydots.dot.vault.ConnectorView
import com.agydots.dot.vault.EmailImapConfigRequest
import com.agydots.dot.vault.EmailPreset
import com.agydots.dot.vault.GatewayOverviewResponse
import com.agydots.dot.vault.GpmExtensionConfig
import com.agydots.dot.vault.GpmExtensionPatchRequest
import com.agydots.dot.vault.McpOAuthStartRequest
import com.agydots.dot.vault.RemoteMcpConfigRequest
import com.agydots.dot.vault.RemoteMcpPreset
import com.agydots.dot.vault.VaultApprovalRequest
import com.agydots.dot.vault.VaultChoiceOption
import com.agydots.dot.vault.VaultCrypto
import com.agydots.dot.vault.VaultPreviewField
import com.agydots.dot.vault.VaultSecretPayload
import com.agydots.dot.vault.maskVaultUsername
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

data class PendingArtifactShare(
    val file: File,
    val mimeType: String,
    val title: String
)

data class DotUiState(
    val config: HubConfig,
    val wsState: WsConnectionState = WsConnectionState.DISCONNECTED,
    val health: HealthResponse? = null,
    val activeThreadId: String = "main",
    val threads: List<ThreadRecord> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val hasLoadedMessages: Boolean = false,
    val hasMoreMessages: Boolean = false,
    val oldestLoadedMessageId: Long? = null,
    val isLoadingOlderMessages: Boolean = false,
    val streamingRunId: String? = null,
    val streamingText: String = "",
    val streamingThought: String = "",
    val streamingTools: List<ToolEventRecord> = emptyList(),
    val streamingRichBlocks: List<RichBlock> = emptyList(),
    val pendingImages: List<ImageAttachment> = emptyList(),
    val browserTabs: List<BrowserTab> = emptyList(),
    val routines: List<RoutineRecord> = emptyList(),
    val routinePresets: List<RoutinePreset> = emptyList(),
    val routineRunsById: Map<String, RoutineRunsResponse> = emptyMap(),
    val loadingRoutineRunsId: String? = null,
    val quietHours: QuietHoursConfig = QuietHoursConfig(),
    val isSavingQuietHours: Boolean = false,
    val quietHoursStatusMessage: String? = null,
    val memories: List<MemoryRecord> = emptyList(),
    val userProfile: UserProfile = UserProfile(),
    val isSavingProfile: Boolean = false,
    val profileStatusMessage: String? = null,
    val isConsolidatingMemories: Boolean = false,
    val memoryStatusMessage: String? = null,
    val crossThreadSearchQuery: String = "",
    val crossThreadSearchResults: List<CrossThreadSearchHit> = emptyList(),
    val isSearchingThreads: Boolean = false,
    val sentinelSessions: List<SentinelSessionView> = emptyList(),
    val activityLog: List<ActivityLogRecord> = emptyList(),
    val artifacts: List<ArtifactRecord> = emptyList(),
    val downloadingArtifactId: String? = null,
    val pendingArtifactShare: PendingArtifactShare? = null,
    val engines: List<AcpEngineInfo> = emptyList(),
    val activeEngineId: String = "agy",
    val isSwitchingEngine: Boolean = false,
    val installingEngineId: String? = null,
    val isSavingEngineCredentials: Boolean = false,
    val engineStatusMessage: String? = null,
    val engineAuthSheetEngineId: String? = null,
    val engineAuthSession: EngineAuthSessionUi? = null,
    val isStartingEngineAuth: Boolean = false,
    val isCompletingEngineAuth: Boolean = false,
    val isEngineAuthBrowserFlow: Boolean = false,
    val engineAuthRequired: EngineAuthRequiredNotice? = null,
    val engineAuthSuccessNonce: Int = 0,
    val autoReadAloud: Boolean = false,
    val pendingAutoReadMessage: ChatMessage? = null,
    val gpmConfig: GpmExtensionConfig = GpmExtensionConfig(),
    val connectedSites: List<ConnectedSiteRecord> = emptyList(),
    val activeConnectionTab: ActiveTabInfo? = null,
    val connectors: List<ConnectorView> = emptyList(),
    val emailPresets: List<EmailPreset> = emptyList(),
    val remoteMcpPresets: List<RemoteMcpPreset> = emptyList(),
    val gatewayOverview: GatewayOverviewResponse? = null,
    val isBusyConnector: Boolean = false,
    val externalChannels: List<ExternalChannelView> = emptyList(),
    val isBusyChannel: Boolean = false,
    val lastCreatedWebhookSecret: String? = null,
    val pendingOAuthLaunchUrl: String? = null,
    val pendingSharedText: String? = null,
    val pendingVoiceTrigger: Boolean = false,
    val isSending: Boolean = false,
    val queuedMessages: List<QueuedMessageItem> = emptyList(),
    val steeringCapability: String = "none",
    val isThreadsOpen: Boolean = false,
    val threadsOpenCreateGoal: Boolean = false,
    val isLiveBrowserOpen: Boolean = false,
    val isGoogleSignInFlow: Boolean = false,
    val isExtensionsOpen: Boolean = false,
    val isMemoryActivityOpen: Boolean = false,
    val memoryInitialTab: Int = 0,
    val isRoutinesOpen: Boolean = false,
    val isSettingsOpen: Boolean = false,
    val settingsInitialTab: Int = 0,
    val settingsFocusEngines: Boolean = false,
    val isPermissionsOpen: Boolean = false,
    val isFrictionSheetOpen: Boolean = false,
    val frictionInitialTag: String = "UX",
    val frictionInitialNote: String = "",
    val isSubmittingFriction: Boolean = false,
    val frictionStatusMessage: String? = null,
    val isSendingTestPush: Boolean = false,
    val pushTestStatus: String? = null,
    val activeVaultApproval: VaultApprovalRequest? = null,
    val approvalStep: String = "credentials",
    val approvalPromptHint: String? = null,
    val mobileWebLoginApproval: VaultApprovalRequest? = null,
    val approvalFeedbackMessage: String? = null,
    val isFulfillingApproval: Boolean = false,
    val extensionStatusMessage: String? = null,
    val isConnectingGoogle: Boolean = false,
    val isPairing: Boolean = false,
    val onboardingStatus: String? = null,
    val settingsTestStatus: String? = null,
    val errorMessage: String? = null
)

class DotViewModel(application: Application) : AndroidViewModel(application) {
    private val configStore = HubConfigStore(application)
    private val messageCache = LocalMessageCache(application)
    val apiClient = HubApiClient().apply {
        config = configStore.load()
    }
    private val wsClient = HubWebSocketClient(apiClient, viewModelScope) { code, reason ->
        reportClientError(
            name = "ws_disconnect",
            message = reason ?: "WebSocket disconnected",
            statusCode = code
        )
    }

    private fun buildInitialUiState(cfg: HubConfig): DotUiState {
        if (!cfg.isDemoMode && cfg.isConfigured && cfg.serverUrl.isNotBlank()) {
            val cached = messageCache.load(cfg.serverUrl, "main")
            if (cached != null && cached.messages.isNotEmpty()) {
                return DotUiState(
                    config = cfg,
                    messages = cached.messages,
                    hasLoadedMessages = true,
                    hasMoreMessages = cached.hasMore,
                    oldestLoadedMessageId = cached.nextBeforeId ?: cached.messages.firstOrNull()?.id
                )
            }
        }
        return DotUiState(
            config = cfg,
            hasLoadedMessages = cfg.isDemoMode
        )
    }

    private val _uiState = MutableStateFlow(buildInitialUiState(apiClient.config))
    val uiState: StateFlow<DotUiState> = _uiState.asStateFlow()
    private val pendingClientDiagnostics = mutableListOf<ClientDiagnosticRequest>()
    private val lastDiagnosticSentAt = mutableMapOf<String, Long>()
    private val richImageCache = LinkedHashMap<String, ByteArray>(24, 0.75f, true)
    private var pushPollJob: Job? = null
    private var engineAuthPollJob: Job? = null
    private var loopbackOAuthRelay: LoopbackOAuthRelay? = null
    private var crossThreadSearchJob: Job? = null
    private val demoMessagesByThread = mutableMapOf<String, List<ChatMessage>>()
    private val demoRoutineRunsById = mutableMapOf<String, RoutineRunsResponse>()
    private var lastAutoReadMessageId: Long? = null
    private var pendingDestination: RuzuDestination? = null

    @Volatile
    var isAppInForeground: Boolean = true

    init {
        DotNotifications.ensureChannels(application)
        observeWebSocket()
        when {
            apiClient.config.isDemoMode -> applyDemoSeed()
            apiClient.config.isConfigured -> {
                wsClient.start()
                refreshAll()
                registerPushIfAvailable()
            }
        }
    }

    private fun observeWebSocket() {
        viewModelScope.launch {
            wsClient.state.collect { connState ->
                _uiState.update { it.copy(wsState = connState) }
                if (connState == WsConnectionState.CONNECTED) {
                    refreshHealthAndMessages()
                    refreshGpmExtension()
                    refreshConnectors()
                    refreshChannels()
                    flushPendingClientDiagnostics()
                }
            }
        }

        viewModelScope.launch {
            wsClient.events.collect { event ->
                handleWsEvent(event)
            }
        }
    }

    private fun upsertMessageInList(list: List<ChatMessage>, incoming: ChatMessage): List<ChatMessage> {
        val idxById = list.indexOfFirst { it.id == incoming.id }
        if (idxById >= 0) {
            return list.toMutableList().apply { set(idxById, incoming) }
        }
        val cid = incoming.clientMessageId
        if (!cid.isNullOrBlank()) {
            val idxByClient = list.indexOfFirst { it.clientMessageId == cid }
            if (idxByClient >= 0) {
                return list.toMutableList().apply { set(idxByClient, incoming) }
            }
        }
        return list + incoming
    }

    private fun handleWsEvent(event: WsEvent) {
        when (event) {
            is WsEvent.Ready -> {
                _uiState.update { state ->
                    state.copy(
                        health = state.health?.copy(acpReady = event.acpReady)
                            ?: HealthResponse(ok = true, acpReady = event.acpReady),
                        steeringCapability = event.steeringCapability
                    )
                }
            }

            is WsEvent.ChatUserMessage -> {
                if (event.threadId != _uiState.value.activeThreadId) return
                _uiState.update { state ->
                    val next = upsertMessageInList(state.messages, event.message)
                    state.copy(
                        messages = next,
                        hasLoadedMessages = true,
                        oldestLoadedMessageId = state.oldestLoadedMessageId ?: next.firstOrNull()?.id
                    )
                }
                persistActiveMainCache()
            }

            is WsEvent.ChatDelivery -> {
                if (event.threadId != _uiState.value.activeThreadId) return
                _uiState.update { state ->
                    val next = state.messages.map { msg ->
                        val matches = (event.messageId != null && msg.id == event.messageId) ||
                            (!event.clientMessageId.isNullOrBlank() && msg.clientMessageId == event.clientMessageId)
                        if (matches) msg.copy(deliveryStatus = event.delivery) else msg
                    }
                    state.copy(messages = next)
                }
            }

            is WsEvent.ChatQueueUpdated -> {
                if (event.threadId != _uiState.value.activeThreadId) return
                _uiState.update { state ->
                    state.copy(queuedMessages = event.items)
                }
            }

            is WsEvent.ChatCancelled -> {
                if (event.threadId != _uiState.value.activeThreadId) return
                _uiState.update {
                    it.copy(
                        streamingRunId = null,
                        streamingText = "",
                        streamingThought = "",
                        streamingTools = emptyList(),
                        streamingRichBlocks = emptyList(),
                        isSending = false
                    )
                }
            }

            is WsEvent.ChatStart -> {
                if (event.threadId != _uiState.value.activeThreadId) return
                _uiState.update { state ->
                    val updatedMessages = if (event.userMessage != null) {
                        upsertMessageInList(state.messages, event.userMessage)
                    } else {
                        state.messages
                    }
                    state.copy(
                        messages = updatedMessages,
                        streamingRunId = event.runId,
                        streamingText = "",
                        streamingThought = "",
                        streamingTools = emptyList(),
                        isSending = true,
                        errorMessage = null
                    )
                }
            }

            is WsEvent.ChatDelta -> {
                if (event.threadId != _uiState.value.activeThreadId) return
                _uiState.update { state ->
                    state.copy(
                        streamingRunId = event.runId,
                        streamingText = state.streamingText + event.delta,
                        isSending = true
                    )
                }
            }

            is WsEvent.ChatThought -> {
                if (event.threadId != _uiState.value.activeThreadId) return
                _uiState.update { state ->
                    state.copy(
                        streamingRunId = event.runId,
                        streamingThought = (state.streamingThought + event.delta).takeLast(600)
                    )
                }
            }

            is WsEvent.ChatTool -> {
                if (event.threadId != _uiState.value.activeThreadId) return
                _uiState.update { state ->
                    val existingIdx = state.streamingTools.indexOfFirst { it.id == event.tool.id }
                    val updated = if (existingIdx >= 0) {
                        state.streamingTools.toMutableList().apply { set(existingIdx, event.tool) }
                    } else {
                        state.streamingTools + event.tool
                    }
                    state.copy(streamingTools = updated)
                }
            }

            is WsEvent.ChatVisual -> {
                if (event.threadId != _uiState.value.activeThreadId) return
                _uiState.update { state ->
                    if (state.streamingRichBlocks.any { it.id == event.block.id }) {
                        state
                    } else {
                        state.copy(streamingRichBlocks = state.streamingRichBlocks + event.block)
                    }
                }
            }

            is WsEvent.ChatDone -> {
                if (event.threadId == _uiState.value.activeThreadId) {
                    val shouldAutoRead = _uiState.value.autoReadAloud &&
                        event.message.role != "user" &&
                        event.message.text.isNotBlank() &&
                        lastAutoReadMessageId != event.message.id
                    if (shouldAutoRead) {
                        lastAutoReadMessageId = event.message.id
                    }
                    _uiState.update { state ->
                        val nextMessages = if (state.messages.none { it.id == event.message.id }) {
                            state.messages + event.message
                        } else {
                            state.messages
                        }
                        state.copy(
                            messages = nextMessages,
                            hasLoadedMessages = true,
                            oldestLoadedMessageId = state.oldestLoadedMessageId ?: nextMessages.firstOrNull()?.id,
                            streamingRunId = null,
                            streamingText = "",
                            streamingThought = "",
                            streamingTools = emptyList(),
                            streamingRichBlocks = emptyList(),
                            isSending = false,
                            pendingAutoReadMessage = if (shouldAutoRead) event.message else state.pendingAutoReadMessage
                        )
                    }
                    persistActiveMainCache()
                }
                refreshBrowserTabs()
                refreshThreads()
                refreshArtifacts()
                if (!isAppInForeground && event.message.takeoverRequested) {
                    DotNotifications.showAlert(
                        context = getApplication(),
                        title = L10n.tr("Ruzu attend ton action", "Ruzu is waiting for you"),
                        body = event.message.text,
                        openBrowser = true,
                        channel = "sentinel",
                        deepLink = "ruzu://browser",
                        type = "takeover"
                    )
                }
            }

            is WsEvent.ChatError -> {
                if (event.threadId != _uiState.value.activeThreadId) return
                val authNotice = if (isAuthErrorMessage(event.error)) {
                    buildAuthRequiredNoticeForActiveEngine()
                } else {
                    null
                }
                _uiState.update {
                    it.copy(
                        streamingRunId = null,
                        streamingText = "",
                        streamingThought = "",
                        streamingTools = emptyList(),
                        streamingRichBlocks = emptyList(),
                        isSending = false,
                        errorMessage = if (authNotice != null) null else event.error,
                        engineAuthRequired = authNotice ?: it.engineAuthRequired
                    )
                }
                if (authNotice != null) {
                    refreshEngines()
                }
            }

            is WsEvent.RoutineDone -> {
                _uiState.update { state ->
                    val belongsToActive = event.message.threadId == state.activeThreadId
                    val nextMessages = if (belongsToActive && state.messages.none { it.id == event.message.id }) {
                        state.messages + event.message
                    } else {
                        state.messages
                    }
                    state.copy(
                        messages = nextMessages,
                        hasLoadedMessages = if (belongsToActive) true else state.hasLoadedMessages,
                        oldestLoadedMessageId = if (belongsToActive) {
                            state.oldestLoadedMessageId ?: nextMessages.firstOrNull()?.id
                        } else {
                            state.oldestLoadedMessageId
                        }
                    )
                }
                persistActiveMainCache()
                refreshRoutines()
                refreshThreads()
                if (!isAppInForeground) {
                    val isWatcher = event.routine?.kind == "watcher" || event.routine?.notifyOnlyIfRelevant == true
                    DotNotifications.showAlert(
                        context = getApplication(),
                        title = L10n.tr(
                            "Routine ${event.routine?.name ?: "Ruzu"} terminée",
                            "Routine ${event.routine?.name ?: "Ruzu"} finished"
                        ),
                        body = event.message.text,
                        openBrowser = event.message.takeoverRequested,
                        channel = if (isWatcher) "watchers" else "routines",
                        deepLink = if (event.message.takeoverRequested) {
                            "ruzu://browser"
                        } else {
                            "ruzu://thread/${event.message.threadId.ifBlank { "main" }}"
                        },
                        type = if (isWatcher) "watcher" else "routine",
                        routineId = event.routine?.id,
                        threadId = event.message.threadId
                    )
                }
            }

            is WsEvent.VaultApprovalRequested -> {
                pushPollJob?.cancel()
                val initialStep = stepForApprovalKind(event.approval.kind)
                val initialHint = event.approval.promptHint?.takeIf { it.isNotBlank() }
                    ?: if (initialStep != "credentials") event.approval.reason.takeIf { it.isNotBlank() } else null
                _uiState.update {
                    it.copy(
                        activeVaultApproval = event.approval,
                        approvalStep = initialStep,
                        approvalPromptHint = initialHint,
                        mobileWebLoginApproval = null,
                        approvalFeedbackMessage = null,
                        isFulfillingApproval = false
                    )
                }
                if (initialStep == "2fa_push") {
                    startPushApprovalPolling(event.approval.id)
                }
                if (!isAppInForeground) {
                    val title = when (event.approval.kind) {
                        "signup" -> L10n.tr(
                            "Ruzu · Créer un compte sur ${event.approval.domain}",
                            "Ruzu · Create an account on ${event.approval.domain}"
                        )
                        "otp" -> L10n.tr(
                            "Ruzu · Code de vérification (${event.approval.domain})",
                            "Ruzu · Verification code (${event.approval.domain})"
                        )
                        "push" -> L10n.tr(
                            "Ruzu · Validation (${event.approval.domain})",
                            "Ruzu · Approval (${event.approval.domain})"
                        )
                        "choice" -> "Ruzu · ${event.approval.title ?: L10n.tr("Ton choix est requis", "Your choice is needed")}"
                        else -> L10n.tr(
                            "Ruzu · Connexion à ${event.approval.domain}",
                            "Ruzu · Sign in to ${event.approval.domain}"
                        )
                    }
                    DotNotifications.showAlert(
                        context = getApplication(),
                        title = title,
                        body = event.approval.reason.ifBlank { L10n.tr("Action demandée", "Action requested") },
                        openBrowser = false,
                        channel = "sentinel",
                        deepLink = "ruzu://approval/${event.approval.id}",
                        type = "approval",
                        approvalId = event.approval.id
                    )
                }
            }

            is WsEvent.VaultApprovalResolved -> {
                if (_uiState.value.activeVaultApproval?.id == event.approvalId ||
                    _uiState.value.mobileWebLoginApproval?.id == event.approvalId
                ) {
                    pushPollJob?.cancel()
                    _uiState.update { state ->
                        state.copy(
                            activeVaultApproval = if (state.activeVaultApproval?.id == event.approvalId) null else state.activeVaultApproval,
                            approvalStep = if (state.activeVaultApproval?.id == event.approvalId) "credentials" else state.approvalStep,
                            approvalPromptHint = if (state.activeVaultApproval?.id == event.approvalId) null else state.approvalPromptHint,
                            mobileWebLoginApproval = if (state.mobileWebLoginApproval?.id == event.approvalId) null else state.mobileWebLoginApproval,
                            approvalFeedbackMessage = null,
                            isFulfillingApproval = false
                        )
                    }
                }
            }

            is WsEvent.GpmExtensionUpdated -> {
                _uiState.update { state ->
                    val shouldAutoClose = state.isGoogleSignInFlow && event.gpm.googleConnected
                    state.copy(
                        gpmConfig = event.gpm,
                        isLiveBrowserOpen = if (shouldAutoClose) false else state.isLiveBrowserOpen,
                        isGoogleSignInFlow = if (shouldAutoClose) false else state.isGoogleSignInFlow
                    )
                }
            }

            is WsEvent.ConnectionsUpdated -> {
                _uiState.update { it.copy(connectedSites = event.sites) }
            }

            is WsEvent.ConnectorsUpdated -> {
                _uiState.update { it.copy(connectors = event.connectors) }
            }

            is WsEvent.ChannelsUpdated -> {
                _uiState.update { it.copy(externalChannels = event.channels) }
            }

            is WsEvent.MemoriesUpdated -> {
                _uiState.update { it.copy(memories = event.memories) }
            }

            is WsEvent.ProfileUpdated -> {
                _uiState.update { it.copy(userProfile = event.profile) }
            }

            is WsEvent.SentinelSessionsUpdated -> {
                _uiState.update { it.copy(sentinelSessions = event.sessions) }
            }

            is WsEvent.NotificationPrefsUpdated -> {
                _uiState.update { it.copy(quietHours = event.preferences) }
            }

            is WsEvent.RoutinesUpdated -> {
                _uiState.update { it.copy(routines = event.routines) }
            }

            is WsEvent.ActivityUpdated -> {
                _uiState.update { it.copy(activityLog = event.items) }
            }

            is WsEvent.ThreadsUpdated -> {
                val activeStillExists = event.threads.any { it.id == _uiState.value.activeThreadId }
                _uiState.update { state ->
                    state.copy(
                        threads = event.threads,
                        activeThreadId = if (activeStillExists || event.threads.isEmpty()) state.activeThreadId else "main"
                    )
                }
                if (!activeStillExists && event.threads.isNotEmpty()) {
                    refreshHealthAndMessages()
                }
            }

            is WsEvent.ArtifactsUpdated -> {
                _uiState.update { it.copy(artifacts = event.artifacts) }
            }

            is WsEvent.EnginesUpdated -> {
                _uiState.update { state ->
                    val nextActive = event.active.ifBlank { state.activeEngineId }
                    val nextEngines = event.engines.ifEmpty { state.engines }
                    val activeObj = nextEngines.firstOrNull { it.id == nextActive }
                    val clearRequired = state.engineAuthRequired != null &&
                        (nextActive != state.engineAuthRequired.engineId || activeObj?.hasCredentials == true)
                    state.copy(
                        activeEngineId = nextActive,
                        engines = nextEngines,
                        engineAuthRequired = if (clearRequired) null else state.engineAuthRequired
                    )
                }
            }

            is WsEvent.EngineAuthRequired -> {
                val targetId = event.engineId.ifBlank { _uiState.value.activeEngineId }
                val known = _uiState.value.engines.firstOrNull { it.id == targetId }
                val notice = EngineAuthRequiredNotice(
                    engineId = targetId,
                    engineName = event.engineName.ifBlank { known?.name ?: targetId },
                    supportsOAuth = event.supportsOAuth || (known?.supportsOAuth == true),
                    oauthLabel = event.oauthLabel ?: known?.oauthLabel,
                    envKeyName = event.envKeyName ?: known?.envKeyName
                )
                _uiState.update { it.copy(engineAuthRequired = notice) }
                refreshEngines()
            }

            is WsEvent.EngineAuthCompleted -> {
                engineAuthPollJob?.cancel()
                engineAuthPollJob = null
                stopLoopbackOAuthRelay()
                val targetId = event.engineId.ifBlank { event.active }
                _uiState.update { state ->
                    val nextActive = event.active.ifBlank { targetId.ifBlank { state.activeEngineId } }
                    val nextEngines = event.engines.ifEmpty { state.engines }
                    val completedName = nextEngines.firstOrNull { it.id == targetId }?.name
                        ?: nextEngines.firstOrNull { it.id == nextActive }?.name
                        ?: nextActive
                    state.copy(
                        activeEngineId = nextActive,
                        engines = nextEngines,
                        isLiveBrowserOpen = if (state.isEngineAuthBrowserFlow) false else state.isLiveBrowserOpen,
                        isEngineAuthBrowserFlow = false,
                        isStartingEngineAuth = false,
                        isCompletingEngineAuth = false,
                        engineAuthSheetEngineId = if (state.engineAuthSheetEngineId == targetId || targetId.isBlank()) null else state.engineAuthSheetEngineId,
                        engineAuthSession = null,
                        engineAuthRequired = null,
                        engineAuthSuccessNonce = state.engineAuthSuccessNonce + 1,
                        engineStatusMessage = L10n.tr(
                            "$completedName connecté et activé.",
                            "$completedName connected and active."
                        )
                    )
                }
                if (event.engines.isEmpty()) {
                    refreshEngines()
                }
                refreshHealthAndMessages()
            }

            is WsEvent.ThreadReset -> {
                if (event.threadId == _uiState.value.activeThreadId) {
                    _uiState.update {
                        it.copy(
                            messages = emptyList(),
                            hasLoadedMessages = true,
                            hasMoreMessages = false,
                            oldestLoadedMessageId = null,
                            isLoadingOlderMessages = false,
                            streamingRunId = null,
                            streamingText = "",
                            streamingThought = "",
                            streamingTools = emptyList(),
                            isSending = false
                        )
                    }
                    if (event.threadId == "main") {
                        viewModelScope.launch(Dispatchers.IO) { messageCache.clear() }
                    }
                }
                refreshThreads()
            }

            is WsEvent.Unknown -> Unit
        }
    }

    private fun canCallLiveHub(): Boolean {
        val cfg = _uiState.value.config
        return !cfg.isDemoMode && cfg.isConfigured && cfg.serverUrl.isNotBlank()
    }

    fun refreshAll() {
        if (!canCallLiveHub()) return
        wsClient.ensureConnected()
        refreshHealthAndMessages()
        refreshThreads()
        refreshBrowserTabs()
        refreshRoutines()
        refreshRoutinePresets()
        refreshGpmExtension()
        refreshConnections()
        refreshConnectors()
        refreshChannels()
        refreshMemories()
        refreshProfile()
        refreshActivity()
        refreshSentinelSessions()
        refreshNotificationPrefs()
        refreshArtifacts()
        refreshEngines()
        refreshPendingVaultApprovals()
    }

    fun refreshConnectors() {
        if (_uiState.value.config.isDemoMode) return
        viewModelScope.launch {
            runCatching { apiClient.getConnectors() }
                .onSuccess { resp ->
                    _uiState.update {
                        it.copy(
                            connectors = resp.connectors,
                            emailPresets = resp.emailPresets,
                            remoteMcpPresets = resp.remoteMcpPresets.ifEmpty { it.remoteMcpPresets }
                        )
                    }
                }
            runCatching { apiClient.getGatewayOverview() }
                .onSuccess { ov ->
                    _uiState.update { it.copy(gatewayOverview = ov) }
                }
        }
    }

    fun startMcpOAuth(
        preset: String?,
        name: String?,
        url: String?,
        autonomy: String = "ask_before_write"
    ) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update {
                it.copy(
                    extensionStatusMessage = L10n.tr(
                        "La connexion OAuth sera disponible dès que tu connecteras ton serveur privé Ruzu.",
                        "OAuth sign-in is available once you connect your private Ruzu server."
                    )
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isBusyConnector = true,
                extensionStatusMessage = L10n.tr("Préparation de la connexion sécurisée…", "Preparing secure sign-in…")
            )
        }
        viewModelScope.launch {
            runCatching {
                apiClient.startMcpOAuth(
                    McpOAuthStartRequest(
                        preset = preset?.takeIf { it.isNotBlank() && it != "custom" },
                        name = name?.trim()?.ifEmpty { null },
                        url = url?.trim()?.ifEmpty { null },
                        autonomy = autonomy
                    )
                )
            }.onSuccess { resp ->
                if (resp.authorizeUrl.isBlank()) {
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            extensionStatusMessage = resp.error
                                ?: L10n.tr("URL d'autorisation indisponible.", "Authorization URL unavailable.")
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            extensionStatusMessage = L10n.tr(
                                "Autorisation ${resp.displayName} ouverte…",
                                "Opened ${resp.displayName} authorization…"
                            ),
                            pendingOAuthLaunchUrl = resp.authorizeUrl
                        )
                    }
                }
            }.onFailure { err ->
                reportClientError("mcp_oauth_start", err.message ?: "startMcpOAuth failed")
                _uiState.update {
                    it.copy(
                        isBusyConnector = false,
                        extensionStatusMessage = err.message
                            ?: L10n.tr("Cette application nécessite peut-être une clé API.", "This app may require an API key.")
                    )
                }
            }
        }
    }

    fun bridgeEngineMcp(engineId: String, mcpName: String) {
        if (!canCallLiveHub()) return
        _uiState.update {
            it.copy(
                isBusyConnector = true,
                extensionStatusMessage = L10n.tr(
                    "Partage de $mcpName vers toutes tes IA…",
                    "Sharing $mcpName across all your AIs…"
                )
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.bridgeEngineMcp(engineId, mcpName) }
                .onSuccess { resp ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            gatewayOverview = resp.overview ?: it.gatewayOverview,
                            extensionStatusMessage = L10n.tr(
                                "$mcpName partagé sur toutes tes IA.",
                                "$mcpName shared across all your AIs."
                            )
                        )
                    }
                    refreshConnectors()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            extensionStatusMessage = err.message
                                ?: L10n.tr("Impossible de partager $mcpName.", "Unable to share $mcpName.")
                        )
                    }
                }
        }
    }

    fun removeBridgedStdio(id: String) {
        if (!canCallLiveHub()) return
        _uiState.update { it.copy(isBusyConnector = true) }
        viewModelScope.launch {
            runCatching { apiClient.removeBridgedStdio(id) }
                .onSuccess { resp ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            gatewayOverview = resp.overview ?: it.gatewayOverview,
                            extensionStatusMessage = L10n.tr("Outil partagé retiré.", "Shared tool removed.")
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            extensionStatusMessage = err.message
                                ?: L10n.tr("Impossible de retirer cet outil.", "Unable to remove this tool.")
                        )
                    }
                }
        }
    }

    fun startGoogleConnector(clientId: String? = null, clientSecret: String? = null) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                val updated = state.connectors.map { c ->
                    if (c.id == "google_workspace") {
                        c.copy(
                            connected = true,
                            enabled = true,
                            accountLabel = "demo@ruzu.me",
                            authMode = if (!clientId.isNullOrBlank()) "byo" else "relay"
                        )
                    } else c
                }
                state.copy(
                    connectors = updated,
                    extensionStatusMessage = L10n.tr(
                        "Google Workspace connecté (mode démo).",
                        "Google Workspace connected (demo mode)."
                    )
                )
            }
            return
        }
        _uiState.update { it.copy(isBusyConnector = true, extensionStatusMessage = null) }
        viewModelScope.launch {
            runCatching { apiClient.startGoogleConnectorOAuth(clientId, clientSecret) }
                .onSuccess { resp ->
                    if (resp.authUrl.isBlank()) {
                        _uiState.update {
                            it.copy(
                                isBusyConnector = false,
                                extensionStatusMessage = L10n.tr("URL d'autorisation indisponible.", "Authorization URL unavailable.")
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isBusyConnector = false,
                                pendingOAuthLaunchUrl = resp.authUrl
                            )
                        }
                    }
                }
                .onFailure { err ->
                    reportClientError("google_oauth_start", err.message ?: "startGoogleConnectorOAuth failed")
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            extensionStatusMessage = err.message
                                ?: L10n.tr("Impossible de démarrer la connexion Google.", "Unable to start Google sign-in.")
                        )
                    }
                }
        }
    }

    fun consumePendingOAuthLaunchUrl() {
        _uiState.update { it.copy(pendingOAuthLaunchUrl = null) }
    }

    fun handleOAuthCallbackUri(uri: Uri) {
        handleOAuthCallback(
            provider = uri.getQueryParameter("provider")?.trim().orEmpty().ifEmpty { "google" },
            status = uri.getQueryParameter("status")?.trim().orEmpty(),
            code = uri.getQueryParameter("code")?.trim().orEmpty(),
            state = uri.getQueryParameter("state")?.trim().orEmpty(),
            oauthError = uri.getQueryParameter("error")?.trim().orEmpty()
        )
    }

    fun handleOAuthCallback(
        status: String,
        code: String,
        state: String,
        oauthError: String,
        provider: String = "google"
    ) {
        val isMcp = provider.equals("mcp", ignoreCase = true)
        val serviceLabel = if (isMcp) L10n.tr("Application", "App") else "Google Workspace"

        if (status == "error" || oauthError.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    isBusyConnector = false,
                    isExtensionsOpen = false,
                    isSettingsOpen = true,
                    settingsInitialTab = 2,
                    extensionStatusMessage = L10n.tr(
                        "Connexion $serviceLabel annulée${if (oauthError.isNotEmpty()) " ($oauthError)" else ""}.",
                        "$serviceLabel sign-in cancelled${if (oauthError.isNotEmpty()) " ($oauthError)" else ""}."
                    )
                )
            }
            return
        }

        if (status == "connected") {
            _uiState.update {
                it.copy(
                    isBusyConnector = false,
                    isExtensionsOpen = false,
                    isSettingsOpen = true,
                    settingsInitialTab = 2,
                    extensionStatusMessage = if (isMcp) {
                        L10n.tr(
                            "Application connectée et partagée avec toutes tes IA.",
                            "App connected and shared across all your AIs."
                        )
                    } else {
                        L10n.tr(
                            "Google Workspace connecté sur ton serveur privé.",
                            "Google Workspace connected on your private server."
                        )
                    }
                )
            }
            refreshConnectors()
            return
        }

        if (code.isNotEmpty() && state.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    isBusyConnector = true,
                    isExtensionsOpen = false,
                    isSettingsOpen = true,
                    settingsInitialTab = 2,
                    extensionStatusMessage = L10n.tr(
                        "Finalisation sécurisée sur ton serveur privé…",
                        "Finishing secure setup on your private server…"
                    )
                )
            }
            viewModelScope.launch {
                runCatching {
                    if (isMcp) {
                        apiClient.exchangeMcpOAuth(state, code)
                    } else {
                        apiClient.exchangeGoogleConnectorOAuth(state, code)
                    }
                }
                    .onSuccess { resp ->
                        _uiState.update {
                            it.copy(
                                isBusyConnector = false,
                                connectors = resp.connectors.ifEmpty { it.connectors },
                                extensionStatusMessage = if (isMcp) {
                                    val name = resp.connector?.displayName ?: L10n.tr("Application", "App")
                                    L10n.tr(
                                        "$name connecté · partagé avec toutes tes IA.",
                                        "$name connected · shared across all your AIs."
                                    )
                                } else {
                                    L10n.tr(
                                        "Google Workspace connecté · accès chiffrés sur ton serveur privé.",
                                        "Google Workspace connected · tokens encrypted on your private server."
                                    )
                                }
                            )
                        }
                        refreshConnectors()
                    }
                    .onFailure { err ->
                        _uiState.update {
                            it.copy(
                                isBusyConnector = false,
                                extensionStatusMessage = err.message
                                    ?: L10n.tr("Échec de l'échange OAuth.", "OAuth sign-in failed.")
                            )
                        }
                    }
            }
        }
    }

    fun configureEmailImap(request: EmailImapConfigRequest) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                val updated = state.connectors.map { c ->
                    if (c.id == "email_imap") {
                        c.copy(
                            connected = true,
                            enabled = true,
                            accountLabel = request.email.trim(),
                            autonomy = request.autonomy ?: c.autonomy
                        )
                    } else c
                }
                state.copy(
                    connectors = updated,
                    extensionStatusMessage = L10n.tr(
                        "Boîte ${request.email.trim()} connectée (mode démo).",
                        "Mailbox ${request.email.trim()} connected (demo mode)."
                    )
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isBusyConnector = true,
                extensionStatusMessage = L10n.tr(
                    "Vérification IMAP/SMTP sur ton serveur privé…",
                    "Verifying IMAP/SMTP on your private server…"
                )
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.configureEmailImap(request) }
                .onSuccess { resp ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            connectors = resp.connectors.ifEmpty { it.connectors },
                            extensionStatusMessage = L10n.tr(
                                "Boîte email connectée et chiffrée sur ton serveur privé.",
                                "Mailbox connected and encrypted on your private server."
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            extensionStatusMessage = err.message
                                ?: L10n.tr("Connexion IMAP/SMTP refusée.", "IMAP/SMTP connection refused.")
                        )
                    }
                }
        }
    }

    fun updateConnector(id: String, enabled: Boolean? = null, autonomy: String? = null) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                state.copy(
                    connectors = state.connectors.map { c ->
                        if (c.id == id) {
                            c.copy(
                                enabled = enabled ?: c.enabled,
                                autonomy = autonomy ?: c.autonomy
                            )
                        } else c
                    }
                )
            }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.patchConnector(id, enabled = enabled, autonomy = autonomy) }
                .onSuccess { resp ->
                    _uiState.update {
                        it.copy(
                            connectors = resp.connectors.ifEmpty { it.connectors },
                            extensionStatusMessage = null
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            extensionStatusMessage = err.message
                                ?: L10n.tr("Mise à jour impossible.", "Unable to update.")
                        )
                    }
                }
        }
    }

    fun addRemoteMcpConnector(request: RemoteMcpConfigRequest) {
        val cleanName = request.name.trim()
        val cleanUrl = request.url.trim()
        if (cleanName.isEmpty() || cleanUrl.isEmpty()) return

        if (_uiState.value.config.isDemoMode) {
            val now = System.currentTimeMillis()
            val slug = cleanName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "custom" }
            val demoTools = when {
                slug.contains("notion") -> listOf("search_pages", "read_page", "create_page", "update_database")
                slug.contains("github") -> listOf("list_issues", "read_repo", "create_issue", "search_code")
                slug.contains("linear") -> listOf("list_issues", "create_issue", "update_status")
                slug.contains("slack") -> listOf("list_channels", "read_messages", "post_message")
                slug.contains("zapier") -> listOf("list_actions", "run_zap")
                else -> listOf("search", "read_resource", "run_action")
            }
            val added = ConnectorView(
                id = "mcp_${slug}_${now % 1000}",
                kind = "remote_mcp",
                displayName = cleanName,
                description = L10n.tr(
                    "Application distante connectée en mode démo.",
                    "Remote app connected in demo mode."
                ),
                connected = true,
                enabled = true,
                autonomy = request.autonomy,
                accountLabel = cleanUrl.removePrefix("https://").substringBefore('/'),
                authMode = if (request.authToken.isNullOrBlank()) "none" else "bearer",
                remoteUrl = cleanUrl,
                capabilities = demoTools,
                toolsCount = demoTools.size,
                updatedAt = now
            )
            _uiState.update { state ->
                state.copy(
                    connectors = state.connectors + added,
                    extensionStatusMessage = L10n.tr(
                        "« $cleanName » connecté · ${demoTools.size} outils découverts (démo).",
                        "\"$cleanName\" connected · ${demoTools.size} tools discovered (demo)."
                    )
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isBusyConnector = true,
                extensionStatusMessage = L10n.tr(
                    "Connexion à « $cleanName »…",
                    "Connecting to \"$cleanName\"…"
                )
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.addRemoteMcpConnector(request) }
                .onSuccess { resp ->
                    val count = resp.connector?.toolsCount ?: resp.connector?.capabilities?.size ?: 0
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            connectors = resp.connectors.ifEmpty { it.connectors },
                            extensionStatusMessage = L10n.tr(
                                "« $cleanName » connecté ($count outils).",
                                "\"$cleanName\" connected ($count tools)."
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            extensionStatusMessage = err.message
                                ?: L10n.tr("Impossible de connecter cette application.", "Unable to connect this app.")
                        )
                    }
                }
        }
    }

    fun refreshRemoteMcpConnector(id: String) {
        if (_uiState.value.config.isDemoMode) {
            val now = System.currentTimeMillis()
            _uiState.update { state ->
                val target = state.connectors.firstOrNull { it.id == id }
                state.copy(
                    connectors = state.connectors.map { c ->
                        if (c.id == id) c.copy(updatedAt = now) else c
                    },
                    extensionStatusMessage = L10n.tr(
                        "Outils de « ${target?.displayName ?: id} » actualisés (démo).",
                        "Tools for \"${target?.displayName ?: id}\" refreshed (demo)."
                    )
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isBusyConnector = true,
                extensionStatusMessage = L10n.tr("Actualisation des outils…", "Refreshing tools…")
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.refreshRemoteMcpConnector(id) }
                .onSuccess { resp ->
                    val count = resp.connector?.toolsCount ?: resp.connector?.capabilities?.size ?: 0
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            connectors = resp.connectors.ifEmpty { it.connectors },
                            extensionStatusMessage = L10n.tr(
                                "Outils actualisés ($count outils découverts).",
                                "Tools refreshed ($count tools found)."
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            extensionStatusMessage = err.message
                                ?: L10n.tr("Actualisation impossible.", "Unable to refresh tools.")
                        )
                    }
                }
        }
    }

    fun disconnectConnector(id: String) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                val target = state.connectors.firstOrNull { it.id == id }
                val updated = if (target?.kind == "remote_mcp") {
                    state.connectors.filterNot { it.id == id }
                } else {
                    state.connectors.map { c ->
                        if (c.id == id) {
                            c.copy(
                                connected = c.id == "web_fetch",
                                enabled = false,
                                accountLabel = if (c.id == "web_fetch") c.accountLabel else null
                            )
                        } else c
                    }
                }
                state.copy(
                    connectors = updated,
                    extensionStatusMessage = L10n.tr("Service déconnecté (démo).", "Service disconnected (demo).")
                )
            }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.disconnectConnector(id) }
                .onSuccess { resp ->
                    _uiState.update {
                        it.copy(
                            connectors = resp.connectors.ifEmpty { it.connectors },
                            extensionStatusMessage = L10n.tr(
                                "Service déconnecté et accès supprimés.",
                                "Service disconnected and tokens cleared."
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            extensionStatusMessage = err.message
                                ?: L10n.tr("Déconnexion impossible.", "Unable to disconnect.")
                        )
                    }
                }
        }
    }

    fun refreshConnections() {
        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.getConnections() }
                .onSuccess { resp ->
                    _uiState.update {
                        it.copy(
                            connectedSites = resp.sites,
                            activeConnectionTab = resp.activeTab
                        )
                    }
                }
        }
    }

    fun connectSite(domain: String, url: String? = null) {
        _uiState.update {
            it.copy(
                isExtensionsOpen = false,
                isSettingsOpen = false,
                extensionStatusMessage = null
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.startAgentSiteConnection(domain, url) }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            errorMessage = err.message
                                ?: L10n.tr("Impossible de démarrer la connexion.", "Unable to start sign-in.")
                        )
                    }
                }
        }
    }

    private fun stepForApprovalKind(kind: String): String = when (kind) {
        "choice" -> "choice"
        "otp" -> "2fa_code"
        "push" -> "2fa_push"
        else -> "credentials"
    }

    fun submitChoice(approval: VaultApprovalRequest, choiceId: String) {
        pushPollJob?.cancel()
        if (_uiState.value.config.isDemoMode) {
            val chosenLabel = approval.choices?.firstOrNull { it.id == choiceId }?.label ?: choiceId
            val isSentinel = approval.domain == "sentinel" || !approval.previewFields.isNullOrEmpty()
            val now = System.currentTimeMillis()
            val replyText = when {
                isSentinel && choiceId == "draft" -> L10n.tr(
                    "Brouillon enregistré (démo) dans Gmail pour **alex@exemple.fr** · *« Point projet de demain »*. Aucun email n'a été envoyé.",
                    "Draft saved (demo) in Gmail for **alex@example.com** · *\"Tomorrow's project sync\"*. No email was sent."
                )
                isSentinel && choiceId == "approve_session" -> L10n.tr(
                    "Email envoyé (démo) à **alex@exemple.fr** · *« Point projet de demain »*. Sentinel est autorisé pour cette tâche pendant **30 minutes**.",
                    "Email sent (demo) to **alex@example.com** · *\"Tomorrow's project sync\"*. Sentinel is approved for this task for **30 minutes**."
                )
                isSentinel -> L10n.tr(
                    "Email envoyé (démo) à **alex@exemple.fr** · *« Point projet de demain »* après validation Sentinel.",
                    "Email sent (demo) to **alex@example.com** · *\"Tomorrow's project sync\"* after Sentinel approval."
                )
                else -> L10n.tr(
                    "C'est fait (démo) : méthode **« $chosenLabel »** sélectionnée pour **${approval.domain}**. Sur ton serveur privé Ruzu, je finalise ensuite la connexion et la 2FA automatiquement en arrière-plan.",
                    "Done (demo): selected **\"$chosenLabel\"** for **${approval.domain}**. On your private Ruzu server, I then complete sign-in and 2FA automatically in the background."
                )
            }
            val demoAct = if (isSentinel) {
                ActivityLogRecord(
                    id = now,
                    category = "sentinel",
                    toolName = "gmail_send",
                    title = if (choiceId == "draft") {
                        L10n.tr("Enregistré en brouillon Gmail", "Saved as Gmail draft")
                    } else {
                        L10n.tr("Email envoyé via Gmail", "Email sent via Gmail")
                    },
                    detail = if (choiceId == "approve_session") {
                        L10n.tr(
                            "alex@exemple.fr · Autorisé pour cette tâche (30 min)",
                            "alex@example.com · Approved for this task (30 min)"
                        )
                    } else {
                        L10n.tr(
                            "alex@exemple.fr · Point projet de demain",
                            "alex@example.com · Tomorrow's project sync"
                        )
                    },
                    status = if (choiceId == "draft") "draft" else "approved",
                    createdAt = now
                )
            } else null
            val activeTid = _uiState.value.activeThreadId
            val reply = ChatMessage(
                id = now,
                threadId = activeTid,
                role = "assistant",
                text = replyText,
                createdAt = now
            )
            val shouldSpeak = _uiState.value.autoReadAloud
            _uiState.update { state ->
                val nextMsgs = state.messages + reply
                demoMessagesByThread[activeTid] = nextMsgs
                val nextSessions = if (isSentinel && choiceId == "approve_session") {
                    val fresh = SentinelSessionView(
                        connectorId = "google_workspace",
                        displayName = "Gmail",
                        expiresAt = now + 30 * 60_000L,
                        remainingSeconds = 30 * 60
                    )
                    listOf(fresh) + state.sentinelSessions.filterNot { it.connectorId == "google_workspace" }
                } else {
                    state.sentinelSessions
                }
                state.copy(
                    activeVaultApproval = null,
                    approvalStep = "credentials",
                    approvalPromptHint = null,
                    approvalFeedbackMessage = null,
                    isFulfillingApproval = false,
                    isSending = false,
                    messages = nextMsgs,
                    threads = updateDemoThreadSummary(state.threads, activeTid, nextMsgs),
                    sentinelSessions = nextSessions,
                    pendingAutoReadMessage = if (shouldSpeak) reply else state.pendingAutoReadMessage,
                    activityLog = if (demoAct != null) listOf(demoAct) + state.activityLog else state.activityLog
                )
            }
            return
        }
        _uiState.update { it.copy(isFulfillingApproval = true, approvalFeedbackMessage = null) }
        viewModelScope.launch {
            runCatching { apiClient.submitChoiceApproval(approval.id, choiceId) }
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            activeVaultApproval = null,
                            approvalStep = "credentials",
                            approvalPromptHint = null,
                            approvalFeedbackMessage = null,
                            isFulfillingApproval = false
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isFulfillingApproval = false,
                            approvalFeedbackMessage = err.message
                                ?: L10n.tr("Impossible d'envoyer ton choix.", "Unable to send your choice.")
                        )
                    }
                }
        }
    }

    fun confirmPushApproval(approval: VaultApprovalRequest) {
        pushPollJob?.cancel()
        _uiState.update { it.copy(isFulfillingApproval = true, approvalFeedbackMessage = null) }
        viewModelScope.launch {
            runCatching { apiClient.confirmPushApproval(approval.id) }
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            activeVaultApproval = null,
                            approvalStep = "credentials",
                            approvalPromptHint = null,
                            approvalFeedbackMessage = null,
                            isFulfillingApproval = false
                        )
                    }
                    refreshBrowserTabs()
                    refreshConnections()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isFulfillingApproval = false,
                            approvalFeedbackMessage = err.message
                                ?: L10n.tr("Impossible de confirmer la validation.", "Unable to confirm approval.")
                        )
                    }
                }
        }
    }

    fun disconnectSite(domain: String) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                state.copy(
                    connectedSites = state.connectedSites.filterNot { it.domain == domain },
                    extensionStatusMessage = L10n.tr("$domain déconnecté (démo).", "$domain disconnected (demo).")
                )
            }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.disconnectSite(domain) }
                .onSuccess { updatedSites ->
                    _uiState.update { it.copy(connectedSites = updatedSites) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(extensionStatusMessage = err.message) }
                }
        }
    }

    fun refreshGpmExtension() {
        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.getGpmExtension() }
                .onSuccess { cfg -> _uiState.update { it.copy(gpmConfig = cfg) } }
        }
    }

    fun updateGpmExtension(patch: GpmExtensionPatchRequest) {
        viewModelScope.launch {
            runCatching { apiClient.updateGpmExtension(patch) }
                .onSuccess { cfg -> _uiState.update { it.copy(gpmConfig = cfg) } }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun setGpmAuthorized(enabled: Boolean) {
        updateGpmExtension(GpmExtensionPatchRequest(enabled = enabled))
    }

    fun activateGooglePasswordManager() {
        _uiState.update { it.copy(isConnectingGoogle = true, extensionStatusMessage = null) }
        viewModelScope.launch {
            runCatching { apiClient.activateGpmExtension() }
                .onSuccess { resp ->
                    _uiState.update {
                        it.copy(
                            gpmConfig = resp.gpm,
                            isConnectingGoogle = false,
                            isExtensionsOpen = if (resp.mode == "authorized") it.isExtensionsOpen else false,
                            isSettingsOpen = if (resp.mode == "authorized") it.isSettingsOpen else false,
                            extensionStatusMessage = null
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isConnectingGoogle = false,
                            extensionStatusMessage = err.message
                                ?: L10n.tr(
                                    "Impossible d'activer Google Password Manager.",
                                    "Unable to enable Google Password Manager."
                                )
                        )
                    }
                }
        }
    }

    /**
     * First-time Google account login from the native mobile auth form:
     * opens Google Chrome Sync login in VM, seals email + password with ephemeral ECDH-P256,
     * injects blindly via CDP, then opens Live Browser so the user can approve 2FA/Passkey
     * and click "Activer la synchronisation".
     */
    fun connectGoogleWithNativeAuth(email: String, password: String, totpSecret: String? = null) {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty()) return

        _uiState.update {
            it.copy(
                isConnectingGoogle = true,
                extensionStatusMessage = L10n.tr("Connexion à Google en cours…", "Signing in to Google…")
            )
        }
        viewModelScope.launch {
            runCatching {
                val started = apiClient.startGoogleAuth()
                val envelope = withContext(Dispatchers.Default) {
                    VaultCrypto.sealForHub(
                        hubPublicKeySpkiB64 = started.approval.hubPublicKeySpkiB64,
                        approvalId = started.approval.id,
                        approvedDomain = started.approval.domain,
                        secret = VaultSecretPayload(
                            username = cleanEmail,
                            password = password,
                            totpSecret = totpSecret?.trim()?.ifEmpty { null }
                        )
                    )
                }
                apiClient.fulfillVaultApproval(started.approval.id, envelope)
                apiClient.getGpmExtension()
            }.onSuccess { liveCfg ->
                _uiState.update {
                    it.copy(
                        gpmConfig = liveCfg,
                        isConnectingGoogle = false,
                        isExtensionsOpen = false,
                        isSettingsOpen = false,
                        isLiveBrowserOpen = true,
                        isGoogleSignInFlow = true,
                        extensionStatusMessage = null
                    )
                }
            }.onFailure { err ->
                viewModelScope.launch { runCatching { apiClient.finishGoogleAuth() } }
                _uiState.update {
                    it.copy(
                        isConnectingGoogle = false,
                        isGoogleSignInFlow = false,
                        extensionStatusMessage = err.message
                            ?: L10n.tr(
                                "Impossible de se connecter à Google pour le moment.",
                                "Unable to sign in to Google right now."
                            )
                    )
                }
            }
        }
    }

    fun openGoogleSignInInLiveBrowser() {
        viewModelScope.launch {
            runCatching { apiClient.startGoogleAuth() }
            _uiState.update {
                it.copy(
                    isExtensionsOpen = false,
                    isSettingsOpen = false,
                    isLiveBrowserOpen = true,
                    isGoogleSignInFlow = true
                )
            }
        }
    }

    fun finishGoogleSignIn() {
        _uiState.update { it.copy(isLiveBrowserOpen = false, isGoogleSignInFlow = false) }
        viewModelScope.launch {
            runCatching { apiClient.finishGoogleAuth() }
                .onSuccess { cfg ->
                    _uiState.update { it.copy(gpmConfig = cfg) }
                    refreshBrowserTabs()
                }
                .onFailure {
                    refreshGpmExtension()
                }
        }
    }

    fun startPunctualAuthOnActiveTab() {
        viewModelScope.launch {
            runCatching { apiClient.startPunctualAuth() }
                .onSuccess { approval ->
                    _uiState.update {
                        it.copy(
                            isExtensionsOpen = false,
                            isSettingsOpen = false,
                            activeVaultApproval = null,
                            mobileWebLoginApproval = approval,
                            approvalFeedbackMessage = null
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            extensionStatusMessage = err.message
                                ?: L10n.tr("Aucun onglet web ouvert.", "No web tab is currently open.")
                        )
                    }
                }
        }
    }

    fun openMobileWebLogin(approval: VaultApprovalRequest) {
        _uiState.update {
            it.copy(
                activeVaultApproval = null,
                mobileWebLoginApproval = approval,
                approvalFeedbackMessage = null
            )
        }
    }

    fun fulfillApprovalWithMobileSession(
        approval: VaultApprovalRequest,
        session: CapturedMobileSession
    ) {
        _uiState.update { it.copy(isFulfillingApproval = true, approvalFeedbackMessage = null) }
        viewModelScope.launch {
            runCatching {
                val envelope = withContext(Dispatchers.Default) {
                    VaultCrypto.sealForHub(
                        hubPublicKeySpkiB64 = approval.hubPublicKeySpkiB64,
                        approvalId = approval.id,
                        approvedDomain = approval.domain,
                        secret = VaultSecretPayload(
                            mode = "session",
                            username = "",
                            password = "",
                            sessionUrl = session.sessionUrl,
                            cookies = session.cookies,
                            localStorage = session.localStorage.takeIf { it.isNotEmpty() },
                            sessionStorage = session.sessionStorage.takeIf { it.isNotEmpty() }
                        )
                    )
                }
                apiClient.fulfillVaultApproval(approval.id, envelope)
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        activeVaultApproval = null,
                        mobileWebLoginApproval = null,
                        approvalFeedbackMessage = null,
                        isFulfillingApproval = false
                    )
                }
                refreshBrowserTabs()
                refreshConnections()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isFulfillingApproval = false,
                        approvalFeedbackMessage = err.message
                            ?: L10n.tr("Impossible de transférer la session.", "Unable to transfer the session.")
                    )
                }
            }
        }
    }

    fun refreshPendingVaultApprovals() {
        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.getPendingVaultApprovals() }
                .onSuccess { list ->
                    var pushIdToPoll: String? = null
                    _uiState.update { state ->
                        val current = state.activeVaultApproval
                        if (current != null) {
                            // Keep the active modal intact across Android multitasking (e.g. switching
                            // to Google Authenticator) as long as it is still pending on the hub.
                            val stillPending = list.any { it.id == current.id }
                            if (stillPending) {
                                state
                            } else if (list.isNotEmpty()) {
                                val next = list.first()
                                val step = stepForApprovalKind(next.kind)
                                if (step == "2fa_push") pushIdToPoll = next.id
                                val hint = next.promptHint?.takeIf { it.isNotBlank() }
                                    ?: if (step != "credentials") next.reason.takeIf { it.isNotBlank() } else null
                                state.copy(
                                    activeVaultApproval = next,
                                    approvalStep = step,
                                    approvalPromptHint = hint,
                                    approvalFeedbackMessage = null,
                                    isFulfillingApproval = false
                                )
                            } else if (current.expiresAt in 1..System.currentTimeMillis()) {
                                state.copy(
                                    activeVaultApproval = null,
                                    approvalStep = "credentials",
                                    approvalPromptHint = null,
                                    approvalFeedbackMessage = null,
                                    isFulfillingApproval = false
                                )
                            } else {
                                state
                            }
                        } else if (list.isNotEmpty()) {
                            val first = list.first()
                            val step = stepForApprovalKind(first.kind)
                            if (step == "2fa_push") pushIdToPoll = first.id
                            val hint = first.promptHint?.takeIf { it.isNotBlank() }
                                ?: if (step != "credentials") first.reason.takeIf { it.isNotBlank() } else null
                            state.copy(
                                activeVaultApproval = first,
                                approvalStep = step,
                                approvalPromptHint = hint
                            )
                        } else {
                            state
                        }
                    }
                    pushIdToPoll?.let { startPushApprovalPolling(it) }
                }
        }
    }

    fun approveVaultWithGpm(approval: VaultApprovalRequest, email: String? = null) {
        _uiState.update { it.copy(isFulfillingApproval = true, approvalFeedbackMessage = null) }
        viewModelScope.launch {
            runCatching { apiClient.approveVaultWithGpm(approval.id, email) }
                .onSuccess { outcome ->
                    if (outcome.ok) {
                        _uiState.update {
                            it.copy(
                                activeVaultApproval = null,
                                approvalFeedbackMessage = null,
                                isFulfillingApproval = false
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isFulfillingApproval = false,
                                approvalFeedbackMessage = outcome.error
                                    ?: L10n.tr(
                                        "Aucun mot de passe trouvé dans Google Password Manager pour ${approval.domain}. Utilise le formulaire ci-dessous.",
                                        "No password found in Google Password Manager for ${approval.domain}. Use the form below instead."
                                    )
                            )
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isFulfillingApproval = false,
                            approvalFeedbackMessage = err.message
                        )
                    }
                }
        }
    }

    fun fulfillApprovalWithNativeAuth(
        approval: VaultApprovalRequest,
        username: String,
        password: String,
        totpSecret: String? = null
    ) {
        _uiState.update { it.copy(isFulfillingApproval = true, approvalFeedbackMessage = null) }
        viewModelScope.launch {
            runCatching {
                val envelope = withContext(Dispatchers.Default) {
                    VaultCrypto.sealForHub(
                        hubPublicKeySpkiB64 = approval.hubPublicKeySpkiB64,
                        approvalId = approval.id,
                        approvedDomain = approval.domain,
                        secret = VaultSecretPayload(
                            username = username.trim(),
                            password = password,
                            totpSecret = totpSecret?.trim()?.ifEmpty { null }
                        )
                    )
                }
                apiClient.fulfillVaultApproval(approval.id, envelope)
            }.onSuccess { resp ->
                handleFulfillOutcome(approval, resp, fallbackStep = "credentials")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isFulfillingApproval = false,
                        approvalFeedbackMessage = err.message ?: L10n.tr("Échec de la connexion", "Sign-in failed")
                    )
                }
            }
        }
    }

    fun submit2faCode(approval: VaultApprovalRequest, code: String) {
        val cleanCode = code.trim()
        if (cleanCode.isEmpty()) return
        _uiState.update { it.copy(isFulfillingApproval = true, approvalFeedbackMessage = null) }
        viewModelScope.launch {
            runCatching {
                val envelope = withContext(Dispatchers.Default) {
                    VaultCrypto.sealForHub(
                        hubPublicKeySpkiB64 = approval.hubPublicKeySpkiB64,
                        approvalId = approval.id,
                        approvedDomain = approval.domain,
                        secret = VaultSecretPayload(
                            username = "",
                            password = "",
                            mode = "otp",
                            otpCode = cleanCode
                        )
                    )
                }
                apiClient.fulfillVaultApproval(approval.id, envelope)
            }.onSuccess { resp ->
                handleFulfillOutcome(approval, resp, fallbackStep = "2fa_code")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isFulfillingApproval = false,
                        approvalFeedbackMessage = err.message
                            ?: L10n.tr("Échec de validation du code", "Code verification failed")
                    )
                }
            }
        }
    }

    private fun handleFulfillOutcome(
        currentApproval: VaultApprovalRequest,
        resp: com.agydots.dot.vault.VaultFulfillResponse,
        fallbackStep: String
    ) {
        pushPollJob?.cancel()
        when (resp.nextStep) {
            "2fa_code" -> {
                _uiState.update {
                    it.copy(
                        activeVaultApproval = resp.nextApproval ?: currentApproval,
                        approvalStep = "2fa_code",
                        approvalPromptHint = resp.promptHint,
                        approvalFeedbackMessage = null,
                        isFulfillingApproval = false
                    )
                }
            }
            "2fa_push" -> {
                val nextAppr = resp.nextApproval ?: currentApproval
                _uiState.update {
                    it.copy(
                        activeVaultApproval = nextAppr,
                        approvalStep = "2fa_push",
                        approvalPromptHint = resp.promptHint,
                        approvalFeedbackMessage = null,
                        isFulfillingApproval = false
                    )
                }
                startPushApprovalPolling(nextAppr.id)
            }
            "captcha" -> {
                _uiState.update {
                    it.copy(
                        activeVaultApproval = resp.nextApproval ?: currentApproval,
                        approvalStep = "captcha",
                        approvalPromptHint = resp.promptHint,
                        approvalFeedbackMessage = resp.error,
                        isFulfillingApproval = false
                    )
                }
            }
            "error" -> {
                _uiState.update {
                    it.copy(
                        activeVaultApproval = resp.nextApproval ?: currentApproval,
                        approvalStep = fallbackStep,
                        approvalFeedbackMessage = resp.error ?: resp.promptHint
                            ?: L10n.tr("Identifiants refusés par le site.", "Credentials rejected by the site."),
                        isFulfillingApproval = false
                    )
                }
            }
            else -> {
                _uiState.update {
                    it.copy(
                        activeVaultApproval = null,
                        approvalStep = "credentials",
                        approvalPromptHint = null,
                        approvalFeedbackMessage = null,
                        isFulfillingApproval = false
                    )
                }
                refreshBrowserTabs()
                refreshConnections()
            }
        }
    }

    private fun startPushApprovalPolling(approvalId: String) {
        pushPollJob?.cancel()
        pushPollJob = viewModelScope.launch {
            repeat(90) {
                delay(2000L)
                if (_uiState.value.activeVaultApproval?.id != approvalId) return@launch
                val st = runCatching { apiClient.checkVaultApprovalStatus(approvalId) }.getOrNull()
                    ?: return@repeat
                when (st.nextStep) {
                    "done" -> {
                        _uiState.update {
                            it.copy(
                                activeVaultApproval = null,
                                approvalStep = "credentials",
                                approvalPromptHint = null,
                                approvalFeedbackMessage = null,
                                isFulfillingApproval = false
                            )
                        }
                        refreshBrowserTabs()
                        refreshConnections()
                        return@launch
                    }
                    "2fa_code" -> {
                        _uiState.update {
                            it.copy(
                                approvalStep = "2fa_code",
                                approvalPromptHint = st.promptHint
                            )
                        }
                        return@launch
                    }
                    "captcha" -> {
                        _uiState.update {
                            it.copy(
                                approvalStep = "captcha",
                                approvalPromptHint = st.promptHint
                            )
                        }
                        return@launch
                    }
                }
            }
        }
    }

    fun openBrowserFallbackForApproval(approval: VaultApprovalRequest) {
        pushPollJob?.cancel()
        _uiState.update {
            it.copy(
                activeVaultApproval = null,
                approvalStep = "credentials",
                approvalPromptHint = null,
                approvalFeedbackMessage = null,
                isFulfillingApproval = false,
                isLiveBrowserOpen = true
            )
        }
        viewModelScope.launch {
            runCatching {
                apiClient.rejectVaultApproval(
                    approval.id,
                    L10n.tr("Reprise manuelle dans le navigateur", "Manual takeover in browser")
                )
            }
        }
    }

    fun rejectVaultRequest(approval: VaultApprovalRequest) {
        pushPollJob?.cancel()
        _uiState.update {
            it.copy(
                activeVaultApproval = null,
                approvalStep = "credentials",
                approvalPromptHint = null,
                mobileWebLoginApproval = null,
                approvalFeedbackMessage = null,
                isFulfillingApproval = false
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.rejectVaultApproval(approval.id) }
        }
    }

    private fun persistActiveMainCache() {
        val state = _uiState.value
        val cfg = state.config
        if (cfg.isDemoMode || cfg.serverUrl.isBlank() || state.activeThreadId != "main") return
        val snapshotMsgs = state.messages
        val hasMore = state.hasMoreMessages
        val oldest = state.oldestLoadedMessageId
        val url = cfg.serverUrl
        viewModelScope.launch(Dispatchers.IO) {
            messageCache.save(
                serverUrl = url,
                threadId = "main",
                messages = snapshotMsgs,
                hasMore = hasMore,
                nextBeforeId = oldest
            )
        }
    }

    private fun mergeRecentMessagesPage(
        existing: List<ChatMessage>,
        existingHasMore: Boolean,
        existingNextBefore: Long?,
        page: MessagesResponse
    ): Triple<List<ChatMessage>, Boolean, Long?> {
        val incoming = page.messages
        if (incoming.isEmpty()) {
            return Triple(emptyList(), false, null)
        }
        if (existing.isEmpty()) {
            return Triple(incoming, page.hasMore, page.nextBeforeId ?: incoming.firstOrNull()?.id)
        }
        val oldestIncomingId = incoming.first().id
        val overlaps = existing.any { it.id >= oldestIncomingId }
        if (!overlaps) {
            return Triple(incoming, page.hasMore, page.nextBeforeId ?: incoming.firstOrNull()?.id)
        }
        val olderPreserved = existing.filter { it.id < oldestIncomingId }
        val merged = (olderPreserved + incoming).distinctBy { it.id }.sortedBy { it.id }
        val hasMore = if (olderPreserved.isNotEmpty()) existingHasMore else page.hasMore
        val nextBefore = if (olderPreserved.isNotEmpty()) {
            existingNextBefore ?: olderPreserved.firstOrNull()?.id
        } else {
            page.nextBeforeId ?: merged.firstOrNull()?.id
        }
        return Triple(merged, hasMore, nextBefore)
    }

    fun refreshHealthAndMessages() {
        if (!canCallLiveHub()) return
        val threadId = _uiState.value.activeThreadId
        viewModelScope.launch {
            runCatching { apiClient.getHealth() }
                .onSuccess { h -> _uiState.update { it.copy(health = h) } }
            runCatching { apiClient.getMessages(threadId = threadId, limit = MESSAGES_PAGE_SIZE) }
                .onSuccess { page ->
                    if (_uiState.value.activeThreadId == threadId) {
                        _uiState.update { cur ->
                            val (merged, hasMore, nextBefore) = mergeRecentMessagesPage(
                                existing = cur.messages,
                                existingHasMore = cur.hasMoreMessages,
                                existingNextBefore = cur.oldestLoadedMessageId,
                                page = page
                            )
                            val activeRun = page.activeRun
                            cur.copy(
                                messages = merged,
                                hasLoadedMessages = true,
                                hasMoreMessages = hasMore,
                                oldestLoadedMessageId = nextBefore,
                                queuedMessages = page.queuedMessages,
                                steeringCapability = page.steeringCapability,
                                isSending = activeRun != null || cur.isSending,
                                streamingRunId = activeRun?.runId ?: cur.streamingRunId,
                                streamingText = if (activeRun != null && cur.streamingText.isEmpty()) activeRun.text else cur.streamingText,
                                streamingThought = if (activeRun != null && cur.streamingThought.isEmpty()) activeRun.thought else cur.streamingThought,
                                streamingTools = if (activeRun != null && cur.streamingTools.isEmpty()) activeRun.tools else cur.streamingTools
                            )
                        }
                        persistActiveMainCache()
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun loadOlderMessages() {
        if (!canCallLiveHub()) return
        val snapshot = _uiState.value
        if (snapshot.isLoadingOlderMessages || !snapshot.hasMoreMessages) return
        val cursor = snapshot.oldestLoadedMessageId ?: snapshot.messages.firstOrNull()?.id ?: return
        val threadId = snapshot.activeThreadId
        _uiState.update { it.copy(isLoadingOlderMessages = true) }
        viewModelScope.launch {
            runCatching {
                apiClient.getMessages(
                    threadId = threadId,
                    limit = MESSAGES_PAGE_SIZE,
                    beforeId = cursor
                )
            }.onSuccess { page ->
                if (_uiState.value.activeThreadId == threadId) {
                    _uiState.update { cur ->
                        val combined = (page.messages + cur.messages)
                            .distinctBy { it.id }
                            .sortedBy { it.id }
                        val nextHasMore = page.hasMore && page.messages.isNotEmpty()
                        val nextCursor = if (nextHasMore) {
                            page.nextBeforeId ?: combined.firstOrNull()?.id
                        } else {
                            null
                        }
                        cur.copy(
                            messages = combined,
                            hasMoreMessages = nextHasMore,
                            oldestLoadedMessageId = nextCursor,
                            isLoadingOlderMessages = false
                        )
                    }
                } else {
                    _uiState.update { it.copy(isLoadingOlderMessages = false) }
                }
            }.onFailure {
                _uiState.update { it.copy(isLoadingOlderMessages = false) }
            }
        }
    }

    // ---- Multi-Thread & Goals ----

    fun setThreadsOpen(open: Boolean, openCreateGoal: Boolean = false) {
        _uiState.update {
            it.copy(
                isThreadsOpen = open,
                threadsOpenCreateGoal = if (open) openCreateGoal else false,
                crossThreadSearchQuery = if (!open) "" else it.crossThreadSearchQuery,
                crossThreadSearchResults = if (!open) emptyList() else it.crossThreadSearchResults,
                isSearchingThreads = if (!open) false else it.isSearchingThreads
            )
        }
        if (open && canCallLiveHub()) {
            refreshThreads()
        }
    }

    fun searchMessagesCrossThread(rawQuery: String) {
        crossThreadSearchJob?.cancel()
        val query = rawQuery
        _uiState.update { it.copy(crossThreadSearchQuery = query) }
        val clean = query.trim()
        if (clean.length < 2) {
            _uiState.update { it.copy(crossThreadSearchResults = emptyList(), isSearchingThreads = false) }
            return
        }

        if (_uiState.value.config.isDemoMode) {
            val lower = clean.lowercase()
            val titleById = _uiState.value.threads.associate { it.id to it.title }
            val hits = demoMessagesByThread.flatMap { (tid, msgs) ->
                msgs.filter { it.text.lowercase().contains(lower) }.map { msg ->
                    val snippet = buildSearchSnippet(msg.text, lower)
                    CrossThreadSearchHit(
                        messageId = msg.id,
                        threadId = tid,
                        threadTitle = titleById[tid] ?: L10n.tr("Fil principal", "Main thread"),
                        role = msg.role,
                        snippet = snippet,
                        createdAt = msg.createdAt
                    )
                }
            }.sortedByDescending { it.createdAt }.take(20)
            _uiState.update { it.copy(crossThreadSearchResults = hits, isSearchingThreads = false) }
            return
        }

        _uiState.update { it.copy(isSearchingThreads = true) }
        crossThreadSearchJob = viewModelScope.launch {
            delay(250L)
            runCatching { apiClient.searchMessagesCrossThread(clean) }
                .onSuccess { results ->
                    if (_uiState.value.crossThreadSearchQuery.trim() == clean) {
                        _uiState.update { it.copy(crossThreadSearchResults = results, isSearchingThreads = false) }
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(isSearchingThreads = false) }
                }
        }
    }

    fun clearCrossThreadSearch() {
        crossThreadSearchJob?.cancel()
        _uiState.update {
            it.copy(
                crossThreadSearchQuery = "",
                crossThreadSearchResults = emptyList(),
                isSearchingThreads = false
            )
        }
    }

    private fun buildSearchSnippet(text: String, lowerQuery: String): String {
        val compact = text.replace(Regex("\\s+"), " ").trim()
        val idx = compact.lowercase().indexOf(lowerQuery)
        if (idx < 0) return compact.take(120)
        val start = (idx - 32).coerceAtLeast(0)
        val end = (idx + lowerQuery.length + 72).coerceAtMost(compact.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < compact.length) "…" else ""
        return prefix + compact.substring(start, end) + suffix
    }

    fun refreshThreads() {
        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.getThreads() }
                .onSuccess { list ->
                    if (list.isNotEmpty()) {
                        _uiState.update { it.copy(threads = list) }
                    }
                }
        }
    }

    fun selectThread(threadId: String) {
        val targetId = threadId.ifBlank { "main" }
        if (_uiState.value.config.isDemoMode) {
            val msgs = demoMessagesByThread[targetId].orEmpty()
            _uiState.update {
                it.copy(
                    activeThreadId = targetId,
                    messages = msgs,
                    hasLoadedMessages = true,
                    hasMoreMessages = false,
                    oldestLoadedMessageId = msgs.firstOrNull()?.id,
                    isLoadingOlderMessages = false,
                    streamingRunId = null,
                    streamingText = "",
                    streamingThought = "",
                    streamingTools = emptyList(),
                    isSending = false,
                    isThreadsOpen = false
                )
            }
            return
        }
        val cached = if (targetId == "main") {
            messageCache.load(_uiState.value.config.serverUrl, targetId)
        } else null
        _uiState.update {
            it.copy(
                activeThreadId = targetId,
                messages = cached?.messages.orEmpty(),
                hasLoadedMessages = cached != null && cached.messages.isNotEmpty(),
                hasMoreMessages = cached?.hasMore ?: false,
                oldestLoadedMessageId = cached?.nextBeforeId ?: cached?.messages?.firstOrNull()?.id,
                isLoadingOlderMessages = false,
                streamingRunId = null,
                streamingText = "",
                streamingThought = "",
                streamingTools = emptyList(),
                isSending = false,
                isThreadsOpen = false
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.getMessages(threadId = targetId, limit = MESSAGES_PAGE_SIZE) }
                .onSuccess { page ->
                    if (_uiState.value.activeThreadId == targetId) {
                        _uiState.update {
                            it.copy(
                                messages = page.messages,
                                hasLoadedMessages = true,
                                hasMoreMessages = page.hasMore,
                                oldestLoadedMessageId = page.nextBeforeId ?: page.messages.firstOrNull()?.id,
                                isLoadingOlderMessages = false
                            )
                        }
                        persistActiveMainCache()
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun createThread(title: String, kind: String = "chat", goalSummary: String = "") {
        val cleanTitle = title.trim()
        val cleanGoal = goalSummary.trim()
        if (cleanTitle.isEmpty()) return

        if (_uiState.value.config.isDemoMode) {
            val now = System.currentTimeMillis()
            val newId = "demo_${kind}_$now"
            val initialMsgs = if (kind == "goal") {
                listOf(
                    ChatMessage(
                        id = now,
                        threadId = newId,
                        role = "assistant",
                        text = buildString {
                            append(
                                L10n.tr(
                                    "Objectif **« $cleanTitle »** créé (mode démo).",
                                    "Goal **\"$cleanTitle\"** created (demo mode)."
                                )
                            )
                            if (cleanGoal.isNotEmpty()) {
                                append(L10n.tr("\n\nBrief retenu : *$cleanGoal*", "\n\nSaved brief: *$cleanGoal*"))
                            }
                            append(
                                L10n.tr(
                                    "\n\nDis-moi par quoi tu veux commencer ou active une veille proactive dédiée.",
                                    "\n\nTell me where you'd like to start, or turn on a dedicated proactive watcher."
                                )
                            )
                        },
                        createdAt = now
                    )
                )
            } else {
                emptyList()
            }
            demoMessagesByThread[newId] = initialMsgs
            val created = ThreadRecord(
                id = newId,
                title = cleanTitle,
                kind = kind,
                status = "active",
                goalSummary = cleanGoal,
                pinned = false,
                messageCount = initialMsgs.size,
                lastMessagePreview = initialMsgs.lastOrNull()?.text?.take(90).orEmpty(),
                createdAt = now,
                updatedAt = now
            )
            _uiState.update { state ->
                state.copy(
                    threads = state.threads + created,
                    activeThreadId = newId,
                    messages = initialMsgs,
                    isThreadsOpen = false
                )
            }
            return
        }

        viewModelScope.launch {
            runCatching { apiClient.createThread(cleanTitle, kind, cleanGoal) }
                .onSuccess { resp ->
                    val newThreadId = resp.thread?.id ?: _uiState.value.activeThreadId
                    _uiState.update { state ->
                        state.copy(
                            threads = resp.threads.ifEmpty {
                                resp.thread?.let { state.threads + it } ?: state.threads
                            },
                            activeThreadId = newThreadId,
                            messages = emptyList(),
                            streamingRunId = null,
                            streamingText = "",
                            streamingThought = "",
                            streamingTools = emptyList(),
                            isSending = false,
                            isThreadsOpen = false
                        )
                    }
                    refreshHealthAndMessages()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            errorMessage = err.message ?: L10n.tr("Impossible de créer le fil.", "Unable to create thread.")
                        )
                    }
                }
        }
    }

    fun renameThread(id: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty() || id == "main") return
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                state.copy(
                    threads = state.threads.map { t ->
                        if (t.id == id) t.copy(title = clean, updatedAt = System.currentTimeMillis()) else t
                    }
                )
            }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.patchThread(id, PatchThreadRequest(title = clean)) }
                .onSuccess { resp ->
                    if (resp.threads.isNotEmpty()) {
                        _uiState.update { it.copy(threads = resp.threads) }
                    } else {
                        refreshThreads()
                    }
                }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun deleteThread(id: String) {
        if (id == "main") return
        if (_uiState.value.config.isDemoMode) {
            demoMessagesByThread.remove(id)
            val wasActive = _uiState.value.activeThreadId == id
            _uiState.update { state ->
                val remaining = state.threads.filterNot { it.id == id }
                state.copy(
                    threads = remaining,
                    activeThreadId = if (wasActive) "main" else state.activeThreadId,
                    messages = if (wasActive) demoMessagesByThread["main"].orEmpty() else state.messages
                )
            }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.deleteThread(id) }
                .onSuccess { resp ->
                    val wasActive = _uiState.value.activeThreadId == id
                    _uiState.update { state ->
                        state.copy(
                            threads = resp.threads.ifEmpty { state.threads.filterNot { it.id == id } },
                            activeThreadId = if (wasActive) "main" else state.activeThreadId,
                            messages = if (wasActive) emptyList() else state.messages
                        )
                    }
                    if (wasActive) {
                        refreshHealthAndMessages()
                    }
                }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun refreshBrowserTabs() {
        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.getBrowserTabs() }
                .onSuccess { tabs -> _uiState.update { it.copy(browserTabs = tabs) } }
        }
    }

    fun refreshRoutines() {
        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.listRoutines() }
                .onSuccess { list -> _uiState.update { it.copy(routines = list) } }
        }
    }

    fun refreshRoutinePresets() {
        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.getRoutinePresets() }
                .onSuccess { presets ->
                    if (presets.isNotEmpty()) {
                        _uiState.update { it.copy(routinePresets = presets) }
                    }
                }
        }
    }

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        val images = _uiState.value.pendingImages
        if (text.isEmpty() && images.isEmpty()) return

        if (_uiState.value.config.isDemoMode) {
            handleDemoMessage(text)
            return
        }

        val threadId = _uiState.value.activeThreadId
        val displayText = text.ifEmpty { L10n.tr("(Image envoyée)", "(Image sent)") }
        val clientMessageId = java.util.UUID.randomUUID().toString()
        val wasAlreadySending = _uiState.value.isSending
        val optimisticMsg = ChatMessage(
            id = -(System.currentTimeMillis() * 1000L + (Math.random() * 999).toLong()),
            threadId = threadId,
            role = "user",
            text = displayText,
            images = images,
            clientMessageId = clientMessageId,
            deliveryStatus = "sending",
            createdAt = System.currentTimeMillis()
        )

        _uiState.update { state ->
            val nextMessages = upsertMessageInList(state.messages, optimisticMsg)
            state.copy(
                messages = nextMessages,
                hasLoadedMessages = true,
                isSending = true,
                streamingRichBlocks = if (wasAlreadySending) state.streamingRichBlocks else emptyList(),
                pendingImages = emptyList(),
                errorMessage = null
            )
        }
        viewModelScope.launch {
            runCatching {
                apiClient.sendMessageAsync(
                    text = displayText,
                    images = images,
                    threadId = threadId,
                    clientMessageId = clientMessageId
                )
            }.onSuccess { resp ->
                if (_uiState.value.activeThreadId == threadId) {
                    val normalizedDelivery = when (resp.delivery) {
                        "started" -> resp.userMessage.deliveryStatus ?: "sent"
                        else -> resp.delivery
                    }
                    val persisted = resp.userMessage.copy(deliveryStatus = normalizedDelivery)
                    _uiState.update { state ->
                        val next = upsertMessageInList(state.messages, persisted)
                        val cancelled = resp.delivery == "cancelled"
                        state.copy(
                            messages = next,
                            hasLoadedMessages = true,
                            oldestLoadedMessageId = state.oldestLoadedMessageId ?: next.firstOrNull()?.id,
                            steeringCapability = resp.steeringCapability,
                            isSending = if (cancelled) false else state.isSending,
                            streamingRunId = if (cancelled) null else (resp.runId ?: state.streamingRunId),
                            streamingText = if (cancelled) "" else state.streamingText,
                            streamingThought = if (cancelled) "" else state.streamingThought,
                            streamingTools = if (cancelled) emptyList() else state.streamingTools
                        )
                    }
                    persistActiveMainCache()
                }
            }.onFailure { err ->
                reportClientError("send_message", err.message ?: "sendMessage failed")
                val authNotice = if (isAuthErrorMessage(err.message)) {
                    buildAuthRequiredNoticeForActiveEngine()
                } else {
                    null
                }
                _uiState.update { state ->
                    val marked = state.messages.map { m ->
                        if (m.clientMessageId == clientMessageId) m.copy(deliveryStatus = "cancelled") else m
                    }
                    state.copy(
                        messages = marked,
                        isSending = if (wasAlreadySending) state.isSending else false,
                        errorMessage = if (authNotice != null) {
                            null
                        } else {
                            err.message ?: L10n.tr("Impossible d'envoyer le message", "Unable to send message")
                        },
                        engineAuthRequired = authNotice ?: state.engineAuthRequired
                    )
                }
                if (authNotice != null) {
                    refreshEngines()
                }
            }
        }
    }

    fun prioritizeQueuedMessage(queueId: String) {
        if (queueId.isBlank()) return
        viewModelScope.launch {
            runCatching { apiClient.prioritizeQueuedMessage(queueId) }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun cancelQueuedMessage(queueId: String) {
        if (queueId.isBlank()) return
        viewModelScope.launch {
            runCatching { apiClient.cancelQueuedMessage(queueId) }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun cancelCurrentRun() {
        val threadId = _uiState.value.activeThreadId
        viewModelScope.launch {
            runCatching { apiClient.cancelRun(threadId) }
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isSending = false,
                            streamingRunId = null,
                            streamingText = "",
                            streamingThought = "",
                            streamingTools = emptyList()
                        )
                    }
                }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun notifyTakeoverDone() {
        val threadId = _uiState.value.activeThreadId
        _uiState.update { it.copy(isLiveBrowserOpen = false, isSending = true, errorMessage = null) }
        viewModelScope.launch {
            runCatching { apiClient.notifyTakeoverDone(threadId) }
                .onSuccess { resp ->
                    if (_uiState.value.activeThreadId == threadId) {
                        _uiState.update { state ->
                            var next = state.messages
                            if (next.none { it.id == resp.userMessage.id }) next = next + resp.userMessage
                            if (next.none { it.id == resp.assistantMessage.id }) next = next + resp.assistantMessage
                            state.copy(messages = next, isSending = false)
                        }
                    } else {
                        _uiState.update { it.copy(isSending = false) }
                    }
                    refreshBrowserTabs()
                    refreshThreads()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isSending = false, errorMessage = err.message) }
                }
        }
    }

    fun addImageFromUri(uri: Uri) {
        viewModelScope.launch {
            val attachment = withContext(Dispatchers.IO) { encodeUriToJpegBase64(uri) }
            if (attachment != null) {
                _uiState.update { it.copy(pendingImages = it.pendingImages + attachment) }
            } else {
                _uiState.update {
                    it.copy(
                        errorMessage = L10n.tr(
                            "Impossible de lire l'image sélectionnée",
                            "Unable to read the selected image"
                        )
                    )
                }
            }
        }
    }

    fun removePendingImage(index: Int) {
        _uiState.update { state ->
            state.copy(pendingImages = state.pendingImages.filterIndexed { i, _ -> i != index })
        }
    }

    fun setLiveBrowserOpen(open: Boolean) {
        if (open && _uiState.value.config.isDemoMode) {
            _uiState.update {
                it.copy(
                    errorMessage = L10n.tr(
                        "Le navigateur en direct fonctionne avec ton serveur privé Ruzu. Appuie sur « Connecter mon serveur → » pour l'activer.",
                        "Live browser works with your private Ruzu server. Tap \"Connect my server →\" to enable it."
                    )
                )
            }
            return
        }
        val wasGoogleFlow = _uiState.value.isGoogleSignInFlow
        if (!open && wasGoogleFlow) {
            finishGoogleSignIn()
            return
        }
        val wasEngineAuthFlow = _uiState.value.isEngineAuthBrowserFlow
        if (!open && wasEngineAuthFlow) {
            finishEngineAuthBrowserFlow()
            return
        }
        _uiState.update { it.copy(isLiveBrowserOpen = open) }
        if (open) {
            refreshBrowserTabs()
        } else {
            refreshGpmExtension()
        }
    }

    fun setExtensionsOpen(open: Boolean) {
        if (open) {
            openSettings(focusEngines = false, initialTab = 2)
            return
        }
        _uiState.update {
            it.copy(
                isExtensionsOpen = false,
                extensionStatusMessage = null,
                lastCreatedWebhookSecret = null
            )
        }
    }

    suspend fun fetchRichImageBytes(downloadPath: String): ByteArray? {
        if (!canCallLiveHub()) return null
        val key = downloadPath.trim()
        if (key.isEmpty()) return null
        synchronized(richImageCache) {
            richImageCache[key]?.let { return it }
        }
        val bytes = runCatching { apiClient.fetchArtifactBytes(key) }.getOrNull() ?: return null
        synchronized(richImageCache) {
            if (richImageCache.size >= 24) {
                val oldest = richImageCache.keys.firstOrNull()
                if (oldest != null) richImageCache.remove(oldest)
            }
            richImageCache[key] = bytes
        }
        return bytes
    }

    // ---- Omnichannel External Channels (Telegram, Webhook / WhatsApp) ----

    fun refreshChannels() {
        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.getChannels() }
                .onSuccess { list -> _uiState.update { it.copy(externalChannels = list) } }
        }
    }

    fun setupTelegramChannel(
        botToken: String,
        displayName: String? = null,
        forwardWatchers: Boolean = true,
        forwardSentinel: Boolean = true
    ) {
        val cleanToken = botToken.trim()
        if (cleanToken.isEmpty()) return
        if (_uiState.value.config.isDemoMode) {
            val now = System.currentTimeMillis()
            val code = generateDemoPairingCode()
            val cleanName = displayName?.trim()?.ifEmpty { null } ?: "Telegram · @ruzu_demo_bot"
            val updatedChannel = ExternalChannelView(
                id = "telegram",
                kind = "telegram",
                displayName = cleanName,
                enabled = true,
                connected = true,
                botUsername = "ruzu_demo_bot",
                ownerLinked = false,
                pairingCode = code,
                pairingExpiresAt = now + 600_000L,
                forwardWatchers = forwardWatchers,
                forwardSentinel = forwardSentinel,
                createdAt = now,
                updatedAt = now
            )
            _uiState.update { state ->
                val withoutOld = state.externalChannels.filterNot { it.kind == "telegram" }
                state.copy(
                    externalChannels = listOf(updatedChannel) + withoutOld,
                    extensionStatusMessage = L10n.tr(
                        "Bot Telegram connecté (démo) · envoie /pair $code au bot.",
                        "Telegram bot connected (demo) · send /pair $code to the bot."
                    )
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isBusyChannel = true,
                extensionStatusMessage = L10n.tr("Vérification du bot Telegram…", "Checking Telegram bot…")
            )
        }
        viewModelScope.launch {
            runCatching {
                apiClient.setupTelegramChannel(
                    TelegramSetupRequest(
                        botToken = cleanToken,
                        displayName = displayName?.trim()?.ifEmpty { null },
                        forwardWatchers = forwardWatchers,
                        forwardSentinel = forwardSentinel
                    )
                )
            }.onSuccess { resp ->
                val codeMsg = resp.pairingCode?.takeIf { it.isNotBlank() }
                    ?.let { L10n.tr(" · Code : $it", " · Code: $it") }
                    .orEmpty()
                _uiState.update { state ->
                    val nextList = when {
                        resp.channels.isNotEmpty() -> resp.channels
                        resp.channel != null -> state.externalChannels.filterNot { it.id == resp.channel.id } + resp.channel
                        else -> state.externalChannels
                    }
                    state.copy(
                        isBusyChannel = false,
                        externalChannels = nextList,
                        extensionStatusMessage = L10n.tr(
                            "Bot Telegram configuré$codeMsg",
                            "Telegram bot configured$codeMsg"
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusyChannel = false,
                        extensionStatusMessage = err.message
                            ?: L10n.tr("Impossible de connecter le bot Telegram.", "Unable to connect Telegram bot.")
                    )
                }
            }
        }
    }

    fun regenerateTelegramPairingCode() {
        if (_uiState.value.config.isDemoMode) {
            val now = System.currentTimeMillis()
            val code = generateDemoPairingCode()
            _uiState.update { state ->
                state.copy(
                    externalChannels = state.externalChannels.map { ch ->
                        if (ch.kind == "telegram") {
                            ch.copy(
                                pairingCode = code,
                                pairingExpiresAt = now + 600_000L,
                                updatedAt = now
                            )
                        } else ch
                    },
                    extensionStatusMessage = L10n.tr(
                        "Nouveau code d'appairage Telegram généré : $code (démo).",
                        "New Telegram pairing code generated: $code (demo)."
                    )
                )
            }
            return
        }
        _uiState.update { it.copy(isBusyChannel = true, extensionStatusMessage = null) }
        viewModelScope.launch {
            runCatching { apiClient.regenerateTelegramPairingCode() }
                .onSuccess { resp ->
                    val code = resp.pairingCode.orEmpty()
                    _uiState.update { state ->
                        val nextList = when {
                            resp.channels.isNotEmpty() -> resp.channels
                            code.isNotEmpty() -> state.externalChannels.map { ch ->
                                if (ch.kind == "telegram") {
                                    ch.copy(pairingCode = code, pairingExpiresAt = resp.pairingExpiresAt)
                                } else ch
                            }
                            else -> state.externalChannels
                        }
                        state.copy(
                            isBusyChannel = false,
                            externalChannels = nextList,
                            extensionStatusMessage = if (code.isNotBlank()) {
                                L10n.tr("Nouveau code d'appairage : $code", "New pairing code: $code")
                            } else {
                                L10n.tr("Code régénéré.", "Code regenerated.")
                            }
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyChannel = false,
                            extensionStatusMessage = err.message
                                ?: L10n.tr("Impossible de régénérer le code Telegram.", "Unable to regenerate Telegram code.")
                        )
                    }
                }
        }
    }

    fun setupWebhookChannel(
        displayName: String,
        webhookUrl: String,
        secret: String? = null,
        forwardWatchers: Boolean = true,
        forwardSentinel: Boolean = true
    ) {
        val cleanName = displayName.trim()
        val cleanUrl = webhookUrl.trim()
        if (cleanName.isEmpty() || cleanUrl.isEmpty()) return

        if (_uiState.value.config.isDemoMode) {
            val now = System.currentTimeMillis()
            val newId = "webhook_demo_${now % 10000}"
            val generatedSecret = secret?.trim()?.ifEmpty { null } ?: "whsec_demo_${(now % 999999)}"
            val created = ExternalChannelView(
                id = newId,
                kind = "webhook",
                displayName = cleanName,
                enabled = true,
                connected = true,
                webhookUrl = cleanUrl,
                inboundPath = "/api/channels/webhook/$newId/inbound",
                hasSecret = true,
                forwardWatchers = forwardWatchers,
                forwardSentinel = forwardSentinel,
                createdAt = now,
                updatedAt = now
            )
            _uiState.update { state ->
                state.copy(
                    externalChannels = state.externalChannels + created,
                    lastCreatedWebhookSecret = generatedSecret,
                    extensionStatusMessage = L10n.tr(
                        "Pont « $cleanName » ajouté avec signature sécurisée (démo).",
                        "Bridge \"$cleanName\" added with signed webhooks (demo)."
                    )
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isBusyChannel = true,
                extensionStatusMessage = L10n.tr("Configuration du webhook…", "Setting up webhook…")
            )
        }
        viewModelScope.launch {
            runCatching {
                apiClient.setupWebhookChannel(
                    WebhookSetupRequest(
                        displayName = cleanName,
                        webhookUrl = cleanUrl,
                        secret = secret?.trim()?.ifEmpty { null },
                        forwardWatchers = forwardWatchers,
                        forwardSentinel = forwardSentinel
                    )
                )
            }.onSuccess { resp ->
                _uiState.update { state ->
                    val nextList = when {
                        resp.channels.isNotEmpty() -> resp.channels
                        resp.channel != null -> state.externalChannels + resp.channel
                        else -> state.externalChannels
                    }
                    state.copy(
                        isBusyChannel = false,
                        externalChannels = nextList,
                        lastCreatedWebhookSecret = resp.signingSecret?.takeIf { it.isNotBlank() },
                        extensionStatusMessage = L10n.tr(
                            "Pont « $cleanName » connecté · signature sécurisée activée.",
                            "Bridge \"$cleanName\" connected · signed webhooks enabled."
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusyChannel = false,
                        extensionStatusMessage = err.message
                            ?: L10n.tr("Impossible d'ajouter le webhook.", "Unable to add webhook.")
                    )
                }
            }
        }
    }

    fun updateChannel(
        id: String,
        enabled: Boolean? = null,
        forwardWatchers: Boolean? = null,
        forwardSentinel: Boolean? = null
    ) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                state.copy(
                    externalChannels = state.externalChannels.map { ch ->
                        if (ch.id == id) {
                            ch.copy(
                                enabled = enabled ?: ch.enabled,
                                forwardWatchers = forwardWatchers ?: ch.forwardWatchers,
                                forwardSentinel = forwardSentinel ?: ch.forwardSentinel,
                                updatedAt = System.currentTimeMillis()
                            )
                        } else ch
                    }
                )
            }
            return
        }
        viewModelScope.launch {
            runCatching {
                apiClient.patchChannel(
                    id,
                    ChannelPatchRequest(
                        enabled = enabled,
                        forwardWatchers = forwardWatchers,
                        forwardSentinel = forwardSentinel
                    )
                )
            }.onSuccess { resp ->
                _uiState.update { state ->
                    val nextList = when {
                        resp.channels.isNotEmpty() -> resp.channels
                        resp.channel != null -> state.externalChannels.map { if (it.id == id) resp.channel else it }
                        else -> state.externalChannels
                    }
                    state.copy(externalChannels = nextList)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        extensionStatusMessage = err.message
                            ?: L10n.tr("Mise à jour du canal impossible.", "Unable to update channel.")
                    )
                }
            }
        }
    }

    fun deleteChannel(id: String) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                state.copy(
                    externalChannels = state.externalChannels.filterNot { it.id == id },
                    extensionStatusMessage = L10n.tr("Canal externe déconnecté (démo).", "External channel disconnected (demo).")
                )
            }
            return
        }
        _uiState.update { it.copy(isBusyChannel = true) }
        viewModelScope.launch {
            runCatching { apiClient.deleteChannel(id) }
                .onSuccess { resp ->
                    _uiState.update { state ->
                        state.copy(
                            isBusyChannel = false,
                            externalChannels = resp.channels.ifEmpty { state.externalChannels.filterNot { it.id == id } },
                            extensionStatusMessage = L10n.tr(
                                "Canal externe supprimé et secrets effacés.",
                                "External channel removed and secrets cleared."
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyChannel = false,
                            extensionStatusMessage = err.message
                                ?: L10n.tr("Suppression du canal impossible.", "Unable to delete channel.")
                        )
                    }
                }
        }
    }

    private fun generateDemoPairingCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val suffix = (1..6).map { alphabet.random() }.joinToString("")
        return "RUZU-$suffix"
    }

    fun setRoutinesOpen(open: Boolean) {
        _uiState.update {
            it.copy(
                isRoutinesOpen = open,
                quietHoursStatusMessage = if (!open) null else it.quietHoursStatusMessage
            )
        }
        if (open && !_uiState.value.config.isDemoMode) {
            refreshRoutines()
            refreshRoutinePresets()
            refreshNotificationPrefs()
        }
    }

    fun setMemoryActivityOpen(open: Boolean) {
        if (open) {
            openMemoryActivity(0)
        } else {
            _uiState.update {
                it.copy(
                    isMemoryActivityOpen = false,
                    profileStatusMessage = null,
                    memoryStatusMessage = null
                )
            }
        }
    }

    fun openMemoryActivity(initialTab: Int = 0) {
        _uiState.update {
            it.copy(
                isMemoryActivityOpen = true,
                memoryInitialTab = initialTab.coerceIn(0, 2),
                profileStatusMessage = null,
                memoryStatusMessage = null
            )
        }
        if (!_uiState.value.config.isDemoMode) {
            refreshMemories()
            refreshProfile()
            refreshActivity()
            refreshArtifacts()
        }
    }

    fun setPermissionsOpen(open: Boolean) {
        _uiState.update {
            it.copy(
                isPermissionsOpen = open,
                pushTestStatus = if (!open) null else it.pushTestStatus
            )
        }
    }

    fun sendTestPush() {
        if (_uiState.value.config.isDemoMode) {
            val posted = DotNotifications.showAlert(
                context = getApplication(),
                title = L10n.tr("Ruzu · Test de notification", "Ruzu · Test notification"),
                body = L10n.tr(
                    "Les notifications temps réel fonctionnent ! Appuie ici pour revenir aux autorisations.",
                    "Real-time notifications work! Tap here to return to permissions."
                ),
                openBrowser = false,
                channel = "routines",
                deepLink = "ruzu://permissions",
                type = "test"
            )
            _uiState.update {
                it.copy(
                    isSendingTestPush = false,
                    pushTestStatus = if (posted) {
                        L10n.tr(
                            "Notification test envoyée ! Vérifie la barre de notifications Android.",
                            "Test notification sent! Check your Android notification shade."
                        )
                    } else {
                        L10n.tr(
                            "Notifications désactivées sur cet appareil — active-les ci-dessus puis réessaie.",
                            "Notifications are disabled on this device — turn them on above and try again."
                        )
                    }
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isSendingTestPush = true,
                pushTestStatus = L10n.tr("Envoi d'une notification test…", "Sending test notification…")
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.sendTestPush() }
                .onSuccess { resp ->
                    val parts = buildList {
                        if (resp.sent.fcm > 0) add("${resp.sent.fcm} Android")
                        if (resp.sent.apns > 0) add("${resp.sent.apns} iOS")
                        if (resp.sent.web > 0) add("${resp.sent.web} Web")
                        if (resp.sent.telegram > 0) add("${resp.sent.telegram} Telegram")
                        if (resp.sent.webhook > 0) add("${resp.sent.webhook} Webhook")
                    }
                    val detail = resp.detailsText()
                    val statusMsg = when {
                        parts.isNotEmpty() -> L10n.tr(
                            "Test envoyé (${parts.joinToString(", ")})${detail?.let { " · $it" }.orEmpty()}.",
                            "Test sent (${parts.joinToString(", ")})${detail?.let { " · $it" }.orEmpty()}."
                        )
                        !detail.isNullOrBlank() -> detail
                        else -> L10n.tr(
                            "Requête envoyée à ton serveur privé (aucun appareil push enregistré — vérifie les autorisations).",
                            "Request sent to your private server (no push device registered — check permissions)."
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isSendingTestPush = false,
                            pushTestStatus = statusMsg
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSendingTestPush = false,
                            pushTestStatus = L10n.tr(
                                "Échec : ${err.message ?: "serveur injoignable"}",
                                "Failed: ${err.message ?: "server unreachable"}"
                            )
                        )
                    }
                }
        }
    }

    // ---- Native Deep Links & Android App Links ----

    fun handleDeepLink(destination: RuzuDestination) {
        when (destination) {
            is RuzuDestination.Pair -> {
                closeAllSheets()
                pairFromQrPayload(destination.rawUri)
                return
            }
            is RuzuDestination.OAuthCallback -> {
                closeAllSheets()
                handleOAuthCallback(
                    status = destination.status,
                    code = destination.code,
                    state = destination.state,
                    oauthError = destination.error,
                    provider = destination.provider
                )
                return
            }
            else -> Unit
        }

        val cfg = _uiState.value.config
        if (!cfg.isConfigured && !cfg.isDemoMode) {
            pendingDestination = destination
            return
        }

        dispatchConfiguredDestination(destination)
    }

    private fun consumePendingDestinationIfReady() {
        val next = pendingDestination ?: return
        val cfg = _uiState.value.config
        if (!cfg.isConfigured && !cfg.isDemoMode) return
        pendingDestination = null
        dispatchConfiguredDestination(next)
    }

    private fun closeAllSheets() {
        _uiState.update {
            it.copy(
                isThreadsOpen = false,
                isLiveBrowserOpen = false,
                isExtensionsOpen = false,
                isMemoryActivityOpen = false,
                isRoutinesOpen = false,
                isSettingsOpen = false,
                isPermissionsOpen = false
            )
        }
    }

    private fun dispatchConfiguredDestination(destination: RuzuDestination) {
        // When the loopback OAuth relay redirects Chrome back via `ruzu://engines?auth=relay`,
        // keep the active SettingsSheet & in-flight OAuth completion session 100% untouched!
        if (destination is RuzuDestination.Settings && destination.isAuthRelayReturn) {
            _uiState.update { state ->
                state.copy(
                    isSettingsOpen = true,
                    isExtensionsOpen = false,
                    settingsInitialTab = 0,
                    settingsFocusEngines = true
                )
            }
            if (canCallLiveHub()) {
                refreshEngines()
            }
            return
        }
        closeAllSheets()
        when (destination) {
            is RuzuDestination.Pair -> pairFromQrPayload(destination.rawUri)
            is RuzuDestination.OAuthCallback -> handleOAuthCallback(
                status = destination.status,
                code = destination.code,
                state = destination.state,
                oauthError = destination.error,
                provider = destination.provider
            )
            is RuzuDestination.Thread -> selectThread(destination.threadId)
            is RuzuDestination.Threads -> setThreadsOpen(true, openCreateGoal = destination.openCreateGoal)
            is RuzuDestination.Approval -> openApprovalById(destination.approvalId)
            RuzuDestination.LiveBrowser -> setLiveBrowserOpen(true)
            RuzuDestination.Routines -> setRoutinesOpen(true)
            RuzuDestination.Extensions -> setExtensionsOpen(true)
            is RuzuDestination.Memory -> openMemoryActivity(destination.tabIndex)
            is RuzuDestination.Settings -> openSettings(destination.focusEngines)
            RuzuDestination.Permissions -> setPermissionsOpen(true)
            RuzuDestination.Voice -> _uiState.update { it.copy(pendingVoiceTrigger = true) }
            is RuzuDestination.Share -> receiveSharedContent(destination.text, null)
        }
    }

    fun consumePendingVoiceTrigger() {
        _uiState.update { it.copy(pendingVoiceTrigger = false) }
    }

    fun showTransientMessage(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    private fun openApprovalById(approvalId: String) {
        if (_uiState.value.config.isDemoMode) {
            val demoApproval = VaultApprovalRequest(
                id = approvalId.ifBlank { "demo-sentinel" },
                domain = "sentinel",
                reason = L10n.tr(
                    "Validation Sentinel ouverte via lien natif :",
                    "Sentinel approval opened via direct link:"
                ),
                kind = "choice",
                title = L10n.tr("Validation · Envoi d'email", "Approval · Send email"),
                allowCancel = true,
                previewFields = listOf(
                    VaultPreviewField(
                        L10n.tr("À", "To"),
                        L10n.tr("alex@exemple.fr", "alex@example.com")
                    ),
                    VaultPreviewField(
                        L10n.tr("Objet", "Subject"),
                        L10n.tr("Point projet de demain", "Tomorrow's project sync")
                    ),
                    VaultPreviewField(
                        L10n.tr("Aperçu", "Preview"),
                        L10n.tr(
                            "Bonjour Alex, je te confirme notre appel demain à 10h.",
                            "Hi Alex, confirming our call tomorrow at 10 AM."
                        )
                    )
                ),
                choices = listOf(
                    VaultChoiceOption(
                        "approve",
                        L10n.tr("Envoyer l'email", "Send email"),
                        L10n.tr("Envoi immédiat via Gmail", "Send immediately via Gmail"),
                        false
                    ),
                    VaultChoiceOption(
                        "draft",
                        L10n.tr("Enregistrer en brouillon", "Save as draft"),
                        L10n.tr("Aucun envoi immédiat", "Do not send yet"),
                        false
                    )
                ),
                hubPublicKeySpkiB64 = ""
            )
            _uiState.update {
                it.copy(
                    activeVaultApproval = demoApproval,
                    approvalStep = "choice",
                    approvalPromptHint = demoApproval.reason,
                    approvalFeedbackMessage = null,
                    isFulfillingApproval = false
                )
            }
            return
        }

        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.getPendingVaultApprovals() }
                .onSuccess { list ->
                    val target = list.firstOrNull { it.id == approvalId } ?: list.firstOrNull()
                    if (target != null) {
                        pushPollJob?.cancel()
                        val step = stepForApprovalKind(target.kind)
                        val hint = target.promptHint?.takeIf { it.isNotBlank() }
                            ?: if (step != "credentials") target.reason.takeIf { it.isNotBlank() } else null
                        _uiState.update {
                            it.copy(
                                activeVaultApproval = target,
                                approvalStep = step,
                                approvalPromptHint = hint,
                                mobileWebLoginApproval = null,
                                approvalFeedbackMessage = null,
                                isFulfillingApproval = false
                            )
                        }
                        if (step == "2fa_push") {
                            startPushApprovalPolling(target.id)
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                errorMessage = L10n.tr(
                                    "Cette validation Sentinel a déjà été traitée ou a expiré.",
                                    "This Sentinel approval has already been handled or expired."
                                )
                            )
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            errorMessage = err.message
                                ?: L10n.tr("Impossible de charger la validation.", "Unable to load approval.")
                        )
                    }
                }
        }
    }

    // ---- Artifacts & Files ----

    fun refreshArtifacts() {
        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.getArtifacts() }
                .onSuccess { list -> _uiState.update { it.copy(artifacts = list) } }
        }
    }

    fun downloadAndShareArtifact(artifact: ArtifactRecord) {
        val safeName = artifact.filename
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .ifBlank { L10n.tr("fichier_${artifact.id}", "file_${artifact.id}") }
        val cacheDir = File(getApplication<Application>().cacheDir, "artifacts")
        val targetFile = File(cacheDir, safeName)

        if (_uiState.value.config.isDemoMode) {
            viewModelScope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        cacheDir.mkdirs()
                        targetFile.writeText(buildDemoArtifactContent(artifact), Charsets.UTF_8)
                    }
                    targetFile
                }.onSuccess { file ->
                    _uiState.update {
                        it.copy(
                            pendingArtifactShare = PendingArtifactShare(
                                file = file,
                                mimeType = artifact.mimeType.ifBlank { "text/plain" },
                                title = artifact.title.ifBlank { artifact.filename }
                            )
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            errorMessage = err.message
                                ?: L10n.tr("Impossible de préparer le fichier.", "Unable to prepare file.")
                        )
                    }
                }
            }
            return
        }

        _uiState.update { it.copy(downloadingArtifactId = artifact.id) }
        viewModelScope.launch {
            runCatching { apiClient.downloadArtifactToFile(artifact, targetFile) }
                .onSuccess { file ->
                    _uiState.update {
                        it.copy(
                            downloadingArtifactId = null,
                            pendingArtifactShare = PendingArtifactShare(
                                file = file,
                                mimeType = artifact.mimeType.ifBlank { "application/octet-stream" },
                                title = artifact.title.ifBlank { artifact.filename }
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            downloadingArtifactId = null,
                            errorMessage = err.message
                                ?: L10n.tr("Téléchargement impossible.", "Download failed.")
                        )
                    }
                }
        }
    }

    fun consumePendingArtifactShare() {
        _uiState.update { it.copy(pendingArtifactShare = null) }
    }

    fun deleteArtifact(id: String) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                state.copy(artifacts = state.artifacts.filterNot { it.id == id })
            }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.deleteArtifact(id) }
                .onSuccess { list -> _uiState.update { it.copy(artifacts = list) } }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    // ---- Hands-Free Voice & Multi-ACP Engines ----

    fun toggleAutoReadAloud() {
        _uiState.update { it.copy(autoReadAloud = !it.autoReadAloud) }
    }

    fun consumePendingAutoReadMessage() {
        _uiState.update { it.copy(pendingAutoReadMessage = null) }
    }

    fun refreshEngines() {
        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.getEngines() }
                .onSuccess { resp ->
                    _uiState.update { state ->
                        val nextActive = resp.active.ifBlank { state.activeEngineId }
                        val nextEngines = resp.engines.ifEmpty { state.engines }
                        val activeObj = nextEngines.firstOrNull { it.id == nextActive }
                        val clearRequired = state.engineAuthRequired != null &&
                            (nextActive != state.engineAuthRequired.engineId || activeObj?.hasCredentials == true)
                        state.copy(
                            activeEngineId = nextActive,
                            engines = nextEngines,
                            engineAuthRequired = if (clearRequired) null else state.engineAuthRequired
                        )
                    }
                }
        }
    }

    fun selectEngine(id: String) {
        val target = _uiState.value.engines.firstOrNull { it.id == id }
        val isSelectable = target == null || target.installed || target.id == "agy"
        if (!isSelectable) return

        // Never silently switch to an installed engine that has no credentials — guide sign-in instead.
        if (target != null && !target.hasCredentials) {
            openEngineAuth(id)
            return
        }
        if (id == _uiState.value.activeEngineId) return

        if (_uiState.value.config.isDemoMode) {
            val chosen = target ?: return
            _uiState.update {
                it.copy(
                    activeEngineId = id,
                    engineAuthRequired = null,
                    engineAuthSuccessNonce = it.engineAuthSuccessNonce + 1,
                    engineStatusMessage = L10n.tr(
                        "IA basculée sur ${chosen.name} (mode démo).",
                        "Switched AI to ${chosen.name} (demo mode)."
                    )
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isSwitchingEngine = true,
                engineStatusMessage = L10n.tr("Changement d'IA en cours…", "Switching AI…")
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.setActiveEngine(id) }
                .onSuccess { resp ->
                    if (!resp.ok && resp.code == "AUTH_REQUIRED") {
                        val targetId = resp.engineId?.takeIf { it.isNotBlank() } ?: id
                        _uiState.update { state ->
                            state.copy(
                                isSwitchingEngine = false,
                                engines = resp.engines.ifEmpty { state.engines },
                                engineStatusMessage = null
                            )
                        }
                        openEngineAuth(targetId)
                        return@onSuccess
                    }
                    if (!resp.ok) {
                        _uiState.update {
                            it.copy(
                                isSwitchingEngine = false,
                                engineStatusMessage = resp.error
                                    ?: L10n.tr("Impossible de changer d'IA.", "Unable to switch AI.")
                            )
                        }
                        return@onSuccess
                    }
                    val nextActive = resp.active.ifBlank { id }
                    val nextEngines = resp.engines.ifEmpty { _uiState.value.engines }
                    val activeName = nextEngines.firstOrNull { it.id == nextActive }?.name ?: nextActive
                    _uiState.update {
                        it.copy(
                            isSwitchingEngine = false,
                            activeEngineId = nextActive,
                            engines = nextEngines,
                            engineAuthRequired = null,
                            engineAuthSuccessNonce = it.engineAuthSuccessNonce + 1,
                            engineStatusMessage = L10n.tr("IA active : $activeName.", "Active AI: $activeName.")
                        )
                    }
                    refreshHealthAndMessages()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSwitchingEngine = false,
                            engineStatusMessage = err.message
                                ?: L10n.tr("Impossible de changer d'IA.", "Unable to switch AI.")
                        )
                    }
                }
        }
    }

    fun openEngineAuth(engineId: String) {
        val currentSession = _uiState.value.engineAuthSession
        if (currentSession != null && currentSession.engineId != engineId && currentSession.status == "pending") {
            engineAuthPollJob?.cancel()
            engineAuthPollJob = null
            if (canCallLiveHub() && !currentSession.sessionId.isNullOrBlank()) {
                viewModelScope.launch {
                    apiClient.cancelEngineAuth(currentSession.engineId, currentSession.sessionId)
                }
            }
        }
        _uiState.update { state ->
            val keepSession = state.engineAuthSession?.takeIf { it.engineId == engineId && it.status == "pending" }
            state.copy(
                engineAuthSheetEngineId = engineId,
                engineAuthSession = keepSession,
                isStartingEngineAuth = false,
                isCompletingEngineAuth = false
            )
        }
    }

    private fun stopLoopbackOAuthRelay() {
        val relay = loopbackOAuthRelay
        loopbackOAuthRelay = null
        relay?.stop()
    }

    fun dismissEngineAuth() {
        engineAuthPollJob?.cancel()
        engineAuthPollJob = null
        stopLoopbackOAuthRelay()
        val pending = _uiState.value.engineAuthSession
        if (pending != null && pending.status == "pending" && !pending.sessionId.isNullOrBlank() && canCallLiveHub()) {
            viewModelScope.launch {
                apiClient.cancelEngineAuth(pending.engineId, pending.sessionId)
            }
        }
        _uiState.update {
            it.copy(
                engineAuthSheetEngineId = null,
                engineAuthSession = null,
                isStartingEngineAuth = false,
                isCompletingEngineAuth = false,
                isEngineAuthBrowserFlow = false
            )
        }
    }

    fun startEngineOAuth(engineId: String, openInBrowser: Boolean) {
        if (_uiState.value.config.isDemoMode) {
            val target = _uiState.value.engines.firstOrNull { it.id == engineId } ?: return
            val hint = when (engineId) {
                "codex" -> "ChatGPT ✓"
                "claude" -> "Claude ✓"
                "agy" -> "Google ✓"
                else -> L10n.tr("Connecté ✓", "Signed in ✓")
            }
            _uiState.update { state ->
                state.copy(
                    activeEngineId = engineId,
                    engines = state.engines.map {
                        if (it.id == engineId) {
                            it.copy(
                                installed = true,
                                hasCredentials = true,
                                authMethod = "oauth",
                                credentialHint = hint
                            )
                        } else it
                    },
                    engineAuthSheetEngineId = null,
                    engineAuthSession = null,
                    engineAuthRequired = null,
                    engineAuthSuccessNonce = state.engineAuthSuccessNonce + 1,
                    engineStatusMessage = L10n.tr(
                        "${target.name} connecté et activé ($hint · démo).",
                        "${target.name} connected and active ($hint · demo)."
                    )
                )
            }
            return
        }

        engineAuthPollJob?.cancel()
        engineAuthPollJob = null
        stopLoopbackOAuthRelay()
        _uiState.update {
            it.copy(
                isStartingEngineAuth = true,
                engineAuthSession = EngineAuthSessionUi(
                    engineId = engineId,
                    openedInBrowser = openInBrowser,
                    browserAvailable = it.health?.browserReady != false,
                    status = "starting"
                )
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.startEngineAuth(engineId, openInBrowser = openInBrowser) }
                .onSuccess { resp ->
                    if (!resp.ok || resp.sessionId.isNullOrBlank()) {
                        _uiState.update {
                            it.copy(
                                isStartingEngineAuth = false,
                                engineAuthSession = EngineAuthSessionUi(
                                    engineId = engineId,
                                    openedInBrowser = false,
                                    browserAvailable = resp.browserAvailable,
                                    status = "failed",
                                    error = resp.error
                                        ?: L10n.tr(
                                            "Impossible de démarrer la connexion. Utilise une clé API ci-dessous.",
                                            "Unable to start sign-in. Use an API key below."
                                        )
                                )
                            )
                        }
                        return@onSuccess
                    }
                    val baseSessionUi = EngineAuthSessionUi(
                        engineId = engineId,
                        sessionId = resp.sessionId,
                        authUrl = resp.authUrl,
                        openedInBrowser = openInBrowser && resp.openedInBrowser,
                        browserAvailable = resp.browserAvailable,
                        instructions = resp.instructions,
                        status = resp.status.ifBlank { "pending" },
                        error = null
                    )
                    if (openInBrowser && resp.openedInBrowser) {
                        _uiState.update {
                            it.copy(
                                isStartingEngineAuth = false,
                                engineAuthSession = baseSessionUi,
                                isLiveBrowserOpen = true,
                                isEngineAuthBrowserFlow = true
                            )
                        }
                        refreshBrowserTabs()
                        startEngineAuthPolling(engineId, resp.sessionId)
                    } else {
                        val authUrl = resp.authUrl?.takeIf { u -> u.isNotBlank() }
                        val loopbackTarget = LoopbackOAuthRelay.parseLoopbackRedirectTarget(authUrl)
                        if (loopbackTarget != null) {
                            val relay = LoopbackOAuthRelay()
                            val bindResult = withContext(Dispatchers.IO) {
                                relay.start(
                                    target = loopbackTarget,
                                    timeoutMs = LoopbackOAuthRelay.DEFAULT_TIMEOUT_MS,
                                    onCallbackCaptured = { callbackUrl ->
                                        viewModelScope.launch {
                                            _uiState.update { st ->
                                                st.copy(
                                                    engineAuthSession = st.engineAuthSession?.copy(
                                                        loopbackRelayActive = false
                                                    )
                                                )
                                            }
                                            completeEngineOAuth(
                                                engineId = engineId,
                                                callbackUrlOrCode = callbackUrl,
                                                explicitSessionId = resp.sessionId
                                            )
                                        }
                                    },
                                    onTimeout = {
                                        viewModelScope.launch {
                                            _uiState.update { st ->
                                                if (st.engineAuthSession?.sessionId == resp.sessionId) {
                                                    st.copy(
                                                        engineAuthSession = st.engineAuthSession.copy(
                                                            loopbackRelayActive = false,
                                                            loopbackRelayError = L10n.tr(
                                                                "Le relais local a expiré (10 min). Relance la connexion ou colle l'URL manuellement.",
                                                                "Local relay timed out (10 min). Restart sign-in or paste the callback URL manually."
                                                            )
                                                        )
                                                    )
                                                } else st
                                            }
                                        }
                                    }
                                )
                            }
                            if (bindResult.isSuccess) {
                                loopbackOAuthRelay = relay
                                _uiState.update {
                                    it.copy(
                                        isStartingEngineAuth = false,
                                        engineAuthSession = baseSessionUi.copy(
                                            loopbackRelayActive = true,
                                            loopbackRelayPort = loopbackTarget.port,
                                            loopbackRelayError = null
                                        ),
                                        pendingOAuthLaunchUrl = authUrl
                                    )
                                }
                            } else {
                                relay.stop()
                                _uiState.update {
                                    it.copy(
                                        isStartingEngineAuth = false,
                                        engineAuthSession = baseSessionUi.copy(
                                            loopbackRelayActive = false,
                                            loopbackRelayPort = loopbackTarget.port,
                                            loopbackRelayError = L10n.tr(
                                                "Le port local ${loopbackTarget.port} est déjà utilisé sur ce téléphone. Utilise « Navigateur sécurisé (VM) » ci-dessus ou colle l'URL manuellement ci-dessous.",
                                                "Local port ${loopbackTarget.port} is already busy on this phone. Use \"Secure browser (VM)\" above or paste the callback URL manually below."
                                            )
                                        )
                                    )
                                }
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    isStartingEngineAuth = false,
                                    engineAuthSession = baseSessionUi,
                                    pendingOAuthLaunchUrl = authUrl
                                )
                            }
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isStartingEngineAuth = false,
                            engineAuthSession = EngineAuthSessionUi(
                                engineId = engineId,
                                status = "failed",
                                error = err.message
                                    ?: L10n.tr("Connexion impossible.", "Sign-in failed.")
                            )
                        )
                    }
                }
        }
    }

    fun reopenEngineAuthUrl() {
        val session = _uiState.value.engineAuthSession ?: return
        val url = session.authUrl?.takeIf { it.isNotBlank() } ?: return
        val sessionId = session.sessionId?.takeIf { it.isNotBlank() }
        val loopbackTarget = LoopbackOAuthRelay.parseLoopbackRedirectTarget(url)
        if (loopbackTarget != null && sessionId != null && loopbackOAuthRelay?.isRunning != true) {
            viewModelScope.launch {
                val relay = LoopbackOAuthRelay()
                val bindResult = withContext(Dispatchers.IO) {
                    relay.start(
                        target = loopbackTarget,
                        timeoutMs = LoopbackOAuthRelay.DEFAULT_TIMEOUT_MS,
                        onCallbackCaptured = { callbackUrl ->
                            viewModelScope.launch {
                                completeEngineOAuth(
                                    engineId = session.engineId,
                                    callbackUrlOrCode = callbackUrl,
                                    explicitSessionId = sessionId
                                )
                            }
                        }
                    )
                }
                if (bindResult.isSuccess) {
                    loopbackOAuthRelay = relay
                    _uiState.update {
                        it.copy(
                            engineAuthSession = it.engineAuthSession?.copy(
                                loopbackRelayActive = true,
                                loopbackRelayPort = loopbackTarget.port,
                                loopbackRelayError = null
                            ),
                            pendingOAuthLaunchUrl = url
                        )
                    }
                } else {
                    relay.stop()
                    _uiState.update { it.copy(pendingOAuthLaunchUrl = url) }
                }
            }
            return
        }
        _uiState.update { it.copy(pendingOAuthLaunchUrl = url) }
    }

    fun reopenEngineAuthLiveBrowser() {
        val session = _uiState.value.engineAuthSession ?: return
        val sessionId = session.sessionId?.takeIf { it.isNotBlank() } ?: return
        _uiState.update {
            it.copy(
                isLiveBrowserOpen = true,
                isEngineAuthBrowserFlow = true
            )
        }
        refreshBrowserTabs()
        if (engineAuthPollJob?.isActive != true) {
            startEngineAuthPolling(session.engineId, sessionId)
        }
    }

    fun finishEngineAuthBrowserFlow() {
        val session = _uiState.value.engineAuthSession
        _uiState.update {
            it.copy(
                isLiveBrowserOpen = false,
                isEngineAuthBrowserFlow = false
            )
        }
        if (session != null && !session.sessionId.isNullOrBlank() && canCallLiveHub()) {
            viewModelScope.launch {
                runCatching { apiClient.getEngineAuthStatus(session.engineId, session.sessionId) }
                    .onSuccess { statusResp ->
                        handleEngineAuthStatusResponse(session.engineId, statusResp)
                    }
            }
        }
    }

    fun completeEngineOAuth(
        engineId: String,
        callbackUrlOrCode: String,
        explicitSessionId: String? = null
    ) {
        val cleanInput = callbackUrlOrCode.trim()
        val sessionId = explicitSessionId?.takeIf { it.isNotBlank() }
            ?: _uiState.value.engineAuthSession?.sessionId?.takeIf { it.isNotBlank() }
        if (cleanInput.isEmpty() || sessionId == null) return

        stopLoopbackOAuthRelay()
        _uiState.update { state ->
            state.copy(
                isCompletingEngineAuth = true,
                engineAuthSession = state.engineAuthSession?.copy(
                    error = null,
                    loopbackRelayActive = false
                )
            )
        }
        viewModelScope.launch {
            runCatching {
                apiClient.completeEngineAuth(
                    engineId = engineId,
                    sessionId = sessionId,
                    callbackUrlOrCode = cleanInput,
                    activate = true
                )
            }.onSuccess { resp ->
                if (!resp.ok) {
                    _uiState.update { state ->
                        state.copy(
                            isCompletingEngineAuth = false,
                            engineAuthSession = state.engineAuthSession?.copy(
                                error = resp.error
                                    ?: L10n.tr(
                                        "Lien ou code invalide. Vérifie l'URL copiée puis réessaie.",
                                        "Invalid link or code. Check the copied URL and try again."
                                    )
                            )
                        )
                    }
                    return@onSuccess
                }
                engineAuthPollJob?.cancel()
                engineAuthPollJob = null
                val nextActive = resp.active?.takeIf { it.isNotBlank() } ?: engineId
                val nextEngines = resp.engines.ifEmpty { _uiState.value.engines }
                val activeName = resp.engine?.name
                    ?: nextEngines.firstOrNull { it.id == nextActive }?.name
                    ?: nextActive
                _uiState.update { state ->
                    state.copy(
                        isCompletingEngineAuth = false,
                        isLiveBrowserOpen = if (state.isEngineAuthBrowserFlow) false else state.isLiveBrowserOpen,
                        isEngineAuthBrowserFlow = false,
                        activeEngineId = nextActive,
                        engines = nextEngines,
                        engineAuthSheetEngineId = null,
                        engineAuthSession = null,
                        engineAuthRequired = null,
                        engineAuthSuccessNonce = state.engineAuthSuccessNonce + 1,
                        engineStatusMessage = L10n.tr(
                            "$activeName connecté et activé.",
                            "$activeName connected and active."
                        )
                    )
                }
                refreshHealthAndMessages()
            }.onFailure { err ->
                _uiState.update { state ->
                    state.copy(
                        isCompletingEngineAuth = false,
                        engineAuthSession = state.engineAuthSession?.copy(
                            error = err.message
                                ?: L10n.tr("Validation impossible.", "Verification failed.")
                        )
                    )
                }
            }
        }
    }

    private fun startEngineAuthPolling(engineId: String, sessionId: String) {
        engineAuthPollJob?.cancel()
        engineAuthPollJob = viewModelScope.launch {
            repeat(400) {
                delay(1500L)
                if (!canCallLiveHub()) return@launch
                val activeSession = _uiState.value.engineAuthSession
                if (activeSession?.sessionId != sessionId) return@launch
                val resp = runCatching { apiClient.getEngineAuthStatus(engineId, sessionId) }.getOrNull()
                if (resp != null && handleEngineAuthStatusResponse(engineId, resp)) {
                    return@launch
                }
            }
        }
    }

    private fun handleEngineAuthStatusResponse(
        engineId: String,
        resp: EngineAuthStatusResponse
    ): Boolean {
        return when (resp.status.lowercase()) {
            "completed" -> {
                engineAuthPollJob?.cancel()
                engineAuthPollJob = null
                stopLoopbackOAuthRelay()
                val nextActive = resp.active?.takeIf { it.isNotBlank() } ?: engineId
                val nextEngines = resp.engines.ifEmpty { _uiState.value.engines }
                val activeName = resp.engine?.name
                    ?: nextEngines.firstOrNull { it.id == nextActive }?.name
                    ?: nextActive
                _uiState.update { state ->
                    state.copy(
                        activeEngineId = nextActive,
                        engines = nextEngines,
                        isLiveBrowserOpen = if (state.isEngineAuthBrowserFlow) false else state.isLiveBrowserOpen,
                        isEngineAuthBrowserFlow = false,
                        isStartingEngineAuth = false,
                        isCompletingEngineAuth = false,
                        engineAuthSheetEngineId = null,
                        engineAuthSession = null,
                        engineAuthRequired = null,
                        engineAuthSuccessNonce = state.engineAuthSuccessNonce + 1,
                        engineStatusMessage = L10n.tr(
                            "$activeName connecté et activé.",
                            "$activeName connected and active."
                        )
                    )
                }
                refreshHealthAndMessages()
                true
            }
            "failed", "expired" -> {
                engineAuthPollJob?.cancel()
                engineAuthPollJob = null
                stopLoopbackOAuthRelay()
                _uiState.update { state ->
                    state.copy(
                        isLiveBrowserOpen = if (state.isEngineAuthBrowserFlow) false else state.isLiveBrowserOpen,
                        isEngineAuthBrowserFlow = false,
                        isStartingEngineAuth = false,
                        engineAuthSession = state.engineAuthSession?.copy(
                            status = resp.status,
                            error = resp.error ?: if (resp.status.equals("expired", ignoreCase = true)) {
                                L10n.tr("Session de connexion expirée. Réessaie.", "Sign-in session expired. Try again.")
                            } else {
                                L10n.tr("La connexion a échoué. Réessaie ou utilise une clé API.", "Sign-in failed. Retry or use an API key.")
                            }
                        )
                    )
                }
                true
            }
            else -> false
        }
    }

    fun openEngineSignInFromBanner(engineId: String) {
        val cleanId = engineId.ifBlank { _uiState.value.activeEngineId }
        openSettings(focusEngines = true, initialTab = 0)
        openEngineAuth(cleanId)
    }

    fun fallbackToAgyEngine() {
        _uiState.update { it.copy(engineAuthRequired = null) }
        if (_uiState.value.config.isDemoMode) {
            _uiState.update {
                it.copy(
                    activeEngineId = "agy",
                    engineStatusMessage = L10n.tr("IA active : AGY (mode démo).", "Active AI: AGY (demo mode).")
                )
            }
            return
        }
        _uiState.update { it.copy(isSwitchingEngine = true) }
        viewModelScope.launch {
            runCatching { apiClient.setActiveEngine("agy") }
                .onSuccess { resp ->
                    if (!resp.ok && resp.code == "AUTH_REQUIRED") {
                        _uiState.update { it.copy(isSwitchingEngine = false, engines = resp.engines.ifEmpty { it.engines }) }
                        openSettings(focusEngines = true, initialTab = 0)
                        openEngineAuth("agy")
                        return@onSuccess
                    }
                    _uiState.update { state ->
                        state.copy(
                            isSwitchingEngine = false,
                            activeEngineId = resp.active.ifBlank { "agy" },
                            engines = resp.engines.ifEmpty { state.engines },
                            engineAuthRequired = null,
                            engineStatusMessage = L10n.tr("Retour sur AGY.", "Switched back to AGY.")
                        )
                    }
                    refreshHealthAndMessages()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSwitchingEngine = false,
                            errorMessage = err.message
                                ?: L10n.tr("Impossible de revenir sur AGY.", "Unable to switch back to AGY.")
                        )
                    }
                }
        }
    }

    fun dismissEngineAuthBanner() {
        _uiState.update { it.copy(engineAuthRequired = null) }
    }

    private fun isAuthErrorMessage(msg: String?): Boolean {
        if (msg.isNullOrBlank()) return false
        return ENGINE_AUTH_ERROR_REGEX.containsMatchIn(msg)
    }

    private fun buildAuthRequiredNoticeForActiveEngine(): EngineAuthRequiredNotice {
        val state = _uiState.value
        val active = state.engines.firstOrNull { it.id == state.activeEngineId }
        return EngineAuthRequiredNotice(
            engineId = state.activeEngineId,
            engineName = active?.name ?: state.activeEngineId,
            supportsOAuth = active?.supportsOAuth == true,
            oauthLabel = active?.oauthLabel,
            envKeyName = active?.envKeyName
        )
    }

    fun installEngine(id: String) {
        if (_uiState.value.installingEngineId != null) return
        if (_uiState.value.config.isDemoMode) {
            val target = _uiState.value.engines.firstOrNull { it.id == id } ?: return
            _uiState.update { state ->
                state.copy(
                    installingEngineId = id,
                    engines = state.engines.map { if (it.id == id) it.copy(installing = true) else it },
                    engineStatusMessage = L10n.tr(
                        "Installation de ${target.name} en cours (démo)…",
                        "Installing ${target.name} (demo)…"
                    )
                )
            }
            viewModelScope.launch {
                delay(750L)
                val needsSignIn = !target.hasCredentials
                _uiState.update { state ->
                    state.copy(
                        installingEngineId = null,
                        engines = state.engines.map {
                            if (it.id == id) it.copy(installed = true, installing = false) else it
                        },
                        engineStatusMessage = if (needsSignIn) {
                            L10n.tr(
                                "${target.name} installé. Connecte ton compte pour l'activer.",
                                "${target.name} installed. Sign in to activate it."
                            )
                        } else {
                            L10n.tr(
                                "${target.name} installé (mode démo). Tu peux maintenant l'activer.",
                                "${target.name} installed (demo mode). You can now activate it."
                            )
                        }
                    )
                }
                if (needsSignIn) {
                    openEngineAuth(id)
                }
            }
            return
        }

        val targetName = _uiState.value.engines.firstOrNull { it.id == id }?.name ?: id
        _uiState.update { state ->
            state.copy(
                installingEngineId = id,
                engines = state.engines.map { if (it.id == id) it.copy(installing = true) else it },
                engineStatusMessage = L10n.tr(
                    "Installation de $targetName sur ton serveur privé (1–2 min)…",
                    "Installing $targetName on your private server (1–2 min)…"
                )
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.installEngine(id) }
                .onSuccess { resp ->
                    val nextEngines = resp.engines.ifEmpty {
                        _uiState.value.engines.map {
                            if (it.id == id) it.copy(installed = true, installing = false) else it
                        }
                    }
                    val installedTarget = nextEngines.firstOrNull { it.id == id }
                    val needsSignIn = installedTarget != null && !installedTarget.hasCredentials
                    _uiState.update { state ->
                        state.copy(
                            installingEngineId = null,
                            activeEngineId = resp.active.ifBlank { state.activeEngineId },
                            engines = nextEngines,
                            engineStatusMessage = resp.message
                                ?: if (needsSignIn) {
                                    L10n.tr(
                                        "$targetName installé. Connecte ton compte pour l'activer.",
                                        "$targetName installed. Sign in to activate it."
                                    )
                                } else {
                                    L10n.tr(
                                        "$targetName installé sur ton serveur privé.",
                                        "$targetName installed on your private server."
                                    )
                                }
                        )
                    }
                    if (needsSignIn) {
                        openEngineAuth(id)
                    }
                }
                .onFailure { err ->
                    _uiState.update { state ->
                        state.copy(
                            installingEngineId = null,
                            engines = state.engines.map { if (it.id == id) it.copy(installing = false) else it },
                            engineStatusMessage = err.message
                                ?: L10n.tr("Échec de l'installation de $targetName.", "Failed to install $targetName.")
                        )
                    }
                }
        }
    }

    fun saveEngineCredentials(id: String, apiKey: String, activate: Boolean = true) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return
        if (_uiState.value.config.isDemoMode) {
            val hint = maskApiKeyHint(cleanKey)
            val target = _uiState.value.engines.firstOrNull { it.id == id }
            val targetName = target?.name ?: id
            val canActivate = activate && (target == null || target.installed || id == "agy")
            _uiState.update { state ->
                state.copy(
                    activeEngineId = if (canActivate) id else state.activeEngineId,
                    engines = state.engines.map {
                        if (it.id == id) {
                            it.copy(hasCredentials = true, authMethod = "api_key", credentialHint = hint)
                        } else it
                    },
                    engineAuthSheetEngineId = if (state.engineAuthSheetEngineId == id) null else state.engineAuthSheetEngineId,
                    engineAuthSession = if (state.engineAuthSession?.engineId == id) null else state.engineAuthSession,
                    engineAuthRequired = if (state.engineAuthRequired?.engineId == id || canActivate) null else state.engineAuthRequired,
                    engineAuthSuccessNonce = state.engineAuthSuccessNonce + 1,
                    engineStatusMessage = if (canActivate) {
                        L10n.tr(
                            "$targetName activé avec ta clé API ($hint · démo).",
                            "$targetName activated with your API key ($hint · demo)."
                        )
                    } else {
                        L10n.tr(
                            "Clé API enregistrée pour $targetName ($hint · démo).",
                            "API key saved for $targetName ($hint · demo)."
                        )
                    }
                )
            }
            return
        }

        val targetName = _uiState.value.engines.firstOrNull { it.id == id }?.name ?: id
        _uiState.update {
            it.copy(
                isSavingEngineCredentials = true,
                engineStatusMessage = L10n.tr(
                    "Chiffrement de la clé API sur ton serveur privé…",
                    "Encrypting API key on your private server…"
                )
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.saveEngineCredentials(id, cleanKey, activate = activate) }
                .onSuccess { resp ->
                    engineAuthPollJob?.cancel()
                    engineAuthPollJob = null
                    stopLoopbackOAuthRelay()
                    val nextActive = resp.active.ifBlank { _uiState.value.activeEngineId }
                    val activatedNow = nextActive == id
                    _uiState.update { state ->
                        state.copy(
                            isSavingEngineCredentials = false,
                            activeEngineId = nextActive,
                            engines = resp.engines.ifEmpty {
                                state.engines.map {
                                    if (it.id == id) {
                                        it.copy(
                                            hasCredentials = true,
                                            authMethod = "api_key",
                                            credentialHint = resp.credentialHint ?: maskApiKeyHint(cleanKey)
                                        )
                                    } else it
                                }
                            },
                            engineAuthSheetEngineId = if (state.engineAuthSheetEngineId == id) null else state.engineAuthSheetEngineId,
                            engineAuthSession = if (state.engineAuthSession?.engineId == id) null else state.engineAuthSession,
                            engineAuthRequired = if (state.engineAuthRequired?.engineId == id || activatedNow) null else state.engineAuthRequired,
                            engineAuthSuccessNonce = state.engineAuthSuccessNonce + 1,
                            engineStatusMessage = if (activatedNow) {
                                L10n.tr(
                                    "$targetName connecté et activé.",
                                    "$targetName connected and active."
                                )
                            } else {
                                L10n.tr(
                                    "Clé API chiffrée et enregistrée pour $targetName.",
                                    "API key encrypted and saved for $targetName."
                                )
                            }
                        )
                    }
                    refreshHealthAndMessages()
                }
                .onFailure { err ->
                    val errText = err.message
                        ?: L10n.tr("Impossible d'enregistrer la clé API.", "Unable to save API key.")
                    _uiState.update { state ->
                        state.copy(
                            isSavingEngineCredentials = false,
                            engineStatusMessage = errText,
                            engineAuthSession = if (state.engineAuthSheetEngineId == id) {
                                (state.engineAuthSession ?: EngineAuthSessionUi(engineId = id))
                                    .copy(status = "failed", error = errText)
                            } else {
                                state.engineAuthSession
                            }
                        )
                    }
                }
        }
    }

    fun deleteEngineCredentials(id: String) {
        if (_uiState.value.config.isDemoMode) {
            val targetName = _uiState.value.engines.firstOrNull { it.id == id }?.name ?: id
            _uiState.update { state ->
                state.copy(
                    activeEngineId = if (state.activeEngineId == id && id != "agy") "agy" else state.activeEngineId,
                    engines = state.engines.map {
                        if (it.id == id) {
                            it.copy(hasCredentials = false, authMethod = "none", credentialHint = null)
                        } else it
                    },
                    engineAuthSheetEngineId = if (state.engineAuthSheetEngineId == id) null else state.engineAuthSheetEngineId,
                    engineStatusMessage = L10n.tr(
                        "Identifiants supprimés pour $targetName (démo).",
                        "Credentials removed for $targetName (demo)."
                    )
                )
            }
            return
        }

        val targetName = _uiState.value.engines.firstOrNull { it.id == id }?.name ?: id
        _uiState.update { it.copy(isSavingEngineCredentials = true) }
        viewModelScope.launch {
            runCatching { apiClient.deleteEngineCredentials(id) }
                .onSuccess { resp ->
                    _uiState.update { state ->
                        state.copy(
                            isSavingEngineCredentials = false,
                            activeEngineId = resp.active.ifBlank { state.activeEngineId },
                            engines = resp.engines.ifEmpty {
                                state.engines.map {
                                    if (it.id == id) {
                                        it.copy(hasCredentials = false, authMethod = "none", credentialHint = null)
                                    } else it
                                }
                            },
                            engineAuthSheetEngineId = if (state.engineAuthSheetEngineId == id) null else state.engineAuthSheetEngineId,
                            engineStatusMessage = L10n.tr(
                                "Identifiants supprimés pour $targetName.",
                                "Credentials removed for $targetName."
                            )
                        )
                    }
                }
                .onFailure { err ->
                    val errText = err.message
                        ?: L10n.tr("Suppression impossible.", "Unable to remove credentials.")
                    _uiState.update { state ->
                        state.copy(
                            isSavingEngineCredentials = false,
                            engineStatusMessage = errText,
                            engineAuthSession = if (state.engineAuthSheetEngineId == id) {
                                (state.engineAuthSession ?: EngineAuthSessionUi(engineId = id))
                                    .copy(status = "failed", error = errText)
                            } else {
                                state.engineAuthSession
                            }
                        )
                    }
                }
        }
    }

    private fun maskApiKeyHint(raw: String): String {
        val clean = raw.trim()
        return if (clean.length <= 8) "••••" else "${clean.take(4)}…${clean.takeLast(4)}"
    }

    fun refreshMemories() {
        if (_uiState.value.config.isDemoMode || !_uiState.value.config.isConfigured) return
        viewModelScope.launch {
            runCatching { apiClient.getMemories() }
                .onSuccess { list -> _uiState.update { it.copy(memories = sortMemoriesPinnedFirst(list)) } }
        }
    }

    fun refreshProfile() {
        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.getUserProfile() }
                .onSuccess { prof -> _uiState.update { it.copy(userProfile = prof) } }
        }
    }

    fun saveUserProfile(
        displayName: String,
        tone: String,
        emailSignature: String,
        workContext: String,
        preferencesSummary: String
    ) {
        val now = System.currentTimeMillis()
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                state.copy(
                    userProfile = state.userProfile.copy(
                        displayName = displayName.trim(),
                        tone = tone.trim(),
                        emailSignature = emailSignature.trim(),
                        workContext = workContext.trim(),
                        preferencesSummary = preferencesSummary.trim(),
                        updatedAt = now
                    ),
                    profileStatusMessage = L10n.tr(
                        "Profil et style enregistrés (mode démo).",
                        "Profile & style saved (demo mode)."
                    )
                )
            }
            return
        }
        _uiState.update { it.copy(isSavingProfile = true, profileStatusMessage = null) }
        viewModelScope.launch {
            runCatching {
                apiClient.updateUserProfile(
                    UpdateProfileRequest(
                        displayName = displayName.trim(),
                        tone = tone.trim(),
                        emailSignature = emailSignature.trim(),
                        workContext = workContext.trim(),
                        preferencesSummary = preferencesSummary.trim()
                    )
                )
            }.onSuccess { prof ->
                _uiState.update {
                    it.copy(
                        userProfile = prof,
                        isSavingProfile = false,
                        profileStatusMessage = L10n.tr(
                            "Profil enregistré sur ton serveur privé.",
                            "Profile saved on your private server."
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSavingProfile = false,
                        profileStatusMessage = err.message
                            ?: L10n.tr("Impossible d'enregistrer le profil.", "Unable to save profile.")
                    )
                }
            }
        }
    }

    fun addMemory(content: String, category: String = "fact") {
        val clean = content.trim()
        if (clean.isEmpty()) return
        if (_uiState.value.config.isDemoMode) {
            val now = System.currentTimeMillis()
            val item = MemoryRecord(
                id = "demo_mem_$now",
                category = category,
                content = clean,
                source = "user",
                createdAt = now,
                updatedAt = now
            )
            _uiState.update { it.copy(memories = sortMemoriesPinnedFirst(listOf(item) + it.memories)) }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.addMemory(clean, category) }
                .onSuccess { list ->
                    _uiState.update { it.copy(memories = sortMemoriesPinnedFirst(list)) }
                    refreshActivity()
                }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun updateMemory(
        id: String,
        content: String? = null,
        category: String? = null,
        pinned: Boolean? = null
    ) {
        val cleanContent = content?.trim()?.takeIf { it.isNotEmpty() }
        if (_uiState.value.config.isDemoMode) {
            val now = System.currentTimeMillis()
            _uiState.update { state ->
                val updated = state.memories.map { m ->
                    if (m.id == id) {
                        m.copy(
                            content = cleanContent ?: m.content,
                            category = category ?: m.category,
                            pinned = pinned ?: m.pinned,
                            updatedAt = now
                        )
                    } else m
                }
                state.copy(memories = sortMemoriesPinnedFirst(updated))
            }
            return
        }
        viewModelScope.launch {
            runCatching {
                apiClient.updateMemory(
                    id,
                    UpdateMemoryRequest(
                        content = cleanContent,
                        category = category,
                        pinned = pinned
                    )
                )
            }.onSuccess { resp ->
                _uiState.update { state ->
                    val next = if (resp.memories.isNotEmpty()) {
                        resp.memories
                    } else if (resp.memory != null) {
                        state.memories.map { if (it.id == id) resp.memory else it }
                    } else {
                        state.memories
                    }
                    state.copy(memories = sortMemoriesPinnedFirst(next))
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.message ?: L10n.tr("Mise à jour impossible.", "Unable to update."))
                }
            }
        }
    }

    fun consolidateMemories() {
        if (_uiState.value.isConsolidatingMemories) return
        if (_uiState.value.config.isDemoMode) {
            val current = _uiState.value.memories
            val kept = mutableListOf<MemoryRecord>()
            var mergedCount = 0
            for (mem in sortMemoriesPinnedFirst(current)) {
                val norm = normalizeMemoryText(mem.content)
                val duplicate = kept.any { existing ->
                    val exNorm = normalizeMemoryText(existing.content)
                    exNorm == norm ||
                        (norm.length > 14 && (exNorm.contains(norm) || norm.contains(exNorm))) ||
                        jaccardWords(exNorm, norm) >= 0.72
                }
                if (duplicate) {
                    mergedCount++
                } else {
                    kept.add(mem)
                }
            }
            val msg = when (mergedCount) {
                0 -> L10n.tr("Mémoire déjà propre — aucun doublon détecté.", "Memory already clean — no duplicates found.")
                1 -> L10n.tr("1 doublon fusionné · ${kept.size} souvenirs conservés.", "1 duplicate merged · ${kept.size} memories kept.")
                else -> L10n.tr(
                    "$mergedCount doublons fusionnés · ${kept.size} souvenirs conservés.",
                    "$mergedCount duplicates merged · ${kept.size} memories kept."
                )
            }
            _uiState.update { state ->
                state.copy(
                    memories = sortMemoriesPinnedFirst(kept),
                    memoryStatusMessage = msg
                )
            }
            return
        }

        _uiState.update { it.copy(isConsolidatingMemories = true, memoryStatusMessage = null) }
        viewModelScope.launch {
            runCatching { apiClient.consolidateMemories() }
                .onSuccess { resp ->
                    val msg = when (resp.mergedCount) {
                        0 -> L10n.tr(
                            "Mémoire déjà consolidée — aucun doublon détecté.",
                            "Memory already tidy — no duplicates found."
                        )
                        1 -> L10n.tr(
                            "1 doublon fusionné · ${resp.memories.size} souvenirs.",
                            "1 duplicate merged · ${resp.memories.size} memories."
                        )
                        else -> L10n.tr(
                            "${resp.mergedCount} doublons fusionnés · ${resp.memories.size} souvenirs.",
                            "${resp.mergedCount} duplicates merged · ${resp.memories.size} memories."
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isConsolidatingMemories = false,
                            memories = sortMemoriesPinnedFirst(resp.memories.ifEmpty { it.memories }),
                            memoryStatusMessage = msg
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isConsolidatingMemories = false,
                            memoryStatusMessage = err.message
                                ?: L10n.tr("Consolidation impossible.", "Unable to tidy memory.")
                        )
                    }
                }
        }
    }

    fun exportMemories(format: String = "md") {
        val ext = if (format.equals("json", ignoreCase = true)) "json" else "md"
        val mime = if (ext == "json") "application/json" else "text/markdown"
        val filename = L10n.tr("ruzu-memoire.$ext", "ruzu-memory.$ext")
        val cacheDir = File(getApplication<Application>().cacheDir, "artifacts")
        val targetFile = File(cacheDir, filename)

        if (_uiState.value.config.isDemoMode) {
            val stateSnapshot = _uiState.value
            viewModelScope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        cacheDir.mkdirs()
                        val content = if (ext == "json") {
                            buildDemoMemoriesJson(stateSnapshot.userProfile, stateSnapshot.memories)
                        } else {
                            buildDemoMemoriesMarkdown(stateSnapshot.userProfile, stateSnapshot.memories)
                        }
                        targetFile.writeText(content, Charsets.UTF_8)
                    }
                    targetFile
                }.onSuccess { file ->
                    _uiState.update {
                        it.copy(
                            pendingArtifactShare = PendingArtifactShare(
                                file = file,
                                mimeType = mime,
                                title = L10n.tr("Export Mémoire Ruzu ($ext)", "Ruzu Memory Export ($ext)")
                            ),
                            memoryStatusMessage = L10n.tr(
                                "Export $ext prêt à partager.",
                                "$ext export ready to share."
                            )
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(errorMessage = err.message ?: L10n.tr("Export impossible.", "Export failed."))
                    }
                }
            }
            return
        }

        viewModelScope.launch {
            runCatching { apiClient.exportMemoriesToFile(ext, targetFile) }
                .onSuccess { file ->
                    _uiState.update {
                        it.copy(
                            pendingArtifactShare = PendingArtifactShare(
                                file = file,
                                mimeType = mime,
                                title = L10n.tr("Export Mémoire Ruzu ($ext)", "Ruzu Memory Export ($ext)")
                            ),
                            memoryStatusMessage = L10n.tr(
                                "Export $ext prêt à partager.",
                                "$ext export ready to share."
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(errorMessage = err.message ?: L10n.tr("Export impossible.", "Export failed."))
                    }
                }
        }
    }

    fun deleteMemory(id: String) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state -> state.copy(memories = state.memories.filterNot { it.id == id }) }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.deleteMemory(id) }
                .onSuccess { list -> _uiState.update { it.copy(memories = sortMemoriesPinnedFirst(list)) } }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun refreshActivity() {
        if (_uiState.value.config.isDemoMode || !_uiState.value.config.isConfigured) return
        viewModelScope.launch {
            runCatching { apiClient.getActivity(120) }
                .onSuccess { list -> _uiState.update { it.copy(activityLog = list) } }
        }
    }

    fun exportActivityCsv() {
        val cacheDir = File(getApplication<Application>().cacheDir, "artifacts")
        val targetFile = File(cacheDir, L10n.tr("ruzu-activite.csv", "ruzu-activity.csv"))

        if (_uiState.value.config.isDemoMode) {
            val items = _uiState.value.activityLog
            viewModelScope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        cacheDir.mkdirs()
                        targetFile.writeText(buildDemoActivityCsv(items), Charsets.UTF_8)
                    }
                    targetFile
                }.onSuccess { file ->
                    _uiState.update {
                        it.copy(
                            pendingArtifactShare = PendingArtifactShare(
                                file = file,
                                mimeType = "text/csv",
                                title = L10n.tr("Journal d'activité Ruzu (CSV)", "Ruzu Activity Log (CSV)")
                            )
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(errorMessage = err.message ?: L10n.tr("Export CSV impossible.", "CSV export failed."))
                    }
                }
            }
            return
        }

        viewModelScope.launch {
            runCatching { apiClient.exportActivityToFile("csv", targetFile) }
                .onSuccess { file ->
                    _uiState.update {
                        it.copy(
                            pendingArtifactShare = PendingArtifactShare(
                                file = file,
                                mimeType = "text/csv",
                                title = L10n.tr("Journal d'activité Ruzu (CSV)", "Ruzu Activity Log (CSV)")
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(errorMessage = err.message ?: L10n.tr("Export CSV impossible.", "CSV export failed."))
                    }
                }
        }
    }

    fun jumpToThreadFromActivity(threadId: String) {
        val clean = threadId.trim()
        if (clean.isEmpty()) return
        _uiState.update { it.copy(isMemoryActivityOpen = false) }
        selectThread(clean)
    }

    fun refreshSentinelSessions() {
        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.getSentinelSessions() }
                .onSuccess { list -> _uiState.update { it.copy(sentinelSessions = list) } }
        }
    }

    fun revokeSentinelSession(connectorId: String) {
        if (_uiState.value.config.isDemoMode) {
            val now = System.currentTimeMillis()
            val target = _uiState.value.sentinelSessions.firstOrNull { it.connectorId == connectorId }
            val label = target?.displayName?.ifBlank { connectorId } ?: connectorId
            val audit = ActivityLogRecord(
                id = now,
                category = "sentinel",
                toolName = "sentinel_revoke",
                title = L10n.tr("Session Sentinel révoquée · $label", "Sentinel session revoked · $label"),
                detail = L10n.tr(
                    "Autorisation 30 min révoquée immédiatement par le propriétaire.",
                    "30-minute permission revoked immediately by owner."
                ),
                status = "denied",
                createdAt = now,
                threadId = _uiState.value.activeThreadId,
                engineId = _uiState.value.activeEngineId
            )
            _uiState.update { state ->
                state.copy(
                    sentinelSessions = state.sentinelSessions.filterNot { it.connectorId == connectorId },
                    activityLog = listOf(audit) + state.activityLog
                )
            }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.revokeSentinelSession(connectorId) }
                .onSuccess { remaining ->
                    _uiState.update { it.copy(sentinelSessions = remaining) }
                    refreshActivity()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(errorMessage = err.message ?: L10n.tr("Révocation impossible.", "Unable to revoke session."))
                    }
                }
        }
    }

    suspend fun fetchLiveBrowserScreenshotBytes(): ByteArray? {
        if (!canCallLiveHub()) return null
        if (_uiState.value.activeVaultApproval != null || _uiState.value.mobileWebLoginApproval != null) {
            return null
        }
        return when (val result = apiClient.fetchBrowserScreenshot()) {
            is BrowserScreenshotResult.Image -> result.bytes
            BrowserScreenshotResult.RedactedVaultActive -> null
            BrowserScreenshotResult.Empty -> null
        }
    }

    private fun sortMemoriesPinnedFirst(list: List<MemoryRecord>): List<MemoryRecord> =
        list.sortedWith(compareByDescending<MemoryRecord> { it.pinned }.thenByDescending { it.updatedAt })

    private fun normalizeMemoryText(raw: String): String =
        raw.lowercase().replace(Regex("[^\\p{L}\\p{N}\\s]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun jaccardWords(a: String, b: String): Double {
        val setA = a.split(' ').filter { it.length > 2 }.toSet()
        val setB = b.split(' ').filter { it.length > 2 }.toSet()
        if (setA.isEmpty() || setB.isEmpty()) return 0.0
        val inter = setA.intersect(setB).size.toDouble()
        val union = setA.union(setB).size.toDouble()
        return if (union == 0.0) 0.0 else inter / union
    }

    private fun buildDemoMemoriesMarkdown(profile: UserProfile, memories: List<MemoryRecord>): String = buildString {
        appendLine(L10n.tr("# Mémoire privée Ruzu", "# Ruzu Private Memory"))
        appendLine()
        appendLine(L10n.tr("## Profil & Style", "## Profile & Style"))
        if (profile.displayName.isNotBlank()) appendLine(L10n.tr("- **Nom** : ", "- **Name**: ") + profile.displayName)
        if (profile.tone.isNotBlank()) appendLine(L10n.tr("- **Ton** : ", "- **Tone**: ") + profile.tone)
        if (profile.workContext.isNotBlank()) appendLine(L10n.tr("- **Contexte** : ", "- **Context**: ") + profile.workContext)
        if (profile.preferencesSummary.isNotBlank()) {
            appendLine(L10n.tr("- **Préférences** : ", "- **Preferences**: ") + profile.preferencesSummary)
        }
        if (profile.emailSignature.isNotBlank()) {
            appendLine(L10n.tr("- **Signature** :", "- **Signature**:"))
            appendLine("```")
            appendLine(profile.emailSignature)
            appendLine("```")
        }
        appendLine()
        appendLine(L10n.tr("## Souvenirs (${memories.size})", "## Memories (${memories.size})"))
        memories.forEach { m ->
            val pin = if (m.pinned) L10n.tr("[Épinglé] ", "[Pinned] ") else ""
            appendLine("- $pin**${m.category}** — ${m.content}")
        }
    }

    private fun buildDemoMemoriesJson(profile: UserProfile, memories: List<MemoryRecord>): String {
        val profJson = hubJson.encodeToString(profile)
        val memJson = hubJson.encodeToString(memories)
        return """{"profile":$profJson,"memories":$memJson}"""
    }

    private fun escapeCsvCell(raw: String): String {
        val safe = if (raw.isNotEmpty() && raw.first() in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
            "'$raw"
        } else {
            raw
        }
        val escaped = safe.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    private fun buildDemoActivityCsv(items: List<ActivityLogRecord>): String = buildString {
        appendLine("id,category,status,title,detail,toolName,engineId,durationMs,threadId,createdAt")
        items.forEach { item ->
            appendLine(
                listOf(
                    item.id.toString(),
                    escapeCsvCell(item.category),
                    escapeCsvCell(item.status),
                    escapeCsvCell(item.title),
                    escapeCsvCell(item.detail),
                    escapeCsvCell(item.toolName),
                    escapeCsvCell(item.engineId.orEmpty()),
                    item.durationMs?.toString().orEmpty(),
                    escapeCsvCell(item.threadId.orEmpty()),
                    item.createdAt.toString()
                ).joinToString(",")
            )
        }
    }

    fun receiveSharedContent(text: String?, imageUri: Uri?) {
        if (!text.isNullOrBlank()) {
            _uiState.update { it.copy(pendingSharedText = text.trim()) }
        }
        if (imageUri != null) {
            addImageFromUri(imageUri)
        }
    }

    fun receiveSharedMultiple(text: String?, streamUris: List<Uri>, mimeType: String?) {
        val cleanText = text?.trim()?.takeIf { it.isNotEmpty() }
        val mime = mimeType?.lowercase().orEmpty()
        if (streamUris.isEmpty()) {
            if (cleanText != null) {
                _uiState.update { it.copy(pendingSharedText = cleanText) }
            }
            return
        }

        val isImageShare = mime.startsWith("image/") ||
            (mime.isEmpty() && streamUris.size > 1)
        if (isImageShare) {
            if (cleanText != null) {
                _uiState.update { it.copy(pendingSharedText = cleanText) }
            }
            streamUris.take(6).forEach { uri -> addImageFromUri(uri) }
            return
        }

        // Handle shared PDF or text/* document stream safely off the main thread
        val firstUri = streamUris.first()
        viewModelScope.launch {
            val docContext = withContext(Dispatchers.IO) {
                extractSharedDocumentContext(firstUri, mime)
            }
            val combined = listOfNotNull(cleanText, docContext).joinToString("\n\n").trim()
            if (combined.isNotEmpty()) {
                _uiState.update { it.copy(pendingSharedText = combined) }
            }
        }
    }

    private fun extractSharedDocumentContext(uri: Uri, mime: String): String? {
        val resolver = getApplication<Application>().contentResolver
        val resolvedMime = (resolver.getType(uri) ?: mime).lowercase()
        var displayName = "document"
        var sizeBytes = -1L

        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) {
                            cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }
        }

        val sizeLabel = if (sizeBytes > 0L) {
            if (sizeBytes < 1024L * 1024L) {
                L10n.tr(
                    " · ${(sizeBytes / 1024L).coerceAtLeast(1L)} Ko",
                    " · ${(sizeBytes / 1024L).coerceAtLeast(1L)} KB"
                )
            } else {
                String.format(
                    L10n.numberLocale(),
                    L10n.tr(" · %.1f Mo", " · %.1f MB"),
                    sizeBytes / (1024.0 * 1024.0)
                )
            }
        } else {
            ""
        }

        if (resolvedMime.startsWith("text/") || displayName.endsWith(".txt", true) ||
            displayName.endsWith(".md", true) || displayName.endsWith(".csv", true)
        ) {
            val snippet = runCatching {
                resolver.openInputStream(uri)?.use { stream ->
                    val buffer = ByteArray(6_144)
                    val read = stream.read(buffer)
                    if (read > 0) String(buffer, 0, read, Charsets.UTF_8).trim() else ""
                }
            }.getOrNull().orEmpty()
            val header = L10n.tr("[Fichier partagé : $displayName$sizeLabel]", "[Shared file: $displayName$sizeLabel]")
            return if (snippet.isNotEmpty()) {
                "$header\n$snippet"
            } else {
                header
            }
        }

        return L10n.tr(
            "[Document PDF partagé : $displayName$sizeLabel]\nAnalyse ce document ou dis-moi de quoi tu as besoin.",
            "[Shared PDF document: $displayName$sizeLabel]\nAnalyze this document or tell me what you need."
        )
    }

    fun consumePendingSharedText() {
        _uiState.update { it.copy(pendingSharedText = null) }
    }

    fun setThemeMode(mode: String) {
        configStore.setThemeMode(mode)
        val updated = configStore.load()
        apiClient.config = updated
        _uiState.update { it.copy(config = updated) }
    }

    fun openFrictionReport(tag: String = "UX", prefillNote: String = "") {
        _uiState.update {
            it.copy(
                isFrictionSheetOpen = true,
                frictionInitialTag = tag,
                frictionInitialNote = prefillNote,
                frictionStatusMessage = null
            )
        }
    }

    fun closeFrictionReport() {
        _uiState.update {
            it.copy(
                isFrictionSheetOpen = false,
                frictionStatusMessage = null
            )
        }
    }

    fun currentActiveScreenLabel(): String {
        val s = _uiState.value
        return when {
            s.isLiveBrowserOpen -> L10n.tr("Navigateur live", "Live browser")
            s.isExtensionsOpen -> L10n.tr("Comptes & Apps", "Accounts & Apps")
            s.isMemoryActivityOpen -> L10n.tr("Mémoire & Activité", "Memory & Activity")
            s.isRoutinesOpen -> L10n.tr("Routines", "Routines")
            s.isPermissionsOpen -> L10n.tr("Autorisations", "Permissions")
            s.isSettingsOpen -> L10n.tr("Réglages", "Settings")
            s.isThreadsOpen -> L10n.tr("Fils", "Threads")
            else -> L10n.tr("Fil (${s.activeThreadId})", "Thread (${s.activeThreadId})")
        }
    }

    fun submitFrictionReport(tag: String, note: String) {
        val clean = note.trim()
        if (clean.isEmpty()) return
        val screen = currentActiveScreenLabel()
        if (!canCallLiveHub()) {
            _uiState.update {
                it.copy(
                    frictionStatusMessage = L10n.tr(
                        "Enregistré localement (mode démo / hors ligne).",
                        "Saved locally (demo / offline mode)."
                    )
                )
            }
            return
        }
        _uiState.update { it.copy(isSubmittingFriction = true, frictionStatusMessage = null) }
        viewModelScope.launch {
            val req = ClientDiagnosticRequest(
                kind = "friction",
                name = tag,
                tag = tag,
                screen = screen,
                threadId = _uiState.value.activeThreadId,
                source = "android",
                appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                osVersion = "Android ${Build.VERSION.RELEASE}",
                message = clean
            )
            runCatching { apiClient.sendDiagnosticEvent(req) }
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isSubmittingFriction = false,
                            frictionStatusMessage = L10n.tr(
                                "Retour enregistré sur ton serveur privé. Merci !",
                                "Feedback saved on your private server. Thanks!"
                            )
                        )
                    }
                    delay(900L)
                    _uiState.update {
                        it.copy(
                            isFrictionSheetOpen = false,
                            frictionStatusMessage = null
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSubmittingFriction = false,
                            frictionStatusMessage = err.message
                                ?: L10n.tr(
                                    "Impossible d'envoyer vers ton serveur privé.",
                                    "Unable to send to your private server."
                                )
                        )
                    }
                }
        }
    }

    fun reportClientError(name: String, message: String, statusCode: Int? = null) {
        val cfg = _uiState.value.config
        if (!cfg.isConfigured || cfg.isDemoMode) return
        val cleanMsg = message.trim().take(360)
        if (cleanMsg.isEmpty()) return
        val now = System.currentTimeMillis()
        val dedupeKey = "$name|${statusCode ?: 0}|${cleanMsg.take(60)}"
        val lastAt = lastDiagnosticSentAt[dedupeKey]
        if (lastAt != null && now - lastAt < 60_000L) return
        lastDiagnosticSentAt[dedupeKey] = now
        if (lastDiagnosticSentAt.size > 60) {
            lastDiagnosticSentAt.entries.removeIf { now - it.value > 120_000L }
        }

        val req = ClientDiagnosticRequest(
            kind = "client_error",
            name = name,
            screen = currentActiveScreenLabel(),
            threadId = _uiState.value.activeThreadId,
            source = "android",
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            osVersion = "Android ${Build.VERSION.RELEASE}",
            statusCode = statusCode,
            message = cleanMsg
        )

        viewModelScope.launch {
            runCatching { apiClient.sendDiagnosticEvent(req) }
                .onFailure {
                    synchronized(pendingClientDiagnostics) {
                        if (pendingClientDiagnostics.size >= 15) {
                            pendingClientDiagnostics.removeAt(0)
                        }
                        pendingClientDiagnostics.add(req)
                    }
                }
        }
    }

    private fun flushPendingClientDiagnostics() {
        if (!canCallLiveHub()) return
        val batch = synchronized(pendingClientDiagnostics) {
            if (pendingClientDiagnostics.isEmpty()) return
            val copy = pendingClientDiagnostics.toList()
            pendingClientDiagnostics.clear()
            copy
        }
        viewModelScope.launch {
            for (req in batch) {
                runCatching { apiClient.sendDiagnosticEvent(req) }
            }
        }
    }

    fun setSettingsOpen(open: Boolean) {
        if (open) {
            openSettings(focusEngines = false, initialTab = 0)
        } else {
            if (!_uiState.value.isEngineAuthBrowserFlow) {
                dismissEngineAuth()
            }
            _uiState.update {
                it.copy(
                    isSettingsOpen = false,
                    settingsInitialTab = 0,
                    settingsFocusEngines = false,
                    settingsTestStatus = null,
                    engineStatusMessage = null,
                    extensionStatusMessage = null,
                    lastCreatedWebhookSecret = null
                )
            }
        }
    }

    fun openSettings(focusEngines: Boolean = false, initialTab: Int = 0) {
        _uiState.update {
            it.copy(
                isSettingsOpen = true,
                isExtensionsOpen = false,
                settingsInitialTab = initialTab,
                settingsFocusEngines = focusEngines,
                settingsTestStatus = null,
                engineStatusMessage = null
            )
        }
        if (canCallLiveHub()) {
            refreshEngines()
            refreshConnectors()
            refreshChannels()
            refreshConnections()
            refreshGpmExtension()
        }
    }

    fun saveSettings(serverUrl: String, authToken: String) {
        val trimmed = serverUrl.trim()
        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(settingsTestStatus = L10n.tr("Adresse du serveur requise.", "Server URL is required."))
            }
            return
        }
        if (PairingUriParser.parse(trimmed) != null || trimmed.startsWith("ruzu://", ignoreCase = true)) {
            pairFromQrPayload(trimmed)
            return
        }
        configStore.save(trimmed, authToken)
        val saved = configStore.load()
        apiClient.config = saved
        _uiState.update {
            it.copy(
                config = saved,
                isSettingsOpen = false,
                settingsTestStatus = null,
                onboardingStatus = null
            )
        }
        wsClient.restart()
        refreshAll()
        registerPushIfAvailable()
        consumePendingDestinationIfReady()
    }

    fun pairFromQrPayload(rawPayload: String) {
        val parsed = PairingUriParser.parse(rawPayload)
        if (parsed == null) {
            _uiState.update {
                it.copy(
                    isPairing = false,
                    onboardingStatus = L10n.tr(
                        "QR code non reconnu. Scanne le QR code affiché par ton serveur privé Ruzu.",
                        "Unrecognized QR code. Scan the QR code shown by your private Ruzu server."
                    ),
                    errorMessage = if (it.config.isConfigured) {
                        L10n.tr("QR code Ruzu invalide.", "Invalid Ruzu QR code.")
                    } else null
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isPairing = true,
                onboardingStatus = L10n.tr(
                    "Couplage sécurisé avec ${parsed.serverUrl}…",
                    "Securely pairing with ${parsed.serverUrl}…"
                )
            )
        }

        viewModelScope.launch {
            val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifEmpty { "Android" }
            runCatching {
                apiClient.exchangePairing(
                    serverUrl = parsed.serverUrl,
                    bootstrapToken = parsed.bootstrapToken,
                    deviceName = deviceName
                )
            }.onSuccess { resp ->
                configStore.save(
                    serverUrl = parsed.serverUrl,
                    authToken = resp.deviceToken,
                    deviceId = resp.deviceId.takeIf { it.isNotBlank() },
                    pushE2eKey = resp.pushE2eKey.takeIf { it.isNotBlank() }
                )
                val saved = configStore.load()
                apiClient.config = saved
                _uiState.update {
                    it.copy(
                        config = saved,
                        isPairing = false,
                        isSettingsOpen = false,
                        onboardingStatus = null,
                        messages = emptyList(),
                        hasLoadedMessages = false,
                        hasMoreMessages = false,
                        oldestLoadedMessageId = null,
                        isLoadingOlderMessages = false,
                        errorMessage = null
                    )
                }
                viewModelScope.launch(Dispatchers.IO) { messageCache.clear() }
                wsClient.start()
                wsClient.restart()
                refreshAll()
                registerPushIfAvailable()
                consumePendingDestinationIfReady()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isPairing = false,
                        onboardingStatus = L10n.tr(
                            "Échec du couplage : ${err.message ?: "code expiré ou serveur injoignable"}",
                            "Pairing failed: ${err.message ?: "expired code or server unreachable"}"
                        )
                    )
                }
            }
        }
    }

    fun connectManualVm(urlOrPairUri: String, authToken: String) {
        val trimmed = urlOrPairUri.trim()
        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(onboardingStatus = L10n.tr("Adresse du serveur requise.", "Server URL is required."))
            }
            return
        }
        if (PairingUriParser.parse(trimmed) != null || trimmed.startsWith("ruzu://", ignoreCase = true)) {
            pairFromQrPayload(trimmed)
            return
        }
        val normalized = HubApiClient.normalizeBaseUrl(trimmed)
        if (!PairingUriParser.isValidVmUrl(normalized)) {
            _uiState.update {
                it.copy(
                    onboardingStatus = L10n.tr(
                        "URL HTTPS invalide (ex. https://203-0-113-42.sslip.io).",
                        "Invalid HTTPS URL (e.g. https://203-0-113-42.sslip.io)."
                    )
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isPairing = true,
                onboardingStatus = L10n.tr("Vérification de ton serveur privé…", "Checking your private server…")
            )
        }
        val probeApi = HubApiClient().apply {
            config = HubConfig(serverUrl = normalized, authToken = authToken.trim(), isConfigured = true)
        }
        viewModelScope.launch {
            runCatching {
                probeApi.getHealth()
                probeApi.getMessages(limit = MESSAGES_PAGE_SIZE)
            }.onSuccess { initialPage ->
                configStore.save(normalized, authToken)
                val saved = configStore.load()
                apiClient.config = saved
                _uiState.update {
                    it.copy(
                        config = saved,
                        isPairing = false,
                        onboardingStatus = null,
                        messages = initialPage.messages,
                        hasLoadedMessages = true,
                        hasMoreMessages = initialPage.hasMore,
                        oldestLoadedMessageId = initialPage.nextBeforeId ?: initialPage.messages.firstOrNull()?.id,
                        isLoadingOlderMessages = false,
                        errorMessage = null
                    )
                }
                persistActiveMainCache()
                wsClient.start()
                wsClient.restart()
                refreshAll()
                registerPushIfAvailable()
                consumePendingDestinationIfReady()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isPairing = false,
                        onboardingStatus = L10n.tr(
                            "Échec : ${err.message ?: "serveur injoignable"}",
                            "Failed: ${err.message ?: "server unreachable"}"
                        )
                    )
                }
            }
        }
    }

    fun enterDemoMode() {
        wsClient.stop()
        configStore.setDemoMode(true)
        val demoCfg = configStore.load().copy(isDemoMode = true)
        apiClient.config = demoCfg
        applyDemoSeed()
        consumePendingDestinationIfReady()
    }

    fun exitToOnboarding() {
        engineAuthPollJob?.cancel()
        engineAuthPollJob = null
        stopLoopbackOAuthRelay()
        pushPollJob?.cancel()
        pushPollJob = null
        wsClient.stop()
        configStore.clearToOnboarding()
        viewModelScope.launch(Dispatchers.IO) { messageCache.clear() }
        val fresh = configStore.load()
        apiClient.config = fresh
        _uiState.update {
            DotUiState(config = fresh)
        }
    }

    private fun applyDemoSeed() {
        val now = System.currentTimeMillis()
        val mainWelcome = ChatMessage(
            id = 1L,
            threadId = "main",
            role = "assistant",
            text = L10n.tr(
                "Bienvenue dans la démo **Ruzu** (`ruzu.me`).\n\nTeste les **Fils & Objectifs**, la validation **Sentinel**, la **Veille proactive**, tes **Applications connectées**, tes **Fichiers** et le **Mode Voix** avec les raccourcis ci-dessous.",
                "Welcome to the **Ruzu** demo (`ruzu.me`).\n\nTry **Threads & Goals**, **Sentinel** approvals, **Proactive Watchers**, **Connected Apps**, **Files**, and **Voice Mode** using the shortcuts below."
            ),
            createdAt = now - 300_000L
        )
        val japanArtifact = ArtifactRecord(
            id = "demo_art_2",
            threadId = "demo_goal_japan",
            title = L10n.tr("Comparatif vols Paris → Tokyo", "Paris → Tokyo flight comparison"),
            filename = L10n.tr("comparatif-vols.csv", "flight-comparison.csv"),
            mimeType = "text/csv",
            sizeBytes = 1860L,
            downloadUrl = "/api/artifacts/demo_art_2/download",
            createdAt = now - 1_800_000L
        )
        val japanMessages = listOf(
            ChatMessage(
                id = 10L,
                threadId = "demo_goal_japan",
                role = "user",
                text = L10n.tr(
                    "Surveille les vols directs Paris → Tokyo en octobre sous 850€ et prépare un comparatif CSV.",
                    "Watch direct Paris → Tokyo flights in October under €850 and prepare a CSV comparison."
                ),
                createdAt = now - 3_600_000L
            ),
            ChatMessage(
                id = 11L,
                threadId = "demo_goal_japan",
                role = "assistant",
                text = L10n.tr(
                    "J'ai comparé 6 vols directs **Air France** et **ANA** pour octobre.\n\n- Meilleur tarif repéré : **812 € A/R** (ANA NH216, 12–26 oct.)\n- Le tableau complet est prêt dans l'onglet **Fichiers** (`comparatif-vols.csv`).\n\nJe continue la veille silencieuse toutes les 4h et je te préviens si un tarif passe sous 780 €.",
                    "I compared 6 direct **Air France** and **ANA** flights for October.\n\n- Best fare found: **€812 round-trip** (ANA NH216, Oct 12–26)\n- The full table is ready in the **Files** tab (`flight-comparison.csv`).\n\nI'll keep watching quietly every 4h and alert you if a fare drops below €780."
                ),
                createdAt = now - 1_800_000L,
                artifacts = listOf(japanArtifact)
            )
        )
        demoMessagesByThread.clear()
        demoMessagesByThread["main"] = listOf(mainWelcome)
        demoMessagesByThread["demo_goal_japan"] = japanMessages

        val demoThreads = listOf(
            ThreadRecord(
                id = "main",
                title = L10n.tr("Fil principal", "Main thread"),
                kind = "chat",
                status = "active",
                goalSummary = "",
                pinned = true,
                messageCount = 1,
                lastMessagePreview = L10n.tr(
                    "Bienvenue dans la démo Ruzu — teste Sentinel, Veille et tes Apps.",
                    "Welcome to the Ruzu demo — try Sentinel, Watchers, and Connected Apps."
                ),
                createdAt = now - 86_400_000L,
                updatedAt = now - 300_000L
            ),
            ThreadRecord(
                id = "demo_goal_japan",
                title = L10n.tr("Veille voyage Japon", "Japan trip watcher"),
                kind = "goal",
                status = "active",
                goalSummary = L10n.tr(
                    "Trouver un vol direct Paris-Tokyo en octobre sous 850€ et comparer les tarifs.",
                    "Find a direct Paris–Tokyo flight in October under €850 and compare fares."
                ),
                pinned = false,
                messageCount = 2,
                lastMessagePreview = L10n.tr(
                    "Meilleur tarif repéré : 812 € A/R (ANA NH216, 12–26 oct.).",
                    "Best fare found: €812 round-trip (ANA NH216, Oct 12–26)."
                ),
                createdAt = now - 7_200_000L,
                updatedAt = now - 1_800_000L
            )
        )

        val demoRoutinePresets = listOf(
            RoutinePreset(
                id = "proactive_inbox",
                name = L10n.tr("Veille Emails importants", "Important Email Watcher"),
                description = L10n.tr(
                    "Vérifie tes emails non lus toutes les 15 min et te prévient uniquement en cas d'urgence.",
                    "Checks your unread emails every 15 min and alerts you only when something is urgent."
                ),
                kind = "watcher",
                cron = "*/15 * * * *",
                notifyOnlyIfRelevant = true,
                prompt = L10n.tr(
                    "Vérifie mes emails non lus récents. Alerte-moi uniquement s'il y a un email urgent ou actionnable avec un résumé court, sinon réponds [NOTHING_NEW].",
                    "Check my recent unread emails. Alert me only if there is an urgent or actionable email with a short summary, otherwise reply [NOTHING_NEW]."
                ),
                icon = "mail"
            ),
            RoutinePreset(
                id = "calendar_heads_up",
                name = L10n.tr("Rappel Agenda imminent", "Upcoming Meeting Heads-up"),
                description = L10n.tr(
                    "Te prévient avant chaque rendez-vous imminent avec un bref mémo de préparation.",
                    "Notifies you before upcoming meetings with a quick prep brief."
                ),
                kind = "watcher",
                cron = "*/15 * * * *",
                notifyOnlyIfRelevant = true,
                prompt = L10n.tr(
                    "Vérifie mes rendez-vous dans les 60 prochaines minutes. Si un événement approche et n'a pas encore été signalé, prépare un court brief. Sinon réponds [NOTHING_NEW].",
                    "Check my calendar for the next 60 minutes. If an event is coming up and hasn't been flagged yet, prepare a short brief. Otherwise reply [NOTHING_NEW]."
                ),
                icon = "event"
            ),
            RoutinePreset(
                id = "morning_brief",
                name = L10n.tr("Brief matinal", "Morning Brief"),
                description = L10n.tr(
                    "Chaque matin ouvré à 8h : emails prioritaires, agenda et rappels clés.",
                    "Every weekday at 8:00 AM: priority emails, calendar, and key reminders."
                ),
                kind = "recurring",
                cron = "0 8 * * 1-5",
                notifyOnlyIfRelevant = false,
                prompt = L10n.tr(
                    "Prépare mon brief matinal : emails importants, rendez-vous du jour et priorités.",
                    "Prepare my morning brief: important emails, today's schedule, and top priorities."
                ),
                icon = "wb_sunny"
            ),
            RoutinePreset(
                id = "web_watcher",
                name = L10n.tr("Veille page web / prix", "Web Page & Price Watcher"),
                description = L10n.tr(
                    "Surveille un tarif ou une page toutes les 4h et n'alerte qu'en cas de changement.",
                    "Watches a price or webpage every 4h and alerts you only when something changes."
                ),
                kind = "watcher",
                cron = "0 */4 * * *",
                notifyOnlyIfRelevant = true,
                prompt = L10n.tr(
                    "Vérifie la page suivie et compare avec l'état précédent. Alerte-moi uniquement si le prix ou le contenu a changé, sinon réponds [NOTHING_NEW].",
                    "Check the tracked page and compare with the previous state. Alert me only if the price or content changed, otherwise reply [NOTHING_NEW]."
                ),
                icon = "travel_explore"
            )
        )

        val demoRemoteMcpPresets = listOf(
            RemoteMcpPreset(
                id = "notion",
                name = "Notion",
                description = L10n.tr(
                    "Pages, bases de données et notes Notion connectées.",
                    "Connect your Notion pages, databases, and notes."
                ),
                defaultUrl = "https://mcp.notion.com/mcp",
                authHint = L10n.tr("Jeton d'intégration Notion (ntn_…)", "Notion integration token (ntn_…)")
            ),
            RemoteMcpPreset(
                id = "github",
                name = "GitHub",
                description = L10n.tr(
                    "Issues, pull requests, dépôts et recherche de code.",
                    "Issues, pull requests, repositories, and code search."
                ),
                defaultUrl = "https://api.githubcopilot.com/mcp/",
                authHint = L10n.tr("Personal Access Token GitHub (ghp_…)", "GitHub Personal Access Token (ghp_…)")
            ),
            RemoteMcpPreset(
                id = "linear",
                name = "Linear",
                description = L10n.tr(
                    "Tickets, cycles et feuilles de route produit.",
                    "Issues, cycles, and product roadmaps."
                ),
                defaultUrl = "https://mcp.linear.app/mcp",
                authHint = L10n.tr("Clé API Linear (lin_api_…)", "Linear API key (lin_api_…)")
            ),
            RemoteMcpPreset(
                id = "slack",
                name = "Slack",
                description = L10n.tr(
                    "Canaux, messages et résumés d'équipe.",
                    "Channels, messages, and team recaps."
                ),
                defaultUrl = "https://mcp.slack.com/mcp",
                authHint = L10n.tr("Jeton Bot ou Utilisateur Slack (xoxb-…)", "Slack Bot or User token (xoxb-…)")
            ),
            RemoteMcpPreset(
                id = "zapier",
                name = "Zapier",
                description = L10n.tr(
                    "Déclenche des milliers d'automatisations tierces.",
                    "Trigger thousands of third-party automations."
                ),
                defaultUrl = "https://mcp.zapier.com/api/mcp/mcp",
                authHint = L10n.tr("Clé d'accès Zapier", "Zapier access key")
            ),
            RemoteMcpPreset(
                id = "custom",
                name = L10n.tr("Personnalisé", "Custom"),
                description = L10n.tr(
                    "N'importe quel service compatible HTTPS.",
                    "Any compatible HTTPS tool server."
                ),
                defaultUrl = "",
                authHint = L10n.tr("Jeton d'accès optionnel", "Optional access token")
            )
        )

        val demoArtifacts = listOf(
            ArtifactRecord(
                id = "demo_art_1",
                threadId = "main",
                title = L10n.tr("Synthèse des emails prioritaires", "Priority emails digest"),
                filename = L10n.tr("synthese-mails.md", "email-digest.md"),
                mimeType = "text/markdown",
                sizeBytes = 3420L,
                downloadUrl = "/api/artifacts/demo_art_1/download",
                createdAt = now - 5_400_000L
            ),
            japanArtifact
        )

        val demoEngines = listOf(
            AcpEngineInfo(
                id = "agy",
                name = "AGY (Antigravity)",
                command = "agy",
                installed = true,
                description = L10n.tr(
                    "IA par défaut · navigation, connecteurs et tâches autonomes",
                    "Default AI · browsing, connected apps, and autonomous tasks"
                ),
                installable = false,
                hasCredentials = true,
                credentialHint = "Google ✓",
                authMethod = "oauth",
                supportsOAuth = true,
                oauthLabel = L10n.tr("Compte Google (AGY)", "Google Account (AGY)")
            ),
            AcpEngineInfo(
                id = "claude",
                name = "Claude Code",
                command = "claude",
                installed = true,
                description = L10n.tr(
                    "IA Anthropic · analyse approfondie et code",
                    "Anthropic AI · deep analysis and coding"
                ),
                installable = true,
                packageName = "@zed-industries/claude-code-acp",
                envKeyName = "ANTHROPIC_API_KEY",
                hasCredentials = true,
                credentialHint = "sk-a…9f2b",
                authMethod = "api_key",
                supportsOAuth = true,
                oauthLabel = L10n.tr("Compte Claude", "Claude Account")
            ),
            AcpEngineInfo(
                id = "codex",
                name = "Codex CLI",
                command = "codex",
                installed = false,
                description = L10n.tr(
                    "IA OpenAI · automatisation et scripts",
                    "OpenAI · automation and scripting"
                ),
                installable = true,
                packageName = "@zed-industries/codex-acp",
                envKeyName = "OPENAI_API_KEY",
                hasCredentials = false,
                authMethod = "none",
                supportsOAuth = true,
                oauthLabel = "ChatGPT (Plus / Pro)"
            ),
            AcpEngineInfo(
                id = "opencode",
                name = "OpenCode",
                command = "opencode",
                installed = false,
                description = L10n.tr(
                    "IA open-source multi-modèles",
                    "Open-source multi-model AI"
                ),
                installable = true,
                packageName = "opencode-ai",
                envKeyName = "OPENROUTER_API_KEY",
                hasCredentials = false,
                authMethod = "none",
                supportsOAuth = false,
                oauthLabel = null
            )
        )

        val demoExternalChannels = listOf(
            ExternalChannelView(
                id = "telegram",
                kind = "telegram",
                displayName = "Telegram · @ruzu_demo_bot",
                enabled = true,
                connected = true,
                botUsername = "ruzu_demo_bot",
                ownerLinked = false,
                pairingCode = "RUZU-84K2M9",
                pairingExpiresAt = now + 600_000L,
                forwardWatchers = true,
                forwardSentinel = true,
                lastActivityAt = now - 420_000L,
                createdAt = now - 86_400_000L,
                updatedAt = now - 420_000L
            ),
            ExternalChannelView(
                id = "webhook_demo_1",
                kind = "webhook",
                displayName = L10n.tr("Pont WhatsApp / Webhook", "WhatsApp / Webhook Bridge"),
                enabled = true,
                connected = true,
                webhookUrl = L10n.tr("https://hooks.exemple.fr/ruzu-whatsapp", "https://hooks.example.com/ruzu-whatsapp"),
                inboundPath = "/api/channels/webhook/webhook_demo_1/inbound",
                hasSecret = true,
                forwardWatchers = true,
                forwardSentinel = false,
                lastActivityAt = now - 1_800_000L,
                createdAt = now - 43_200_000L,
                updatedAt = now - 1_800_000L
            )
        )

        demoRoutineRunsById.clear()
        demoRoutineRunsById["demo_routine_1"] = RoutineRunsResponse(
            runs = listOf(
                RoutineRunRecord(
                    id = 1L,
                    routineId = "demo_routine_1",
                    status = "ok",
                    suppressed = false,
                    summary = L10n.tr(
                        "3 emails prioritaires et 2 rendez-vous synthétisés.",
                        "Summarized 3 priority emails and 2 meetings."
                    ),
                    durationMs = 1420L,
                    createdAt = now - 7_200_000L
                ),
                RoutineRunRecord(
                    id = 2L,
                    routineId = "demo_routine_1",
                    status = "ok",
                    suppressed = false,
                    summary = L10n.tr(
                        "Brief matinal envoyé (1 facture à valider, 3 réunions).",
                        "Morning brief sent (1 invoice to review, 3 meetings)."
                    ),
                    durationMs = 1180L,
                    createdAt = now - 93_600_000L
                )
            ),
            stats = RoutineRunStats(total = 5, alerts = 5, silent = 0)
        )
        demoRoutineRunsById["demo_routine_2"] = RoutineRunsResponse(
            runs = listOf(
                RoutineRunRecord(
                    id = 10L,
                    routineId = "demo_routine_2",
                    status = "silent",
                    suppressed = true,
                    summary = L10n.tr(
                        "Meilleur vol stable à 812 € (ANA NH216) — aucun changement.",
                        "Best fare unchanged at €812 (ANA NH216) — no change."
                    ),
                    durationMs = 640L,
                    createdAt = now - 1_800_000L
                ),
                RoutineRunRecord(
                    id = 11L,
                    routineId = "demo_routine_2",
                    status = "silent",
                    suppressed = true,
                    summary = L10n.tr(
                        "Tarif inchangé à 812 € — veille silencieuse.",
                        "Fare still €812 — quiet check."
                    ),
                    durationMs = 590L,
                    createdAt = now - 16_200_000L
                ),
                RoutineRunRecord(
                    id = 12L,
                    routineId = "demo_routine_2",
                    status = "ok",
                    suppressed = false,
                    summary = L10n.tr(
                        "Baisse détectée : ANA NH216 passé de 849 € à 812 € A/R.",
                        "Price drop detected: ANA NH216 down from €849 to €812 round-trip."
                    ),
                    durationMs = 1850L,
                    createdAt = now - 30_600_000L
                )
            ),
            stats = RoutineRunStats(total = 12, alerts = 2, silent = 10)
        )

        val demoProfile = UserProfile(
            displayName = L10n.tr("Étienne", "Alex"),
            tone = L10n.tr("Direct et concis", "Direct & concise"),
            language = L10n.tr("fr", "en"),
            timezone = java.util.TimeZone.getDefault().id.ifBlank { "Europe/Paris" },
            emailSignature = L10n.tr("Bien cordialement,\nÉtienne", "Best,\nAlex"),
            workContext = L10n.tr("Fondateur produit · Paris", "Product builder · Paris"),
            preferencesSummary = L10n.tr(
                "Vols directs le matin, réponses courtes orientées action.",
                "Morning direct flights, concise action-oriented replies."
            ),
            updatedAt = now - 86_400_000L
        )

        val demoSentinelSessions = listOf(
            SentinelSessionView(
                connectorId = "google_workspace",
                displayName = "Gmail",
                expiresAt = now + 24 * 60_000L,
                remainingSeconds = 24 * 60
            )
        )

        val demoQuietHours = QuietHoursConfig(
            enabled = true,
            startHour = 22,
            startMinute = 30,
            endHour = 7,
            endMinute = 30,
            timezone = java.util.TimeZone.getDefault().id.ifBlank { "Europe/Paris" },
            allowSentinelUrgent = true,
            digestPendingCount = 2
        )

        _uiState.update { state ->
            state.copy(
                config = state.config.copy(isDemoMode = true),
                wsState = WsConnectionState.CONNECTED,
                health = HealthResponse(
                    ok = true,
                    serverName = L10n.tr("Ruzu Démo", "Ruzu Demo"),
                    acpReady = true,
                    browserReady = true
                ),
                activeThreadId = "main",
                threads = demoThreads,
                gpmConfig = GpmExtensionConfig(
                    enabled = true,
                    googleConnected = true,
                    passwordsSyncEnabled = true,
                    accountHint = "demo@ruzu.me"
                ),
                connectedSites = listOf(
                    ConnectedSiteRecord("google.com", "https://accounts.google.com", now - 3600_000),
                    ConnectedSiteRecord("elevenlabs.io", "https://elevenlabs.io", now - 1200_000)
                ),
                connectors = listOf(
                    ConnectorView(
                        id = "google_workspace",
                        kind = "google_workspace",
                        displayName = "Google Workspace",
                        description = L10n.tr(
                            "Gmail, Agenda, Drive, Docs et Sheets via API native (10× plus rapide que le navigateur).",
                            "Gmail, Calendar, Drive, Docs, and Sheets via native API (10× faster than browsing)."
                        ),
                        connected = true,
                        enabled = true,
                        autonomy = "ask_before_write",
                        accountLabel = "demo@ruzu.me",
                        authMode = "byo",
                        capabilities = listOf("Gmail", "Calendar", "Drive", "Docs", "Sheets"),
                        toolsCount = 11
                    ),
                    ConnectorView(
                        id = "email_imap",
                        kind = "email_imap",
                        displayName = L10n.tr("Email universel (IMAP / SMTP)", "Universal Email (IMAP / SMTP)"),
                        description = L10n.tr(
                            "Gmail (mot de passe d'application), iCloud, Outlook, OVH Mail, Fastmail — zéro limite OAuth.",
                            "Gmail (app password), iCloud, Outlook, OVH Mail, Fastmail — no OAuth limits."
                        ),
                        connected = false,
                        enabled = false,
                        autonomy = "ask_before_write",
                        authMode = "imap_smtp",
                        capabilities = L10n.tr(
                            "Recherche|Lecture|Brouillons|Envoi SMTP",
                            "Search|Read|Drafts|SMTP Send"
                        ).split("|"),
                        toolsCount = 4
                    ),
                    ConnectorView(
                        id = "web_fetch",
                        kind = "web_fetch",
                        displayName = L10n.tr("Lecture Web rapide", "Fast Web Reader"),
                        description = L10n.tr(
                            "Lit instantanément articles, docs et JSON sans lancer le navigateur.",
                            "Instantly reads articles, docs, and JSON without launching a browser."
                        ),
                        connected = true,
                        enabled = true,
                        autonomy = "autonomous",
                        accountLabel = L10n.tr("Intégré · Zéro configuration", "Built-in · Zero setup"),
                        authMode = "none",
                        capabilities = listOf(
                            L10n.tr("HTML → Texte", "HTML → Text"),
                            "JSON",
                            L10n.tr("Sécurisé", "Protected")
                        ),
                        toolsCount = 1
                    ),
                    ConnectorView(
                        id = "mcp_notion",
                        kind = "remote_mcp",
                        displayName = "Notion",
                        description = L10n.tr(
                            "Pages et bases Notion connectées à ton gardien.",
                            "Notion pages and databases connected to your keeper."
                        ),
                        connected = true,
                        enabled = true,
                        autonomy = "ask_before_write",
                        accountLabel = "mcp.notion.com",
                        authMode = "bearer",
                        remoteUrl = "https://mcp.notion.com/mcp",
                        capabilities = listOf("search_pages", "read_page", "create_page", "update_database"),
                        toolsCount = 4,
                        updatedAt = now - 900_000L
                    )
                ),
                emailPresets = listOf(
                    EmailPreset(
                        "gmail",
                        L10n.tr("Gmail (Mot de passe d'application)", "Gmail (App Password)"),
                        "imap.gmail.com", 993, true, "smtp.gmail.com", 465, true
                    ),
                    EmailPreset("icloud", "iCloud Mail", "imap.mail.me.com", 993, true, "smtp.mail.me.com", 587, false),
                    EmailPreset("outlook", "Outlook / Office 365", "outlook.office365.com", 993, true, "smtp.office365.com", 587, false),
                    EmailPreset("ovh", "OVHcloud Mail", "ssl0.ovh.net", 993, true, "ssl0.ovh.net", 465, true),
                    EmailPreset("fastmail", "Fastmail", "imap.fastmail.com", 993, true, "smtp.fastmail.com", 465, true)
                ),
                remoteMcpPresets = demoRemoteMcpPresets,
                externalChannels = demoExternalChannels,
                messages = listOf(mainWelcome),
                hasLoadedMessages = true,
                hasMoreMessages = false,
                oldestLoadedMessageId = mainWelcome.id,
                routinePresets = demoRoutinePresets,
                routines = listOf(
                    RoutineRecord(
                        id = "demo_routine_1",
                        name = L10n.tr("Brief matinal", "Morning Brief"),
                        cron = "0 8 * * 1-5",
                        prompt = L10n.tr(
                            "Résume mes emails prioritaires et mes rendez-vous du jour.",
                            "Summarize my priority emails and today's meetings."
                        ),
                        enabled = true,
                        kind = "recurring",
                        notifyOnlyIfRelevant = false,
                        threadId = "main",
                        lastRunAt = now - 7_200_000L,
                        lastStatus = "ok",
                        createdAt = now - 86_400_000L
                    ),
                    RoutineRecord(
                        id = "demo_routine_2",
                        name = L10n.tr("Veille vols Tokyo", "Tokyo Flight Watcher"),
                        cron = "0 */4 * * *",
                        prompt = L10n.tr(
                            "Vérifie si un vol direct Paris-Tokyo passe sous 780€, sinon [NOTHING_NEW].",
                            "Check if a direct Paris–Tokyo flight drops under €780, otherwise [NOTHING_NEW]."
                        ),
                        enabled = true,
                        kind = "watcher",
                        notifyOnlyIfRelevant = true,
                        threadId = "demo_goal_japan",
                        lastRunAt = now - 1_800_000L,
                        lastStatus = "silent",
                        createdAt = now - 43_200_000L
                    )
                ),
                artifacts = demoArtifacts,
                engines = demoEngines,
                activeEngineId = "agy",
                userProfile = demoProfile,
                sentinelSessions = demoSentinelSessions,
                quietHours = demoQuietHours,
                routineRunsById = demoRoutineRunsById.toMap(),
                memories = listOf(
                    MemoryRecord(
                        id = "demo_mem_2",
                        category = "instruction",
                        content = L10n.tr(
                            "Toujours demander une validation Sentinel avant d'envoyer un email.",
                            "Always ask for Sentinel approval before sending an email."
                        ),
                        source = "user",
                        pinned = true,
                        confidence = 1.0,
                        lastAccessedAt = now - 1_800_000L,
                        createdAt = now - 86_400_000L,
                        updatedAt = now - 86_400_000L
                    ),
                    MemoryRecord(
                        id = "demo_mem_1",
                        category = "preference",
                        content = L10n.tr(
                            "Réponses concises en français, orientées action sur mobile.",
                            "Concise, action-oriented answers on mobile."
                        ),
                        source = "agent",
                        pinned = false,
                        confidence = 0.96,
                        lastAccessedAt = now - 3_600_000L,
                        createdAt = now - 172_800_000L,
                        updatedAt = now - 172_800_000L
                    ),
                    MemoryRecord(
                        id = "demo_mem_3",
                        category = "preference",
                        content = L10n.tr(
                            "Préfère les réponses concises en français orientées action sur mobile.",
                            "Prefers concise action-oriented answers on mobile."
                        ),
                        source = "agent",
                        pinned = false,
                        confidence = 0.85,
                        createdAt = now - 259_200_000L,
                        updatedAt = now - 259_200_000L
                    ),
                    MemoryRecord(
                        id = "demo_mem_4",
                        category = "goal",
                        content = L10n.tr(
                            "Voyage à Tokyo prévu en octobre · budget vol direct inférieur à 850 €.",
                            "Tokyo trip planned for October · direct flight budget under €850."
                        ),
                        source = "agent",
                        pinned = false,
                        confidence = 0.94,
                        lastAccessedAt = now - 1_800_000L,
                        createdAt = now - 43_200_000L,
                        updatedAt = now - 43_200_000L
                    )
                ),
                activityLog = listOf(
                    ActivityLogRecord(
                        id = 105L,
                        category = "sentinel",
                        toolName = "gmail_send",
                        title = L10n.tr("Session Sentinel autorisée · Gmail", "Sentinel session approved · Gmail"),
                        detail = L10n.tr(
                            "Autorisation temporaire de 30 min accordée pour la tâche emails.",
                            "Temporary 30-min permission granted for email tasks."
                        ),
                        status = "approved",
                        createdAt = now - 360_000L,
                        threadId = "main",
                        engineId = "agy",
                        durationMs = 190L
                    ),
                    ActivityLogRecord(
                        id = 104L,
                        category = "browser",
                        toolName = "browser_navigate",
                        title = L10n.tr("Comparaison vols ANA / Air France", "ANA / Air France flight comparison"),
                        detail = L10n.tr(
                            "Extraction de 6 vols directs Paris → Tokyo en octobre.",
                            "Checked 6 direct Paris → Tokyo flights for October."
                        ),
                        status = "ok",
                        createdAt = now - 1_800_000L,
                        threadId = "demo_goal_japan",
                        engineId = "agy",
                        durationMs = 2480L
                    ),
                    ActivityLogRecord(
                        id = 103L,
                        category = "memory",
                        toolName = "memory_save",
                        title = L10n.tr("Souvenir enregistré · Objectif Japon", "Memory saved · Japan Goal"),
                        detail = L10n.tr(
                            "Budget vol direct Paris → Tokyo inférieur à 850 €.",
                            "Direct Paris → Tokyo flight budget under €850."
                        ),
                        status = "ok",
                        createdAt = now - 3_600_000L,
                        threadId = "demo_goal_japan",
                        engineId = "claude",
                        durationMs = 65L
                    ),
                    ActivityLogRecord(
                        id = 102L,
                        category = "routine",
                        toolName = "routine_run",
                        title = L10n.tr("Routine · Brief matinal", "Routine · Morning Brief"),
                        detail = L10n.tr(
                            "3 emails prioritaires et 2 rendez-vous synthétisés.",
                            "Summarized 3 priority emails and 2 meetings."
                        ),
                        status = "ok",
                        createdAt = now - 7_200_000L,
                        threadId = "main",
                        engineId = "agy",
                        durationMs = 1420L
                    ),
                    ActivityLogRecord(
                        id = 101L,
                        category = "connector",
                        toolName = "web_fetch",
                        title = L10n.tr("Lecture web", "Web reader"),
                        detail = "https://ruzu.me",
                        status = "ok",
                        createdAt = now - 14_400_000L,
                        threadId = "main",
                        engineId = "agy",
                        durationMs = 310L
                    )
                ),
                isPairing = false,
                onboardingStatus = null
            )
        }
    }

    private fun handleDemoMessage(text: String) {
        val activeTid = _uiState.value.activeThreadId
        val now = System.currentTimeMillis()
        val userMsg = ChatMessage(id = now, threadId = activeTid, role = "user", text = text, createdAt = now)
        _uiState.update {
            val nextMsgs = it.messages + userMsg
            demoMessagesByThread[activeTid] = nextMsgs
            it.copy(
                messages = nextMsgs,
                threads = updateDemoThreadSummary(it.threads, activeTid, nextMsgs),
                isSending = true,
                pendingImages = emptyList(),
                errorMessage = null
            )
        }
        viewModelScope.launch {
            val step1Start = System.currentTimeMillis()
            _uiState.update {
                it.copy(
                    streamingTools = listOf(
                        ToolEventRecord(
                            id = "demo_step_1",
                            name = "memory_search",
                            status = "running",
                            startedAt = step1Start,
                            summary = L10n.tr("Recherche dans ta mémoire privée…", "Searching your private memory…")
                        )
                    )
                )
            }
            delay(420)
            _uiState.update {
                it.copy(
                    streamingTools = listOf(
                        ToolEventRecord(
                            id = "demo_step_1",
                            name = "memory_search",
                            status = "done",
                            startedAt = step1Start,
                            finishedAt = step1Start + 420L,
                            durationMs = 420L,
                            summary = L10n.tr(
                                "Mémoire privée consultée (2 faits pertinents)",
                                "Checked your private memory (2 relevant facts)"
                            )
                        ),
                        ToolEventRecord(
                            id = "demo_step_2",
                            name = "web_fetch",
                            status = "running",
                            startedAt = step1Start + 420L,
                            summary = L10n.tr("Préparation de la réponse…", "Preparing reply…")
                        )
                    )
                )
            }
            delay(450)
            val lower = text.lowercase()
            if (lower.contains("mail") || lower.contains("gmail")) {
                val approval = VaultApprovalRequest(
                    id = "demo-sentinel-${System.currentTimeMillis()}",
                    domain = "sentinel",
                    reason = L10n.tr(
                        "Ruzu souhaite envoyer cet email via Gmail :",
                        "Ruzu wants to send this email via Gmail:"
                    ),
                    kind = "choice",
                    title = L10n.tr("Validation · Envoi d'email", "Approval · Send email"),
                    allowCancel = true,
                    previewFields = listOf(
                        VaultPreviewField(
                            L10n.tr("À", "To"),
                            L10n.tr("alex@exemple.fr", "alex@example.com")
                        ),
                        VaultPreviewField(
                            L10n.tr("Objet", "Subject"),
                            L10n.tr("Point projet de demain", "Tomorrow's project sync")
                        ),
                        VaultPreviewField(
                            L10n.tr("Aperçu", "Preview"),
                            L10n.tr(
                                "Bonjour Alex, je te confirme notre appel demain à 10h. À très vite !",
                                "Hi Alex, confirming our call tomorrow at 10 AM. Talk soon!"
                            )
                        )
                    ),
                    choices = listOf(
                        VaultChoiceOption(
                            id = "approve",
                            label = L10n.tr("Envoyer l'email", "Send email"),
                            description = L10n.tr("Envoi immédiat via Gmail", "Send immediately via Gmail"),
                            secondary = false
                        ),
                        VaultChoiceOption(
                            id = "approve_session",
                            label = L10n.tr("Autoriser pour cette tâche (30 min)", "Allow for this task (30 min)"),
                            description = L10n.tr("Ne plus redemander pendant 30 min", "Don't ask again for 30 min"),
                            secondary = false
                        ),
                        VaultChoiceOption(
                            id = "draft",
                            label = L10n.tr("Enregistrer en brouillon", "Save as draft"),
                            description = L10n.tr("Aucun envoi — tu pourras relire avant", "Not sent — review it first"),
                            secondary = false
                        )
                    ),
                    hubPublicKeySpkiB64 = ""
                )
                _uiState.update {
                    it.copy(
                        isSending = false,
                        streamingTools = emptyList(),
                        activeVaultApproval = approval,
                        approvalStep = "choice",
                        approvalPromptHint = approval.reason
                    )
                }
            } else if (lower.contains("connect") || lower.contains("eleven") || lower.contains("login")) {
                val approval = VaultApprovalRequest(
                    id = "demo-choice-${System.currentTimeMillis()}",
                    domain = "elevenlabs.io",
                    reason = L10n.tr("Choisis ta méthode de connexion préférée :", "Choose how you'd like to sign in:"),
                    kind = "choice",
                    title = L10n.tr("Connexion à ElevenLabs", "Sign in to ElevenLabs"),
                    secondaryLabel = L10n.tr("Autres moyens de se connecter", "Other ways to sign in"),
                    allowCancel = true,
                    choices = listOf(
                        VaultChoiceOption(
                            id = "gpm",
                            label = L10n.tr(
                                "Continuer avec Google Password Manager",
                                "Continue with Google Password Manager"
                            ),
                            description = L10n.tr("Remplissage automatique sécurisé", "Secure automatic fill"),
                            secondary = false
                        ),
                        VaultChoiceOption(
                            id = "google_sso",
                            label = L10n.tr(
                                "Se connecter avec Google (Google Sign-In)",
                                "Sign in with Google"
                            ),
                            description = L10n.tr("Compte Google connecté", "Connected Google account"),
                            secondary = true
                        ),
                        VaultChoiceOption(
                            id = "manual",
                            label = L10n.tr("Saisir mes identifiants", "Enter my credentials"),
                            description = L10n.tr("Depuis ton téléphone", "From your phone"),
                            secondary = true
                        )
                    ),
                    hubPublicKeySpkiB64 = ""
                )
                _uiState.update {
                    it.copy(
                        isSending = false,
                        streamingTools = emptyList(),
                        activeVaultApproval = approval,
                        approvalStep = "choice",
                        approvalPromptHint = L10n.tr("Choisis ta méthode de connexion :", "Choose how to sign in:")
                    )
                }
            } else {
                val replyTs = System.currentTimeMillis() + 1
                val reply = ChatMessage(
                    id = replyTs,
                    threadId = activeTid,
                    role = "assistant",
                    text = L10n.tr(
                        "Reçu en mode démo ! Sur ton serveur privé **Ruzu**, je pilote ton navigateur en autonomie et j'exécute tes tâches en arrière-plan.\n\nAppuie sur **Connecter mon serveur →** en haut pour scanner le QR code de ton serveur.",
                        "Got it in demo mode! On your private **Ruzu** server, I can browse autonomously and run tasks for you in the background.\n\nTap **Connect my server →** at the top to scan your server's QR code."
                    ),
                    toolEvents = listOf(
                        ToolEventRecord(
                            id = "demo_step_1",
                            name = "memory_search",
                            status = "done",
                            durationMs = 420L,
                            summary = L10n.tr(
                                "Mémoire privée consultée (2 faits pertinents)",
                                "Checked your private memory (2 relevant facts)"
                            )
                        ),
                        ToolEventRecord(
                            id = "demo_step_2",
                            name = "web_fetch",
                            status = "done",
                            durationMs = 450L,
                            summary = L10n.tr("Synthèse préparée", "Summary ready")
                        )
                    ),
                    createdAt = replyTs
                )
                val shouldSpeak = _uiState.value.autoReadAloud
                _uiState.update { state ->
                    val nextMsgs = if (state.activeThreadId == activeTid) state.messages + reply else state.messages
                    demoMessagesByThread[activeTid] = (demoMessagesByThread[activeTid].orEmpty()) + reply
                    state.copy(
                        isSending = false,
                        streamingTools = emptyList(),
                        messages = nextMsgs,
                        threads = updateDemoThreadSummary(state.threads, activeTid, demoMessagesByThread[activeTid].orEmpty()),
                        pendingAutoReadMessage = if (shouldSpeak && state.activeThreadId == activeTid) reply else state.pendingAutoReadMessage
                    )
                }
            }
        }
    }

    private fun updateDemoThreadSummary(
        threads: List<ThreadRecord>,
        threadId: String,
        messages: List<ChatMessage>
    ): List<ThreadRecord> {
        val last = messages.lastOrNull()
        val preview = last?.text?.replace("\n", " ")?.take(90).orEmpty()
        return threads.map { t ->
            if (t.id == threadId) {
                t.copy(
                    messageCount = messages.size,
                    lastMessagePreview = preview,
                    updatedAt = last?.createdAt ?: System.currentTimeMillis()
                )
            } else t
        }
    }

    private fun buildDemoArtifactContent(artifact: ArtifactRecord): String {
        return if (artifact.id == "demo_art_2" || artifact.filename.endsWith(".csv", ignoreCase = true)) {
            L10n.tr(
                """
                Compagnie,Vol,Depart,Arrivee,Prix_EUR,Escale
                ANA,NH216,2026-10-12 20:00,2026-10-13 15:25,812,Direct
                Air France,AF274,2026-10-12 21:55,2026-10-13 17:30,849,Direct
                JAL,JL046,2026-10-13 19:15,2026-10-14 14:40,865,Direct
                """.trimIndent(),
                """
                Airline,Flight,Departure,Arrival,Price_EUR,Stops
                ANA,NH216,2026-10-12 20:00,2026-10-13 15:25,812,Direct
                Air France,AF274,2026-10-12 21:55,2026-10-13 17:30,849,Direct
                JAL,JL046,2026-10-13 19:15,2026-10-14 14:40,865,Direct
                """.trimIndent()
            )
        } else {
            L10n.tr(
                """
                # ${artifact.title.ifBlank { artifact.filename }}

                Document généré par Ruzu (mode démo hors ligne).

                - 3 emails prioritaires identifiés aujourd'hui
                - 1 action recommandée : confirmer le rendez-vous projet avec Alex
                - Aucun email envoyé sans validation Sentinel
                """.trimIndent(),
                """
                # ${artifact.title.ifBlank { artifact.filename }}

                Document generated by Ruzu (offline demo mode).

                - 3 priority emails identified today
                - 1 suggested action: confirm tomorrow's project sync with Alex
                - No email sent without Sentinel approval
                """.trimIndent()
            )
        }
    }

    fun testConnection(serverUrl: String, authToken: String) {
        val trimmed = serverUrl.trim()
        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(settingsTestStatus = L10n.tr("Adresse du serveur requise.", "Server URL is required."))
            }
            return
        }
        val probeApi = HubApiClient().apply {
            config = HubConfig(
                serverUrl = HubApiClient.normalizeBaseUrl(trimmed),
                authToken = authToken.trim()
            )
        }
        _uiState.update { it.copy(settingsTestStatus = L10n.tr("Test en cours…", "Testing connection…")) }
        viewModelScope.launch {
            runCatching {
                val health = probeApi.getHealth()
                probeApi.getMessages()
                health
            }.onSuccess { h ->
                val aiReady = if (h.acpReady) L10n.tr("IA prête", "AI ready") else L10n.tr("IA en démarrage", "AI starting")
                val browser = if (h.browserReady) L10n.tr("Navigateur prêt", "Browser ready") else L10n.tr("Navigateur hors ligne", "Browser offline")
                _uiState.update {
                    it.copy(
                        settingsTestStatus = L10n.tr(
                            "Connexion réussie · $aiReady · $browser",
                            "Connected · $aiReady · $browser"
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        settingsTestStatus = L10n.tr("Échec : ${err.message}", "Failed: ${err.message}")
                    )
                }
            }
        }
    }

    fun resetThread() {
        val activeTid = _uiState.value.activeThreadId
        if (_uiState.value.config.isDemoMode) {
            demoMessagesByThread[activeTid] = emptyList()
            _uiState.update {
                it.copy(
                    messages = emptyList(),
                    threads = updateDemoThreadSummary(it.threads, activeTid, emptyList()),
                    isSettingsOpen = false
                )
            }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.resetThread(activeTid) }
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            messages = emptyList(),
                            hasLoadedMessages = true,
                            hasMoreMessages = false,
                            oldestLoadedMessageId = null,
                            isLoadingOlderMessages = false,
                            isSettingsOpen = false
                        )
                    }
                    if (activeTid == "main") {
                        viewModelScope.launch(Dispatchers.IO) { messageCache.clear() }
                    }
                    refreshThreads()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun activateRoutinePreset(preset: RoutinePreset) {
        createRoutine(
            name = preset.name,
            cron = preset.cron.ifBlank { "*/15 * * * *" },
            prompt = preset.prompt.ifBlank { preset.description },
            kind = preset.kind.ifBlank { "watcher" },
            runAt = null,
            notifyOnlyIfRelevant = preset.notifyOnlyIfRelevant
        )
    }

    fun createRoutine(
        name: String,
        cron: String,
        prompt: String,
        kind: String = "recurring",
        runAt: Long? = null,
        notifyOnlyIfRelevant: Boolean = false
    ) {
        val threadId = _uiState.value.activeThreadId
        if (_uiState.value.config.isDemoMode) {
            val now = System.currentTimeMillis()
            val created = RoutineRecord(
                id = "demo_routine_$now",
                name = name,
                cron = if (kind == "once") "" else cron,
                prompt = prompt,
                enabled = true,
                kind = kind,
                runAt = if (kind == "once") runAt else null,
                notifyOnlyIfRelevant = notifyOnlyIfRelevant || kind == "watcher",
                threadId = threadId,
                createdAt = now
            )
            _uiState.update { it.copy(routines = listOf(created) + it.routines) }
            return
        }
        viewModelScope.launch {
            runCatching {
                apiClient.createRoutine(
                    name = name,
                    cron = if (kind == "once") "" else cron,
                    prompt = prompt,
                    kind = kind,
                    runAt = if (kind == "once") runAt else null,
                    notifyOnlyIfRelevant = notifyOnlyIfRelevant || kind == "watcher",
                    threadId = threadId
                )
            }
                .onSuccess { created ->
                    _uiState.update { it.copy(routines = listOf(created) + it.routines) }
                }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun toggleRoutine(id: String, enabled: Boolean) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                state.copy(routines = state.routines.map { if (it.id == id) it.copy(enabled = enabled) else it })
            }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.toggleRoutine(id, enabled) }
                .onSuccess { updated ->
                    _uiState.update { state ->
                        state.copy(routines = state.routines.map { if (it.id == id) updated else it })
                    }
                }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun runRoutineNow(id: String) {
        if (_uiState.value.config.isDemoMode) {
            val routine = _uiState.value.routines.firstOrNull { it.id == id } ?: return
            val now = System.currentTimeMillis()
            val msg = ChatMessage(
                id = now,
                role = "routine",
                text = L10n.tr(
                    "**${routine.name}** (démo) : exécution simulée terminée avec succès.",
                    "**${routine.name}** (demo): simulated run completed successfully."
                )
            )
            _uiState.update { state ->
                state.copy(
                    isRoutinesOpen = false,
                    messages = state.messages + msg,
                    routines = state.routines.map {
                        if (it.id == id) it.copy(lastRunAt = now, lastStatus = "ok") else it
                    }
                )
            }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.runRoutineNow(id) }
                .onSuccess {
                    refreshRoutines()
                    refreshHealthAndMessages()
                    refreshActivity()
                }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun deleteRoutine(id: String) {
        if (_uiState.value.config.isDemoMode) {
            demoRoutineRunsById.remove(id)
            _uiState.update { state ->
                state.copy(
                    routines = state.routines.filterNot { it.id == id },
                    routineRunsById = state.routineRunsById - id
                )
            }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.deleteRoutine(id) }
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            routines = state.routines.filterNot { it.id == id },
                            routineRunsById = state.routineRunsById - id
                        )
                    }
                }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun updateRoutine(
        id: String,
        name: String? = null,
        cron: String? = null,
        prompt: String? = null,
        enabled: Boolean? = null,
        kind: String? = null,
        runAt: Long? = null,
        notifyOnlyIfRelevant: Boolean? = null
    ) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                state.copy(
                    routines = state.routines.map { r ->
                        if (r.id == id) {
                            r.copy(
                                name = name?.trim()?.takeIf { it.isNotEmpty() } ?: r.name,
                                cron = cron?.trim() ?: r.cron,
                                prompt = prompt?.trim()?.takeIf { it.isNotEmpty() } ?: r.prompt,
                                enabled = enabled ?: r.enabled,
                                kind = kind ?: r.kind,
                                runAt = runAt ?: r.runAt,
                                notifyOnlyIfRelevant = notifyOnlyIfRelevant ?: r.notifyOnlyIfRelevant
                            )
                        } else r
                    }
                )
            }
            return
        }
        viewModelScope.launch {
            runCatching {
                apiClient.updateRoutine(
                    id,
                    UpdateRoutineRequest(
                        name = name?.trim()?.takeIf { it.isNotEmpty() },
                        cron = cron?.trim(),
                        prompt = prompt?.trim()?.takeIf { it.isNotEmpty() },
                        enabled = enabled,
                        kind = kind,
                        runAt = runAt,
                        notifyOnlyIfRelevant = notifyOnlyIfRelevant
                    )
                )
            }.onSuccess { updated ->
                _uiState.update { state ->
                    state.copy(routines = state.routines.map { if (it.id == id) updated else it })
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.message ?: L10n.tr("Mise à jour impossible.", "Unable to update."))
                }
            }
        }
    }

    fun snoozeRoutine(id: String, minutes: Int? = null, untilTomorrowMorning: Boolean = false) {
        if (_uiState.value.config.isDemoMode) {
            val base = _uiState.value.routines.firstOrNull { it.id == id } ?: return
            val now = System.currentTimeMillis()
            val targetAt = if (untilTomorrowMorning) {
                java.util.Calendar.getInstance().apply {
                    add(java.util.Calendar.DAY_OF_YEAR, 1)
                    set(java.util.Calendar.HOUR_OF_DAY, 9)
                    set(java.util.Calendar.MINUTE, 0)
                    set(java.util.Calendar.SECOND, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                }.timeInMillis
            } else {
                now + ((minutes ?: 15).coerceAtLeast(1) * 60_000L)
            }
            val snoozed = RoutineRecord(
                id = "demo_snooze_$now",
                name = L10n.tr("${base.name} (reporté)", "${base.name} (snoozed)"),
                cron = "",
                prompt = base.prompt,
                enabled = true,
                kind = "once",
                runAt = targetAt,
                notifyOnlyIfRelevant = false,
                threadId = base.threadId,
                createdAt = now
            )
            _uiState.update { state ->
                state.copy(
                    routines = listOf(snoozed) + state.routines,
                    errorMessage = if (untilTomorrowMorning) {
                        L10n.tr("Reporté à demain 9h00 (démo).", "Snoozed until tomorrow 9:00 AM (demo).")
                    } else {
                        L10n.tr(
                            "Reporté de ${minutes ?: 15} min (démo).",
                            "Snoozed for ${minutes ?: 15} min (demo)."
                        )
                    }
                )
            }
            return
        }
        viewModelScope.launch {
            runCatching {
                apiClient.snoozeRoutine(
                    id = id,
                    minutes = if (untilTomorrowMorning) null else minutes,
                    untilTomorrowMorning = if (untilTomorrowMorning) true else null
                )
            }.onSuccess { resp ->
                _uiState.update { state ->
                    val nextList = when {
                        resp.routines.isNotEmpty() -> resp.routines
                        resp.routine != null -> listOf(resp.routine) + state.routines
                        else -> state.routines
                    }
                    state.copy(routines = nextList)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.message ?: L10n.tr("Report impossible.", "Unable to snooze."))
                }
            }
        }
    }

    fun loadRoutineRuns(id: String) {
        if (_uiState.value.config.isDemoMode) {
            val existing = demoRoutineRunsById[id] ?: RoutineRunsResponse(
                runs = emptyList(),
                stats = RoutineRunStats(total = 0, alerts = 0, silent = 0)
            )
            _uiState.update { state ->
                state.copy(routineRunsById = state.routineRunsById + (id to existing))
            }
            return
        }
        _uiState.update { it.copy(loadingRoutineRunsId = id) }
        viewModelScope.launch {
            runCatching { apiClient.getRoutineRuns(id, limit = 20) }
                .onSuccess { resp ->
                    _uiState.update { state ->
                        state.copy(
                            loadingRoutineRunsId = if (state.loadingRoutineRunsId == id) null else state.loadingRoutineRunsId,
                            routineRunsById = state.routineRunsById + (id to resp)
                        )
                    }
                }
                .onFailure {
                    _uiState.update { state ->
                        state.copy(
                            loadingRoutineRunsId = if (state.loadingRoutineRunsId == id) null else state.loadingRoutineRunsId
                        )
                    }
                }
        }
    }

    fun refreshNotificationPrefs() {
        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.getNotificationPrefs() }
                .onSuccess { prefs -> _uiState.update { it.copy(quietHours = prefs) } }
        }
    }

    fun saveQuietHours(
        enabled: Boolean,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        allowSentinelUrgent: Boolean
    ) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                state.copy(
                    quietHours = state.quietHours.copy(
                        enabled = enabled,
                        startHour = startHour.coerceIn(0, 23),
                        startMinute = startMinute.coerceIn(0, 59),
                        endHour = endHour.coerceIn(0, 23),
                        endMinute = endMinute.coerceIn(0, 59),
                        allowSentinelUrgent = allowSentinelUrgent
                    ),
                    quietHoursStatusMessage = L10n.tr(
                        "Heures calmes enregistrées (mode démo).",
                        "Quiet hours saved (demo mode)."
                    )
                )
            }
            return
        }
        _uiState.update { it.copy(isSavingQuietHours = true, quietHoursStatusMessage = null) }
        viewModelScope.launch {
            runCatching {
                apiClient.saveNotificationPrefs(
                    UpdateNotificationPrefsRequest(
                        enabled = enabled,
                        startHour = startHour.coerceIn(0, 23),
                        startMinute = startMinute.coerceIn(0, 59),
                        endHour = endHour.coerceIn(0, 23),
                        endMinute = endMinute.coerceIn(0, 59),
                        allowSentinelUrgent = allowSentinelUrgent
                    )
                )
            }.onSuccess { saved ->
                _uiState.update {
                    it.copy(
                        quietHours = saved,
                        isSavingQuietHours = false,
                        quietHoursStatusMessage = L10n.tr(
                            "Heures calmes enregistrées sur ton serveur privé.",
                            "Quiet hours saved on your private server."
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSavingQuietHours = false,
                        quietHoursStatusMessage = err.message
                            ?: L10n.tr(
                                "Impossible d'enregistrer les heures calmes.",
                                "Unable to save quiet hours."
                            )
                    )
                }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun refreshPushRegistration() {
        if (!canCallLiveHub()) return
        registerPushIfAvailable()
    }

    private fun registerPushIfAvailable() {
        val deviceId = apiClient.config.deviceId
        DotNotifications.requestFcmTokenIfConfigured(getApplication()) { token ->
            viewModelScope.launch {
                runCatching { apiClient.registerPushToken(token, deviceId) }
            }
        }
    }

    private fun encodeUriToJpegBase64(uri: Uri): ImageAttachment? {
        return runCatching {
            val resolver = getApplication<Application>().contentResolver
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return null

            val maxDim = 1280
            val scale = minOf(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height, 1f)
            val target = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                decoded
            }

            val baos = ByteArrayOutputStream()
            target.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            if (target !== decoded) decoded.recycle()
            target.recycle()
            ImageAttachment(
                data = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP),
                mimeType = "image/jpeg"
            )
        }.getOrNull()
    }

    override fun onCleared() {
        engineAuthPollJob?.cancel()
        stopLoopbackOAuthRelay()
        pushPollJob?.cancel()
        wsClient.stop()
        super.onCleared()
    }

    companion object {
        private const val MESSAGES_PAGE_SIZE = 40
        private val ENGINE_AUTH_ERROR_REGEX = Regex(
            "authentication required|unauthorized|invalid.*api.*key|not authenticated|login required",
            RegexOption.IGNORE_CASE
        )
    }
}
