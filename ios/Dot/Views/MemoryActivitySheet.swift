import SwiftUI

struct MemoryActivitySheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss

    @State private var selectedTab = 0
    @State private var newMemoryText = ""
    @State private var selectedCategory = "preference"

    private let categories: [(key: String, label: String)] = [
        ("preference", "Préférence"),
        ("fact", "Fait"),
        ("instruction", "Consigne"),
        ("contact", "Contact"),
        ("goal", "Objectif")
    ]

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("Vue", selection: $selectedTab) {
                    Text("Mémoire (\(viewModel.memories.count))").tag(0)
                    Text("Activité (\(viewModel.activityLog.count))").tag(1)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.vertical, 10)

                if selectedTab == 0 {
                    memoryList
                } else {
                    activityList
                }
            }
            .navigationTitle(selectedTab == 0 ? "Mémoire souveraine" : "Journal d'activité")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Fermer") { dismiss() }
                }
            }
            .task {
                await viewModel.refreshMemories()
                await viewModel.refreshActivity()
            }
        }
    }

    private var memoryList: some View {
        List {
            Section("Ajouter un souvenir") {
                TextField("Ex : Je préfère les vols directs le matin", text: $newMemoryText, axis: .vertical)
                    .lineLimit(2 ... 4)
                Picker("Catégorie", selection: $selectedCategory) {
                    ForEach(categories, id: \.key) { cat in
                        Text(cat.label).tag(cat.key)
                    }
                }
                Button {
                    let clean = newMemoryText.trimmingCharacters(in: .whitespacesAndNewlines)
                    guard !clean.isEmpty else { return }
                    newMemoryText = ""
                    Task { await viewModel.addMemory(content: clean, category: selectedCategory) }
                } label: {
                    Label("Mémoriser", systemImage: "plus.circle.fill")
                        .fontWeight(.semibold)
                }
                .disabled(newMemoryText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }

            Section("Ce que Ruzu retient sur ta VM") {
                if viewModel.memories.isEmpty {
                    Text("Aucune mémoire enregistrée pour le moment. Dis simplement à Ruzu ce qu'il doit retenir dans le fil.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(viewModel.memories) { mem in
                        VStack(alignment: .leading, spacing: 6) {
                            HStack(spacing: 8) {
                                Text(categoryLabel(mem.category))
                                    .font(.caption2.weight(.semibold))
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 2)
                                    .background(RuzuTheme.positiveTint)
                                    .foregroundStyle(RuzuTheme.jade)
                                    .clipShape(Capsule())
                                Text(mem.source == "user" ? "Ajouté par toi" : "Appris par Ruzu")
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                            }
                            Text(mem.content)
                                .font(.subheadline)
                        }
                        .padding(.vertical, 4)
                        .swipeActions(edge: .trailing) {
                            Button(role: .destructive) {
                                Task { await viewModel.deleteMemory(id: mem.id) }
                            } label: {
                                Label("Oublier", systemImage: "trash")
                            }
                        }
                    }
                }
            }
        }
    }

    private var activityList: some View {
        List {
            if viewModel.activityLog.isEmpty {
                Section {
                    Text("Aucune activité enregistrée pour le moment. Les lectures web, actions connecteurs, routines et décisions Sentinel apparaîtront ici.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            } else {
                Section("Historique transparent") {
                    ForEach(viewModel.activityLog) { entry in
                        VStack(alignment: .leading, spacing: 5) {
                            HStack {
                                Text(entry.title)
                                    .font(.subheadline.weight(.semibold))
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
                            if entry.createdAt > 0 {
                                Text(Date(timeIntervalSince1970: Double(entry.createdAt) / 1000.0), style: .relative)
                                    .font(.caption2)
                                    .foregroundStyle(.tertiary)
                            }
                        }
                        .padding(.vertical, 4)
                    }
                }
            }
        }
    }

    private func categoryLabel(_ key: String) -> String {
        categories.first(where: { $0.key == key })?.label ?? "Fait"
    }

    private func statusLabel(_ status: String) -> String {
        switch status {
        case "approved": return "Validé Sentinel"
        case "draft": return "Brouillon"
        case "denied": return "Refusé"
        case "blocked": return "Bloqué"
        case "error": return "Erreur"
        default: return "Exécuté"
        }
    }

    private func statusColor(_ status: String) -> Color {
        switch status {
        case "denied", "blocked": return RuzuTheme.amber
        case "error": return .red
        default: return RuzuTheme.jade
        }
    }
}
