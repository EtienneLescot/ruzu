import SwiftUI

struct SettingsSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss

    @State private var serverUrl = ""
    @State private var authToken = ""

    var body: some View {
        NavigationStack {
            Form {
                Section("Appairage rapide") {
                    Button {
                        viewModel.isQrScannerOpen = true
                    } label: {
                        Label("Scanner un QR code d'appairage", systemImage: "qrcode.viewfinder")
                            .fontWeight(.semibold)
                    }
                    .tint(RuzuTheme.jade)
                }

                // MARK: - Multi-ACP Engine Selector
                Section {
                    if viewModel.engines.isEmpty {
                        Text("Chargement des moteurs disponibles sur ta VM…")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(viewModel.engines) { engine in
                            let isActive = engine.id == viewModel.activeEngineId
                            let isSelectable = (engine.installed || engine.id == "agy") && !isActive && !viewModel.isBusyEngine
                            Button {
                                Task { await viewModel.setActiveEngine(id: engine.id) }
                            } label: {
                                HStack(alignment: .center, spacing: 10) {
                                    VStack(alignment: .leading, spacing: 3) {
                                        Text(engine.name)
                                            .font(.headline)
                                            .foregroundStyle(engine.installed || engine.id == "agy" ? RuzuTheme.textHi : RuzuTheme.textMuted)
                                        if !engine.description.isEmpty {
                                            Text(engine.description)
                                                .font(.caption)
                                                .foregroundStyle(.secondary)
                                        }
                                    }
                                    Spacer()
                                    if isActive {
                                        Label("Actif", systemImage: "checkmark.circle.fill")
                                            .font(.caption.weight(.semibold))
                                            .padding(.horizontal, 8)
                                            .padding(.vertical, 3)
                                            .background(RuzuTheme.positiveTint)
                                            .foregroundStyle(RuzuTheme.jade)
                                            .clipShape(Capsule())
                                    } else if engine.installed {
                                        Text("Installé")
                                            .font(.caption2.weight(.semibold))
                                            .padding(.horizontal, 8)
                                            .padding(.vertical, 3)
                                            .background(RuzuTheme.elevated)
                                            .foregroundStyle(RuzuTheme.textHi)
                                            .clipShape(Capsule())
                                    } else {
                                        Text("Non installé")
                                            .font(.caption2)
                                            .foregroundStyle(.tertiary)
                                    }
                                }
                                .padding(.vertical, 3)
                            }
                            .disabled(!isSelectable)
                        }

                        if viewModel.isBusyEngine {
                            HStack(spacing: 8) {
                                ProgressView()
                                Text("Bascule du moteur ACP sur ta VM…")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                } header: {
                    Text("Moteur d'agent (ACP)")
                } footer: {
                    Text("Choisis ton moteur (AGY, Claude Code, Codex ou OpenCode) en 1 tap. Tes connecteurs, ta mémoire et Sentinel restent partagés.")
                }

                Section("Ta VM Ruzu") {
                    TextField("URL HTTPS (sslip.io, Tailscale ou domaine)", text: $serverUrl)
                        .keyboardType(.URL)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                    SecureField("Jeton d'accès (optionnel sur Tailscale)", text: $authToken)
                }

                if let health = viewModel.health, let push = health.push {
                    Section("État de la VM") {
                        LabeledContent("Assistant Ruzu", value: health.acpReady ? "Prêt" : "Démarrage")
                        LabeledContent("Navigateur", value: health.browserReady ? "Prêt" : "Hors ligne")
                        LabeledContent("APNs iOS", value: push.apnsConfigured ? "Configuré" : "Local")
                        LabeledContent("FCM Android", value: push.fcmConfigured ? "Configuré" : "Local")
                    }
                }

                if let status = viewModel.settingsTestStatus {
                    Section {
                        Text(status)
                            .font(.footnote)
                            .foregroundStyle(status.hasPrefix("Connexion réussie") || status.hasPrefix("Moteur") ? RuzuTheme.jade : .secondary)
                    }
                }

                Section {
                    Button("Tester la connexion") {
                        Task { await viewModel.testConnection(serverUrl: serverUrl, authToken: authToken) }
                    }
                    Button("Enregistrer") {
                        viewModel.saveSettings(serverUrl: serverUrl, authToken: authToken)
                    }
                    .fontWeight(.semibold)
                }

                Section {
                    Button("Synchronisation Chrome (avancé)") {
                        dismiss()
                        Task { await viewModel.openGoogleSignInInLiveBrowser() }
                    }
                    Button("Changer de VM (écran d'accueil)") {
                        dismiss()
                        viewModel.exitToOnboarding()
                    }
                    Button("Nouveau fil (effacer l'historique)", role: .destructive) {
                        Task { await viewModel.resetThread() }
                    }
                } footer: {
                    Text("Ruzu iOS v1.3.0")
                }
            }
            .navigationTitle("Réglages Ruzu")
            .onAppear {
                serverUrl = viewModel.config.serverUrl
                authToken = viewModel.config.authToken
            }
            .task {
                await viewModel.refreshEngines()
            }
            .sheet(isPresented: $viewModel.isQrScannerOpen) {
                QrScannerSheet { code in
                    Task { await viewModel.pairFromQrPayload(code) }
                }
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Fermer") { dismiss() }
                }
            }
        }
    }
}
