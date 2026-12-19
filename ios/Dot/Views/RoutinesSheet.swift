import SwiftUI

struct RoutinesSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss

    @State private var name = ""
    @State private var cron = "0 8 * * *"
    @State private var customCronMode = false
    @State private var prompt = ""

    private let presets: [(label: String, cron: String)] = [
        ("Tous les matins 8h", "0 8 * * *"),
        ("Jours ouvrés 8h30", "30 8 * * 1-5"),
        ("Chaque soir 19h", "0 19 * * *"),
        ("Toutes les 6h", "0 */6 * * *"),
        ("Lundi 9h", "0 9 * * 1")
    ]

    var body: some View {
        NavigationStack {
            List {
                if !viewModel.routines.isEmpty {
                    Section("Routines actives") {
                        ForEach(viewModel.routines) { item in
                            VStack(alignment: .leading, spacing: 6) {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(item.name).font(.headline)
                                        Text(describeCron(item.cron))
                                            .font(.caption)
                                            .foregroundStyle(RuzuTheme.jade)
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

                Section {
                    TextField("Nom (ex: Brief matinal)", text: $name)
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
                        ForEach(presets, id: \.cron) { p in
                            Text(p.label).tag(p.cron)
                        }
                        Text("Personnalisé (cron)").tag("__custom__")
                    }
                    if customCronMode {
                        TextField("Cron (ex: 0 8 * * *)", text: $cron)
                            .autocorrectionDisabled()
                            .textInputAutocapitalization(.never)
                    }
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
                } header: {
                    Text("Nouvelle routine")
                } footer: {
                    Text("Tu peux aussi simplement demander dans le fil : « Tous les matins à 8h, résume mes emails importants ».")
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

    private func describeCron(_ value: String) -> String {
        let clean = value.trimmingCharacters(in: .whitespacesAndNewlines)
        if let found = presets.first(where: { $0.cron == clean }) {
            return found.label
        }
        switch clean {
        case "0 8 * * 1-5": return "Jours ouvrés à 8h00"
        case "0 9 * * *": return "Tous les jours à 9h00"
        case "0 * * * *": return "Toutes les heures"
        default: return "Planification · \(clean)"
        }
    }
}
