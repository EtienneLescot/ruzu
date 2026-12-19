import SwiftUI

struct RoutinesSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss

    @State private var selectedKind = "recurring"
    @State private var name = ""
    @State private var cron = "0 8 * * *"
    @State private var customCronMode = false
    @State private var reminderDate = Date().addingTimeInterval(3600)
    @State private var prompt = ""

    private let cronPresets: [(label: String, cron: String)] = [
        ("Toutes les 15 min", "*/15 * * * *"),
        ("Toutes les heures", "0 * * * *"),
        ("Toutes les 4h", "0 */4 * * *"),
        ("Toutes les 6h", "0 */6 * * *"),
        ("Tous les matins 8h", "0 8 * * *"),
        ("Jours ouvrés 8h00", "0 8 * * 1-5"),
        ("Jours ouvrés 8h30", "30 8 * * 1-5"),
        ("Chaque soir 19h", "0 19 * * *"),
        ("Lundi 9h", "0 9 * * 1")
    ]

    var body: some View {
        NavigationStack {
            List {
                // MARK: - 1-Tap Proactive Watchers
                Section {
                    if viewModel.routinePresets.isEmpty {
                        Text("Chargement des modèles de veille proactive…")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(viewModel.routinePresets) { preset in
                            let alreadyActive = viewModel.routines.contains {
                                $0.name.caseInsensitiveCompare(preset.name) == .orderedSame && $0.enabled
                            }
                            VStack(alignment: .leading, spacing: 8) {
                                HStack(alignment: .top, spacing: 10) {
                                    Image(systemName: sfSymbol(for: preset.icon))
                                        .font(.title3)
                                        .foregroundStyle(preset.notifyOnlyIfRelevant ? RuzuTheme.jade : RuzuTheme.accent)
                                        .frame(width: 26)
                                        .padding(.top, 2)

                                    VStack(alignment: .leading, spacing: 4) {
                                        HStack(spacing: 6) {
                                            Text(preset.name)
                                                .font(.subheadline.weight(.semibold))
                                            Spacer()
                                            badgeView(
                                                label: preset.notifyOnlyIfRelevant ? "Veille silencieuse" : "Récurrent",
                                                color: preset.notifyOnlyIfRelevant ? RuzuTheme.jade : RuzuTheme.textMuted
                                            )
                                        }
                                        Text(preset.description)
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                    }
                                }

                                HStack {
                                    Text(describeCron(preset.cron))
                                        .font(.caption2)
                                        .foregroundStyle(.tertiary)
                                    Spacer()
                                    if alreadyActive {
                                        Label("Active", systemImage: "checkmark.circle.fill")
                                            .font(.caption.weight(.semibold))
                                            .foregroundStyle(RuzuTheme.jade)
                                    } else {
                                        Button("Activer") {
                                            Task { await viewModel.enableRoutinePreset(preset) }
                                        }
                                        .font(.caption.weight(.semibold))
                                        .buttonStyle(.borderedProminent)
                                        .tint(RuzuTheme.jade)
                                        .foregroundStyle(RuzuTheme.onInk)
                                    }
                                }
                            }
                            .padding(.vertical, 4)
                        }
                    }
                } header: {
                    Text("Veille proactive (1 tap)")
                } footer: {
                    Text("Les veilles silencieuses surveillent en arrière-plan et ne te dérangent que s'il y a quelque chose d'important.")
                }

                // MARK: - Active Routines, Watchers & One-Shot Reminders
                if !viewModel.routines.isEmpty {
                    Section("Routines & Veilles actives") {
                        ForEach(viewModel.routines) { item in
                            VStack(alignment: .leading, spacing: 6) {
                                HStack(alignment: .top) {
                                    VStack(alignment: .leading, spacing: 4) {
                                        HStack(spacing: 6) {
                                            Text(item.name).font(.headline)
                                            routineKindBadge(item)
                                        }
                                        Text(scheduleLabel(for: item))
                                            .font(.caption)
                                            .foregroundStyle(item.kind == "once" ? RuzuTheme.accent : RuzuTheme.jade)
                                        if item.lastStatus == "silent" {
                                            Text("Dernier contrôle : rien de nouveau (silencieux)")
                                                .font(.caption2)
                                                .foregroundStyle(.secondary)
                                        }
                                    }
                                    Spacer()
                                    Toggle("", isOn: Binding(
                                        get: { item.enabled },
                                        set: { val in Task { await viewModel.toggleRoutine(id: item.id, enabled: val) } }
                                    ))
                                    .labelsHidden()
                                }
                                Text(item.prompt)
                                    .font(.subheadline)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(3)
                                HStack {
                                    Button("Lancer maintenant") {
                                        Task { await viewModel.runRoutineNow(id: item.id) }
                                    }
                                    .buttonStyle(.bordered)
                                    Spacer()
                                    Button("Supprimer", role: .destructive) {
                                        Task { await viewModel.deleteRoutine(id: item.id) }
                                    }
                                    .buttonStyle(.borderless)
                                }
                                .font(.caption)
                            }
                            .padding(.vertical, 4)
                        }
                    }
                }

                // MARK: - Create Form
                Section {
                    Picker("Mode", selection: $selectedKind) {
                        Text("Récurrent").tag("recurring")
                        Text("Veille silencieuse").tag("watcher")
                        Text("Rappel ponctuel").tag("once")
                    }
                    .pickerStyle(.segmented)
                    .onChange(of: selectedKind) { _, next in
                        if next == "watcher" && !customCronMode && cron == "0 8 * * *" {
                            cron = "*/15 * * * *"
                        }
                    }

                    TextField("Nom (ex: Brief matinal)", text: $name)

                    if selectedKind == "once" {
                        HStack(spacing: 8) {
                            quickDelayButton("Dans 1h") {
                                reminderDate = Date().addingTimeInterval(3600)
                            }
                            quickDelayButton("Ce soir 19h") {
                                reminderDate = nextOccurrence(hour: 19, minute: 0, addDayIfPast: true)
                            }
                            quickDelayButton("Demain 9h") {
                                reminderDate = nextOccurrence(hour: 9, minute: 0, forceTomorrow: true)
                            }
                        }

                        DatePicker(
                            "Date & heure",
                            selection: $reminderDate,
                            in: Date()...,
                            displayedComponents: [.date, .hourAndMinute]
                        )
                    } else {
                        Picker("Fréquence", selection: Binding(
                            get: { customCronMode ? "__custom__" : cron },
                            set: { newVal in
                                if newVal == "__custom__" {
                                    customCronMode = true
                                } else {
                                    customCronMode = false
                                    cron = newVal
                                }
                            }
                        )) {
                            ForEach(cronPresets, id: \.cron) { p in
                                Text(p.label).tag(p.cron)
                            }
                            Text("Personnalisé (cron)").tag("__custom__")
                        }
                        if customCronMode {
                            TextField("Cron (ex: */15 * * * *)", text: $cron)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                        }
                        if selectedKind == "watcher" {
                            Text("Ruzu vérifiera silencieusement et ne t'enverra une notification que s'il y a du nouveau.")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                    }

                    TextField("Instruction pour Ruzu", text: $prompt, axis: .vertical)
                        .lineLimit(2 ... 4)

                    Button {
                        let n = name.trimmingCharacters(in: .whitespacesAndNewlines)
                        let c = cron.trimmingCharacters(in: .whitespacesAndNewlines)
                        let p = prompt.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !n.isEmpty, !p.isEmpty else { return }
                        if selectedKind != "once" && c.isEmpty { return }

                        let kindToCreate = selectedKind
                        let runAtMs: Int64? = kindToCreate == "once"
                            ? Int64(reminderDate.timeIntervalSince1970 * 1000)
                            : nil
                        let silentOnly = (kindToCreate == "watcher")

                        name = ""
                        prompt = ""
                        Task {
                            await viewModel.createRoutine(
                                name: n,
                                cron: kindToCreate == "once" ? "" : c,
                                prompt: p,
                                kind: kindToCreate,
                                runAt: runAtMs,
                                notifyOnlyIfRelevant: silentOnly
                            )
                        }
                    } label: {
                        Text(createButtonTitle)
                            .fontWeight(.semibold)
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(RuzuTheme.jade)
                    .foregroundStyle(RuzuTheme.onInk)
                    .disabled(
                        name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                        prompt.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                        (selectedKind != "once" && cron.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    )
                } header: {
                    Text("Nouvelle routine / veille / rappel")
                } footer: {
                    Text("Tu peux aussi simplement demander dans le fil : « Rappelle-moi demain à 9h de relancer Paul » ou « Surveille mes emails importants ».")
                }
            }
            .navigationTitle("Veille & Routines")
            .task {
                await viewModel.refreshRoutines()
                await viewModel.refreshRoutinePresets()
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Fermer") { dismiss() }
                }
            }
        }
    }

    private var createButtonTitle: String {
        switch selectedKind {
        case "watcher": return "Activer la veille silencieuse"
        case "once": return "Programmer le rappel"
        default: return "Créer la routine"
        }
    }

    @ViewBuilder
    private func routineKindBadge(_ item: RoutineRecord) -> some View {
        if item.kind == "once" {
            badgeView(label: "Rappel ponctuel", color: RuzuTheme.accent)
        } else if item.kind == "watcher" || item.notifyOnlyIfRelevant {
            badgeView(label: "Veille silencieuse", color: RuzuTheme.jade)
        } else {
            badgeView(label: "Récurrent", color: RuzuTheme.textMuted)
        }
    }

    private func badgeView(label: String, color: Color) -> some View {
        Text(label)
            .font(.caption2.weight(.semibold))
            .padding(.horizontal, 7)
            .padding(.vertical, 2)
            .background(color.opacity(0.16))
            .foregroundStyle(color)
            .clipShape(Capsule())
    }

    private func quickDelayButton(_ label: String, action: @escaping () -> Void) -> some View {
        Button(label, action: action)
            .font(.caption.weight(.medium))
            .buttonStyle(.bordered)
            .tint(RuzuTheme.jade)
    }

    private func scheduleLabel(for item: RoutineRecord) -> String {
        if item.kind == "once", let runAt = item.runAt, runAt > 0 {
            let date = Date(timeIntervalSince1970: Double(runAt) / 1000.0)
            return "Prévu le \(date.formatted(date: .abbreviated, time: .shortened))"
        }
        return describeCron(item.cron)
    }

    private func sfSymbol(for icon: String?) -> String {
        switch icon?.lowercased() {
        case "mail", "email", "inbox": return "envelope.badge"
        case "calendar", "agenda": return "calendar.badge.clock"
        case "sun", "morning", "brief": return "sun.max.fill"
        case "globe", "web", "price": return "globe"
        default: return "sparkles"
        }
    }

    private func nextOccurrence(hour: Int, minute: Int, addDayIfPast: Bool = false, forceTomorrow: Bool = false) -> Date {
        let cal = Calendar.current
        let now = Date()
        var comps = cal.dateComponents([.year, .month, .day], from: now)
        comps.hour = hour
        comps.minute = minute
        comps.second = 0
        var target = cal.date(from: comps) ?? now.addingTimeInterval(3600)
        if forceTomorrow || (addDayIfPast && target <= now) {
            target = cal.date(byAdding: .day, value: 1, to: target) ?? target.addingTimeInterval(86_400)
        }
        return target
    }

    private func describeCron(_ value: String) -> String {
        let clean = value.trimmingCharacters(in: .whitespacesAndNewlines)
        if let found = cronPresets.first(where: { $0.cron == clean }) {
            return found.label
        }
        switch clean {
        case "0 8 * * 1-5": return "Jours ouvrés à 8h00"
        case "0 9 * * *": return "Tous les jours à 9h00"
        case "0 * * * *": return "Toutes les heures"
        case "*/15 * * * *": return "Toutes les 15 min"
        case "0 */4 * * *": return "Toutes les 4h"
        default: return clean.isEmpty ? "Planifié" : "Planification · \(clean)"
        }
    }
}
