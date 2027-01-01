import SwiftUI

struct RoutinesSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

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
    @State private var selectionTrigger = 0
    @State private var successTrigger = 0
    @State private var warningTrigger = 0

    private var cronPresets: [(label: String, cron: String)] {
        [
            (tr("Toutes les 15 min", "Every 15 min"), "*/15 * * * *"),
            (tr("Toutes les heures", "Every hour"), "0 * * * *"),
            (tr("Toutes les 4h", "Every 4 hours"), "0 */4 * * *"),
            (tr("Toutes les 6h", "Every 6 hours"), "0 */6 * * *"),
            (tr("Tous les matins 8h", "Every morning at 8:00"), "0 8 * * *"),
            (tr("Jours ouvrés 8h00", "Weekdays at 8:00"), "0 8 * * 1-5"),
            (tr("Jours ouvrés 8h30", "Weekdays at 8:30"), "30 8 * * 1-5"),
            (tr("Chaque soir 19h", "Every evening at 19:00"), "0 19 * * *"),
            (tr("Lundi 9h", "Mondays at 9:00"), "0 9 * * 1")
        ]
    }

    var body: some View {
        NavigationStack {
            List {
                // MARK: - Quiet Hours & Morning Digest
                Section {
                    DisclosureGroup(isExpanded: $isQuietHoursExpanded) {
                        VStack(alignment: .leading, spacing: 10) {
                            Toggle(tr("Activer les heures calmes", "Enable quiet hours"), isOn: $draftQuietHours.enabled)

                            DatePicker(
                                tr("Début", "Start"),
                                selection: timeBinding(
                                    hour: Binding(get: { draftQuietHours.startHour }, set: { draftQuietHours.startHour = $0 }),
                                    minute: Binding(get: { draftQuietHours.startMinute }, set: { draftQuietHours.startMinute = $0 })
                                ),
                                displayedComponents: .hourAndMinute
                            )

                            DatePicker(
                                tr("Fin (digest matinal)", "End (morning digest)"),
                                selection: timeBinding(
                                    hour: Binding(get: { draftQuietHours.endHour }, set: { draftQuietHours.endHour = $0 }),
                                    minute: Binding(get: { draftQuietHours.endMinute }, set: { draftQuietHours.endMinute = $0 })
                                ),
                                displayedComponents: .hourAndMinute
                            )

                            Toggle(tr("Laisser passer les validations Sentinel", "Allow urgent Sentinel approvals"), isOn: $draftQuietHours.allowSentinelUrgent)

                            if viewModel.notificationPrefs.digestPendingCount > 0 {
                                Label(
                                    tr(
                                        "\(viewModel.notificationPrefs.digestPendingCount) alerte\(viewModel.notificationPrefs.digestPendingCount > 1 ? "s" : "") en attente pour le digest matinal",
                                        "\(viewModel.notificationPrefs.digestPendingCount) alert\(viewModel.notificationPrefs.digestPendingCount == 1 ? "" : "s") queued for morning digest"
                                    ),
                                    systemImage: "tray.full.fill"
                                )
                                .font(.caption)
                                .foregroundStyle(RuzuTheme.jade)
                            }

                            Button {
                                successTrigger += 1
                                Task { await viewModel.saveNotificationPrefs(draftQuietHours) }
                            } label: {
                                HStack {
                                    if viewModel.isSavingNotificationPrefs {
                                        RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4.5)
                                            .padding(.vertical, 4)
                                    } else {
                                        Label(tr("Enregistrer les heures calmes", "Save quiet hours"), systemImage: "moon.stars.fill")
                                            .foregroundStyle(RuzuTheme.onInk)
                                    }
                                }
                                .font(.subheadline.weight(.semibold))
                                .frame(maxWidth: .infinity)
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(RuzuTheme.jade)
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
                                .contentTransition(.symbolEffect(.replace))
                            VStack(alignment: .leading, spacing: 2) {
                                Text(tr("Heures calmes & Digest matinal", "Quiet Hours & Morning Digest"))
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
                        HStack(spacing: 10) {
                            RuzuSealSpinner(size: 18, tint: RuzuTheme.jade)
                            Text(tr("Chargement des modèles de veille proactive…", "Loading proactive watcher presets…"))
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                        .padding(.vertical, 4)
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
                                                label: preset.notifyOnlyIfRelevant
                                                    ? tr("Veille silencieuse", "Silent watcher")
                                                    : tr("Récurrent", "Recurring"),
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
                                        Label(tr("Active", "Active"), systemImage: "checkmark.circle.fill")
                                            .font(.caption.weight(.semibold))
                                            .foregroundStyle(RuzuTheme.jade)
                                    } else {
                                        Button {
                                            successTrigger += 1
                                            Task { await viewModel.enableRoutinePreset(preset) }
                                        } label: {
                                            Text(tr("Activer", "Enable"))
                                                .font(.caption.weight(.semibold))
                                                .foregroundStyle(RuzuTheme.onInk)
                                        }
                                        .buttonStyle(.borderedProminent)
                                        .tint(RuzuTheme.jade)
                                    }
                                }
                            }
                            .padding(.vertical, 4)
                        }
                    }
                } header: {
                    Text(tr("Veille proactive (1 tap)", "Proactive Watchers (1 tap)"))
                } footer: {
                    Text(tr(
                        "Les veilles silencieuses surveillent en arrière-plan et ne te dérangent que s'il y a quelque chose d'important.",
                        "Silent watchers monitor in the background and only notify you when something important happens."
                    ))
                }

                // MARK: - Active Routines, Watchers & One-Shot Reminders
                if !viewModel.routines.isEmpty {
                    Section(tr("Routines & Veilles actives", "Active Routines & Watchers")) {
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
                                            Text(tr("Dernier contrôle : rien de nouveau (silencieux)", "Last check: nothing new (silent)"))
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
                                    Button(tr("Lancer", "Run")) {
                                        Task { await viewModel.runRoutineNow(id: item.id) }
                                    }
                                    .buttonStyle(.bordered)

                                    Button(tr("Modifier", "Edit")) {
                                        editingRoutine = item
                                    }
                                    .buttonStyle(.bordered)

                                    Menu(tr("Reporter", "Snooze")) {
                                        Button("+15 min") {
                                            Task { await viewModel.snoozeRoutine(id: item.id, minutes: 15) }
                                        }
                                        Button(tr("+1 h", "+1 hr")) {
                                            Task { await viewModel.snoozeRoutine(id: item.id, minutes: 60) }
                                        }
                                        Button(tr("Demain 9h", "Tomorrow 9:00")) {
                                            Task { await viewModel.snoozeRoutine(id: item.id, untilTomorrowMorning: true) }
                                        }
                                    }
                                    .buttonStyle(.bordered)

                                    Spacer()

                                    Button(role: .destructive) {
                                        warningTrigger += 1
                                        Task { await viewModel.deleteRoutine(id: item.id) }
                                    } label: {
                                        Image(systemName: "trash")
                                    }
                                    .buttonStyle(.borderless)
                                }
                                .font(.caption)

                                // Expandable Run History
                                Button {
                                    selectionTrigger += 1
                                    withAnimation(RuzuMotion.resolve(RuzuMotion.spatialFast, reduceMotion: reduceMotion)) {
                                        if historyExpanded {
                                            expandedHistoryRoutineIds.remove(item.id)
                                        } else {
                                            expandedHistoryRoutineIds.insert(item.id)
                                            Task { await viewModel.loadRoutineRuns(id: item.id) }
                                        }
                                    }
                                } label: {
                                    HStack(spacing: 6) {
                                        Image(systemName: "clock.arrow.circlepath")
                                            .font(.caption2)
                                            .foregroundStyle(RuzuTheme.jade)
                                        Text(tr("Historique des vérifications", "Check history"))
                                            .font(.caption2.weight(.semibold))
                                            .foregroundStyle(RuzuTheme.textHi)
                                        if let stats = runsData?.stats {
                                            Text(tr(
                                                "(\(stats.total) total · \(stats.silent) silencieuses · \(stats.alerts) alertes)",
                                                "(\(stats.total) total · \(stats.silent) silent · \(stats.alerts) alerts)"
                                            ))
                                                .font(.caption2)
                                                .foregroundStyle(.secondary)
                                                .lineLimit(1)
                                        }
                                        Spacer()
                                        Image(systemName: "chevron.down")
                                            .font(.caption2)
                                            .foregroundStyle(.secondary)
                                            .rotationEffect(.degrees(historyExpanded ? 180 : 0))
                                    }
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(RuzuTheme.elevated.opacity(0.65), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                                }
                                .buttonStyle(RuzuSpringButtonStyle())

                                if historyExpanded {
                                    if viewModel.loadingRoutineRunsId == item.id && runsData == nil {
                                        HStack(spacing: 8) {
                                            RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 3.5)
                                            Text(tr("Chargement de l'historique…", "Loading history…"))
                                                .font(.caption2)
                                                .foregroundStyle(.secondary)
                                        }
                                        .padding(.leading, 4)
                                    } else if let data = runsData {
                                        VStack(alignment: .leading, spacing: 6) {
                                            Text(tr(
                                                "\(data.stats.total) total · \(data.stats.silent) silencieuses · \(data.stats.alerts) alertes",
                                                "\(data.stats.total) total · \(data.stats.silent) silent · \(data.stats.alerts) alerts"
                                            ))
                                                .font(.caption2.weight(.medium))
                                                .foregroundStyle(RuzuTheme.jade)
                                            if data.runs.isEmpty {
                                                Text(tr("Aucune vérification enregistrée pour le moment.", "No checks recorded yet."))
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
                                                                Text(run.suppressed ? tr("Silencieux", "Silent") : (run.status == "error" ? tr("Erreur", "Error") : tr("Alerte", "Alert")))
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
                    Picker(tr("Mode", "Mode"), selection: $selectedKind) {
                        Text(tr("Récurrent", "Recurring")).tag("recurring")
                        Text(tr("Veille silencieuse", "Silent watcher")).tag("watcher")
                        Text(tr("Rappel ponctuel", "One-time reminder")).tag("once")
                    }
                    .pickerStyle(.segmented)
                    .onChange(of: selectedKind) { _, next in
                        if next == "watcher" && !customCronMode && cron == "0 8 * * *" {
                            cron = "*/15 * * * *"
                        }
                    }

                    TextField(tr("Nom (ex: Brief matinal)", "Name (e.g. Morning brief)"), text: $name)

                    if selectedKind == "once" {
                        HStack(spacing: 8) {
                            quickDelayButton(tr("Dans 1h", "In 1 hr")) {
                                reminderDate = Date().addingTimeInterval(3600)
                            }
                            quickDelayButton(tr("Ce soir 19h", "Tonight 7pm")) {
                                reminderDate = nextOccurrence(hour: 19, minute: 0, addDayIfPast: true)
                            }
                            quickDelayButton(tr("Demain 9h", "Tomorrow 9am")) {
                                reminderDate = nextOccurrence(hour: 9, minute: 0, forceTomorrow: true)
                            }
                        }

                        DatePicker(
                            tr("Date & heure", "Date & time"),
                            selection: $reminderDate,
                            in: Date()...,
                            displayedComponents: [.date, .hourAndMinute]
                        )
                    } else {
                        Picker(tr("Fréquence", "Frequency"), selection: Binding(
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
                            Text(tr("Personnalisé (cron)", "Custom (cron)")).tag("__custom__")
                        }
                        if customCronMode {
                            TextField(tr("Cron (ex: */15 * * * *)", "Cron (e.g. */15 * * * *)"), text: $cron)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                        }
                        if selectedKind == "watcher" {
                            Text(tr(
                                "Ruzu vérifiera silencieusement et ne t'enverra une notification que s'il y a du nouveau.",
                                "Ruzu will check silently and only send you a notification when there's something new."
                            ))
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                    }

                    TextField(tr("Instruction pour Ruzu", "Instruction for Ruzu"), text: $prompt, axis: .vertical)
                        .lineLimit(2 ... 4)

                    let isCreateDisabled =
                        name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                        prompt.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                        (selectedKind != "once" && cron.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)

                    Button {
                        let n = name.trimmingCharacters(in: .whitespacesAndNewlines)
                        let c = cron.trimmingCharacters(in: .whitespacesAndNewlines)
                        let p = prompt.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !n.isEmpty, !p.isEmpty else { return }
                        if selectedKind != "once" && c.isEmpty { return }
                        successTrigger += 1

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
                            .foregroundStyle(isCreateDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(RuzuTheme.jade)
                    .disabled(isCreateDisabled)
                } header: {
                    Text(tr("Nouvelle routine / veille / rappel", "New routine / watcher / reminder"))
                } footer: {
                    Text(tr(
                        "Tu peux aussi simplement demander dans le fil : « Rappelle-moi demain à 9h de relancer Paul » ou « Surveille mes emails importants ».",
                        "You can also just ask in chat: \"Remind me tomorrow at 9am to follow up with Paul\" or \"Watch my important emails\"."
                    ))
                }
            }
            .scrollContentBackground(.hidden)
            .navigationTitle(tr("Veille & Routines", "Watchers & Routines"))
            .sensoryFeedback(.selection, trigger: selectionTrigger)
            .sensoryFeedback(.success, trigger: successTrigger)
            .sensoryFeedback(.warning, trigger: warningTrigger)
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
                    Button(tr("Fermer", "Close")) { dismiss() }
                }
            }
            .sheet(item: $editingRoutine) { routine in
                EditRoutineSheet(routine: routine, cronPresets: cronPresets) { request in
                    Task { await viewModel.updateRoutine(id: routine.id, request: request) }
                }
            }
        }
        .ruzuGlassSheet()
    }

    private var quietHoursSummary: String {
        guard draftQuietHours.enabled else {
            return tr("Désactivées · alertes 24h/24", "Off · 24/7 alerts")
        }
        let start = L10n.isFr
            ? String(format: "%02dh%02d", draftQuietHours.startHour, draftQuietHours.startMinute)
            : String(format: "%02d:%02d", draftQuietHours.startHour, draftQuietHours.startMinute)
        let end = L10n.isFr
            ? String(format: "%02dh%02d", draftQuietHours.endHour, draftQuietHours.endMinute)
            : String(format: "%02d:%02d", draftQuietHours.endHour, draftQuietHours.endMinute)
        return tr("Actives de \(start) à \(end) · digest au réveil", "Active \(start) – \(end) · morning digest")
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
        case "watcher": return tr("Activer la veille silencieuse", "Enable silent watcher")
        case "once": return tr("Programmer le rappel", "Schedule reminder")
        default: return tr("Créer la routine", "Create routine")
        }
    }

    @ViewBuilder
    private func routineKindBadge(_ item: RoutineRecord) -> some View {
        if item.kind == "once" {
            badgeView(label: tr("Rappel ponctuel", "One-time reminder"), color: RuzuTheme.accent)
        } else if item.kind == "watcher" || item.notifyOnlyIfRelevant {
            badgeView(label: tr("Veille silencieuse", "Silent watcher"), color: RuzuTheme.jade)
        } else {
            badgeView(label: tr("Récurrent", "Recurring"), color: RuzuTheme.textMuted)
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
            let formatted = date.formatted(date: .abbreviated, time: .shortened)
            return tr("Prévu le \(formatted)", "Scheduled for \(formatted)")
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
        case "0 8 * * 1-5": return tr("Jours ouvrés à 8h00", "Weekdays at 8:00")
        case "0 9 * * *": return tr("Tous les jours à 9h00", "Every day at 9:00")
        case "0 * * * *": return tr("Toutes les heures", "Every hour")
        case "*/15 * * * *": return tr("Toutes les 15 min", "Every 15 min")
        case "0 */4 * * *": return tr("Toutes les 4h", "Every 4 hours")
        default: return clean.isEmpty ? tr("Planifié", "Scheduled") : tr("Planification · \(clean)", "Schedule · \(clean)")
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
                Section(tr("Général", "General")) {
                    TextField(tr("Nom", "Name"), text: $name)
                    Picker(tr("Mode", "Mode"), selection: $kind) {
                        Text(tr("Récurrent", "Recurring")).tag("recurring")
                        Text(tr("Veille silencieuse", "Silent watcher")).tag("watcher")
                        Text(tr("Rappel ponctuel", "One-time reminder")).tag("once")
                    }
                    .pickerStyle(.segmented)
                    if kind != "once" {
                        Toggle(tr("Notifier uniquement si pertinent", "Notify only if relevant"), isOn: $notifyOnlyIfRelevant)
                    }
                }

                Section(tr("Planification", "Schedule")) {
                    if kind == "once" {
                        DatePicker(
                            tr("Date & heure", "Date & time"),
                            selection: $runDate,
                            displayedComponents: [.date, .hourAndMinute]
                        )
                    } else {
                        TextField(tr("Cron (ex: */15 * * * *)", "Cron (e.g. */15 * * * *)"), text: $cron)
                            .autocorrectionDisabled()
                            .textInputAutocapitalization(.never)
                    }
                }

                Section(tr("Instruction", "Instruction")) {
                    TextField(tr("Instruction pour Ruzu", "Instruction for Ruzu"), text: $prompt, axis: .vertical)
                        .lineLimit(3 ... 6)
                }
            }
            .scrollContentBackground(.hidden)
            .navigationTitle(tr("Modifier la veille", "Edit watcher"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(tr("Annuler", "Cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(tr("Enregistrer", "Save")) {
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
        .ruzuGlassSheet()
    }
}
