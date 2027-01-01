import SwiftUI
import UIKit

private struct ShareableArtifactFile: Identifiable, Sendable {
    let id = UUID()
    let url: URL
}

private struct ActivityShareSheet: UIViewControllerRepresentable {
    let url: URL

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: [url], applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

struct MemoryActivitySheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var selectedTab = 0
    @State private var newMemoryText = ""
    @State private var selectedCategory = "preference"
    @State private var shareItem: ShareableArtifactFile?
    @State private var cachedFileUrls: [String: URL] = [:]
    @State private var selectionTrigger = 0
    @State private var successTrigger = 0
    @State private var warningTrigger = 0

    // Memory v2 state
    @State private var isProfileExpanded = false
    @State private var draftProfile = UserProfile()
    @State private var memorySearchQuery = ""
    @State private var memoryFilterCategory = "all"
    @State private var editingMemory: MemoryRecord?
    @State private var exportedMemoryUrl: URL?

    // Activity v2 state
    @State private var activitySearchQuery = ""
    @State private var activityFilterCategory = "all"
    @State private var activityFilterStatus = "all"
    @State private var isExportingActivityCsv = false

    private var categories: [(key: String, label: String)] {
        [
            ("preference", tr("Préférence", "Preference")),
            ("fact", tr("Fait", "Fact")),
            ("instruction", tr("Consigne", "Instruction")),
            ("contact", tr("Contact", "Contact")),
            ("goal", tr("Objectif", "Goal"))
        ]
    }

    private var memoryFilterChips: [(key: String, label: String)] {
        [
            ("all", tr("Tous", "All")),
            ("pinned", tr("Épinglés", "Pinned")),
            ("preference", tr("Préférence", "Preference")),
            ("fact", tr("Fait", "Fact")),
            ("instruction", tr("Consigne", "Instruction")),
            ("contact", tr("Contact", "Contact")),
            ("goal", tr("Objectif", "Goal"))
        ]
    }

    private var activityCategories: [(key: String, label: String)] {
        [
            ("all", tr("Toutes", "All")),
            ("connector", tr("Connecteur", "Connector")),
            ("sentinel", "Sentinel"),
            ("browser", tr("Navigateur", "Browser")),
            ("routine", tr("Routine", "Routine")),
            ("memory", tr("Mémoire", "Memory")),
            ("vault", tr("Coffre", "Vault")),
            ("workspace", tr("Espace", "Workspace")),
            ("channel", tr("Canal", "Channel"))
        ]
    }

    private var activityStatuses: [(key: String, label: String)] {
        [
            ("all", tr("Tous", "All")),
            ("ok", tr("Exécuté", "Completed")),
            ("approved", tr("Validé", "Approved")),
            ("denied", tr("Refusé / Bloqué", "Denied / Blocked")),
            ("error", tr("Erreur", "Error"))
        ]
    }

    private var navigationTitleText: String {
        switch selectedTab {
        case 0: return tr("Mémoire privée", "Private Memory")
        case 1: return tr("Journal d'activité", "Activity Log")
        default: return tr("Fichiers & Livrables", "Files & Deliverables")
        }
    }

    private var filteredMemories: [MemoryRecord] {
        let needle = memorySearchQuery
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .folding(options: [.diacriticInsensitive, .caseInsensitive], locale: .current)

        return viewModel.memories
            .filter { mem in
                if memoryFilterCategory == "pinned" {
                    if !mem.pinned { return false }
                } else if memoryFilterCategory != "all" {
                    if mem.category != memoryFilterCategory { return false }
                }
                if !needle.isEmpty {
                    let hay = "\(mem.content) \(mem.category)"
                        .folding(options: [.diacriticInsensitive, .caseInsensitive], locale: .current)
                    return hay.contains(needle)
                }
                return true
            }
            .sorted { a, b in
                if a.pinned != b.pinned { return a.pinned }
                return a.updatedAt > b.updatedAt
            }
    }

    private var filteredActivity: [ActivityLogRecord] {
        let needle = activitySearchQuery
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .folding(options: [.diacriticInsensitive, .caseInsensitive], locale: .current)

        return viewModel.activityLog.filter { entry in
            if activityFilterCategory != "all" && entry.category != activityFilterCategory {
                return false
            }
            if activityFilterStatus != "all" {
                if activityFilterStatus == "denied" {
                    if entry.status != "denied" && entry.status != "blocked" { return false }
                } else if entry.status != activityFilterStatus {
                    return false
                }
            }
            if !needle.isEmpty {
                let hay = "\(entry.title) \(entry.detail) \(entry.toolName) \(entry.category) \(entry.engineId ?? "")"
                    .folding(options: [.diacriticInsensitive, .caseInsensitive], locale: .current)
                return hay.contains(needle)
            }
            return true
        }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker(tr("Vue", "View"), selection: $selectedTab) {
                    Text(tr("Mémoire (\(viewModel.memories.count))", "Memory (\(viewModel.memories.count))")).tag(0)
                    Text(tr("Activité (\(viewModel.activityLog.count))", "Activity (\(viewModel.activityLog.count))")).tag(1)
                    Text(tr("Fichiers (\(viewModel.artifacts.count))", "Files (\(viewModel.artifacts.count))")).tag(2)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.vertical, 10)

                if selectedTab == 0 {
                    memoryList
                } else if selectedTab == 1 {
                    activityList
                } else {
                    artifactsList
                }
            }
            .navigationTitle(navigationTitleText)
            .navigationBarTitleDisplayMode(.inline)
            .sensoryFeedback(.selection, trigger: selectionTrigger)
            .sensoryFeedback(.success, trigger: successTrigger)
            .sensoryFeedback(.warning, trigger: warningTrigger)
            .onChange(of: selectedTab) { _, _ in
                selectionTrigger += 1
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(tr("Fermer", "Close")) { dismiss() }
                }
            }
            .onAppear {
                selectedTab = viewModel.memoryActivityInitialTab
                draftProfile = viewModel.userProfile
            }
            .onChange(of: viewModel.memoryActivityInitialTab) { _, nextTab in
                selectedTab = nextTab
            }
            .onChange(of: viewModel.userProfile) { _, updated in
                draftProfile = updated
            }
            .task {
                await viewModel.refreshProfile()
                draftProfile = viewModel.userProfile
                await viewModel.refreshMemories()
                await viewModel.refreshActivity()
                await viewModel.refreshArtifacts()
            }
            .sheet(item: $shareItem) { item in
                ActivityShareSheet(url: item.url)
            }
            .sheet(item: $editingMemory) { mem in
                EditMemorySheet(memory: mem, categories: categories) { newContent, newCategory, newPinned in
                    Task {
                        await viewModel.updateMemory(
                            id: mem.id,
                            content: newContent,
                            category: newCategory,
                            pinned: newPinned
                        )
                    }
                }
            }
        }
        .ruzuGlassSheet()
    }

    // MARK: - Tab 0: Sovereign Memory v2

    private var memoryList: some View {
        List {
            Section {
                DisclosureGroup(isExpanded: $isProfileExpanded) {
                    VStack(alignment: .leading, spacing: 10) {
                        TextField(tr("Prénom / Nom", "Full name"), text: $draftProfile.displayName)
                        TextField(tr("Ton préféré (ex: Direct et concis)", "Preferred tone (e.g. Direct and concise)"), text: $draftProfile.tone)
                        HStack(spacing: 10) {
                            TextField(tr("Langue (fr)", "Language (en)"), text: $draftProfile.language)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                            TextField(tr("Fuseau (Europe/Paris)", "Timezone (America/New_York)"), text: $draftProfile.timezone)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                        }
                        TextField(tr("Contexte pro / quotidien", "Work / daily context"), text: $draftProfile.workContext, axis: .vertical)
                            .lineLimit(2 ... 3)
                        TextField(tr("Signature email", "Email signature"), text: $draftProfile.emailSignature, axis: .vertical)
                            .lineLimit(2 ... 3)
                        TextField(tr("Résumé des préférences", "Preferences summary"), text: $draftProfile.preferencesSummary, axis: .vertical)
                            .lineLimit(2 ... 4)

                        Button {
                            successTrigger += 1
                            Task { await viewModel.saveUserProfile(draftProfile) }
                        } label: {
                            HStack {
                                if viewModel.isSavingProfile {
                                    RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4.5)
                                        .padding(.vertical, 4)
                                } else {
                                    Label(tr("Enregistrer le profil", "Save profile"), systemImage: "checkmark.circle.fill")
                                        .foregroundStyle(RuzuTheme.onInk)
                                }
                            }
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(RuzuTheme.jade)
                        .disabled(viewModel.isSavingProfile)

                        if let status = viewModel.profileStatusMessage, !status.isEmpty {
                            Text(status)
                                .font(.caption)
                                .foregroundStyle(RuzuTheme.jade)
                        }
                    }
                    .padding(.top, 6)
                } label: {
                    HStack(spacing: 10) {
                        Image(systemName: "person.text.rectangle.fill")
                            .foregroundStyle(RuzuTheme.jade)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(tr("Mon Profil & Style", "My Profile & Style"))
                                .font(.subheadline.weight(.semibold))
                            let summary = [draftProfile.displayName, draftProfile.tone]
                                .filter { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
                                .joined(separator: " · ")
                            Text(summary.isEmpty ? tr("Personnalise ton nom, ton style et ta signature", "Customize your name, tone, and signature") : summary)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    }
                }
            }

            Section(tr("Ajouter un souvenir", "Add a memory")) {
                TextField(tr("Ex : Je préfère les vols directs le matin", "e.g. I prefer direct morning flights"), text: $newMemoryText, axis: .vertical)
                    .lineLimit(2 ... 4)
                Picker(tr("Catégorie", "Category"), selection: $selectedCategory) {
                    ForEach(categories, id: \.key) { cat in
                        Text(cat.label).tag(cat.key)
                    }
                }
                Button {
                    let clean = newMemoryText.trimmingCharacters(in: .whitespacesAndNewlines)
                    guard !clean.isEmpty else { return }
                    successTrigger += 1
                    newMemoryText = ""
                    Task { await viewModel.addMemory(content: clean, category: selectedCategory) }
                } label: {
                    Label(tr("Mémoriser", "Remember"), systemImage: "plus.circle.fill")
                        .fontWeight(.semibold)
                }
                .disabled(newMemoryText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }

            Section {
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(.secondary)
                    TextField(tr("Rechercher dans ta mémoire…", "Search your memory…"), text: $memorySearchQuery)
                        .autocorrectionDisabled()
                    if !memorySearchQuery.isEmpty {
                        Button {
                            memorySearchQuery = ""
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(.secondary)
                        }
                        .buttonStyle(.plain)
                    }
                }

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(memoryFilterChips, id: \.key) { chip in
                            filterChip(
                                title: chip.label,
                                isSelected: memoryFilterCategory == chip.key
                            ) {
                                memoryFilterCategory = chip.key
                            }
                        }
                    }
                    .padding(.vertical, 2)
                }

                HStack(spacing: 10) {
                    Button {
                        successTrigger += 1
                        Task { await viewModel.consolidateMemories() }
                    } label: {
                        if viewModel.isConsolidatingMemories {
                            RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 3)
                        } else {
                            Label(tr("Consolider", "Consolidate"), systemImage: "sparkles")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(RuzuTheme.onInk)
                        }
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(RuzuTheme.jade)
                    .disabled(viewModel.isConsolidatingMemories)

                    Menu {
                        Button(tr("Exporter en Markdown (.md)", "Export as Markdown (.md)")) {
                            Task {
                                if let url = await viewModel.exportMemoriesToTempFile(format: "md") {
                                    exportedMemoryUrl = url
                                    shareItem = ShareableArtifactFile(url: url)
                                }
                            }
                        }
                        Button(tr("Exporter en JSON (.json)", "Export as JSON (.json)")) {
                            Task {
                                if let url = await viewModel.exportMemoriesToTempFile(format: "json") {
                                    exportedMemoryUrl = url
                                    shareItem = ShareableArtifactFile(url: url)
                                }
                            }
                        }
                    } label: {
                        Label(tr("Exporter", "Export"), systemImage: "square.and.arrow.up")
                            .font(.caption.weight(.semibold))
                    }
                    .buttonStyle(.bordered)
                    .tint(RuzuTheme.jade)

                    if let exportedUrl = exportedMemoryUrl {
                        ShareLink(item: exportedUrl) {
                            Image(systemName: "doc.badge.arrow.up")
                                .font(.caption)
                        }
                        .buttonStyle(.bordered)
                    }

                    Spacer()
                }

                if let status = viewModel.memoryStatusMessage, !status.isEmpty {
                    Text(status)
                        .font(.caption)
                        .foregroundStyle(RuzuTheme.jade)
                }
            } header: {
                Text(tr("Recherche, Consolidation & Sauvegarde", "Search, Consolidation & Backup"))
            }

            Section(tr(
                "Ce que Ruzu retient sur ton serveur privé (\(filteredMemories.count))",
                "What Ruzu remembers on your private server (\(filteredMemories.count))"
            )) {
                if filteredMemories.isEmpty {
                    Text(viewModel.memories.isEmpty
                        ? tr(
                            "Aucune mémoire enregistrée pour le moment. Dis simplement à Ruzu ce qu'il doit retenir dans le fil.",
                            "No memories saved yet. Just tell Ruzu what to remember in chat."
                        )
                        : tr("Aucun souvenir ne correspond à ce filtre.", "No memories match this filter."))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(filteredMemories) { mem in
                        VStack(alignment: .leading, spacing: 6) {
                            HStack(spacing: 6) {
                                if mem.pinned {
                                    Image(systemName: "pin.fill")
                                        .font(.caption2)
                                        .foregroundStyle(RuzuTheme.accent)
                                }
                                Text(categoryLabel(mem.category))
                                    .font(.caption2.weight(.semibold))
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 2)
                                    .background(RuzuTheme.positiveTint)
                                    .foregroundStyle(RuzuTheme.jade)
                                    .clipShape(Capsule())
                                Text(mem.source == "user" ? tr("Ajouté par toi", "Added by you") : tr("Appris par Ruzu", "Learned by Ruzu"))
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                                Spacer()
                                Button {
                                    selectionTrigger += 1
                                    Task { await viewModel.updateMemory(id: mem.id, pinned: !mem.pinned) }
                                } label: {
                                    Image(systemName: mem.pinned ? "pin.slash" : "pin")
                                        .font(.caption)
                                        .foregroundStyle(mem.pinned ? RuzuTheme.accent : RuzuTheme.textMuted)
                                        .contentTransition(.symbolEffect(.replace))
                                        .padding(4)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel(mem.pinned ? tr("Désépingler", "Unpin") : tr("Épingler", "Pin"))

                                Button {
                                    editingMemory = mem
                                } label: {
                                    Image(systemName: "pencil")
                                        .font(.caption)
                                        .foregroundStyle(RuzuTheme.jade)
                                        .padding(4)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel(tr("Modifier ce souvenir", "Edit this memory"))
                            }
                            Text(mem.content)
                                .font(.subheadline)
                        }
                        .padding(.vertical, 4)
                        .swipeActions(edge: .leading) {
                            Button {
                                Task { await viewModel.updateMemory(id: mem.id, pinned: !mem.pinned) }
                            } label: {
                                Label(mem.pinned ? tr("Désépingler", "Unpin") : tr("Épingler", "Pin"), systemImage: mem.pinned ? "pin.slash" : "pin")
                            }
                            .tint(RuzuTheme.jade)
                        }
                        .swipeActions(edge: .trailing) {
                            Button(role: .destructive) {
                                warningTrigger += 1
                                Task { await viewModel.deleteMemory(id: mem.id) }
                            } label: {
                                Label(tr("Oublier", "Forget"), systemImage: "trash")
                            }
                        }
                    }
                }
            }
        }
        .scrollContentBackground(.hidden)
    }

    // MARK: - Tab 1: Audit Trail v2

    private var activityList: some View {
        List {
            Section {
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(.secondary)
                    TextField(tr("Filtrer actions, outils, domaines…", "Filter actions, tools, domains…"), text: $activitySearchQuery)
                        .autocorrectionDisabled()
                    if !activitySearchQuery.isEmpty {
                        Button {
                            activitySearchQuery = ""
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(.secondary)
                        }
                        .buttonStyle(.plain)
                    }
                }

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(activityCategories, id: \.key) { cat in
                            filterChip(
                                title: cat.label,
                                isSelected: activityFilterCategory == cat.key
                            ) {
                                activityFilterCategory = cat.key
                            }
                        }
                    }
                    .padding(.vertical, 2)
                }

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(activityStatuses, id: \.key) { st in
                            filterChip(
                                title: st.label,
                                isSelected: activityFilterStatus == st.key
                            ) {
                                activityFilterStatus = st.key
                            }
                        }
                    }
                    .padding(.vertical, 2)
                }

                HStack {
                    Button {
                        selectionTrigger += 1
                        isExportingActivityCsv = true
                        Task {
                            defer { isExportingActivityCsv = false }
                            if let csvUrl = await viewModel.exportActivityCsvToTempFile() {
                                successTrigger += 1
                                shareItem = ShareableArtifactFile(url: csvUrl)
                            }
                        }
                    } label: {
                        if isExportingActivityCsv {
                            RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 3)
                        } else {
                            Label(tr("Exporter CSV", "Export CSV"), systemImage: "tablecells.badge.ellipsis")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(RuzuTheme.onInk)
                        }
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(RuzuTheme.jade)
                    .disabled(isExportingActivityCsv)

                    Spacer()

                    Text(tr(
                        "\(filteredActivity.count) entrée\(filteredActivity.count > 1 ? "s" : "")",
                        "\(filteredActivity.count) entr\(filteredActivity.count == 1 ? "y" : "ies")"
                    ))
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
            } header: {
                Text(tr("Filtres & Export", "Filters & Export"))
            }

            if filteredActivity.isEmpty {
                Section {
                    Text(viewModel.activityLog.isEmpty
                        ? tr(
                            "Aucune activité enregistrée pour le moment. Les lectures web, actions connecteurs, routines et décisions Sentinel apparaîtront ici.",
                            "No activity recorded yet. Web reads, connector actions, routines, and Sentinel approvals will appear here."
                        )
                        : tr("Aucune activité ne correspond aux filtres actifs.", "No activity matches the active filters."))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            } else {
                Section(tr("Historique transparent", "Transparent history")) {
                    ForEach(filteredActivity) { entry in
                        let hasThread = (entry.threadId?.isEmpty == false)
                        Button {
                            guard let tid = entry.threadId, !tid.isEmpty else { return }
                            Task {
                                await viewModel.selectThread(id: tid)
                                dismiss()
                            }
                        } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                HStack(spacing: 6) {
                                    Text(entry.title)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(RuzuTheme.textHi)
                                        .lineLimit(1)
                                    Spacer()
                                    Text(statusLabel(entry.status))
                                        .font(.caption2.weight(.semibold))
                                        .padding(.horizontal, 8)
                                        .padding(.vertical, 2)
                                        .background(statusColor(entry.status).opacity(0.16))
                                        .foregroundStyle(statusColor(entry.status))
                                        .clipShape(Capsule())
                                }
                                if !entry.detail.isEmpty {
                                    Text(entry.detail)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(2)
                                }
                                HStack(spacing: 6) {
                                    Text(activityCategoryLabel(entry.category))
                                        .font(.caption2.weight(.medium))
                                        .padding(.horizontal, 6)
                                        .padding(.vertical, 2)
                                        .background(RuzuTheme.elevated)
                                        .foregroundStyle(RuzuTheme.textMuted)
                                        .clipShape(Capsule())

                                    if let engine = entry.engineId, !engine.isEmpty {
                                        Text(engine)
                                            .font(.caption2.weight(.medium))
                                            .padding(.horizontal, 6)
                                            .padding(.vertical, 2)
                                            .background(RuzuTheme.positiveTint)
                                            .foregroundStyle(RuzuTheme.jade)
                                            .clipShape(Capsule())
                                    }

                                    if let ms = entry.durationMs, ms >= 0 {
                                        Text(formatDurationMs(ms))
                                            .font(.caption2.monospacedDigit())
                                            .padding(.horizontal, 6)
                                            .padding(.vertical, 2)
                                            .background(RuzuTheme.elevated)
                                            .foregroundStyle(RuzuTheme.textMuted)
                                            .clipShape(Capsule())
                                    }

                                    Spacer()

                                    if entry.createdAt > 0 {
                                        Text(Date(timeIntervalSince1970: Double(entry.createdAt) / 1000.0), style: .relative)
                                            .font(.caption2)
                                            .foregroundStyle(.tertiary)
                                    }

                                    if hasThread {
                                        Image(systemName: "arrow.up.right.square")
                                            .font(.caption2)
                                            .foregroundStyle(RuzuTheme.jade)
                                    }
                                }
                            }
                            .padding(.vertical, 4)
                        }
                        .buttonStyle(.plain)
                        .disabled(!hasThread)
                    }
                }
            }
        }
        .scrollContentBackground(.hidden)
    }

    // MARK: - Tab 2: Artifacts

    private var artifactsList: some View {
        List {
            if viewModel.artifacts.isEmpty {
                Section {
                    Text(tr(
                        "Aucun fichier publié pour le moment. Lorsque Ruzu génère un rapport Markdown, un CSV, un PDF ou une synthèse sur ton serveur privé, il apparaît ici prêt à partager.",
                        "No files published yet. When Ruzu generates a Markdown report, CSV, PDF, or summary on your private server, it appears here ready to share."
                    ))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            } else {
                Section(tr("Livrables sur ton serveur privé", "Files on your private server")) {
                    ForEach(viewModel.artifacts) { artifact in
                        let isDownloading = viewModel.isDownloadingArtifactId == artifact.id
                        VStack(alignment: .leading, spacing: 8) {
                            HStack(alignment: .top, spacing: 10) {
                                Image(systemName: artifactIcon(for: artifact))
                                    .font(.title3)
                                    .foregroundStyle(RuzuTheme.jade)
                                    .frame(width: 26)
                                    .padding(.top, 2)

                                VStack(alignment: .leading, spacing: 3) {
                                    Text(artifact.title)
                                        .font(.subheadline.weight(.semibold))
                                    Text("\(artifact.filename) · \(formatByteCount(artifact.sizeBytes))")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(1)
                                    if artifact.createdAt > 0 {
                                        Text(Date(timeIntervalSince1970: Double(artifact.createdAt) / 1000.0), style: .relative)
                                            .font(.caption2)
                                            .foregroundStyle(.tertiary)
                                    }
                                }
                            }

                            HStack(spacing: 10) {
                                if let cachedUrl = cachedFileUrls[artifact.id] {
                                    ShareLink(item: cachedUrl) {
                                        Label(tr("Partager", "Share"), systemImage: "square.and.arrow.up")
                                            .font(.caption.weight(.semibold))
                                    }
                                    .buttonStyle(.borderedProminent)
                                    .tint(RuzuTheme.jade)
                                    .foregroundStyle(RuzuTheme.onInk)
                                } else {
                                    Button {
                                        selectionTrigger += 1
                                        Task {
                                            if let fileUrl = await viewModel.downloadArtifactToTempFile(artifact) {
                                                successTrigger += 1
                                                cachedFileUrls[artifact.id] = fileUrl
                                                shareItem = ShareableArtifactFile(url: fileUrl)
                                            }
                                        }
                                    } label: {
                                        if isDownloading {
                                            RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4)
                                                .padding(.horizontal, 6)
                                                .padding(.vertical, 3)
                                        } else {
                                            Label(tr("Télécharger & Partager", "Download & Share"), systemImage: "arrow.down.doc")
                                                .font(.caption.weight(.semibold))
                                                .foregroundStyle(RuzuTheme.onInk)
                                        }
                                    }
                                    .buttonStyle(.borderedProminent)
                                    .tint(RuzuTheme.jade)
                                    .disabled(isDownloading)
                                }

                                Spacer()

                                Button(role: .destructive) {
                                    warningTrigger += 1
                                    cachedFileUrls.removeValue(forKey: artifact.id)
                                    Task { await viewModel.deleteArtifact(id: artifact.id) }
                                } label: {
                                    Label(tr("Supprimer", "Delete"), systemImage: "trash")
                                        .font(.caption)
                                }
                                .buttonStyle(.borderless)
                            }
                        }
                        .padding(.vertical, 4)
                        .swipeActions(edge: .trailing) {
                            Button(role: .destructive) {
                                warningTrigger += 1
                                cachedFileUrls.removeValue(forKey: artifact.id)
                                Task { await viewModel.deleteArtifact(id: artifact.id) }
                            } label: {
                                Label(tr("Supprimer", "Delete"), systemImage: "trash")
                            }
                        }
                    }
                }
            }
        }
        .scrollContentBackground(.hidden)
    }

    // MARK: - Helpers

    private func filterChip(title: String, isSelected: Bool, action: @escaping () -> Void) -> some View {
        Button {
            selectionTrigger += 1
            withAnimation(RuzuMotion.resolve(RuzuMotion.spatialFast, reduceMotion: reduceMotion)) {
                action()
            }
        } label: {
            Text(title)
                .font(.caption.weight(isSelected ? .semibold : .medium))
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(isSelected ? RuzuTheme.jade : RuzuTheme.elevated, in: Capsule())
                .foregroundStyle(isSelected ? RuzuTheme.onInk : RuzuTheme.textHi)
        }
        .buttonStyle(RuzuSpringButtonStyle())
    }

    private func categoryLabel(_ key: String) -> String {
        categories.first(where: { $0.key == key })?.label ?? tr("Fait", "Fact")
    }

    private func activityCategoryLabel(_ key: String) -> String {
        activityCategories.first(where: { $0.key == key })?.label ?? key.capitalized
    }

    private func formatDurationMs(_ ms: Int64) -> String {
        if ms < 1000 { return "\(ms) ms" }
        return String(format: "%.1f s", Double(ms) / 1000.0)
    }

    private func statusLabel(_ status: String) -> String {
        switch status {
        case "approved": return tr("Validé Sentinel", "Sentinel Approved")
        case "draft": return tr("Brouillon", "Draft")
        case "denied": return tr("Refusé", "Denied")
        case "blocked": return tr("Bloqué", "Blocked")
        case "error": return tr("Erreur", "Error")
        default: return tr("Exécuté", "Completed")
        }
    }

    private func statusColor(_ status: String) -> Color {
        switch status {
        case "denied", "blocked": return RuzuTheme.amber
        case "error": return .red
        default: return RuzuTheme.jade
        }
    }

    private func artifactIcon(for artifact: ArtifactRecord) -> String {
        let lowerName = artifact.filename.lowercased()
        let lowerMime = artifact.mimeType.lowercased()
        if lowerName.hasSuffix(".csv") || lowerMime.contains("csv") || lowerMime.contains("spreadsheet") {
            return "tablecells.fill"
        }
        if lowerName.hasSuffix(".pdf") || lowerMime.contains("pdf") {
            return "doc.richtext.fill"
        }
        if lowerMime.hasPrefix("image/") || lowerName.hasSuffix(".png") || lowerName.hasSuffix(".jpg") {
            return "photo.fill"
        }
        if lowerName.hasSuffix(".json") || lowerMime.contains("json") {
            return "curlybraces"
        }
        if lowerName.hasSuffix(".md") || lowerName.hasSuffix(".txt") || lowerMime.hasPrefix("text/") {
            return "doc.text.fill"
        }
        return "doc.fill"
    }

    private func formatByteCount(_ bytes: Int64) -> String {
        ByteCountFormatter.string(fromByteCount: max(0, bytes), countStyle: .file)
    }
}

private struct EditMemorySheet: View {
    let memory: MemoryRecord
    let categories: [(key: String, label: String)]
    let onSave: (String, String, Bool) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var content: String
    @State private var category: String
    @State private var pinned: Bool

    init(
        memory: MemoryRecord,
        categories: [(key: String, label: String)],
        onSave: @escaping (String, String, Bool) -> Void
    ) {
        self.memory = memory
        self.categories = categories
        self.onSave = onSave
        _content = State(initialValue: memory.content)
        _category = State(initialValue: memory.category)
        _pinned = State(initialValue: memory.pinned)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section(tr("Contenu", "Content")) {
                    TextField(tr("Souvenir", "Memory"), text: $content, axis: .vertical)
                        .lineLimit(3 ... 6)
                }
                Section(tr("Classement", "Organization")) {
                    Picker(tr("Catégorie", "Category"), selection: $category) {
                        ForEach(categories, id: \.key) { cat in
                            Text(cat.label).tag(cat.key)
                        }
                    }
                    Toggle(tr("Épingler (prioritaire dans chaque session)", "Pin (prioritized in every session)"), isOn: $pinned)
                }
            }
            .scrollContentBackground(.hidden)
            .navigationTitle(tr("Modifier le souvenir", "Edit memory"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(tr("Annuler", "Cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(tr("Enregistrer", "Save")) {
                        let clean = content.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !clean.isEmpty else { return }
                        onSave(clean, category, pinned)
                        dismiss()
                    }
                    .disabled(content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
        .ruzuGlassSheet()
    }
}
