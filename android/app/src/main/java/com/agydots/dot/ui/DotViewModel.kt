package com.agydots.dot.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.agydots.dot.data.ActivityLogRecord
import com.agydots.dot.data.BrowserTab
import com.agydots.dot.data.ChatMessage
import com.agydots.dot.data.HealthResponse
import com.agydots.dot.data.HubApiClient
import com.agydots.dot.data.HubConfig
import com.agydots.dot.data.HubConfigStore
import com.agydots.dot.data.HubWebSocketClient
import com.agydots.dot.data.ImageAttachment
import com.agydots.dot.data.MemoryRecord
import com.agydots.dot.data.PairingUriParser
import com.agydots.dot.data.RoutineRecord
import com.agydots.dot.data.ToolEventRecord
import com.agydots.dot.data.WsConnectionState
import com.agydots.dot.data.WsEvent
import com.agydots.dot.notifications.DotNotifications
import com.agydots.dot.vault.ActiveTabInfo
import com.agydots.dot.vault.CapturedMobileSession
import com.agydots.dot.vault.ConnectedSiteRecord
import com.agydots.dot.vault.ConnectorView
import com.agydots.dot.vault.EmailImapConfigRequest
import com.agydots.dot.vault.EmailPreset
import com.agydots.dot.vault.GpmExtensionConfig
import com.agydots.dot.vault.GpmExtensionPatchRequest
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

data class DotUiState(
    val config: HubConfig,
    val wsState: WsConnectionState = WsConnectionState.DISCONNECTED,
    val health: HealthResponse? = null,
    val messages: List<ChatMessage> = emptyList(),
    val streamingRunId: String? = null,
    val streamingText: String = "",
    val streamingThought: String = "",
    val streamingTools: List<ToolEventRecord> = emptyList(),
    val pendingImages: List<ImageAttachment> = emptyList(),
    val browserTabs: List<BrowserTab> = emptyList(),
    val routines: List<RoutineRecord> = emptyList(),
    val memories: List<MemoryRecord> = emptyList(),
    val activityLog: List<ActivityLogRecord> = emptyList(),
    val gpmConfig: GpmExtensionConfig = GpmExtensionConfig(),
    val connectedSites: List<ConnectedSiteRecord> = emptyList(),
    val activeConnectionTab: ActiveTabInfo? = null,
    val connectors: List<ConnectorView> = emptyList(),
    val emailPresets: List<EmailPreset> = emptyList(),
    val isBusyConnector: Boolean = false,
    val pendingOAuthLaunchUrl: String? = null,
    val pendingSharedText: String? = null,
    val isSending: Boolean = false,
    val isLiveBrowserOpen: Boolean = false,
    val isGoogleSignInFlow: Boolean = false,
    val isExtensionsOpen: Boolean = false,
    val isMemoryActivityOpen: Boolean = false,
    val isRoutinesOpen: Boolean = false,
    val isSettingsOpen: Boolean = false,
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
    val apiClient = HubApiClient().apply {
        config = configStore.load()
    }
    private val wsClient = HubWebSocketClient(apiClient, viewModelScope)

    private val _uiState = MutableStateFlow(DotUiState(config = apiClient.config))
    val uiState: StateFlow<DotUiState> = _uiState.asStateFlow()
    private var pushPollJob: Job? = null

    @Volatile
    var isAppInForeground: Boolean = true

    init {
        DotNotifications.ensureChannel(application)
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
                _uiState.update { state ->
                    state.copy(
                        streamingRunId = event.runId,
                        streamingText = state.streamingText + event.delta,
                        isSending = true
                    )
                }
            }

            is WsEvent.ChatThought -> {
                _uiState.update { state ->
                    state.copy(
                        streamingRunId = event.runId,
                        streamingThought = (state.streamingThought + event.delta).takeLast(600)
                    )
                }
            }

            is WsEvent.ChatTool -> {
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

            is WsEvent.ChatDone -> {
                _uiState.update { state ->
                    val nextMessages = if (state.messages.none { it.id == event.message.id }) {
                        state.messages + event.message
                    } else {
                        state.messages
                    }
                    state.copy(
                        messages = nextMessages,
                        streamingRunId = null,
                        streamingText = "",
                        streamingThought = "",
                        streamingTools = emptyList(),
                        isSending = false
                    )
                }
                refreshBrowserTabs()
                if (!isAppInForeground && event.message.takeoverRequested) {
                    DotNotifications.showAlert(
                        getApplication(),
                        "Ruzu attend ton action",
                        event.message.text,
                        openBrowser = true
                    )
                }
            }

            is WsEvent.ChatError -> {
                _uiState.update {
                    it.copy(
                        streamingRunId = null,
                        streamingText = "",
                        streamingThought = "",
                        streamingTools = emptyList(),
                        isSending = false,
                        errorMessage = event.error
                    )
                }
            }

            is WsEvent.RoutineDone -> {
                _uiState.update { state ->
                    val nextMessages = if (state.messages.none { it.id == event.message.id }) {
                        state.messages + event.message
                    } else {
                        state.messages
                    }
                    state.copy(messages = nextMessages)
                }
                refreshRoutines()
                if (!isAppInForeground) {
                    DotNotifications.showAlert(
                        getApplication(),
                        "Routine ${event.routine?.name ?: "Ruzu"} terminée",
                        event.message.text,
                        openBrowser = event.message.takeoverRequested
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
                        getApplication(),
                        title,
                        event.approval.reason.ifBlank { "Action demandée" },
                        openBrowser = false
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

            is WsEvent.MemoriesUpdated -> {
                _uiState.update { it.copy(memories = event.memories) }
            }

            is WsEvent.RoutinesUpdated -> {
                _uiState.update { it.copy(routines = event.routines) }
            }

            is WsEvent.ActivityUpdated -> {
                _uiState.update { it.copy(activityLog = event.items) }
            }

            is WsEvent.ThreadReset -> {
                _uiState.update {
                    it.copy(
                        messages = emptyList(),
                        streamingRunId = null,
                        streamingText = "",
                        streamingThought = "",
                        streamingTools = emptyList(),
                        isSending = false
                    )
                }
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
        refreshBrowserTabs()
        refreshRoutines()
        refreshGpmExtension()
        refreshConnections()
        refreshConnectors()
        refreshMemories()
        refreshActivity()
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
                            emailPresets = resp.emailPresets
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
        val status = uri.getQueryParameter("status")?.trim().orEmpty()
        val code = uri.getQueryParameter("code")?.trim().orEmpty()
        val state = uri.getQueryParameter("state")?.trim().orEmpty()
        val oauthError = uri.getQueryParameter("error")?.trim().orEmpty()

        if (status == "error" || oauthError.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    isBusyConnector = false,
                    isExtensionsOpen = true,
                    extensionStatusMessage = "Connexion Google annulée${if (oauthError.isNotEmpty()) " ($oauthError)" else ""}."
                )
            }
            return
        }

        if (status == "connected") {
            _uiState.update {
                it.copy(
                    isBusyConnector = false,
                    isExtensionsOpen = true,
                    extensionStatusMessage = "Google Workspace connecté directement sur ta VM."
                )
            }
            refreshConnectors()
            return
        }

        if (code.isNotEmpty() && state.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    isBusyConnector = true,
                    isExtensionsOpen = true,
                    extensionStatusMessage = "Finalisation sécurisée sur ta VM…"
                )
            }
            viewModelScope.launch {
                runCatching { apiClient.exchangeGoogleConnectorOAuth(state, code) }
                    .onSuccess { resp ->
                        _uiState.update {
                            it.copy(
                                isBusyConnector = false,
                                connectors = resp.connectors.ifEmpty { it.connectors },
                                extensionStatusMessage = "Google Workspace connecté · jetons chiffrés sur ta VM."
                            )
                        }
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

    fun disconnectConnector(id: String) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state ->
                state.copy(
                    connectors = state.connectors.map { c ->
                        if (c.id == id) {
                            c.copy(
                                connected = c.id == "web_fetch",
                                enabled = false,
                                accountLabel = if (c.id == "web_fetch") c.accountLabel else null
                            )
                        } else c
                    },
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
                    detail = "alex@exemple.fr · Point projet de demain",
                    status = if (choiceId == "draft") "draft" else "approved",
                    createdAt = now
                )
            } else null
            _uiState.update { state ->
                val reply = ChatMessage(
                    id = now,
                    role = "assistant",
                    text = replyText
                )
                state.copy(
                    activeVaultApproval = null,
                    approvalStep = "credentials",
                    approvalPromptHint = null,
                    approvalFeedbackMessage = null,
                    isFulfillingApproval = false,
                    isSending = false,
                    messages = state.messages + reply,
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

    fun refreshHealthAndMessages() {
        if (!canCallLiveHub()) return
        viewModelScope.launch {
            runCatching { apiClient.getHealth() }
                .onSuccess { h -> _uiState.update { it.copy(health = h) } }
            runCatching { apiClient.getMessages() }
                .onSuccess { msgs -> _uiState.update { it.copy(messages = msgs) } }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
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

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        val images = _uiState.value.pendingImages
        if (text.isEmpty() && images.isEmpty()) return

        if (_uiState.value.config.isDemoMode) {
            handleDemoMessage(text)
            return
        }

        _uiState.update {
            it.copy(
                isSending = true,
                pendingImages = emptyList(),
                errorMessage = null
            )
        }
        viewModelScope.launch {
            runCatching {
                apiClient.sendMessage(text.ifEmpty { "(Image envoyée)" }, images)
            }.onSuccess { resp ->
                _uiState.update { state ->
                    var next = state.messages
                    if (next.none { it.id == resp.userMessage.id }) next = next + resp.userMessage
                    if (next.none { it.id == resp.assistantMessage.id }) next = next + resp.assistantMessage
                    state.copy(
                        messages = next,
                        isSending = false,
                        streamingRunId = null,
                        streamingText = "",
                        streamingThought = "",
                        streamingTools = emptyList()
                    )
                }
                refreshBrowserTabs()
                refreshConnections()
            }.onFailure { err ->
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
        _uiState.update { it.copy(isLiveBrowserOpen = false, isSending = true, errorMessage = null) }
        viewModelScope.launch {
            runCatching { apiClient.notifyTakeoverDone() }
                .onSuccess { resp ->
                    _uiState.update { state ->
                        var next = state.messages
                        if (next.none { it.id == resp.userMessage.id }) next = next + resp.userMessage
                        if (next.none { it.id == resp.assistantMessage.id }) next = next + resp.assistantMessage
                        state.copy(messages = next, isSending = false)
                    }
                    refreshBrowserTabs()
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
        _uiState.update { it.copy(isExtensionsOpen = open, extensionStatusMessage = null) }
        if (open && canCallLiveHub()) {
            refreshConnectors()
            refreshConnections()
            refreshGpmExtension()
        }
    }

    fun setRoutinesOpen(open: Boolean) {
        _uiState.update { it.copy(isRoutinesOpen = open) }
        if (open && !_uiState.value.config.isDemoMode) refreshRoutines()
    }

    fun setMemoryActivityOpen(open: Boolean) {
        _uiState.update { it.copy(isMemoryActivityOpen = open) }
        if (open && !_uiState.value.config.isDemoMode) {
            refreshMemories()
            refreshActivity()
        }
    }

    fun refreshMemories() {
        if (_uiState.value.config.isDemoMode || !_uiState.value.config.isConfigured) return
        viewModelScope.launch {
            runCatching { apiClient.getMemories() }
                .onSuccess { list -> _uiState.update { it.copy(memories = list) } }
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
            _uiState.update { it.copy(memories = listOf(item) + it.memories) }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.addMemory(clean, category) }
                .onSuccess { list ->
                    _uiState.update { it.copy(memories = list) }
                    refreshActivity()
                }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun deleteMemory(id: String) {
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { state -> state.copy(memories = state.memories.filterNot { it.id == id }) }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.deleteMemory(id) }
                .onSuccess { list -> _uiState.update { it.copy(memories = list) } }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun refreshActivity() {
        if (_uiState.value.config.isDemoMode || !_uiState.value.config.isConfigured) return
        viewModelScope.launch {
            runCatching { apiClient.getActivity(80) }
                .onSuccess { list -> _uiState.update { it.copy(activityLog = list) } }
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

    fun consumePendingSharedText() {
        _uiState.update { it.copy(pendingSharedText = null) }
    }

    fun setSettingsOpen(open: Boolean) {
        _uiState.update { it.copy(isSettingsOpen = open, settingsTestStatus = null) }
    }

    fun saveSettings(serverUrl: String, authToken: String) {
        val trimmed = serverUrl.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(settingsTestStatus = "URL de ta VM requise.") }
            return
        }
        if (trimmed.startsWith("ruzu://", ignoreCase = true)) {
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
                        errorMessage = null
                    )
                }
                wsClient.start()
                wsClient.restart()
                refreshAll()
                registerPushIfAvailable()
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
        if (trimmed.startsWith("ruzu://", ignoreCase = true)) {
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
                probeApi.getMessages()
            }.onSuccess {
                configStore.save(normalized, authToken)
                val saved = configStore.load()
                apiClient.config = saved
                _uiState.update {
                    it.copy(
                        config = saved,
                        isPairing = false,
                        onboardingStatus = null,
                        messages = emptyList(),
                        errorMessage = null
                    )
                }
                wsClient.start()
                wsClient.restart()
                refreshAll()
                registerPushIfAvailable()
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
    }

    fun exitToOnboarding() {
        wsClient.stop()
        configStore.clearToOnboarding()
        val fresh = configStore.load()
        apiClient.config = fresh
        _uiState.update {
            DotUiState(config = fresh)
        }
    }

    private fun applyDemoSeed() {
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            state.copy(
                config = state.config.copy(isDemoMode = true),
                wsState = WsConnectionState.CONNECTED,
                health = HealthResponse(ok = true, serverName = "Ruzu Démo", acpReady = true, browserReady = true),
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
                    )
                ),
                emailPresets = listOf(
                    EmailPreset("gmail", "Gmail (Mot de passe d'application)", "imap.gmail.com", 993, true, "smtp.gmail.com", 465, true),
                    EmailPreset("icloud", "iCloud Mail", "imap.mail.me.com", 993, true, "smtp.mail.me.com", 587, false),
                    EmailPreset("outlook", "Outlook / Office 365", "outlook.office365.com", 993, true, "smtp.office365.com", 587, false),
                    EmailPreset("ovh", "OVHcloud Mail", "ssl0.ovh.net", 993, true, "ssl0.ovh.net", 465, true),
                    EmailPreset("fastmail", "Fastmail", "imap.fastmail.com", 993, true, "smtp.fastmail.com", 465, true)
                ),
                messages = listOf(
                    ChatMessage(
                        id = 1L,
                        role = "assistant",
                        text = "Bienvenue dans la démo **Ruzu** (`ruzu.me`).\n\nTeste la validation **Sentinel**, la connexion sans exposer tes mots de passe, ta **Mémoire** et le **Journal d'activité** avec les raccourcis ci-dessous."
                    )
                ),
                routines = listOf(
                    RoutineRecord(
                        id = "demo_routine_1",
                        name = "Brief matinal",
                        cron = "0 8 * * 1-5",
                        prompt = "Résume mes emails prioritaires et mes rendez-vous du jour.",
                        enabled = true,
                        lastRunAt = now - 7_200_000L,
                        lastStatus = "ok",
                        createdAt = now - 86_400_000L
                    )
                ),
                memories = listOf(
                    MemoryRecord(
                        id = "demo_mem_1",
                        category = "preference",
                        content = "Réponses concises en français, orientées action sur mobile.",
                        source = "agent",
                        createdAt = now - 172_800_000L,
                        updatedAt = now - 172_800_000L
                    ),
                    MemoryRecord(
                        id = "demo_mem_2",
                        category = "instruction",
                        content = "Toujours demander une validation Sentinel avant d'envoyer un email.",
                        source = "user",
                        createdAt = now - 86_400_000L,
                        updatedAt = now - 86_400_000L
                    )
                ),
                activityLog = listOf(
                    ActivityLogRecord(
                        id = 102L,
                        category = "routine",
                        toolName = "routine_run",
                        title = "Routine · Brief matinal",
                        detail = "3 emails prioritaires et 2 rendez-vous synthétisés.",
                        status = "ok",
                        createdAt = now - 7_200_000L
                    ),
                    ActivityLogRecord(
                        id = 101L,
                        category = "connector",
                        toolName = "web_fetch",
                        title = "Lecture web",
                        detail = "https://ruzu.me",
                        status = "ok",
                        createdAt = now - 14_400_000L
                    )
                ),
                isPairing = false,
                onboardingStatus = null
            )
        }
    }

    private fun handleDemoMessage(text: String) {
        val userMsg = ChatMessage(id = System.currentTimeMillis(), role = "user", text = text)
        _uiState.update {
            it.copy(
                messages = it.messages + userMsg,
                isSending = true,
                pendingImages = emptyList(),
                errorMessage = null
            )
        }
        viewModelScope.launch {
            delay(850)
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
                        activeVaultApproval = approval,
                        approvalStep = "choice",
                        approvalPromptHint = "Choisis ta méthode de connexion :"
                    )
                }
            } else {
                val reply = ChatMessage(
                    id = System.currentTimeMillis() + 1,
                    role = "assistant",
                    text = "Reçu en mode démo ! Sur ta propre VM **Ruzu**, je pilote ton navigateur en autonomie et j'exécute tes tâches en arrière-plan.\n\nAppuie sur **Connecter ma VM →** en haut pour scanner le QR code de ton serveur."
                )
                _uiState.update { it.copy(isSending = false, messages = it.messages + reply) }
            }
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
        if (_uiState.value.config.isDemoMode) {
            _uiState.update { it.copy(messages = emptyList(), isSettingsOpen = false) }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.resetThread() }
                .onSuccess {
                    _uiState.update { it.copy(messages = emptyList(), isSettingsOpen = false) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun createRoutine(name: String, cron: String, prompt: String) {
        if (_uiState.value.config.isDemoMode) {
            val now = System.currentTimeMillis()
            val created = RoutineRecord(
                id = "demo_routine_$now",
                name = name,
                cron = cron,
                prompt = prompt,
                enabled = true,
                createdAt = now
            )
            _uiState.update { it.copy(routines = listOf(created) + it.routines) }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.createRoutine(name, cron, prompt) }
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
            _uiState.update { state -> state.copy(routines = state.routines.filterNot { it.id == id }) }
            return
        }
        viewModelScope.launch {
            runCatching { apiClient.deleteRoutine(id) }
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(routines = state.routines.filterNot { it.id == id })
                    }
                }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun registerPushIfAvailable() {
        DotNotifications.requestFcmTokenIfConfigured(getApplication()) { token ->
            viewModelScope.launch {
                runCatching { apiClient.registerPushToken(token) }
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
}
