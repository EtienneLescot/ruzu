import Foundation
import Observation
import PhotosUI
import SwiftUI
import UIKit

@MainActor
@Observable
public final class DotViewModel {
    public var config: HubConfig
    public var wsState: WsConnectionState = .disconnected
    public var health: HealthResponse?
    public var messages: [ChatMessage] = []
    public var streamingRunId: String?
    public var streamingText = ""
    public var streamingThought = ""
    public var streamingTools: [ToolEventRecord] = []
    public var pendingImages: [ImageAttachment] = []
    public var browserTabs: [BrowserTab] = []
    public var routines: [RoutineRecord] = []
    public var memories: [MemoryRecord] = []
    public var activityLog: [ActivityLogRecord] = []
    public var gpmConfig = GpmExtensionConfig()
    public var connectedSites: [ConnectedSiteRecord] = []
    public var activeConnectionTab: ActiveTabInfo?
    public var connectors: [ConnectorView] = []
    public var emailPresets: [EmailPreset] = []
    public var isBusyConnector = false
    public var isSending = false
    public var isLiveBrowserOpen = false
    public var isGoogleSignInFlow = false
    public var isExtensionsOpen = false
    public var isMemoryActivityOpen = false
    public var isRoutinesOpen = false
    public var isSettingsOpen = false
    public var activeVaultApproval: VaultApprovalRequest?
    public var approvalStep: String = "credentials"
    public var approvalPromptHint: String?
    public var mobileWebLoginApproval: VaultApprovalRequest?
    public var approvalFeedbackMessage: String?
    public var isFulfillingApproval = false
    public var isConnectingGoogle = false
    public var isPairing = false
    public var isQrScannerOpen = false
    public var onboardingStatus: String?
    public var extensionStatusMessage: String?
    public var settingsTestStatus: String?
    public var errorMessage: String?

    private let store = KeychainStore()
    public let client: HubClient

    public init() {
        let loaded = KeychainStore().load()
        self.config = loaded
        self.client = HubClient(config: loaded)

        client.onWsStateChanged = { [weak self] state in
            Task { @MainActor [weak self] in
                self?.wsState = state
                if state == .connected {
                    await self?.refreshHealthAndMessages()
                    await self?.refreshGpmExtension()
                    await self?.refreshConnectors()
                }
            }
        }
        client.onWsEvent = { [weak self] event in
            Task { @MainActor [weak self] in
                self?.handle(event)
            }
        }
        if loaded.isDemoMode {
            applyDemoSeed()
        } else if loaded.isConfigured {
            client.startWebSocket()
            Task { await refreshAll() }
        }
    }

    public func refreshAll() async {
        guard config.isConfigured && !config.isDemoMode else { return }
        await refreshHealthAndMessages()
        await refreshBrowserTabs()
        await refreshRoutines()
        await refreshGpmExtension()
        await refreshConnections()
        await refreshConnectors()
        await refreshMemories()
        await refreshActivity()
        await refreshPendingVaultApprovals()
    }

    public func refreshMemories() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let list = try? await client.getMemories() {
            memories = list
        }
    }

    public func addMemory(content: String, category: String = "fact") async {
        let clean = content.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return }
        if config.isDemoMode {
            let now = Int64(Date().timeIntervalSince1970 * 1000)
            memories.insert(MemoryRecord(id: "demo_mem_\(now)", category: category, content: clean, source: "user", createdAt: now, updatedAt: now), at: 0)
            return
        }
        do {
            memories = try await client.addMemory(content: clean, category: category)
            await refreshActivity()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func deleteMemory(id: String) async {
        if config.isDemoMode {
            memories.removeAll { $0.id == id }
            return
        }
        do {
            memories = try await client.deleteMemory(id: id)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func refreshActivity() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let items = try? await client.getActivity(limit: 80) {
            activityLog = items
        }
    }

    public func refreshConnectors() async {
        guard !config.isDemoMode else { return }
        if let resp = try? await client.getConnectors() {
            connectors = resp.connectors
            emailPresets = resp.emailPresets
        }
    }

    public func startGoogleConnector(clientId: String? = nil, clientSecret: String? = nil) async {
        if config.isDemoMode {
            connectors = connectors.map { c in
                guard c.id == "google_workspace" else { return c }
                var copy = c
                copy.connected = true
                copy.enabled = true
                copy.accountLabel = "demo@ruzu.me"
                copy.authMode = (clientId?.isEmpty == false) ? "byo" : "relay"
                return copy
            }
            extensionStatusMessage = "Google Workspace connecté (mode démo)."
            return
        }
        isBusyConnector = true
        extensionStatusMessage = nil
        defer { isBusyConnector = false }
        do {
            let resp = try await client.startGoogleConnectorOAuth(clientId: clientId, clientSecret: clientSecret)
            if let url = URL(string: resp.authUrl) {
                await UIApplication.shared.open(url)
            } else {
                extensionStatusMessage = "URL OAuth invalide."
            }
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    public func handleOAuthCallbackUrl(_ url: URL) async {
        let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []
        let map = Dictionary(uniqueKeysWithValues: items.compactMap { item -> (String, String)? in
            guard let v = item.value else { return nil }
            return (item.name, v)
        })
        let status = map["status"] ?? ""
        let code = map["code"] ?? ""
        let state = map["state"] ?? ""
        let oauthError = map["error"] ?? ""

        if status == "error" || !oauthError.isEmpty {
            isExtensionsOpen = true
            extensionStatusMessage = "Connexion Google annulée\(oauthError.isEmpty ? "" : " (\(oauthError))")."
            return
        }
        if status == "connected" {
            isExtensionsOpen = true
            extensionStatusMessage = "Google Workspace connecté directement sur ta VM."
            await refreshConnectors()
            return
        }
        if !code.isEmpty && !state.isEmpty {
            isBusyConnector = true
            isExtensionsOpen = true
            extensionStatusMessage = "Finalisation sécurisée sur ta VM…"
            defer { isBusyConnector = false }
            do {
                let resp = try await client.exchangeGoogleConnectorOAuth(state: state, code: code)
                if let list = resp.connectors { connectors = list }
                extensionStatusMessage = "Google Workspace connecté · jetons chiffrés sur ta VM."
            } catch {
                extensionStatusMessage = error.localizedDescription
            }
        }
    }

    public func configureEmailImap(_ request: EmailImapConfigRequest) async {
        if config.isDemoMode {
            connectors = connectors.map { c in
                guard c.id == "email_imap" else { return c }
                var copy = c
                copy.connected = true
                copy.enabled = true
                copy.accountLabel = request.email
                return copy
            }
            extensionStatusMessage = "Boîte \(request.email) connectée (mode démo)."
            return
        }
        isBusyConnector = true
        extensionStatusMessage = "Vérification IMAP/SMTP sur ta VM…"
        defer { isBusyConnector = false }
        do {
            let resp = try await client.configureEmailImap(request)
            if let list = resp.connectors { connectors = list }
            extensionStatusMessage = "Boîte email connectée et chiffrée sur ta VM."
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    public func updateConnector(id: String, enabled: Bool? = nil, autonomy: String? = nil) async {
        if config.isDemoMode {
            connectors = connectors.map { c in
                guard c.id == id else { return c }
                var copy = c
                if let enabled { copy.enabled = enabled }
                if let autonomy { copy.autonomy = autonomy }
                return copy
            }
            return
        }
        do {
            let resp = try await client.patchConnector(id: id, enabled: enabled, autonomy: autonomy)
            if let list = resp.connectors { connectors = list }
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    public func disconnectConnector(id: String) async {
        if config.isDemoMode {
            connectors = connectors.map { c in
                guard c.id == id else { return c }
                var copy = c
                copy.connected = (id == "web_fetch")
                copy.enabled = false
                if id != "web_fetch" { copy.accountLabel = nil }
                return copy
            }
            extensionStatusMessage = "Connecteur déconnecté (démo)."
            return
        }
        do {
            let resp = try await client.disconnectConnector(id: id)
            if let list = resp.connectors { connectors = list }
            extensionStatusMessage = "Connecteur déconnecté et jetons purgés."
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    public func refreshConnections() async {
        guard !config.isDemoMode && !config.serverUrl.isEmpty else { return }
        if let resp = try? await client.getConnections() {
            connectedSites = resp.sites
            activeConnectionTab = resp.activeTab
        }
    }

    public func connectSite(domain: String, url: String? = nil) async {
        isExtensionsOpen = false
        extensionStatusMessage = nil
        do {
            _ = try await client.startAgentSiteConnection(domain: domain, url: url)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func stepForApprovalKind(_ kind: String) -> String {
        switch kind {
        case "choice": return "choice"
        case "otp": return "2fa_code"
        case "push": return "2fa_push"
        default: return "credentials"
        }
    }

    public func submitChoice(_ approval: VaultApprovalRequest, choiceId: String) async {
        if config.isDemoMode {
            let label = approval.choices?.first(where: { $0.id == choiceId })?.label ?? choiceId
            let isSentinel = approval.domain == "sentinel" || !(approval.previewFields ?? []).isEmpty
            let now = Int64(Date().timeIntervalSince1970 * 1000)
            let replyText: String
            if isSentinel && choiceId == "draft" {
                replyText = "Brouillon enregistré (démo) dans Gmail pour **alex@exemple.fr** · *« Point projet de demain »*. Aucun email n'a été envoyé."
            } else if isSentinel {
                replyText = "Email envoyé (démo) à **alex@exemple.fr** · *« Point projet de demain »* après validation Sentinel."
            } else {
                replyText = "C'est fait (démo) : méthode **« \(label) »** sélectionnée pour **\(approval.domain)**. Sur ta propre VM Ruzu, je finalise ensuite la connexion et la 2FA automatiquement."
            }
            let reply = ChatMessage(
                id: now,
                threadId: "main",
                role: "assistant",
                text: replyText,
                images: [],
                toolEvents: [],
                browserUrl: nil,
                takeoverRequested: false,
                createdAt: now
            )
            if isSentinel {
                activityLog.insert(
                    ActivityLogRecord(
                        id: now,
                        category: "sentinel",
                        toolName: "gmail_send",
                        title: choiceId == "draft" ? "Enregistré en brouillon Gmail" : "Email envoyé via Gmail",
                        detail: "alex@exemple.fr · Point projet de demain",
                        status: choiceId == "draft" ? "draft" : "approved",
                        createdAt: now
                    ),
                    at: 0
                )
            }
            activeVaultApproval = nil
            approvalStep = "credentials"
            approvalPromptHint = nil
            isSending = false
            messages.append(reply)
            return
        }
        isFulfillingApproval = true
        approvalFeedbackMessage = nil
        defer { isFulfillingApproval = false }
        do {
            try await client.submitChoiceApproval(id: approval.id, choiceId: choiceId)
            activeVaultApproval = nil
            approvalStep = "credentials"
            approvalPromptHint = nil
        } catch {
            approvalFeedbackMessage = error.localizedDescription
        }
    }

    public func confirmPushApproval(_ approval: VaultApprovalRequest) async {
        isFulfillingApproval = true
        approvalFeedbackMessage = nil
        defer { isFulfillingApproval = false }
        do {
            try await client.confirmPushApproval(id: approval.id)
            activeVaultApproval = nil
            approvalStep = "credentials"
            approvalPromptHint = nil
            await refreshBrowserTabs()
            await refreshConnections()
        } catch {
            approvalFeedbackMessage = error.localizedDescription
        }
    }

    public func disconnectSite(domain: String) async {
        if config.isDemoMode {
            connectedSites.removeAll { $0.domain == domain }
            extensionStatusMessage = "\(domain) déconnecté (démo)."
            return
        }
        do {
            connectedSites = try await client.disconnectSite(domain: domain)
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    public func refreshGpmExtension() async {
        if let cfg = try? await client.getGpmExtension() {
            gpmConfig = cfg
        }
    }

    public func updateGpmExtension(_ patch: GpmExtensionPatch) async {
        do {
            gpmConfig = try await client.updateGpmExtension(patch)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func setGpmAuthorized(_ enabled: Bool) async {
        await updateGpmExtension(GpmExtensionPatch(enabled: enabled))
    }

    public func activateGooglePasswordManager() async {
        isConnectingGoogle = true
        extensionStatusMessage = nil
        defer { isConnectingGoogle = false }
        do {
            let resp = try await client.activateGpmExtension()
            gpmConfig = resp.gpm
            if resp.mode != "authorized" {
                isExtensionsOpen = false
            }
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    public func connectGoogleWithNativeAuth(email: String, password: String) async {
        let cleanEmail = email.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanEmail.isEmpty else { return }
        isConnectingGoogle = true
        extensionStatusMessage = "Connexion à Google en cours…"
        defer { isConnectingGoogle = false }

        do {
            let started = try await client.startGoogleAuth()
            let envelope = try VaultCrypto.sealForHub(
                hubPublicKeyRawB64: started.approval.hubPublicKeyRawB64,
                approvalId: started.approval.id,
                approvedDomain: started.approval.domain,
                secret: VaultSecretPayload(username: cleanEmail, password: password, totpSecret: nil)
            )
            try await client.fulfillVaultApproval(id: started.approval.id, envelope: envelope)
            gpmConfig = (try? await client.getGpmExtension()) ?? gpmConfig
            isExtensionsOpen = false
            isLiveBrowserOpen = true
            isGoogleSignInFlow = true
            extensionStatusMessage = nil
        } catch {
            _ = try? await client.finishGoogleAuth()
            isGoogleSignInFlow = false
            extensionStatusMessage = error.localizedDescription
        }
    }

    public func openGoogleSignInInLiveBrowser() async {
        _ = try? await client.startGoogleAuth()
        isExtensionsOpen = false
        isLiveBrowserOpen = true
        isGoogleSignInFlow = true
    }

    public func finishGoogleSignIn() async {
        isLiveBrowserOpen = false
        isGoogleSignInFlow = false
        if let cfg = try? await client.finishGoogleAuth() {
            gpmConfig = cfg
        } else {
            await refreshGpmExtension()
        }
        await refreshBrowserTabs()
    }

    public func startPunctualAuthOnActiveTab() async {
        do {
            let approval = try await client.startPunctualAuth()
            isExtensionsOpen = false
            activeVaultApproval = nil
            mobileWebLoginApproval = approval
            approvalFeedbackMessage = nil
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    public func openMobileWebLogin(_ approval: VaultApprovalRequest) {
        activeVaultApproval = nil
        mobileWebLoginApproval = approval
        approvalFeedbackMessage = nil
    }

    public func fulfillApprovalWithMobileSession(
        _ approval: VaultApprovalRequest,
        session: CapturedMobileSession
    ) async {
        isFulfillingApproval = true
        approvalFeedbackMessage = nil
        defer { isFulfillingApproval = false }
        do {
            let envelope = try VaultCrypto.sealForHub(
                hubPublicKeyRawB64: approval.hubPublicKeyRawB64,
                approvalId: approval.id,
                approvedDomain: approval.domain,
                secret: VaultSecretPayload(
                    username: "",
                    password: "",
                    mode: "session",
                    sessionUrl: session.sessionUrl,
                    cookies: session.cookies,
                    localStorage: session.localStorage.isEmpty ? nil : session.localStorage,
                    sessionStorage: session.sessionStorage.isEmpty ? nil : session.sessionStorage
                )
            )
            try await client.fulfillVaultApproval(id: approval.id, envelope: envelope)
            activeVaultApproval = nil
            mobileWebLoginApproval = nil
            await refreshBrowserTabs()
            await refreshConnections()
        } catch {
            approvalFeedbackMessage = error.localizedDescription
        }
    }

    public func refreshPendingVaultApprovals() async {
        if let list = try? await client.getPendingVaultApprovals(),
           activeVaultApproval == nil,
           let first = list.first {
            let step = stepForApprovalKind(first.kind)
            activeVaultApproval = first
            approvalStep = step
            approvalPromptHint = first.promptHint ?? (step != "credentials" ? first.reason : nil)
            if step == "2fa_push" {
                Task { await pollPushApproval(id: first.id) }
            }
        }
    }

    public func approveVaultWithGpm(_ approval: VaultApprovalRequest, email: String? = nil) async {
        isFulfillingApproval = true
        approvalFeedbackMessage = nil
        defer { isFulfillingApproval = false }
        do {
            let outcome = try await client.approveVaultWithGpm(id: approval.id, email: email)
            if outcome.ok {
                activeVaultApproval = nil
            } else {
                approvalFeedbackMessage = outcome.error ?? "Aucun mot de passe trouvé dans Google PM. Utilise le formulaire natif ci-dessous."
            }
        } catch {
            approvalFeedbackMessage = error.localizedDescription
        }
    }

    public func fulfillApprovalWithNativeAuth(
        _ approval: VaultApprovalRequest,
        username: String,
        password: String
    ) async {
        isFulfillingApproval = true
        approvalFeedbackMessage = nil
        defer { isFulfillingApproval = false }
        do {
            let envelope = try VaultCrypto.sealForHub(
                hubPublicKeyRawB64: approval.hubPublicKeyRawB64,
                approvalId: approval.id,
                approvedDomain: approval.domain,
                secret: VaultSecretPayload(username: username.trimmingCharacters(in: .whitespacesAndNewlines), password: password, totpSecret: nil)
            )
            let resp = try await client.fulfillVaultApproval(id: approval.id, envelope: envelope)
            handleFulfillOutcome(approval, resp: resp, fallbackStep: "credentials")
        } catch {
            approvalFeedbackMessage = error.localizedDescription
        }
    }

    public func submit2faCode(_ approval: VaultApprovalRequest, code: String) async {
        let clean = code.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return }
        isFulfillingApproval = true
        approvalFeedbackMessage = nil
        defer { isFulfillingApproval = false }
        do {
            let envelope = try VaultCrypto.sealForHub(
                hubPublicKeyRawB64: approval.hubPublicKeyRawB64,
                approvalId: approval.id,
                approvedDomain: approval.domain,
                secret: VaultSecretPayload(username: "", password: "", mode: "otp", otpCode: clean)
            )
            let resp = try await client.fulfillVaultApproval(id: approval.id, envelope: envelope)
            handleFulfillOutcome(approval, resp: resp, fallbackStep: "2fa_code")
        } catch {
            approvalFeedbackMessage = error.localizedDescription
        }
    }

    private func handleFulfillOutcome(_ current: VaultApprovalRequest, resp: VaultFulfillResponse, fallbackStep: String) {
        switch resp.nextStep ?? (resp.ok ? "done" : "error") {
        case "2fa_code":
            activeVaultApproval = resp.nextApproval ?? current
            approvalStep = "2fa_code"
            approvalPromptHint = resp.promptHint
            approvalFeedbackMessage = nil
        case "2fa_push":
            let nextAppr = resp.nextApproval ?? current
            activeVaultApproval = nextAppr
            approvalStep = "2fa_push"
            approvalPromptHint = resp.promptHint
            approvalFeedbackMessage = nil
            Task { await pollPushApproval(id: nextAppr.id) }
        case "captcha":
            activeVaultApproval = resp.nextApproval ?? current
            approvalStep = "captcha"
            approvalPromptHint = resp.promptHint
            approvalFeedbackMessage = resp.error
        case "error":
            activeVaultApproval = resp.nextApproval ?? current
            approvalStep = fallbackStep
            approvalFeedbackMessage = resp.error ?? resp.promptHint ?? "Identifiants refusés."
        default:
            activeVaultApproval = nil
            approvalStep = "credentials"
            approvalPromptHint = nil
            approvalFeedbackMessage = nil
            Task {
                await refreshBrowserTabs()
                await refreshConnections()
            }
        }
    }

    private func pollPushApproval(id: String) async {
        for _ in 0..<90 {
            try? await Task.sleep(nanoseconds: 2_000_000_000)
            guard activeVaultApproval?.id == id else { return }
            guard let st = try? await client.checkVaultApprovalStatus(id: id) else { continue }
            if st.nextStep == "done" {
                activeVaultApproval = nil
                approvalStep = "credentials"
                approvalPromptHint = nil
                await refreshBrowserTabs()
                await refreshConnections()
                return
            } else if st.nextStep == "2fa_code" || st.nextStep == "captcha" {
                approvalStep = st.nextStep ?? "2fa_code"
                approvalPromptHint = st.promptHint
                return
            }
        }
    }

    public func openBrowserFallbackForApproval(_ approval: VaultApprovalRequest) async {
        activeVaultApproval = nil
        approvalStep = "credentials"
        approvalPromptHint = nil
        isLiveBrowserOpen = true
        try? await client.rejectVaultApproval(id: approval.id)
    }

    public func rejectVaultRequest(_ approval: VaultApprovalRequest) async {
        activeVaultApproval = nil
        mobileWebLoginApproval = nil
        approvalFeedbackMessage = nil
        try? await client.rejectVaultApproval(id: approval.id)
    }

    public func refreshHealthAndMessages() async {
        do {
            health = try await client.getHealth()
            messages = try await client.getMessages()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func refreshBrowserTabs() async {
        if let tabs = try? await client.getBrowserTabs() {
            browserTabs = tabs
        }
    }

    public func refreshRoutines() async {
        if let list = try? await client.listRoutines() {
            routines = list
        }
    }

    public func sendMessage(_ rawText: String) async {
        let text = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        let images = pendingImages
        guard !text.isEmpty || !images.isEmpty else { return }

        if config.isDemoMode {
            await handleDemoMessage(text)
            return
        }

        pendingImages = []
        isSending = true
        errorMessage = nil

        do {
            let resp = try await client.sendMessage(
                text: text.isEmpty ? "(Image envoyée)" : text,
                images: images
            )
            appendUnique(resp.userMessage)
            appendUnique(resp.assistantMessage)
            isSending = false
            resetStreaming()
            await refreshBrowserTabs()
        } catch {
            isSending = false
            errorMessage = error.localizedDescription
        }
    }

    public func cancelCurrentRun() async {
        do {
            try await client.cancelRun()
            isSending = false
            resetStreaming()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func notifyTakeoverDone() async {
        isLiveBrowserOpen = false
        isSending = true
        errorMessage = nil
        do {
            let resp = try await client.notifyTakeoverDone()
            appendUnique(resp.userMessage)
            appendUnique(resp.assistantMessage)
            isSending = false
            await refreshBrowserTabs()
        } catch {
            isSending = false
            errorMessage = error.localizedDescription
        }
    }

    public func loadPickedPhotos(_ items: [PhotosPickerItem]) async {
        for item in items {
            guard let data = try? await item.loadTransferable(type: Data.self),
                  let image = UIImage(data: data),
                  let jpeg = compressJpeg(image, maxDimension: 1280) else {
                continue
            }
            pendingImages.append(ImageAttachment(data: jpeg.base64EncodedString(), mimeType: "image/jpeg"))
        }
    }

    public func saveSettings(serverUrl: String, authToken: String) {
        let trimmed = serverUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.lowercased().hasPrefix("ruzu://") {
            Task { await pairFromQrPayload(trimmed) }
            return
        }
        store.save(serverUrl: trimmed, authToken: authToken)
        let saved = store.load()
        config = saved
        client.config = saved
        isSettingsOpen = false
        settingsTestStatus = nil
        onboardingStatus = nil
        client.startWebSocket()
        client.restartWebSocket()
        Task { await refreshAll() }
    }

    public func pairFromQrPayload(_ rawPayload: String) async {
        guard let parsed = PairingUriParser.parse(rawPayload) else {
            isPairing = false
            onboardingStatus = "QR code non reconnu. Scanne le QR affiché par ta VM Ruzu."
            return
        }
        isPairing = true
        onboardingStatus = "Couplage sécurisé avec \(parsed.serverUrl)…"
        do {
            let resp = try await client.exchangePairing(
                serverUrl: parsed.serverUrl,
                bootstrapToken: parsed.bootstrapToken,
                deviceName: UIDevice.current.name
            )
            store.save(
                serverUrl: parsed.serverUrl,
                authToken: resp.deviceToken,
                deviceId: resp.deviceId,
                pushE2eKey: resp.pushE2eKey
            )
            let saved = store.load()
            config = saved
            client.config = saved
            isPairing = false
            isSettingsOpen = false
            onboardingStatus = nil
            messages = []
            client.startWebSocket()
            client.restartWebSocket()
            await refreshAll()
        } catch {
            isPairing = false
            onboardingStatus = "Échec du couplage : \(error.localizedDescription)"
        }
    }

    public func connectManualVm(urlOrPairUri: String, authToken: String) async {
        let trimmed = urlOrPairUri.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            onboardingStatus = "URL de ta VM requise."
            return
        }
        if trimmed.lowercased().hasPrefix("ruzu://") {
            await pairFromQrPayload(trimmed)
            return
        }
        let normalized = HubUrlHelper.normalizeBaseUrl(trimmed)
        guard PairingUriParser.isValidVmUrl(normalized) else {
            onboardingStatus = "URL HTTPS invalide (ex. https://203-0-113-42.sslip.io)."
            return
        }
        isPairing = true
        onboardingStatus = "Vérification de ta VM…"
        let probe = HubClient(config: HubConfig(serverUrl: normalized, authToken: authToken.trimmingCharacters(in: .whitespacesAndNewlines), isConfigured: true))
        do {
            _ = try await probe.getHealth()
            _ = try await probe.getMessages()
            store.save(serverUrl: normalized, authToken: authToken)
            let saved = store.load()
            config = saved
            client.config = saved
            isPairing = false
            onboardingStatus = nil
            messages = []
            client.startWebSocket()
            client.restartWebSocket()
            await refreshAll()
        } catch {
            isPairing = false
            onboardingStatus = "Échec : \(error.localizedDescription)"
        }
    }

    public func enterDemoMode() {
        client.stopWebSocket()
        store.setDemoMode(true)
        var loaded = store.load()
        loaded.isDemoMode = true
        config = loaded
        client.config = loaded
        applyDemoSeed()
    }

    public func exitToOnboarding() {
        client.stopWebSocket()
        store.clearToOnboarding()
        let fresh = store.load()
        config = fresh
        client.config = fresh
        messages = []
        activeVaultApproval = nil
        isSettingsOpen = false
        onboardingStatus = nil
    }

    private func applyDemoSeed() {
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        wsState = .connected
        health = HealthResponse(ok: true, serverName: "Ruzu Démo", acpReady: true, browserReady: true, authMode: "demo", sessionId: nil, push: nil)
        gpmConfig = GpmExtensionConfig(enabled: true, googleConnected: true, passwordsSyncEnabled: true, accountHint: "demo@ruzu.me")
        connectedSites = [
            ConnectedSiteRecord(domain: "google.com", lastUrl: "https://accounts.google.com", connectedAt: now - 3_600_000),
            ConnectedSiteRecord(domain: "elevenlabs.io", lastUrl: "https://elevenlabs.io", connectedAt: now - 1_200_000)
        ]
        connectors = [
            ConnectorView(
                id: "google_workspace",
                kind: "google_workspace",
                displayName: "Google Workspace",
                description: "Gmail, Agenda, Drive, Docs et Sheets via API native.",
                connected: true,
                enabled: true,
                autonomy: "ask_before_write",
                accountLabel: "demo@ruzu.me",
                authMode: "byo",
                capabilities: ["Gmail", "Calendar", "Drive", "Docs", "Sheets"],
                toolsCount: 11,
                updatedAt: now
            ),
            ConnectorView(
                id: "email_imap",
                kind: "email_imap",
                displayName: "Email universel (IMAP / SMTP)",
                description: "Gmail, iCloud, Outlook, OVH Mail, Fastmail — zéro limite OAuth.",
                connected: false,
                enabled: false,
                autonomy: "ask_before_write",
                accountLabel: nil,
                authMode: "imap_smtp",
                capabilities: ["Recherche", "Lecture", "Brouillons", "Envoi SMTP"],
                toolsCount: 4,
                updatedAt: 0
            ),
            ConnectorView(
                id: "web_fetch",
                kind: "web_fetch",
                displayName: "Lecture Web rapide",
                description: "Lit articles, docs et JSON sans lancer Chrome (protégé anti-SSRF).",
                connected: true,
                enabled: true,
                autonomy: "autonomous",
                accountLabel: "Intégré · Zéro configuration",
                authMode: "none",
                capabilities: ["HTML → Texte", "JSON", "Anti-SSRF"],
                toolsCount: 1,
                updatedAt: now
            )
        ]
        emailPresets = [
            EmailPreset(id: "gmail", label: "Gmail (Mot de passe d'application)", imapHost: "imap.gmail.com", imapPort: 993, imapSecure: true, smtpHost: "smtp.gmail.com", smtpPort: 465, smtpSecure: true),
            EmailPreset(id: "icloud", label: "iCloud Mail", imapHost: "imap.mail.me.com", imapPort: 993, imapSecure: true, smtpHost: "smtp.mail.me.com", smtpPort: 587, smtpSecure: false),
            EmailPreset(id: "outlook", label: "Outlook / Office 365", imapHost: "outlook.office365.com", imapPort: 993, imapSecure: true, smtpHost: "smtp.office365.com", smtpPort: 587, smtpSecure: false),
            EmailPreset(id: "ovh", label: "OVHcloud Mail", imapHost: "ssl0.ovh.net", imapPort: 993, imapSecure: true, smtpHost: "ssl0.ovh.net", smtpPort: 465, smtpSecure: true),
            EmailPreset(id: "fastmail", label: "Fastmail", imapHost: "imap.fastmail.com", imapPort: 993, imapSecure: true, smtpHost: "smtp.fastmail.com", smtpPort: 465, smtpSecure: true)
        ]
        messages = [
            ChatMessage(
                id: 1,
                threadId: "main",
                role: "assistant",
                text: "Bienvenue dans la démo **Ruzu** (`ruzu.me`).\n\nTeste la validation **Sentinel**, la connexion sans exposer tes mots de passe, ta **Mémoire** et le **Journal d'activité** avec les raccourcis ci-dessous.",
                images: [],
                toolEvents: [],
                browserUrl: nil,
                takeoverRequested: false,
                createdAt: now
            )
        ]
        routines = [
            RoutineRecord(
                id: "demo_routine_1",
                name: "Brief matinal",
                cron: "0 8 * * 1-5",
                prompt: "Résume mes emails prioritaires et mes rendez-vous du jour.",
                enabled: true,
                lastRunAt: now - 7_200_000,
                lastStatus: "ok",
                createdAt: now - 86_400_000
            )
        ]
        memories = [
            MemoryRecord(
                id: "demo_mem_1",
                category: "preference",
                content: "Réponses concises en français, orientées action sur mobile.",
                source: "agent",
                createdAt: now - 172_800_000,
                updatedAt: now - 172_800_000
            ),
            MemoryRecord(
                id: "demo_mem_2",
                category: "instruction",
                content: "Toujours demander une validation Sentinel avant d'envoyer un email.",
                source: "user",
                createdAt: now - 86_400_000,
                updatedAt: now - 86_400_000
            )
        ]
        activityLog = [
            ActivityLogRecord(
                id: 102,
                category: "routine",
                toolName: "routine_run",
                title: "Routine · Brief matinal",
                detail: "3 emails prioritaires et 2 rendez-vous synthétisés.",
                status: "ok",
                createdAt: now - 7_200_000
            ),
            ActivityLogRecord(
                id: 101,
                category: "connector",
                toolName: "web_fetch",
                title: "Lecture web",
                detail: "https://ruzu.me",
                status: "ok",
                createdAt: now - 14_400_000
            )
        ]
    }

    private func handleDemoMessage(_ text: String) async {
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        messages.append(
            ChatMessage(id: now, threadId: "main", role: "user", text: text, images: [], toolEvents: [], browserUrl: nil, takeoverRequested: false, createdAt: now)
        )
        isSending = true
        try? await Task.sleep(for: .milliseconds(800))
        let lower = text.lowercased()
        if lower.contains("mail") || lower.contains("gmail") {
            isSending = false
            activeVaultApproval = VaultApprovalRequest(
                id: "demo-sentinel-\(now)",
                kind: "choice",
                domain: "sentinel",
                tabUrl: "",
                title: "Validation · Envoi d'email",
                reason: "Ruzu souhaite envoyer cet email via Gmail :",
                promptHint: "Ruzu souhaite envoyer cet email via Gmail :",
                matchCode: nil,
                digits: nil,
                choices: [
                    VaultChoiceOption(id: "approve", label: "Envoyer l'email", description: "Envoi immédiat via API Gmail", secondary: false),
                    VaultChoiceOption(id: "draft", label: "Enregistrer en brouillon", description: "Aucun envoi — tu pourras relire avant", secondary: false)
                ],
                previewFields: [
                    VaultPreviewField(label: "À", value: "alex@exemple.fr"),
                    VaultPreviewField(label: "Objet", value: "Point projet de demain"),
                    VaultPreviewField(label: "Aperçu", value: "Bonjour Alex, je te confirme notre appel demain à 10h. À très vite !")
                ],
                secondaryLabel: nil,
                allowCancel: true,
                suggestedEmail: nil,
                gpmEnabled: false,
                hubPublicKeySpkiB64: "",
                hubPublicKeyRawB64: "",
                createdAt: now,
                expiresAt: now + 300_000
            )
            approvalStep = "choice"
            approvalPromptHint = "Ruzu souhaite envoyer cet email via Gmail :"
        } else if lower.contains("connect") || lower.contains("eleven") || lower.contains("login") {
            isSending = false
            activeVaultApproval = VaultApprovalRequest(
                id: "demo-choice-\(now)",
                kind: "choice",
                domain: "elevenlabs.io",
                tabUrl: "https://elevenlabs.io/app/sign-in",
                title: "Connexion à ElevenLabs",
                reason: "Choisis ta méthode de connexion préférée :",
                promptHint: "Choisis ta méthode de connexion :",
                matchCode: nil,
                digits: nil,
                choices: [
                    VaultChoiceOption(id: "gpm", label: "Continuer avec Google Password Manager", description: "Remplissage automatique sécurisé", secondary: false),
                    VaultChoiceOption(id: "google_sso", label: "Se connecter avec Google (Google Sign-In)", description: "Compte Google connecté", secondary: true),
                    VaultChoiceOption(id: "manual", label: "Saisir mes identifiants", description: "Depuis ton iPhone", secondary: true)
                ],
                previewFields: nil,
                secondaryLabel: "Autres moyens de se connecter",
                allowCancel: true,
                suggestedEmail: nil,
                gpmEnabled: true,
                hubPublicKeySpkiB64: "",
                hubPublicKeyRawB64: "",
                createdAt: now,
                expiresAt: now + 300_000
            )
            approvalStep = "choice"
            approvalPromptHint = "Choisis ta méthode de connexion :"
        } else {
            isSending = false
            messages.append(
                ChatMessage(
                    id: now + 1,
                    threadId: "main",
                    role: "assistant",
                    text: "Reçu en mode démo ! Sur ta propre VM **Ruzu**, je pilote ton navigateur en autonomie.\n\nAppuie sur **Connecter ma VM →** en haut pour scanner ton QR code.",
                    images: [],
                    toolEvents: [],
                    browserUrl: nil,
                    takeoverRequested: false,
                    createdAt: now + 1
                )
            )
        }
    }

    public func testConnection(serverUrl: String, authToken: String) async {
        let trimmed = serverUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            settingsTestStatus = "URL de ta VM requise."
            return
        }
        settingsTestStatus = "Test en cours…"
        let probe = HubClient(
            config: HubConfig(
                serverUrl: HubUrlHelper.normalizeBaseUrl(trimmed),
                authToken: authToken.trimmingCharacters(in: .whitespacesAndNewlines)
            )
        )
        do {
            let h = try await probe.getHealth()
            _ = try await probe.getMessages()
            let acp = h.acpReady ? "ACP prêt" : "ACP…"
            let browser = h.browserReady ? "Chrome prêt" : "Chrome…"
            settingsTestStatus = "Connexion réussie · \(acp) · \(browser)"
        } catch {
            settingsTestStatus = "Échec : \(error.localizedDescription)"
        }
    }

    public func resetThread() async {
        if config.isDemoMode {
            messages = []
            isSettingsOpen = false
            return
        }
        do {
            try await client.resetThread()
            messages = []
            isSettingsOpen = false
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func createRoutine(name: String, cron: String, prompt: String) async {
        do {
            let created = try await client.createRoutine(name: name, cron: cron, prompt: prompt)
            routines.insert(created, at: 0)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func toggleRoutine(id: String, enabled: Bool) async {
        do {
            let updated = try await client.toggleRoutine(id: id, enabled: enabled)
            if let idx = routines.firstIndex(where: { $0.id == id }) {
                routines[idx] = updated
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func runRoutineNow(id: String) async {
        do {
            try await client.runRoutineNow(id: id)
            await refreshRoutines()
            await refreshHealthAndMessages()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func deleteRoutine(id: String) async {
        do {
            try await client.deleteRoutine(id: id)
            routines.removeAll { $0.id == id }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func registerApnsToken(_ token: String) async {
        try? await client.registerPushToken(token)
    }

    private func handle(_ event: WsEvent) {
        switch event {
        case let .ready(acpReady):
            health = HealthResponse(
                ok: true,
                acpReady: acpReady,
                browserReady: health?.browserReady ?? false,
                authMode: health?.authMode ?? "tailnet",
                sessionId: health?.sessionId,
                push: health?.push
            )
        case let .chatStart(runId, userMessage):
            if let userMessage { appendUnique(userMessage) }
            streamingRunId = runId
            streamingText = ""
            streamingThought = ""
            streamingTools = []
            isSending = true
        case let .chatDelta(runId, delta):
            streamingRunId = runId
            streamingText += delta
            isSending = true
        case let .chatThought(runId, delta):
            streamingRunId = runId
            streamingThought = String((streamingThought + delta).suffix(600))
        case let .chatTool(_, tool):
            if let idx = streamingTools.firstIndex(where: { $0.id == tool.id }) {
                streamingTools[idx] = tool
            } else {
                streamingTools.append(tool)
            }
        case let .chatDone(_, message):
            appendUnique(message)
            isSending = false
            resetStreaming()
            Task { await refreshBrowserTabs() }
        case let .chatError(_, error):
            isSending = false
            resetStreaming()
            errorMessage = error
        case let .routineDone(message, _):
            appendUnique(message)
            Task { await refreshRoutines() }
        case let .vaultApprovalRequested(approval):
            let step = stepForApprovalKind(approval.kind)
            activeVaultApproval = approval
            approvalStep = step
            approvalPromptHint = approval.promptHint ?? (step != "credentials" ? approval.reason : nil)
            approvalFeedbackMessage = nil
            isFulfillingApproval = false
            if step == "2fa_push" {
                Task { await pollPushApproval(id: approval.id) }
            }
        case let .vaultApprovalResolved(approvalId, _, _):
            if activeVaultApproval?.id == approvalId || mobileWebLoginApproval?.id == approvalId {
                if activeVaultApproval?.id == approvalId { activeVaultApproval = nil }
                if mobileWebLoginApproval?.id == approvalId { mobileWebLoginApproval = nil }
                approvalFeedbackMessage = nil
                isFulfillingApproval = false
            }
        case let .gpmExtensionUpdated(gpm):
            gpmConfig = gpm
            if isGoogleSignInFlow && gpm.googleConnected {
                isLiveBrowserOpen = false
                isGoogleSignInFlow = false
            }
        case let .connectionsUpdated(sites):
            connectedSites = sites
        case let .connectorsUpdated(list):
            connectors = list
        case let .memoriesUpdated(list):
            memories = list
        case let .routinesUpdated(list):
            routines = list
        case let .activityUpdated(items):
            activityLog = items
        case .threadReset:
            messages = []
            isSending = false
            resetStreaming()
        case .unknown:
            break
        }
    }

    private func appendUnique(_ message: ChatMessage) {
        if !messages.contains(where: { $0.id == message.id }) {
            messages.append(message)
        }
    }

    private func resetStreaming() {
        streamingRunId = nil
        streamingText = ""
        streamingThought = ""
        streamingTools = []
    }

    private func compressJpeg(_ image: UIImage, maxDimension: CGFloat) -> Data? {
        let size = image.size
        let scale = min(maxDimension / max(size.width, 1), maxDimension / max(size.height, 1), 1)
        let targetSize = CGSize(width: size.width * scale, height: size.height * scale)
        let renderer = UIGraphicsImageRenderer(size: targetSize)
        let resized = renderer.image { _ in
            image.draw(in: CGRect(origin: .zero, size: targetSize))
        }
        return resized.jpegData(compressionQuality: 0.82)
    }
}
