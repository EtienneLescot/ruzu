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

    @State private var selectedTab = 0
    @State private var newMemoryText = ""
    @State private var selectedCategory = "preference"
    @State private var shareItem: ShareableArtifactFile?
    @State private var cachedFileUrls: [String: URL] = [:]

    private let categories: [(key: String, label: String)] = [
        ("preference", "Préférence"),
        ("fact", "Fait"),
        ("instruction", "Consigne"),
        ("contact", "Contact"),
        ("goal", "Objectif")
    ]

    private var navigationTitleText: String {
        switch selectedTab {
        case 0: return "Mémoire souveraine"
        case 1: return "Journal d'activité"
        default: return "Fichiers & Livrables"
        }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("Vue", selection: $selectedTab) {
                    Text("Mémoire (\(viewModel.memories.count))").tag(0)
                    Text("Activité (\(viewModel.activityLog.count))").tag(1)
                    Text("Fichiers (\(viewModel.artifacts.count))").tag(2)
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
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Fermer") { dismiss() }
                }
            }
            .onAppear {
                selectedTab = viewModel.memoryActivityInitialTab
            }
            .onChange(of: viewModel.memoryActivityInitialTab) { _, nextTab in
                selectedTab = nextTab
            }
            .task {
                await viewModel.refreshMemories()
                await viewModel.refreshActivity()
                await viewModel.refreshArtifacts()
            }
            .sheet(item: $shareItem) { item in
                ActivityShareSheet(url: item.url)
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

    private var artifactsList: some View {
        List {
            if viewModel.artifacts.isEmpty {
                Section {
                    Text("Aucun fichier publié pour le moment. Lorsque Ruzu génère un rapport Markdown, un CSV, un PDF ou une synthèse sur ta VM, il apparaît ici prêt à partager.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            } else {
                Section("Livrables sur ta VM") {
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
                                        Label("Partager", systemImage: "square.and.arrow.up")
                                            .font(.caption.weight(.semibold))
                                    }
                                    .buttonStyle(.borderedProminent)
                                    .tint(RuzuTheme.jade)
                                    .foregroundStyle(RuzuTheme.onInk)
                                } else {
                                    Button {
                                        Task {
                                            if let fileUrl = await viewModel.downloadArtifactToTempFile(artifact) {
                                                cachedFileUrls[artifact.id] = fileUrl
                                                shareItem = ShareableArtifactFile(url: fileUrl)
                                            }
                                        }
                                    } label: {
                                        if isDownloading {
                                            ProgressView()
                                                .controlSize(.small)
                                        } else {
                                            Label("Télécharger & Partager", systemImage: "arrow.down.doc")
                                                .font(.caption.weight(.semibold))
                                        }
                                    }
                                    .buttonStyle(.borderedProminent)
                                    .tint(RuzuTheme.jade)
                                    .foregroundStyle(RuzuTheme.onInk)
                                    .disabled(isDownloading)
                                }

                                Spacer()

                                Button(role: .destructive) {
                                    cachedFileUrls.removeValue(forKey: artifact.id)
                                    Task { await viewModel.deleteArtifact(id: artifact.id) }
                                } label: {
                                    Label("Supprimer", systemImage: "trash")
                                        .font(.caption)
                                }
                                .buttonStyle(.borderless)
                            }
                        }
                        .padding(.vertical, 4)
                        .swipeActions(edge: .trailing) {
                            Button(role: .destructive) {
                                cachedFileUrls.removeValue(forKey: artifact.id)
                                Task { await viewModel.deleteArtifact(id: artifact.id) }
                            } label: {
                                Label("Supprimer", systemImage: "trash")
                            }
                        }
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
