import Foundation

public enum HubClientError: LocalizedError {
    case invalidUrl
    case unauthorized
    case serverError(Int, String)

    public var errorDescription: String? {
        switch self {
        case .invalidUrl:
            return tr("URL du serveur invalide", "Invalid server URL")
        case .unauthorized:
            return tr("Authentification requise (vérifie le jeton dans Réglages)", "Authentication required (check your token in Settings)")
        case let .serverError(code, body):
            return body.isEmpty
                ? tr("Erreur serveur (\(code))", "Server error (\(code))")
                : tr("Erreur serveur (\(code)) : \(body)", "Server error (\(code)): \(body)")
        }
    }
}

public enum WsConnectionState: Equatable, Sendable {
    case connecting
    case connected
    case disconnected
}

public final class HubClient: @unchecked Sendable {
    private let session: URLSession
    private var wsTask: URLSessionWebSocketTask?
    private var receiveTask: Task<Void, Never>?
    private var shouldRunWs = false
    private var backoffSeconds: Double = 1.0

    public var config: HubConfig

    public var onWsStateChanged: (@Sendable (WsConnectionState) -> Void)?
    public var onWsEvent: (@Sendable (WsEvent) -> Void)?

    public init(config: HubConfig = HubConfig(serverUrl: HubConfig.defaultServerUrl, authToken: "")) {
        self.config = config
        let urlConfig = URLSessionConfiguration.default
        urlConfig.timeoutIntervalForRequest = 300
        urlConfig.timeoutIntervalForResource = 360
        self.session = URLSession(configuration: urlConfig)
    }

    public func getHealth() async throws -> HealthResponse {
        try await requestJson("/api/health", method: "GET")
    }

    public func exchangePairing(
        serverUrl: String,
        bootstrapToken: String,
        deviceName: String,
        devicePubkey: String? = nil
    ) async throws -> PairExchangeResponse {
        let base = HubUrlHelper.normalizeBaseUrl(serverUrl)
        guard let url = URL(string: "\(base)/api/pair/exchange") else {
            throw HubClientError.invalidUrl
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        let payload = PairExchangeRequest(
            bootstrapToken: bootstrapToken.trimmingCharacters(in: .whitespacesAndNewlines),
            deviceName: deviceName.isEmpty ? "iPhone" : deviceName,
            platform: "ios",
            devicePubkey: devicePubkey
        )
        req.httpBody = try JSONEncoder().encode(payload)
        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw HubClientError.serverError(0, tr("Réponse invalide", "Invalid response"))
        }
        guard (200 ..< 300).contains(http.statusCode) else {
            let text = String(data: data, encoding: .utf8) ?? ""
            throw HubClientError.serverError(http.statusCode, String(text.prefix(180)))
        }
        return try JSONDecoder().decode(PairExchangeResponse.self, from: data)
    }

    public func getMessagesPage(
        threadId: String = "main",
        limit: Int = 40,
        beforeId: Int64? = nil
    ) async throws -> MessagesResponse {
        let encoded = encodeQueryValue(threadId.isEmpty ? "main" : threadId)
        let clampedLimit = max(1, min(limit, 200))
        var path = "/api/messages?threadId=\(encoded)&limit=\(clampedLimit)"
        if let beforeId, beforeId > 0 {
            path += "&before=\(beforeId)"
        }
        return try await requestJson(path, method: "GET")
    }

    public func getMessages(threadId: String = "main") async throws -> [ChatMessage] {
        let resp = try await getMessagesPage(threadId: threadId)
        return resp.messages
    }

    public func resetThread(threadId: String = "main") async throws {
        let encoded = encodeQueryValue(threadId)
        try await requestEmpty("/api/messages?threadId=\(encoded)", method: "DELETE")
    }

    public func sendMessage(text: String, images: [ImageAttachment], threadId: String = "main") async throws -> SendMessageResponse {
        let payload = SendMessageRequest(text: text, images: images, threadId: threadId)
        let body = try JSONEncoder().encode(payload)
        return try await requestJson("/api/messages", method: "POST", body: body)
    }

    public func sendMessageAsync(
        text: String,
        images: [ImageAttachment],
        threadId: String = "main",
        clientMessageId: String? = nil
    ) async throws -> AcceptMessageResponse {
        let payload = SendMessageRequest(
            text: text,
            images: images,
            threadId: threadId,
            clientMessageId: clientMessageId,
            async: true
        )
        let body = try JSONEncoder().encode(payload)
        return try await requestJson("/api/messages", method: "POST", body: body)
    }

    public func prioritizeQueuedMessage(queueId: String) async throws {
        let encoded = encodeQueryValue(queueId)
        try await requestEmpty("/api/messages/queue/\(encoded)/prioritize", method: "POST", body: Data("{}".utf8))
    }

    public func cancelQueuedMessage(queueId: String) async throws {
        let encoded = encodeQueryValue(queueId)
        try await requestEmpty("/api/messages/queue/\(encoded)", method: "DELETE")
    }

    public func cancelRun(threadId: String = "main") async throws {
        let body = try JSONSerialization.data(withJSONObject: ["threadId": threadId])
        try await requestEmpty("/api/cancel", method: "POST", body: body)
    }

    public func notifyTakeoverDone(threadId: String = "main") async throws -> SendMessageResponse {
        let body = try JSONSerialization.data(withJSONObject: ["threadId": threadId])
        return try await requestJson("/api/takeover/done", method: "POST", body: body)
    }

    // MARK: - Multi-Thread & Goals

    public func getThreads() async throws -> [ThreadRecord] {
        let resp: ThreadsResponse = try await requestJson("/api/threads", method: "GET")
        return resp.threads
    }

    public func createThread(title: String, kind: String = "chat", goalSummary: String? = nil) async throws -> ThreadMutationResponse {
        let cleanGoal = goalSummary?.trimmingCharacters(in: .whitespacesAndNewlines)
        let payload = CreateThreadRequest(
            title: title.trimmingCharacters(in: .whitespacesAndNewlines),
            kind: kind,
            goalSummary: (cleanGoal?.isEmpty ?? true) ? nil : cleanGoal
        )
        let body = try JSONEncoder().encode(payload)
        return try await requestJson("/api/threads", method: "POST", body: body)
    }

    public func patchThread(id: String, patch: PatchThreadRequest) async throws -> ThreadMutationResponse {
        let encoded = encodePathSegment(id)
        let body = try JSONEncoder().encode(patch)
        return try await requestJson("/api/threads/\(encoded)", method: "PATCH", body: body)
    }

    public func deleteThread(id: String) async throws -> ThreadMutationResponse {
        let encoded = encodePathSegment(id)
        return try await requestJson("/api/threads/\(encoded)", method: "DELETE")
    }

    public func getBrowserTabs() async throws -> [BrowserTab] {
        let resp: BrowserTabsResponse = try await requestJson("/api/browser/tabs", method: "GET")
        return resp.tabs
    }

    public func fetchBrowserScreenshot() async throws -> BrowserScreenshotOutcome {
        let req = try makeRequest("/api/browser/screenshot", method: "GET")
        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            return .unavailable
        }
        if http.statusCode == 401 {
            throw HubClientError.unauthorized
        }
        if http.statusCode == 423 {
            return .redacted
        }
        if http.statusCode == 204 || data.isEmpty {
            return .unavailable
        }
        if (200 ..< 300).contains(http.statusCode) {
            return .image(data)
        }
        return .unavailable
    }

    public func searchMessagesCrossThread(
        query: String,
        threadId: String? = nil,
        limit: Int = 20
    ) async throws -> [CrossThreadSearchHit] {
        var params = ["q=\(encodeQueryValue(query))", "limit=\(limit)"]
        if let threadId, !threadId.isEmpty {
            params.append("threadId=\(encodeQueryValue(threadId))")
        }
        let resp: CrossThreadSearchResponse = try await requestJson(
            "/api/messages/search?\(params.joined(separator: "&"))",
            method: "GET"
        )
        return resp.results
    }

    public func listRoutines() async throws -> [RoutineRecord] {
        let resp: RoutinesResponse = try await requestJson("/api/routines", method: "GET")
        return resp.routines
    }

    public func getRoutinePresets() async throws -> [RoutinePreset] {
        let resp: RoutinePresetsResponse = try await requestJson("/api/routines/presets", method: "GET")
        return resp.presets
    }

    public func createRoutine(
        name: String,
        cron: String,
        prompt: String,
        kind: String = "recurring",
        runAt: Int64? = nil,
        notifyOnlyIfRelevant: Bool = false,
        threadId: String = "main"
    ) async throws -> RoutineRecord {
        let payload = CreateRoutineRequest(
            name: name,
            cron: cron,
            prompt: prompt,
            enabled: true,
            kind: kind,
            runAt: runAt,
            notifyOnlyIfRelevant: notifyOnlyIfRelevant,
            threadId: threadId
        )
        let body = try JSONEncoder().encode(payload)
        let resp: RoutineSingleResponse = try await requestJson("/api/routines", method: "POST", body: body)
        return resp.routine
    }

    public func toggleRoutine(id: String, enabled: Bool) async throws -> RoutineRecord {
        let body = try JSONSerialization.data(withJSONObject: ["enabled": enabled])
        let resp: RoutineSingleResponse = try await requestJson("/api/routines/\(encodePathSegment(id))", method: "PATCH", body: body)
        return resp.routine
    }

    public func updateRoutine(id: String, request: UpdateRoutineRequest) async throws -> RoutineRecord {
        let body = try JSONEncoder().encode(request)
        let resp: RoutineSingleResponse = try await requestJson("/api/routines/\(encodePathSegment(id))", method: "PATCH", body: body)
        return resp.routine
    }

    public func snoozeRoutine(
        id: String,
        minutes: Int? = nil,
        untilTomorrowMorning: Bool = false
    ) async throws -> SnoozeRoutineResponse {
        let payload = SnoozeRoutineRequest(
            minutes: untilTomorrowMorning ? nil : minutes,
            untilTomorrowMorning: untilTomorrowMorning ? true : nil
        )
        let body = try JSONEncoder().encode(payload)
        return try await requestJson("/api/routines/\(encodePathSegment(id))/snooze", method: "POST", body: body)
    }

    public func getRoutineRuns(id: String, limit: Int = 20) async throws -> RoutineRunsResponse {
        try await requestJson("/api/routines/\(encodePathSegment(id))/runs?limit=\(limit)", method: "GET")
    }

    public func getNotificationPrefs() async throws -> QuietHoursConfig {
        let resp: NotificationPreferencesResponse = try await requestJson("/api/notifications/preferences", method: "GET")
        return resp.preferences
    }

    public func saveNotificationPrefs(_ prefs: QuietHoursConfig) async throws -> QuietHoursConfig {
        let body = try JSONEncoder().encode(prefs)
        let resp: NotificationPreferencesResponse = try await requestJson("/api/notifications/preferences", method: "PATCH", body: body)
        return resp.preferences
    }

    public func deleteRoutine(id: String) async throws {
        try await requestEmpty("/api/routines/\(encodePathSegment(id))", method: "DELETE")
    }

    public func runRoutineNow(id: String) async throws {
        try await requestEmpty("/api/routines/\(encodePathSegment(id))/run", method: "POST", body: Data("{}".utf8))
    }

    public func registerPushToken(_ token: String, deviceId: String? = nil) async throws {
        var payload: [String: String] = ["token": token, "platform": "ios"]
        let cleanDeviceId = deviceId?.trimmingCharacters(in: .whitespacesAndNewlines)
        if let cleanDeviceId, !cleanDeviceId.isEmpty {
            payload["deviceId"] = cleanDeviceId
        }
        let body = try JSONSerialization.data(withJSONObject: payload)
        do {
            try await requestEmpty("/api/push/register", method: "POST", body: body)
        } catch HubClientError.serverError(let code, _) where code == 404 {
            try await requestEmpty("/api/push-tokens", method: "POST", body: body)
        }
    }

    public func sendTestPush() async throws -> PushTestResponse {
        try await requestJson("/api/push/test", method: "POST", body: Data("{}".utf8))
    }

    public func getGpmExtension() async throws -> GpmExtensionConfig {
        let resp: GpmExtensionResponse = try await requestJson("/api/extensions/gpm", method: "GET")
        return resp.gpm
    }

    public func updateGpmExtension(_ patch: GpmExtensionPatch) async throws -> GpmExtensionConfig {
        let body = try JSONEncoder().encode(patch)
        let resp: GpmExtensionResponse = try await requestJson("/api/extensions/gpm", method: "PATCH", body: body)
        return resp.gpm
    }

    public func activateGpmExtension() async throws -> ActivateGpmResponse {
        try await requestJson("/api/extensions/gpm/activate", method: "POST", body: Data("{}".utf8))
    }

    public func startGoogleAuth() async throws -> StartGoogleAuthResponse {
        try await requestJson("/api/extensions/gpm/start-google-auth", method: "POST", body: Data("{}".utf8))
    }

    public func finishGoogleAuth() async throws -> GpmExtensionConfig {
        let resp: GpmExtensionResponse = try await requestJson("/api/extensions/gpm/finish-google-auth", method: "POST", body: Data("{}".utf8))
        return resp.gpm
    }

    public func getConnections() async throws -> ConnectionsResponse {
        try await requestJson("/api/connections", method: "GET")
    }

    public func startAgentSiteConnection(domain: String, url: String? = nil) async throws -> StartAgentConnectionResponse {
        var payload: [String: String] = ["domain": domain.trimmingCharacters(in: .whitespacesAndNewlines)]
        if let url, !url.isEmpty { payload["url"] = url }
        let body = try JSONSerialization.data(withJSONObject: payload)
        return try await requestJson("/api/connections/agent-start", method: "POST", body: body)
    }

    public func startSiteConnection(domain: String, url: String? = nil) async throws -> VaultApprovalRequest {
        var payload: [String: String] = ["domain": domain.trimmingCharacters(in: .whitespacesAndNewlines)]
        if let url, !url.isEmpty { payload["url"] = url }
        let body = try JSONSerialization.data(withJSONObject: payload)
        let resp: SingleApprovalResponse = try await requestJson("/api/connections/start", method: "POST", body: body)
        return resp.approval
    }

    public func disconnectSite(domain: String) async throws -> [ConnectedSiteRecord] {
        let encoded = domain.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? domain
        let resp: DisconnectSiteResponse = try await requestJson("/api/connections/\(encoded)", method: "DELETE")
        return resp.sites
    }

    public func startPunctualAuth() async throws -> VaultApprovalRequest {
        let resp: SingleApprovalResponse = try await requestJson("/api/vault/punctual/start", method: "POST", body: Data("{}".utf8))
        return resp.approval
    }

    public func getPendingVaultApprovals() async throws -> [VaultApprovalRequest] {
        let resp: VaultApprovalsResponse = try await requestJson("/api/vault/approvals", method: "GET")
        return resp.approvals
    }

    public func approveVaultWithGpm(id: String, email: String? = nil) async throws -> VaultApproveGpmOutcome {
        var dict: [String: String] = [:]
        if let email, !email.isEmpty { dict["email"] = email }
        let body = try JSONEncoder().encode(dict)
        let req = try makeRequest("/api/vault/approvals/\(id)/approve-gpm", method: "POST", body: body)
        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw HubClientError.serverError(0, tr("Réponse invalide", "Invalid response"))
        }
        if (200 ..< 300).contains(http.statusCode) {
            return VaultApproveGpmOutcome(ok: true, needsMobileAuth: false, error: nil)
        }
        if let decoded = try? JSONDecoder().decode(VaultApproveGpmOutcome.self, from: data) {
            return decoded
        }
        return VaultApproveGpmOutcome(ok: false, needsMobileAuth: http.statusCode == 409, error: tr("Erreur (\(http.statusCode))", "Error (\(http.statusCode))"))
    }

    public func fulfillVaultApproval(id: String, envelope: VaultFulfillRequest) async throws -> VaultFulfillResponse {
        let body = try JSONEncoder().encode(envelope)
        let req = try makeRequest("/api/vault/approvals/\(id)/fulfill", method: "POST", body: body)
        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw HubClientError.serverError(0, tr("Réponse invalide", "Invalid response"))
        }
        if let decoded = try? JSONDecoder().decode(VaultFulfillResponse.self, from: data) {
            return decoded
        }
        if (200 ..< 300).contains(http.statusCode) {
            return VaultFulfillResponse(ok: true, nextStep: "done", promptHint: nil, nextApproval: nil, error: nil)
        }
        return VaultFulfillResponse(ok: false, nextStep: "error", promptHint: nil, nextApproval: nil, error: tr("Erreur (\(http.statusCode))", "Error (\(http.statusCode))"))
    }

    public func checkVaultApprovalStatus(id: String) async throws -> VaultApprovalStatusResponse {
        try await requestJson("/api/vault/approvals/\(id)/status", method: "GET")
    }

    public func confirmPushApproval(id: String) async throws {
        try await requestEmpty("/api/vault/approvals/\(id)/confirm-push", method: "POST", body: Data("{}".utf8))
    }

    public func submitChoiceApproval(id: String, choiceId: String) async throws {
        let body = try JSONSerialization.data(withJSONObject: ["choiceId": choiceId])
        try await requestEmpty("/api/vault/approvals/\(id)/choose", method: "POST", body: body)
    }

    public func rejectVaultApproval(id: String) async throws {
        try await requestEmpty("/api/vault/approvals/\(id)/reject", method: "POST", body: Data("{}".utf8))
    }

    // MARK: - Agent-Agnostic Native Connectors

    public func getConnectors() async throws -> ConnectorsListResponse {
        try await requestJson("/api/connectors", method: "GET")
    }

    public func patchConnector(id: String, enabled: Bool? = nil, autonomy: String? = nil) async throws -> ConnectorMutationResponse {
        let encoded = id.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? id
        let body = try JSONEncoder().encode(ConnectorPatchRequest(enabled: enabled, autonomy: autonomy))
        return try await requestJson("/api/connectors/\(encoded)", method: "PATCH", body: body)
    }

    public func disconnectConnector(id: String) async throws -> ConnectorMutationResponse {
        let encoded = id.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? id
        return try await requestJson("/api/connectors/\(encoded)", method: "DELETE")
    }

    public func startGoogleConnectorOAuth(clientId: String? = nil, clientSecret: String? = nil) async throws -> GoogleOAuthStartResponse {
        let cleanId = clientId?.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanSecret = clientSecret?.trimmingCharacters(in: .whitespacesAndNewlines)
        let payload = GoogleOAuthStartRequest(
            clientId: (cleanId?.isEmpty ?? true) ? nil : cleanId,
            clientSecret: (cleanSecret?.isEmpty ?? true) ? nil : cleanSecret
        )
        let body = try JSONEncoder().encode(payload)
        return try await requestJson("/api/connectors/google/start", method: "POST", body: body)
    }

    public func exchangeGoogleConnectorOAuth(state: String, code: String) async throws -> ConnectorMutationResponse {
        let body = try JSONEncoder().encode(GoogleOAuthExchangeRequest(state: state, code: code))
        return try await requestJson("/api/connectors/google/exchange", method: "POST", body: body)
    }

    public func configureEmailImap(_ request: EmailImapConfigRequest) async throws -> ConnectorMutationResponse {
        let body = try JSONEncoder().encode(request)
        return try await requestJson("/api/connectors/email/configure", method: "POST", body: body)
    }

    public func addRemoteMcpConnector(_ request: AddRemoteMcpRequest) async throws -> ConnectorMutationResponse {
        let body = try JSONEncoder().encode(request)
        return try await requestJson("/api/connectors/remote-mcp", method: "POST", body: body)
    }

    public func refreshRemoteMcpConnector(id: String) async throws -> ConnectorMutationResponse {
        let encoded = encodePathSegment(id)
        return try await requestJson("/api/connectors/remote-mcp/\(encoded)/refresh", method: "POST", body: Data("{}".utf8))
    }

    public func startMcpOAuth(_ request: McpOAuthStartRequest) async throws -> McpOAuthStartResponse {
        let body = try JSONEncoder().encode(request)
        return try await requestJson("/api/connectors/mcp-oauth/start", method: "POST", body: body)
    }

    public func exchangeMcpOAuth(state: String, code: String) async throws -> ConnectorMutationResponse {
        let body = try JSONEncoder().encode(GoogleOAuthExchangeRequest(state: state, code: code))
        return try await requestJson("/api/connectors/mcp-oauth/exchange", method: "POST", body: body)
    }

    public func getGatewayOverview() async throws -> GatewayOverviewResponse {
        try await requestJson("/api/gateway/overview", method: "GET")
    }

    public func bridgeEngineMcp(engineId: String, mcpName: String) async throws -> GatewayActionResponse {
        let body = try JSONSerialization.data(withJSONObject: ["engineId": engineId, "mcpName": mcpName])
        return try await requestJson("/api/gateway/bridge-mcp", method: "POST", body: body)
    }

    public func removeBridgedStdio(id: String) async throws -> GatewayActionResponse {
        let encoded = encodePathSegment(id)
        return try await requestJson("/api/gateway/bridged-stdio/\(encoded)", method: "DELETE")
    }

    // MARK: - Artifacts & Files

    public func getArtifacts(threadId: String? = nil) async throws -> [ArtifactRecord] {
        let path: String
        if let threadId, !threadId.isEmpty {
            path = "/api/artifacts?threadId=\(encodeQueryValue(threadId))"
        } else {
            path = "/api/artifacts"
        }
        let resp: ArtifactsResponse = try await requestJson(path, method: "GET")
        return resp.artifacts
    }

    public func downloadArtifactData(id: String) async throws -> Data {
        let encoded = encodePathSegment(id)
        let req = try makeRequest("/api/artifacts/\(encoded)/download", method: "GET")
        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw HubClientError.serverError(0, tr("Réponse invalide", "Invalid response"))
        }
        if http.statusCode == 401 {
            throw HubClientError.unauthorized
        }
        guard (200 ..< 300).contains(http.statusCode) else {
            let text = String(data: data, encoding: .utf8) ?? ""
            throw HubClientError.serverError(http.statusCode, String(text.prefix(180)))
        }
        return data
    }

    public func deleteArtifact(id: String) async throws -> [ArtifactRecord] {
        let encoded = encodePathSegment(id)
        let resp: ArtifactMutationResponse = try await requestJson("/api/artifacts/\(encoded)", method: "DELETE")
        return resp.artifacts ?? []
    }

    // MARK: - Multi-ACP Engines

    public func getEngines() async throws -> EnginesResponse {
        try await requestJson("/api/engines", method: "GET")
    }

    public func setActiveEngine(id: String, force: Bool = false) async throws -> SetActiveEngineResponse {
        let body = try JSONEncoder().encode(SetActiveEngineRequest(id: id, force: force ? true : nil))
        let req = try makeRequest("/api/engines/active", method: "PATCH", body: body)
        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw HubClientError.serverError(0, tr("Réponse invalide", "Invalid response"))
        }
        if http.statusCode == 401 {
            throw HubClientError.unauthorized
        }
        if (200 ..< 300).contains(http.statusCode) || http.statusCode == 409 {
            if let decoded = try? JSONDecoder().decode(SetActiveEngineResponse.self, from: data) {
                return decoded
            }
            if http.statusCode == 409 {
                return SetActiveEngineResponse(
                    ok: false,
                    code: "AUTH_REQUIRED",
                    engineId: id,
                    error: tr("Connexion requise avant d'activer cette IA.", "Sign-in required before activating this AI.")
                )
            }
        }
        let text = String(data: data, encoding: .utf8) ?? ""
        throw HubClientError.serverError(http.statusCode, String(text.prefix(180)))
    }

    public func installEngine(id: String) async throws -> EngineMutationResponse {
        let encoded = encodePathSegment(id)
        return try await requestJson("/api/engines/\(encoded)/install", method: "POST", body: Data("{}".utf8))
    }

    public func saveEngineCredentials(id: String, apiKey: String, activate: Bool = true) async throws -> EngineMutationResponse {
        let encoded = encodePathSegment(id)
        let body = try JSONEncoder().encode(
            EngineCredentialsRequest(
                apiKey: apiKey.trimmingCharacters(in: .whitespacesAndNewlines),
                activate: activate
            )
        )
        return try await requestJson("/api/engines/\(encoded)/credentials", method: "POST", body: body)
    }

    public func deleteEngineCredentials(id: String) async throws -> EngineMutationResponse {
        let encoded = encodePathSegment(id)
        return try await requestJson("/api/engines/\(encoded)/credentials", method: "DELETE")
    }

    public func startEngineAuth(id: String, openInBrowser: Bool = false) async throws -> EngineAuthStartResponse {
        let encoded = encodePathSegment(id)
        let body = try JSONEncoder().encode(EngineAuthStartRequest(openInBrowser: openInBrowser))
        let req = try makeRequest("/api/engines/\(encoded)/auth/start", method: "POST", body: body)
        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw HubClientError.serverError(0, tr("Réponse invalide", "Invalid response"))
        }
        if http.statusCode == 401 {
            throw HubClientError.unauthorized
        }
        if let decoded = try? JSONDecoder().decode(EngineAuthStartResponse.self, from: data) {
            return decoded
        }
        let text = String(data: data, encoding: .utf8) ?? ""
        if (200 ..< 300).contains(http.statusCode) {
            throw HubClientError.serverError(http.statusCode, tr("Réponse OAuth invalide", "Invalid OAuth response"))
        }
        return EngineAuthStartResponse(
            ok: false,
            engineId: id,
            status: "failed",
            error: text.isEmpty ? tr("Erreur serveur (\(http.statusCode))", "Server error (\(http.statusCode))") : String(text.prefix(180))
        )
    }

    public func completeEngineAuth(
        id: String,
        sessionId: String,
        callbackUrlOrCode: String,
        activate: Bool = true
    ) async throws -> EngineAuthCompleteResponse {
        let encoded = encodePathSegment(id)
        let body = try JSONEncoder().encode(
            EngineAuthCompleteRequest(
                sessionId: sessionId,
                callbackUrlOrCode: callbackUrlOrCode.trimmingCharacters(in: .whitespacesAndNewlines),
                activate: activate
            )
        )
        let req = try makeRequest("/api/engines/\(encoded)/auth/complete", method: "POST", body: body)
        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw HubClientError.serverError(0, tr("Réponse invalide", "Invalid response"))
        }
        if http.statusCode == 401 {
            throw HubClientError.unauthorized
        }
        if let decoded = try? JSONDecoder().decode(EngineAuthCompleteResponse.self, from: data) {
            return decoded
        }
        let text = String(data: data, encoding: .utf8) ?? ""
        return EngineAuthCompleteResponse(
            ok: false,
            error: text.isEmpty ? tr("Erreur serveur (\(http.statusCode))", "Server error (\(http.statusCode))") : String(text.prefix(180))
        )
    }

    public func getEngineAuthStatus(id: String, sessionId: String) async throws -> EngineAuthStatusResponse {
        let encoded = encodePathSegment(id)
        let encodedSession = encodeQueryValue(sessionId)
        return try await requestJson("/api/engines/\(encoded)/auth/status?sessionId=\(encodedSession)", method: "GET")
    }

    public func cancelEngineAuth(id: String, sessionId: String? = nil) async throws {
        let encoded = encodePathSegment(id)
        let body = try JSONEncoder().encode(EngineAuthCancelRequest(sessionId: sessionId))
        try await requestEmpty("/api/engines/\(encoded)/auth/cancel", method: "POST", body: body)
    }

    // MARK: - Omnichannel External Channels

    public func getChannels() async throws -> [ExternalChannelView] {
        let resp: ChannelsListResponse = try await requestJson("/api/channels", method: "GET")
        return resp.channels
    }

    public func configureTelegramChannel(_ request: TelegramSetupRequest) async throws -> TelegramSetupResponse {
        let body = try JSONEncoder().encode(request)
        return try await requestJson("/api/channels/telegram", method: "POST", body: body)
    }

    public func regenerateTelegramPairingCode() async throws -> TelegramSetupResponse {
        try await requestJson("/api/channels/telegram/pairing-code", method: "POST", body: Data("{}".utf8))
    }

    public func addWebhookChannel(_ request: WebhookSetupRequest) async throws -> WebhookSetupResponse {
        let body = try JSONEncoder().encode(request)
        return try await requestJson("/api/channels/webhook", method: "POST", body: body)
    }

    public func updateChannel(
        id: String,
        enabled: Bool? = nil,
        forwardWatchers: Bool? = nil,
        forwardSentinel: Bool? = nil
    ) async throws -> ChannelMutationResponse {
        let encoded = encodePathSegment(id)
        let payload = ChannelPatchRequest(
            enabled: enabled,
            forwardWatchers: forwardWatchers,
            forwardSentinel: forwardSentinel
        )
        let body = try JSONEncoder().encode(payload)
        return try await requestJson("/api/channels/\(encoded)", method: "PATCH", body: body)
    }

    public func deleteChannel(id: String) async throws -> ChannelMutationResponse {
        let encoded = encodePathSegment(id)
        return try await requestJson("/api/channels/\(encoded)", method: "DELETE")
    }

    // MARK: - Memory, Profile, Sentinel Sessions & Activity Audit Trail

    public func getMemories(
        query: String? = nil,
        category: String? = nil,
        limit: Int = 200
    ) async throws -> [MemoryRecord] {
        var params = ["limit=\(limit)"]
        if let query, !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            params.append("q=\(encodeQueryValue(query.trimmingCharacters(in: .whitespacesAndNewlines)))")
        }
        if let category, !category.isEmpty, category != "all" {
            params.append("category=\(encodeQueryValue(category))")
        }
        let resp: MemoriesResponse = try await requestJson("/api/memories?\(params.joined(separator: "&"))", method: "GET")
        return resp.memories
    }

    public func addMemory(content: String, category: String = "fact") async throws -> [MemoryRecord] {
        let body = try JSONEncoder().encode(CreateMemoryRequest(content: content, category: category))
        let resp: MemoryMutationResponse = try await requestJson("/api/memories", method: "POST", body: body)
        return resp.memories
    }

    public func updateMemory(id: String, request: UpdateMemoryRequest) async throws -> MemoryMutationResponse {
        let encoded = encodePathSegment(id)
        let body = try JSONEncoder().encode(request)
        return try await requestJson("/api/memories/\(encoded)", method: "PATCH", body: body)
    }

    public func consolidateMemories() async throws -> ConsolidateMemoriesResponse {
        try await requestJson("/api/memories/consolidate", method: "POST", body: Data("{}".utf8))
    }

    public func exportMemories(format: String = "md") async throws -> Data {
        try await requestData("/api/memories/export?format=\(encodeQueryValue(format))", method: "GET")
    }

    public func getProfile() async throws -> UserProfile {
        let resp: ProfileResponse = try await requestJson("/api/profile", method: "GET")
        return resp.profile
    }

    public func updateProfile(_ request: UpdateProfileRequest) async throws -> UserProfile {
        let body = try JSONEncoder().encode(request)
        let resp: ProfileResponse = try await requestJson("/api/profile", method: "PATCH", body: body)
        return resp.profile
    }

    public func deleteMemory(id: String) async throws -> [MemoryRecord] {
        let encoded = encodePathSegment(id)
        let resp: MemoryMutationResponse = try await requestJson("/api/memories/\(encoded)", method: "DELETE")
        return resp.memories
    }

    public func getActivity(
        limit: Int = 100,
        category: String? = nil,
        status: String? = nil,
        query: String? = nil,
        threadId: String? = nil
    ) async throws -> [ActivityLogRecord] {
        var params = ["limit=\(limit)"]
        if let category, !category.isEmpty, category != "all" {
            params.append("category=\(encodeQueryValue(category))")
        }
        if let status, !status.isEmpty, status != "all" {
            params.append("status=\(encodeQueryValue(status))")
        }
        if let query, !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            params.append("q=\(encodeQueryValue(query.trimmingCharacters(in: .whitespacesAndNewlines)))")
        }
        if let threadId, !threadId.isEmpty {
            params.append("threadId=\(encodeQueryValue(threadId))")
        }
        let resp: ActivityLogResponse = try await requestJson("/api/activity?\(params.joined(separator: "&"))", method: "GET")
        return resp.items
    }

    public func exportActivity(format: String = "csv") async throws -> Data {
        try await requestData("/api/activity/export?format=\(encodeQueryValue(format))", method: "GET")
    }

    public func getSentinelSessions() async throws -> [SentinelSessionView] {
        let resp: SentinelSessionsResponse = try await requestJson("/api/sentinel/sessions", method: "GET")
        return resp.sessions
    }

    public func revokeSentinelSession(connectorId: String) async throws -> [SentinelSessionView] {
        let encoded = encodePathSegment(connectorId)
        let resp: SentinelSessionsResponse = try await requestJson("/api/sentinel/sessions/\(encoded)", method: "DELETE")
        return resp.sessions
    }

    public func startWebSocket() {
        shouldRunWs = true
        connectWs()
    }

    public func restartWebSocket() {
        wsTask?.cancel(with: .goingAway, reason: nil)
        receiveTask?.cancel()
        backoffSeconds = 1.0
        if shouldRunWs {
            connectWs()
        }
    }

    public func stopWebSocket() {
        shouldRunWs = false
        receiveTask?.cancel()
        wsTask?.cancel(with: .normalClosure, reason: nil)
        wsTask = nil
        onWsStateChanged?(.disconnected)
    }

    private func connectWs() {
        guard shouldRunWs,
              let url = HubUrlHelper.deriveWsUrl(serverUrl: config.serverUrl, token: config.authToken) else {
            onWsStateChanged?(.disconnected)
            return
        }

        onWsStateChanged?(.connecting)
        var req = URLRequest(url: url)
        let cleanToken = config.authToken.trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleanToken.isEmpty {
            req.setValue("Bearer \(cleanToken)", forHTTPHeaderField: "Authorization")
        }

        let task = session.webSocketTask(with: req)
        wsTask = task
        task.resume()

        receiveTask?.cancel()
        receiveTask = Task { [weak self] in
            guard let self else { return }
            self.backoffSeconds = 1.0
            self.onWsStateChanged?(.connected)

            while !Task.isCancelled {
                do {
                    let message = try await task.receive()
                    switch message {
                    case let .string(text):
                        if let event = WsEvent.parse(from: text) {
                            self.onWsEvent?(event)
                        }
                    case let .data(data):
                        if let text = String(data: data, encoding: .utf8),
                           let event = WsEvent.parse(from: text) {
                            self.onWsEvent?(event)
                        }
                    @unknown default:
                        break
                    }
                } catch {
                    break
                }
            }

            if !Task.isCancelled && self.shouldRunWs {
                self.onWsStateChanged?(.disconnected)
                let delay = self.backoffSeconds
                self.backoffSeconds = min(self.backoffSeconds * 2.0, 15.0)
                try? await Task.sleep(for: .seconds(delay))
                if !Task.isCancelled && self.shouldRunWs {
                    self.connectWs()
                }
            }
        }
    }

    private func encodePathSegment(_ value: String) -> String {
        value.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? value
    }

    private func encodeQueryValue(_ value: String) -> String {
        let allowed = CharacterSet.urlQueryAllowed.subtracting(CharacterSet(charactersIn: "&=+"))
        return value.addingPercentEncoding(withAllowedCharacters: allowed) ?? value
    }

    private func makeRequest(_ path: String, method: String, body: Data? = nil) throws -> URLRequest {
        let base = HubUrlHelper.normalizeBaseUrl(config.serverUrl)
        guard let url = URL(string: "\(base)\(path)") else {
            throw HubClientError.invalidUrl
        }
        var req = URLRequest(url: url)
        req.httpMethod = method
        let cleanToken = config.authToken.trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleanToken.isEmpty {
            req.setValue("Bearer \(cleanToken)", forHTTPHeaderField: "Authorization")
        }
        if let body {
            req.httpBody = body
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        return req
    }

    private func requestJson<T: Decodable>(_ path: String, method: String, body: Data? = nil) async throws -> T {
        let req = try makeRequest(path, method: method, body: body)
        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw HubClientError.serverError(0, tr("Réponse invalide", "Invalid response"))
        }
        if http.statusCode == 401 {
            throw HubClientError.unauthorized
        }
        guard (200 ..< 300).contains(http.statusCode) else {
            let text = String(data: data, encoding: .utf8) ?? ""
            throw HubClientError.serverError(http.statusCode, String(text.prefix(180)))
        }
        return try JSONDecoder().decode(T.self, from: data)
    }

    private func requestData(_ path: String, method: String, body: Data? = nil) async throws -> Data {
        let req = try makeRequest(path, method: method, body: body)
        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw HubClientError.serverError(0, tr("Réponse invalide", "Invalid response"))
        }
        if http.statusCode == 401 {
            throw HubClientError.unauthorized
        }
        guard (200 ..< 300).contains(http.statusCode) else {
            let text = String(data: data, encoding: .utf8) ?? ""
            throw HubClientError.serverError(http.statusCode, String(text.prefix(180)))
        }
        return data
    }

    private func requestEmpty(_ path: String, method: String, body: Data? = nil) async throws {
        let req = try makeRequest(path, method: method, body: body)
        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw HubClientError.serverError(0, tr("Réponse invalide", "Invalid response"))
        }
        if http.statusCode == 401 {
            throw HubClientError.unauthorized
        }
        guard (200 ..< 300).contains(http.statusCode) else {
            let text = String(data: data, encoding: .utf8) ?? ""
            throw HubClientError.serverError(http.statusCode, String(text.prefix(180)))
        }
    }
}
