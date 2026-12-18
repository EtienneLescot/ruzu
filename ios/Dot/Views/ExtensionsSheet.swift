import SwiftUI

struct ExtensionsSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss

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

    private var gpm: GpmExtensionConfig { viewModel.gpmConfig }
    private var synced: Bool { gpm.passwordsSyncEnabled ?? false }
    private var gpmFullyActive: Bool { gpm.enabled && gpm.googleConnected && synced }
    private var googleSignedInOnly: Bool { gpm.googleConnected && !gpmFullyActive }

    private var vmCallbackHint: String {
        let base = HubUrlHelper.normalizeBaseUrl(viewModel.config.serverUrl)
        return base.isEmpty ? "https://<ta-vm>/api/connectors/google/callback" : "\(base)/api/connectors/google/callback"
    }

    var body: some View {
        NavigationStack {
            Form {
                if let msg = viewModel.extensionStatusMessage {
                    Section {
                        Text(msg).font(.footnote).foregroundStyle(.orange)
                    }
                }

                // MARK: - Agent-Agnostic Native API Connectors
                Section {
                    if viewModel.connectors.isEmpty {
                        Text("Chargement des connecteurs de ta VM…")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(viewModel.connectors) { connector in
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
                    Text("Connecteurs natifs (API)")
                } footer: {
                    Text("Partagés avec tous les agents ACP (AGY, Claude, Codex, OpenCode). Les jetons restent chiffrés sur ta VM.")
                }

                // MARK: - Password Managers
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
                    Text("Gestionnaires de mots de passe")
                }

                // MARK: - Connected Browser Sites
                Section("Sites connectés (Navigateur)") {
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
            .navigationTitle("Connecteurs & Coffres")
            .task {
                await viewModel.refreshConnectors()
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

    @ViewBuilder
    private func googleWorkspaceRow(_ connector: ConnectorView) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Image(systemName: "cloud.fill")
                    .foregroundStyle(connector.connected && connector.enabled ? RuzuTheme.jade : RuzuTheme.textMuted)
                VStack(alignment: .leading, spacing: 2) {
                    Text(connector.displayName).font(.headline)
                    let modeTag = connector.authMode == "byo" ? "Client ID souverain" : "Relais auth.ruzu.me"
                    Text(connector.connected ? "\(connector.accountLabel ?? "Connecté") · \(modeTag)" : "Gmail, Agenda, Drive, Docs & Sheets")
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
                Button("Déconnecter", role: .destructive) {
                    Task { await viewModel.disconnectConnector(id: connector.id) }
                }
                .font(.caption)
            } else {
                Button {
                    Task { await viewModel.startGoogleConnector() }
                } label: {
                    if viewModel.isBusyConnector {
                        ProgressView().frame(maxWidth: .infinity)
                    } else {
                        Text("Connecter Google Workspace")
                            .fontWeight(.semibold)
                            .foregroundStyle(RuzuTheme.onInk)
                            .frame(maxWidth: .infinity)
                    }
                }
                .buttonStyle(.borderedProminent)
                .tint(RuzuTheme.textHi)
                .disabled(viewModel.isBusyConnector)

                DisclosureGroup("Utiliser mon propre Client ID Google (souverain)", isExpanded: $showByoGoogle) {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("URI de redirection sur ta VM :")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                        Text(vmCallbackHint)
                            .font(.system(.caption2, design: .monospaced))
                            .foregroundStyle(RuzuTheme.jade)
                            .textSelection(.enabled)
                        TextField("Client ID Google", text: $byoClientId)
                            .autocorrectionDisabled()
                            .textInputAutocapitalization(.never)
                        SecureField("Client Secret (optionnel)", text: $byoClientSecret)
                        Button("Connecter avec mon Client ID") {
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
                    Text(connector.connected ? (connector.accountLabel ?? "Boîte connectée") : "Gmail, iCloud, Outlook, OVH, Fastmail · zéro limite OAuth")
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
                Button("Déconnecter", role: .destructive) {
                    Task { await viewModel.disconnectConnector(id: connector.id) }
                }
                .font(.caption)
            } else {
                DisclosureGroup("Configurer une boîte email", isExpanded: $showEmailForm) {
                    VStack(alignment: .leading, spacing: 8) {
                        Picker("Fournisseur", selection: $selectedPresetId) {
                            Text("Gmail (App password)").tag("gmail")
                            Text("iCloud Mail").tag("icloud")
                            Text("Outlook / Office 365").tag("outlook")
                            Text("OVHcloud Mail").tag("ovh")
                            Text("Fastmail").tag("fastmail")
                            Text("Serveur personnalisé").tag("custom")
                        }
                        TextField("Adresse email", text: $emailAddress)
                            .keyboardType(.emailAddress)
                            .autocorrectionDisabled()
                            .textInputAutocapitalization(.never)
                        SecureField("Mot de passe / App password", text: $emailPassword)

                        if selectedPresetId == "custom" {
                            TextField("Serveur IMAP (ex: imap.domaine.fr)", text: $customImapHost)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                            TextField("Port IMAP (993)", text: $customImapPort)
                                .keyboardType(.numberPad)
                            TextField("Serveur SMTP (ex: smtp.domaine.fr)", text: $customSmtpHost)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                            TextField("Port SMTP (465)", text: $customSmtpPort)
                                .keyboardType(.numberPad)
                        }

                        Button {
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
                                ProgressView().frame(maxWidth: .infinity)
                            } else {
                                Text("Vérifier & Connecter")
                                    .fontWeight(.semibold)
                                    .foregroundStyle(RuzuTheme.onInk)
                                    .frame(maxWidth: .infinity)
                            }
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(RuzuTheme.jade)
                        .disabled(viewModel.isBusyConnector || !emailAddress.contains("@") || emailPassword.isEmpty)
                    }
                    .padding(.top, 4)
                }
                .font(.caption)
            }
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
        Picker("Autonomie Sentinel", selection: Binding(
            get: { connector.autonomy },
            set: { next in Task { await viewModel.updateConnector(id: connector.id, autonomy: next) } }
        )) {
            Text("Lecture seule").tag("readonly")
            Text("Valider envoi").tag("ask_before_write")
            Text("Autonome").tag("autonomous")
        }
        .pickerStyle(.segmented)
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
