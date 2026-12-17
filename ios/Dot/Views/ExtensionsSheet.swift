import SwiftUI

struct ExtensionsSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss

    private var gpm: GpmExtensionConfig { viewModel.gpmConfig }
    private var synced: Bool { gpm.passwordsSyncEnabled ?? false }
    private var gpmFullyActive: Bool { gpm.enabled && gpm.googleConnected && synced }
    private var googleSignedInOnly: Bool { gpm.googleConnected && !gpmFullyActive }

    var body: some View {
        NavigationStack {
            Form {
                if let msg = viewModel.extensionStatusMessage {
                    Section {
                        Text(msg).font(.footnote).foregroundStyle(.orange)
                    }
                }

                Section {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack {
                            Image(systemName: "key.fill")
                                .foregroundStyle(gpmFullyActive ? RuzuTheme.jade : RuzuTheme.textMuted)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Google Password Manager")
                                    .font(.headline)
                                Text(statusLine)
                                    .font(.caption)
                                    .foregroundStyle(gpmFullyActive ? .green : (googleSignedInOnly ? .orange : .secondary))
                            }
                            Spacer()
                            if gpm.googleConnected && synced {
                                Toggle("", isOn: Binding(
                                    get: { gpm.enabled },
                                    set: { val in Task { await viewModel.setGpmAuthorized(val) } }
                                ))
                                .labelsHidden()
                            }
                        }

                        if !(gpm.googleConnected && synced) {
                            Text(
                                googleSignedInOnly
                                    ? "Ton compte Google est déjà connecté. Active la synchronisation pour autoriser le remplissage automatique."
                                    : "Permet à Ruzu de remplir tes mots de passe automatiquement, sans jamais les voir."
                            )
                            .font(.caption)
                            .foregroundStyle(.secondary)

                            Button {
                                Task { await viewModel.activateGooglePasswordManager() }
                            } label: {
                                if viewModel.isConnectingGoogle {
                                    ProgressView().frame(maxWidth: .infinity)
                                } else {
                                    Text("Activer Google Password Manager")
                                        .fontWeight(.semibold)
                                        .frame(maxWidth: .infinity)
                                }
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(RuzuTheme.jade)
                            .disabled(viewModel.isConnectingGoogle)
                        }
                    }
                    .padding(.vertical, 4)
                } header: {
                    Text("Gestionnaires de mots de passe")
                } footer: {
                    Text("Autres gestionnaires bientôt disponibles (1Password, Bitwarden, Microsoft, Apple).")
                }

                Section("Sites connectés") {
                    if viewModel.connectedSites.isEmpty {
                        Text("Aucun site connecté pour le moment. Demande simplement à Ruzu de se connecter dans le fil.")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(viewModel.connectedSites) { site in
                            HStack {
                                Image(systemName: "checkmark.circle.fill").foregroundStyle(.green)
                                Text(site.domain)
                                Spacer()
                                Button(role: .destructive) {
                                    Task { await viewModel.disconnectSite(domain: site.domain) }
                                } label: {
                                    Image(systemName: "xmark")
                                }
                                .buttonStyle(.borderless)
                            }
                        }
                    }
                }
            }
            .navigationTitle("Coffres & Connexions")
            .task {
                await viewModel.refreshGpmExtension()
                await viewModel.refreshConnections()
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Fermer") { dismiss() }
                }
            }
        }
    }

    private var statusLine: String {
        if gpmFullyActive {
            return "Actif · \(gpm.accountHint ?? "Compte Google")"
        }
        if googleSignedInOnly && synced {
            return "Compte Google connecté (\(gpm.accountHint ?? "")) · en pause"
        }
        if googleSignedInOnly {
            return "Compte Google connecté (\(gpm.accountHint ?? "")) · synchro à activer"
        }
        return "Non activé · connexion Google + autorisation requise"
    }
}
