import SwiftUI

struct SettingsSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss

    @State private var serverUrl = ""
    @State private var authToken = ""
    @State private var showPermissionsSheet = false
    @State private var expandedCredentialEngineId: String?
    @State private var apiKeyDraftByEngine: [String: String] = [:]

    var body: some View {
        NavigationStack {
            Form {
                Section("Version") {
                    let shortVer = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.6.0"
                    let buildVer = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "11"
                    HStack {
                        Text("Application Ruzu")
                        Spacer()
                        Text("v\(shortVer) (\(buildVer))")
                            .foregroundStyle(.secondary)
                    }
                }

                Section("Authentification & Coffre-fort") {
                    Button {
                        dismiss()
                        viewModel.isExtensionsOpen = true
                    } label: {
                        Label("Comptes, Connecteurs & Coffre", systemImage: "lock.shield")
                    }
                }

                Section("Contrôle & Transparence") {
                    Button {
                        dismiss()
                        viewModel.memoryActivityInitialTab = 0
                        viewModel.isMemoryActivityOpen = true
                    } label: {
                        Label("Mémoire, Activité & Fichiers", systemImage: "brain.head.profile")
                    }
                    Button {
                        dismiss()
                        viewModel.isRoutinesOpen = true
                    } label: {
                        Label("Veilles & Routines", systemImage: "clock")
                    }
                    Button {
                        dismiss()
                        viewModel.isLiveBrowserOpen = true
                    } label: {
                        Label("Navigateur en direct (VM)", systemImage: "globe")
                    }
                }

                // MARK: - Native Permissions & Universal Links Card
                Section("Autorisations & Liens natifs") {
                    Button {
                        showPermissionsSheet = true
                    } label: {
                        HStack(spacing: 12) {
                            Image(systemName: "checkmark.shield.fill")
                                .font(.title3)
                                .foregroundStyle(RuzuTheme.jade)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Autorisations & Liens natifs")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(RuzuTheme.textHi)
                                Text("Notifications, micro, caméra, Face ID & Universal Links ruzu.me")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            Text(viewModel.permissions.summaryBadge)
                                .font(.caption2.weight(.semibold))
                                .padding(.horizontal, 8)
                                .padding(.vertical, 3)
                                .background(RuzuTheme.positiveTint)
                                .foregroundStyle(RuzuTheme.jade)
                                .clipShape(Capsule())
                            Image(systemName: "chevron.right")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.tertiary)
                        }
                        .padding(.vertical, 4)
                    }
                    .buttonStyle(.plain)
                }

                Section("Appairage rapide") {
                    Button {
                        viewModel.isQrScannerOpen = true
                    } label: {
                        Label("Scanner un QR code d'appairage", systemImage: "qrcode.viewfinder")
                            .fontWeight(.semibold)
                    }
                    .tint(RuzuTheme.jade)
                }

                // MARK: - Multi-ACP Engine Selector, Installer & API Keys
                Section {
                    if viewModel.engines.isEmpty {
                        Text("Chargement des moteurs disponibles sur ta VM…")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(viewModel.engines) { engine in
                            engineCard(engine)
                        }

                        if viewModel.isBusyEngine {
                            HStack(spacing: 8) {
                                ProgressView()
                                Text(viewModel.installingEngineId != nil
                                    ? "Installation du moteur ACP sur ta VM…"
                                    : "Mise à jour du moteur ACP sur ta VM…")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                } header: {
                    HStack {
                        Text("Moteur d'agent (ACP)")
                        if viewModel.focusEnginesInSettings {
                            Spacer()
                            Text("Sélection")
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(RuzuTheme.jade)
                        }
                    }
                } footer: {
                    Text("Installe et bascule entre AGY, Claude Code, Codex ou OpenCode en 1 tap. Les clés API sont chiffrées en AES-256-GCM sur ta VM et jamais exposées en clair.")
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
                        LabeledContent("APNs iOS", value: push.apnsConfigured || push.relayConfigured == true ? "Configuré" : "Local")
                        LabeledContent("FCM Android", value: push.fcmConfigured || push.relayConfigured == true ? "Configuré" : "Local")
                        if push.webPushConfigured == true {
                            LabeledContent("Web Push (VAPID)", value: "Actif")
                        }
                    }
                }

                if let status = viewModel.settingsTestStatus {
                    Section {
                        Text(status)
                            .font(.footnote)
                            .foregroundStyle(
                                status.hasPrefix("Connexion réussie") ||
                                    status.hasPrefix("Moteur") ||
                                    status.hasPrefix("Clé API")
                                    ? RuzuTheme.jade
                                    : .secondary
                            )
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
                    Text("Ruzu iOS v1.6.0 (11)")
                }
            }
            .navigationTitle("Réglages Ruzu")
            .onAppear {
                serverUrl = viewModel.config.serverUrl
                authToken = viewModel.config.authToken
            }
            .task {
                await viewModel.permissions.refreshAll()
                await viewModel.refreshEngines()
            }
            .sheet(isPresented: $showPermissionsSheet) {
                PermissionsSheet(viewModel: viewModel)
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

    @ViewBuilder
    private func engineCard(_ engine: AcpEngineInfo) -> some View {
        let isActive = engine.id == viewModel.activeEngineId
        let isInstalling = engine.installing || viewModel.installingEngineId == engine.id
        let isSelectable = (engine.installed || engine.id == "agy") && !isActive && !viewModel.isBusyEngine
        let isCredentialsExpanded = expandedCredentialEngineId == engine.id

        VStack(alignment: .leading, spacing: 10) {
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
                        if let pkg = engine.packageName, !pkg.isEmpty {
                            Text(pkg)
                                .font(.system(.caption2, design: .monospaced))
                                .foregroundStyle(.tertiary)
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
                    } else if isInstalling {
                        HStack(spacing: 4) {
                            ProgressView().controlSize(.mini)
                            Text("Installation")
                                .font(.caption2.weight(.semibold))
                        }
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(RuzuTheme.elevated)
                        .foregroundStyle(RuzuTheme.amber)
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
            }
            .buttonStyle(.plain)
            .disabled(!isSelectable)

            HStack(spacing: 8) {
                if !engine.installed && engine.installable {
                    Button {
                        Task { await viewModel.installEngine(id: engine.id) }
                    } label: {
                        if isInstalling {
                            ProgressView().controlSize(.small)
                        } else {
                            Label("Installer", systemImage: "arrow.down.circle.fill")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(RuzuTheme.onInk)
                        }
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(RuzuTheme.jade)
                    .disabled(viewModel.isBusyEngine || isInstalling)
                }

                if let envKey = engine.envKeyName, !envKey.isEmpty {
                    Button {
                        withAnimation(.easeInOut(duration: 0.2)) {
                            expandedCredentialEngineId = isCredentialsExpanded ? nil : engine.id
                        }
                    } label: {
                        Label(
                            engine.hasCredentials
                                ? "Clé API · \(engine.credentialHint ?? "OK")"
                                : "Clé API",
                            systemImage: engine.hasCredentials ? "key.fill" : "key"
                        )
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(engine.hasCredentials ? RuzuTheme.jade : RuzuTheme.textHi)
                    }
                    .buttonStyle(.bordered)
                    .tint(engine.hasCredentials ? RuzuTheme.jade : RuzuTheme.textMuted)
                }

                Spacer()
            }

            if isCredentialsExpanded, let envKey = engine.envKeyName, !envKey.isEmpty {
                let draftBinding = Binding<String>(
                    get: { apiKeyDraftByEngine[engine.id] ?? "" },
                    set: { apiKeyDraftByEngine[engine.id] = $0 }
                )
                VStack(alignment: .leading, spacing: 8) {
                    Text("Variable d'environnement : \(envKey)")
                        .font(.system(.caption2, design: .monospaced))
                        .foregroundStyle(RuzuTheme.textMuted)

                    SecureField("Colle ta clé \(envKey)", text: draftBinding)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .padding(10)
                        .background(RuzuTheme.elevated)
                        .clipShape(RoundedRectangle(cornerRadius: 10))

                    HStack(spacing: 10) {
                        Button {
                            let keyToSave = apiKeyDraftByEngine[engine.id] ?? ""
                            Task {
                                let ok = await viewModel.saveEngineCredentials(id: engine.id, apiKey: keyToSave)
                                if ok {
                                    apiKeyDraftByEngine[engine.id] = ""
                                    expandedCredentialEngineId = nil
                                }
                            }
                        } label: {
                            Text("Enregistrer la clé")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(RuzuTheme.onInk)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(RuzuTheme.jade)
                        .disabled(
                            viewModel.isBusyEngine ||
                                (apiKeyDraftByEngine[engine.id] ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                        )

                        if engine.hasCredentials {
                            Button("Supprimer", role: .destructive) {
                                Task {
                                    await viewModel.deleteEngineCredentials(id: engine.id)
                                    expandedCredentialEngineId = nil
                                }
                            }
                            .buttonStyle(.borderless)
                            .font(.caption)
                            .disabled(viewModel.isBusyEngine)
                        }
                    }
                }
                .padding(10)
                .background(RuzuTheme.card)
                .clipShape(RoundedRectangle(cornerRadius: 12))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(RuzuTheme.lineStrong, lineWidth: 1))
            }
        }
        .padding(.vertical, 4)
    }
}
