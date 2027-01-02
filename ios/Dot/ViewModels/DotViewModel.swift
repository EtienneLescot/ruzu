import Foundation
import Observation
import PhotosUI
import SwiftUI
import UIKit
import UserNotifications
import WidgetKit

@MainActor
@Observable
public final class DotViewModel {
    public var config: HubConfig
    public var wsState: WsConnectionState = .disconnected
    public var health: HealthResponse?
    public var messages: [ChatMessage] = []
    public var hasLoadedMessages: Bool = false
    public var hasMoreMessages: Bool = false
    public var oldestLoadedMessageId: Int64?
    public var isLoadingOlderMessages: Bool = false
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
    public var userProfile = UserProfile()
    public var isSavingProfile = false
    public var profileStatusMessage: String?
    public var isConsolidatingMemories = false
    public var memoryStatusMessage: String?
    public var crossThreadSearchResults: [CrossThreadSearchHit] = []
    public var isSearchingThreads = false
    public var activityLog: [ActivityLogRecord] = []
    public var sentinelSessions: [SentinelSessionView] = []
    public var liveBrowserPreviewImage: UIImage?
    public var isLiveBrowserPreviewRedacted = false
    public var notificationPrefs = QuietHoursConfig()
    public var isSavingNotificationPrefs = false
    public var notificationPrefsStatus: String?
    public var routineRunsById: [String: RoutineRunsResponse] = [:]
    public var loadingRoutineRunsId: String?
    public var routineStatusMessage: String?
    public var shouldStartVoiceDictation = false
    public var artifacts: [ArtifactRecord] = []
    public var engines: [AcpEngineInfo] = []
    public var activeEngineId: String = "agy"
    public var gpmConfig = GpmExtensionConfig()
    public var connectedSites: [ConnectedSiteRecord] = []
    public var activeConnectionTab: ActiveTabInfo?
    public var connectors: [ConnectorView] = []
    public var emailPresets: [EmailPreset] = []
    public var remoteMcpPresets: [RemoteMcpPreset] = []
    public var gatewayOverview: GatewayOverviewResponse?
    public var channels: [ExternalChannelView] = []
    public var isBusyConnector = false
    public var isBusyChannel = false
    public var isBusyEngine = false
    public var installingEngineId: String?
    public var engineAuthRequired: EngineAuthRequiredAlert?
    public var authSheetEngineId: String?
    public var engineAuthSession: EngineAuthStartResponse?
    public var isStartingEngineAuth = false
    public var isCompletingEngineAuth = false
    public var engineAuthError: String?
    public var isEngineAuthInLiveBrowser = false
    public var safariAuthUrl: URL?
    public var isLoopbackRelayActive = false
    public var engineAuthShowManualFallback = false
    public var engineAuthSuccessTrigger = 0
    public var lastWebhookSigningSecret: String?
    public var lastWebhookInboundPath: String?
    public var isDownloadingArtifactId: String?
    public var isSending = false
    public var queuedMessages: [QueuedMessageItem] = []
    public var steeringCapability: String = "none"
    public var isLiveBrowserOpen = false
    public var isGoogleSignInFlow = false
    public var isThreadsOpen = false
    public var isExtensionsOpen = false
    public var isMemoryActivityOpen = false
    public var memoryActivityInitialTab = 0
    public var isRoutinesOpen = false
    public var isSettingsOpen = false
    public var isPermissionsOpen = false
    public var focusEnginesInSettings = false
    public var showNotificationRationale = false
    public var pushTestStatus: String?
    public var isTestingPush = false
    public var pendingSharedText: String?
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
    private let messageCache = LocalMessageCache()
    private let messagesPageSize = 40
    private var demoMessagesByThread: [String: [ChatMessage]] = [:]
    private var pendingDestination: RuzuDestination?
    private var latestApnsToken: String?
    private var engineAuthPollTask: Task<Void, Never>?
    private let loopbackRelay = LoopbackOAuthRelay()
    public let client: HubClient
    public let permissions = PermissionsManager()

    public var activeEngineAuthLabel: String? {
        guard let eid = engineAuthSession?.engineId ?? authSheetEngineId else { return nil }
        if let eng = engines.first(where: { $0.id == eid }) {
            return eng.oauthLabel ?? eng.name
        }
        return eid
    }

    public var activeThread: ThreadRecord? {
        threads.first(where: { $0.id == activeThreadId })
    }

    public var activeThreadTitle: String {
        activeThread?.title ?? tr("Fil principal", "Main thread")
    }

    public var isBrowserToolActive: Bool {
        guard isSending else { return false }
        return streamingTools.contains { tool in
            let n = tool.name.lowercased()
            return n.contains("browser") || n.contains("playwright") || n.contains("navigate")
        }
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
                    await self?.refreshChannels()
                    await self?.refreshArtifacts()
                    await self?.refreshEngines()
                    await self?.refreshProfile()
                    await self?.refreshSentinelSessions()
                    await self?.refreshNotificationPrefs()
                }
                self?.syncWidgetSnapshot()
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
            if let cached = messageCache.load(serverUrl: loaded.serverUrl, threadId: "main"),
               !cached.messages.isEmpty {
                self.messages = cached.messages
                self.hasLoadedMessages = true
                self.hasMoreMessages = cached.hasMore
                self.oldestLoadedMessageId = cached.nextBeforeId ?? cached.messages.first?.id
            }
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
        await refreshGatewayOverview()
        await refreshChannels()
        await refreshMemories()
        await refreshProfile()
        await refreshActivity()
        await refreshSentinelSessions()
        await refreshNotificationPrefs()
        await refreshArtifacts()
        await refreshEngines()
        await refreshPendingVaultApprovals()
        syncWidgetSnapshot()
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
            hasLoadedMessages = true
            hasMoreMessages = false
            oldestLoadedMessageId = messages.first?.id
            isLoadingOlderMessages = false
            return
        }
        if id == "main",
           let cached = messageCache.load(serverUrl: config.serverUrl, threadId: id),
           !cached.messages.isEmpty {
            messages = cached.messages
            hasLoadedMessages = true
            hasMoreMessages = cached.hasMore
            oldestLoadedMessageId = cached.nextBeforeId ?? cached.messages.first?.id
        } else {
            messages = []
            hasLoadedMessages = false
            hasMoreMessages = false
            oldestLoadedMessageId = nil
        }
        isLoadingOlderMessages = false
        do {
            let page = try await client.getMessagesPage(threadId: id, limit: messagesPageSize)
            if activeThreadId == id {
                messages = page.messages
                hasLoadedMessages = true
                hasMoreMessages = page.hasMore ?? false
                oldestLoadedMessageId = page.nextBeforeId ?? page.messages.first?.id
                persistActiveMainCache()
            }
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
                ? tr(
                    "Objectif **\(cleanTitle)** créé (démo).\(cleanGoal.isEmpty ? "" : "\n\nContexte : \(cleanGoal)")\n\nJe suis prêt à travailler dessus en autonomie.",
                    "Goal **\(cleanTitle)** created (demo).\(cleanGoal.isEmpty ? "" : "\n\nContext: \(cleanGoal)")\n\nI'm ready to work on it autonomously."
                )
                : tr(
                    "Nouveau fil **\(cleanTitle)** ouvert (démo). Comment puis-je t'aider ?",
                    "New thread **\(cleanTitle)** opened (demo). How can I help?"
                )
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

    public func refreshMemories(query: String? = nil, category: String? = nil) async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let list = try? await client.getMemories(query: query, category: category) {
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

    public func updateMemory(id: String, content: String? = nil, category: String? = nil, pinned: Bool? = nil) async {
        let cleanContent = content?.trimmingCharacters(in: .whitespacesAndNewlines)
        if config.isDemoMode {
            let now = Int64(Date().timeIntervalSince1970 * 1000)
            memories = memories.map { mem in
                guard mem.id == id else { return mem }
                return MemoryRecord(
                    id: mem.id,
                    category: category ?? mem.category,
                    content: (cleanContent?.isEmpty == false) ? cleanContent! : mem.content,
                    source: mem.source,
                    createdAt: mem.createdAt,
                    updatedAt: now,
                    pinned: pinned ?? mem.pinned,
                    confidence: mem.confidence,
                    lastAccessedAt: mem.lastAccessedAt
                )
            }
            memoryStatusMessage = tr("Souvenir mis à jour (mode démo).", "Memory updated (demo mode).")
            return
        }
        do {
            let req = UpdateMemoryRequest(
                content: (cleanContent?.isEmpty == false) ? cleanContent : nil,
                category: category,
                pinned: pinned
            )
            let resp = try await client.updateMemory(id: id, request: req)
            memories = resp.memories
            memoryStatusMessage = tr("Souvenir mis à jour.", "Memory updated.")
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func consolidateMemories() async {
        isConsolidatingMemories = true
        memoryStatusMessage = nil
        defer { isConsolidatingMemories = false }

        if config.isDemoMode {
            var kept: [MemoryRecord] = []
            var removed = 0
            for mem in memories {
                let norm = mem.content.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
                let isDuplicate = kept.contains { existing in
                    let eNorm = existing.content.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
                    return eNorm == norm || eNorm.contains(norm) || norm.contains(eNorm)
                }
                if isDuplicate && !mem.pinned {
                    removed += 1
                } else {
                    kept.append(mem)
                }
            }
            memories = kept
            memoryStatusMessage = removed > 0
                ? tr(
                    "\(removed) doublon\(removed > 1 ? "s" : "") consolidé\(removed > 1 ? "s" : "") (mode démo).",
                    "\(removed) duplicate\(removed == 1 ? "" : "s") merged (demo mode)."
                )
                : tr("Ta mémoire est déjà propre et consolidée.", "Your memory is already clean and consolidated.")
            return
        }

        do {
            let resp = try await client.consolidateMemories()
            memories = resp.memories
            if resp.mergedCount > 0 {
                memoryStatusMessage = tr(
                    "\(resp.mergedCount) souvenir\(resp.mergedCount > 1 ? "s" : "") fusionné\(resp.mergedCount > 1 ? "s" : "").",
                    "\(resp.mergedCount) memor\(resp.mergedCount == 1 ? "y" : "ies") merged."
                )
            } else {
                memoryStatusMessage = tr("Aucun doublon détecté · mémoire déjà consolidée.", "No duplicates found · memory already consolidated.")
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func exportMemoriesToTempFile(format: String = "md") async -> URL? {
        let ext = format == "json" ? "json" : "md"
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("ruzu-exports", isDirectory: true)
        do {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            let fileUrl = dir.appendingPathComponent("\(tr("ruzu-memoire", "ruzu-memory")).\(ext)")
            let data: Data
            if config.isDemoMode {
                data = demoMemoriesExportData(format: ext)
            } else {
                data = try await client.exportMemories(format: ext)
            }
            try data.write(to: fileUrl, options: .atomic)
            return fileUrl
        } catch {
            errorMessage = tr("Export mémoire impossible : \(error.localizedDescription)", "Could not export memory: \(error.localizedDescription)")
            return nil
        }
    }

    public func refreshProfile() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let profile = try? await client.getProfile() {
            userProfile = profile
        }
    }

    public func saveUserProfile(_ updated: UserProfile) async {
        isSavingProfile = true
        profileStatusMessage = nil
        defer { isSavingProfile = false }

        if config.isDemoMode {
            var copy = updated
            copy.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
            userProfile = copy
            profileStatusMessage = tr("Profil & style enregistrés (mode démo).", "Profile & style saved (demo mode).")
            return
        }
        do {
            let req = UpdateProfileRequest(
                displayName: updated.displayName.trimmingCharacters(in: .whitespacesAndNewlines),
                tone: updated.tone.trimmingCharacters(in: .whitespacesAndNewlines),
                language: updated.language.trimmingCharacters(in: .whitespacesAndNewlines),
                timezone: updated.timezone.trimmingCharacters(in: .whitespacesAndNewlines),
                emailSignature: updated.emailSignature.trimmingCharacters(in: .whitespacesAndNewlines),
                workContext: updated.workContext.trimmingCharacters(in: .whitespacesAndNewlines),
                preferencesSummary: updated.preferencesSummary.trimmingCharacters(in: .whitespacesAndNewlines)
            )
            userProfile = try await client.updateProfile(req)
            profileStatusMessage = tr("Profil enregistré sur ton serveur privé.", "Profile saved on your private server.")
        } catch {
            profileStatusMessage = tr("Échec : \(error.localizedDescription)", "Failed: \(error.localizedDescription)")
        }
    }

    public func searchMessagesCrossThread(query: String) async {
        let clean = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else {
            crossThreadSearchResults = []
            isSearchingThreads = false
            return
        }

        isSearchingThreads = true
        defer { isSearchingThreads = false }

        if config.isDemoMode {
            let needle = clean.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: .current)
            var hits: [CrossThreadSearchHit] = []
            for (tid, threadMsgs) in demoMessagesByThread {
                let title = threads.first(where: { $0.id == tid })?.title ?? tr("Fil principal", "Main thread")
                for msg in threadMsgs {
                    let haystack = msg.text.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: .current)
                    if haystack.contains(needle) {
                        hits.append(
                            CrossThreadSearchHit(
                                messageId: msg.id,
                                threadId: tid,
                                threadTitle: title,
                                role: msg.role,
                                snippet: String(msg.text.replacingOccurrences(of: "\n", with: " ").prefix(160)),
                                createdAt: msg.createdAt
                            )
                        )
                    }
                }
            }
            crossThreadSearchResults = hits.sorted { $0.createdAt > $1.createdAt }
            return
        }

        do {
            crossThreadSearchResults = try await client.searchMessagesCrossThread(query: clean, limit: 25)
        } catch {
            crossThreadSearchResults = []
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

    public func refreshActivity(
        limit: Int = 100,
        category: String? = nil,
        status: String? = nil,
        query: String? = nil
    ) async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let items = try? await client.getActivity(limit: limit, category: category, status: status, query: query) {
            activityLog = items
        }
    }

    public func exportActivityCsvToTempFile() async -> URL? {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("ruzu-exports", isDirectory: true)
        do {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            let fileUrl = dir.appendingPathComponent("\(tr("ruzu-activite", "ruzu-activity")).csv")
            let data: Data
            if config.isDemoMode {
                data = demoActivityCsvData()
            } else {
                data = try await client.exportActivity(format: "csv")
            }
            try data.write(to: fileUrl, options: .atomic)
            return fileUrl
        } catch {
            errorMessage = tr("Export CSV impossible : \(error.localizedDescription)", "Could not export CSV: \(error.localizedDescription)")
            return nil
        }
    }

    public func refreshSentinelSessions() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let list = try? await client.getSentinelSessions() {
            sentinelSessions = list
            syncWidgetSnapshot()
        }
    }

    public func revokeSentinelSession(connectorId: String) async {
        if config.isDemoMode {
            let removedName = sentinelSessions.first(where: { $0.connectorId == connectorId })?.displayName ?? connectorId
            sentinelSessions.removeAll { $0.connectorId == connectorId }
            let now = Int64(Date().timeIntervalSince1970 * 1000)
            activityLog.insert(
                ActivityLogRecord(
                    id: now,
                    category: "sentinel",
                    toolName: "sentinel_revoke",
                    title: tr("Session Sentinel révoquée", "Sentinel session revoked"),
                    detail: removedName,
                    status: "denied",
                    createdAt: now,
                    threadId: activeThreadId,
                    engineId: activeEngineId,
                    durationMs: 12
                ),
                at: 0
            )
            syncWidgetSnapshot()
            return
        }
        do {
            sentinelSessions = try await client.revokeSentinelSession(connectorId: connectorId)
            syncWidgetSnapshot()
            await refreshActivity()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func refreshLiveBrowserPreview() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if activeVaultApproval != nil {
            liveBrowserPreviewImage = nil
            isLiveBrowserPreviewRedacted = true
            return
        }
        do {
            let outcome = try await client.fetchBrowserScreenshot()
            switch outcome {
            case let .image(data):
                isLiveBrowserPreviewRedacted = false
                if let img = UIImage(data: data) {
                    liveBrowserPreviewImage = img
                }
            case .redacted:
                liveBrowserPreviewImage = nil
                isLiveBrowserPreviewRedacted = true
            case .unavailable:
                break
            }
        } catch {
            // Silently skip transient screenshot errors while streaming
        }
    }

    public func refreshNotificationPrefs() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let prefs = try? await client.getNotificationPrefs() {
            notificationPrefs = prefs
        }
    }

    public func saveNotificationPrefs(_ updated: QuietHoursConfig) async {
        isSavingNotificationPrefs = true
        notificationPrefsStatus = nil
        defer { isSavingNotificationPrefs = false }

        if config.isDemoMode {
            notificationPrefs = updated
            notificationPrefsStatus = tr("Heures calmes enregistrées (mode démo).", "Quiet hours saved (demo mode).")
            return
        }
        do {
            notificationPrefs = try await client.saveNotificationPrefs(updated)
            notificationPrefsStatus = tr("Heures calmes mises à jour sur ton serveur privé.", "Quiet hours updated on your private server.")
        } catch {
            notificationPrefsStatus = tr("Échec : \(error.localizedDescription)", "Failed: \(error.localizedDescription)")
        }
    }

    public func updateRoutine(id: String, request: UpdateRoutineRequest) async {
        routineStatusMessage = nil
        if config.isDemoMode {
            if let idx = routines.firstIndex(where: { $0.id == id }) {
                let r = routines[idx]
                routines[idx] = RoutineRecord(
                    id: r.id,
                    name: request.name ?? r.name,
                    cron: request.cron ?? r.cron,
                    prompt: request.prompt ?? r.prompt,
                    enabled: request.enabled ?? r.enabled,
                    lastRunAt: r.lastRunAt,
                    lastStatus: r.lastStatus,
                    createdAt: r.createdAt,
                    kind: request.kind ?? r.kind,
                    runAt: request.runAt ?? r.runAt,
                    notifyOnlyIfRelevant: request.notifyOnlyIfRelevant ?? r.notifyOnlyIfRelevant,
                    threadId: request.threadId ?? r.threadId
                )
            }
            routineStatusMessage = tr("Routine modifiée (mode démo).", "Routine updated (demo mode).")
            syncWidgetSnapshot()
            return
        }
        do {
            let updated = try await client.updateRoutine(id: id, request: request)
            if let idx = routines.firstIndex(where: { $0.id == id }) {
                routines[idx] = updated
            }
            routineStatusMessage = tr("Routine mise à jour.", "Routine updated.")
            syncWidgetSnapshot()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func snoozeRoutine(id: String, minutes: Int? = nil, untilTomorrowMorning: Bool = false) async {
        routineStatusMessage = nil
        if config.isDemoMode {
            let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
            let targetMs: Int64
            if untilTomorrowMorning {
                let cal = Calendar.current
                var comps = cal.dateComponents([.year, .month, .day], from: Date())
                comps.hour = 9
                comps.minute = 0
                comps.second = 0
                let base = cal.date(from: comps) ?? Date()
                let tomorrow = cal.date(byAdding: .day, value: 1, to: base) ?? Date().addingTimeInterval(86_400)
                targetMs = Int64(tomorrow.timeIntervalSince1970 * 1000)
            } else {
                targetMs = nowMs + Int64((minutes ?? 15) * 60) * 1000
            }
            let sourceName = routines.first(where: { $0.id == id })?.name ?? tr("Rappel", "Reminder")
            let sourcePrompt = routines.first(where: { $0.id == id })?.prompt ?? tr("Vérifier la tâche reportée.", "Check the snoozed task.")
            let snoozed = RoutineRecord(
                id: "demo_snooze_\(nowMs)",
                name: tr("\(sourceName) (reporté)", "\(sourceName) (snoozed)"),
                cron: "",
                prompt: sourcePrompt,
                enabled: true,
                createdAt: nowMs,
                kind: "once",
                runAt: targetMs,
                notifyOnlyIfRelevant: false,
                threadId: activeThreadId
            )
            routines.insert(snoozed, at: 0)
            routineStatusMessage = untilTomorrowMorning
                ? tr("Reporté à demain 9h00 (mode démo).", "Snoozed until tomorrow 9:00 AM (demo mode).")
                : tr("Reporté de +\(minutes ?? 15) min (mode démo).", "Snoozed by +\(minutes ?? 15) min (demo mode).")
            syncWidgetSnapshot()
            return
        }
        do {
            let resp = try await client.snoozeRoutine(id: id, minutes: minutes, untilTomorrowMorning: untilTomorrowMorning)
            if let list = resp.routines {
                routines = list
            } else {
                await refreshRoutines()
            }
            routineStatusMessage = untilTomorrowMorning
                ? tr("Rappel reporté à demain 9h00.", "Reminder snoozed until tomorrow 9:00 AM.")
                : tr("Rappel reporté de +\(minutes ?? 15) min.", "Reminder snoozed by +\(minutes ?? 15) min.")
            syncWidgetSnapshot()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func loadRoutineRuns(id: String) async {
        if config.isDemoMode {
            if routineRunsById[id] == nil {
                routineRunsById[id] = RoutineRunsResponse(
                    runs: [],
                    stats: RoutineRunStats(total: 0, alerts: 0, silent: 0)
                )
            }
            return
        }
        loadingRoutineRunsId = id
        defer { if loadingRoutineRunsId == id { loadingRoutineRunsId = nil } }
        if let resp = try? await client.getRoutineRuns(id: id, limit: 20) {
            routineRunsById[id] = resp
        }
    }

    // MARK: - App Group Shared Inbox, Intents & Widget Snapshot

    public func handleAppDidBecomeActive() async {
        consumeSharedInbox()
        if let action = SharedInboxStore.shared.consumePendingIntentAction() {
            if let prompt = action.autoSendPrompt?.trimmingCharacters(in: .whitespacesAndNewlines),
               !prompt.isEmpty {
                closeAllSheets()
                if config.isConfigured || config.isDemoMode {
                    await sendMessage(prompt)
                } else {
                    pendingSharedText = prompt
                }
            } else if let url = URL(string: action.deepLink),
                      let destination = DeepLinkRouter.parse(url) {
                await handleDeepLink(destination)
            }
        }
        if config.isConfigured && !config.isDemoMode {
            await refreshSentinelSessions()
        }
        syncWidgetSnapshot()
    }

    public func consumeSharedInbox() {
        let items = SharedInboxStore.shared.consumeAllInboxItems()
        guard !items.isEmpty else { return }
        let combined = items
            .map { $0.composedPrompt }
            .filter { !$0.isEmpty }
            .joined(separator: "\n\n")
        guard !combined.isEmpty else { return }
        if let existing = pendingSharedText?.trimmingCharacters(in: .whitespacesAndNewlines),
           !existing.isEmpty {
            pendingSharedText = "\(existing)\n\n\(combined)"
        } else {
            pendingSharedText = combined
        }
    }

    public func syncWidgetSnapshot() {
        let activeWatchers = routines.filter { $0.enabled }.count
        let isConnected = config.isDemoMode || (wsState == .connected && (health?.ok ?? true))
        let lastAssistant = messages.last(where: { $0.role != "user" })?.text
            .replacingOccurrences(of: "\n", with: " ")
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let summary: String
        if !lastAssistant.isEmpty {
            summary = String(lastAssistant.prefix(90))
        } else if activeWatchers > 0 {
            summary = tr(
                "\(activeWatchers) veille\(activeWatchers > 1 ? "s" : "") active\(activeWatchers > 1 ? "s" : "")",
                "\(activeWatchers) active watcher\(activeWatchers == 1 ? "" : "s")"
            )
        } else {
            summary = isConnected ? tr("Ruzu est en ligne", "Ruzu is online") : tr("Ouvre Ruzu pour te connecter", "Open Ruzu to connect")
        }
        let snapshot = RuzuWidgetSnapshot(
            activeWatchersCount: activeWatchers,
            lastSummary: summary,
            connected: isConnected,
            activeSentinelCount: sentinelSessions.count,
            updatedAt: Int64(Date().timeIntervalSince1970 * 1000)
        )
        SharedInboxStore.shared.saveWidgetSnapshot(snapshot)
        WidgetCenter.shared.reloadAllTimelines()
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
            extensionStatusMessage = tr("Nom et URL HTTPS du service requis.", "Service name and HTTPS URL required.")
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
                description: tr("Service distant · \(cleanUrl)", "Remote service · \(cleanUrl)"),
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
            extensionStatusMessage = tr(
                "Service « \(cleanName) » connecté (mode démo · 3 outils découverts).",
                "\"\(cleanName)\" connected (demo mode · 3 tools discovered)."
            )
            return true
        }

        isBusyConnector = true
        extensionStatusMessage = tr("Connexion à « \(cleanName) »…", "Connecting to \"\(cleanName)\"…")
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
            extensionStatusMessage = tr(
                "Service « \(cleanName) » connecté · \(count) outil\(count > 1 ? "s" : "") découvert\(count > 1 ? "s" : "").",
                "\"\(cleanName)\" connected · \(count) tool\(count == 1 ? "" : "s") discovered."
            )
            return true
        } catch {
            extensionStatusMessage = error.localizedDescription
            return false
        }
    }

    public func refreshRemoteMcpConnector(id: String) async {
        if config.isDemoMode {
            extensionStatusMessage = tr("Outils actualisés (mode démo).", "Tools refreshed (demo mode).")
            return
        }
        isBusyConnector = true
        extensionStatusMessage = tr("Actualisation des outils…", "Refreshing tools…")
        defer { isBusyConnector = false }
        do {
            let resp = try await client.refreshRemoteMcpConnector(id: id)
            if let list = resp.connectors { connectors = list }
            let count = resp.connector?.toolsCount ?? 0
            extensionStatusMessage = tr(
                "Connecteur actualisé · \(count) outil\(count > 1 ? "s" : "") disponible\(count > 1 ? "s" : "").",
                "Connector refreshed · \(count) tool\(count == 1 ? "" : "s") available."
            )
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
            errorMessage = tr("Téléchargement impossible : \(error.localizedDescription)", "Download failed: \(error.localizedDescription)")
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

    // MARK: - Multi-ACP Engines & Guided Auth

    public func refreshEngines() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let resp = try? await client.getEngines() {
            activeEngineId = resp.active
            engines = resp.engines
            if let alert = engineAuthRequired,
               let matching = resp.engines.first(where: { $0.id == alert.engineId }),
               matching.hasCredentials {
                engineAuthRequired = nil
            }
        }
    }

    public func beginGuidedEngineAuth(engineId: String, initialError: String? = nil) {
        if let current = engineAuthSession?.engineId, current != engineId {
            cancelEngineOAuth(closeLiveBrowser: false)
        }
        stopLoopbackRelay()
        engineAuthShowManualFallback = false
        engineAuthError = initialError
        authSheetEngineId = engineId
    }

    public func openEngineSignInFromBanner(_ alert: EngineAuthRequiredAlert) {
        focusEnginesInSettings = true
        engineAuthError = nil
        authSheetEngineId = alert.engineId
        isSettingsOpen = true
    }

    public func switchBackToAgyFromBanner() async {
        engineAuthRequired = nil
        await setActiveEngine(id: "agy")
    }

    public func setActiveEngine(id: String) async {
        if let target = engines.first(where: { $0.id == id }),
           (target.installed || id == "agy"),
           !target.hasCredentials {
            beginGuidedEngineAuth(engineId: id)
            return
        }

        if config.isDemoMode {
            if let target = engines.first(where: { $0.id == id }), target.installed || id == "agy" {
                activeEngineId = id
                if engineAuthRequired?.engineId == id || target.hasCredentials {
                    engineAuthRequired = nil
                }
                settingsTestStatus = tr("IA active : \(target.name) (mode démo)", "Active AI: \(target.name) (demo mode)")
            }
            return
        }
        isBusyEngine = true
        defer { isBusyEngine = false }
        do {
            let resp = try await client.setActiveEngine(id: id)
            if let list = resp.engines {
                engines = list
            }
            if !resp.ok && resp.code == "AUTH_REQUIRED" {
                let targetId = resp.engineId ?? id
                settingsTestStatus = resp.error
                    ?? tr("Connecte ton compte avant d'activer cette IA.", "Sign in before activating this AI.")
                beginGuidedEngineAuth(engineId: targetId, initialError: resp.error)
                return
            }
            if resp.ok {
                let nextActive = resp.active ?? id
                activeEngineId = nextActive
                if let activeEng = engines.first(where: { $0.id == nextActive }), activeEng.hasCredentials {
                    engineAuthRequired = nil
                }
                let label = engines.first(where: { $0.id == nextActive })?.name ?? nextActive
                settingsTestStatus = tr("IA basculée sur \(label).", "AI switched to \(label).")
            } else {
                settingsTestStatus = resp.error ?? tr("Impossible de changer d'IA.", "Could not switch AI.")
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func installEngine(id: String) async {
        installingEngineId = id
        defer { installingEngineId = nil }

        if config.isDemoMode {
            try? await Task.sleep(for: .milliseconds(500))
            engines = engines.map { eng in
                guard eng.id == id else { return eng }
                return AcpEngineInfo(
                    id: eng.id,
                    name: eng.name,
                    command: eng.command,
                    installed: true,
                    description: eng.description,
                    installable: eng.installable,
                    installing: false,
                    packageName: eng.packageName,
                    envKeyName: eng.envKeyName,
                    hasCredentials: eng.hasCredentials,
                    credentialHint: eng.credentialHint,
                    authMethod: eng.authMethod,
                    supportsOAuth: eng.supportsOAuth,
                    oauthLabel: eng.oauthLabel
                )
            }
            if let installedEng = engines.first(where: { $0.id == id }) {
                settingsTestStatus = tr(
                    "IA \(installedEng.name) installée sur ton serveur privé (mode démo).",
                    "AI \(installedEng.name) installed on your private server (demo mode)."
                )
                if !installedEng.hasCredentials {
                    beginGuidedEngineAuth(engineId: id)
                }
            }
            return
        }

        isBusyEngine = true
        defer { isBusyEngine = false }
        settingsTestStatus = tr("Installation de \(id) sur ton serveur privé…", "Installing \(id) on your private server…")
        do {
            let resp = try await client.installEngine(id: id)
            if let list = resp.engines { engines = list }
            else { await refreshEngines() }
            let target = engines.first(where: { $0.id == id })
            let name = target?.name ?? id
            if resp.ok {
                settingsTestStatus = tr("IA \(name) installée.", "AI \(name) installed.")
                if let target, !target.hasCredentials {
                    beginGuidedEngineAuth(engineId: id)
                }
            } else {
                settingsTestStatus = resp.error ?? tr("Échec de l'installation de \(name).", "Failed to install \(name).")
            }
        } catch {
            settingsTestStatus = tr("Échec : \(error.localizedDescription)", "Failed: \(error.localizedDescription)")
        }
    }

    @discardableResult
    public func saveEngineCredentials(id: String, apiKey: String, activate: Bool = true) async -> Bool {
        let clean = apiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else {
            engineAuthError = tr("Clé API requise.", "API key required.")
            settingsTestStatus = tr("Clé API requise.", "API key required.")
            return false
        }

        engineAuthError = nil

        if config.isDemoMode {
            let hint = Self.maskSecretHint(clean)
            engines = engines.map { eng in
                guard eng.id == id else { return eng }
                return AcpEngineInfo(
                    id: eng.id,
                    name: eng.name,
                    command: eng.command,
                    installed: eng.installed,
                    description: eng.description,
                    installable: eng.installable,
                    installing: eng.installing,
                    packageName: eng.packageName,
                    envKeyName: eng.envKeyName,
                    hasCredentials: true,
                    credentialHint: hint,
                    authMethod: "api_key",
                    supportsOAuth: eng.supportsOAuth,
                    oauthLabel: eng.oauthLabel
                )
            }
            if activate, let target = engines.first(where: { $0.id == id }), target.installed || id == "agy" {
                activeEngineId = id
            }
            if engineAuthRequired?.engineId == id { engineAuthRequired = nil }
            authSheetEngineId = nil
            engineAuthSuccessTrigger += 1
            settingsTestStatus = tr(
                "Clé API enregistrée et activée (mode démo · \(hint)).",
                "API key saved and activated (demo mode · \(hint))."
            )
            return true
        }

        isBusyEngine = true
        defer { isBusyEngine = false }
        do {
            let resp = try await client.saveEngineCredentials(id: id, apiKey: clean, activate: activate)
            if let list = resp.engines { engines = list }
            else { await refreshEngines() }
            if let nextActive = resp.active, !nextActive.isEmpty {
                activeEngineId = nextActive
            }
            if resp.ok {
                cancelEngineOAuth(closeLiveBrowser: true)
                if engineAuthRequired?.engineId == id || activeEngineId == id {
                    engineAuthRequired = nil
                }
                authSheetEngineId = nil
                engineAuthSuccessTrigger += 1
                let hint = resp.credentialHint ?? engines.first(where: { $0.id == id })?.credentialHint ?? tr("enregistrée", "saved")
                settingsTestStatus = tr(
                    "Clé API enregistrée et IA activée (\(hint)).",
                    "API key saved and AI activated (\(hint))."
                )
                return true
            }
            let errText = resp.error ?? tr("Impossible d'enregistrer la clé API.", "Could not save API key.")
            engineAuthError = errText
            settingsTestStatus = errText
            return false
        } catch {
            engineAuthError = error.localizedDescription
            settingsTestStatus = tr("Échec : \(error.localizedDescription)", "Failed: \(error.localizedDescription)")
            return false
        }
    }

    public func deleteEngineCredentials(id: String) async {
        if config.isDemoMode {
            engines = engines.map { eng in
                guard eng.id == id else { return eng }
                return AcpEngineInfo(
                    id: eng.id,
                    name: eng.name,
                    command: eng.command,
                    installed: eng.installed,
                    description: eng.description,
                    installable: eng.installable,
                    installing: eng.installing,
                    packageName: eng.packageName,
                    envKeyName: eng.envKeyName,
                    hasCredentials: false,
                    credentialHint: nil,
                    authMethod: "none",
                    supportsOAuth: eng.supportsOAuth,
                    oauthLabel: eng.oauthLabel
                )
            }
            if activeEngineId == id && id != "agy" {
                activeEngineId = "agy"
            }
            settingsTestStatus = tr("Identifiants supprimés (mode démo).", "Credentials removed (demo mode).")
            return
        }

        isBusyEngine = true
        defer { isBusyEngine = false }
        do {
            let resp = try await client.deleteEngineCredentials(id: id)
            if let list = resp.engines { engines = list }
            else { await refreshEngines() }
            if let nextActive = resp.active, !nextActive.isEmpty {
                activeEngineId = nextActive
            }
            settingsTestStatus = tr("Identifiants supprimés de ton serveur privé.", "Credentials removed from your private server.")
        } catch {
            settingsTestStatus = tr("Échec : \(error.localizedDescription)", "Failed: \(error.localizedDescription)")
        }
    }

    @discardableResult
    public func startEngineOAuth(engineId: String, openInBrowser: Bool) async -> EngineAuthStartResponse? {
        engineAuthPollTask?.cancel()
        engineAuthPollTask = nil
        engineAuthError = nil
        isStartingEngineAuth = true
        defer { isStartingEngineAuth = false }

        if config.isDemoMode {
            let badge: String
            switch engineId {
            case "codex": badge = "ChatGPT ✓"
            case "claude": badge = "Claude ✓"
            case "agy": badge = "Google ✓"
            default: badge = tr("Connecté ✓", "Connected ✓")
            }
            engines = engines.map { eng in
                guard eng.id == engineId else { return eng }
                return AcpEngineInfo(
                    id: eng.id,
                    name: eng.name,
                    command: eng.command,
                    installed: true,
                    description: eng.description,
                    installable: eng.installable,
                    installing: false,
                    packageName: eng.packageName,
                    envKeyName: eng.envKeyName,
                    hasCredentials: true,
                    credentialHint: badge,
                    authMethod: "oauth",
                    supportsOAuth: eng.supportsOAuth,
                    oauthLabel: eng.oauthLabel
                )
            }
            activeEngineId = engineId
            engineAuthRequired = nil
            authSheetEngineId = nil
            engineAuthSuccessTrigger += 1
            let name = engines.first(where: { $0.id == engineId })?.name ?? engineId
            settingsTestStatus = tr("IA \(name) connectée et activée (mode démo).", "AI \(name) connected and active (demo mode).")
            return EngineAuthStartResponse(
                ok: true,
                sessionId: "demo-oauth",
                engineId: engineId,
                authUrl: nil,
                openedInBrowser: false,
                browserAvailable: true,
                status: "completed"
            )
        }

        do {
            let resp = try await client.startEngineAuth(id: engineId, openInBrowser: openInBrowser)
            if !resp.ok {
                engineAuthError = resp.error
                    ?? tr("Impossible de démarrer la connexion OAuth pour cette IA.", "Could not start OAuth sign-in for this AI.")
                return resp
            }
            engineAuthSession = resp
            if let sessionId = resp.sessionId, !sessionId.isEmpty {
                startEngineAuthPolling(engineId: engineId, sessionId: sessionId)
            }
            return resp
        } catch {
            engineAuthError = error.localizedDescription
            return nil
        }
    }

    public func openEngineAuthInLiveBrowser() {
        stopLoopbackRelay()
        isGoogleSignInFlow = false
        isEngineAuthInLiveBrowser = true
        isLiveBrowserOpen = true
    }

    /// Starts phone-native OAuth via `SFSafariViewController` + strictly loopback `LoopbackOAuthRelay`
    /// so `http://localhost:<port>/auth/callback` auto-captures with zero Chrome error and zero copy-paste.
    public func startPhoneOAuth(engineId: String) async {
        stopLoopbackRelay()
        engineAuthShowManualFallback = false
        engineAuthError = nil

        guard let resp = await startEngineOAuth(engineId: engineId, openInBrowser: false), resp.ok else {
            return
        }
        if resp.status == "completed" {
            return
        }
        guard let rawUrl = resp.authUrl, let authUrl = URL(string: rawUrl) else {
            engineAuthShowManualFallback = true
            return
        }

        if let target = LoopbackOAuthRelay.parseRedirectTarget(from: rawUrl) {
            do {
                try loopbackRelay.start(target: target) { [weak self] capturedUrl in
                    Task { @MainActor [weak self] in
                        await self?.handleLoopbackCallback(engineId: engineId, capturedUrl: capturedUrl)
                    }
                }
                isLoopbackRelayActive = true
                engineAuthShowManualFallback = false
                safariAuthUrl = authUrl
            } catch {
                isLoopbackRelayActive = false
                engineAuthError = error.localizedDescription
                engineAuthShowManualFallback = true
            }
        } else {
            isLoopbackRelayActive = false
            engineAuthShowManualFallback = true
            safariAuthUrl = authUrl
        }
    }

    public func handlePhoneOAuthSafariDismissed() {
        stopLoopbackRelay()
    }

    public func stopLoopbackRelay() {
        isLoopbackRelayActive = false
        safariAuthUrl = nil
        loopbackRelay.stop()
    }

    private func handleLoopbackCallback(engineId: String, capturedUrl: String) async {
        stopLoopbackRelay()
        let ok = await completeEngineOAuth(engineId: engineId, callbackUrlOrCode: capturedUrl)
        if !ok {
            engineAuthShowManualFallback = true
        }
    }

    @discardableResult
    public func completeEngineOAuth(engineId: String, callbackUrlOrCode: String) async -> Bool {
        let clean = callbackUrlOrCode.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else {
            engineAuthError = tr("Colle l'URL de retour ou le code d'autorisation.", "Paste the callback URL or authorization code.")
            return false
        }
        guard let sessionId = engineAuthSession?.sessionId, !sessionId.isEmpty else {
            engineAuthError = tr("Session de connexion expirée. Relance la connexion.", "Sign-in session expired. Start again.")
            return false
        }

        isCompletingEngineAuth = true
        engineAuthError = nil
        defer { isCompletingEngineAuth = false }

        do {
            let resp = try await client.completeEngineAuth(
                id: engineId,
                sessionId: sessionId,
                callbackUrlOrCode: clean,
                activate: true
            )
            if resp.ok {
                finishEngineAuthSuccess(engineId: engineId, active: resp.active, engines: resp.engines)
                return true
            }
            engineAuthError = resp.error
                ?? tr("Impossible de valider ce lien. Vérifie l'URL copiée.", "Could not verify that link. Check the copied URL.")
            return false
        } catch {
            engineAuthError = error.localizedDescription
            return false
        }
    }

    public func checkEngineAuthOnceAndCloseLiveBrowser() async {
        let pendingId = engineAuthSession?.engineId
        let pendingSession = engineAuthSession?.sessionId
        if let pendingId, let pendingSession {
            if let status = try? await client.getEngineAuthStatus(id: pendingId, sessionId: pendingSession) {
                if status.status == "completed" {
                    finishEngineAuthSuccess(engineId: pendingId, active: status.active, engines: status.engines)
                    return
                }
                if status.status == "failed" || status.status == "expired" {
                    engineAuthPollTask?.cancel()
                    engineAuthPollTask = nil
                    engineAuthSession = nil
                    isEngineAuthInLiveBrowser = false
                    isLiveBrowserOpen = false
                    engineAuthError = status.error
                        ?? tr("La session de connexion a expiré.", "Sign-in session expired.")
                    authSheetEngineId = pendingId
                    focusEnginesInSettings = true
                    try? await Task.sleep(for: .milliseconds(420))
                    guard !Task.isCancelled, !isLiveBrowserOpen else { return }
                    isSettingsOpen = true
                    return
                }
            }
        }
        isEngineAuthInLiveBrowser = false
        isLiveBrowserOpen = false
        await refreshEngines()
    }

    public func cancelEngineOAuth(closeLiveBrowser: Bool = true) {
        stopLoopbackRelay()
        engineAuthShowManualFallback = false
        engineAuthPollTask?.cancel()
        engineAuthPollTask = nil
        let session = engineAuthSession
        engineAuthSession = nil
        isEngineAuthInLiveBrowser = false
        if closeLiveBrowser {
            isLiveBrowserOpen = false
        }
        if let engineId = session?.engineId, !engineId.isEmpty, !config.isDemoMode {
            let sid = session?.sessionId
            Task {
                try? await client.cancelEngineAuth(id: engineId, sessionId: sid)
            }
        }
    }

    private func startEngineAuthPolling(engineId: String, sessionId: String) {
        engineAuthPollTask?.cancel()
        engineAuthPollTask = Task { @MainActor [weak self] in
            guard let self else { return }
            for _ in 0 ..< 400 {
                try? await Task.sleep(for: .milliseconds(1500))
                guard !Task.isCancelled else { return }
                guard self.engineAuthSession?.sessionId == sessionId else { return }
                guard let status = try? await self.client.getEngineAuthStatus(id: engineId, sessionId: sessionId) else {
                    continue
                }
                switch status.status {
                case "completed":
                    self.finishEngineAuthSuccess(engineId: engineId, active: status.active, engines: status.engines)
                    return
                case "failed", "expired":
                    self.engineAuthPollTask = nil
                    self.engineAuthSession = nil
                    let wasInLiveBrowser = self.isEngineAuthInLiveBrowser
                    self.isEngineAuthInLiveBrowser = false
                    if wasInLiveBrowser {
                        self.isLiveBrowserOpen = false
                    }
                    self.engineAuthError = status.error
                        ?? tr("La connexion a expiré. Réessaie.", "Sign-in expired. Please try again.")
                    if wasInLiveBrowser {
                        self.authSheetEngineId = engineId
                        self.focusEnginesInSettings = true
                        try? await Task.sleep(for: .milliseconds(420))
                        guard !Task.isCancelled, !self.isLiveBrowserOpen else { return }
                        self.isSettingsOpen = true
                    }
                    return
                default:
                    continue
                }
            }
        }
    }

    private func finishEngineAuthSuccess(engineId: String, active: String?, engines updatedList: [AcpEngineInfo]?) {
        stopLoopbackRelay()
        engineAuthShowManualFallback = false
        engineAuthPollTask?.cancel()
        engineAuthPollTask = nil
        engineAuthSession = nil
        engineAuthError = nil
        isEngineAuthInLiveBrowser = false
        isLiveBrowserOpen = false
        if let updatedList {
            engines = updatedList
        } else {
            Task { await refreshEngines() }
        }
        if let active, !active.isEmpty {
            activeEngineId = active
        } else {
            activeEngineId = engineId
        }
        if engineAuthRequired?.engineId == engineId || activeEngineId == engineId {
            engineAuthRequired = nil
        }
        authSheetEngineId = nil
        engineAuthSuccessTrigger += 1
        let name = engines.first(where: { $0.id == engineId })?.name ?? engineId
        settingsTestStatus = tr("IA \(name) connectée et activée.", "AI \(name) connected and active.")
    }

    // MARK: - Omnichannel External Channels

    public func refreshChannels() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let list = try? await client.getChannels() {
            channels = list
        }
    }

    @discardableResult
    public func configureTelegramChannel(
        botToken: String,
        displayName: String? = nil,
        forwardWatchers: Bool = true,
        forwardSentinel: Bool = true
    ) async -> Bool {
        let cleanToken = botToken.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanName = displayName?.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanToken.isEmpty else {
            extensionStatusMessage = tr("Jeton BotFather Telegram requis.", "Telegram BotFather token required.")
            return false
        }

        if config.isDemoMode {
            let now = Int64(Date().timeIntervalSince1970 * 1000)
            let code = Self.generateDemoPairingCode()
            let ch = ExternalChannelView(
                id: "demo_telegram",
                kind: "telegram",
                displayName: (cleanName?.isEmpty == false) ? cleanName! : "Telegram · @ruzu_demo_bot",
                enabled: true,
                forwardWatchers: forwardWatchers,
                forwardSentinel: forwardSentinel,
                botUsername: "@ruzu_demo_bot",
                paired: false,
                pairedChatLabel: nil,
                pairingCode: code,
                pairingExpiresAt: now + 600_000,
                createdAt: now,
                updatedAt: now
            )
            channels.removeAll { $0.kind == "telegram" }
            channels.insert(ch, at: 0)
            extensionStatusMessage = tr(
                "Bot Telegram configuré (démo) · Envoie /pair \(code) à ton bot.",
                "Telegram bot configured (demo) · Send /pair \(code) to your bot."
            )
            return true
        }

        isBusyChannel = true
        extensionStatusMessage = tr("Vérification du bot Telegram sur ton serveur privé…", "Verifying Telegram bot on your private server…")
        defer { isBusyChannel = false }
        do {
            let req = TelegramSetupRequest(
                botToken: cleanToken,
                displayName: (cleanName?.isEmpty ?? true) ? nil : cleanName,
                forwardWatchers: forwardWatchers,
                forwardSentinel: forwardSentinel
            )
            let resp = try await client.configureTelegramChannel(req)
            if let list = resp.channels {
                channels = list
            } else {
                await refreshChannels()
            }
            if let code = resp.pairingCode, !code.isEmpty {
                extensionStatusMessage = tr(
                    "Bot Telegram connecté · Envoie /pair \(code) sur Telegram pour lier ton compte.",
                    "Telegram bot connected · Send /pair \(code) on Telegram to link your account."
                )
            } else {
                extensionStatusMessage = tr("Bot Telegram connecté sur ton serveur privé.", "Telegram bot connected on your private server.")
            }
            return true
        } catch {
            extensionStatusMessage = error.localizedDescription
            return false
        }
    }

    public func regenerateTelegramPairingCode() async {
        if config.isDemoMode {
            let now = Int64(Date().timeIntervalSince1970 * 1000)
            let newCode = Self.generateDemoPairingCode()
            channels = channels.map { ch in
                guard ch.kind == "telegram" else { return ch }
                var copy = ch
                copy.pairingCode = newCode
                copy.pairingExpiresAt = now + 600_000
                return copy
            }
            extensionStatusMessage = tr("Nouveau code d'appairage Telegram : \(newCode)", "New Telegram pairing code: \(newCode)")
            return
        }

        isBusyChannel = true
        defer { isBusyChannel = false }
        do {
            let resp = try await client.regenerateTelegramPairingCode()
            if let list = resp.channels { channels = list }
            else { await refreshChannels() }
            if let code = resp.pairingCode, !code.isEmpty {
                extensionStatusMessage = tr(
                    "Nouveau code d'appairage généré : \(code) (valable 10 min).",
                    "New pairing code generated: \(code) (valid for 10 min)."
                )
            }
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    @discardableResult
    public func addWebhookChannel(
        displayName: String,
        webhookUrl: String,
        secret: String? = nil,
        forwardWatchers: Bool = true,
        forwardSentinel: Bool = true
    ) async -> Bool {
        let cleanName = displayName.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanUrl = webhookUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanSecret = secret?.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanName.isEmpty, !cleanUrl.isEmpty else {
            extensionStatusMessage = tr("Nom et URL HTTPS du webhook requis.", "Webhook name and HTTPS URL required.")
            return false
        }

        if config.isDemoMode {
            let now = Int64(Date().timeIntervalSince1970 * 1000)
            let id = "demo_wh_\(now)"
            let generatedSecret = (cleanSecret?.isEmpty == false) ? cleanSecret! : "whsec_demo_\(String(now).suffix(8))"
            let inbound = "/api/channels/webhook/\(id)/inbound"
            let ch = ExternalChannelView(
                id: id,
                kind: "webhook",
                displayName: cleanName,
                enabled: true,
                forwardWatchers: forwardWatchers,
                forwardSentinel: forwardSentinel,
                webhookUrl: cleanUrl,
                inboundPath: inbound,
                createdAt: now,
                updatedAt: now
            )
            channels.append(ch)
            lastWebhookSigningSecret = generatedSecret
            lastWebhookInboundPath = inbound
            extensionStatusMessage = tr(
                "Webhook « \(cleanName) » ajouté (mode démo · signé).",
                "Webhook \"\(cleanName)\" added (demo mode · signed)."
            )
            return true
        }

        isBusyChannel = true
        extensionStatusMessage = tr("Configuration du canal Webhook sur ton serveur privé…", "Setting up Webhook channel on your private server…")
        defer { isBusyChannel = false }
        do {
            let req = WebhookSetupRequest(
                displayName: cleanName,
                webhookUrl: cleanUrl,
                secret: (cleanSecret?.isEmpty ?? true) ? nil : cleanSecret,
                forwardWatchers: forwardWatchers,
                forwardSentinel: forwardSentinel
            )
            let resp = try await client.addWebhookChannel(req)
            if let list = resp.channels { channels = list }
            else { await refreshChannels() }
            lastWebhookSigningSecret = resp.signingSecret
            lastWebhookInboundPath = resp.inboundPath
            extensionStatusMessage = tr(
                "Webhook « \(cleanName) » connecté et sécurisé.",
                "Webhook \"\(cleanName)\" connected and secured."
            )
            return true
        } catch {
            extensionStatusMessage = error.localizedDescription
            return false
        }
    }

    public func updateChannel(
        id: String,
        enabled: Bool? = nil,
        forwardWatchers: Bool? = nil,
        forwardSentinel: Bool? = nil
    ) async {
        if config.isDemoMode {
            channels = channels.map { ch in
                guard ch.id == id else { return ch }
                var copy = ch
                if let enabled { copy.enabled = enabled }
                if let forwardWatchers { copy.forwardWatchers = forwardWatchers }
                if let forwardSentinel { copy.forwardSentinel = forwardSentinel }
                return copy
            }
            return
        }
        do {
            let resp = try await client.updateChannel(
                id: id,
                enabled: enabled,
                forwardWatchers: forwardWatchers,
                forwardSentinel: forwardSentinel
            )
            if let list = resp.channels { channels = list }
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    public func deleteChannel(id: String) async {
        if config.isDemoMode {
            channels.removeAll { $0.id == id }
            extensionStatusMessage = tr("Canal supprimé (démo).", "Channel removed (demo).")
            return
        }
        do {
            let resp = try await client.deleteChannel(id: id)
            if let list = resp.channels { channels = list }
            else { channels.removeAll { $0.id == id } }
            extensionStatusMessage = tr("Canal déconnecté et secrets purgés.", "Channel disconnected and secrets cleared.")
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    // MARK: - Deep Links, Universal Links & Notifications

    public func handleDeepLink(_ destination: RuzuDestination) async {
        switch destination {
        case let .pair(rawUri):
            await pairFromQrPayload(rawUri)
            return
        case let .oauthCallback(url):
            await handleOAuthCallbackUrl(url)
            return
        default:
            break
        }

        guard config.isConfigured || config.isDemoMode else {
            pendingDestination = destination
            return
        }

        closeAllSheets()
        switch destination {
        case .pair, .oauthCallback:
            break
        case let .thread(id):
            await selectThread(id: id)
        case let .approval(id):
            await openApprovalById(id)
        case .liveBrowser:
            isLiveBrowserOpen = true
        case .routines:
            isRoutinesOpen = true
        case .extensions:
            isExtensionsOpen = true
        case let .memory(tabIndex):
            memoryActivityInitialTab = max(0, min(2, tabIndex))
            isMemoryActivityOpen = true
        case let .settings(focusEngines):
            focusEnginesInSettings = focusEngines
            isSettingsOpen = true
        case .permissions:
            isPermissionsOpen = true
        case let .share(text):
            if !text.isEmpty {
                pendingSharedText = text
            }
            consumeSharedInbox()
        case .voice:
            shouldStartVoiceDictation = true
        }
    }

    private func closeAllSheets() {
        isThreadsOpen = false
        isLiveBrowserOpen = false
        isEngineAuthInLiveBrowser = false
        isExtensionsOpen = false
        isMemoryActivityOpen = false
        isRoutinesOpen = false
        isSettingsOpen = false
        isPermissionsOpen = false
        isQrScannerOpen = false
        focusEnginesInSettings = false
        authSheetEngineId = nil
    }

    private func openApprovalById(_ id: String) async {
        if activeVaultApproval?.id == id { return }
        if config.isDemoMode {
            let now = Int64(Date().timeIntervalSince1970 * 1000)
            activeVaultApproval = VaultApprovalRequest(
                id: id,
                kind: "choice",
                domain: "sentinel",
                tabUrl: "",
                title: tr("Validation · Envoi d'email", "Approval · Send Email"),
                reason: tr("Ruzu attend ta validation Sentinel :", "Ruzu is waiting for your Sentinel approval:"),
                promptHint: tr("Ruzu souhaite envoyer cet email via Gmail :", "Ruzu wants to send this email via Gmail:"),
                matchCode: nil,
                digits: nil,
                choices: [
                    VaultChoiceOption(id: "approve", label: tr("Envoyer l'email", "Send email"), description: tr("Envoi immédiat via Gmail", "Send immediately via Gmail"), secondary: false),
                    VaultChoiceOption(id: "draft", label: tr("Enregistrer en brouillon", "Save as draft"), description: tr("Aucun envoi — tu pourras relire avant", "Won't send — you can review first"), secondary: false)
                ],
                previewFields: [
                    VaultPreviewField(label: tr("À", "To"), value: tr("alex@exemple.fr", "alex@example.com")),
                    VaultPreviewField(label: tr("Objet", "Subject"), value: tr("Point projet de demain", "Tomorrow's project sync"))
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
            approvalPromptHint = tr("Ruzu souhaite envoyer cet email via Gmail :", "Ruzu wants to send this email via Gmail:")
            return
        }

        if let list = try? await client.getPendingVaultApprovals() {
            let target = list.first(where: { $0.id == id }) ?? list.first
            if let approval = target {
                let step = stepForApprovalKind(approval.kind)
                activeVaultApproval = approval
                approvalStep = step
                approvalPromptHint = approval.promptHint ?? (step != "credentials" ? approval.reason : nil)
                if step == "2fa_push" {
                    Task { await pollPushApproval(id: approval.id) }
                }
            }
        }
    }

    private func flushPendingDestinationIfNeeded() async {
        guard let dest = pendingDestination else { return }
        pendingDestination = nil
        await handleDeepLink(dest)
    }

    private func maybePromptNotificationsAfterPairing() async {
        guard config.isConfigured && !config.isDemoMode else { return }
        guard !store.hasShownNotificationRationale() else { return }
        await permissions.refreshAll()
        if permissions.notifications == .notDetermined {
            showNotificationRationale = true
        }
    }

    public func acceptNotificationRationale() async {
        showNotificationRationale = false
        store.setShownNotificationRationale(true)
        _ = await permissions.requestNotifications()
    }

    public func dismissNotificationRationale() {
        showNotificationRationale = false
        store.setShownNotificationRationale(true)
    }

    public func sendTestPush() async {
        isTestingPush = true
        pushTestStatus = nil
        defer { isTestingPush = false }

        if config.isDemoMode {
            await permissions.refreshAll()
            guard permissions.notifications.isActive else {
                pushTestStatus = tr(
                    "Active d'abord les notifications iOS ci-dessus pour recevoir le test.",
                    "Enable iOS notifications above first to receive the test."
                )
                return
            }
            let content = UNMutableNotificationContent()
            content.title = tr("Ruzu · Test de notification", "Ruzu · Test Notification")
            content.body = tr("Les notifications temps réel fonctionnent !", "Real-time notifications are working!")
            content.sound = .default
            content.categoryIdentifier = RuzuNotificationCategory.watcher
            content.userInfo = [
                "type": "test",
                "deepLink": "ruzu://permissions"
            ]
            let trigger = UNTimeIntervalNotificationTrigger(timeInterval: 1, repeats: false)
            let req = UNNotificationRequest(identifier: "ruzu-test-\(UUID().uuidString)", content: content, trigger: trigger)
            do {
                try await UNUserNotificationCenter.current().add(req)
                pushTestStatus = tr("Notification test locale programmée (mode démo) !", "Local test notification scheduled (demo mode)!")
            } catch {
                pushTestStatus = tr("Échec du test local : \(error.localizedDescription)", "Local test failed: \(error.localizedDescription)")
            }
            return
        }

        do {
            let resp = try await client.sendTestPush()
            if resp.sent.total > 0 {
                var parts: [String] = []
                if resp.sent.apns > 0 { parts.append("APNs: \(resp.sent.apns)") }
                if resp.sent.fcm > 0 { parts.append("FCM: \(resp.sent.fcm)") }
                if resp.sent.web > 0 { parts.append("Web: \(resp.sent.web)") }
                if resp.sent.telegram > 0 { parts.append("Telegram: \(resp.sent.telegram)") }
                if resp.sent.webhook > 0 { parts.append("Webhook: \(resp.sent.webhook)") }
                pushTestStatus = tr(
                    "Notification test envoyée (\(parts.joined(separator: " · "))).",
                    "Test notification sent (\(parts.joined(separator: " · ")))."
                )
            } else if let details = resp.details, !details.isEmpty {
                pushTestStatus = details
            } else {
                pushTestStatus = tr(
                    "Requête transmise · vérifie que les notifications sont activées sur cet appareil.",
                    "Request sent · verify that notifications are enabled on this device."
                )
            }
        } catch {
            pushTestStatus = tr("Échec du test push : \(error.localizedDescription)", "Push test failed: \(error.localizedDescription)")
        }
    }

    private static func maskSecretHint(_ secret: String) -> String {
        if secret.count <= 8 {
            return String(secret.prefix(2)) + "…**"
        }
        return "\(secret.prefix(4))…\(secret.suffix(4))"
    }

    private static func generateDemoPairingCode() -> String {
        let chars = Array("ABCDEFGHJKLMNPQRSTUVWXYZ23456789")
        let suffix = (0..<6).map { _ in chars.randomElement() ?? "X" }
        return "RUZU-\(String(suffix))"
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
            extensionStatusMessage = tr("Google Workspace connecté (mode démo).", "Google Workspace connected (demo mode).")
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
                extensionStatusMessage = tr("URL OAuth invalide.", "Invalid OAuth URL.")
            }
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    public func startMcpOAuth(preset: String?, name: String?, url: String?, autonomy: String = "ask_before_write") async {
        if config.isDemoMode {
            extensionStatusMessage = tr("Connexion 1-clic disponible dès que tu connectes ton serveur privé Ruzu.", "1-click sign-in is available once you connect your private Ruzu server.")
            return
        }
        isBusyConnector = true
        extensionStatusMessage = tr("Préparation de la connexion…", "Preparing sign-in…")
        defer { isBusyConnector = false }
        do {
            let cleanPreset = (preset?.isEmpty == false && preset != "custom") ? preset : nil
            let resp = try await client.startMcpOAuth(
                McpOAuthStartRequest(
                    preset: cleanPreset,
                    name: name?.trimmingCharacters(in: .whitespacesAndNewlines),
                    url: url?.trimmingCharacters(in: .whitespacesAndNewlines),
                    autonomy: autonomy
                )
            )
            if let authUrl = URL(string: resp.authorizeUrl) {
                extensionStatusMessage = tr("Autorisation \(resp.displayName ?? "service") ouverte…", "Opening \(resp.displayName ?? "service") authorization…")
                await UIApplication.shared.open(authUrl)
            } else {
                extensionStatusMessage = resp.error ?? tr("URL d'autorisation invalide.", "Invalid authorization URL.")
            }
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    public func refreshGatewayOverview() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        if let ov = try? await client.getGatewayOverview() {
            gatewayOverview = ov
        }
    }

    public func bridgeEngineMcp(engineId: String, mcpName: String) async {
        guard !config.isDemoMode && config.isConfigured else { return }
        isBusyConnector = true
        defer { isBusyConnector = false }
        do {
            let resp = try await client.bridgeEngineMcp(engineId: engineId, mcpName: mcpName)
            if let ov = resp.overview { gatewayOverview = ov }
            extensionStatusMessage = tr("\(mcpName) partagé sur toutes tes IA.", "\(mcpName) shared across all your AIs.")
            await refreshConnectors()
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    public func removeBridgedStdio(id: String) async {
        guard !config.isDemoMode && config.isConfigured else { return }
        isBusyConnector = true
        defer { isBusyConnector = false }
        do {
            let resp = try await client.removeBridgedStdio(id: id)
            if let ov = resp.overview { gatewayOverview = ov }
            extensionStatusMessage = tr("Connecteur partagé retiré.", "Shared connector removed.")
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
        let provider = (map["provider"] ?? "google").lowercased()
        let isMcp = provider == "mcp"
        let serviceLabel = isMcp ? tr("du service", "service") : "Google Workspace"
        let status = map["status"] ?? ""
        let code = map["code"] ?? ""
        let state = map["state"] ?? ""
        let oauthError = map["error"] ?? ""

        if status == "error" || !oauthError.isEmpty {
            if !isSettingsOpen { isExtensionsOpen = true }
            extensionStatusMessage = tr(
                "Connexion \(serviceLabel) annulée\(oauthError.isEmpty ? "" : " (\(oauthError))").",
                "\(serviceLabel.capitalized) connection canceled\(oauthError.isEmpty ? "" : " (\(oauthError))")."
            )
            return
        }
        if status == "connected" {
            if !isSettingsOpen { isExtensionsOpen = true }
            extensionStatusMessage = isMcp
                ? tr("Service connecté et partagé sur toutes tes IA.", "Service connected and shared across all your AIs.")
                : tr("Google Workspace connecté directement sur ton serveur privé.", "Google Workspace connected directly on your private server.")
            await refreshConnectors()
            await refreshGatewayOverview()
            return
        }
        if !code.isEmpty && !state.isEmpty {
            isBusyConnector = true
            if !isSettingsOpen { isExtensionsOpen = true }
            extensionStatusMessage = tr("Finalisation sécurisée sur ton serveur privé…", "Finishing securely on your private server…")
            defer { isBusyConnector = false }
            do {
                let resp = isMcp
                    ? try await client.exchangeMcpOAuth(state: state, code: code)
                    : try await client.exchangeGoogleConnectorOAuth(state: state, code: code)
                if let list = resp.connectors { connectors = list }
                extensionStatusMessage = isMcp
                    ? tr("\(resp.connector?.displayName ?? "Service") connecté · partagé sur toutes tes IA.", "\(resp.connector?.displayName ?? "Service") connected · shared across all your AIs.")
                    : tr("Google Workspace connecté · accès chiffrés sur ton serveur privé.", "Google Workspace connected · tokens encrypted on your private server.")
                await refreshGatewayOverview()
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
            extensionStatusMessage = tr("Boîte \(request.email) connectée (mode démo).", "Mailbox \(request.email) connected (demo mode).")
            return
        }
        isBusyConnector = true
        extensionStatusMessage = tr("Vérification IMAP/SMTP sur ton serveur privé…", "Verifying IMAP/SMTP on your private server…")
        defer { isBusyConnector = false }
        do {
            let resp = try await client.configureEmailImap(request)
            if let list = resp.connectors { connectors = list }
            extensionStatusMessage = tr("Boîte email connectée et chiffrée sur ton serveur privé.", "Email account connected and encrypted on your private server.")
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
            extensionStatusMessage = tr("Connecteur déconnecté (démo).", "Connector disconnected (demo).")
            return
        }
        do {
            let resp = try await client.disconnectConnector(id: id)
            if let list = resp.connectors { connectors = list }
            extensionStatusMessage = tr("Connecteur déconnecté et jetons purgés.", "Connector disconnected and tokens cleared.")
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
        isSettingsOpen = false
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
                replyText = tr(
                    "Brouillon enregistré (démo) dans Gmail pour **alex@exemple.fr** · *« Point projet de demain »*. Aucun email n'a été envoyé.",
                    "Draft saved (demo) in Gmail for **alex@example.com** · *\"Tomorrow's project sync\"*. No email was sent."
                )
            } else if isSentinel && choiceId == "approve_session" {
                replyText = tr(
                    "Email envoyé (démo) à **alex@exemple.fr** · *« Point projet de demain »* et autorisation accordée pour 30 min sur cette tâche.",
                    "Email sent (demo) to **alex@example.com** · *\"Tomorrow's project sync\"* and approval granted for 30 min on this task."
                )
                sentinelSessions.removeAll { $0.connectorId == "google_workspace" }
                sentinelSessions.append(
                    SentinelSessionView(
                        connectorId: "google_workspace",
                        displayName: "Google Workspace (Gmail)",
                        expiresAt: now + 1_800_000,
                        remainingSeconds: 1800
                    )
                )
                syncWidgetSnapshot()
            } else if isSentinel {
                replyText = tr(
                    "Email envoyé (démo) à **alex@exemple.fr** · *« Point projet de demain »* après validation Sentinel.",
                    "Email sent (demo) to **alex@example.com** · *\"Tomorrow's project sync\"* after Sentinel approval."
                )
            } else {
                replyText = tr(
                    "C'est fait (démo) : méthode **« \(label) »** sélectionnée pour **\(approval.domain)**. Sur ton serveur privé Ruzu, je finalise ensuite la connexion et la 2FA automatiquement.",
                    "All set (demo): **\"\(label)\"** selected for **\(approval.domain)**. On your private Ruzu server, I then complete the sign-in and 2FA automatically."
                )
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
                        title: choiceId == "draft"
                            ? tr("Enregistré en brouillon Gmail", "Saved as Gmail draft")
                            : tr("Email envoyé via Gmail", "Email sent via Gmail"),
                        detail: tr("alex@exemple.fr · Point projet de demain", "alex@example.com · Tomorrow's project sync"),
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
            extensionStatusMessage = tr("\(domain) déconnecté (démo).", "\(domain) disconnected (demo).")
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

    private func dismissAccountsSheetsBeforeModal() async {
        let hadOpenSheet = isExtensionsOpen || isSettingsOpen
        isExtensionsOpen = false
        isSettingsOpen = false
        if hadOpenSheet {
            try? await Task.sleep(for: .milliseconds(420))
        }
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
                isSettingsOpen = false
            }
        } catch {
            extensionStatusMessage = error.localizedDescription
        }
    }

    public func connectGoogleWithNativeAuth(email: String, password: String) async {
        let cleanEmail = email.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanEmail.isEmpty else { return }
        isConnectingGoogle = true
        extensionStatusMessage = tr("Connexion à Google en cours…", "Signing in to Google…")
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
            extensionStatusMessage = nil
            await dismissAccountsSheetsBeforeModal()
            isLiveBrowserOpen = true
            isGoogleSignInFlow = true
        } catch {
            _ = try? await client.finishGoogleAuth()
            isGoogleSignInFlow = false
            extensionStatusMessage = error.localizedDescription
        }
    }

    public func openGoogleSignInInLiveBrowser() async {
        _ = try? await client.startGoogleAuth()
        await dismissAccountsSheetsBeforeModal()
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
            activeVaultApproval = nil
            approvalFeedbackMessage = nil
            await dismissAccountsSheetsBeforeModal()
            mobileWebLoginApproval = approval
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
                approvalFeedbackMessage = outcome.error ?? tr(
                    "Aucun mot de passe trouvé dans Google Password Manager. Utilise le formulaire natif ci-dessous.",
                    "No password found in Google Password Manager. Use the native form below."
                )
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
            approvalFeedbackMessage = resp.error ?? resp.promptHint ?? tr("Identifiants refusés.", "Credentials rejected.")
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

    private func persistActiveMainCache() {
        guard !config.isDemoMode, !config.serverUrl.isEmpty, activeThreadId == "main" else { return }
        let url = config.serverUrl
        let snapshot = messages
        let hasMore = hasMoreMessages
        let oldest = oldestLoadedMessageId
        let cache = messageCache
        Task.detached(priority: .utility) {
            cache.save(
                serverUrl: url,
                threadId: "main",
                messages: snapshot,
                hasMore: hasMore,
                nextBeforeId: oldest
            )
        }
    }

    private func mergeRecentMessagesPage(_ page: MessagesResponse) {
        if let cap = page.steeringCapability, !cap.isEmpty {
            steeringCapability = cap
        }
        if let queued = page.queuedMessages {
            queuedMessages = queued
        }
        if let active = page.activeRun, !active.runId.isEmpty {
            isSending = true
            streamingRunId = active.runId
            if streamingText.isEmpty { streamingText = active.text }
            if streamingThought.isEmpty { streamingThought = active.thought }
            if streamingTools.isEmpty { streamingTools = active.tools }
        }

        let incoming = page.messages
        if incoming.isEmpty {
            messages = []
            hasLoadedMessages = true
            hasMoreMessages = false
            oldestLoadedMessageId = nil
            return
        }
        if messages.isEmpty {
            messages = incoming
            hasLoadedMessages = true
            hasMoreMessages = page.hasMore ?? false
            oldestLoadedMessageId = page.nextBeforeId ?? incoming.first?.id
            return
        }
        let oldestIncomingId = incoming[0].id
        let overlaps = messages.contains(where: { $0.id >= oldestIncomingId })
        if !overlaps {
            messages = incoming
            hasLoadedMessages = true
            hasMoreMessages = page.hasMore ?? false
            oldestLoadedMessageId = page.nextBeforeId ?? incoming.first?.id
            return
        }
        let olderPreserved = messages.filter { $0.id < oldestIncomingId }
        var seen = Set<Int64>()
        var combined: [ChatMessage] = []
        for m in olderPreserved + incoming {
            if seen.insert(m.id).inserted {
                combined.append(m)
            }
        }
        combined.sort { $0.id < $1.id }
        messages = combined
        hasLoadedMessages = true
        if !olderPreserved.isEmpty {
            oldestLoadedMessageId = oldestLoadedMessageId ?? olderPreserved.first?.id
        } else {
            hasMoreMessages = page.hasMore ?? false
            oldestLoadedMessageId = page.nextBeforeId ?? combined.first?.id
        }
    }

    public func refreshHealthAndMessages() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        let tid = activeThreadId
        do {
            health = try await client.getHealth()
            let page = try await client.getMessagesPage(threadId: tid, limit: messagesPageSize)
            if activeThreadId == tid {
                mergeRecentMessagesPage(page)
                persistActiveMainCache()
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func loadOlderMessages() async {
        guard !config.isDemoMode && config.isConfigured else { return }
        guard !isLoadingOlderMessages && hasMoreMessages else { return }
        guard let cursor = oldestLoadedMessageId ?? messages.first?.id else { return }
        let tid = activeThreadId
        isLoadingOlderMessages = true
        defer { isLoadingOlderMessages = false }
        do {
            let page = try await client.getMessagesPage(threadId: tid, limit: messagesPageSize, beforeId: cursor)
            guard activeThreadId == tid else { return }
            var seen = Set<Int64>()
            var combined: [ChatMessage] = []
            for m in page.messages + messages {
                if seen.insert(m.id).inserted {
                    combined.append(m)
                }
            }
            combined.sort { $0.id < $1.id }
            messages = combined
            let nextMore = (page.hasMore ?? false) && !page.messages.isEmpty
            hasMoreMessages = nextMore
            oldestLoadedMessageId = nextMore ? (page.nextBeforeId ?? combined.first?.id) : nil
        } catch {
            // Non-blocking: user can scroll up again to retry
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
            syncWidgetSnapshot()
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
        let displayText = text.isEmpty ? tr("(Image envoyée)", "(Image sent)") : text
        let clientMessageId = UUID().uuidString
        let wasAlreadySending = isSending
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let optimistic = ChatMessage(
            id: -(nowMs * 1000 + Int64.random(in: 1 ... 999)),
            threadId: targetThreadId,
            role: "user",
            text: displayText,
            images: images,
            clientMessageId: clientMessageId,
            deliveryStatus: "sending",
            createdAt: nowMs
        )

        pendingImages = []
        appendUnique(optimistic)
        isSending = true
        errorMessage = nil

        do {
            let resp = try await client.sendMessageAsync(
                text: displayText,
                images: images,
                threadId: targetThreadId,
                clientMessageId: clientMessageId
            )
            if let cap = resp.steeringCapability, !cap.isEmpty {
                steeringCapability = cap
            }
            if activeThreadId == targetThreadId {
                var persisted = resp.userMessage
                persisted.deliveryStatus = resp.delivery == "started"
                    ? (resp.userMessage.deliveryStatus ?? "sent")
                    : resp.delivery
                appendUnique(persisted)
                if resp.delivery == "cancelled" {
                    isSending = false
                    resetStreaming()
                } else if let rid = resp.runId, !rid.isEmpty, streamingRunId == nil {
                    streamingRunId = rid
                }
            }
        } catch {
            if let idx = messages.firstIndex(where: { $0.clientMessageId == clientMessageId }) {
                messages[idx].deliveryStatus = "cancelled"
            }
            if !wasAlreadySending {
                isSending = false
            }
            errorMessage = error.localizedDescription
        }
    }

    public func prioritizeQueuedMessage(_ queueId: String) async {
        guard !queueId.isEmpty else { return }
        do {
            try await client.prioritizeQueuedMessage(queueId: queueId)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    public func cancelQueuedMessage(_ queueId: String) async {
        guard !queueId.isEmpty else { return }
        do {
            try await client.cancelQueuedMessage(queueId: queueId)
        } catch {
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
            try await client.cancelRun(threadId: activeThreadId)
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
        if PairingUriParser.parse(trimmed) != nil {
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
        Task {
            await refreshAll()
            if let token = latestApnsToken {
                await registerApnsToken(token)
            }
            await flushPendingDestinationIfNeeded()
        }
    }

    public func pairFromQrPayload(_ rawPayload: String) async {
        guard let parsed = PairingUriParser.parse(rawPayload) else {
            isPairing = false
            onboardingStatus = tr(
                "QR code non reconnu. Scanne le QR affiché par ton serveur privé Ruzu.",
                "Unrecognized QR code. Scan the QR code shown by your private Ruzu server."
            )
            return
        }
        isPairing = true
        onboardingStatus = tr("Couplage sécurisé avec \(parsed.serverUrl)…", "Pairing securely with \(parsed.serverUrl)…")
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
            if let token = latestApnsToken {
                await registerApnsToken(token)
            }
            await flushPendingDestinationIfNeeded()
            await maybePromptNotificationsAfterPairing()
        } catch {
            isPairing = false
            onboardingStatus = tr("Échec du couplage : \(error.localizedDescription)", "Pairing failed: \(error.localizedDescription)")
        }
    }

    public func connectManualVm(urlOrPairUri: String, authToken: String) async {
        let trimmed = urlOrPairUri.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            onboardingStatus = tr("URL de ton serveur privé requise.", "Server URL required.")
            return
        }
        if PairingUriParser.parse(trimmed) != nil {
            await pairFromQrPayload(trimmed)
            return
        }
        let normalized = HubUrlHelper.normalizeBaseUrl(trimmed)
        guard PairingUriParser.isValidVmUrl(normalized) else {
            onboardingStatus = tr("URL HTTPS invalide (ex. https://203-0-113-42.sslip.io).", "Invalid HTTPS URL (e.g. https://203-0-113-42.sslip.io).")
            return
        }
        isPairing = true
        onboardingStatus = tr("Vérification de ton serveur privé…", "Checking your private server…")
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
            if let token = latestApnsToken {
                await registerApnsToken(token)
            }
            await flushPendingDestinationIfNeeded()
            await maybePromptNotificationsAfterPairing()
        } catch {
            isPairing = false
            onboardingStatus = tr("Échec : \(error.localizedDescription)", "Failed: \(error.localizedDescription)")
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
        Task { await flushPendingDestinationIfNeeded() }
    }

    public func exitToOnboarding() {
        client.stopWebSocket()
        store.clearToOnboarding()
        let fresh = store.load()
        config = fresh
        client.config = fresh
        messageCache.clear()
        messages = []
        hasLoadedMessages = false
        hasMoreMessages = false
        oldestLoadedMessageId = nil
        isLoadingOlderMessages = false
        threads = []
        activeThreadId = "main"
        demoMessagesByThread = [:]
        artifacts = []
        routinePresets = []
        remoteMcpPresets = []
        channels = []
        engines = []
        activeEngineId = "agy"
        stopLoopbackRelay()
        engineAuthShowManualFallback = false
        engineAuthPollTask?.cancel()
        engineAuthPollTask = nil
        engineAuthRequired = nil
        authSheetEngineId = nil
        engineAuthSession = nil
        engineAuthError = nil
        isEngineAuthInLiveBrowser = false
        sentinelSessions = []
        userProfile = UserProfile()
        notificationPrefs = QuietHoursConfig()
        routineRunsById = [:]
        crossThreadSearchResults = []
        liveBrowserPreviewImage = nil
        isLiveBrowserPreviewRedacted = false
        lastSpokenTriggerMessage = nil
        activeVaultApproval = nil
        isSettingsOpen = false
        isPermissionsOpen = false
        pushTestStatus = nil
        lastWebhookSigningSecret = nil
        lastWebhookInboundPath = nil
        onboardingStatus = nil
        syncWidgetSnapshot()
    }

    private func applyDemoSeed() {
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        wsState = .connected
        activeThreadId = "main"
        hasLoadedMessages = true
        hasMoreMessages = false
        oldestLoadedMessageId = nil
        isLoadingOlderMessages = false
        lastSpokenTriggerMessage = nil
        health = HealthResponse(
            ok: true,
            serverName: tr("Ruzu Démo", "Ruzu Demo"),
            acpReady: true,
            browserReady: true,
            authMode: "demo",
            sessionId: nil,
            push: PushStatus(
                apnsConfigured: true,
                fcmConfigured: true,
                relayConfigured: true,
                webPushConfigured: true,
                registeredDevices: 1,
                webSubscriptions: 1
            )
        )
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
                description: tr("Gmail, Agenda, Drive, Docs et Sheets via API native.", "Gmail, Calendar, Drive, Docs, and Sheets via native API."),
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
                displayName: tr("Email universel (IMAP / SMTP)", "Universal Email (IMAP / SMTP)"),
                description: tr("Gmail, iCloud, Outlook, OVH Mail, Fastmail — sans limite.", "Gmail, iCloud, Outlook, OVH Mail, Fastmail — no limits."),
                connected: false,
                enabled: false,
                autonomy: "ask_before_write",
                accountLabel: nil,
                authMode: "imap_smtp",
                capabilities: [tr("Recherche", "Search"), tr("Lecture", "Read"), tr("Brouillons", "Drafts"), tr("Envoi SMTP", "Send SMTP")],
                toolsCount: 4,
                updatedAt: 0
            ),
            ConnectorView(
                id: "web_fetch",
                kind: "web_fetch",
                displayName: tr("Lecture Web rapide", "Fast Web Reader"),
                description: tr("Lit articles, docs et JSON instantanément sans ouvrir le navigateur.", "Reads articles, docs, and JSON instantly without launching the browser."),
                connected: true,
                enabled: true,
                autonomy: "autonomous",
                accountLabel: tr("Intégré · Zéro configuration", "Built-in · Zero setup"),
                authMode: "none",
                capabilities: [tr("HTML → Texte", "HTML → Text"), "JSON"],
                toolsCount: 1,
                updatedAt: now
            )
        ]
        emailPresets = [
            EmailPreset(id: "gmail", label: tr("Gmail (Mot de passe d'application)", "Gmail (App password)"), imapHost: "imap.gmail.com", imapPort: 993, imapSecure: true, smtpHost: "smtp.gmail.com", smtpPort: 465, smtpSecure: true),
            EmailPreset(id: "icloud", label: "iCloud Mail", imapHost: "imap.mail.me.com", imapPort: 993, imapSecure: true, smtpHost: "smtp.mail.me.com", smtpPort: 587, smtpSecure: false),
            EmailPreset(id: "outlook", label: "Outlook / Office 365", imapHost: "outlook.office365.com", imapPort: 993, imapSecure: true, smtpHost: "smtp.office365.com", smtpPort: 587, smtpSecure: false),
            EmailPreset(id: "ovh", label: "OVHcloud Mail", imapHost: "ssl0.ovh.net", imapPort: 993, imapSecure: true, smtpHost: "ssl0.ovh.net", smtpPort: 465, smtpSecure: true),
            EmailPreset(id: "fastmail", label: "Fastmail", imapHost: "imap.fastmail.com", imapPort: 993, imapSecure: true, smtpHost: "smtp.fastmail.com", smtpPort: 465, smtpSecure: true)
        ]
        remoteMcpPresets = [
            RemoteMcpPreset(id: "notion", name: "Notion", description: tr("Pages, bases de données et recherche workspace.", "Pages, databases, and workspace search."), defaultUrl: "https://mcp.notion.com/mcp", authHint: tr("Jeton d'intégration interne Notion (ntn_…)", "Notion internal integration token (ntn_…)"), docsUrl: "https://developers.notion.com"),
            RemoteMcpPreset(id: "github", name: "GitHub", description: tr("Dépôts, issues, pull requests et recherche code.", "Repositories, issues, pull requests, and code search."), defaultUrl: "https://api.githubcopilot.com/mcp/", authHint: tr("Personal Access Token GitHub (ghp_…)", "GitHub Personal Access Token (ghp_…)"), docsUrl: "https://github.com/settings/tokens"),
            RemoteMcpPreset(id: "linear", name: "Linear", description: tr("Issues, projets, cycles et roadmaps produit.", "Issues, projects, cycles, and product roadmaps."), defaultUrl: "https://mcp.linear.app/mcp", authHint: tr("Clé API Linear (lin_api_…)", "Linear API key (lin_api_…)"), docsUrl: "https://linear.app/settings/api"),
            RemoteMcpPreset(id: "slack", name: "Slack", description: tr("Canaux, messages et recherche dans l'équipe.", "Channels, messages, and team search."), defaultUrl: "https://mcp.slack.com/mcp", authHint: tr("Bot / User OAuth Token Slack (xoxb-…)", "Slack Bot / User OAuth token (xoxb-…)"), docsUrl: "https://api.slack.com"),
            RemoteMcpPreset(id: "zapier", name: "Zapier", description: tr("Déclenche tes automatisations Zapier.", "Trigger your Zapier automations."), defaultUrl: "https://mcp.zapier.com/api/mcp/mcp", authHint: tr("Clé Bearer Zapier", "Zapier Bearer key"), docsUrl: "https://zapier.com/mcp"),
            RemoteMcpPreset(id: "custom", name: tr("Personnalisé", "Custom"), description: tr("N'importe quel service compatible Streamable HTTP HTTPS.", "Any Streamable HTTP HTTPS compatible service."), defaultUrl: "https://", authHint: tr("Jeton Bearer optionnel selon ton service", "Optional Bearer token for your service"), docsUrl: nil)
        ]

        let mainMessages = [
            ChatMessage(
                id: 1,
                threadId: "main",
                role: "assistant",
                text: tr(
                    "Bienvenue dans la démo **Ruzu** (`ruzu.me`) — ton gardien IA dans ta maison numérique privée.\n\nExplore ta **Mémoire privée** (Profil & Style, Consolidation), les **Sessions Sentinel 30 min**, les **Heures calmes & Digest matinal**, la **Recherche multi-fils** et les raccourcis natifs iOS.",
                    "Welcome to the **Ruzu** demo (`ruzu.me`) — your AI Keeper in your private digital home.\n\nExplore your **Private Memory** (Profile & Style, Consolidation), **30-min Sentinel sessions**, **Quiet Hours & Morning Digest**, **Cross-thread search**, and native iOS shortcuts."
                ),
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
                text: tr(
                    "Objectif actif : **Veille voyage Japon**.\n\nJ'ai comparé les vols directs Paris → Tokyo en octobre (à partir de **780 € A/R** avec Air France / JAL) et exporté le tableau **`comparatif-vols.csv`** dans ton onglet **Fichiers**.",
                    "Active goal: **Japan trip tracker**.\n\nI compared direct Paris → Tokyo flights in October (starting at **€780 round-trip** on Air France / JAL) and exported **`flight-comparison.csv`** to your **Files** tab."
                ),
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
                title: tr("Fil principal", "Main thread"),
                kind: "chat",
                status: "active",
                goalSummary: "",
                pinned: true,
                messageCount: mainMessages.count,
                lastMessagePreview: tr("Bienvenue dans la démo Ruzu…", "Welcome to the Ruzu demo…"),
                createdAt: now - 86_400_000,
                updatedAt: now - 300_000
            ),
            ThreadRecord(
                id: "demo_goal_japan",
                title: tr("Veille voyage Japon", "Japan trip tracker"),
                kind: "goal",
                status: "active",
                goalSummary: tr(
                    "Suivre les vols directs Paris → Tokyo en octobre et comparer les hôtels à Kyoto.",
                    "Track direct Paris → Tokyo flights in October and compare Kyoto hotels."
                ),
                pinned: false,
                messageCount: japanMessages.count,
                lastMessagePreview: tr(
                    "Comparatif vols Paris-Tokyo exporté dans Fichiers.",
                    "Paris–Tokyo flight comparison exported to Files."
                ),
                createdAt: now - 43_200_000,
                updatedAt: now - 1_800_000
            )
        ]

        routinePresets = [
            RoutinePreset(
                id: "proactive_inbox",
                name: tr("Veille Emails importants", "Important Emails Watcher"),
                description: tr(
                    "Surveille les emails non lus toutes les 15 min et alerte uniquement en cas d'urgence.",
                    "Checks unread emails every 15 min and alerts only when something is urgent."
                ),
                kind: "watcher",
                cron: "*/15 * * * *",
                notifyOnlyIfRelevant: true,
                prompt: tr(
                    "Vérifie mes emails non lus récents. S'il y a un email urgent ou actionnable non déjà signalé, fais un résumé concis et propose une action. Sinon réponds exactement [NOTHING_NEW].",
                    "Check my recent unread emails. If there is an urgent or actionable email not yet reported, summarize it concisely and propose an action. Otherwise reply exactly [NOTHING_NEW]."
                ),
                icon: "mail"
            ),
            RoutinePreset(
                id: "calendar_heads_up",
                name: tr("Rappel Agenda imminent", "Upcoming Meeting Heads-up"),
                description: tr(
                    "Prépare tes réunions dans les 60 prochaines minutes sans jamais relancer deux fois.",
                    "Preps your meetings in the next 60 minutes without ever pinging twice."
                ),
                kind: "watcher",
                cron: "*/15 * * * *",
                notifyOnlyIfRelevant: true,
                prompt: tr(
                    "Vérifie mon agenda des 60 prochaines minutes. Si un événement imminent n'a pas encore été préparé, donne un brief rapide. Sinon réponds [NOTHING_NEW].",
                    "Check my calendar for the next 60 minutes. If an upcoming event hasn't been briefed yet, provide a quick brief. Otherwise reply [NOTHING_NEW]."
                ),
                icon: "calendar"
            ),
            RoutinePreset(
                id: "morning_brief",
                name: tr("Brief matinal", "Morning Brief"),
                description: tr(
                    "Chaque matin ouvré à 8h : priorité emails, agenda du jour et points clés.",
                    "Every weekday at 8:00 AM: priority emails, today's calendar, and key items."
                ),
                kind: "recurring",
                cron: "0 8 * * 1-5",
                notifyOnlyIfRelevant: false,
                prompt: tr(
                    "Prépare mon brief matinal concis : emails importants, rendez-vous du jour et priorités.",
                    "Prepare my concise morning brief: important emails, today's meetings, and priorities."
                ),
                icon: "sun"
            ),
            RoutinePreset(
                id: "web_watcher",
                name: tr("Veille page web / prix", "Web Page / Price Watcher"),
                description: tr(
                    "Suit une page web toutes les 4h et ne te notifie que si quelque chose a changé.",
                    "Tracks a web page every 4 hours and notifies you only when something changes."
                ),
                kind: "watcher",
                cron: "0 */4 * * *",
                notifyOnlyIfRelevant: true,
                prompt: tr(
                    "Consulte la page suivie et compare avec le dernier état enregistré. Si un prix ou une disponibilité a changé, préviens-moi. Sinon réponds [NOTHING_NEW].",
                    "Check the tracked page and compare with the last saved state. If a price or availability changed, let me know. Otherwise reply [NOTHING_NEW]."
                ),
                icon: "globe"
            )
        ]

        routines = [
            RoutineRecord(
                id: "demo_routine_1",
                name: tr("Brief matinal", "Morning Brief"),
                cron: "0 8 * * 1-5",
                prompt: tr("Résume mes emails prioritaires et mes rendez-vous du jour.", "Summarize my priority emails and today's meetings."),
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
                name: tr("Veille Emails importants", "Important Emails Watcher"),
                cron: "*/15 * * * *",
                prompt: tr("Vérifie les emails urgents et réponds [NOTHING_NEW] si rien de nouveau.", "Check urgent emails and reply [NOTHING_NEW] if there's nothing new."),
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
                title: tr("Synthèse emails prioritaires", "Priority emails summary"),
                filename: tr("synthese-mails.md", "priority-emails.md"),
                mimeType: "text/markdown",
                sizeBytes: 1_842,
                downloadUrl: "/api/artifacts/demo_art_1/download",
                createdAt: now - 3_600_000
            ),
            ArtifactRecord(
                id: "demo_art_2",
                threadId: "demo_goal_japan",
                title: tr("Comparatif vols Paris–Tokyo", "Paris–Tokyo flight comparison"),
                filename: tr("comparatif-vols.csv", "flight-comparison.csv"),
                mimeType: "text/csv",
                sizeBytes: 2_460,
                downloadUrl: "/api/artifacts/demo_art_2/download",
                createdAt: now - 1_800_000
            )
        ]

        activeEngineId = "agy"
        engines = [
            AcpEngineInfo(
                id: "agy",
                name: "Gemini / AGY",
                command: "agy",
                installed: true,
                description: tr("IA par défaut, optimisée pour Ruzu", "Default AI, optimized for Ruzu"),
                installable: false,
                installing: false,
                packageName: nil,
                envKeyName: nil,
                hasCredentials: true,
                credentialHint: "Google ✓",
                authMethod: "oauth",
                supportsOAuth: true,
                oauthLabel: tr("Compte Google (AGY)", "Google Account (AGY)")
            ),
            AcpEngineInfo(
                id: "claude",
                name: "Claude Code",
                command: "claude-code-acp",
                installed: true,
                description: tr("Anthropic Claude sur ton serveur privé", "Anthropic Claude on your private server"),
                installable: true,
                installing: false,
                packageName: "@zed-industries/claude-code-acp",
                envKeyName: "ANTHROPIC_API_KEY",
                hasCredentials: true,
                credentialHint: "sk-a…9f2b",
                authMethod: "api_key",
                supportsOAuth: true,
                oauthLabel: tr("Compte Claude", "Claude Account")
            ),
            AcpEngineInfo(
                id: "codex",
                name: "OpenAI Codex",
                command: "codex-acp",
                installed: false,
                description: tr("OpenAI ChatGPT / Codex sur ton serveur privé", "OpenAI ChatGPT / Codex on your private server"),
                installable: true,
                installing: false,
                packageName: "@zed-industries/codex-acp",
                envKeyName: "OPENAI_API_KEY",
                hasCredentials: false,
                credentialHint: nil,
                authMethod: "none",
                supportsOAuth: true,
                oauthLabel: "ChatGPT (Plus / Pro)"
            ),
            AcpEngineInfo(
                id: "opencode",
                name: "OpenCode",
                command: "opencode",
                installed: false,
                description: tr("Assistant open-source multi-modèles", "Open-source multi-model assistant"),
                installable: true,
                installing: false,
                packageName: "opencode-ai",
                envKeyName: "OPENROUTER_API_KEY",
                hasCredentials: false,
                credentialHint: nil,
                authMethod: "none",
                supportsOAuth: false,
                oauthLabel: nil
            )
        ]

        channels = [
            ExternalChannelView(
                id: "demo_telegram",
                kind: "telegram",
                displayName: "Telegram · @ruzu_demo_bot",
                enabled: true,
                forwardWatchers: true,
                forwardSentinel: true,
                botUsername: "@ruzu_demo_bot",
                paired: false,
                pairedChatLabel: nil,
                pairingCode: "RUZU-84K2M9",
                pairingExpiresAt: now + 600_000,
                createdAt: now - 3_600_000,
                updatedAt: now - 600_000
            ),
            ExternalChannelView(
                id: "demo_webhook",
                kind: "webhook",
                displayName: tr("Bridge WhatsApp / n8n", "WhatsApp / n8n Bridge"),
                enabled: true,
                forwardWatchers: true,
                forwardSentinel: false,
                webhookUrl: tr("https://hooks.exemple.fr/ruzu-whatsapp", "https://hooks.example.com/ruzu-whatsapp"),
                inboundPath: "/api/channels/webhook/demo_webhook/inbound",
                createdAt: now - 7_200_000,
                updatedAt: now - 1_200_000
            )
        ]

        userProfile = UserProfile(
            displayName: tr("Étienne", "Alex"),
            tone: tr("Direct et concis", "Direct and concise"),
            language: L10n.isFr ? "fr" : "en",
            timezone: L10n.isFr ? "Europe/Paris" : "America/New_York",
            emailSignature: tr("Bien cordialement,\nÉtienne", "Best regards,\nAlex"),
            workContext: tr("Fondateur produit & tech · voyages réguliers Paris–Tokyo", "Product & tech founder · frequent Paris–Tokyo traveler"),
            preferencesSummary: tr("Privilégier les vols directs le matin et les réponses structurées sur mobile.", "Prefer direct morning flights and concise structured answers on mobile."),
            updatedAt: now - 3_600_000
        )

        sentinelSessions = [
            SentinelSessionView(
                connectorId: "google_workspace",
                displayName: "Google Workspace (Gmail)",
                expiresAt: now + 1_440_000,
                remainingSeconds: 1440
            )
        ]

        notificationPrefs = QuietHoursConfig(
            enabled: true,
            startHour: 22,
            startMinute: 30,
            endHour: 7,
            endMinute: 30,
            timezone: L10n.isFr ? "Europe/Paris" : "America/New_York",
            allowSentinelUrgent: true,
            digestPendingCount: 2
        )

        routineRunsById = [
            "demo_watcher_1": RoutineRunsResponse(
                runs: [
                    RoutineRunRecord(
                        id: 301,
                        routineId: "demo_watcher_1",
                        status: "silent",
                        suppressed: true,
                        summary: tr("Aucun nouvel email urgent détecté.", "No new urgent emails detected."),
                        durationMs: 840,
                        createdAt: now - 900_000
                    ),
                    RoutineRunRecord(
                        id: 300,
                        routineId: "demo_watcher_1",
                        status: "ok",
                        suppressed: false,
                        summary: tr("Alerte envoyée : facture client urgente d'Alex.", "Alert sent: urgent client invoice from Alex."),
                        durationMs: 1_240,
                        createdAt: now - 5_400_000
                    ),
                    RoutineRunRecord(
                        id: 299,
                        routineId: "demo_watcher_1",
                        status: "silent",
                        suppressed: true,
                        summary: tr("Boîte calme, rien à signaler.", "Quiet inbox, nothing to report."),
                        durationMs: 690,
                        createdAt: now - 9_000_000
                    )
                ],
                stats: RoutineRunStats(total: 12, alerts: 2, silent: 10)
            ),
            "demo_routine_1": RoutineRunsResponse(
                runs: [
                    RoutineRunRecord(
                        id: 210,
                        routineId: "demo_routine_1",
                        status: "ok",
                        suppressed: false,
                        summary: tr("3 emails prioritaires et 2 rendez-vous synthétisés.", "3 priority emails and 2 meetings summarized."),
                        durationMs: 2_310,
                        createdAt: now - 7_200_000
                    )
                ],
                stats: RoutineRunStats(total: 5, alerts: 5, silent: 0)
            )
        ]

        memories = [
            MemoryRecord(
                id: "demo_mem_1",
                category: "preference",
                content: tr("Réponses concises en français, orientées action sur mobile.", "Concise, action-oriented answers on mobile."),
                source: "agent",
                createdAt: now - 172_800_000,
                updatedAt: now - 172_800_000,
                pinned: true,
                confidence: 1.0,
                lastAccessedAt: now - 3_600_000
            ),
            MemoryRecord(
                id: "demo_mem_2",
                category: "instruction",
                content: tr("Toujours demander une validation Sentinel avant d'envoyer un email.", "Always ask for Sentinel approval before sending an email."),
                source: "user",
                createdAt: now - 86_400_000,
                updatedAt: now - 86_400_000,
                pinned: true,
                confidence: 1.0,
                lastAccessedAt: now - 1_800_000
            ),
            MemoryRecord(
                id: "demo_mem_3",
                category: "preference",
                content: tr("Privilégie les vols directs le matin pour Paris → Tokyo.", "Prefer direct morning flights for Paris → Tokyo."),
                source: "agent",
                createdAt: now - 43_200_000,
                updatedAt: now - 43_200_000,
                pinned: false,
                confidence: 0.94,
                lastAccessedAt: now - 7_200_000
            ),
            MemoryRecord(
                id: "demo_mem_4",
                category: "preference",
                content: tr("Privilégie les vols directs le matin pour Paris → Tokyo", "Prefer direct morning flights for Paris → Tokyo"),
                source: "agent",
                createdAt: now - 36_000_000,
                updatedAt: now - 36_000_000,
                pinned: false,
                confidence: 0.88,
                lastAccessedAt: nil
            )
        ]
        activityLog = [
            ActivityLogRecord(
                id: 104,
                category: "sentinel",
                toolName: "gmail_send",
                title: tr("Session Sentinel 30 min accordée", "30-min Sentinel session granted"),
                detail: tr("Google Workspace (Gmail) · autorisé par l'utilisateur", "Google Workspace (Gmail) · approved by user"),
                status: "approved",
                createdAt: now - 360_000,
                threadId: "main",
                engineId: "agy",
                durationMs: 45
            ),
            ActivityLogRecord(
                id: 103,
                category: "browser",
                toolName: "browser_navigate",
                title: tr("Comparaison vols Paris → Tokyo", "Paris → Tokyo flight comparison"),
                detail: tr("https://www.airfrance.fr · capture tarif octobre", "https://www.airfrance.com · October fare check"),
                status: "ok",
                createdAt: now - 1_800_000,
                threadId: "demo_goal_japan",
                engineId: "claude",
                durationMs: 1_920
            ),
            ActivityLogRecord(
                id: 102,
                category: "routine",
                toolName: "routine_run",
                title: tr("Routine · Brief matinal", "Routine · Morning Brief"),
                detail: tr("3 emails prioritaires et 2 rendez-vous synthétisés.", "3 priority emails and 2 meetings summarized."),
                status: "ok",
                createdAt: now - 7_200_000,
                threadId: "main",
                engineId: "agy",
                durationMs: 2_310
            ),
            ActivityLogRecord(
                id: 101,
                category: "connector",
                toolName: "web_fetch",
                title: tr("Lecture web", "Web read"),
                detail: "https://ruzu.me",
                status: "ok",
                createdAt: now - 14_400_000,
                threadId: "main",
                engineId: "agy",
                durationMs: 310
            )
        ]
        syncWidgetSnapshot()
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
                title: tr("Validation · Envoi d'email", "Approval · Send Email"),
                reason: tr("Ruzu souhaite envoyer cet email via Gmail :", "Ruzu wants to send this email via Gmail:"),
                promptHint: tr("Ruzu souhaite envoyer cet email via Gmail :", "Ruzu wants to send this email via Gmail:"),
                matchCode: nil,
                digits: nil,
                choices: [
                    VaultChoiceOption(id: "approve", label: tr("Envoyer l'email", "Send email"), description: tr("Envoi immédiat via Gmail", "Send immediately via Gmail"), secondary: false),
                    VaultChoiceOption(id: "approve_session", label: tr("Autoriser pour cette tâche (30 min)", "Approve for this task (30 min)"), description: tr("Ne plus redemander pendant 30 min", "Don't ask again for 30 min"), secondary: false),
                    VaultChoiceOption(id: "draft", label: tr("Enregistrer en brouillon", "Save as draft"), description: tr("Aucun envoi — tu pourras relire avant", "Won't send — you can review first"), secondary: false)
                ],
                previewFields: [
                    VaultPreviewField(label: tr("À", "To"), value: tr("alex@exemple.fr", "alex@example.com")),
                    VaultPreviewField(label: tr("Objet", "Subject"), value: tr("Point projet de demain", "Tomorrow's project sync")),
                    VaultPreviewField(label: tr("Aperçu", "Preview"), value: tr("Bonjour Alex, je te confirme notre appel demain à 10h. À très vite !", "Hi Alex, confirming our call tomorrow at 10 AM. Talk soon!"))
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
            approvalPromptHint = tr("Ruzu souhaite envoyer cet email via Gmail :", "Ruzu wants to send this email via Gmail:")
        } else if lower.contains("connect") || lower.contains("eleven") || lower.contains("login") {
            isSending = false
            activeVaultApproval = VaultApprovalRequest(
                id: "demo-choice-\(now)",
                kind: "choice",
                domain: "elevenlabs.io",
                tabUrl: "https://elevenlabs.io/app/sign-in",
                title: tr("Connexion à ElevenLabs", "Sign in to ElevenLabs"),
                reason: tr("Choisis ta méthode de connexion préférée :", "Choose your preferred sign-in method:"),
                promptHint: tr("Choisis ta méthode de connexion :", "Choose your sign-in method:"),
                matchCode: nil,
                digits: nil,
                choices: [
                    VaultChoiceOption(id: "gpm", label: tr("Continuer avec Google Password Manager", "Continue with Google Password Manager"), description: tr("Remplissage automatique sécurisé", "Secure autofill"), secondary: false),
                    VaultChoiceOption(id: "google_sso", label: tr("Se connecter avec Google (Google Sign-In)", "Sign in with Google"), description: tr("Compte Google connecté", "Connected Google account"), secondary: true),
                    VaultChoiceOption(id: "manual", label: tr("Saisir mes identifiants", "Enter my credentials"), description: tr("Depuis ton iPhone", "From your iPhone"), secondary: true)
                ],
                previewFields: nil,
                secondaryLabel: tr("Autres moyens de se connecter", "Other ways to sign in"),
                allowCancel: true,
                suggestedEmail: nil,
                gpmEnabled: true,
                hubPublicKeySpkiB64: "",
                hubPublicKeyRawB64: "",
                createdAt: now,
                expiresAt: now + 300_000
            )
            approvalStep = "choice"
            approvalPromptHint = tr("Choisis ta méthode de connexion :", "Choose your sign-in method:")
        } else {
            isSending = false
            let reply = ChatMessage(
                id: now + 1,
                threadId: tid,
                role: "assistant",
                text: tr(
                    "Reçu en mode démo dans **\(activeThreadTitle)** ! Sur ton serveur privé **Ruzu**, j'agis en autonomie avec tes services connectés et l'IA de ton choix.\n\nAppuie sur **Connecter mon serveur →** en haut pour scanner ton QR code.",
                    "Received in demo mode in **\(activeThreadTitle)**! On your private **Ruzu** server, I work autonomously with your connected services and your AI of choice.\n\nTap **Connect my server →** above to scan your QR code."
                ),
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
            settingsTestStatus = tr("URL de ton serveur privé requise.", "Your private server URL is required.")
            return
        }
        settingsTestStatus = tr("Test en cours…", "Testing connection…")
        let probe = HubClient(
            config: HubConfig(
                serverUrl: HubUrlHelper.normalizeBaseUrl(trimmed),
                authToken: authToken.trimmingCharacters(in: .whitespacesAndNewlines)
            )
        )
        do {
            let h = try await probe.getHealth()
            _ = try await probe.getMessages()
            let aiState = h.acpReady ? tr("IA prête", "AI ready") : tr("IA…", "AI…")
            let browser = h.browserReady ? tr("Navigateur prêt", "Browser ready") : tr("Navigateur…", "Browser…")
            settingsTestStatus = tr("Connexion réussie · \(aiState) · \(browser)", "Connected · \(aiState) · \(browser)")
        } catch {
            settingsTestStatus = tr("Échec : \(error.localizedDescription)", "Failed: \(error.localizedDescription)")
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
            hasLoadedMessages = true
            hasMoreMessages = false
            oldestLoadedMessageId = nil
            isLoadingOlderMessages = false
            if tid == "main" {
                messageCache.clear()
            }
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
                        text: tr(
                            "**\(r.name)** exécutée (démo) : aucune action bloquante détectée.",
                            "**\(r.name)** ran (demo): no blocking action detected."
                        ),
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
        latestApnsToken = token
        guard config.isConfigured && !config.isDemoMode else { return }
        try? await client.registerPushToken(token, deviceId: config.deviceId)
    }

    private func handle(_ event: WsEvent) {
        switch event {
        case let .ready(acpReady, steeringCap):
            steeringCapability = steeringCap
            health = HealthResponse(
                ok: true,
                acpReady: acpReady,
                browserReady: health?.browserReady ?? false,
                authMode: health?.authMode ?? "tailnet",
                sessionId: health?.sessionId,
                push: health?.push
            )
        case let .chatUserMessage(threadId, message):
            guard threadId == activeThreadId else { return }
            appendUnique(message)
        case let .chatDelivery(threadId, messageId, clientMessageId, delivery):
            guard threadId == activeThreadId else { return }
            if let idx = messages.firstIndex(where: { msg in
                (messageId != nil && msg.id == messageId) ||
                    (clientMessageId != nil && !clientMessageId!.isEmpty && msg.clientMessageId == clientMessageId)
            }) {
                messages[idx].deliveryStatus = delivery
            }
        case let .chatQueueUpdated(threadId, items):
            guard threadId == activeThreadId else { return }
            queuedMessages = items
        case let .chatCancelled(_, threadId):
            guard threadId == activeThreadId else { return }
            isSending = false
            resetStreaming()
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
            let lower = error.lowercased()
            if lower.contains("authentication required")
                || lower.contains("unauthorized")
                || lower.contains("not authenticated")
                || lower.contains("login required")
                || lower.contains("invalid api key") {
                let current = engines.first(where: { $0.id == activeEngineId })
                engineAuthRequired = EngineAuthRequiredAlert(
                    engineId: activeEngineId,
                    engineName: current?.name ?? activeEngineId,
                    supportsOAuth: current?.supportsOAuth ?? false,
                    oauthLabel: current?.oauthLabel,
                    envKeyName: current?.envKeyName
                )
                Task { await refreshEngines() }
            } else {
                errorMessage = error
            }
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
            syncWidgetSnapshot()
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
            if let alert = engineAuthRequired,
               let matching = list.first(where: { $0.id == alert.engineId }),
               matching.hasCredentials {
                engineAuthRequired = nil
            }
        case let .engineAuthRequired(alert):
            engineAuthRequired = alert
            Task { await refreshEngines() }
        case let .engineAuthCompleted(engineId, active, _, list):
            if let list { engines = list }
            if let active, !active.isEmpty { activeEngineId = active }
            if engineAuthSession?.engineId == engineId || isEngineAuthInLiveBrowser || authSheetEngineId == engineId {
                finishEngineAuthSuccess(engineId: engineId, active: active, engines: list)
            } else if engineAuthRequired?.engineId == engineId {
                engineAuthRequired = nil
            }
        case let .channelsUpdated(list):
            channels = list
        case let .profileUpdated(profile):
            userProfile = profile
        case let .sentinelSessionsUpdated(sessions):
            sentinelSessions = sessions
            syncWidgetSnapshot()
        case let .notificationPrefsUpdated(prefs):
            notificationPrefs = prefs
        case let .threadReset(threadId):
            if threadId == activeThreadId {
                messages = []
                hasLoadedMessages = true
                hasMoreMessages = false
                oldestLoadedMessageId = nil
                isLoadingOlderMessages = false
                if threadId == "main" {
                    messageCache.clear()
                }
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
            let csv = tr(
                """
                Compagnie,Trajet,Dates,Escales,Prix_EUR
                Air France,CDG -> HND,12 Oct - 24 Oct,Direct,845
                Japan Airlines,CDG -> HND,13 Oct - 25 Oct,Direct,780
                ANA,CDG -> HND,14 Oct - 26 Oct,Direct,815
                """,
                """
                Airline,Route,Dates,Stops,Price_EUR
                Air France,CDG -> HND,Oct 12 - Oct 24,Direct,845
                Japan Airlines,CDG -> HND,Oct 13 - Oct 25,Direct,780
                ANA,CDG -> HND,Oct 14 - Oct 26,Direct,815
                """
            )
            return Data(csv.utf8)
        }
        let md = tr(
            """
            # \(artifact.title)

            Généré par Ruzu (mode démo).

            - **Alex (Projet)** — Confirmation appel demain à 10h
            - **Facture Cloud** — Échéance dans 5 jours (aucune action urgente)
            - **Agenda** — 2 réunions préparées dans Google Calendar
            """,
            """
            # \(artifact.title)

            Generated by Ruzu (demo mode).

            - **Alex (Project)** — Call confirmed for tomorrow at 10 AM
            - **Cloud Invoice** — Due in 5 days (no urgent action)
            - **Calendar** — 2 meetings prepped in Google Calendar
            """
        )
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
        if let idx = messages.firstIndex(where: { $0.id == message.id }) {
            messages[idx] = message
            persistActiveMainCache()
            return
        }
        if let cid = message.clientMessageId, !cid.isEmpty,
           let idx = messages.firstIndex(where: { $0.clientMessageId == cid }) {
            messages[idx] = message
            persistActiveMainCache()
            return
        }
        messages.append(message)
        hasLoadedMessages = true
        if oldestLoadedMessageId == nil {
            oldestLoadedMessageId = message.id
        }
        persistActiveMainCache()
    }

    private func demoMemoriesExportData(format: String) -> Data {
        if format == "json" {
            struct ExportBundle: Encodable {
                let exportedAt: Int64
                let profile: UserProfile
                let memories: [MemoryRecord]
            }
            let bundle = ExportBundle(
                exportedAt: Int64(Date().timeIntervalSince1970 * 1000),
                profile: userProfile,
                memories: memories
            )
            let encoder = JSONEncoder()
            encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
            return (try? encoder.encode(bundle)) ?? Data("{}".utf8)
        }
        var lines: [String] = [tr("# Mémoire privée Ruzu", "# Ruzu Private Memory"), ""]
        if !userProfile.displayName.isEmpty || !userProfile.tone.isEmpty {
            lines.append(tr("## Profil & Style", "## Profile & Style"))
            if !userProfile.displayName.isEmpty { lines.append(tr("- Nom : \(userProfile.displayName)", "- Name: \(userProfile.displayName)")) }
            if !userProfile.tone.isEmpty { lines.append(tr("- Ton : \(userProfile.tone)", "- Tone: \(userProfile.tone)")) }
            if !userProfile.workContext.isEmpty { lines.append(tr("- Contexte : \(userProfile.workContext)", "- Context: \(userProfile.workContext)")) }
            if !userProfile.preferencesSummary.isEmpty { lines.append(tr("- Préférences : \(userProfile.preferencesSummary)", "- Preferences: \(userProfile.preferencesSummary)")) }
            lines.append("")
        }
        lines.append(tr("## Souvenirs (\(memories.count))", "## Memories (\(memories.count))"))
        for mem in memories {
            let pin = mem.pinned ? tr(" [épinglé]", " [pinned]") : ""
            lines.append("- **[\(mem.category)]**\(pin) \(mem.content)")
        }
        return Data(lines.joined(separator: "\n").utf8)
    }

    private func demoActivityCsvData() -> Data {
        func escapeCsv(_ raw: String) -> String {
            var val = raw.replacingOccurrences(of: "\r\n", with: " ").replacingOccurrences(of: "\n", with: " ")
            if let first = val.first, ["=", "+", "-", "@", "\t", "\r"].contains(first) {
                val = "'" + val
            }
            let escaped = val.replacingOccurrences(of: "\"", with: "\"\"")
            return "\"\(escaped)\""
        }
        var rows = ["id,created_at,category,status,tool_name,title,detail,thread_id,engine_id,duration_ms"]
        for item in activityLog {
            rows.append([
                String(item.id),
                String(item.createdAt),
                escapeCsv(item.category),
                escapeCsv(item.status),
                escapeCsv(item.toolName),
                escapeCsv(item.title),
                escapeCsv(item.detail),
                escapeCsv(item.threadId ?? ""),
                escapeCsv(item.engineId ?? ""),
                item.durationMs.map(String.init) ?? ""
            ].joined(separator: ","))
        }
        return Data(rows.joined(separator: "\n").utf8)
    }

    private func resetStreaming() {
        streamingRunId = nil
        streamingText = ""
        streamingThought = ""
        streamingTools = []
        liveBrowserPreviewImage = nil
        isLiveBrowserPreviewRedacted = false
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
