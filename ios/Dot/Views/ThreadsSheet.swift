import SwiftUI

struct ThreadsSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss

    @State private var newKind = "chat"
    @State private var newTitle = ""
    @State private var newGoalSummary = ""
    @State private var searchQuery = ""
    @State private var searchTask: Task<Void, Never>?

    private var displayedThreads: [ThreadRecord] {
        let base = viewModel.threads.isEmpty
            ? [ThreadRecord(id: "main", title: "Fil principal", kind: "chat", status: "active", pinned: true)]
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
                Section("Recherche dans tous les fils") {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .foregroundStyle(.secondary)
                        TextField("Rechercher un message, un vol, une facture…", text: $searchQuery)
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
                            HStack(spacing: 8) {
                                ProgressView()
                                    .controlSize(.small)
                                Text("Recherche épisodique en cours…")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        } else if viewModel.crossThreadSearchResults.isEmpty {
                            Text("Aucun message trouvé pour « \(searchQuery) ».")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        } else {
                            ForEach(viewModel.crossThreadSearchResults) { hit in
                                Button {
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
                                            Text(hit.role == "user" ? "Toi" : "Ruzu")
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

                Section("Fils & Objectifs") {
                    ForEach(displayedThreads) { thread in
                        let isActive = thread.id == viewModel.activeThreadId
                        Button {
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
                                            Text("Objectif")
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
                                        Text("\(thread.messageCount) message\(thread.messageCount > 1 ? "s" : "")")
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
                                    Task { await viewModel.togglePinThread(id: thread.id) }
                                } label: {
                                    Label(thread.pinned ? "Désépingler" : "Épingler", systemImage: thread.pinned ? "pin.slash" : "pin")
                                }
                                .tint(RuzuTheme.jade)
                            }
                        }
                        .swipeActions(edge: .trailing) {
                            Button(role: .destructive) {
                                Task { await viewModel.deleteThread(id: thread.id) }
                            } label: {
                                Label(thread.id == "main" ? "Vider" : "Supprimer", systemImage: "trash")
                            }
                        }
                    }
                }

                Section {
                    Picker("Type", selection: $newKind) {
                        Text("Discussion").tag("chat")
                        Text("Objectif autonome").tag("goal")
                    }
                    .pickerStyle(.segmented)

                    TextField(
                        newKind == "goal" ? "Titre de l'objectif (ex: Voyage Japon)" : "Titre du fil (ex: Factures Q4)",
                        text: $newTitle
                    )

                    if newKind == "goal" {
                        TextField(
                            "Contexte ou résultat attendu (optionnel)",
                            text: $newGoalSummary,
                            axis: .vertical
                        )
                        .lineLimit(2 ... 4)
                    }

                    Button {
                        let title = newTitle.trimmingCharacters(in: .whitespacesAndNewlines)
                        let summary = newGoalSummary.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !title.isEmpty else { return }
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
                            newKind == "goal" ? "Créer l'objectif" : "Créer le fil",
                            systemImage: newKind == "goal" ? "target" : "plus.bubble.fill"
                        )
                        .fontWeight(.semibold)
                        .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(RuzuTheme.jade)
                    .foregroundStyle(RuzuTheme.onInk)
                    .disabled(newTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                } header: {
                    Text("Nouveau fil ou objectif")
                } footer: {
                    Text("Chaque fil dispose de sa propre session sur ta VM tout en partageant ta mémoire, tes connecteurs et Sentinel.")
                }
            }
            .navigationTitle("Fils & Objectifs")
            .navigationBarTitleDisplayMode(.inline)
            .task {
                await viewModel.refreshThreads()
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Fermer") { dismiss() }
                }
            }
            .onDisappear {
                searchTask?.cancel()
            }
        }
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
