import SwiftUI

struct ThreadsSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss

    @State private var newKind = "chat"
    @State private var newTitle = ""
    @State private var newGoalSummary = ""
    @State private var searchQuery = ""
    @State private var searchTask: Task<Void, Never>?
    @State private var selectionTrigger = 0
    @State private var successTrigger = 0
    @State private var warningTrigger = 0

    private var displayedThreads: [ThreadRecord] {
        let base = viewModel.threads.isEmpty
            ? [ThreadRecord(id: "main", title: tr("Fil principal", "Main thread"), kind: "chat", status: "active", pinned: true)]
            : viewModel.threads
        return base.sorted { a, b in
            if a.id == "main" { return true }
            if b.id == "main" { return false }
            if a.pinned != b.pinned { return a.pinned }
            return a.updatedAt > b.updatedAt
        }
    }

    var body: some View {
        NavigationStack {
            List {
                Section(tr("Recherche dans tous les fils", "Search across all threads")) {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .foregroundStyle(.secondary)
                        TextField(tr("Rechercher un message, un vol, une facture…", "Search a message, flight, invoice…"), text: $searchQuery)
                            .autocorrectionDisabled()
                            .submitLabel(.search)
                            .onSubmit {
                                triggerCrossThreadSearch(immediate: true)
                            }
                        if !searchQuery.isEmpty {
                            Button {
                                searchQuery = ""
                                searchTask?.cancel()
                                viewModel.crossThreadSearchResults = []
                            } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .foregroundStyle(.secondary)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .onChange(of: searchQuery) { _, _ in
                        triggerCrossThreadSearch(immediate: false)
                    }

                    if !searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        if viewModel.isSearchingThreads {
                            HStack(spacing: 10) {
                                RuzuSealSpinner(size: 16, tint: RuzuTheme.jade)
                                Text(tr("Recherche en cours…", "Searching…"))
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        } else if viewModel.crossThreadSearchResults.isEmpty {
                            Text(tr("Aucun message trouvé pour « \(searchQuery) ».", "No messages found for \"\(searchQuery)\"."))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        } else {
                            ForEach(viewModel.crossThreadSearchResults) { hit in
                                Button {
                                    selectionTrigger += 1
                                    Task {
                                        await viewModel.selectThread(id: hit.threadId)
                                        dismiss()
                                    }
                                } label: {
                                    VStack(alignment: .leading, spacing: 4) {
                                        HStack(spacing: 6) {
                                            Text(hit.threadTitle)
                                                .font(.caption.weight(.semibold))
                                                .foregroundStyle(RuzuTheme.jade)
                                                .lineLimit(1)
                                            Text("·")
                                                .font(.caption2)
                                                .foregroundStyle(.tertiary)
                                            Text(hit.role == "user" ? tr("Toi", "You") : "Ruzu")
                                                .font(.caption2)
                                                .foregroundStyle(.secondary)
                                            Spacer()
                                            if hit.createdAt > 0 {
                                                Text(Date(timeIntervalSince1970: Double(hit.createdAt) / 1000.0), style: .relative)
                                                    .font(.caption2)
                                                    .foregroundStyle(.tertiary)
                                            }
                                            Image(systemName: "arrow.right.circle")
                                                .font(.caption)
                                                .foregroundStyle(RuzuTheme.jade)
                                        }
                                        Text(hit.snippet)
                                            .font(.caption)
                                            .foregroundStyle(RuzuTheme.textHi)
                                            .lineLimit(3)
                                    }
                                    .padding(.vertical, 3)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }

                Section(tr("Fils & Objectifs", "Threads & Goals")) {
                    ForEach(displayedThreads) { thread in
                        let isActive = thread.id == viewModel.activeThreadId
                        Button {
                            selectionTrigger += 1
                            Task {
                                await viewModel.selectThread(id: thread.id)
                                dismiss()
                            }
                        } label: {
                            HStack(alignment: .top, spacing: 12) {
                                Image(systemName: thread.kind == "goal" ? "target" : "bubble.left.and.bubble.right.fill")
                                    .font(.body)
                                    .foregroundStyle(thread.kind == "goal" ? RuzuTheme.accent : RuzuTheme.jade)
                                    .frame(width: 24, height: 24)
                                    .padding(.top, 2)

                                VStack(alignment: .leading, spacing: 4) {
                                    HStack(spacing: 6) {
                                        Text(thread.title)
                                            .font(.headline)
                                            .foregroundStyle(RuzuTheme.textHi)
                                            .lineLimit(1)

                                        if thread.kind == "goal" {
                                            Text(tr("Objectif", "Goal"))
                                                .font(.caption2.weight(.semibold))
                                                .padding(.horizontal, 6)
                                                .padding(.vertical, 2)
                                                .background(RuzuTheme.accent.opacity(0.18))
                                                .foregroundStyle(RuzuTheme.accent)
                                                .clipShape(Capsule())
                                        }

                                        if thread.pinned && thread.id != "main" {
                                            Image(systemName: "pin.fill")
                                                .font(.caption2)
                                                .foregroundStyle(RuzuTheme.textMuted)
                                        }

                                        Spacer()

                                        if isActive {
                                            Image(systemName: "checkmark.circle.fill")
                                                .foregroundStyle(RuzuTheme.jade)
                                        }
                                    }

                                    let subtitle = thread.kind == "goal" && !thread.goalSummary.isEmpty
                                        ? thread.goalSummary
                                        : thread.lastMessagePreview
                                    if !subtitle.isEmpty {
                                        Text(subtitle)
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                            .lineLimit(2)
                                    }

                                    HStack(spacing: 8) {
                                        Text(tr(
                                            "\(thread.messageCount) message\(thread.messageCount > 1 ? "s" : "")",
                                            "\(thread.messageCount) message\(thread.messageCount == 1 ? "" : "s")"
                                        ))
                                            .font(.caption2)
                                            .foregroundStyle(.tertiary)
                                        if thread.updatedAt > 0 {
                                            Text("·")
                                                .font(.caption2)
                                                .foregroundStyle(.tertiary)
                                            Text(Date(timeIntervalSince1970: Double(thread.updatedAt) / 1000.0), style: .relative)
                                                .font(.caption2)
                                                .foregroundStyle(.tertiary)
                                        }
                                    }
                                }
                            }
                            .padding(.vertical, 4)
                        }
                        .listRowBackground(isActive ? RuzuTheme.elevated : nil)
                        .swipeActions(edge: .leading) {
                            if thread.id != "main" {
                                Button {
                                    selectionTrigger += 1
                                    Task { await viewModel.togglePinThread(id: thread.id) }
                                } label: {
                                    Label(
                                        thread.pinned ? tr("Désépingler", "Unpin") : tr("Épingler", "Pin"),
                                        systemImage: thread.pinned ? "pin.slash" : "pin"
                                    )
                                }
                                .tint(RuzuTheme.jade)
                            }
                        }
                        .swipeActions(edge: .trailing) {
                            Button(role: .destructive) {
                                warningTrigger += 1
                                Task { await viewModel.deleteThread(id: thread.id) }
                            } label: {
                                Label(
                                    thread.id == "main" ? tr("Vider", "Clear") : tr("Supprimer", "Delete"),
                                    systemImage: "trash"
                                )
                            }
                        }
                    }
                }

                Section {
                    Picker(tr("Type", "Type"), selection: $newKind) {
                        Text(tr("Discussion", "Chat")).tag("chat")
                        Text(tr("Objectif autonome", "Autonomous goal")).tag("goal")
                    }
                    .pickerStyle(.segmented)

                    TextField(
                        newKind == "goal"
                            ? tr("Titre de l'objectif (ex: Voyage Japon)", "Goal title (e.g. Japan trip)")
                            : tr("Titre du fil (ex: Factures Q4)", "Thread title (e.g. Q4 Invoices)"),
                        text: $newTitle
                    )

                    if newKind == "goal" {
                        TextField(
                            tr("Contexte ou résultat attendu (optionnel)", "Context or desired outcome (optional)"),
                            text: $newGoalSummary,
                            axis: .vertical
                        )
                        .lineLimit(2 ... 4)
                    }

                    let isCreateDisabled = newTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                    Button {
                        let title = newTitle.trimmingCharacters(in: .whitespacesAndNewlines)
                        let summary = newGoalSummary.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !title.isEmpty else { return }
                        successTrigger += 1
                        newTitle = ""
                        newGoalSummary = ""
                        Task {
                            await viewModel.createThread(
                                title: title,
                                kind: newKind,
                                goalSummary: summary.isEmpty ? nil : summary
                            )
                            dismiss()
                        }
                    } label: {
                        Label(
                            newKind == "goal" ? tr("Créer l'objectif", "Create goal") : tr("Créer le fil", "Create thread"),
                            systemImage: newKind == "goal" ? "target" : "plus.bubble.fill"
                        )
                        .fontWeight(.semibold)
                        .foregroundStyle(isCreateDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
                        .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(RuzuTheme.jade)
                    .disabled(isCreateDisabled)
                } header: {
                    Text(tr("Nouveau fil ou objectif", "New thread or goal"))
                } footer: {
                    Text(tr(
                        "Chaque fil dispose de sa propre session sur ton serveur privé tout en partageant ta mémoire, tes connecteurs et Sentinel.",
                        "Each thread has its own session on your private server while sharing your memory, connectors, and Sentinel."
                    ))
                }
            }
            .scrollContentBackground(.hidden)
            .navigationTitle(tr("Fils & Objectifs", "Threads & Goals"))
            .navigationBarTitleDisplayMode(.inline)
            .sensoryFeedback(.selection, trigger: selectionTrigger)
            .sensoryFeedback(.success, trigger: successTrigger)
            .sensoryFeedback(.warning, trigger: warningTrigger)
            .task {
                await viewModel.refreshThreads()
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(tr("Fermer", "Close")) { dismiss() }
                }
            }
            .onDisappear {
                searchTask?.cancel()
            }
        }
        .ruzuGlassSheet()
    }

    private func triggerCrossThreadSearch(immediate: Bool) {
        searchTask?.cancel()
        let query = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else {
            viewModel.crossThreadSearchResults = []
            viewModel.isSearchingThreads = false
            return
        }
        searchTask = Task {
            if !immediate {
                try? await Task.sleep(for: .milliseconds(260))
            }
            guard !Task.isCancelled else { return }
            await viewModel.searchMessagesCrossThread(query: query)
        }
    }
}
