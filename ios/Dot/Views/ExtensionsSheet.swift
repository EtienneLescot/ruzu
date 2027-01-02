import SwiftUI
import UIKit

private enum ExtensionsSubTab: Int, CaseIterable, Identifiable {
    case safepass = 0
    case plugins = 1

    var id: Int { rawValue }
}

struct ExtensionsSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss
    @AppStorage(RuzuAppearanceMode.storageKey) private var appearanceModeRaw = RuzuAppearanceMode.system.rawValue
    @State private var subTab: ExtensionsSubTab = .safepass

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker(tr("Catégorie", "Section"), selection: $subTab) {
                    Text("SafePass").tag(ExtensionsSubTab.safepass)
                    Text("Plugins").tag(ExtensionsSubTab.plugins)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.top, 8)
                .padding(.bottom, 6)

                switch subTab {
                case .safepass:
                    SafePassTabContent(viewModel: viewModel)
                case .plugins:
                    PluginsTabContent(viewModel: viewModel)
                }
            }
            .navigationTitle(tr("SafePass & Plugins", "SafePass & Plugins"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(tr("Fermer", "Close")) { dismiss() }
                        .accessibilityIdentifier("ruzu.extensions.closeButton")
                }
            }
        }
        .preferredColorScheme(RuzuAppearanceMode(rawValue: appearanceModeRaw)?.colorScheme)
        .ruzuGlassSheet()
    }
}

/// Tab 1 (`SafePass`) — Dedicated zero-cloud biometric Vault (Google Password Manager)
/// + compact single-row `Sites connectés (N) ›` opening `ConnectedSitesSheet`.
struct SafePassTabContent: View {
    @Bindable var viewModel: DotViewModel

    @State private var showConnectedSitesSheet = false
    @State private var selectionTrigger = 0

    private var gpm: GpmExtensionConfig { viewModel.gpmConfig }
    private var synced: Bool { gpm.passwordsSyncEnabled ?? false }
    private var gpmFullyActive: Bool { gpm.enabled && gpm.googleConnected && synced }
    private var googleSignedInOnly: Bool { gpm.googleConnected && !gpmFullyActive }

    var body: some View {
        Form {
            if let msg = viewModel.extensionStatusMessage {
                Section {
                    Text(msg).font(.footnote).foregroundStyle(.orange)
                }
            }

            // MARK: - SafePass · Password Vault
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
                                ? tr("Ton compte Google est déjà connecté. Active la synchronisation pour autoriser le remplissage automatique.", "Your Google account is already signed in. Turn on sync to allow autofill.")
                                : tr("Connexion biométrique sur ta machine : Ruzu se connecte sans jamais voir tes mots de passe.", "Biometric sign-in on your own server: Ruzu signs in without ever seeing your passwords.")
                        )
                        .font(.caption)
                        .foregroundStyle(.secondary)

                        Button {
                            selectionTrigger += 1
                            Task { await viewModel.activateGooglePasswordManager() }
                        } label: {
                            if viewModel.isConnectingGoogle {
                                RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4.5)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 4)
                            } else {
                                Text(tr("Activer Google Password Manager", "Enable Google Password Manager"))
                                    .fontWeight(.semibold)
                                    .foregroundStyle(RuzuTheme.onInk)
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
                Text(tr("SafePass · Coffre-fort", "SafePass · Password Vault"))
            }

            // MARK: - Compact Connected Sites Row -> Dedicated Modal
            Section {
                Button {
                    selectionTrigger += 1
                    showConnectedSitesSheet = true
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: "globe")
                            .font(.body)
                            .foregroundStyle(RuzuTheme.jade)
                        Text(tr("Sites connectés", "Connected sites"))
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(RuzuTheme.textHi)
                        Spacer()
                        Text("\(viewModel.connectedSites.count)")
                            .font(.caption2.weight(.semibold).monospacedDigit())
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(viewModel.connectedSites.isEmpty ? RuzuTheme.elevated : RuzuTheme.positiveTint)
                            .foregroundStyle(viewModel.connectedSites.isEmpty ? RuzuTheme.textMuted : RuzuTheme.jade)
                            .clipShape(Capsule())
                        Image(systemName: "chevron.right")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.tertiary)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("ruzu.accounts.connectedSitesButton")
            }
        }
        .scrollContentBackground(.hidden)
        .sensoryFeedback(.selection, trigger: selectionTrigger)
        .sheet(isPresented: $showConnectedSitesSheet) {
            ConnectedSitesSheet(viewModel: viewModel)
        }
        .task {
            await viewModel.refreshGpmExtension()
            await viewModel.refreshConnections()
        }
    }

    private var statusLine: String {
        if gpmFullyActive {
            return tr("Actif · \(gpm.accountHint ?? "Compte Google")", "Active · \(gpm.accountHint ?? "Google Account")")
        }
        if googleSignedInOnly && synced {
            return tr("Compte Google connecté (\(gpm.accountHint ?? "")) · en pause", "Google account signed in (\(gpm.accountHint ?? "")) · paused")
        }
        if googleSignedInOnly {
            return tr("Compte Google connecté (\(gpm.accountHint ?? "")) · synchro à activer", "Google account signed in (\(gpm.accountHint ?? "")) · sync needed")
        }
        return tr("Non activé · connexion Google + autorisation requise", "Off · Google sign-in + authorization required")
    }
}

/// Tab 2 (`Plugins`) — Connected services (Google Workspace, Email…) + collapsed-by-default
/// `Avancé · MCP (N)` accordion for Remote MCP servers and BYO Google Client ID.
struct PluginsTabContent: View {
    @Bindable var viewModel: DotViewModel

    @State private var showByoGoogle = false
    @State private var byoClientId = ""
    @State private var byoClientSecret = ""

    @State private var showEmailForm = false
    @State private var selectedPresetId = "gmail"
    @State private var emailAddress = ""
    @State private var emailPassword = ""
    @State private var customImapHost = ""
    @State private var customImapPort = "993"
    @State private var customSmtpHost = ""
    @State private var customSmtpPort = "465"

    @State private var showAdvancedMcp = false
    @State private var showRemoteMcpForm = false
    @State private var selectedMcpPresetId = "notion"
    @State private var remoteMcpName = "Notion"
    @State private var remoteMcpUrl = "https://mcp.notion.com/mcp"
    @State private var remoteMcpToken = ""
    @State private var remoteMcpAutonomy = "ask_before_write"

    @State private var selectionTrigger = 0
    @State private var successTrigger = 0
    @State private var warningTrigger = 0
    @State private var refreshTrigger = 0

    private var nativeConnectors: [ConnectorView] {
        viewModel.connectors.filter { $0.kind != "remote_mcp" }
    }

    private var remoteMcpConnectors: [ConnectorView] {
        viewModel.connectors.filter { $0.kind == "remote_mcp" }
    }

    private var effectiveRemoteMcpPresets: [RemoteMcpPreset] {
        if !viewModel.remoteMcpPresets.isEmpty {
            return viewModel.remoteMcpPresets
        }
        return [
            RemoteMcpPreset(id: "notion", name: "Notion", description: tr("Pages et bases de données.", "Pages and databases."), defaultUrl: "https://mcp.notion.com/mcp", authHint: tr("Jeton d'intégration Notion", "Notion integration token")),
            RemoteMcpPreset(id: "github", name: "GitHub", description: tr("Dépôts, issues et PR.", "Repositories, issues, and PRs."), defaultUrl: "https://api.githubcopilot.com/mcp/", authHint: tr("Personal Access Token GitHub", "GitHub Personal Access Token")),
            RemoteMcpPreset(id: "linear", name: "Linear", description: tr("Issues et projets.", "Issues and projects."), defaultUrl: "https://mcp.linear.app/mcp", authHint: tr("Clé API Linear", "Linear API key")),
            RemoteMcpPreset(id: "slack", name: "Slack", description: tr("Canaux et messages.", "Channels and messages."), defaultUrl: "https://mcp.slack.com/mcp", authHint: tr("Jeton Slack", "Slack token")),
            RemoteMcpPreset(id: "zapier", name: "Zapier", description: tr("Automatisations Zapier.", "Zapier automations."), defaultUrl: "https://mcp.zapier.com/api/mcp/mcp", authHint: tr("Clé Bearer Zapier", "Zapier Bearer key")),
            RemoteMcpPreset(id: "custom", name: tr("Personnalisé", "Custom"), description: tr("Service compatible Streamable HTTP.", "Streamable HTTP compatible service."), defaultUrl: "https://", authHint: tr("Jeton Bearer (optionnel)", "Optional Bearer token"))
        ]
    }

    private var selectedMcpPreset: RemoteMcpPreset? {
        effectiveRemoteMcpPresets.first(where: { $0.id == selectedMcpPresetId })
    }

    private var vmCallbackHint: String {
        let base = HubUrlHelper.normalizeBaseUrl(viewModel.config.serverUrl)
        return base.isEmpty ? tr("https://<ton-serveur>/api/connectors/google/callback", "https://<your-server>/api/connectors/google/callback") : "\(base)/api/connectors/google/callback"
    }

    private var advancedMcpLabel: String {
        if remoteMcpConnectors.isEmpty {
            return tr("Avancé · MCP", "Advanced · MCP")
        }
        return tr("Avancé · MCP (\(remoteMcpConnectors.count))", "Advanced · MCP (\(remoteMcpConnectors.count))")
    }

    var body: some View {
        Form {
            if let msg = viewModel.extensionStatusMessage {
                Section {
                    Text(msg).font(.footnote).foregroundStyle(.orange)
                }
            }

            // MARK: - 1. Connected Services
            Section {
                if nativeConnectors.isEmpty {
                    HStack(spacing: 10) {
                        RuzuSealSpinner(size: 18, tint: RuzuTheme.jade)
                        Text(tr("Chargement des services de ton serveur privé…", "Loading services from your private server…"))
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                    .padding(.vertical, 4)
                } else {
                    ForEach(nativeConnectors) { connector in
                        switch connector.id {
                        case "google_workspace":
                            googleWorkspaceRow(connector)
                        case "email_imap":
                            emailImapRow(connector)
                        default:
                            builtinConnectorRow(connector)
                        }
                    }
                }
            } header: {
                Text(tr("Services connectés", "Connected services"))
            } footer: {
                Text(tr(
                    "Partagés avec l'IA de ton choix. Tes accès restent chiffrés sur ton serveur privé.",
                    "Shared across your AI of choice. Your tokens stay encrypted on your private server."
                ))
            }

            // MARK: - 2. Collapsed Advanced Accordion (Remote MCP + BYO Google Client ID)
            Section {
                DisclosureGroup(advancedMcpLabel, isExpanded: $showAdvancedMcp) {
                    ForEach(remoteMcpConnectors) { connector in
                        remoteMcpConnectorRow(connector)
                    }

                    DisclosureGroup(tr("+ Connecter une application MCP", "+ Connect an MCP app"), isExpanded: $showRemoteMcpForm) {
                        VStack(alignment: .leading, spacing: 10) {
                            Picker(tr("Catalogue", "Catalog"), selection: $selectedMcpPresetId) {
                                ForEach(effectiveRemoteMcpPresets) { preset in
                                    Text(preset.name).tag(preset.id)
                                }
                            }
                            .onChange(of: selectedMcpPresetId) { _, nextId in
                                if let preset = effectiveRemoteMcpPresets.first(where: { $0.id == nextId }) {
                                    remoteMcpName = preset.id == "custom" ? "" : preset.name
                                    remoteMcpUrl = preset.defaultUrl
                                }
                            }

                            if let preset = selectedMcpPreset, !preset.description.isEmpty {
                                Text(preset.description)
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                            }

                            TextField(tr("Nom du service (ex: Notion)", "Service name (e.g. Notion)"), text: $remoteMcpName)
                            TextField(tr("URL HTTPS du service", "Service HTTPS URL"), text: $remoteMcpUrl)
                                .keyboardType(.URL)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                            SecureField(selectedMcpPreset?.authHint ?? tr("Jeton Bearer (optionnel)", "Bearer token (optional)"), text: $remoteMcpToken)

                            Picker(tr("Autonomie Sentinel", "Sentinel Autonomy"), selection: $remoteMcpAutonomy) {
                                Text(tr("Lecture seule", "Read-only")).tag("readonly")
                                Text(tr("Valider écriture", "Ask before write")).tag("ask_before_write")
                                Text(tr("Autonome", "Autonomous")).tag("autonomous")
                            }
                            .pickerStyle(.segmented)

                            let isMcpFormInvalid = viewModel.isBusyConnector ||
                                remoteMcpName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                                !isValidRemoteMcpUrl(remoteMcpUrl)

                            if selectedMcpPreset?.supportsOAuth != false {
                                Button {
                                    selectionTrigger += 1
                                    let nameToSave = remoteMcpName.trimmingCharacters(in: .whitespacesAndNewlines)
                                    let urlToSave = remoteMcpUrl.trimmingCharacters(in: .whitespacesAndNewlines)
                                    let presetId = selectedMcpPresetId
                                    let autonomyToSave = remoteMcpAutonomy
                                    Task {
                                        await viewModel.startMcpOAuth(
                                            preset: presetId,
                                            name: nameToSave,
                                            url: urlToSave,
                                            autonomy: autonomyToSave
                                        )
                                        showRemoteMcpForm = false
                                    }
                                } label: {
                                    Text(tr("Connexion rapide en 1 clic", "1-click quick sign-in"))
                                        .fontWeight(.semibold)
                                        .foregroundStyle(isMcpFormInvalid ? RuzuTheme.textMuted : RuzuTheme.onInk)
                                        .frame(maxWidth: .infinity)
                                }
                                .buttonStyle(.borderedProminent)
                                .tint(RuzuTheme.textHi)
                                .disabled(isMcpFormInvalid)
                            }

                            Button {
                                selectionTrigger += 1
                                let nameToSave = remoteMcpName.trimmingCharacters(in: .whitespacesAndNewlines)
                                let urlToSave = remoteMcpUrl.trimmingCharacters(in: .whitespacesAndNewlines)
                                let tokenToSave = remoteMcpToken.trimmingCharacters(in: .whitespacesAndNewlines)
                                let autonomyToSave = remoteMcpAutonomy
                                Task {
                                    let ok = await viewModel.addRemoteMcpConnector(
                                        name: nameToSave,
                                        url: urlToSave,
                                        authToken: tokenToSave.isEmpty ? nil : tokenToSave,
                                        autonomy: autonomyToSave
                                    )
                                    if ok {
                                        successTrigger += 1
                                        remoteMcpToken = ""
                                        showRemoteMcpForm = false
                                    }
                                }
                            } label: {
                                if viewModel.isBusyConnector {
                                    RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4.5)
                                        .frame(maxWidth: .infinity)
                                        .padding(.vertical, 4)
                                } else {
                                    Text(tr("Connecter avec jeton", "Connect with token"))
                                        .fontWeight(.semibold)
                                        .foregroundStyle(isMcpFormInvalid ? RuzuTheme.textMuted : RuzuTheme.onInk)
                                        .frame(maxWidth: .infinity)
                                }
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(RuzuTheme.jade)
                            .disabled(isMcpFormInvalid)
                        }
                        .padding(.top, 6)
                    }
                    .font(.subheadline)

                    DisclosureGroup(tr("Utiliser mon propre Client ID Google", "Use my own Google Client ID"), isExpanded: $showByoGoogle) {
                        VStack(alignment: .leading, spacing: 8) {
                            Text(tr("URI de redirection sur ton serveur privé :", "Redirect URI on your private server:"))
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                            Text(vmCallbackHint)
                                .font(.system(.caption2, design: .monospaced))
                                .foregroundStyle(RuzuTheme.jade)
                                .textSelection(.enabled)
                            TextField(tr("Client ID Google", "Google Client ID"), text: $byoClientId)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                            SecureField(tr("Client Secret (optionnel)", "Client Secret (optional)"), text: $byoClientSecret)
                            Button(tr("Connecter avec mon Client ID", "Connect with my Client ID")) {
                                Task {
                                    await viewModel.startGoogleConnector(
                                        clientId: byoClientId,
                                        clientSecret: byoClientSecret.isEmpty ? nil : byoClientSecret
                                    )
                                }
                            }
                            .disabled(viewModel.isBusyConnector || byoClientId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                        }
                        .padding(.top, 4)
                    }
                    .font(.caption)
                }
                .accessibilityIdentifier("ruzu.accounts.advancedMcpDisclosure")
            }
        }
        .scrollContentBackground(.hidden)
        .sensoryFeedback(.selection, trigger: selectionTrigger)
        .sensoryFeedback(.success, trigger: successTrigger)
        .sensoryFeedback(.warning, trigger: warningTrigger)
        .task {
            await viewModel.refreshConnectors()
        }
    }

    // MARK: - Connector Rows

    @ViewBuilder
    private func googleWorkspaceRow(_ connector: ConnectorView) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Image(systemName: "cloud.fill")
                    .foregroundStyle(connector.connected && connector.enabled ? RuzuTheme.jade : RuzuTheme.textMuted)
                VStack(alignment: .leading, spacing: 2) {
                    Text(connector.displayName).font(.headline)
                    let modeTag = connector.authMode == "byo" ? tr("Client ID privé", "Custom Client ID") : tr("Relais auth.ruzu.me", "auth.ruzu.me relay")
                    Text(connector.connected
                        ? "\(connector.accountLabel ?? tr("Connecté", "Connected")) · \(modeTag)"
                        : tr("Gmail, Agenda, Drive, Docs & Sheets", "Gmail, Calendar, Drive, Docs & Sheets"))
                        .font(.caption)
                        .foregroundStyle(connector.connected ? .green : .secondary)
                }
                Spacer()
                if connector.connected {
                    Toggle("", isOn: Binding(
                        get: { connector.enabled },
                        set: { val in Task { await viewModel.updateConnector(id: connector.id, enabled: val) } }
                    ))
                    .labelsHidden()
                }
            }

            if connector.connected {
                autonomyPicker(connector)
                Button(tr("Déconnecter", "Disconnect"), role: .destructive) {
                    Task { await viewModel.disconnectConnector(id: connector.id) }
                }
                .buttonStyle(.borderless)
                .font(.caption)
            } else {
                Button {
                    selectionTrigger += 1
                    Task { await viewModel.startGoogleConnector() }
                } label: {
                    if viewModel.isBusyConnector {
                        RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4.5)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 4)
                    } else {
                        Text(tr("Connecter Google Workspace", "Connect Google Workspace"))
                            .fontWeight(.semibold)
                            .foregroundStyle(RuzuTheme.onInk)
                            .frame(maxWidth: .infinity)
                    }
                }
                .buttonStyle(.borderedProminent)
                .tint(RuzuTheme.textHi)
                .disabled(viewModel.isBusyConnector)
            }
        }
        .padding(.vertical, 4)
    }

    @ViewBuilder
    private func emailImapRow(_ connector: ConnectorView) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Image(systemName: "envelope.fill")
                    .foregroundStyle(connector.connected && connector.enabled ? RuzuTheme.jade : RuzuTheme.textMuted)
                VStack(alignment: .leading, spacing: 2) {
                    Text(connector.displayName).font(.headline)
                    Text(connector.connected
                        ? (connector.accountLabel ?? tr("Boîte connectée", "Mailbox connected"))
                        : tr("Gmail, iCloud, Outlook, OVH, Fastmail · sans limite", "Gmail, iCloud, Outlook, OVH, Fastmail · no limits"))
                        .font(.caption)
                        .foregroundStyle(connector.connected ? .green : .secondary)
                }
                Spacer()
                if connector.connected {
                    Toggle("", isOn: Binding(
                        get: { connector.enabled },
                        set: { val in Task { await viewModel.updateConnector(id: connector.id, enabled: val) } }
                    ))
                    .labelsHidden()
                }
            }

            if connector.connected {
                autonomyPicker(connector)
                Button(tr("Déconnecter", "Disconnect"), role: .destructive) {
                    Task { await viewModel.disconnectConnector(id: connector.id) }
                }
                .buttonStyle(.borderless)
                .font(.caption)
            } else {
                DisclosureGroup(tr("Configurer une boîte email", "Set up an email account"), isExpanded: $showEmailForm) {
                    VStack(alignment: .leading, spacing: 8) {
                        Picker(tr("Fournisseur", "Provider"), selection: $selectedPresetId) {
                            Text("Gmail (App password)").tag("gmail")
                            Text("iCloud Mail").tag("icloud")
                            Text("Outlook / Office 365").tag("outlook")
                            Text("OVHcloud Mail").tag("ovh")
                            Text("Fastmail").tag("fastmail")
                            Text(tr("Serveur personnalisé", "Custom server")).tag("custom")
                        }
                        TextField(tr("Adresse email", "Email address"), text: $emailAddress)
                            .keyboardType(.emailAddress)
                            .autocorrectionDisabled()
                            .textInputAutocapitalization(.never)
                        SecureField(tr("Mot de passe / App password", "Password / App password"), text: $emailPassword)

                        if selectedPresetId == "custom" {
                            TextField(tr("Serveur IMAP (ex: imap.domaine.fr)", "IMAP server (e.g. imap.domain.com)"), text: $customImapHost)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                            TextField(tr("Port IMAP (993)", "IMAP port (993)"), text: $customImapPort)
                                .keyboardType(.numberPad)
                            TextField(tr("Serveur SMTP (ex: smtp.domaine.fr)", "SMTP server (e.g. smtp.domain.com)"), text: $customSmtpHost)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                            TextField(tr("Port SMTP (465)", "SMTP port (465)"), text: $customSmtpPort)
                                .keyboardType(.numberPad)
                        }

                        let isEmailDisabled = viewModel.isBusyConnector || !emailAddress.contains("@") || emailPassword.isEmpty
                        Button {
                            selectionTrigger += 1
                            let req = EmailImapConfigRequest(
                                preset: selectedPresetId == "custom" ? nil : selectedPresetId,
                                email: emailAddress.trimmingCharacters(in: .whitespacesAndNewlines),
                                password: emailPassword,
                                imapHost: selectedPresetId == "custom" ? customImapHost : nil,
                                imapPort: selectedPresetId == "custom" ? Int(customImapPort) : nil,
                                smtpHost: selectedPresetId == "custom" ? customSmtpHost : nil,
                                smtpPort: selectedPresetId == "custom" ? Int(customSmtpPort) : nil
                            )
                            Task { await viewModel.configureEmailImap(req) }
                        } label: {
                            if viewModel.isBusyConnector {
                                RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4.5)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 4)
                            } else {
                                Text(tr("Vérifier & Connecter", "Verify & Connect"))
                                    .fontWeight(.semibold)
                                    .foregroundStyle(isEmailDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
                                    .frame(maxWidth: .infinity)
                            }
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(RuzuTheme.jade)
                        .disabled(isEmailDisabled)
                    }
                    .padding(.top, 4)
                }
                .font(.caption)
            }
        }
        .padding(.vertical, 4)
    }

    @ViewBuilder
    private func remoteMcpConnectorRow(_ connector: ConnectorView) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Image(systemName: "network")
                    .foregroundStyle(connector.enabled ? RuzuTheme.jade : RuzuTheme.textMuted)
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text(connector.displayName).font(.headline)
                        Text(tr(
                            "\(connector.toolsCount) outil\(connector.toolsCount > 1 ? "s" : "")",
                            "\(connector.toolsCount) tool\(connector.toolsCount == 1 ? "" : "s")"
                        ))
                            .font(.caption2.weight(.semibold))
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(RuzuTheme.positiveTint)
                            .foregroundStyle(RuzuTheme.jade)
                            .clipShape(Capsule())
                    }
                    Text(connector.remoteUrl ?? connector.accountLabel ?? connector.description)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Spacer()
                Toggle("", isOn: Binding(
                    get: { connector.enabled },
                    set: { val in Task { await viewModel.updateConnector(id: connector.id, enabled: val) } }
                ))
                .labelsHidden()
            }

            autonomyPicker(connector)

            HStack {
                Button {
                    refreshTrigger += 1
                    selectionTrigger += 1
                    Task { await viewModel.refreshRemoteMcpConnector(id: connector.id) }
                } label: {
                    Label {
                        Text(tr("Actualiser outils", "Refresh tools"))
                    } icon: {
                        Image(systemName: "arrow.clockwise")
                            .ruzuRotateOrBounce(value: refreshTrigger)
                    }
                }
                .buttonStyle(.bordered)
                .disabled(viewModel.isBusyConnector)

                Spacer()

                Button(tr("Déconnecter", "Disconnect"), role: .destructive) {
                    warningTrigger += 1
                    Task { await viewModel.disconnectConnector(id: connector.id) }
                }
                .buttonStyle(.borderless)
            }
            .font(.caption)
        }
        .padding(.vertical, 4)
    }

    @ViewBuilder
    private func builtinConnectorRow(_ connector: ConnectorView) -> some View {
        HStack {
            Image(systemName: "bolt.fill")
                .foregroundStyle(connector.enabled ? RuzuTheme.jade : RuzuTheme.textMuted)
            VStack(alignment: .leading, spacing: 2) {
                Text(connector.displayName).font(.headline)
                Text(connector.accountLabel ?? connector.description)
                    .font(.caption)
                    .foregroundStyle(connector.enabled ? .green : .secondary)
            }
            Spacer()
            Toggle("", isOn: Binding(
                get: { connector.enabled },
                set: { val in Task { await viewModel.updateConnector(id: connector.id, enabled: val) } }
            ))
            .labelsHidden()
        }
        .padding(.vertical, 4)
    }

    private func autonomyPicker(_ connector: ConnectorView) -> some View {
        Picker(tr("Autonomie Sentinel", "Sentinel Autonomy"), selection: Binding(
            get: { connector.autonomy },
            set: { next in Task { await viewModel.updateConnector(id: connector.id, autonomy: next) } }
        )) {
            Text(tr("Lecture seule", "Read-only")).tag("readonly")
            Text(tr("Valider envoi", "Ask before send")).tag("ask_before_write")
            Text(tr("Autonome", "Autonomous")).tag("autonomous")
        }
        .pickerStyle(.segmented)
    }

    private func isValidRemoteMcpUrl(_ raw: String) -> Bool {
        let clean = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard clean.lowercased().hasPrefix("https://"),
              let comps = URLComponents(string: clean),
              let host = comps.host,
              !host.isEmpty else {
            return false
        }
        return true
    }
}

/// Dedicated sheet listing connected browser sessions with 1-tap disconnect so the `SafePass` tab stays airy.
struct ConnectedSitesSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss
    @AppStorage(RuzuAppearanceMode.storageKey) private var appearanceModeRaw = RuzuAppearanceMode.system.rawValue
    @State private var warningTrigger = 0

    var body: some View {
        NavigationStack {
            Form {
                if viewModel.connectedSites.isEmpty {
                    Section {
                        Text(tr(
                            "Aucun site connecté pour le moment. Demande simplement à Ruzu de te connecter à un service dans le fil.",
                            "No connected sites yet. Just ask Ruzu to sign you in from the chat."
                        ))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    }
                } else {
                    Section(tr("Sessions actives sur ton serveur privé", "Active sessions on your private server")) {
                        ForEach(viewModel.connectedSites) { site in
                            HStack(spacing: 10) {
                                Image(systemName: "checkmark.circle.fill")
                                    .foregroundStyle(RuzuTheme.jade)
                                Text(site.domain)
                                    .foregroundStyle(RuzuTheme.textHi)
                                Spacer()
                                Button(role: .destructive) {
                                    warningTrigger += 1
                                    Task { await viewModel.disconnectSite(domain: site.domain) }
                                } label: {
                                    Image(systemName: "xmark.circle.fill")
                                        .foregroundStyle(RuzuTheme.textMuted)
                                }
                                .buttonStyle(.borderless)
                                .accessibilityLabel(tr("Déconnecter \(site.domain)", "Disconnect \(site.domain)"))
                            }
                        }
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .navigationTitle(tr("Sites connectés", "Connected sites"))
            .navigationBarTitleDisplayMode(.inline)
            .sensoryFeedback(.warning, trigger: warningTrigger)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(tr("Fermer", "Close")) { dismiss() }
                }
            }
        }
        .preferredColorScheme(RuzuAppearanceMode(rawValue: appearanceModeRaw)?.colorScheme)
        .ruzuGlassSheet()
    }
}
