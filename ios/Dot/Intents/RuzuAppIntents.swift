import AppIntents
import Foundation

extension Notification.Name {
    static let ruzuIntentTriggered = Notification.Name("me.ruzu.app.intentTriggered")
}

struct AskRuzuIntent: AppIntent {
    static let title: LocalizedStringResource = "Ask Ruzu"
    static let description: IntentDescription? = IntentDescription("Ask a question or hand off a task to Ruzu, your AI Keeper.")
    static let openAppWhenRun: Bool = true

    @Parameter(
        title: "Request",
        requestValueDialog: IntentDialog("What would you like to ask Ruzu?")
    )
    var prompt: String

    init() {}

    init(prompt: String) {
        self.prompt = prompt
    }

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        let clean = prompt.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else {
            return .result(dialog: IntentDialog("\(tr("Ruzu est prêt.", "Ruzu is ready."))"))
        }
        SharedInboxStore.shared.setPendingIntentAction(
            PendingIntentAction(deepLink: "ruzu://thread/main", autoSendPrompt: clean)
        )
        NotificationCenter.default.post(name: .ruzuIntentTriggered, object: nil)
        return .result(dialog: IntentDialog("\(tr("J'envoie ta demande à Ruzu.", "Sending your request to Ruzu."))"))
    }
}

struct StartRuzuVoiceIntent: AppIntent {
    static let title: LocalizedStringResource = "Talk to Ruzu"
    static let description: IntentDescription? = IntentDescription("Open Ruzu directly in voice dictation mode (iPhone Action Button ready).")
    static let openAppWhenRun: Bool = true

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        SharedInboxStore.shared.setPendingIntentAction(
            PendingIntentAction(deepLink: "ruzu://voice")
        )
        NotificationCenter.default.post(name: .ruzuIntentTriggered, object: nil)
        return .result(dialog: IntentDialog("\(tr("Ruzu t'écoute.", "Ruzu is listening."))"))
    }
}

struct CheckRuzuWatchersIntent: AppIntent {
    static let title: LocalizedStringResource = "Ruzu Watchers"
    static let description: IntentDescription? = IntentDescription("Check the status of your proactive watchers and routines on Ruzu.")
    static let openAppWhenRun: Bool = false

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        let cfg = KeychainStore().load()
        if cfg.isConfigured && !cfg.isDemoMode && !cfg.serverUrl.isEmpty {
            let client = HubClient(config: cfg)
            if let routines = try? await client.listRoutines() {
                let active = routines.filter { $0.enabled }
                let watchers = active.filter { $0.kind == "watcher" || $0.notifyOnlyIfRelevant }
                let summary: String
                if active.isEmpty {
                    summary = tr(
                        "Aucune veille ou routine active sur ton serveur privé Ruzu.",
                        "No active watchers or routines on your private Ruzu server."
                    )
                } else {
                    let names = active.prefix(3).map { $0.name }.joined(separator: ", ")
                    summary = tr(
                        "Tu as \(active.count) automatisation\(active.count > 1 ? "s" : "") active\(active.count > 1 ? "s" : "") dont \(watchers.count) veille\(watchers.count > 1 ? "s" : "") silencieuse\(watchers.count > 1 ? "s" : "") : \(names).",
                        "You have \(active.count) active automation\(active.count == 1 ? "" : "s"), including \(watchers.count) silent watcher\(watchers.count == 1 ? "" : "s"): \(names)."
                    )
                }
                let prev = SharedInboxStore.shared.loadWidgetSnapshot()
                SharedInboxStore.shared.saveWidgetSnapshot(
                    RuzuWidgetSnapshot(
                        activeWatchersCount: active.count,
                        lastSummary: summary,
                        connected: true,
                        activeSentinelCount: prev.activeSentinelCount
                    )
                )
                return .result(dialog: IntentDialog("\(summary)"))
            }
        }

        let snapshot = SharedInboxStore.shared.loadWidgetSnapshot()
        let fallback: String
        if snapshot.activeWatchersCount > 0 {
            fallback = tr(
                "\(snapshot.activeWatchersCount) veille\(snapshot.activeWatchersCount > 1 ? "s" : "") active\(snapshot.activeWatchersCount > 1 ? "s" : "") sur Ruzu. \(snapshot.lastSummary)",
                "\(snapshot.activeWatchersCount) active watcher\(snapshot.activeWatchersCount == 1 ? "" : "s") on Ruzu. \(snapshot.lastSummary)"
            )
        } else {
            fallback = "Ruzu · \(snapshot.lastSummary)"
        }
        return .result(dialog: IntentDialog("\(fallback)"))
    }
}

struct RuzuAppShortcuts: AppShortcutsProvider {
    @AppShortcutsBuilder
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: AskRuzuIntent(),
            phrases: [
                "Ask \(.applicationName)",
                "Ask \(.applicationName) a question"
            ],
            shortTitle: "Ask Ruzu",
            systemImageName: "sparkles"
        )
        AppShortcut(
            intent: StartRuzuVoiceIntent(),
            phrases: [
                "Talk to \(.applicationName)",
                "Dictate to \(.applicationName)"
            ],
            shortTitle: "Talk to Ruzu",
            systemImageName: "mic.fill"
        )
        AppShortcut(
            intent: CheckRuzuWatchersIntent(),
            phrases: [
                "Check \(.applicationName) watchers",
                "\(.applicationName) status"
            ],
            shortTitle: "Ruzu Watchers",
            systemImageName: "bell.badge.fill"
        )
    }

    static let shortcutTileColor: ShortcutTileColor = .grayGreen
}
