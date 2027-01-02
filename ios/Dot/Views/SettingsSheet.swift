import SwiftUI

struct SettingsSheet: View {
    @Bindable var viewModel: DotViewModel
    var onScheduleAfterDismiss: ((@escaping @MainActor () -> Void) -> Void)? = nil
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var serverUrl = ""
    @State private var authToken = ""
    @State private var showPermissionsSheet = false
    @State private var expandedCredentialEngineId: String?
    @State private var apiKeyDraftByEngine: [String: String] = [:]
    @State private var selectionTrigger = 0
    @State private var successTrigger = 0
    @State private var warningTrigger = 0

    private var appVersionString: String {
        let shortVer = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.8.3"
        let buildVer = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "22"
        return "v\(shortVer) (\(buildVer))"
    }

    var body: some View {
        NavigationStack {
            Form {
                Section(tr("Version", "Version")) {
                    HStack(spacing: 10) {
                        RuzuSealBadge(size: 24)
                        Text(tr("Application Ruzu", "Ruzu App"))
                            .foregroundStyle(RuzuTheme.textHi)
                        Spacer()
                        Text(appVersionString)
                            .font(.subheadline.monospacedDigit())
                            .foregroundStyle(.secondary)
                    }
                }

                Section(tr("Comptes & Coffre", "Accounts & Vault")) {
                    Button {
                        selectionTrigger += 1
                        dismissAndPerform {
                            viewModel.isExtensionsOpen = true
                        }
                    } label: {
                        Label(tr("Comptes, Connecteurs & Coffre", "Accounts, Connectors & Vault"), systemImage: "lock.shield")
                    }
                    .accessibilityIdentifier("ruzu.settings.accountsVaultButton")
                }

                Section(tr("Contrôle & Transparence", "Control & Transparency")) {
                    Button {
                        selectionTrigger += 1
                        dismissAndPerform {
                            viewModel.memoryActivityInitialTab = 0
                            viewModel.isMemoryActivityOpen = true
                        }
                    } label: {
                        Label(tr("Mémoire, Activité & Fichiers", "Memory, Activity & Files"), systemImage: "brain.head.profile")
                    }
                    Button {
                        selectionTrigger += 1
                        dismissAndPerform {
                            viewModel.isRoutinesOpen = true
                        }
                    } label: {
                        Label(tr("Veilles & Routines", "Watchers & Routines"), systemImage: "clock")
                    }
                    Button {
                        selectionTrigger += 1
                        dismissAndPerform {
                            viewModel.isLiveBrowserOpen = true
                        }
                    } label: {
                        Label(tr("Navigateur en direct", "Live Browser"), systemImage: "globe")
                    }
                }

                // MARK: - Native Permissions & Universal Links Card
                Section(tr("Autorisations & Liens natifs", "Permissions & Native Links")) {
                    Button {
                        selectionTrigger += 1
                        showPermissionsSheet = true
                    } label: {
                        HStack(spacing: 12) {
                            Image(systemName: "checkmark.shield.fill")
                                .font(.title3)
                                .foregroundStyle(RuzuTheme.jade)
                                .ruzuBounce(value: selectionTrigger)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(tr("Autorisations & Liens natifs", "Permissions & Native Links"))
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(RuzuTheme.textHi)
                                Text(tr("Notifications, micro, caméra, Face ID & liens directs ruzu.me", "Notifications, mic, camera, Face ID & ruzu.me links"))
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

                Section(tr("Appairage rapide", "Quick Pairing")) {
                    Button {
                        selectionTrigger += 1
                        viewModel.isQrScannerOpen = true
                    } label: {
                        Label(tr("Scanner un QR code d'appairage", "Scan a pairing QR code"), systemImage: "qrcode.viewfinder")
                            .fontWeight(.semibold)
                    }
                    .tint(RuzuTheme.jade)
                }

                // MARK: - Multi-AI Engine Selector, Installer & API Keys
                Section {
                    if viewModel.engines.isEmpty {
                        HStack(spacing: 10) {
                            RuzuSealSpinner(size: 18, tint: RuzuTheme.jade)
                            Text(tr("Chargement des IA disponibles sur ton serveur privé…", "Loading available AIs on your private server…"))
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                        .padding(.vertical, 4)
                    } else {
                        ForEach(viewModel.engines) { engine in
                            engineCard(engine)
                        }

                        if viewModel.isBusyEngine {
                            HStack(spacing: 10) {
                                RuzuSealSpinner(size: 18, tint: RuzuTheme.jade)
                                Text(viewModel.installingEngineId != nil
                                    ? tr("Installation de l'IA sur ton serveur privé…", "Installing AI on your private server…")
                                    : tr("Mise à jour de l'IA sur ton serveur privé…", "Updating AI on your private server…"))
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            .padding(.vertical, 2)
                        }
                    }
                } header: {
                    HStack {
                        Text(tr("Ton IA", "Your AI"))
                        if viewModel.focusEnginesInSettings {
                            Spacer()
                            Text(tr("Sélection", "Selected"))
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(RuzuTheme.jade)
                        }
                    }
                } footer: {
                    Text(tr(
                        "L'IA de ton choix (Gemini, Claude, ChatGPT…), installée et basculable en 1 tap. Tes clés API restent chiffrées sur ton serveur privé et ne sont jamais exposées en clair.",
                        "Your AI of choice (Gemini, Claude, ChatGPT…), ready to install and switch in 1 tap. Your API keys stay encrypted on your private server and are never exposed in plaintext."
                    ))
                }

                Section(tr("Ton serveur privé", "Your private server")) {
                    TextField(tr("URL HTTPS (sslip.io, Tailscale ou domaine)", "HTTPS URL (sslip.io, Tailscale or domain)"), text: $serverUrl)
                        .keyboardType(.URL)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                    SecureField(tr("Jeton d'accès (optionnel sur Tailscale)", "Access token (optional on Tailscale)"), text: $authToken)
                }

                if let health = viewModel.health, let push = health.push {
                    Section(tr("État du serveur privé", "Private server status")) {
                        LabeledContent(tr("Gardien IA Ruzu", "Ruzu AI Keeper"), value: health.acpReady ? tr("Prêt", "Ready") : tr("Démarrage", "Starting"))
                        LabeledContent(tr("Navigateur", "Browser"), value: health.browserReady ? tr("Prêt", "Ready") : tr("Hors ligne", "Offline"))
                        LabeledContent("APNs iOS", value: push.apnsConfigured || push.relayConfigured == true ? tr("Configuré", "Configured") : tr("Local", "Local"))
                        LabeledContent("FCM Android", value: push.fcmConfigured || push.relayConfigured == true ? tr("Configuré", "Configured") : tr("Local", "Local"))
                        if push.webPushConfigured == true {
                            LabeledContent("Web Push", value: tr("Actif", "Active"))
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
                                    status.hasPrefix("IA ") ||
                                    status.hasPrefix("Clé API") ||
                                    status.hasPrefix("Connected") ||
                                    status.hasPrefix("AI ") ||
                                    status.hasPrefix("Active AI") ||
                                    status.hasPrefix("API key")
                                    ? RuzuTheme.jade
                                    : .secondary
                            )
                    }
                }

                Section {
                    Button(tr("Tester la connexion", "Test connection")) {
                        selectionTrigger += 1
                        Task { await viewModel.testConnection(serverUrl: serverUrl, authToken: authToken) }
                    }
                    Button(tr("Enregistrer", "Save")) {
                        successTrigger += 1
                        viewModel.saveSettings(serverUrl: serverUrl, authToken: authToken)
                    }
                    .fontWeight(.semibold)
                }

                Section {
                    Button(tr("Synchronisation Chrome (avancé)", "Chrome sync (advanced)")) {
                        selectionTrigger += 1
                        dismissAndPerform {
                            Task { await viewModel.openGoogleSignInInLiveBrowser() }
                        }
                    }
                    Button(tr("Changer de serveur (écran d'accueil)", "Switch server (welcome screen)")) {
                        selectionTrigger += 1
                        dismissAndPerform {
                            viewModel.exitToOnboarding()
                        }
                    }
                    .accessibilityIdentifier("ruzu.settings.switchServerButton")
                    Button(tr("Nouveau fil (effacer l'historique)", "New thread (clear history)"), role: .destructive) {
                        warningTrigger += 1
                        Task { await viewModel.resetThread() }
                    }
                } footer: {
                    Text("Ruzu iOS \(appVersionString)")
                }
            }
            .scrollContentBackground(.hidden)
            .navigationTitle(tr("Réglages Ruzu", "Ruzu Settings"))
            .sensoryFeedback(.selection, trigger: selectionTrigger)
            .sensoryFeedback(.success, trigger: successTrigger)
            .sensoryFeedback(.warning, trigger: warningTrigger)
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
                    Button(tr("Fermer", "Close")) { dismiss() }
                        .accessibilityIdentifier("ruzu.settings.closeButton")
                }
            }
        }
        .ruzuGlassSheet()
    }

    @MainActor
    private func dismissAndPerform(_ action: @escaping @MainActor () -> Void) {
        if let onScheduleAfterDismiss {
            onScheduleAfterDismiss(action)
            dismiss()
        } else {
            dismiss()
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(420))
                action()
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
                selectionTrigger += 1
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
                        Label(tr("Actif", "Active"), systemImage: "checkmark.circle.fill")
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(RuzuTheme.positiveTint)
                            .foregroundStyle(RuzuTheme.jade)
                            .clipShape(Capsule())
                    } else if isInstalling {
                        HStack(spacing: 5) {
                            RuzuInlineDots(tint: RuzuTheme.amber, dotSize: 3.5)
                            Text(tr("Installation", "Installing"))
                                .font(.caption2.weight(.semibold))
                        }
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(RuzuTheme.elevated)
                        .foregroundStyle(RuzuTheme.amber)
                        .clipShape(Capsule())
                    } else if engine.installed {
                        Text(tr("Installé", "Installed"))
                            .font(.caption2.weight(.semibold))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(RuzuTheme.elevated)
                            .foregroundStyle(RuzuTheme.textHi)
                            .clipShape(Capsule())
                    } else {
                        Text(tr("Non installé", "Not installed"))
                            .font(.caption2)
                            .foregroundStyle(.tertiary)
                    }
                }
            }
            .buttonStyle(.plain)
            .disabled(!isSelectable)

            HStack(spacing: 8) {
                if !engine.installed && engine.installable {
                    let isInstallDisabled = viewModel.isBusyEngine || isInstalling
                    Button {
                        selectionTrigger += 1
                        Task { await viewModel.installEngine(id: engine.id) }
                    } label: {
                        if isInstalling {
                            RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4)
                                .padding(.horizontal, 6)
                        } else {
                            Label(tr("Installer", "Install"), systemImage: "arrow.down.circle.fill")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(isInstallDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
                        }
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(RuzuTheme.jade)
                    .disabled(isInstallDisabled)
                }

                if let envKey = engine.envKeyName, !envKey.isEmpty {
                    Button {
                        selectionTrigger += 1
                        withAnimation(RuzuMotion.resolve(RuzuMotion.spatialFast, reduceMotion: reduceMotion)) {
                            expandedCredentialEngineId = isCredentialsExpanded ? nil : engine.id
                        }
                    } label: {
                        Label(
                            engine.hasCredentials
                                ? tr("Clé API · \(engine.credentialHint ?? "OK")", "API Key · \(engine.credentialHint ?? "OK")")
                                : tr("Clé API", "API Key"),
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
                let isSaveKeyDisabled = viewModel.isBusyEngine ||
                    (apiKeyDraftByEngine[engine.id] ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                VStack(alignment: .leading, spacing: 8) {
                    Text(tr("Variable d'environnement : \(envKey)", "Environment variable: \(envKey)"))
                        .font(.system(.caption2, design: .monospaced))
                        .foregroundStyle(RuzuTheme.textMuted)

                    SecureField(tr("Colle ta clé \(envKey)", "Paste your \(envKey) key"), text: draftBinding)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .padding(10)
                        .background(RuzuTheme.elevated)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                    HStack(spacing: 10) {
                        Button {
                            let keyToSave = apiKeyDraftByEngine[engine.id] ?? ""
                            Task {
                                let ok = await viewModel.saveEngineCredentials(id: engine.id, apiKey: keyToSave)
                                if ok {
                                    successTrigger += 1
                                    apiKeyDraftByEngine[engine.id] = ""
                                    expandedCredentialEngineId = nil
                                }
                            }
                        } label: {
                            Text(tr("Enregistrer la clé", "Save key"))
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(isSaveKeyDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(RuzuTheme.jade)
                        .disabled(isSaveKeyDisabled)

                        if engine.hasCredentials {
                            Button(tr("Supprimer", "Delete"), role: .destructive) {
                                warningTrigger += 1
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
                .padding(12)
                .ruzuGlassCard(.card, cornerRadius: 14)
                .transition(.opacity.combined(with: .scale(scale: 0.98, anchor: .top)))
            }
        }
        .padding(.vertical, 4)
    }
}
