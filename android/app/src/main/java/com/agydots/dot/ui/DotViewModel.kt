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
import com.agydots.dot.data.ExternalChannelView
import com.agydots.dot.data.HealthResponse
import com.agydots.dot.data.HubApiClient
import com.agydots.dot.data.HubConfig
import com.agydots.dot.data.HubConfigStore
import com.agydots.dot.data.HubWebSocketClient
import com.agydots.dot.data.ImageAttachment
import com.agydots.dot.data.LocalMessageCache
import com.agydots.dot.data.MemoryRecord
import com.agydots.dot.data.MessagesResponse
import com.agydots.dot.data.PairingUriParser
import com.agydots.dot.data.PatchThreadRequest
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

    private fun handleWsEvent(event: WsEvent) {
        when (event) {
            is WsEvent.Ready -> {
                _uiState.update { state ->
                    state.copy(
                        health = state.health?.copy(acpReady = event.acpReady)
                            ?: HealthResponse(ok = true, acpReady = event.acpReady)
                    )
                }
            }

            is WsEvent.ChatStart -> {
                if (event.threadId != _uiState.value.activeThreadId) return
                _uiState.update { state ->
                    val updatedMessages = if (
                        event.userMessage != null &&
                        state.messages.none { it.id == event.userMessage.id }
                    ) {
                        state.messages + event.userMessage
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
                        title = "Ruzu attend ton action",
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
                _uiState.update {
                    it.copy(
                        streamingRunId = null,
                        streamingText = "",
                        streamingThought = "",
                        streamingTools = emptyList(),
                        streamingRichBlocks = emptyList(),
                        isSending = false,
                        errorMessage = event.error
                    )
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
                        title = "Routine ${event.routine?.name ?: "Ruzu"} terminée",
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
                        "signup" -> "Ruzu · Créer un compte sur ${event.approval.domain}"
                        "otp" -> "Ruzu · Code de vérification (${event.approval.domain})"
                        "push" -> "Ruzu · Validation (${event.approval.domain})"
                        "choice" -> "Ruzu · ${event.approval.title ?: "Ton choix est requis"}"
                        else -> "Ruzu · Connexion à ${event.approval.domain}"
                    }
                    DotNotifications.showAlert(
                        context = getApplication(),
                        title = title,
                        body = event.approval.reason.ifBlank { "Action demandée" },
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
                    state.copy(
                        activeEngineId = event.active.ifBlank { state.activeEngineId },
                        engines = event.engines.ifEmpty { state.engines }
                    )
                }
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
                it.copy(extensionStatusMessage = "OAuth 2.1 MCP disponible dès que tu connectes ta VM Ruzu.")
            }
            return
        }
        _uiState.update { it.copy(isBusyConnector = true, extensionStatusMessage = "Découverte OAuth 2.1…") }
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
                            extensionStatusMessage = resp.error ?: "URL OAuth MCP indisponible."
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            extensionStatusMessage = "Autorisation ${resp.displayName} ouverte…",
                            pendingOAuthLaunchUrl = resp.authorizeUrl
                        )
                    }
                }
            }.onFailure { err ->
                reportClientError("mcp_oauth_start", err.message ?: "startMcpOAuth failed")
                _uiState.update {
                    it.copy(
                        isBusyConnector = false,
                        extensionStatusMessage = err.message ?: "Ce serveur MCP nécessite peut-être une clé API."
                    )
                }
            }
        }
    }

    fun bridgeEngineMcp(engineId: String, mcpName: String) {
        if (!canCallLiveHub()) return
        _uiState.update { it.copy(isBusyConnector = true, extensionStatusMessage = "Partage de $mcpName vers tous les agents…") }
        viewModelScope.launch {
            runCatching { apiClient.bridgeEngineMcp(engineId, mcpName) }
                .onSuccess { resp ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            gatewayOverview = resp.overview ?: it.gatewayOverview,
                            extensionStatusMessage = "$mcpName partagé sur tous tes moteurs ACP."
                        )
                    }
                    refreshConnectors()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            extensionStatusMessage = err.message ?: "Impossible de partager $mcpName."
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
                            extensionStatusMessage = "Connecteur partagé retiré."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            extensionStatusMessage = err.message ?: "Impossible de retirer le connecteur."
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
                    extensionStatusMessage = "Google Workspace connecté (mode démo)."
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
                                extensionStatusMessage = "URL OAuth indisponible."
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
                            extensionStatusMessage = err.message ?: "Impossible de démarrer la connexion Google."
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
        val serviceLabel = if (isMcp) "Connecteur MCP" else "Google Workspace"

        if (status == "error" || oauthError.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    isBusyConnector = false,
                    isExtensionsOpen = false,
                    isSettingsOpen = true,
                    settingsInitialTab = 1,
                    extensionStatusMessage = "Connexion $serviceLabel annulée${if (oauthError.isNotEmpty()) " ($oauthError)" else ""}."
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
                    settingsInitialTab = 1,
                    extensionStatusMessage = if (isMcp) {
                        "Connecteur MCP connecté et partagé sur tous tes moteurs ACP."
                    } else {
                        "Google Workspace connecté directement sur ta VM."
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
                    settingsInitialTab = 1,
                    extensionStatusMessage = "Finalisation sécurisée sur ta VM…"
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
                                    "${resp.connector?.displayName ?: "Serveur MCP"} connecté · partagé sur tous les agents ACP."
                                } else {
                                    "Google Workspace connecté · jetons chiffrés sur ta VM."
                                }
                            )
                        }
                        refreshConnectors()
                    }
                    .onFailure { err ->
                        _uiState.update {
                            it.copy(
                                isBusyConnector = false,
                                extensionStatusMessage = err.message ?: "Échec de l'échange OAuth."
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
                    extensionStatusMessage = "Boîte ${request.email.trim()} connectée (mode démo)."
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isBusyConnector = true,
                extensionStatusMessage = "Vérification IMAP/SMTP sur ta VM…"
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.configureEmailImap(request) }
                .onSuccess { resp ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            connectors = resp.connectors.ifEmpty { it.connectors },
                            extensionStatusMessage = "Boîte email connectée et chiffrée sur ta VM."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            extensionStatusMessage = err.message ?: "Connexion IMAP/SMTP refusée."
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
                        it.copy(extensionStatusMessage = err.message ?: "Mise à jour impossible.")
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
                description = "Serveur MCP distant connecté en mode démo.",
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
                    extensionStatusMessage = "Serveur MCP « $cleanName » connecté · ${demoTools.size} outils découverts (démo)."
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isBusyConnector = true,
                extensionStatusMessage = "Connexion au serveur MCP « $cleanName »…"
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
                            extensionStatusMessage = "Serveur MCP « $cleanName » connecté ($count outils)."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            extensionStatusMessage = err.message ?: "Impossible de connecter le serveur MCP."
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
                    extensionStatusMessage = "Outils de « ${target?.displayName ?: id} » actualisés (démo)."
                )
            }
            return
        }
        _uiState.update { it.copy(isBusyConnector = true, extensionStatusMessage = "Actualisation des outils MCP…") }
        viewModelScope.launch {
            runCatching { apiClient.refreshRemoteMcpConnector(id) }
                .onSuccess { resp ->
                    val count = resp.connector?.toolsCount ?: resp.connector?.capabilities?.size ?: 0
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            connectors = resp.connectors.ifEmpty { it.connectors },
                            extensionStatusMessage = "Outils MCP actualisés ($count outils découverts)."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyConnector = false,
                            extensionStatusMessage = err.message ?: "Actualisation MCP impossible."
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
                    extensionStatusMessage = "Connecteur déconnecté (démo)."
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
                            extensionStatusMessage = "Connecteur déconnecté et jetons purgés."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(extensionStatusMessage = err.message ?: "Déconnexion impossible.")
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
                extensionStatusMessage = null
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.startAgentSiteConnection(domain, url) }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(errorMessage = err.message ?: "Impossible de démarrer la connexion.")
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
                isSentinel && choiceId == "draft" ->
                    "Brouillon enregistré (démo) dans Gmail pour **alex@exemple.fr** · *« Point projet de demain »*. Aucun email n'a été envoyé."
                isSentinel && choiceId == "approve_session" ->
                    "Email envoyé (démo) à **alex@exemple.fr** · *« Point projet de demain »*. Sentinel est autorisé pour cette tâche pendant **30 minutes**."
                isSentinel ->
                    "Email envoyé (démo) à **alex@exemple.fr** · *« Point projet de demain »* après validation Sentinel."
                else ->
                    "C'est fait (démo) : méthode **« $chosenLabel »** sélectionnée pour **${approval.domain}**. Sur ta propre VM Ruzu, je finalise ensuite la connexion et la 2FA automatiquement en arrière-plan."
            }
            val demoAct = if (isSentinel) {
                ActivityLogRecord(
                    id = now,
                    category = "sentinel",
                    toolName = "gmail_send",
                    title = if (choiceId == "draft") "Enregistré en brouillon Gmail" else "Email envoyé via Gmail",
                    detail = if (choiceId == "approve_session") {
                        "alex@exemple.fr · Autorisé pour cette tâche (30 min)"
                    } else {
                        "alex@exemple.fr · Point projet de demain"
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
                            approvalFeedbackMessage = err.message ?: "Impossible d'envoyer ton choix."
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
                            approvalFeedbackMessage = err.message ?: "Impossible de confirmer la validation."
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
                    extensionStatusMessage = "$domain déconnecté (démo)."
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
                            isExtensionsOpen = resp.mode == "authorized",
                            extensionStatusMessage = null
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isConnectingGoogle = false,
                            extensionStatusMessage = err.message ?: "Impossible d'activer Google Password Manager."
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
                extensionStatusMessage = "Connexion à Google en cours…"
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
                        extensionStatusMessage = err.message ?: "Impossible de se connecter à Google pour le moment."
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
                                ?: "Aucun onglet web ouvert."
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
                        approvalFeedbackMessage = err.message ?: "Impossible de transférer la session."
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
                                    ?: "Aucun mot de passe trouvé dans Google Password Manager pour ${approval.domain}. Utilise le formulaire natif ci-dessous."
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
                        approvalFeedbackMessage = err.message ?: "Échec de la connexion"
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
                        approvalFeedbackMessage = err.message ?: "Échec de validation du code"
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
                        approvalFeedbackMessage = resp.error ?: resp.promptHint ?: "Identifiants refusés par le site.",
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
            runCatching { apiClient.rejectVaultApproval(approval.id, "Reprise manuelle dans le navigateur") }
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
                            cur.copy(
                                messages = merged,
                                hasLoadedMessages = true,
                                hasMoreMessages = hasMore,
                                oldestLoadedMessageId = nextBefore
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
                        threadTitle = titleById[tid] ?: "Fil principal",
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
                            append("Objectif **« $cleanTitle »** créé (mode démo).")
                            if (cleanGoal.isNotEmpty()) {
                                append("\n\nBrief retenu : *$cleanGoal*")
                            }
                            append("\n\nDis-moi par quoi tu veux commencer ou active une veille proactive dédiée.")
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
                    _uiState.update { it.copy(errorMessage = err.message ?: "Impossible de créer le fil.") }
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
        _uiState.update {
            it.copy(
                isSending = true,
                streamingRichBlocks = emptyList(),
                pendingImages = emptyList(),
                errorMessage = null
            )
        }
        viewModelScope.launch {
            runCatching {
                apiClient.sendMessage(text.ifEmpty { "(Image envoyée)" }, images, threadId = threadId)
            }.onSuccess { resp ->
                if (_uiState.value.activeThreadId == threadId) {
                    val shouldAutoRead = _uiState.value.autoReadAloud &&
                        resp.assistantMessage.text.isNotBlank() &&
                        lastAutoReadMessageId != resp.assistantMessage.id
                    if (shouldAutoRead) {
                        lastAutoReadMessageId = resp.assistantMessage.id
                    }
                    _uiState.update { state ->
                        var next = state.messages
                        if (next.none { it.id == resp.userMessage.id }) next = next + resp.userMessage
                        if (next.none { it.id == resp.assistantMessage.id }) next = next + resp.assistantMessage
                        state.copy(
                            messages = next,
                            hasLoadedMessages = true,
                            oldestLoadedMessageId = state.oldestLoadedMessageId ?: next.firstOrNull()?.id,
                            isSending = false,
                            streamingRunId = null,
                            streamingText = "",
                            streamingThought = "",
                            streamingTools = emptyList(),
                            streamingRichBlocks = emptyList(),
                            pendingAutoReadMessage = if (shouldAutoRead) resp.assistantMessage else state.pendingAutoReadMessage
                        )
                    }
                    persistActiveMainCache()
                }
                refreshBrowserTabs()
                refreshConnections()
                refreshThreads()
                refreshArtifacts()
            }.onFailure { err ->
                reportClientError("send_message", err.message ?: "sendMessage failed")
                _uiState.update {
                    it.copy(
                        isSending = false,
                        errorMessage = err.message ?: "Impossible d'envoyer le message"
                    )
                }
            }
        }
    }

    fun cancelCurrentRun() {
        viewModelScope.launch {
            runCatching { apiClient.cancelRun() }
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
                _uiState.update { it.copy(errorMessage = "Impossible de lire l'image sélectionnée") }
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
                it.copy(errorMessage = "Le navigateur en direct fonctionne avec ta propre VM Ruzu. Appuie sur « Connecter ma VM → » pour l'activer.")
            }
            return
        }
        val wasGoogleFlow = _uiState.value.isGoogleSignInFlow
        if (!open && wasGoogleFlow) {
            finishGoogleSignIn()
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
            openSettings(focusEngines = false, initialTab = 1)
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
                    extensionStatusMessage = "Bot Telegram connecté (démo) · envoie /pair $code au bot."
                )
            }
            return
        }
        _uiState.update { it.copy(isBusyChannel = true, extensionStatusMessage = "Vérification du bot Telegram…") }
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
                val codeMsg = resp.pairingCode?.takeIf { it.isNotBlank() }?.let { " · Code : $it" }.orEmpty()
                _uiState.update { state ->
                    val nextList = when {
                        resp.channels.isNotEmpty() -> resp.channels
                        resp.channel != null -> state.externalChannels.filterNot { it.id == resp.channel.id } + resp.channel
                        else -> state.externalChannels
                    }
                    state.copy(
                        isBusyChannel = false,
                        externalChannels = nextList,
                        extensionStatusMessage = "Bot Telegram configuré$codeMsg"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusyChannel = false,
                        extensionStatusMessage = err.message ?: "Impossible de connecter le bot Telegram."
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
                    extensionStatusMessage = "Nouveau code d'appairage Telegram généré : $code (démo)."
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
                            extensionStatusMessage = if (code.isNotBlank()) "Nouveau code Zero-Trust : $code" else "Code régénéré."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyChannel = false,
                            extensionStatusMessage = err.message ?: "Impossible de régénérer le code Telegram."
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
                    extensionStatusMessage = "Pont « $cleanName » ajouté avec signature HMAC-SHA256 (démo)."
                )
            }
            return
        }

        _uiState.update { it.copy(isBusyChannel = true, extensionStatusMessage = "Configuration du webhook…") }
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
                        extensionStatusMessage = "Pont « $cleanName » connecté · signature HMAC activée."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusyChannel = false,
                        extensionStatusMessage = err.message ?: "Impossible d'ajouter le webhook."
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
                _uiState.update { it.copy(extensionStatusMessage = err.message ?: "Mise à jour du canal impossible.") }
            }
        }
    }

    fun deleteChannel(id: String) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                state.copy(
                    externalChannels = state.externalChannels.filterNot { it.id == id },
                    extensionStatusMessage = "Canal externe déconnecté (démo)."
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
                            extensionStatusMessage = "Canal externe supprimé et secrets purgés."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyChannel = false,
                            extensionStatusMessage = err.message ?: "Suppression du canal impossible."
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
                title = "Ruzu · Test de notification",
                body = "Les notifications temps réel fonctionnent ! Appuie ici pour revenir aux autorisations.",
                openBrowser = false,
                channel = "routines",
                deepLink = "ruzu://permissions",
                type = "test"
            )
            _uiState.update {
                it.copy(
                    isSendingTestPush = false,
                    pushTestStatus = if (posted) {
                        "Notification test envoyée ! Vérifie la barre de notifications Android."
                    } else {
                        "Notifications désactivées sur cet appareil — active-les ci-dessus puis réessaie."
                    }
                )
            }
            return
        }

        _uiState.update { it.copy(isSendingTestPush = true, pushTestStatus = "Envoi d'une notification test…") }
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
                        parts.isNotEmpty() -> "Test envoyé (${parts.joinToString(", ")})${detail?.let { " · $it" }.orEmpty()}."
                        !detail.isNullOrBlank() -> detail
                        else -> "Requête envoyée à ta VM (aucun appareil push enregistré — vérifie les autorisations)."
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
                            pushTestStatus = "Échec : ${err.message ?: "VM injoignable"}"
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
                reason = "Validation Sentinel ouverte via lien natif :",
                kind = "choice",
                title = "Validation · Envoi d'email",
                allowCancel = true,
                previewFields = listOf(
                    VaultPreviewField("À", "alex@exemple.fr"),
                    VaultPreviewField("Objet", "Point projet de demain"),
                    VaultPreviewField("Aperçu", "Bonjour Alex, je te confirme notre appel demain à 10h.")
                ),
                choices = listOf(
                    VaultChoiceOption("approve", "Envoyer l'email", "Envoi immédiat via API Gmail", false),
                    VaultChoiceOption("draft", "Enregistrer en brouillon", "Aucun envoi immédiat", false)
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
                            it.copy(errorMessage = "Cette validation Sentinel a déjà été traitée ou a expiré.")
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Impossible de charger la validation.") }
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
            .ifBlank { "fichier_${artifact.id}" }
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
                    _uiState.update { it.copy(errorMessage = err.message ?: "Impossible de préparer le fichier.") }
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
                            errorMessage = err.message ?: "Téléchargement impossible."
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
                    _uiState.update {
                        it.copy(
                            activeEngineId = resp.active.ifBlank { it.activeEngineId },
                            engines = resp.engines.ifEmpty { it.engines }
                        )
                    }
                }
        }
    }

    fun selectEngine(id: String) {
        if (id == _uiState.value.activeEngineId) return
        if (_uiState.value.config.isDemoMode) {
            val chosen = _uiState.value.engines.firstOrNull { it.id == id }
            if (chosen == null || (!chosen.installed && chosen.id != "agy")) return
            _uiState.update {
                it.copy(
                    activeEngineId = id,
                    engineStatusMessage = "Moteur basculé sur ${chosen.name} (mode démo)."
                )
            }
            return
        }
        _uiState.update { it.copy(isSwitchingEngine = true, engineStatusMessage = "Bascule du moteur en cours…") }
        viewModelScope.launch {
            runCatching { apiClient.setActiveEngine(id) }
                .onSuccess { resp ->
                    val activeName = resp.engines.firstOrNull { it.id == resp.active }?.name ?: resp.active
                    _uiState.update {
                        it.copy(
                            isSwitchingEngine = false,
                            activeEngineId = resp.active.ifBlank { id },
                            engines = resp.engines.ifEmpty { it.engines },
                            engineStatusMessage = "Moteur actif : $activeName."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSwitchingEngine = false,
                            engineStatusMessage = err.message ?: "Impossible de changer de moteur."
                        )
                    }
                }
        }
    }

    fun installEngine(id: String) {
        if (_uiState.value.installingEngineId != null) return
        if (_uiState.value.config.isDemoMode) {
            val target = _uiState.value.engines.firstOrNull { it.id == id } ?: return
            _uiState.update { state ->
                state.copy(
                    installingEngineId = id,
                    engines = state.engines.map { if (it.id == id) it.copy(installing = true) else it },
                    engineStatusMessage = "Installation de ${target.name} en cours (démo)…"
                )
            }
            viewModelScope.launch {
                delay(750L)
                _uiState.update { state ->
                    state.copy(
                        installingEngineId = null,
                        engines = state.engines.map {
                            if (it.id == id) it.copy(installed = true, installing = false) else it
                        },
                        engineStatusMessage = "${target.name} installé (mode démo). Tu peux maintenant l'activer."
                    )
                }
            }
            return
        }

        val targetName = _uiState.value.engines.firstOrNull { it.id == id }?.name ?: id
        _uiState.update { state ->
            state.copy(
                installingEngineId = id,
                engines = state.engines.map { if (it.id == id) it.copy(installing = true) else it },
                engineStatusMessage = "Installation de $targetName sur ta VM (1–2 min)…"
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.installEngine(id) }
                .onSuccess { resp ->
                    _uiState.update { state ->
                        state.copy(
                            installingEngineId = null,
                            activeEngineId = resp.active.ifBlank { state.activeEngineId },
                            engines = resp.engines.ifEmpty {
                                state.engines.map {
                                    if (it.id == id) it.copy(installed = true, installing = false) else it
                                }
                            },
                            engineStatusMessage = resp.message ?: "$targetName installé sur ta VM."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { state ->
                        state.copy(
                            installingEngineId = null,
                            engines = state.engines.map { if (it.id == id) it.copy(installing = false) else it },
                            engineStatusMessage = err.message ?: "Échec de l'installation de $targetName."
                        )
                    }
                }
        }
    }

    fun saveEngineCredentials(id: String, apiKey: String) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return
        if (_uiState.value.config.isDemoMode) {
            val hint = maskApiKeyHint(cleanKey)
            val targetName = _uiState.value.engines.firstOrNull { it.id == id }?.name ?: id
            _uiState.update { state ->
                state.copy(
                    engines = state.engines.map {
                        if (it.id == id) it.copy(hasCredentials = true, credentialHint = hint) else it
                    },
                    engineStatusMessage = "Clé API enregistrée pour $targetName ($hint · démo)."
                )
            }
            return
        }

        val targetName = _uiState.value.engines.firstOrNull { it.id == id }?.name ?: id
        _uiState.update {
            it.copy(
                isSavingEngineCredentials = true,
                engineStatusMessage = "Chiffrement de la clé API sur ta VM…"
            )
        }
        viewModelScope.launch {
            runCatching { apiClient.saveEngineCredentials(id, cleanKey) }
                .onSuccess { resp ->
                    _uiState.update { state ->
                        state.copy(
                            isSavingEngineCredentials = false,
                            engines = resp.engines.ifEmpty {
                                state.engines.map {
                                    if (it.id == id) it.copy(hasCredentials = true, credentialHint = maskApiKeyHint(cleanKey)) else it
                                }
                            },
                            engineStatusMessage = "Clé API chiffrée en AES-256-GCM pour $targetName."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSavingEngineCredentials = false,
                            engineStatusMessage = err.message ?: "Impossible d'enregistrer la clé API."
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
                    engines = state.engines.map {
                        if (it.id == id) it.copy(hasCredentials = false, credentialHint = null) else it
                    },
                    engineStatusMessage = "Clé API supprimée pour $targetName (démo)."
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
                            engines = resp.engines.ifEmpty {
                                state.engines.map {
                                    if (it.id == id) it.copy(hasCredentials = false, credentialHint = null) else it
                                }
                            },
                            engineStatusMessage = "Clé API purgée pour $targetName."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSavingEngineCredentials = false,
                            engineStatusMessage = err.message ?: "Suppression de la clé impossible."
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
                    profileStatusMessage = "Profil et style enregistrés (mode démo)."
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
                        profileStatusMessage = "Profil enregistré sur ta VM."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSavingProfile = false,
                        profileStatusMessage = err.message ?: "Impossible d'enregistrer le profil."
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
                _uiState.update { it.copy(errorMessage = err.message ?: "Mise à jour impossible.") }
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
                0 -> "Mémoire déjà propre — aucun doublon détecté."
                1 -> "1 doublon fusionné · ${kept.size} souvenirs conservés."
                else -> "$mergedCount doublons fusionnés · ${kept.size} souvenirs conservés."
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
                        0 -> "Mémoire déjà consolidée — aucun doublon détecté."
                        1 -> "1 doublon fusionné · ${resp.memories.size} souvenirs."
                        else -> "${resp.mergedCount} doublons fusionnés · ${resp.memories.size} souvenirs."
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
                            memoryStatusMessage = err.message ?: "Consolidation impossible."
                        )
                    }
                }
        }
    }

    fun exportMemories(format: String = "md") {
        val ext = if (format.equals("json", ignoreCase = true)) "json" else "md"
        val mime = if (ext == "json") "application/json" else "text/markdown"
        val filename = "ruzu-memoire.$ext"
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
                                title = "Export Mémoire Ruzu ($ext)"
                            ),
                            memoryStatusMessage = "Export $ext prêt à partager."
                        )
                    }
                }.onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Export impossible.") }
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
                                title = "Export Mémoire Ruzu ($ext)"
                            ),
                            memoryStatusMessage = "Export $ext prêt à partager."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Export impossible.") }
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
        val targetFile = File(cacheDir, "ruzu-activite.csv")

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
                                title = "Journal d'activité Ruzu (CSV)"
                            )
                        )
                    }
                }.onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Export CSV impossible.") }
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
                                title = "Journal d'activité Ruzu (CSV)"
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Export CSV impossible.") }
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
                title = "Session Sentinel révoquée · $label",
                detail = "Autorisation 30 min révoquée immédiatement par le propriétaire.",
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
                    _uiState.update { it.copy(errorMessage = err.message ?: "Révocation impossible.") }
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
        appendLine("# Mémoire Souveraine Ruzu")
        appendLine()
        appendLine("## Profil & Style")
        if (profile.displayName.isNotBlank()) appendLine("- **Nom** : ${profile.displayName}")
        if (profile.tone.isNotBlank()) appendLine("- **Ton** : ${profile.tone}")
        if (profile.workContext.isNotBlank()) appendLine("- **Contexte** : ${profile.workContext}")
        if (profile.preferencesSummary.isNotBlank()) appendLine("- **Préférences** : ${profile.preferencesSummary}")
        if (profile.emailSignature.isNotBlank()) {
            appendLine("- **Signature** :")
            appendLine("```")
            appendLine(profile.emailSignature)
            appendLine("```")
        }
        appendLine()
        appendLine("## Souvenirs (${memories.size})")
        memories.forEach { m ->
            val pin = if (m.pinned) "[Épinglé] " else ""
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
                " · ${(sizeBytes / 1024L).coerceAtLeast(1L)} Ko"
            } else {
                String.format(java.util.Locale.FRANCE, " · %.1f Mo", sizeBytes / (1024.0 * 1024.0))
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
            return if (snippet.isNotEmpty()) {
                "[Fichier partagé : $displayName$sizeLabel]\n$snippet"
            } else {
                "[Fichier partagé : $displayName$sizeLabel]"
            }
        }

        return "[Document PDF partagé : $displayName$sizeLabel]\nAnalyse ce document ou dis-moi de quoi tu as besoin."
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
            s.isLiveBrowserOpen -> "Navigateur live"
            s.isExtensionsOpen -> "Connecteurs"
            s.isMemoryActivityOpen -> "Mémoire & Activité"
            s.isRoutinesOpen -> "Routines"
            s.isPermissionsOpen -> "Autorisations"
            s.isSettingsOpen -> "Réglages"
            s.isThreadsOpen -> "Fils"
            else -> "Fil (${s.activeThreadId})"
        }
    }

    fun submitFrictionReport(tag: String, note: String) {
        val clean = note.trim()
        if (clean.isEmpty()) return
        val screen = currentActiveScreenLabel()
        if (!canCallLiveHub()) {
            _uiState.update {
                it.copy(
                    frictionStatusMessage = "Enregistré localement (mode démo / hors ligne)."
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
                            frictionStatusMessage = "Friction enregistrée sur ta VM. Merci !"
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
                            frictionStatusMessage = err.message ?: "Impossible d'envoyer vers la VM."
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
            _uiState.update { it.copy(settingsTestStatus = "URL de ta VM requise.") }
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
                    onboardingStatus = "QR code non reconnu. Scanne le QR affiché par ta VM Ruzu.",
                    errorMessage = if (it.config.isConfigured) "QR code Ruzu invalide." else null
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isPairing = true,
                onboardingStatus = "Couplage sécurisé avec ${parsed.serverUrl}…"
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
                        onboardingStatus = "Échec du couplage : ${err.message ?: "code expiré ou VM injoignable"}"
                    )
                }
            }
        }
    }

    fun connectManualVm(urlOrPairUri: String, authToken: String) {
        val trimmed = urlOrPairUri.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(onboardingStatus = "URL de ta VM requise.") }
            return
        }
        if (PairingUriParser.parse(trimmed) != null || trimmed.startsWith("ruzu://", ignoreCase = true)) {
            pairFromQrPayload(trimmed)
            return
        }
        val normalized = HubApiClient.normalizeBaseUrl(trimmed)
        if (!PairingUriParser.isValidVmUrl(normalized)) {
            _uiState.update { it.copy(onboardingStatus = "URL HTTPS invalide (ex. https://203-0-113-42.sslip.io).") }
            return
        }
        _uiState.update { it.copy(isPairing = true, onboardingStatus = "Vérification de ta VM…") }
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
                        onboardingStatus = "Échec : ${err.message ?: "VM injoignable"}"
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
            text = "Bienvenue dans la démo **Ruzu** (`ruzu.me`).\n\nTeste les **Fils & Objectifs**, la validation **Sentinel**, la **Veille proactive**, les serveurs **MCP distants**, tes **Fichiers** et le **Mode Voix** avec les raccourcis ci-dessous.",
            createdAt = now - 300_000L
        )
        val japanArtifact = ArtifactRecord(
            id = "demo_art_2",
            threadId = "demo_goal_japan",
            title = "Comparatif vols Paris → Tokyo",
            filename = "comparatif-vols.csv",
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
                text = "Surveille les vols directs Paris → Tokyo en octobre sous 850€ et prépare un comparatif CSV.",
                createdAt = now - 3_600_000L
            ),
            ChatMessage(
                id = 11L,
                threadId = "demo_goal_japan",
                role = "assistant",
                text = "J'ai comparé 6 vols directs **Air France** et **ANA** pour octobre.\n\n- Meilleur tarif repéré : **812 € A/R** (ANA NH216, 12–26 oct.)\n- Le tableau complet est prêt dans l'onglet **Fichiers** (`comparatif-vols.csv`).\n\nJe continue la veille silencieuse toutes les 4h et je te préviens si un tarif passe sous 780 €.",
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
                title = "Fil principal",
                kind = "chat",
                status = "active",
                goalSummary = "",
                pinned = true,
                messageCount = 1,
                lastMessagePreview = "Bienvenue dans la démo Ruzu — teste Sentinel, Veille et MCP.",
                createdAt = now - 86_400_000L,
                updatedAt = now - 300_000L
            ),
            ThreadRecord(
                id = "demo_goal_japan",
                title = "Veille voyage Japon",
                kind = "goal",
                status = "active",
                goalSummary = "Trouver un vol direct Paris-Tokyo en octobre sous 850€ et comparer les tarifs.",
                pinned = false,
                messageCount = 2,
                lastMessagePreview = "Meilleur tarif repéré : 812 € A/R (ANA NH216, 12–26 oct.).",
                createdAt = now - 7_200_000L,
                updatedAt = now - 1_800_000L
            )
        )

        val demoRoutinePresets = listOf(
            RoutinePreset(
                id = "proactive_inbox",
                name = "Veille Emails importants",
                description = "Vérifie tes emails non lus toutes les 15 min et te prévient uniquement en cas d'urgence.",
                kind = "watcher",
                cron = "*/15 * * * *",
                notifyOnlyIfRelevant = true,
                prompt = "Vérifie mes emails non lus récents. Alerte-moi uniquement s'il y a un email urgent ou actionnable avec un résumé court, sinon réponds [NOTHING_NEW].",
                icon = "mail"
            ),
            RoutinePreset(
                id = "calendar_heads_up",
                name = "Rappel Agenda imminent",
                description = "Te prévient avant chaque rendez-vous imminent avec un bref mémo de préparation.",
                kind = "watcher",
                cron = "*/15 * * * *",
                notifyOnlyIfRelevant = true,
                prompt = "Vérifie mes rendez-vous dans les 60 prochaines minutes. Si un événement approche et n'a pas encore été signalé, prépare un court brief. Sinon réponds [NOTHING_NEW].",
                icon = "event"
            ),
            RoutinePreset(
                id = "morning_brief",
                name = "Brief matinal",
                description = "Chaque matin ouvré à 8h : emails prioritaires, agenda et rappels clés.",
                kind = "recurring",
                cron = "0 8 * * 1-5",
                notifyOnlyIfRelevant = false,
                prompt = "Prépare mon brief matinal : emails importants, rendez-vous du jour et priorités.",
                icon = "wb_sunny"
            ),
            RoutinePreset(
                id = "web_watcher",
                name = "Veille page web / prix",
                description = "Surveille un tarif ou une page toutes les 4h et n'alerte qu'en cas de changement.",
                kind = "watcher",
                cron = "0 */4 * * *",
                notifyOnlyIfRelevant = true,
                prompt = "Vérifie la page suivie et compare avec l'état précédent. Alerte-moi uniquement si le prix ou le contenu a changé, sinon réponds [NOTHING_NEW].",
                icon = "travel_explore"
            )
        )

        val demoRemoteMcpPresets = listOf(
            RemoteMcpPreset(
                id = "notion",
                name = "Notion",
                description = "Pages, bases de données et notes Notion via MCP distant.",
                defaultUrl = "https://mcp.notion.com/mcp",
                authHint = "Jeton d'intégration Notion (ntn_…)"
            ),
            RemoteMcpPreset(
                id = "github",
                name = "GitHub",
                description = "Issues, pull requests, dépôts et recherche de code.",
                defaultUrl = "https://api.githubcopilot.com/mcp/",
                authHint = "Personal Access Token GitHub (ghp_…)"
            ),
            RemoteMcpPreset(
                id = "linear",
                name = "Linear",
                description = "Tickets, cycles et feuilles de route produit.",
                defaultUrl = "https://mcp.linear.app/mcp",
                authHint = "Clé API Linear (lin_api_…)"
            ),
            RemoteMcpPreset(
                id = "slack",
                name = "Slack",
                description = "Canaux, messages et résumés d'équipe.",
                defaultUrl = "https://mcp.slack.com/mcp",
                authHint = "Jeton Bot ou Utilisateur Slack (xoxb-…)"
            ),
            RemoteMcpPreset(
                id = "zapier",
                name = "Zapier",
                description = "Déclenche des milliers d'automatisations tierces.",
                defaultUrl = "https://mcp.zapier.com/api/mcp/mcp",
                authHint = "Clé MCP Zapier"
            ),
            RemoteMcpPreset(
                id = "custom",
                name = "Personnalisé",
                description = "N'importe quel serveur MCP Streamable HTTP HTTPS.",
                defaultUrl = "",
                authHint = "Jeton Bearer optionnel"
            )
        )

        val demoArtifacts = listOf(
            ArtifactRecord(
                id = "demo_art_1",
                threadId = "main",
                title = "Synthèse des emails prioritaires",
                filename = "synthese-mails.md",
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
                description = "Moteur par défaut · navigation, connecteurs et tâches autonomes",
                installable = false
            ),
            AcpEngineInfo(
                id = "claude",
                name = "Claude Code",
                command = "claude",
                installed = true,
                description = "Agent Anthropic ACP · analyse approfondie et code",
                installable = true,
                packageName = "@zed-industries/claude-code-acp",
                envKeyName = "ANTHROPIC_API_KEY",
                hasCredentials = true,
                credentialHint = "sk-a…9f2b"
            ),
            AcpEngineInfo(
                id = "codex",
                name = "Codex CLI",
                command = "codex",
                installed = false,
                description = "Agent OpenAI ACP · automatisation et scripts",
                installable = true,
                packageName = "@zed-industries/codex-acp",
                envKeyName = "OPENAI_API_KEY",
                hasCredentials = false
            ),
            AcpEngineInfo(
                id = "opencode",
                name = "OpenCode",
                command = "opencode",
                installed = false,
                description = "Agent open-source ACP multi-modèles",
                installable = true,
                packageName = "opencode-ai",
                envKeyName = "OPENROUTER_API_KEY",
                hasCredentials = false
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
                displayName = "Pont WhatsApp / Webhook",
                enabled = true,
                connected = true,
                webhookUrl = "https://hooks.exemple.fr/ruzu-whatsapp",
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
                    summary = "3 emails prioritaires et 2 rendez-vous synthétisés.",
                    durationMs = 1420L,
                    createdAt = now - 7_200_000L
                ),
                RoutineRunRecord(
                    id = 2L,
                    routineId = "demo_routine_1",
                    status = "ok",
                    suppressed = false,
                    summary = "Brief matinal envoyé (1 facture à valider, 3 réunions).",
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
                    summary = "Meilleur vol stable à 812 € (ANA NH216) — aucun changement.",
                    durationMs = 640L,
                    createdAt = now - 1_800_000L
                ),
                RoutineRunRecord(
                    id = 11L,
                    routineId = "demo_routine_2",
                    status = "silent",
                    suppressed = true,
                    summary = "Tarif inchangé à 812 € — veille silencieuse.",
                    durationMs = 590L,
                    createdAt = now - 16_200_000L
                ),
                RoutineRunRecord(
                    id = 12L,
                    routineId = "demo_routine_2",
                    status = "ok",
                    suppressed = false,
                    summary = "Baisse détectée : ANA NH216 passé de 849 € à 812 € A/R.",
                    durationMs = 1850L,
                    createdAt = now - 30_600_000L
                )
            ),
            stats = RoutineRunStats(total = 12, alerts = 2, silent = 10)
        )

        val demoProfile = UserProfile(
            displayName = "Étienne",
            tone = "Direct et concis",
            language = "fr",
            timezone = "Europe/Paris",
            emailSignature = "Bien cordialement,\nÉtienne",
            workContext = "Fondateur produit · Paris",
            preferencesSummary = "Vols directs le matin, réponses courtes orientées action.",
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
            timezone = "Europe/Paris",
            allowSentinelUrgent = true,
            digestPendingCount = 2
        )

        _uiState.update { state ->
            state.copy(
                config = state.config.copy(isDemoMode = true),
                wsState = WsConnectionState.CONNECTED,
                health = HealthResponse(ok = true, serverName = "Ruzu Démo", acpReady = true, browserReady = true),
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
                        description = "Gmail, Agenda, Drive, Docs et Sheets via API native (10× plus rapide que le navigateur).",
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
                        displayName = "Email universel (IMAP / SMTP)",
                        description = "Gmail (mot de passe d'application), iCloud, Outlook, OVH Mail, Fastmail — zéro limite OAuth.",
                        connected = false,
                        enabled = false,
                        autonomy = "ask_before_write",
                        authMode = "imap_smtp",
                        capabilities = listOf("Recherche", "Lecture", "Brouillons", "Envoi SMTP"),
                        toolsCount = 4
                    ),
                    ConnectorView(
                        id = "web_fetch",
                        kind = "web_fetch",
                        displayName = "Lecture Web rapide",
                        description = "Lit instantanément articles, docs et JSON sans lancer Chrome (protégé anti-SSRF).",
                        connected = true,
                        enabled = true,
                        autonomy = "autonomous",
                        accountLabel = "Intégré · Zéro configuration",
                        authMode = "none",
                        capabilities = listOf("HTML → Texte", "JSON", "Anti-SSRF"),
                        toolsCount = 1
                    ),
                    ConnectorView(
                        id = "mcp_notion",
                        kind = "remote_mcp",
                        displayName = "Notion",
                        description = "Pages et bases Notion connectées via MCP distant.",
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
                    EmailPreset("gmail", "Gmail (Mot de passe d'application)", "imap.gmail.com", 993, true, "smtp.gmail.com", 465, true),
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
                        name = "Brief matinal",
                        cron = "0 8 * * 1-5",
                        prompt = "Résume mes emails prioritaires et mes rendez-vous du jour.",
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
                        name = "Veille vols Tokyo",
                        cron = "0 */4 * * *",
                        prompt = "Vérifie si un vol direct Paris-Tokyo passe sous 780€, sinon [NOTHING_NEW].",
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
                        content = "Toujours demander une validation Sentinel avant d'envoyer un email.",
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
                        content = "Réponses concises en français, orientées action sur mobile.",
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
                        content = "Préfère les réponses concises en français orientées action sur mobile.",
                        source = "agent",
                        pinned = false,
                        confidence = 0.85,
                        createdAt = now - 259_200_000L,
                        updatedAt = now - 259_200_000L
                    ),
                    MemoryRecord(
                        id = "demo_mem_4",
                        category = "goal",
                        content = "Voyage à Tokyo prévu en octobre · budget vol direct inférieur à 850 €.",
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
                        title = "Session Sentinel autorisée · Gmail",
                        detail = "Autorisation temporaire de 30 min accordée pour la tâche emails.",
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
                        title = "Comparaison vols ANA / Air France",
                        detail = "Extraction de 6 vols directs Paris → Tokyo en octobre.",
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
                        title = "Souvenir enregistré · Objectif Japon",
                        detail = "Budget vol direct Paris → Tokyo inférieur à 850 €.",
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
                        title = "Routine · Brief matinal",
                        detail = "3 emails prioritaires et 2 rendez-vous synthétisés.",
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
                        title = "Lecture web",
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
                            summary = "Recherche dans ta mémoire souveraine…"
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
                            summary = "Mémoire souveraine consultée (2 faits pertinents)"
                        ),
                        ToolEventRecord(
                            id = "demo_step_2",
                            name = "web_fetch",
                            status = "running",
                            startedAt = step1Start + 420L,
                            summary = "Préparation de la réponse…"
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
                    reason = "Ruzu souhaite envoyer cet email via Gmail :",
                    kind = "choice",
                    title = "Validation · Envoi d'email",
                    allowCancel = true,
                    previewFields = listOf(
                        VaultPreviewField("À", "alex@exemple.fr"),
                        VaultPreviewField("Objet", "Point projet de demain"),
                        VaultPreviewField("Aperçu", "Bonjour Alex, je te confirme notre appel demain à 10h. À très vite !")
                    ),
                    choices = listOf(
                        VaultChoiceOption(
                            id = "approve",
                            label = "Envoyer l'email",
                            description = "Envoi immédiat via API Gmail",
                            secondary = false
                        ),
                        VaultChoiceOption(
                            id = "approve_session",
                            label = "Autoriser pour cette tâche (30 min)",
                            description = "Ne plus redemander pendant 30 min",
                            secondary = false
                        ),
                        VaultChoiceOption(
                            id = "draft",
                            label = "Enregistrer en brouillon",
                            description = "Aucun envoi — tu pourras relire avant",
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
                    reason = "Choisis ta méthode de connexion préférée :",
                    kind = "choice",
                    title = "Connexion à ElevenLabs",
                    secondaryLabel = "Autres moyens de se connecter",
                    allowCancel = true,
                    choices = listOf(
                        VaultChoiceOption(
                            id = "gpm",
                            label = "Continuer avec Google Password Manager",
                            description = "Remplissage automatique sécurisé",
                            secondary = false
                        ),
                        VaultChoiceOption(
                            id = "google_sso",
                            label = "Se connecter avec Google (Google Sign-In)",
                            description = "Compte Google connecté",
                            secondary = true
                        ),
                        VaultChoiceOption(
                            id = "manual",
                            label = "Saisir mes identifiants",
                            description = "Depuis ton téléphone",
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
                        approvalPromptHint = "Choisis ta méthode de connexion :"
                    )
                }
            } else {
                val replyTs = System.currentTimeMillis() + 1
                val reply = ChatMessage(
                    id = replyTs,
                    threadId = activeTid,
                    role = "assistant",
                    text = "Reçu en mode démo ! Sur ta propre VM **Ruzu**, je pilote ton navigateur en autonomie et j'exécute tes tâches en arrière-plan.\n\nAppuie sur **Connecter ma VM →** en haut pour scanner le QR code de ton serveur.",
                    toolEvents = listOf(
                        ToolEventRecord(
                            id = "demo_step_1",
                            name = "memory_search",
                            status = "done",
                            durationMs = 420L,
                            summary = "Mémoire souveraine consultée (2 faits pertinents)"
                        ),
                        ToolEventRecord(
                            id = "demo_step_2",
                            name = "web_fetch",
                            status = "done",
                            durationMs = 450L,
                            summary = "Synthèse préparée"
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
        return when (artifact.filename) {
            "comparatif-vols.csv" -> """
                Compagnie,Vol,Depart,Arrivee,Prix_EUR,Escale
                ANA,NH216,2026-10-12 20:00,2026-10-13 15:25,812,Direct
                Air France,AF274,2026-10-12 21:55,2026-10-13 17:30,849,Direct
                JAL,JL046,2026-10-13 19:15,2026-10-14 14:40,865,Direct
            """.trimIndent()
            else -> """
                # ${artifact.title.ifBlank { artifact.filename }}

                Document généré par Ruzu (mode démo hors ligne).

                - 3 emails prioritaires identifiés aujourd'hui
                - 1 action recommandée : confirmer le rendez-vous projet avec Alex
                - Aucun email envoyé sans validation Sentinel
            """.trimIndent()
        }
    }

    fun testConnection(serverUrl: String, authToken: String) {
        val trimmed = serverUrl.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(settingsTestStatus = "URL de ta VM requise.") }
            return
        }
        val probeApi = HubApiClient().apply {
            config = HubConfig(
                serverUrl = HubApiClient.normalizeBaseUrl(trimmed),
                authToken = authToken.trim()
            )
        }
        _uiState.update { it.copy(settingsTestStatus = "Test en cours…") }
        viewModelScope.launch {
            runCatching {
                val health = probeApi.getHealth()
                probeApi.getMessages()
                health
            }.onSuccess { h ->
                val acp = if (h.acpReady) "ACP prêt" else "ACP en démarrage"
                val browser = if (h.browserReady) "Chrome prêt" else "Chrome hors ligne"
                _uiState.update {
                    it.copy(settingsTestStatus = "Connexion réussie · $acp · $browser")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(settingsTestStatus = "Échec : ${err.message}")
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
                text = "**${routine.name}** (démo) : exécution simulée terminée avec succès."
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
                _uiState.update { it.copy(errorMessage = err.message ?: "Mise à jour impossible.") }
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
                name = "${base.name} (reporté)",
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
                        "Reporté à demain 9h00 (démo)."
                    } else {
                        "Reporté de ${minutes ?: 15} min (démo)."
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
                _uiState.update { it.copy(errorMessage = err.message ?: "Report impossible.") }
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
                    quietHoursStatusMessage = "Heures calmes enregistrées (mode démo)."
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
                        quietHoursStatusMessage = "Heures calmes enregistrées sur ta VM."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSavingQuietHours = false,
                        quietHoursStatusMessage = err.message ?: "Impossible d'enregistrer les heures calmes."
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
        wsClient.stop()
        super.onCleared()
    }

    companion object {
        private const val MESSAGES_PAGE_SIZE = 40
    }
}
