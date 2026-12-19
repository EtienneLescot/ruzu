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
    public var threads: [ThreadRecord] = []
    public var activeThreadId: String = "main"
    public var streamingRunId: String?
    public var streamingText = ""
    public var streamingThought = ""
    public var streamingTools: [ToolEventRecord] = []
    public var pendingImages: [ImageAttachment] = []
    public var browserTabs: [BrowserTab] = []
    public var routines: [RoutineRecord] = []
    public var routinePresets: [RoutinePreset] = []
    public var memories: [MemoryRecord] = []
    public var activityLog: [ActivityLogRecord] = []
    public var artifacts: [ArtifactRecord] = []
    public var engines: [AcpEngineInfo] = []
    public var activeEngineId: String = "agy"
    public var gpmConfig = GpmExtensionConfig()
    public var connectedSites: [ConnectedSiteRecord] = []
    public var activeConnectionTab: ActiveTabInfo?
    public var connectors: [ConnectorView] = []
    public var emailPresets: [EmailPreset] = []
    public var remoteMcpPresets: [RemoteMcpPreset] = []
    public var isBusyConnector = false
    public var isBusyEngine = false
    public var isDownloadingArtifactId: String?
    public var isSending = false
    public var isLiveBrowserOpen = false
    public var isGoogleSignInFlow = false
    public var isThreadsOpen = false
    public var isExtensionsOpen = false
    public var isMemoryActivityOpen = false
    public var memoryActivityInitialTab = 0
    public var isRoutinesOpen = false
    public var isSettingsOpen = false
    public var voiceAutoReadEnabled = false
    public var lastSpokenTriggerMessage: ChatMessage?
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
    private var demoMessagesByThread: [String: [ChatMessage]] = [:]
    public let client: HubClient

    public var activeThread: ThreadRecord? {
        threads.first(where: { $0.id == activeThreadId })
    }

    public var activeThreadTitle: String {
        activeThread?.title ?? "Fil principal"
    }

    public init() {
        let loaded = KeychainStore().load()
        self.config = loaded
        self.client = HubClient(config: loaded)

        client.onWsStateChanged = { [weak self] state in
            Task { @MainActor [weak self] in
                self?.wsState = state
                if state == .connected {
                    await self?.refreshHealthAndMessages()
                    await self?.refreshThreads()
                    await self?.refreshGpmExtension()
                    await self?.refreshConnectors()
                    await self?.refreshArtifacts()
                    await self?.refreshEngines()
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
        await refreshThreads()
        await refreshHealthAndMessages()
        await refreshBrowserTabs()
        await refreshRoutines()
        await refreshRoutinePresets()
        await refreshGpmExtension()
        await refreshConnections()
        await refreshConnectors()
        await refreshMemories()
        await refreshActivity()
        await refreshArtifacts()
        await refreshEngines()
        await refreshPendingVaultApprovals()
    }

    // MARK: - Multi-Thread & Autonomous Goals

    public func refreshThreads() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let list = try? await client.getThreads() {
            threads = list
            if !list.isEmpty && !list.contains(where: { $0.id == activeThreadId }) {
                activeThreadId = list.first?.id ?? "main"
            }
        }
    }

    public func selectThread(id: String) async {
        guard id != activeThreadId || messages.isEmpty else { return }
        activeThreadId = id
        isSending = false
        resetStreaming()
        if config.isDemoMode {
            messages = demoMessagesByThread[id] ?? []
            return
        }
        do {
            messages = try await client.getMessages(threadId: id)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func createThread(title: String, kind: String = "chat", goalSummary: String? = nil) async {
        let cleanTitle = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanTitle.isEmpty else { return }
        let cleanGoal = goalSummary?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if config.isDemoMode {
            let now = Int64(Date().timeIntervalSince1970 * 1000)
            let newId = "demo_thread_\(now)"
            let introText = kind == "goal"
                ? "Objectif **\(cleanTitle)** créé (démo).\(cleanGoal.isEmpty ? "" : "\n\nContexte : \(cleanGoal)")\n\nJe suis prêt à travailler dessus en autonomie."
                : "Nouveau fil **\(cleanTitle)** ouvert (démo). Comment puis-je t'aider ?"
            let introMsg = ChatMessage(
                id: now,
                threadId: newId,
                role: "assistant",
                text: introText,
                createdAt: now
            )
            let record = ThreadRecord(
                id: newId,
                title: cleanTitle,
                kind: kind,
                status: "active",
                goalSummary: cleanGoal,
                pinned: false,
                messageCount: 1,
                lastMessagePreview: String(introText.prefix(90)),
                createdAt: now,
                updatedAt: now
            )
            threads.insert(record, at: min(1, threads.count))
            demoMessagesByThread[newId] = [introMsg]
            activeThreadId = newId
            messages = [introMsg]
            return
        }
        do {
            let resp = try await client.createThread(title: cleanTitle, kind: kind, goalSummary: cleanGoal.isEmpty ? nil : cleanGoal)
            threads = resp.threads
            if let created = resp.thread {
                activeThreadId = created.id
                messages = (try? await client.getMessages(threadId: created.id)) ?? []
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func togglePinThread(id: String) async {
        guard let current = threads.first(where: { $0.id == id }) else { return }
        let nextPinned = !current.pinned
        if config.isDemoMode {
            threads = threads.map { t in
                guard t.id == id else { return t }
                var copy = t
                copy.pinned = nextPinned
                return copy
            }
            return
        }
        do {
            let resp = try await client.patchThread(id: id, patch: PatchThreadRequest(pinned: nextPinned))
            threads = resp.threads
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func deleteThread(id: String) async {
        if config.isDemoMode {
            if id == "main" {
                demoMessagesByThread["main"] = []
                if activeThreadId == "main" { messages = [] }
                updateDemoThreadMeta(threadId: "main")
            } else {
                threads.removeAll { $0.id == id }
                demoMessagesByThread.removeValue(forKey: id)
                if activeThreadId == id {
                    activeThreadId = "main"
                    messages = demoMessagesByThread["main"] ?? []
                }
            }
            return
        }
        do {
            let resp = try await client.deleteThread(id: id)
            threads = resp.threads
            if activeThreadId == id {
                activeThreadId = "main"
                messages = (try? await client.getMessages(threadId: "main")) ?? []
            }
        } catch {
            errorMessage = error.localizedDescription
        }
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
            if let mcpPresets = resp.remoteMcpPresets {
                remoteMcpPresets = mcpPresets
            }
        }
    }

    @discardableResult
    public func addRemoteMcpConnector(
        name: String,
        url: String,
        authToken: String? = nil,
        headerName: String? = nil,
        autonomy: String = "ask_before_write"
    ) async -> Bool {
        let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanUrl = url.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanToken = authToken?.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanName.isEmpty, !cleanUrl.isEmpty else {
            extensionStatusMessage = "Nom et URL HTTPS du serveur MCP requis."
            return false
        }

        if config.isDemoMode {
            let now = Int64(Date().timeIntervalSince1970 * 1000)
            let slug = cleanName.lowercased()
                .components(separatedBy: CharacterSet.alphanumerics.inverted)
                .filter { !$0.isEmpty }
                .joined(separator: "_")
            let id = "mcp_\(slug.isEmpty ? "\(now)" : slug)"
            let created = ConnectorView(
                id: id,
                kind: "remote_mcp",
                displayName: cleanName,
                description: "Serveur MCP distant · \(cleanUrl)",
                connected: true,
                enabled: true,
                autonomy: autonomy,
                accountLabel: cleanUrl,
                authMode: (cleanToken?.isEmpty ?? true) ? "none" : "bearer",
                remoteUrl: cleanUrl,
                capabilities: ["search", "read_page", "create_item"],
                toolsCount: 3,
                updatedAt: now
            )
            connectors.removeAll { $0.id == id }
            connectors.append(created)
            extensionStatusMessage = "Serveur MCP « \(cleanName) » connecté (mode démo · 3 outils découverts)."
            return true
        }

        isBusyConnector = true
        extensionStatusMessage = "Connexion au serveur MCP « \(cleanName) »…"
        defer { isBusyConnector = false }
        do {
            let req = AddRemoteMcpRequest(
                name: cleanName,
                url: cleanUrl,
                authToken: (cleanToken?.isEmpty ?? true) ? nil : cleanToken,
                headerName: headerName,
                autonomy: autonomy
            )
            let resp = try await client.addRemoteMcpConnector(req)
            if let list = resp.connectors { connectors = list }
            let count = resp.connector?.toolsCount ?? 0
            extensionStatusMessage = "Serveur MCP « \(cleanName) » connecté · \(count) outils découverts."
            return true
        } catch {
            extensionStatusMessage = error.localizedDescription
            return false
        }
    }

    public func refreshRemoteMcpConnector(id: String) async {
        if config.isDemoMode {
            extensionStatusMessage = "Outils MCP actualisés (mode démo)."
            return
        }
        isBusyConnector = true
        extensionStatusMessage = "Actualisation des outils MCP…"
        defer { isBusyConnector = false }
        do {
            let resp = try await client.refreshRemoteMcpConnector(id: id)
            if let list = resp.connectors { connectors = list }
            let count = resp.connector?.toolsCount ?? 0
            extensionStatusMessage = "Serveur MCP actualisé · \(count) outils disponibles."
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    // MARK: - Artifacts & Files

    public func refreshArtifacts(threadId: String? = nil) async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let list = try? await client.getArtifacts(threadId: threadId) {
            artifacts = list
        }
    }

    public func downloadArtifactToTempFile(_ artifact: ArtifactRecord) async -> URL? {
        isDownloadingArtifactId = artifact.id
        defer { isDownloadingArtifactId = nil }

        let safeName = Self.sanitizeFilename(artifact.filename, fallback: artifact.id)
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("ruzu-artifacts", isDirectory: true)
        do {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            let fileUrl = dir.appendingPathComponent(safeName)
            let data: Data
            if config.isDemoMode {
                data = demoArtifactData(for: artifact)
            } else {
                data = try await client.downloadArtifactData(id: artifact.id)
            }
            try data.write(to: fileUrl, options: .atomic)
            return fileUrl
        } catch {
            errorMessage = "Téléchargement impossible : \(error.localizedDescription)"
            return nil
        }
    }

    public func deleteArtifact(id: String) async {
        if config.isDemoMode {
            artifacts.removeAll { $0.id == id }
            return
        }
        do {
            artifacts = try await client.deleteArtifact(id: id)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    // MARK: - Multi-ACP Engines

    public func refreshEngines() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let resp = try? await client.getEngines() {
            activeEngineId = resp.active
            engines = resp.engines
        }
    }

    public func setActiveEngine(id: String) async {
        if config.isDemoMode {
            if let target = engines.first(where: { $0.id == id }), target.installed || id == "agy" {
                activeEngineId = id
                settingsTestStatus = "Moteur actif : \(target.name) (mode démo)"
            }
            return
        }
        isBusyEngine = true
        defer { isBusyEngine = false }
        do {
            let resp = try await client.setActiveEngine(id: id)
            activeEngineId = resp.active
            engines = resp.engines
            let label = engines.first(where: { $0.id == resp.active })?.name ?? resp.active
            settingsTestStatus = "Moteur ACP basculé sur \(label)."
        } catch {
            errorMessage = error.localizedDescription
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
            if connectors.first(where: { $0.id == id })?.kind == "remote_mcp" {
                connectors.removeAll { $0.id == id }
            } else {
                connectors = connectors.map { c in
                    guard c.id == id else { return c }
                    var copy = c
                    copy.connected = (id == "web_fetch")
                    copy.enabled = false
                    if id != "web_fetch" { copy.accountLabel = nil }
                    return copy
                }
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
            } else if isSentinel && choiceId == "approve_session" {
                replyText = "Email envoyé (démo) à **alex@exemple.fr** · *« Point projet de demain »* et autorisation accordée pour 30 min sur cette tâche."
            } else if isSentinel {
                replyText = "Email envoyé (démo) à **alex@exemple.fr** · *« Point projet de demain »* après validation Sentinel."
            } else {
                replyText = "C'est fait (démo) : méthode **« \(label) »** sélectionnée pour **\(approval.domain)**. Sur ta propre VM Ruzu, je finalise ensuite la connexion et la 2FA automatiquement."
            }
            let reply = ChatMessage(
                id: now,
                threadId: activeThreadId,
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
            demoMessagesByThread[activeThreadId] = messages
            updateDemoThreadMeta(threadId: activeThreadId)
            lastSpokenTriggerMessage = reply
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
        guard !config.isDemoMode && config.isConfigured else { return }
        if let cfg = try? await client.getGpmExtension() {
            gpmConfig = cfg
        }
    }

    public func updateGpmExtension(_ patch: GpmExtensionPatch) async {
        if config.isDemoMode {
            if let enabled = patch.enabled { gpmConfig.enabled = enabled }
            return
        }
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
        guard !config.isDemoMode && config.isConfigured else { return }
        do {
            health = try await client.getHealth()
            messages = try await client.getMessages(threadId: activeThreadId)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func refreshBrowserTabs() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let tabs = try? await client.getBrowserTabs() {
            browserTabs = tabs
        }
    }

    public func refreshRoutines() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let list = try? await client.listRoutines() {
            routines = list
        }
    }

    public func refreshRoutinePresets() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let list = try? await client.getRoutinePresets() {
            routinePresets = list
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

        let targetThreadId = activeThreadId
        pendingImages = []
        isSending = true
        errorMessage = nil

        do {
            let resp = try await client.sendMessage(
                text: text.isEmpty ? "(Image envoyée)" : text,
                images: images,
                threadId: targetThreadId
            )
            if activeThreadId == targetThreadId {
                appendUnique(resp.userMessage)
                appendUnique(resp.assistantMessage)
                lastSpokenTriggerMessage = resp.assistantMessage
            }
            isSending = false
            resetStreaming()
            await refreshBrowserTabs()
            await refreshThreads()
        } catch {
            isSending = false
            errorMessage = error.localizedDescription
        }
    }

    public func cancelCurrentRun() async {
        if config.isDemoMode {
            isSending = false
            resetStreaming()
            return
        }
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
        if config.isDemoMode { return }
        let targetThreadId = activeThreadId
        isSending = true
        errorMessage = nil
        do {
            let resp = try await client.notifyTakeoverDone(threadId: targetThreadId)
            if activeThreadId == targetThreadId {
                appendUnique(resp.userMessage)
                appendUnique(resp.assistantMessage)
                lastSpokenTriggerMessage = resp.assistantMessage
            }
            isSending = false
            await refreshBrowserTabs()
            await refreshThreads()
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
        threads = []
        activeThreadId = "main"
        demoMessagesByThread = [:]
        artifacts = []
        routinePresets = []
        remoteMcpPresets = []
        engines = []
        activeEngineId = "agy"
        lastSpokenTriggerMessage = nil
        activeVaultApproval = nil
        isSettingsOpen = false
        onboardingStatus = nil
    }

    private func applyDemoSeed() {
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        wsState = .connected
        activeThreadId = "main"
        lastSpokenTriggerMessage = nil
        health = HealthResponse(ok: true, serverName: "Ruzu Démo", acpReady: true, browserReady: true, authMode: "demo", sessionId: nil, push: PushStatus(apnsConfigured: true, fcmConfigured: true))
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
        remoteMcpPresets = [
            RemoteMcpPreset(id: "notion", name: "Notion", description: "Pages, bases de données et recherche workspace.", defaultUrl: "https://mcp.notion.com/mcp", authHint: "Token d'intégration interne Notion (ntn_…)", docsUrl: "https://developers.notion.com"),
            RemoteMcpPreset(id: "github", name: "GitHub", description: "Dépôts, issues, pull requests et recherche code.", defaultUrl: "https://api.githubcopilot.com/mcp/", authHint: "Personal Access Token GitHub (ghp_…)", docsUrl: "https://github.com/settings/tokens"),
            RemoteMcpPreset(id: "linear", name: "Linear", description: "Issues, projets, cycles et roadmaps produit.", defaultUrl: "https://mcp.linear.app/mcp", authHint: "Clé API Linear (lin_api_…)", docsUrl: "https://linear.app/settings/api"),
            RemoteMcpPreset(id: "slack", name: "Slack", description: "Canaux, messages et recherche dans l'équipe.", defaultUrl: "https://mcp.slack.com/mcp", authHint: "Bot / User OAuth Token Slack (xoxb-…)", docsUrl: "https://api.slack.com"),
            RemoteMcpPreset(id: "zapier", name: "Zapier", description: "Déclenche tes automatisations Zapier MCP.", defaultUrl: "https://mcp.zapier.com/api/mcp/mcp", authHint: "Clé Bearer MCP Zapier", docsUrl: "https://zapier.com/mcp"),
            RemoteMcpPreset(id: "custom", name: "Personnalisé", description: "N'importe quel serveur MCP Streamable HTTP HTTPS.", defaultUrl: "https://", authHint: "Bearer token optionnel selon ton serveur", docsUrl: nil)
        ]

        let mainMessages = [
            ChatMessage(
                id: 1,
                threadId: "main",
                role: "assistant",
                text: "Bienvenue dans la démo **Ruzu v1.3** (`ruzu.me`).\n\nExplore le sélecteur de **Fils & Objectifs** en haut, la **Veille proactive** (1 tap), les **Serveurs MCP distants**, tes **Fichiers** et la **Lecture vocale** sur chaque réponse.",
                images: [],
                toolEvents: [],
                browserUrl: nil,
                takeoverRequested: false,
                createdAt: now - 300_000
            )
        ]
        let japanMessages = [
            ChatMessage(
                id: 10,
                threadId: "demo_goal_japan",
                role: "assistant",
                text: "Objectif actif : **Veille voyage Japon**.\n\nJ'ai comparé les vols directs Paris → Tokyo en octobre (à partir de **780 € A/R** avec Air France / JAL) et exporté le tableau **`comparatif-vols.csv`** dans ton onglet **Fichiers**.",
                images: [],
                toolEvents: [],
                browserUrl: nil,
                takeoverRequested: false,
                createdAt: now - 1_800_000
            )
        ]
        demoMessagesByThread = [
            "main": mainMessages,
            "demo_goal_japan": japanMessages
        ]
        messages = mainMessages

        threads = [
            ThreadRecord(
                id: "main",
                title: "Fil principal",
                kind: "chat",
                status: "active",
                goalSummary: "",
                pinned: true,
                messageCount: mainMessages.count,
                lastMessagePreview: "Bienvenue dans la démo Ruzu v1.3…",
                createdAt: now - 86_400_000,
                updatedAt: now - 300_000
            ),
            ThreadRecord(
                id: "demo_goal_japan",
                title: "Veille voyage Japon",
                kind: "goal",
                status: "active",
                goalSummary: "Suivre les vols directs Paris → Tokyo en octobre et comparer les hôtels à Kyoto.",
                pinned: false,
                messageCount: japanMessages.count,
                lastMessagePreview: "Comparatif vols Paris-Tokyo exporté dans Fichiers.",
                createdAt: now - 43_200_000,
                updatedAt: now - 1_800_000
            )
        ]

        routinePresets = [
            RoutinePreset(
                id: "proactive_inbox",
                name: "Veille Emails importants",
                description: "Surveille les emails non lus toutes les 15 min et alerte uniquement en cas d'urgence.",
                kind: "watcher",
                cron: "*/15 * * * *",
                notifyOnlyIfRelevant: true,
                prompt: "Vérifie mes emails non lus récents. S'il y a un email urgent ou actionnable non déjà signalé, fais un résumé concis et propose une action. Sinon réponds exactement [NOTHING_NEW].",
                icon: "mail"
            ),
            RoutinePreset(
                id: "calendar_heads_up",
                name: "Rappel Agenda imminent",
                description: "Prépare tes réunions dans les 60 prochaines minutes sans jamais relancer deux fois.",
                kind: "watcher",
                cron: "*/15 * * * *",
                notifyOnlyIfRelevant: true,
                prompt: "Vérifie mon agenda des 60 prochaines minutes. Si un événement imminent n'a pas encore été préparé, donne un brief rapide. Sinon réponds [NOTHING_NEW].",
                icon: "calendar"
            ),
            RoutinePreset(
                id: "morning_brief",
                name: "Brief matinal",
                description: "Chaque matin ouvré à 8h : priorité emails, agenda du jour et points clés.",
                kind: "recurring",
                cron: "0 8 * * 1-5",
                notifyOnlyIfRelevant: false,
                prompt: "Prépare mon brief matinal concis : emails importants, rendez-vous du jour et priorités.",
                icon: "sun"
            ),
            RoutinePreset(
                id: "web_watcher",
                name: "Veille page web / prix",
                description: "Suit une page web toutes les 4h et ne te notifie que si quelque chose a changé.",
                kind: "watcher",
                cron: "0 */4 * * *",
                notifyOnlyIfRelevant: true,
                prompt: "Consulte la page suivie et compare avec le dernier état enregistré. Si un prix ou une disponibilité a changé, préviens-moi. Sinon réponds [NOTHING_NEW].",
                icon: "globe"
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
                createdAt: now - 86_400_000,
                kind: "recurring",
                runAt: nil,
                notifyOnlyIfRelevant: false,
                threadId: "main"
            ),
            RoutineRecord(
                id: "demo_watcher_1",
                name: "Veille Emails importants",
                cron: "*/15 * * * *",
                prompt: "Vérifie les emails urgents et réponds [NOTHING_NEW] si rien de nouveau.",
                enabled: true,
                lastRunAt: now - 900_000,
                lastStatus: "silent",
                createdAt: now - 43_200_000,
                kind: "watcher",
                runAt: nil,
                notifyOnlyIfRelevant: true,
                threadId: "main"
            )
        ]

        artifacts = [
            ArtifactRecord(
                id: "demo_art_1",
                threadId: "main",
                title: "Synthèse emails prioritaires",
                filename: "synthese-mails.md",
                mimeType: "text/markdown",
                sizeBytes: 1_842,
                downloadUrl: "/api/artifacts/demo_art_1/download",
                createdAt: now - 3_600_000
            ),
            ArtifactRecord(
                id: "demo_art_2",
                threadId: "demo_goal_japan",
                title: "Comparatif vols Paris–Tokyo",
                filename: "comparatif-vols.csv",
                mimeType: "text/csv",
                sizeBytes: 2_460,
                downloadUrl: "/api/artifacts/demo_art_2/download",
                createdAt: now - 1_800_000
            )
        ]

        activeEngineId = "agy"
        engines = [
            AcpEngineInfo(id: "agy", name: "AGY", command: "agy", installed: true, description: "Moteur Antigravity par défaut (optimisé Ruzu)"),
            AcpEngineInfo(id: "claude", name: "Claude Code", command: "claude", installed: true, description: "Agent Anthropic Claude via ACP"),
            AcpEngineInfo(id: "codex", name: "Codex", command: "codex", installed: false, description: "Agent OpenAI Codex CLI via ACP"),
            AcpEngineInfo(id: "opencode", name: "OpenCode", command: "opencode", installed: false, description: "Agent open-source multi-modèles via ACP")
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
        let tid = activeThreadId
        messages.append(
            ChatMessage(id: now, threadId: tid, role: "user", text: text, images: [], toolEvents: [], browserUrl: nil, takeoverRequested: false, createdAt: now)
        )
        demoMessagesByThread[tid] = messages
        updateDemoThreadMeta(threadId: tid)
        isSending = true
        try? await Task.sleep(for: .milliseconds(700))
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
                    VaultChoiceOption(id: "approve_session", label: "Autoriser pour cette tâche (30 min)", description: "Ne plus redemander pendant 30 min", secondary: false),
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
            let reply = ChatMessage(
                id: now + 1,
                threadId: tid,
                role: "assistant",
                text: "Reçu en mode démo dans **\(activeThreadTitle)** ! Sur ta propre VM **Ruzu**, j'agis en autonomie avec tes connecteurs et tes serveurs MCP.\n\nAppuie sur **Connecter ma VM →** en haut pour scanner ton QR code.",
                images: [],
                toolEvents: [],
                browserUrl: nil,
                takeoverRequested: false,
                createdAt: now + 1
            )
            messages.append(reply)
            demoMessagesByThread[tid] = messages
            updateDemoThreadMeta(threadId: tid)
            lastSpokenTriggerMessage = reply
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
        let tid = activeThreadId
        if config.isDemoMode {
            messages = []
            demoMessagesByThread[tid] = []
            updateDemoThreadMeta(threadId: tid)
            isSettingsOpen = false
            return
        }
        do {
            try await client.resetThread(threadId: tid)
            messages = []
            isSettingsOpen = false
            await refreshThreads()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func createRoutine(
        name: String,
        cron: String,
        prompt: String,
        kind: String = "recurring",
        runAt: Int64? = nil,
        notifyOnlyIfRelevant: Bool = false,
        threadId: String? = nil
    ) async {
        let resolvedThreadId = threadId ?? activeThreadId
        if config.isDemoMode {
            let now = Int64(Date().timeIntervalSince1970 * 1000)
            let created = RoutineRecord(
                id: "demo_routine_\(now)",
                name: name,
                cron: kind == "once" ? "" : cron,
                prompt: prompt,
                enabled: true,
                lastRunAt: nil,
                lastStatus: nil,
                createdAt: now,
                kind: kind,
                runAt: runAt,
                notifyOnlyIfRelevant: notifyOnlyIfRelevant,
                threadId: resolvedThreadId
            )
            routines.insert(created, at: 0)
            return
        }
        do {
            let created = try await client.createRoutine(
                name: name,
                cron: kind == "once" ? "" : cron,
                prompt: prompt,
                kind: kind,
                runAt: runAt,
                notifyOnlyIfRelevant: notifyOnlyIfRelevant,
                threadId: resolvedThreadId
            )
            routines.insert(created, at: 0)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func enableRoutinePreset(_ preset: RoutinePreset) async {
        await createRoutine(
            name: preset.name,
            cron: preset.cron,
            prompt: preset.prompt,
            kind: preset.kind,
            runAt: nil,
            notifyOnlyIfRelevant: preset.notifyOnlyIfRelevant,
            threadId: activeThreadId
        )
    }

    public func toggleRoutine(id: String, enabled: Bool) async {
        if config.isDemoMode {
            if let idx = routines.firstIndex(where: { $0.id == id }) {
                let r = routines[idx]
                routines[idx] = RoutineRecord(
                    id: r.id,
                    name: r.name,
                    cron: r.cron,
                    prompt: r.prompt,
                    enabled: enabled,
                    lastRunAt: r.lastRunAt,
                    lastStatus: r.lastStatus,
                    createdAt: r.createdAt,
                    kind: r.kind,
                    runAt: r.runAt,
                    notifyOnlyIfRelevant: r.notifyOnlyIfRelevant,
                    threadId: r.threadId
                )
            }
            return
        }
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
        if config.isDemoMode {
            let now = Int64(Date().timeIntervalSince1970 * 1000)
            if let idx = routines.firstIndex(where: { $0.id == id }) {
                let r = routines[idx]
                routines[idx] = RoutineRecord(
                    id: r.id,
                    name: r.name,
                    cron: r.cron,
                    prompt: r.prompt,
                    enabled: r.kind == "once" ? false : r.enabled,
                    lastRunAt: now,
                    lastStatus: r.notifyOnlyIfRelevant ? "silent" : "ok",
                    createdAt: r.createdAt,
                    kind: r.kind,
                    runAt: r.runAt,
                    notifyOnlyIfRelevant: r.notifyOnlyIfRelevant,
                    threadId: r.threadId
                )
                if !r.notifyOnlyIfRelevant {
                    let msg = ChatMessage(
                        id: now,
                        threadId: activeThreadId,
                        role: "routine",
                        text: "**\(r.name)** exécutée (démo) : aucune action bloquante détectée.",
                        createdAt: now
                    )
                    messages.append(msg)
                    demoMessagesByThread[activeThreadId] = messages
                    updateDemoThreadMeta(threadId: activeThreadId)
                }
            }
            return
        }
        do {
            try await client.runRoutineNow(id: id)
            await refreshRoutines()
            await refreshHealthAndMessages()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func deleteRoutine(id: String) async {
        if config.isDemoMode {
            routines.removeAll { $0.id == id }
            return
        }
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
        case let .chatStart(runId, threadId, userMessage):
            guard threadId == activeThreadId else { return }
            if let userMessage { appendUnique(userMessage) }
            streamingRunId = runId
            streamingText = ""
            streamingThought = ""
            streamingTools = []
            isSending = true
        case let .chatDelta(runId, threadId, delta):
            guard threadId == activeThreadId else { return }
            streamingRunId = runId
            streamingText += delta
            isSending = true
        case let .chatThought(runId, threadId, delta):
            guard threadId == activeThreadId else { return }
            streamingRunId = runId
            streamingThought = String((streamingThought + delta).suffix(600))
        case let .chatTool(_, threadId, tool):
            guard threadId == activeThreadId else { return }
            if let idx = streamingTools.firstIndex(where: { $0.id == tool.id }) {
                streamingTools[idx] = tool
            } else {
                streamingTools.append(tool)
            }
        case let .chatDone(_, threadId, message):
            if threadId == activeThreadId || message.threadId == activeThreadId {
                appendUnique(message)
                lastSpokenTriggerMessage = message
                isSending = false
                resetStreaming()
            }
            Task {
                await refreshBrowserTabs()
                await refreshThreads()
            }
        case let .chatError(_, threadId, error):
            guard threadId == activeThreadId else { return }
            isSending = false
            resetStreaming()
            errorMessage = error
        case let .routineDone(message, _):
            if message.threadId == activeThreadId {
                appendUnique(message)
                lastSpokenTriggerMessage = message
            }
            Task {
                await refreshRoutines()
                await refreshThreads()
            }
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
        case let .threadsUpdated(list):
            threads = list
            if !list.isEmpty && !list.contains(where: { $0.id == activeThreadId }) {
                Task { await selectThread(id: "main") }
            }
        case let .artifactsUpdated(list):
            artifacts = list
        case let .enginesUpdated(active, list):
            activeEngineId = active
            engines = list
        case let .threadReset(threadId):
            if threadId == activeThreadId {
                messages = []
                isSending = false
                resetStreaming()
            }
            Task { await refreshThreads() }
        case .unknown:
            break
        }
    }

    private func updateDemoThreadMeta(threadId: String) {
        let msgs = demoMessagesByThread[threadId] ?? []
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let preview = msgs.last?.text.replacingOccurrences(of: "\n", with: " ") ?? ""
        threads = threads.map { t in
            guard t.id == threadId else { return t }
            var copy = t
            copy.messageCount = msgs.count
            copy.lastMessagePreview = String(preview.prefix(90))
            copy.updatedAt = now
            return copy
        }
    }

    private func demoArtifactData(for artifact: ArtifactRecord) -> Data {
        if artifact.filename.hasSuffix(".csv") {
            let csv = """
            Compagnie,Trajet,Dates,Escales,Prix_EUR
            Air France,CDG -> HND,12 Oct - 24 Oct,Direct,845
            Japan Airlines,CDG -> HND,13 Oct - 25 Oct,Direct,780
            ANA,CDG -> HND,14 Oct - 26 Oct,Direct,815
            """
            return Data(csv.utf8)
        }
        let md = """
        # \(artifact.title)

        Généré par Ruzu (mode démo).

        - **Alex (Projet)** — Confirmation appel demain à 10h
        - **Facture Cloud** — Échéance dans 5 jours (aucune action urgente)
        - **Agenda** — 2 réunions préparées dans Google Calendar
        """
        return Data(md.utf8)
    }

    private static func sanitizeFilename(_ raw: String, fallback: String) -> String {
        let base = URL(fileURLWithPath: raw).lastPathComponent
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: ":", with: "_")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        if base.isEmpty || base == "." || base == ".." {
            return "\(fallback).bin"
        }
        return base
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
