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

    // v1.5 Quiet Hours, Edit & Run History
    @State private var isQuietHoursExpanded = false
    @State private var draftQuietHours = QuietHoursConfig()
    @State private var editingRoutine: RoutineRecord?
    @State private var expandedHistoryRoutineIds: Set<String> = []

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
                // MARK: - Quiet Hours & Morning Digest
                Section {
                    DisclosureGroup(isExpanded: $isQuietHoursExpanded) {
                        VStack(alignment: .leading, spacing: 10) {
                            Toggle("Activer les heures calmes", isOn: $draftQuietHours.enabled)

                            DatePicker(
                                "Début",
                                selection: timeBinding(
                                    hour: Binding(get: { draftQuietHours.startHour }, set: { draftQuietHours.startHour = $0 }),
                                    minute: Binding(get: { draftQuietHours.startMinute }, set: { draftQuietHours.startMinute = $0 })
                                ),
                                displayedComponents: .hourAndMinute
                            )

                            DatePicker(
                                "Fin (digest matinal)",
                                selection: timeBinding(
                                    hour: Binding(get: { draftQuietHours.endHour }, set: { draftQuietHours.endHour = $0 }),
                                    minute: Binding(get: { draftQuietHours.endMinute }, set: { draftQuietHours.endMinute = $0 })
                                ),
                                displayedComponents: .hourAndMinute
                            )

                            Toggle("Laisser passer les validations Sentinel", isOn: $draftQuietHours.allowSentinelUrgent)

                            if viewModel.notificationPrefs.digestPendingCount > 0 {
                                Label(
                                    "\(viewModel.notificationPrefs.digestPendingCount) alerte\(viewModel.notificationPrefs.digestPendingCount > 1 ? "s" : "") en attente pour le digest matinal",
                                    systemImage: "tray.full.fill"
                                )
                                .font(.caption)
                                .foregroundStyle(RuzuTheme.jade)
                            }

                            Button {
                                Task { await viewModel.saveNotificationPrefs(draftQuietHours) }
                            } label: {
                                HStack {
                                    if viewModel.isSavingNotificationPrefs {
                                        ProgressView().controlSize(.small)
                                    } else {
                                        Label("Enregistrer les heures calmes", systemImage: "moon.stars.fill")
                                    }
                                }
                                .font(.subheadline.weight(.semibold))
                                .frame(maxWidth: .infinity)
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(RuzuTheme.jade)
                            .foregroundStyle(RuzuTheme.onInk)
                            .disabled(viewModel.isSavingNotificationPrefs)

                            if let msg = viewModel.notificationPrefsStatus, !msg.isEmpty {
                                Text(msg)
                                    .font(.caption)
                                    .foregroundStyle(RuzuTheme.jade)
                            }
                        }
                        .padding(.top, 6)
                    } label: {
                        HStack(spacing: 10) {
                            Image(systemName: draftQuietHours.enabled ? "moon.stars.fill" : "moon.zzz")
                                .foregroundStyle(draftQuietHours.enabled ? RuzuTheme.jade : RuzuTheme.textMuted)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Heures calmes & Digest matinal")
                                    .font(.subheadline.weight(.semibold))
                                Text(quietHoursSummary)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                }

                if let statusMsg = viewModel.routineStatusMessage, !statusMsg.isEmpty {
                    Section {
                        Text(statusMsg)
                            .font(.caption)
                            .foregroundStyle(RuzuTheme.jade)
                    }
                }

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
                            let historyExpanded = expandedHistoryRoutineIds.contains(item.id)
                            let runsData = viewModel.routineRunsById[item.id]

                            VStack(alignment: .leading, spacing: 8) {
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

                                HStack(spacing: 8) {
                                    Button("Lancer") {
                                        Task { await viewModel.runRoutineNow(id: item.id) }
                                    }
                                    .buttonStyle(.bordered)

                                    Button("Modifier") {
                                        editingRoutine = item
                                    }
                                    .buttonStyle(.bordered)

                                    Menu("Reporter") {
                                        Button("+15 min") {
                                            Task { await viewModel.snoozeRoutine(id: item.id, minutes: 15) }
                                        }
                                        Button("+1 h") {
                                            Task { await viewModel.snoozeRoutine(id: item.id, minutes: 60) }
                                        }
                                        Button("Demain 9h") {
                                            Task { await viewModel.snoozeRoutine(id: item.id, untilTomorrowMorning: true) }
                                        }
                                    }
                                    .buttonStyle(.bordered)

                                    Spacer()

                                    Button(role: .destructive) {
                                        Task { await viewModel.deleteRoutine(id: item.id) }
                                    } label: {
                                        Image(systemName: "trash")
                                    }
                                    .buttonStyle(.borderless)
                                }
                                .font(.caption)

                                // Expandable Run History
                                Button {
                                    if historyExpanded {
                                        expandedHistoryRoutineIds.remove(item.id)
                                    } else {
                                        expandedHistoryRoutineIds.insert(item.id)
                                        Task { await viewModel.loadRoutineRuns(id: item.id) }
                                    }
                                } label: {
                                    HStack(spacing: 6) {
                                        Image(systemName: "clock.arrow.circlepath")
                                            .font(.caption2)
                                            .foregroundStyle(RuzuTheme.jade)
                                        Text("Historique des vérifications")
                                            .font(.caption2.weight(.semibold))
                                            .foregroundStyle(RuzuTheme.textHi)
                                        if let stats = runsData?.stats {
                                            Text("(\(stats.total) total · \(stats.silent) silencieuses · \(stats.alerts) alertes)")
                                                .font(.caption2)
                                                .foregroundStyle(.secondary)
                                                .lineLimit(1)
                                        }
                                        Spacer()
                                        Image(systemName: historyExpanded ? "chevron.up" : "chevron.down")
                                            .font(.caption2)
                                            .foregroundStyle(.secondary)
                                    }
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(RuzuTheme.elevated.opacity(0.65))
                                    .clipShape(RoundedRectangle(cornerRadius: 8))
                                }
                                .buttonStyle(.plain)

                                if historyExpanded {
                                    if viewModel.loadingRoutineRunsId == item.id && runsData == nil {
                                        HStack(spacing: 8) {
                                            ProgressView().controlSize(.mini)
                                            Text("Chargement de l'historique…")
                                                .font(.caption2)
                                                .foregroundStyle(.secondary)
                                        }
                                        .padding(.leading, 4)
                                    } else if let data = runsData {
                                        VStack(alignment: .leading, spacing: 6) {
                                            Text("\(data.stats.total) total · \(data.stats.silent) silencieuses · \(data.stats.alerts) alertes")
                                                .font(.caption2.weight(.medium))
                                                .foregroundStyle(RuzuTheme.jade)
                                            if data.runs.isEmpty {
                                                Text("Aucune vérification enregistrée pour le moment.")
                                                    .font(.caption2)
                                                    .foregroundStyle(.secondary)
                                            } else {
                                                ForEach(data.runs.prefix(8)) { run in
                                                    HStack(alignment: .top, spacing: 8) {
                                                        Circle()
                                                            .fill(run.status == "error" ? Color.red : (run.suppressed ? RuzuTheme.textMuted : RuzuTheme.jade))
                                                            .frame(width: 7, height: 7)
                                                            .padding(.top, 5)
                                                        VStack(alignment: .leading, spacing: 2) {
                                                            HStack(spacing: 6) {
                                                                Text(run.suppressed ? "Silencieux" : (run.status == "error" ? "Erreur" : "Alerte"))
                                                                    .font(.caption2.weight(.semibold))
                                                                    .foregroundStyle(run.status == "error" ? .red : (run.suppressed ? .secondary : RuzuTheme.jade))
                                                                if let ms = run.durationMs, ms >= 0 {
                                                                    Text(ms < 1000 ? "\(ms) ms" : String(format: "%.1f s", Double(ms) / 1000.0))
                                                                        .font(.caption2.monospacedDigit())
                                                                        .foregroundStyle(.tertiary)
                                                                }
                                                                Spacer()
                                                                if run.createdAt > 0 {
                                                                    Text(Date(timeIntervalSince1970: Double(run.createdAt) / 1000.0), style: .relative)
                                                                        .font(.caption2)
                                                                        .foregroundStyle(.tertiary)
                                                                }
                                                            }
                                                            if !run.summary.isEmpty {
                                                                Text(run.summary)
                                                                    .font(.caption2)
                                                                    .foregroundStyle(.secondary)
                                                                    .lineLimit(2)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        .padding(8)
                                        .background(RuzuTheme.shell.opacity(0.6))
                                        .clipShape(RoundedRectangle(cornerRadius: 8))
                                    }
                                }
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
            .onAppear {
                draftQuietHours = viewModel.notificationPrefs
            }
            .onChange(of: viewModel.notificationPrefs) { _, updated in
                draftQuietHours = updated
            }
            .task {
                await viewModel.refreshRoutines()
                await viewModel.refreshRoutinePresets()
                await viewModel.refreshNotificationPrefs()
                draftQuietHours = viewModel.notificationPrefs
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Fermer") { dismiss() }
                }
            }
            .sheet(item: $editingRoutine) { routine in
                EditRoutineSheet(routine: routine, cronPresets: cronPresets) { request in
                    Task { await viewModel.updateRoutine(id: routine.id, request: request) }
                }
            }
        }
    }

    private var quietHoursSummary: String {
        guard draftQuietHours.enabled else {
            return "Désactivées · alertes 24h/24"
        }
        let start = String(format: "%02dh%02d", draftQuietHours.startHour, draftQuietHours.startMinute)
        let end = String(format: "%02dh%02d", draftQuietHours.endHour, draftQuietHours.endMinute)
        return "Actives de \(start) à \(end) · digest au réveil"
    }

    private func timeBinding(hour: Binding<Int>, minute: Binding<Int>) -> Binding<Date> {
        Binding<Date>(
            get: {
                var comps = Calendar.current.dateComponents([.year, .month, .day], from: Date())
                comps.hour = hour.wrappedValue
                comps.minute = minute.wrappedValue
                return Calendar.current.date(from: comps) ?? Date()
            },
            set: { newDate in
                let comps = Calendar.current.dateComponents([.hour, .minute], from: newDate)
                hour.wrappedValue = comps.hour ?? 22
                minute.wrappedValue = comps.minute ?? 0
            }
        )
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

private struct EditRoutineSheet: View {
    let routine: RoutineRecord
    let cronPresets: [(label: String, cron: String)]
    let onSave: (UpdateRoutineRequest) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    @State private var kind: String
    @State private var cron: String
    @State private var prompt: String
    @State private var notifyOnlyIfRelevant: Bool
    @State private var runDate: Date

    init(
        routine: RoutineRecord,
        cronPresets: [(label: String, cron: String)],
        onSave: @escaping (UpdateRoutineRequest) -> Void
    ) {
        self.routine = routine
        self.cronPresets = cronPresets
        self.onSave = onSave
        _name = State(initialValue: routine.name)
        _kind = State(initialValue: routine.kind)
        _cron = State(initialValue: routine.cron.isEmpty ? "*/15 * * * *" : routine.cron)
        _prompt = State(initialValue: routine.prompt)
        _notifyOnlyIfRelevant = State(initialValue: routine.notifyOnlyIfRelevant)
        if let runAt = routine.runAt, runAt > 0 {
            _runDate = State(initialValue: Date(timeIntervalSince1970: Double(runAt) / 1000.0))
        } else {
            _runDate = State(initialValue: Date().addingTimeInterval(3600))
        }
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Général") {
                    TextField("Nom", text: $name)
                    Picker("Mode", selection: $kind) {
                        Text("Récurrent").tag("recurring")
                        Text("Veille silencieuse").tag("watcher")
                        Text("Rappel ponctuel").tag("once")
                    }
                    .pickerStyle(.segmented)
                    if kind != "once" {
                        Toggle("Notifier uniquement si pertinent", isOn: $notifyOnlyIfRelevant)
                    }
                }

                Section("Planification") {
                    if kind == "once" {
                        DatePicker(
                            "Date & heure",
                            selection: $runDate,
                            displayedComponents: [.date, .hourAndMinute]
                        )
                    } else {
                        TextField("Cron (ex: */15 * * * *)", text: $cron)
                            .autocorrectionDisabled()
                            .textInputAutocapitalization(.never)
                    }
                }

                Section("Instruction") {
                    TextField("Instruction pour Ruzu", text: $prompt, axis: .vertical)
                        .lineLimit(3 ... 6)
                }
            }
            .navigationTitle("Modifier la veille")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Annuler") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Enregistrer") {
                        let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
                        let cleanPrompt = prompt.trimmingCharacters(in: .whitespacesAndNewlines)
                        let cleanCron = cron.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !cleanName.isEmpty, !cleanPrompt.isEmpty else { return }
                        let req = UpdateRoutineRequest(
                            name: cleanName,
                            cron: kind == "once" ? "" : cleanCron,
                            prompt: cleanPrompt,
                            kind: kind,
                            runAt: kind == "once" ? Int64(runDate.timeIntervalSince1970 * 1000) : nil,
                            notifyOnlyIfRelevant: kind == "watcher" ? true : notifyOnlyIfRelevant
                        )
                        onSave(req)
                        dismiss()
                    }
                    .disabled(
                        name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                        prompt.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                    )
                }
            }
        }
    }
}
