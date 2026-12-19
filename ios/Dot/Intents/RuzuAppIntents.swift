import AppIntents
import Foundation

extension Notification.Name {
    static let ruzuIntentTriggered = Notification.Name("me.ruzu.app.intentTriggered")
}

struct AskRuzuIntent: AppIntent {
    static let title: LocalizedStringResource = "Demander à Ruzu"
    static let description: IntentDescription? = IntentDescription("Pose une question ou confie une tâche à ton assistant souverain Ruzu.")
    static let openAppWhenRun: Bool = true

    @Parameter(
        title: "Demande",
        requestValueDialog: IntentDialog("Que veux-tu demander à Ruzu ?")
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
            return .result(dialog: IntentDialog("Ruzu est prêt."))
        }
        SharedInboxStore.shared.setPendingIntentAction(
            PendingIntentAction(deepLink: "ruzu://thread/main", autoSendPrompt: clean)
        )
        NotificationCenter.default.post(name: .ruzuIntentTriggered, object: nil)
        return .result(dialog: IntentDialog("J'envoie ta demande à Ruzu."))
    }
}

struct StartRuzuVoiceIntent: AppIntent {
    static let title: LocalizedStringResource = "Parler à Ruzu"
    static let description: IntentDescription? = IntentDescription("Ouvre Ruzu directement en mode dictée vocale (compatible Bouton Action iPhone).")
    static let openAppWhenRun: Bool = true

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        SharedInboxStore.shared.setPendingIntentAction(
            PendingIntentAction(deepLink: "ruzu://voice")
        )
        NotificationCenter.default.post(name: .ruzuIntentTriggered, object: nil)
        return .result(dialog: IntentDialog("Ruzu t'écoute."))
    }
}

struct CheckRuzuWatchersIntent: AppIntent {
    static let title: LocalizedStringResource = "Veilles Ruzu"
    static let description: IntentDescription? = IntentDescription("Consulte l'état de tes veilles proactives et routines sur Ruzu.")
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
                    summary = "Aucune veille ou routine active sur ta VM Ruzu."
                } else {
                    let names = active.prefix(3).map { $0.name }.joined(separator: ", ")
                    summary = "Tu as \(active.count) automatisation\(active.count > 1 ? "s" : "") active\(active.count > 1 ? "s" : "") dont \(watchers.count) veille\(watchers.count > 1 ? "s" : "") silencieuse\(watchers.count > 1 ? "s" : "") : \(names)."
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
            fallback = "\(snapshot.activeWatchersCount) veille\(snapshot.activeWatchersCount > 1 ? "s" : "") active\(snapshot.activeWatchersCount > 1 ? "s" : "") sur Ruzu. \(snapshot.lastSummary)"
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
                "Demande à \(.applicationName)",
                "Pose une question à \(.applicationName)"
            ],
            shortTitle: "Demander à Ruzu",
            systemImageName: "sparkles"
        )
        AppShortcut(
            intent: StartRuzuVoiceIntent(),
            phrases: [
                "Parle à \(.applicationName)",
                "Dicter à \(.applicationName)"
            ],
            shortTitle: "Parler à Ruzu",
            systemImageName: "mic.fill"
        )
        AppShortcut(
            intent: CheckRuzuWatchersIntent(),
            phrases: [
                "Veilles \(.applicationName)",
                "Statut \(.applicationName)"
            ],
            shortTitle: "Veilles Ruzu",
            systemImageName: "bell.badge.fill"
        )
    }

    static let shortcutTileColor: ShortcutTileColor = .grayGreen
}
