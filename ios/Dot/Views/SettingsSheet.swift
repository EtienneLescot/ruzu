import SwiftUI

private enum SettingsTab: Int, CaseIterable, Identifiable {
    case ai = 0
    case safepass = 1
    case plugins = 2
    case app = 3

    var id: Int { rawValue }
}

struct SettingsSheet: View {
    @Bindable var viewModel: DotViewModel
    var onScheduleAfterDismiss: ((@escaping @MainActor () -> Void) -> Void)? = nil
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @AppStorage(RuzuAppearanceMode.storageKey) private var appearanceModeRaw = RuzuAppearanceMode.system.rawValue

    @State private var selectedTab: SettingsTab = .ai
    @State private var serverUrl = ""
    @State private var authToken = ""
    @State private var showAiAdvanced = false
    @State private var showServerAdvanced = false
    @State private var showPermissionsSheet = false
    @State private var isReadyForChildSheet = false
    @State private var selectionTrigger = 0
    @State private var successTrigger = 0
    @State private var warningTrigger = 0

    private var appVersionString: String {
        let shortVer = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.8.5"
        let buildVer = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "24"
        return "v\(shortVer) (\(buildVer))"
    }

    private var currentAppearance: RuzuAppearanceMode {
        RuzuAppearanceMode(rawValue: appearanceModeRaw) ?? .system
    }

    private var cleanServerHost: String {
        if viewModel.config.isDemoMode {
            return tr("Mode démo", "Demo mode")
        }
        let raw = viewModel.config.serverUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        if let url = URL(string: raw), let host = url.host, !host.isEmpty {
            return host
        }
        let stripped = raw
            .replacingOccurrences(of: "https://", with: "")
            .replacingOccurrences(of: "http://", with: "")
            .trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        return stripped.isEmpty ? tr("Serveur privé", "Private server") : stripped
    }

    private var isServerReady: Bool {
        if viewModel.config.isDemoMode { return true }
        return (viewModel.health?.ok ?? false) && (viewModel.health?.acpReady ?? false)
    }

    private var serverStatusText: String {
        if viewModel.config.isDemoMode {
            return tr("Mode démo local · Prêt", "Local demo mode · Ready")
        }
        if isServerReady {
            return tr("Serveur connecté · Prêt", "Server connected · Ready")
        }
        if viewModel.wsState == .connected || (viewModel.health?.ok ?? false) {
            return tr("Serveur connecté · Démarrage…", "Server connected · Starting…")
        }
        return tr("Connexion au serveur…", "Connecting to server…")
    }

    private var authSheetEngineBinding: Binding<AcpEngineInfo?> {
        Binding<AcpEngineInfo?>(
            get: {
                guard isReadyForChildSheet, let id = viewModel.authSheetEngineId, !id.isEmpty else { return nil }
                if let found = viewModel.engines.first(where: { $0.id == id }) {
                    return found
                }
                if let alert = viewModel.engineAuthRequired, alert.engineId == id {
                    return AcpEngineInfo(
                        id: alert.engineId,
                        name: alert.engineName,
                        command: alert.engineId,
                        installed: true,
                        description: "",
                        installable: true,
                        installing: false,
                        envKeyName: alert.envKeyName,
                        hasCredentials: false,
                        authMethod: "none",
                        supportsOAuth: alert.supportsOAuth,
                        oauthLabel: alert.oauthLabel
                    )
                }
                return nil
            },
            set: { next in
                if next == nil {
                    viewModel.authSheetEngineId = nil
                }
            }
        )
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker(tr("Catégorie", "Section"), selection: $selectedTab) {
                    Text(tr("Mon IA", "My AI"))
                        .tag(SettingsTab.ai)
                        .accessibilityIdentifier("ruzu.settings.tab.ai")
                    Text("SafePass")
                        .tag(SettingsTab.safepass)
                        .accessibilityIdentifier("ruzu.settings.tab.safepass")
                    Text("Plugins")
                        .tag(SettingsTab.plugins)
                        .accessibilityIdentifier("ruzu.settings.tab.plugins")
                    Text("App")
                        .tag(SettingsTab.app)
                        .accessibilityIdentifier("ruzu.settings.tab.app")
                }
                .pickerStyle(.segmented)
                .accessibilityIdentifier("ruzu.settings.tabPicker")
                .padding(.horizontal, 16)
                .padding(.top, 8)
                .padding(.bottom, 6)
                .onChange(of: selectedTab) { _, _ in
                    selectionTrigger += 1
                }

                switch selectedTab {
                case .ai:
                    aiTabContent
                case .safepass:
                    SafePassTabContent(viewModel: viewModel)
                        .accessibilityIdentifier("ruzu.settings.safepassContent")
                case .plugins:
                    PluginsTabContent(viewModel: viewModel)
                        .accessibilityIdentifier("ruzu.settings.pluginsContent")
                case .app:
                    appTabContent
                }
            }
            .navigationTitle(tr("Réglages Ruzu", "Ruzu Settings"))
            .navigationBarTitleDisplayMode(.inline)
            .sensoryFeedback(.selection, trigger: selectionTrigger)
            .sensoryFeedback(.success, trigger: successTrigger)
            .sensoryFeedback(.warning, trigger: warningTrigger)
            .onAppear {
                serverUrl = viewModel.config.serverUrl
                authToken = viewModel.config.authToken
                if viewModel.focusEnginesInSettings || viewModel.authSheetEngineId != nil {
                    selectedTab = .ai
                }
                if !isReadyForChildSheet {
                    Task { @MainActor in
                        try? await Task.sleep(for: .milliseconds(380))
                        isReadyForChildSheet = true
                    }
                }
            }
            .task {
                await viewModel.permissions.refreshAll()
                await viewModel.refreshEngines()
                await viewModel.refreshGatewayOverview()
            }
            .sheet(isPresented: $showPermissionsSheet) {
                PermissionsSheet(viewModel: viewModel)
            }
            .sheet(isPresented: $viewModel.isQrScannerOpen) {
                QrScannerSheet { code in
                    Task { await viewModel.pairFromQrPayload(code) }
                }
            }
            .sheet(item: authSheetEngineBinding) { engine in
                EngineAuthSheet(engine: engine, viewModel: viewModel) {
                    dismissAndPerform {
                        viewModel.authSheetEngineId = nil
                        viewModel.openEngineAuthInLiveBrowser()
                    }
                }
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(tr("Fermer", "Close")) { dismiss() }
                        .accessibilityIdentifier("ruzu.settings.closeButton")
                }
            }
        }
        .preferredColorScheme(currentAppearance.colorScheme)
        .ruzuGlassSheet()
    }

    // MARK: - Tab 0: Mon IA / My AI (100% dedicated to AI engines + collapsed Gateway/Plugins accordion)

    private var aiTabContent: some View {
        Form {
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
                Text(tr("Ton IA", "Your AI"))
            } footer: {
                Text(tr(
                    "Choisis librement Gemini, Claude, ChatGPT ou OpenCode. Tes identifiants restent chiffrés sur ton serveur privé.",
                    "Freely choose Gemini, Claude, ChatGPT, or OpenCode. Your credentials stay encrypted on your private server."
                ))
            }

            if let status = viewModel.settingsTestStatus, !status.isEmpty {
                Section {
                    statusText(status)
                }
            }

            if let gateway = viewModel.gatewayOverview {
                Section {
                    DisclosureGroup(tr("Avancé · Passerelle & Plugins IA", "Advanced · AI Gateway & Plugins"), isExpanded: $showAiAdvanced) {
                        gatewayOverviewRows(gateway)
                    }
                    .accessibilityIdentifier("ruzu.settings.aiAdvancedDisclosure")
                }
            }
        }
        .scrollContentBackground(.hidden)
    }

    @ViewBuilder
    private func gatewayOverviewRows(_ gateway: GatewayOverviewResponse) -> some View {
        ForEach(gateway.bridgedStdio) { bridged in
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(bridged.name)
                        .font(.subheadline.weight(.medium))
                    Text(tr(
                        "Source : \(bridged.sourceEngine) · partagé sur toutes tes IA",
                        "Source: \(bridged.sourceEngine) · shared across all your AIs"
                    ))
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                }
                Spacer()
                Button(tr("Retirer", "Remove"), role: .destructive) {
                    Task { await viewModel.removeBridgedStdio(id: bridged.id) }
                }
                .font(.caption)
                .disabled(viewModel.isBusyConnector)
            }
        }

        ForEach(gateway.engines.filter { $0.installed || !$0.plugins.isEmpty || !$0.mcpServers.isEmpty }) { eng in
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text(eng.engineName)
                        .font(.subheadline.weight(.semibold))
                    Spacer()
                    Text(eng.active ? tr("Actif", "Active") : (eng.installed ? tr("Prêt", "Ready") : tr("Config", "Config")))
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(eng.active ? RuzuTheme.jade : .secondary)
                }
                if !eng.plugins.isEmpty {
                    Text(tr(
                        "Plugins : \(eng.plugins.map(\.name).joined(separator: ", "))",
                        "Plugins: \(eng.plugins.map(\.name).joined(separator: ", "))"
                    ))
                    .font(.caption)
                    .foregroundStyle(.secondary)
                }
                ForEach(eng.mcpServers) { mcp in
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(mcp.name)
                                .font(.caption.weight(.medium))
                            Text(mcp.transport == "http" ? (mcp.url ?? "HTTP") : tr("Local (\(mcp.command ?? "local"))", "Local (\(mcp.command ?? "local"))"))
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                        Spacer()
                        if mcp.alreadyShared {
                            Text(tr("Partagé ✓", "Shared ✓"))
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(RuzuTheme.jade)
                        } else {
                            Button(tr("Partager", "Share")) {
                                Task { await viewModel.bridgeEngineMcp(engineId: eng.engineId, mcpName: mcp.name) }
                            }
                            .font(.caption2.weight(.semibold))
                            .disabled(viewModel.isBusyConnector)
                        }
                    }
                }
            }
            .padding(.vertical, 2)
        }
    }

    // MARK: - Tab 2: App (Appearance, Permissions, Private Server, Collapsed Advanced)

    private var appTabContent: some View {
        Form {
            Section(tr("Apparence", "Appearance")) {
                Picker(tr("Thème", "Theme"), selection: $appearanceModeRaw) {
                    ForEach(RuzuAppearanceMode.allCases) { mode in
                        Text(mode.label).tag(mode.rawValue)
                    }
                }
                .pickerStyle(.segmented)
                .accessibilityIdentifier("ruzu.settings.appearancePicker")
                .onChange(of: appearanceModeRaw) { _, _ in
                    selectionTrigger += 1
                }
            }

            Section {
                Button {
                    selectionTrigger += 1
                    showPermissionsSheet = true
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: "checkmark.shield.fill")
                            .font(.body)
                            .foregroundStyle(RuzuTheme.jade)
                        Text(tr("Autorisations", "Permissions"))
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(RuzuTheme.textHi)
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
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("ruzu.settings.permissionsButton")
            }

            Section(tr("Serveur privé", "Private server")) {
                VStack(alignment: .leading, spacing: 14) {
                    HStack(spacing: 12) {
                        Circle()
                            .fill(isServerReady ? RuzuTheme.jade : RuzuTheme.amber)
                            .frame(width: 10, height: 10)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(cleanServerHost)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(RuzuTheme.textHi)
                                .lineLimit(1)
                            Text(serverStatusText)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text(viewModel.config.isDemoMode
                            ? tr("Démo", "Demo")
                            : (isServerReady ? tr("Prêt", "Ready") : tr("Démarrage", "Starting")))
                            .font(.caption2.weight(.semibold))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(isServerReady ? RuzuTheme.positiveTint : RuzuTheme.amber.opacity(0.14))
                            .foregroundStyle(isServerReady ? RuzuTheme.jade : RuzuTheme.amber)
                            .clipShape(Capsule())
                    }

                    Button {
                        selectionTrigger += 1
                        viewModel.isQrScannerOpen = true
                    } label: {
                        Label(tr("Scanner un QR code", "Scan QR code"), systemImage: "qrcode.viewfinder")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(RuzuTheme.onInk)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 4)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(RuzuTheme.jade)
                    .accessibilityIdentifier("ruzu.settings.scanQrButton")
                }
                .padding(.vertical, 4)

                Button {
                    selectionTrigger += 1
                    dismissAndPerform {
                        viewModel.exitToOnboarding()
                    }
                } label: {
                    Label(tr("Changer de serveur", "Switch server"), systemImage: "arrow.left.arrow.right")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(RuzuTheme.textHi)
                }
                .accessibilityIdentifier("ruzu.settings.switchServerButton")
            }

            Section {
                DisclosureGroup(tr("Avancé", "Advanced"), isExpanded: $showServerAdvanced) {
                    TextField(tr("URL HTTPS (sslip.io, Tailscale ou domaine)", "HTTPS URL (sslip.io, Tailscale or domain)"), text: $serverUrl)
                        .keyboardType(.URL)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)

                    SecureField(tr("Jeton d'accès (optionnel sur Tailscale)", "Access token (optional on Tailscale)"), text: $authToken)

                    if let status = viewModel.settingsTestStatus, !status.isEmpty {
                        statusText(status)
                    }

                    Button(tr("Tester la connexion", "Test connection")) {
                        selectionTrigger += 1
                        Task { await viewModel.testConnection(serverUrl: serverUrl, authToken: authToken) }
                    }

                    Button(tr("Enregistrer", "Save")) {
                        successTrigger += 1
                        viewModel.saveSettings(serverUrl: serverUrl, authToken: authToken)
                    }
                    .fontWeight(.semibold)

                    Button(tr("Synchronisation Chrome", "Chrome sync")) {
                        selectionTrigger += 1
                        dismissAndPerform {
                            Task { await viewModel.openGoogleSignInInLiveBrowser() }
                        }
                    }

                    Button(tr("Effacer l'historique du fil actif", "Clear active thread history"), role: .destructive) {
                        warningTrigger += 1
                        Task { await viewModel.resetThread() }
                    }
                }
                .accessibilityIdentifier("ruzu.settings.advancedDisclosure")
            } footer: {
                Text("Ruzu \(appVersionString)")
                    .font(.caption2.monospacedDigit())
                    .foregroundStyle(.tertiary)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding(.top, 10)
            }
        }
        .scrollContentBackground(.hidden)
    }

    // MARK: - Helpers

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

    private func statusText(_ status: String) -> some View {
        let isPositive = status.hasPrefix("Connexion réussie")
            || status.hasPrefix("Moteur")
            || status.hasPrefix("IA ")
            || status.hasPrefix("Clé API")
            || status.hasPrefix("Connected")
            || status.hasPrefix("AI ")
            || status.hasPrefix("Active AI")
            || status.hasPrefix("API key")
        return Text(status)
            .font(.footnote)
            .foregroundStyle(isPositive ? RuzuTheme.jade : .secondary)
    }

    @ViewBuilder
    private func engineCard(_ engine: AcpEngineInfo) -> some View {
        let isActive = engine.id == viewModel.activeEngineId
        let isActiveReady = isActive && engine.hasCredentials
        let isInstalling = engine.installing || viewModel.installingEngineId == engine.id
        let isReadyBinary = engine.installed || engine.id == "agy"
        let needsAuth = isReadyBinary && !engine.hasCredentials
        let canConfigureAuth = engine.supportsOAuth || !(engine.envKeyName ?? "").isEmpty
        let isRowUnavailable = !isReadyBinary || viewModel.isBusyEngine || isInstalling

        VStack(alignment: .leading, spacing: 10) {
            Button {
                guard !isActiveReady else { return }
                selectionTrigger += 1
                if needsAuth {
                    viewModel.beginGuidedEngineAuth(engineId: engine.id)
                } else {
                    Task { await viewModel.setActiveEngine(id: engine.id) }
                }
            } label: {
                HStack(alignment: .center, spacing: 10) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(engine.name)
                            .font(.headline)
                            .foregroundStyle(isReadyBinary ? RuzuTheme.textHi : RuzuTheme.textMuted)
                        if !engine.description.isEmpty {
                            Text(engine.description)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    }
                    Spacer()
                    engineStatusPill(
                        isActiveReady: isActiveReady,
                        isInstalling: isInstalling,
                        needsAuth: needsAuth,
                        installed: isReadyBinary
                    )
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(isRowUnavailable)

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
                } else if needsAuth && canConfigureAuth {
                    let isSignInDisabled = viewModel.isBusyEngine || isInstalling
                    Button {
                        selectionTrigger += 1
                        viewModel.beginGuidedEngineAuth(engineId: engine.id)
                    } label: {
                        Label(tr("Connecter", "Sign in"), systemImage: "person.badge.key.fill")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(isSignInDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(RuzuTheme.jade)
                    .disabled(isSignInDisabled)
                }

                if engine.hasCredentials {
                    let badgeText = engine.credentialHint ?? tr("Connecté ✓", "Connected ✓")
                    if canConfigureAuth {
                        Button {
                            selectionTrigger += 1
                            viewModel.beginGuidedEngineAuth(engineId: engine.id)
                        } label: {
                            Label(badgeText, systemImage: engine.authMethod == "oauth" ? "checkmark.seal.fill" : "key.fill")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(RuzuTheme.jade)
                        }
                        .buttonStyle(.bordered)
                        .tint(RuzuTheme.jade)
                    } else {
                        Label(badgeText, systemImage: "checkmark.seal.fill")
                            .font(.caption2.weight(.semibold))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(RuzuTheme.positiveTint)
                            .foregroundStyle(RuzuTheme.jade)
                            .clipShape(Capsule())
                    }
                } else if !isReadyBinary && canConfigureAuth {
                    Button {
                        selectionTrigger += 1
                        viewModel.beginGuidedEngineAuth(engineId: engine.id)
                    } label: {
                        Label(
                            engine.supportsOAuth
                                ? tr("Connexion / Clé", "Sign in / Key")
                                : tr("Clé API", "API Key"),
                            systemImage: "key"
                        )
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(RuzuTheme.textHi)
                    }
                    .buttonStyle(.bordered)
                    .tint(RuzuTheme.textMuted)
                }

                Spacer()
            }
        }
        .padding(.vertical, 4)
    }

    @ViewBuilder
    private func engineStatusPill(
        isActiveReady: Bool,
        isInstalling: Bool,
        needsAuth: Bool,
        installed: Bool
    ) -> some View {
        if isActiveReady {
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
        } else if needsAuth {
            Label(tr("Connexion requise", "Sign-in required"), systemImage: "exclamationmark.circle.fill")
                .font(.caption2.weight(.semibold))
                .padding(.horizontal, 8)
                .padding(.vertical, 3)
                .background(RuzuTheme.accent.opacity(0.14))
                .foregroundStyle(RuzuTheme.accent)
                .clipShape(Capsule())
        } else if installed {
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
