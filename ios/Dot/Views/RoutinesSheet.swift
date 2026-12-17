import SwiftUI

struct RoutinesSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss

    @State private var name = ""
    @State private var cron = "0 8 * * *"
    @State private var prompt = ""

    var body: some View {
        NavigationStack {
            List {
                Section("Nouvelle routine") {
                    TextField("Nom (ex: Brief matinal)", text: $name)
                    TextField("Cron (ex: 0 8 * * *)", text: $cron)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                    TextField("Instruction pour Ruzu", text: $prompt, axis: .vertical)
                        .lineLimit(2 ... 4)
                    Button("Créer la routine") {
                        let n = name.trimmingCharacters(in: .whitespacesAndNewlines)
                        let c = cron.trimmingCharacters(in: .whitespacesAndNewlines)
                        let p = prompt.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !n.isEmpty, !c.isEmpty, !p.isEmpty else { return }
                        name = ""
                        prompt = ""
                        Task { await viewModel.createRoutine(name: n, cron: c, prompt: p) }
                    }
                    .disabled(name.isEmpty || cron.isEmpty || prompt.isEmpty)
                }

                Section("Routines planifiées") {
                    ForEach(viewModel.routines) { item in
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(item.name).font(.headline)
                                    Text(item.cron).font(.caption).foregroundStyle(.secondary)
                                }
                                Spacer()
                                Toggle("", isOn: Binding(
                                    get: { item.enabled },
                                    set: { val in Task { await viewModel.toggleRoutine(id: item.id, enabled: val) } }
                                ))
                                .labelsHidden()
                            }
                            Text(item.prompt).font(.subheadline).foregroundStyle(.secondary)
                            HStack {
                                Button("Lancer maintenant") {
                                    Task { await viewModel.runRoutineNow(id: item.id) }
                                }
                                .buttonStyle(.bordered)
                                Spacer()
                                Button("Supprimer", role: .destructive) {
                                    Task { await viewModel.deleteRoutine(id: item.id) }
                                }
                            }
                            .font(.caption)
                        }
                        .padding(.vertical, 4)
                    }
                }
            }
            .navigationTitle("Routines")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Fermer") { dismiss() }
                }
            }
        }
    }
}
