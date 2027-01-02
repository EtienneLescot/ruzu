package com.agydots.dot.data

import com.agydots.dot.ui.L10n
import com.agydots.dot.vault.ActivateGpmResponse
import com.agydots.dot.vault.BridgeMcpRequest
import com.agydots.dot.vault.ConnectedSiteRecord
import com.agydots.dot.vault.ConnectionsResponse
import com.agydots.dot.vault.ConnectorMutationResponse
import com.agydots.dot.vault.ConnectorPatchRequest
import com.agydots.dot.vault.ConnectorsListResponse
import com.agydots.dot.vault.DisconnectSiteResponse
import com.agydots.dot.vault.EmailImapConfigRequest
import com.agydots.dot.vault.GatewayActionResponse
import com.agydots.dot.vault.GatewayOverviewResponse
import com.agydots.dot.vault.GoogleOAuthExchangeRequest
import com.agydots.dot.vault.GoogleOAuthStartRequest
import com.agydots.dot.vault.GoogleOAuthStartResponse
import com.agydots.dot.vault.GpmExtensionConfig
import com.agydots.dot.vault.GpmExtensionPatchRequest
import com.agydots.dot.vault.GpmExtensionResponse
import com.agydots.dot.vault.McpOAuthStartRequest
import com.agydots.dot.vault.McpOAuthStartResponse
import com.agydots.dot.vault.RemoteMcpConfigRequest
import com.agydots.dot.vault.SingleApprovalResponse
import com.agydots.dot.vault.StartAgentConnectionResponse
import com.agydots.dot.vault.StartConnectionRequest
import com.agydots.dot.vault.StartGoogleAuthResponse
import com.agydots.dot.vault.VaultApprovalRequest
import com.agydots.dot.vault.VaultApprovalStatusResponse
import com.agydots.dot.vault.VaultApprovalsResponse
import com.agydots.dot.vault.VaultApproveGpmOutcome
import com.agydots.dot.vault.VaultApproveGpmRequest
import com.agydots.dot.vault.VaultChooseRequest
import com.agydots.dot.vault.VaultFulfillRequest
import com.agydots.dot.vault.VaultFulfillResponse
import com.agydots.dot.vault.VaultRejectRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class HubApiClient {
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    @Volatile
    var config: HubConfig = HubConfig(HubConfigStore.DEFAULT_SERVER_URL, "")

    suspend fun getHealth(): HealthResponse = executeJson(requestBuilder("/api/health").get().build())

    suspend fun exchangePairing(
        serverUrl: String,
        bootstrapToken: String,
        deviceName: String,
        devicePubkey: String? = null
    ): PairExchangeResponse {
        val base = normalizeBaseUrl(serverUrl)
        val body = hubJson.encodeToString(
            PairExchangeRequest(
                bootstrapToken = bootstrapToken.trim(),
                deviceName = deviceName.trim().ifEmpty { "Android" },
                platform = "android",
                devicePubkey = devicePubkey
            )
        ).toRequestBody(JSON_MEDIA_TYPE)
        val req = Request.Builder()
            .url("$base/api/pair/exchange")
            .post(body)
            .build()
        return executeJson(req)
    }

    suspend fun getMessages(
        threadId: String = "main",
        limit: Int = 40,
        beforeId: Long? = null
    ): MessagesResponse {
        val params = buildList {
            add("threadId=${encodeQueryComponent(threadId.ifBlank { "main" })}")
            add("limit=${limit.coerceIn(1, 200)}")
            if (beforeId != null && beforeId > 0L) {
                add("before=$beforeId")
            }
        }.joinToString("&")
        return executeJson(requestBuilder("/api/messages?$params").get().build())
    }

    suspend fun searchMessagesCrossThread(
        query: String,
        threadId: String? = null,
        limit: Int = 20
    ): List<CrossThreadSearchHit> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val params = buildList {
            add("q=${encodeQueryComponent(clean)}")
            if (!threadId.isNullOrBlank()) add("threadId=${encodeQueryComponent(threadId.trim())}")
            add("limit=$limit")
        }.joinToString("&")
        val resp: CrossThreadSearchResponse = executeJson(requestBuilder("/api/messages/search?$params").get().build())
        return resp.results
    }

    suspend fun resetThread(threadId: String = "main") {
        val encoded = encodeQueryComponent(threadId.ifBlank { "main" })
        executeEmpty(requestBuilder("/api/messages?threadId=$encoded").delete().build())
    }

    suspend fun sendMessage(
        text: String,
        images: List<ImageAttachment>,
        threadId: String = "main"
    ): SendMessageResponse {
        val body = hubJson.encodeToString(
            SendMessageRequest(text = text, images = images, threadId = threadId.ifBlank { "main" })
        ).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/messages").post(body).build())
    }

    suspend fun sendMessageAsync(
        text: String,
        images: List<ImageAttachment>,
        threadId: String = "main",
        clientMessageId: String? = null
    ): AcceptMessageResponse {
        val body = hubJson.encodeToString(
            SendMessageRequest(
                text = text,
                images = images,
                threadId = threadId.ifBlank { "main" },
                clientMessageId = clientMessageId,
                async = true
            )
        ).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/messages").post(body).build())
    }

    suspend fun prioritizeQueuedMessage(queueId: String) {
        val encoded = encodeQueryComponent(queueId)
        executeEmpty(
            requestBuilder("/api/messages/queue/$encoded/prioritize")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
    }

    suspend fun cancelQueuedMessage(queueId: String) {
        val encoded = encodeQueryComponent(queueId)
        executeEmpty(requestBuilder("/api/messages/queue/$encoded").delete().build())
    }

    // ---- Multi-Thread & Goals ----

    suspend fun getThreads(): List<ThreadRecord> {
        val resp: ThreadsResponse = executeJson(requestBuilder("/api/threads").get().build())
        return resp.threads
    }

    suspend fun createThread(
        title: String,
        kind: String = "chat",
        goalSummary: String = ""
    ): ThreadMutationResponse {
        val body = hubJson.encodeToString(
            CreateThreadRequest(title = title.trim(), kind = kind, goalSummary = goalSummary.trim())
        ).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/threads").post(body).build())
    }

    suspend fun patchThread(id: String, patch: PatchThreadRequest): ThreadMutationResponse {
        val encoded = encodeQueryComponent(id.trim())
        val body = hubJson.encodeToString(patch).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/threads/$encoded").patch(body).build())
    }

    suspend fun deleteThread(id: String): ThreadMutationResponse {
        val encoded = encodeQueryComponent(id.trim())
        return executeJson(requestBuilder("/api/threads/$encoded").delete().build())
    }

    suspend fun cancelRun(threadId: String = "main") {
        val body = hubJson.encodeToString(TakeoverDoneRequest(threadId = threadId.ifBlank { "main" }))
            .toRequestBody(JSON_MEDIA_TYPE)
        executeEmpty(requestBuilder("/api/cancel").post(body).build())
    }

    suspend fun notifyTakeoverDone(threadId: String = "main"): SendMessageResponse {
        val body = hubJson.encodeToString(TakeoverDoneRequest(threadId = threadId.ifBlank { "main" }))
            .toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(
            requestBuilder("/api/takeover/done").post(body).build()
        )
    }

    suspend fun getBrowserTabs(): List<BrowserTab> {
        val resp: BrowserTabsResponse = executeJson(requestBuilder("/api/browser/tabs").get().build())
        return resp.tabs
    }

    suspend fun fetchBrowserScreenshot(): BrowserScreenshotResult = withContext(Dispatchers.IO) {
        val request = requestBuilder("/api/browser/screenshot").get().build()
        runCatching {
            httpClient.newCall(request).execute().use { response ->
                when {
                    response.code == 423 -> BrowserScreenshotResult.RedactedVaultActive
                    response.code == 204 || !response.isSuccessful -> BrowserScreenshotResult.Empty
                    else -> {
                        val bytes = response.body?.bytes()
                        if (bytes != null && bytes.isNotEmpty()) {
                            BrowserScreenshotResult.Image(bytes)
                        } else {
                            BrowserScreenshotResult.Empty
                        }
                    }
                }
            }
        }.getOrDefault(BrowserScreenshotResult.Empty)
    }

    suspend fun listRoutines(): List<RoutineRecord> {
        val resp: RoutinesResponse = executeJson(requestBuilder("/api/routines").get().build())
        return resp.routines
    }

    suspend fun getRoutinePresets(): List<RoutinePreset> = withContext(Dispatchers.IO) {
        val request = requestBuilder("/api/routines/presets").get().build()
        httpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException(extractError(response.code, raw))
            }
            val trimmed = raw.trim()
            if (trimmed.startsWith("[")) {
                hubJson.decodeFromString<List<RoutinePreset>>(trimmed)
            } else {
                hubJson.decodeFromString<RoutinePresetsResponse>(trimmed).presets
            }
        }
    }

    suspend fun createRoutine(
        name: String,
        cron: String,
        prompt: String,
        kind: String = "recurring",
        runAt: Long? = null,
        notifyOnlyIfRelevant: Boolean = false,
        threadId: String = "main"
    ): RoutineRecord {
        val body = hubJson.encodeToString(
            CreateRoutineRequest(
                name = name,
                cron = cron,
                prompt = prompt,
                kind = kind,
                runAt = runAt,
                notifyOnlyIfRelevant = notifyOnlyIfRelevant,
                threadId = threadId.ifBlank { "main" }
            )
        ).toRequestBody(JSON_MEDIA_TYPE)
        val resp: RoutineSingleResponse = executeJson(requestBuilder("/api/routines").post(body).build())
        return resp.routine
    }

    suspend fun toggleRoutine(id: String, enabled: Boolean): RoutineRecord {
        return updateRoutine(id, UpdateRoutineRequest(enabled = enabled))
    }

    suspend fun updateRoutine(id: String, request: UpdateRoutineRequest): RoutineRecord {
        val encoded = encodeQueryComponent(id.trim())
        val body = hubJson.encodeToString(request).toRequestBody(JSON_MEDIA_TYPE)
        val resp: RoutineSingleResponse = executeJson(requestBuilder("/api/routines/$encoded").patch(body).build())
        return resp.routine
    }

    suspend fun snoozeRoutine(
        id: String,
        minutes: Int? = null,
        untilTomorrowMorning: Boolean? = null
    ): SnoozeRoutineResponse {
        val encoded = encodeQueryComponent(id.trim())
        val body = hubJson.encodeToString(
            SnoozeRoutineRequest(minutes = minutes, untilTomorrowMorning = untilTomorrowMorning)
        ).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/routines/$encoded/snooze").post(body).build())
    }

    suspend fun getRoutineRuns(id: String, limit: Int = 20): RoutineRunsResponse {
        val encoded = encodeQueryComponent(id.trim())
        return executeJson(requestBuilder("/api/routines/$encoded/runs?limit=$limit").get().build())
    }

    suspend fun getNotificationPrefs(): QuietHoursConfig {
        val resp: NotificationPrefsResponse = executeJson(
            requestBuilder("/api/notifications/preferences").get().build()
        )
        return resp.preferences
    }

    suspend fun saveNotificationPrefs(request: UpdateNotificationPrefsRequest): QuietHoursConfig {
        val body = hubJson.encodeToString(request).toRequestBody(JSON_MEDIA_TYPE)
        val resp: NotificationPrefsResponse = executeJson(
            requestBuilder("/api/notifications/preferences").patch(body).build()
        )
        return resp.preferences
    }

    suspend fun deleteRoutine(id: String) {
        executeEmpty(requestBuilder("/api/routines/$id").delete().build())
    }

    suspend fun runRoutineNow(id: String) {
        executeEmpty(
            requestBuilder("/api/routines/$id/run").post("{}".toRequestBody(JSON_MEDIA_TYPE)).build()
        )
    }

    suspend fun registerPushToken(token: String, deviceId: String? = config.deviceId) {
        val payload = hubJson.encodeToString(
            PushTokenRequest(
                token = token,
                platform = "android",
                deviceId = deviceId?.takeIf { it.isNotBlank() }
            )
        )
        withContext(Dispatchers.IO) {
            val primaryReq = requestBuilder("/api/push/register")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            val primaryCode = httpClient.newCall(primaryReq).execute().use { resp ->
                if (resp.isSuccessful) return@withContext
                resp.code
            }
            if (primaryCode == 404) {
                val legacyReq = requestBuilder("/api/push-tokens")
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                httpClient.newCall(legacyReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val raw = resp.body?.string().orEmpty()
                        throw IOException(extractError(resp.code, raw))
                    }
                }
            } else {
                throw IOException(
                    L10n.tr(
                        "Impossible d'enregistrer les notifications ($primaryCode)",
                        "Unable to register notifications ($primaryCode)"
                    )
                )
            }
        }
    }

    suspend fun sendTestPush(): PushTestResponse {
        return executeJson(
            requestBuilder("/api/push/test")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
    }

    suspend fun getGpmExtension(): GpmExtensionConfig {
        val resp: GpmExtensionResponse = executeJson(requestBuilder("/api/extensions/gpm").get().build())
        return resp.gpm
    }

    suspend fun updateGpmExtension(patch: GpmExtensionPatchRequest): GpmExtensionConfig {
        val body = hubJson.encodeToString(patch).toRequestBody(JSON_MEDIA_TYPE)
        val resp: GpmExtensionResponse = executeJson(requestBuilder("/api/extensions/gpm").patch(body).build())
        return resp.gpm
    }

    suspend fun activateGpmExtension(): ActivateGpmResponse {
        return executeJson(
            requestBuilder("/api/extensions/gpm/activate")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
    }

    suspend fun startGoogleAuth(): StartGoogleAuthResponse {
        return executeJson(
            requestBuilder("/api/extensions/gpm/start-google-auth")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
    }

    suspend fun finishGoogleAuth(): GpmExtensionConfig {
        val resp: GpmExtensionResponse = executeJson(
            requestBuilder("/api/extensions/gpm/finish-google-auth")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
        return resp.gpm
    }

    suspend fun getConnections(): ConnectionsResponse {
        return executeJson(requestBuilder("/api/connections").get().build())
    }

    suspend fun getMemories(
        query: String? = null,
        category: String? = null,
        limit: Int = 200
    ): List<MemoryRecord> {
        val params = buildList {
            if (!query.isNullOrBlank()) add("q=${encodeQueryComponent(query.trim())}")
            if (!category.isNullOrBlank()) add("category=${encodeQueryComponent(category.trim())}")
            add("limit=$limit")
        }.joinToString("&")
        val resp: MemoriesResponse = executeJson(requestBuilder("/api/memories?$params").get().build())
        return resp.memories
    }

    suspend fun addMemory(content: String, category: String = "fact"): List<MemoryRecord> {
        val body = hubJson.encodeToString(
            CreateMemoryRequest(content = content.trim(), category = category)
        ).toRequestBody(JSON_MEDIA_TYPE)
        val resp: MemoryMutationResponse = executeJson(
            requestBuilder("/api/memories").post(body).build()
        )
        return resp.memories
    }

    suspend fun updateMemory(id: String, request: UpdateMemoryRequest): MemoryMutationResponse {
        val encoded = encodeQueryComponent(id.trim())
        val body = hubJson.encodeToString(request).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/memories/$encoded").patch(body).build())
    }

    suspend fun consolidateMemories(): ConsolidateMemoriesResponse {
        return executeJson(
            requestBuilder("/api/memories/consolidate")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
    }

    suspend fun exportMemoriesToFile(format: String, targetFile: File): File =
        downloadPathToFile("/api/memories/export?format=${encodeQueryComponent(format)}", targetFile)

    suspend fun getUserProfile(): UserProfile {
        val resp: ProfileResponse = executeJson(requestBuilder("/api/profile").get().build())
        return resp.profile
    }

    suspend fun updateUserProfile(request: UpdateProfileRequest): UserProfile {
        val body = hubJson.encodeToString(request).toRequestBody(JSON_MEDIA_TYPE)
        val resp: ProfileResponse = executeJson(requestBuilder("/api/profile").patch(body).build())
        return resp.profile
    }

    suspend fun deleteMemory(id: String): List<MemoryRecord> {
        val encoded = encodeQueryComponent(id.trim())
        val resp: MemoryMutationResponse = executeJson(
            requestBuilder("/api/memories/$encoded").delete().build()
        )
        return resp.memories
    }

    suspend fun getActivity(
        limit: Int = 100,
        category: String? = null,
        status: String? = null,
        query: String? = null,
        threadId: String? = null
    ): List<ActivityLogRecord> {
        val params = buildList {
            add("limit=$limit")
            if (!category.isNullOrBlank()) add("category=${encodeQueryComponent(category.trim())}")
            if (!status.isNullOrBlank()) add("status=${encodeQueryComponent(status.trim())}")
            if (!query.isNullOrBlank()) add("q=${encodeQueryComponent(query.trim())}")
            if (!threadId.isNullOrBlank()) add("threadId=${encodeQueryComponent(threadId.trim())}")
        }.joinToString("&")
        val resp: ActivityLogResponse = executeJson(
            requestBuilder("/api/activity?$params").get().build()
        )
        return resp.items
    }

    suspend fun exportActivityToFile(format: String = "csv", targetFile: File): File =
        downloadPathToFile("/api/activity/export?format=${encodeQueryComponent(format)}", targetFile)

    suspend fun getSentinelSessions(): List<SentinelSessionView> {
        val resp: SentinelSessionsResponse = executeJson(
            requestBuilder("/api/sentinel/sessions").get().build()
        )
        return resp.sessions
    }

    suspend fun revokeSentinelSession(connectorId: String): List<SentinelSessionView> {
        val encoded = encodeQueryComponent(connectorId.trim())
        val resp: SentinelRevokeResponse = executeJson(
            requestBuilder("/api/sentinel/sessions/$encoded").delete().build()
        )
        return resp.sessions
    }

    private suspend fun downloadPathToFile(path: String, targetFile: File): File =
        withContext(Dispatchers.IO) {
            val request = requestBuilder(path).get().build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val raw = response.body?.string().orEmpty()
                    throw IOException(extractError(response.code, raw))
                }
                val body = response.body ?: throw IOException(L10n.tr("Fichier vide", "Empty file"))
                targetFile.parentFile?.mkdirs()
                body.byteStream().use { input ->
                    targetFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
            targetFile
        }

    suspend fun startAgentSiteConnection(domain: String, url: String? = null): StartAgentConnectionResponse {
        val body = hubJson.encodeToString(
            StartConnectionRequest(
                domain = domain.trim().ifEmpty { null },
                url = url?.trim()?.ifEmpty { null }
            )
        ).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(
            requestBuilder("/api/connections/agent-start").post(body).build()
        )
    }

    suspend fun startSiteConnection(domain: String? = null, url: String? = null): VaultApprovalRequest {
        val body = hubJson.encodeToString(
            StartConnectionRequest(
                domain = domain?.trim()?.ifEmpty { null },
                url = url?.trim()?.ifEmpty { null }
            )
        ).toRequestBody(JSON_MEDIA_TYPE)
        val resp: SingleApprovalResponse = executeJson(
            requestBuilder("/api/connections/start").post(body).build()
        )
        return resp.approval
    }

    suspend fun disconnectSite(domain: String): List<ConnectedSiteRecord> {
        val encoded = encodeQueryComponent(domain.trim())
        val resp: DisconnectSiteResponse = executeJson(
            requestBuilder("/api/connections/$encoded").delete().build()
        )
        return resp.sites
    }

    suspend fun startPunctualAuth(domain: String? = null): VaultApprovalRequest {
        val jsonBody = if (domain.isNullOrBlank()) "{}" else """{"domain":"${domain.trim()}"}"""
        val resp: SingleApprovalResponse = executeJson(
            requestBuilder("/api/vault/punctual/start")
                .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
        return resp.approval
    }

    suspend fun getPendingVaultApprovals(): List<VaultApprovalRequest> {
        val resp: VaultApprovalsResponse = executeJson(requestBuilder("/api/vault/approvals").get().build())
        return resp.approvals
    }

    suspend fun approveVaultWithGpm(approvalId: String, email: String? = null): VaultApproveGpmOutcome =
        withContext(Dispatchers.IO) {
            val body = hubJson.encodeToString(VaultApproveGpmRequest(email = email))
                .toRequestBody(JSON_MEDIA_TYPE)
            val request = requestBuilder("/api/vault/approvals/$approvalId/approve-gpm").post(body).build()
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    VaultApproveGpmOutcome(ok = true)
                } else {
                    runCatching { hubJson.decodeFromString<VaultApproveGpmOutcome>(raw) }
                        .getOrElse {
                            VaultApproveGpmOutcome(
                                ok = false,
                                needsMobileAuth = response.code == 409,
                                error = extractError(response.code, raw)
                            )
                        }
                }
            }
        }

    suspend fun fulfillVaultApproval(
        approvalId: String,
        envelope: VaultFulfillRequest
    ): VaultFulfillResponse = withContext(Dispatchers.IO) {
        val body = hubJson.encodeToString(envelope).toRequestBody(JSON_MEDIA_TYPE)
        val request = requestBuilder("/api/vault/approvals/$approvalId/fulfill").post(body).build()
        httpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val parsed = runCatching { hubJson.decodeFromString<VaultFulfillResponse>(raw) }.getOrNull()
            if (response.isSuccessful) {
                parsed ?: VaultFulfillResponse(ok = true, nextStep = "done")
            } else {
                parsed ?: VaultFulfillResponse(
                    ok = false,
                    nextStep = "error",
                    error = extractError(response.code, raw)
                )
            }
        }
    }

    suspend fun checkVaultApprovalStatus(approvalId: String): VaultApprovalStatusResponse {
        return executeJson(requestBuilder("/api/vault/approvals/$approvalId/status").get().build())
    }

    suspend fun confirmPushApproval(approvalId: String) {
        executeEmpty(
            requestBuilder("/api/vault/approvals/$approvalId/confirm-push")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
    }

    suspend fun submitChoiceApproval(approvalId: String, choiceId: String) {
        val body = hubJson.encodeToString(VaultChooseRequest(choiceId = choiceId))
            .toRequestBody(JSON_MEDIA_TYPE)
        executeEmpty(
            requestBuilder("/api/vault/approvals/$approvalId/choose")
                .post(body)
                .build()
        )
    }

    suspend fun rejectVaultApproval(approvalId: String, reason: String? = null) {
        val body = hubJson.encodeToString(VaultRejectRequest(reason = reason))
            .toRequestBody(JSON_MEDIA_TYPE)
        executeEmpty(requestBuilder("/api/vault/approvals/$approvalId/reject").post(body).build())
    }

    // ---- Agent-Agnostic Native Connectors ----

    suspend fun getConnectors(): ConnectorsListResponse {
        return executeJson(requestBuilder("/api/connectors").get().build())
    }

    suspend fun patchConnector(
        id: String,
        enabled: Boolean? = null,
        autonomy: String? = null
    ): ConnectorMutationResponse {
        val encoded = encodeQueryComponent(id.trim())
        val body = hubJson.encodeToString(ConnectorPatchRequest(enabled = enabled, autonomy = autonomy))
            .toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/connectors/$encoded").patch(body).build())
    }

    suspend fun disconnectConnector(id: String): ConnectorMutationResponse {
        val encoded = encodeQueryComponent(id.trim())
        return executeJson(requestBuilder("/api/connectors/$encoded").delete().build())
    }

    suspend fun startGoogleConnectorOAuth(
        clientId: String? = null,
        clientSecret: String? = null
    ): GoogleOAuthStartResponse {
        val body = hubJson.encodeToString(
            GoogleOAuthStartRequest(
                clientId = clientId?.trim()?.ifEmpty { null },
                clientSecret = clientSecret?.trim()?.ifEmpty { null }
            )
        ).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/connectors/google/start").post(body).build())
    }

    suspend fun exchangeGoogleConnectorOAuth(state: String, code: String): ConnectorMutationResponse {
        val body = hubJson.encodeToString(
            GoogleOAuthExchangeRequest(state = state.trim(), code = code.trim())
        ).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/connectors/google/exchange").post(body).build())
    }

    suspend fun configureEmailImap(request: EmailImapConfigRequest): ConnectorMutationResponse {
        val body = hubJson.encodeToString(request).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/connectors/email/configure").post(body).build())
    }

    suspend fun addRemoteMcpConnector(request: RemoteMcpConfigRequest): ConnectorMutationResponse {
        val body = hubJson.encodeToString(request).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/connectors/remote-mcp").post(body).build())
    }

    suspend fun refreshRemoteMcpConnector(id: String): ConnectorMutationResponse {
        val encoded = encodeQueryComponent(id.trim())
        return executeJson(
            requestBuilder("/api/connectors/remote-mcp/$encoded/refresh")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
    }

    suspend fun startMcpOAuth(request: McpOAuthStartRequest): McpOAuthStartResponse {
        val body = hubJson.encodeToString(request).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/connectors/mcp-oauth/start").post(body).build())
    }

    suspend fun exchangeMcpOAuth(state: String, code: String): ConnectorMutationResponse {
        val body = hubJson.encodeToString(
            GoogleOAuthExchangeRequest(state = state.trim(), code = code.trim())
        ).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/connectors/mcp-oauth/exchange").post(body).build())
    }

    suspend fun getGatewayOverview(): GatewayOverviewResponse =
        executeJson(requestBuilder("/api/gateway/overview").get().build())

    suspend fun bridgeEngineMcp(engineId: String, mcpName: String): GatewayActionResponse {
        val body = hubJson.encodeToString(BridgeMcpRequest(engineId = engineId, mcpName = mcpName))
            .toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/gateway/bridge-mcp").post(body).build())
    }

    suspend fun removeBridgedStdio(id: String): GatewayActionResponse {
        val encoded = encodeQueryComponent(id.trim())
        return executeJson(requestBuilder("/api/gateway/bridged-stdio/$encoded").delete().build())
    }

    // ---- Artifacts & Files ----

    suspend fun getArtifacts(threadId: String? = null): List<ArtifactRecord> {
        val path = if (threadId.isNullOrBlank()) {
            "/api/artifacts"
        } else {
            "/api/artifacts?threadId=${encodeQueryComponent(threadId.trim())}"
        }
        val resp: ArtifactsResponse = executeJson(requestBuilder(path).get().build())
        return resp.artifacts
    }

    suspend fun deleteArtifact(id: String): List<ArtifactRecord> {
        val encoded = encodeQueryComponent(id.trim())
        val resp: ArtifactMutationResponse = executeJson(
            requestBuilder("/api/artifacts/$encoded").delete().build()
        )
        return resp.artifacts
    }

    suspend fun downloadArtifactToFile(artifact: ArtifactRecord, targetFile: File): File =
        withContext(Dispatchers.IO) {
            val downloadPath = artifact.downloadUrl
                .takeIf { it.startsWith("/") }
                ?: "/api/artifacts/${encodeQueryComponent(artifact.id)}/download"
            val request = requestBuilder(downloadPath).get().build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val raw = response.body?.string().orEmpty()
                    throw IOException(extractError(response.code, raw))
                }
                val body = response.body ?: throw IOException(L10n.tr("Fichier vide", "Empty file"))
                targetFile.parentFile?.mkdirs()
                body.byteStream().use { input ->
                    targetFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
            targetFile
        }

    suspend fun fetchArtifactBytes(downloadPath: String, maxBytes: Int = 8 * 1024 * 1024): ByteArray? =
        withContext(Dispatchers.IO) {
            val path = downloadPath.trim()
            if (!path.startsWith("/")) return@withContext null
            val request = requestBuilder(path).get().build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body ?: return@withContext null
                val len = body.contentLength()
                if (len > maxBytes) return@withContext null
                val bytes = body.bytes()
                if (bytes.size > maxBytes) null else bytes
            }
        }

    // ---- Omnichannel External Channels ----

    suspend fun getChannels(): List<ExternalChannelView> {
        val resp: ChannelsListResponse = executeJson(requestBuilder("/api/channels").get().build())
        return resp.channels
    }

    suspend fun setupTelegramChannel(request: TelegramSetupRequest): TelegramSetupResponse {
        val body = hubJson.encodeToString(request).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/channels/telegram").post(body).build())
    }

    suspend fun regenerateTelegramPairingCode(): TelegramSetupResponse {
        return executeJson(
            requestBuilder("/api/channels/telegram/pairing-code")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
    }

    suspend fun setupWebhookChannel(request: WebhookSetupRequest): WebhookSetupResponse {
        val body = hubJson.encodeToString(request).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/channels/webhook").post(body).build())
    }

    suspend fun patchChannel(id: String, patch: ChannelPatchRequest): ChannelMutationResponse {
        val encoded = encodeQueryComponent(id.trim())
        val body = hubJson.encodeToString(patch).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/channels/$encoded").patch(body).build())
    }

    suspend fun deleteChannel(id: String): ChannelMutationResponse {
        val encoded = encodeQueryComponent(id.trim())
        return executeJson(requestBuilder("/api/channels/$encoded").delete().build())
    }

    // ---- Multi-ACP Engines ----

    suspend fun getEngines(): EnginesResponse {
        return executeJson(requestBuilder("/api/engines").get().build())
    }

    suspend fun setActiveEngine(id: String, force: Boolean = false): EnginesResponse =
        withContext(Dispatchers.IO) {
            val cleanId = id.trim()
            val body = hubJson.encodeToString(SetActiveEngineRequest(id = cleanId, force = force))
                .toRequestBody(JSON_MEDIA_TYPE)
            val request = requestBuilder("/api/engines/active").patch(body).build()
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    hubJson.decodeFromString<EnginesResponse>(raw)
                } else if (response.code == 409) {
                    val parsed = runCatching { hubJson.decodeFromString<EnginesResponse>(raw) }.getOrNull()
                    if (parsed != null) {
                        parsed.copy(
                            ok = false,
                            code = parsed.code?.takeIf { it.isNotBlank() } ?: "AUTH_REQUIRED",
                            engineId = parsed.engineId?.takeIf { it.isNotBlank() } ?: cleanId,
                            error = parsed.error?.takeIf { it.isNotBlank() } ?: extractError(response.code, raw)
                        )
                    } else {
                        EnginesResponse(
                            ok = false,
                            code = "AUTH_REQUIRED",
                            engineId = cleanId,
                            error = extractError(response.code, raw)
                        )
                    }
                } else {
                    throw IOException(extractError(response.code, raw))
                }
            }
        }

    suspend fun installEngine(id: String): EnginesResponse {
        val encoded = encodeQueryComponent(id.trim())
        return executeJson(
            requestBuilder("/api/engines/$encoded/install")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
    }

    suspend fun saveEngineCredentials(
        id: String,
        apiKey: String,
        activate: Boolean = true
    ): EnginesResponse {
        val encoded = encodeQueryComponent(id.trim())
        val body = hubJson.encodeToString(
            EngineCredentialsRequest(apiKey = apiKey.trim(), activate = activate)
        ).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/engines/$encoded/credentials").post(body).build())
    }

    suspend fun deleteEngineCredentials(id: String): EnginesResponse {
        val encoded = encodeQueryComponent(id.trim())
        return executeJson(requestBuilder("/api/engines/$encoded/credentials").delete().build())
    }

    suspend fun startEngineAuth(
        engineId: String,
        openInBrowser: Boolean
    ): EngineAuthStartResponse = withContext(Dispatchers.IO) {
        val cleanId = engineId.trim()
        val encoded = encodeQueryComponent(cleanId)
        val body = hubJson.encodeToString(EngineAuthStartRequest(openInBrowser = openInBrowser))
            .toRequestBody(JSON_MEDIA_TYPE)
        val request = requestBuilder("/api/engines/$encoded/auth/start").post(body).build()
        httpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val parsed = runCatching { hubJson.decodeFromString<EngineAuthStartResponse>(raw) }.getOrNull()
            if (response.isSuccessful) {
                parsed ?: EngineAuthStartResponse(
                    ok = false,
                    engineId = cleanId,
                    error = L10n.tr("Réponse invalide du serveur.", "Invalid server response.")
                )
            } else {
                parsed?.copy(
                    ok = false,
                    error = parsed.error?.takeIf { it.isNotBlank() } ?: extractError(response.code, raw)
                ) ?: EngineAuthStartResponse(
                    ok = false,
                    engineId = cleanId,
                    error = extractError(response.code, raw)
                )
            }
        }
    }

    suspend fun completeEngineAuth(
        engineId: String,
        sessionId: String,
        callbackUrlOrCode: String,
        activate: Boolean = true
    ): EngineAuthCompleteResponse = withContext(Dispatchers.IO) {
        val encoded = encodeQueryComponent(engineId.trim())
        val body = hubJson.encodeToString(
            EngineAuthCompleteRequest(
                sessionId = sessionId.trim(),
                callbackUrlOrCode = callbackUrlOrCode.trim(),
                activate = activate
            )
        ).toRequestBody(JSON_MEDIA_TYPE)
        val request = requestBuilder("/api/engines/$encoded/auth/complete").post(body).build()
        httpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val parsed = runCatching { hubJson.decodeFromString<EngineAuthCompleteResponse>(raw) }.getOrNull()
            if (response.isSuccessful) {
                parsed ?: EngineAuthCompleteResponse(
                    ok = false,
                    error = L10n.tr("Réponse invalide du serveur.", "Invalid server response.")
                )
            } else {
                parsed?.copy(
                    ok = false,
                    error = parsed.error?.takeIf { it.isNotBlank() } ?: extractError(response.code, raw)
                ) ?: EngineAuthCompleteResponse(
                    ok = false,
                    error = extractError(response.code, raw)
                )
            }
        }
    }

    suspend fun getEngineAuthStatus(
        engineId: String,
        sessionId: String
    ): EngineAuthStatusResponse = withContext(Dispatchers.IO) {
        val encoded = encodeQueryComponent(engineId.trim())
        val encodedSession = encodeQueryComponent(sessionId.trim())
        val request = requestBuilder("/api/engines/$encoded/auth/status?sessionId=$encodedSession").get().build()
        httpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val parsed = runCatching { hubJson.decodeFromString<EngineAuthStatusResponse>(raw) }.getOrNull()
            if (response.isSuccessful) {
                parsed ?: EngineAuthStatusResponse(ok = false, sessionId = sessionId, engineId = engineId, status = "failed")
            } else {
                parsed?.copy(
                    ok = false,
                    error = parsed.error?.takeIf { it.isNotBlank() } ?: extractError(response.code, raw)
                ) ?: EngineAuthStatusResponse(
                    ok = false,
                    sessionId = sessionId,
                    engineId = engineId,
                    status = "failed",
                    error = extractError(response.code, raw)
                )
            }
        }
    }

    suspend fun cancelEngineAuth(engineId: String, sessionId: String? = null) {
        val encoded = encodeQueryComponent(engineId.trim())
        val body = hubJson.encodeToString(EngineAuthCancelRequest(sessionId = sessionId?.takeIf { it.isNotBlank() }))
            .toRequestBody(JSON_MEDIA_TYPE)
        runCatching {
            executeEmpty(requestBuilder("/api/engines/$encoded/auth/cancel").post(body).build())
        }
    }

    // ---- Sovereign Diagnostics & Friction Reporting (100% local to user's VM) ----

    suspend fun sendDiagnosticEvent(request: ClientDiagnosticRequest): ClientDiagnosticResponse {
        val body = hubJson.encodeToString(request).toRequestBody(JSON_MEDIA_TYPE)
        return executeJson(requestBuilder("/api/diagnostics/client").post(body).build())
    }

    fun buildLiveBrowserUrl(): String {
        val base = normalizeBaseUrl(config.serverUrl)
        val token = config.authToken.trim()
        return if (token.isNotEmpty()) {
            "$base/live-browser/?token=${encodeQueryComponent(token)}"
        } else {
            "$base/live-browser/"
        }
    }

    fun buildLiveBrowserHeaders(): Map<String, String> {
        val token = config.authToken.trim()
        return if (token.isNotEmpty()) mapOf("Authorization" to "Bearer $token") else emptyMap()
    }

    private fun requestBuilder(path: String): Request.Builder {
        val base = normalizeBaseUrl(config.serverUrl)
        val builder = Request.Builder().url("$base$path")
        val token = config.authToken.trim()
        if (token.isNotEmpty()) {
            builder.header("Authorization", "Bearer $token")
        }
        return builder
    }

    private suspend inline fun <reified T> executeJson(request: Request): T =
        withContext(Dispatchers.IO) {
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(extractError(response.code, raw))
                }
                hubJson.decodeFromString<T>(raw)
            }
        }

    private suspend fun executeEmpty(request: Request) = withContext(Dispatchers.IO) {
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val raw = response.body?.string().orEmpty()
                throw IOException(extractError(response.code, raw))
            }
        }
    }

    private fun extractError(code: Int, raw: String): String {
        if (code == 401) {
            return L10n.tr(
                "Authentification requise (vérifie le jeton dans Paramètres)",
                "Authentication required (check your access token in Settings)"
            )
        }
        val parsedMsg = runCatching {
            val obj = hubJson.parseToJsonElement(raw)
            if (obj is kotlinx.serialization.json.JsonObject) {
                obj["error"]?.let { el ->
                    if (el is kotlinx.serialization.json.JsonPrimitive) el.content else null
                }
            } else null
        }.getOrNull()
        if (!parsedMsg.isNullOrBlank()) return parsedMsg
        val snippet = raw.take(160).trim()
        return if (snippet.isNotEmpty()) snippet else L10n.tr("Erreur de connexion ($code)", "Connection error ($code)")
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "https://$trimmed"
            }
        }

        fun deriveWsUrl(serverUrl: String, token: String): String {
            val base = normalizeBaseUrl(serverUrl)
            val wsBase = when {
                base.startsWith("https://") -> "wss://" + base.removePrefix("https://")
                base.startsWith("http://") -> "ws://" + base.removePrefix("http://")
                else -> "wss://$base"
            }
            val cleanToken = token.trim()
            return if (cleanToken.isNotEmpty()) {
                "$wsBase/ws?token=${encodeQueryComponent(cleanToken)}"
            } else {
                "$wsBase/ws"
            }
        }

        private fun encodeQueryComponent(value: String): String {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20")
        }
    }
}

sealed interface BrowserScreenshotResult {
    data class Image(val bytes: ByteArray) : BrowserScreenshotResult
    data object RedactedVaultActive : BrowserScreenshotResult
    data object Empty : BrowserScreenshotResult
}
