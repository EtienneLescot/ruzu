import SwiftUI
import UIKit

struct ExtensionsSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            AccountsVaultFormContent(viewModel: viewModel)
                .navigationTitle(tr("Comptes & Coffre", "Accounts & Vault"))
                .toolbar {
                    ToolbarItem(placement: .topBarTrailing) {
                        Button(tr("Fermer", "Close")) { dismiss() }
                            .accessibilityIdentifier("ruzu.extensions.closeButton")
                    }
                }
        }
        .ruzuGlassSheet()
    }
}

/// Reusable inline Form rendering connected services, MCP apps, external channels,
/// SafePass / Google Password Manager vault, and connected browser sites.
/// Embedded directly in `SettingsSheet` Tab 1 (`Comptes`) and wrapped by `ExtensionsSheet`.
struct AccountsVaultFormContent: View {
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

    @State private var showRemoteMcpForm = false
    @State private var selectedMcpPresetId = "notion"
    @State private var remoteMcpName = "Notion"
    @State private var remoteMcpUrl = "https://mcp.notion.com/mcp"
    @State private var remoteMcpToken = ""
    @State private var remoteMcpAutonomy = "ask_before_write"

    @State private var showTelegramForm = false
    @State private var telegramBotToken = ""
    @State private var telegramDisplayName = ""
    @State private var telegramForwardWatchers = true
    @State private var telegramForwardSentinel = true

    @State private var showWebhookForm = false
    @State private var webhookDisplayName = ""
    @State private var webhookUrl = "https://"
    @State private var webhookSecret = ""
    @State private var webhookForwardWatchers = true
    @State private var webhookForwardSentinel = true
    @State private var copiedLabel: String?
    @State private var selectionTrigger = 0
    @State private var successTrigger = 0
    @State private var warningTrigger = 0
    @State private var refreshTrigger = 0
    @State private var copyTrigger = 0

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

    private var gpm: GpmExtensionConfig { viewModel.gpmConfig }
    private var synced: Bool { gpm.passwordsSyncEnabled ?? false }
    private var gpmFullyActive: Bool { gpm.enabled && gpm.googleConnected && synced }
    private var googleSignedInOnly: Bool { gpm.googleConnected && !gpmFullyActive }

    private var vmCallbackHint: String {
        let base = HubUrlHelper.normalizeBaseUrl(viewModel.config.serverUrl)
        return base.isEmpty ? tr("https://<ton-serveur>/api/connectors/google/callback", "https://<your-server>/api/connectors/google/callback") : "\(base)/api/connectors/google/callback"
    }

    var body: some View {
        Form {
                if let msg = viewModel.extensionStatusMessage {
                    Section {
                        Text(msg).font(.footnote).foregroundStyle(.orange)
                    }
                }

                // MARK: - Agent-Agnostic Native API Connectors
                Section {
                    if nativeConnectors.isEmpty {
                        HStack(spacing: 10) {
                            RuzuSealSpinner(size: 18, tint: RuzuTheme.jade)
                            Text(tr("Chargement des connecteurs de ton serveur privé…", "Loading connectors from your private server…"))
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
                        "Partagés avec l'IA de ton choix (Gemini, Claude, ChatGPT…). Tes accès restent chiffrés sur ton serveur privé.",
                        "Shared across your AI of choice (Gemini, Claude, ChatGPT…). Your tokens stay encrypted on your private server."
                    ))
                }

                // MARK: - Remote MCP Servers
                Section {
                    ForEach(remoteMcpConnectors) { connector in
                        remoteMcpConnectorRow(connector)
                    }

                    DisclosureGroup(tr("+ Connecter une application", "+ Connect an app"), isExpanded: $showRemoteMcpForm) {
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
                } header: {
                    Text(tr("Applications & Outils externes", "External Apps & Tools"))
                } footer: {
                    Text(tr(
                        "Notion, Linear, Figma, GitHub, Slack, Canva, Stripe, Vercel, Supabase, Cloudflare ou tout autre outil HTTPS — partagés avec l'IA de ton choix.",
                        "Notion, Linear, Figma, GitHub, Slack, Canva, Stripe, Vercel, Supabase, Cloudflare, or any HTTPS tool — shared across your AI of choice."
                    ))
                }

                if let gateway = viewModel.gatewayOverview {
                    Section {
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
                    } header: {
                        Text(tr("Passerelle & Plugins IA", "AI Gateway & Plugins"))
                    } footer: {
                        Text(tr(
                            "Partage tes connecteurs entre toutes tes IA (Gemini, Claude, ChatGPT, OpenCode…).",
                            "Share your connectors across all your AIs (Gemini, Claude, ChatGPT, OpenCode…)."
                        ))
                    }
                }

                // MARK: - Omnichannel External Channels (Telegram, Webhook / WhatsApp)
                Section {
                    if let signingSecret = viewModel.lastWebhookSigningSecret, !signingSecret.isEmpty {
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Label(tr("Secret de signature généré", "Signing secret generated"), systemImage: "key.fill")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(RuzuTheme.jade)
                                Spacer()
                                Button {
                                    viewModel.lastWebhookSigningSecret = nil
                                    viewModel.lastWebhookInboundPath = nil
                                } label: {
                                    Image(systemName: "xmark.circle.fill")
                                        .foregroundStyle(.secondary)
                                }
                                .buttonStyle(.plain)
                            }
                            Text(signingSecret)
                                .font(.system(.caption2, design: .monospaced))
                                .foregroundStyle(RuzuTheme.textHi)
                                .textSelection(.enabled)
                            if let inbound = viewModel.lastWebhookInboundPath, !inbound.isEmpty {
                                Text(tr("Endpoint entrant : \(inbound)", "Inbound endpoint: \(inbound)"))
                                    .font(.system(.caption2, design: .monospaced))
                                    .foregroundStyle(.secondary)
                                    .textSelection(.enabled)
                            }
                            Button {
                                UIPasteboard.general.string = signingSecret
                                copiedLabel = tr("Secret copié", "Secret copied")
                                copyTrigger += 1
                                successTrigger += 1
                            } label: {
                                Label {
                                    Text(tr("Copier le secret", "Copy secret"))
                                } icon: {
                                    Image(systemName: "doc.on.doc")
                                        .ruzuBounce(value: copyTrigger)
                                }
                                .font(.caption.weight(.semibold))
                            }
                            .buttonStyle(.bordered)
                            .tint(RuzuTheme.jade)
                        }
                        .padding(.vertical, 4)
                    }

                    if let copiedLabel {
                        Text(copiedLabel)
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(RuzuTheme.jade)
                    }

                    ForEach(viewModel.channels) { channel in
                        externalChannelRow(channel)
                    }

                    DisclosureGroup(
                        viewModel.channels.contains(where: { $0.kind == "telegram" })
                            ? tr("Reconfigurer le bot Telegram", "Reconfigure Telegram bot")
                            : tr("+ Connecter un bot Telegram", "+ Connect a Telegram bot"),
                        isExpanded: $showTelegramForm
                    ) {
                        VStack(alignment: .leading, spacing: 10) {
                            Text(tr(
                                "Crée un bot sur @BotFather puis colle son jeton. Aucun port ouvert requis (connexion sortante sécurisée + code RUZU-XXXXXX).",
                                "Create a bot with @BotFather and paste its token. No open ports needed (secure outbound connection + RUZU-XXXXXX code)."
                            ))
                                .font(.caption2)
                                .foregroundStyle(.secondary)

                            SecureField(tr("Jeton BotFather (ex: 123456:ABC…)", "BotFather token (e.g. 123456:ABC…)"), text: $telegramBotToken)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                            TextField(tr("Nom affiché (optionnel)", "Display name (optional)"), text: $telegramDisplayName)

                            Toggle(tr("Relayer la veille proactive", "Forward proactive watchers"), isOn: $telegramForwardWatchers)
                                .font(.caption)
                            Toggle(tr("Relayer les validations Sentinel", "Forward Sentinel approvals"), isOn: $telegramForwardSentinel)
                                .font(.caption)

                            let isTelegramDisabled = viewModel.isBusyChannel ||
                                telegramBotToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                            Button {
                                selectionTrigger += 1
                                let tokenToSave = telegramBotToken
                                let nameToSave = telegramDisplayName
                                let fwdWatch = telegramForwardWatchers
                                let fwdSent = telegramForwardSentinel
                                Task {
                                    let ok = await viewModel.configureTelegramChannel(
                                        botToken: tokenToSave,
                                        displayName: nameToSave.isEmpty ? nil : nameToSave,
                                        forwardWatchers: fwdWatch,
                                        forwardSentinel: fwdSent
                                    )
                                    if ok {
                                        successTrigger += 1
                                        telegramBotToken = ""
                                        telegramDisplayName = ""
                                        showTelegramForm = false
                                    }
                                }
                            } label: {
                                if viewModel.isBusyChannel {
                                    RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4.5)
                                        .frame(maxWidth: .infinity)
                                        .padding(.vertical, 4)
                                } else {
                                    Text(tr("Connecter Telegram & Générer code", "Connect Telegram & Generate code"))
                                        .fontWeight(.semibold)
                                        .foregroundStyle(isTelegramDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
                                        .frame(maxWidth: .infinity)
                                }
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(RuzuTheme.jade)
                            .disabled(isTelegramDisabled)
                        }
                        .padding(.top, 6)
                    }
                    .font(.subheadline)

                    DisclosureGroup(tr("+ Ajouter un Webhook / Bridge WhatsApp", "+ Add a Webhook / WhatsApp Bridge"), isExpanded: $showWebhookForm) {
                        VStack(alignment: .leading, spacing: 10) {
                            Text(tr(
                                "Connecte n8n, Make, Zapier ou un bridge WhatsApp en HTTPS avec signature sécurisée.",
                                "Connect n8n, Make, Zapier, or a WhatsApp bridge over HTTPS with signed requests."
                            ))
                                .font(.caption2)
                                .foregroundStyle(.secondary)

                            TextField(tr("Nom du canal (ex: WhatsApp / n8n)", "Channel name (e.g. WhatsApp / n8n)"), text: $webhookDisplayName)
                            TextField(tr("URL Webhook HTTPS", "HTTPS Webhook URL"), text: $webhookUrl)
                                .keyboardType(.URL)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                            SecureField(tr("Secret HMAC (optionnel, généré auto)", "HMAC secret (optional, auto-generated)"), text: $webhookSecret)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)

                            Toggle(tr("Relayer la veille proactive", "Forward proactive watchers"), isOn: $webhookForwardWatchers)
                                .font(.caption)
                            Toggle(tr("Relayer les validations Sentinel", "Forward Sentinel approvals"), isOn: $webhookForwardSentinel)
                                .font(.caption)

                            let isWebhookDisabled = viewModel.isBusyChannel ||
                                webhookDisplayName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                                !isValidRemoteMcpUrl(webhookUrl)
                            Button {
                                selectionTrigger += 1
                                let nameToSave = webhookDisplayName
                                let urlToSave = webhookUrl
                                let secretToSave = webhookSecret
                                let fwdWatch = webhookForwardWatchers
                                let fwdSent = webhookForwardSentinel
                                Task {
                                    let ok = await viewModel.addWebhookChannel(
                                        displayName: nameToSave,
                                        webhookUrl: urlToSave,
                                        secret: secretToSave.isEmpty ? nil : secretToSave,
                                        forwardWatchers: fwdWatch,
                                        forwardSentinel: fwdSent
                                    )
                                    if ok {
                                        successTrigger += 1
                                        webhookDisplayName = ""
                                        webhookUrl = "https://"
                                        webhookSecret = ""
                                        showWebhookForm = false
                                    }
                                }
                            } label: {
                                if viewModel.isBusyChannel {
                                    RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4.5)
                                        .frame(maxWidth: .infinity)
                                        .padding(.vertical, 4)
                                } else {
                                    Text(tr("Connecter le Webhook", "Connect Webhook"))
                                        .fontWeight(.semibold)
                                        .foregroundStyle(isWebhookDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
                                        .frame(maxWidth: .infinity)
                                }
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(RuzuTheme.jade)
                            .disabled(isWebhookDisabled)
                        }
                        .padding(.top, 6)
                    }
                    .font(.subheadline)
                } header: {
                    Text(tr("Canaux externes (Telegram, Webhook / WhatsApp)", "External Channels (Telegram, Webhook / WhatsApp)"))
                } footer: {
                    Text(tr(
                        "Pilote Ruzu et reçois tes alertes Sentinel & veille proactive sur Telegram ou ton bridge WhatsApp/Webhook.",
                        "Control Ruzu and receive your Sentinel approvals & proactive alerts on Telegram or your WhatsApp/Webhook bridge."
                    ))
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
                                    ? tr("Ton compte Google est déjà connecté. Active la synchronisation pour autoriser le remplissage automatique.", "Your Google account is already signed in. Turn on sync to allow autofill.")
                                    : tr("Permet à Ruzu de remplir tes mots de passe automatiquement, sans jamais les voir.", "Lets Ruzu autofill your passwords securely without ever seeing them.")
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

                // MARK: - Connected Browser Sites
                Section(tr("Sites connectés (Navigateur)", "Connected Sites (Browser)")) {
                    if viewModel.connectedSites.isEmpty {
                        Text(tr(
                            "Aucun site connecté pour le moment. Demande simplement à Ruzu de se connecter dans le fil.",
                            "No connected sites yet. Just ask Ruzu to sign in from the chat."
                        ))
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(viewModel.connectedSites) { site in
                            HStack {
                                Image(systemName: "checkmark.circle.fill").foregroundStyle(.green)
                                Text(site.domain)
                                Spacer()
                                Button(role: .destructive) {
                                    warningTrigger += 1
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
            .scrollContentBackground(.hidden)
            .sensoryFeedback(.selection, trigger: selectionTrigger)
            .sensoryFeedback(.success, trigger: successTrigger)
            .sensoryFeedback(.warning, trigger: warningTrigger)
            .task {
                await viewModel.refreshConnectors()
                await viewModel.refreshChannels()
                await viewModel.refreshGpmExtension()
                await viewModel.refreshConnections()
            }
    }

    @ViewBuilder
    private func externalChannelRow(_ channel: ExternalChannelView) -> some View {
        let isTelegram = channel.kind == "telegram"
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: isTelegram ? "paperplane.fill" : "arrow.triangle.branch")
                    .foregroundStyle(channel.enabled ? RuzuTheme.jade : RuzuTheme.textMuted)
                    .padding(.top, 2)

                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 6) {
                        Text(channel.displayName)
                            .font(.headline)
                            .lineLimit(1)
                        if isTelegram {
                            Text(channel.paired ? tr("Lié", "Linked") : tr("À appairer", "Pairing needed"))
                                .font(.caption2.weight(.semibold))
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .background(channel.paired ? RuzuTheme.positiveTint : RuzuTheme.amber.opacity(0.16))
                                .foregroundStyle(channel.paired ? RuzuTheme.jade : RuzuTheme.amber)
                                .clipShape(Capsule())
                        }
                    }

                    if isTelegram {
                        let handle = channel.botUsername.map { $0.hasPrefix("@") ? $0 : "@\($0)" } ?? tr("Bot Telegram", "Telegram Bot")
                        let ownerInfo: String = {
                            if channel.paired {
                                if let label = channel.pairedChatLabel, !label.isEmpty {
                                    return tr("Propriétaire : \(label)", "Owner: \(label)")
                                }
                                let n = max(1, channel.pairedChatsCount)
                                return tr("\(n) chat\(n > 1 ? "s" : "") lié\(n > 1 ? "s" : "")", "\(n) linked chat\(n == 1 ? "" : "s")")
                            }
                            return tr("En attente de /pair sur Telegram", "Waiting for /pair on Telegram")
                        }()
                        Text("\(handle) · \(ownerInfo)")
                            .font(.caption)
                            .foregroundStyle(channel.paired ? .green : .secondary)
                    } else if let url = channel.webhookUrl, !url.isEmpty {
                        Text(url)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }

                Spacer()

                Toggle("", isOn: Binding(
                    get: { channel.enabled },
                    set: { val in Task { await viewModel.updateChannel(id: channel.id, enabled: val) } }
                ))
                .labelsHidden()
            }

            if isTelegram, let code = channel.pairingCode, !code.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    Text(tr("Code d'appairage (10 min)", "Pairing code (10 min)"))
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(RuzuTheme.textMuted)
                    HStack {
                        Text(code)
                            .font(.system(.callout, design: .monospaced).weight(.bold))
                            .foregroundStyle(RuzuTheme.jade)
                            .textSelection(.enabled)
                        Spacer()
                        Button {
                            UIPasteboard.general.string = "/pair \(code)"
                            copiedLabel = tr("Commande /pair \(code) copiée", "Copied /pair \(code)")
                            copyTrigger += 1
                            successTrigger += 1
                        } label: {
                            Label {
                                Text(tr("Copier", "Copy"))
                            } icon: {
                                Image(systemName: "doc.on.doc")
                                    .ruzuBounce(value: copyTrigger)
                            }
                            .font(.caption2.weight(.semibold))
                        }
                        .buttonStyle(.bordered)
                        .tint(RuzuTheme.jade)

                        Button {
                            refreshTrigger += 1
                            selectionTrigger += 1
                            Task { await viewModel.regenerateTelegramPairingCode() }
                        } label: {
                            Image(systemName: "arrow.clockwise")
                                .font(.caption2.weight(.semibold))
                                .ruzuRotateOrBounce(value: refreshTrigger)
                        }
                        .buttonStyle(.bordered)
                        .disabled(viewModel.isBusyChannel)
                    }
                    Text(tr(
                        "Envoie /pair \(code) à ton bot sur Telegram. Les autres comptes sont ignorés.",
                        "Send /pair \(code) to your Telegram bot. Other accounts are ignored."
                    ))
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
                .padding(10)
                .background(RuzuTheme.elevated)
                .clipShape(RoundedRectangle(cornerRadius: 12))
            } else if isTelegram {
                Button {
                    Task { await viewModel.regenerateTelegramPairingCode() }
                } label: {
                    Label(tr("Générer un nouveau code d'appairage", "Generate a new pairing code"), systemImage: "key.radiowaves.forward")
                        .font(.caption)
                }
                .buttonStyle(.bordered)
                .disabled(viewModel.isBusyChannel)
            }

            if let err = channel.lastError, !err.isEmpty {
                Text(tr("Dernière erreur : \(err)", "Last error: \(err)"))
                    .font(.caption2)
                    .foregroundStyle(Color.red)
            }

            VStack(spacing: 6) {
                Toggle(tr("Relayer la veille proactive", "Forward proactive watchers"), isOn: Binding(
                    get: { channel.forwardWatchers },
                    set: { val in Task { await viewModel.updateChannel(id: channel.id, forwardWatchers: val) } }
                ))
                .font(.caption)

                Toggle(tr("Relayer les validations Sentinel", "Forward Sentinel approvals"), isOn: Binding(
                    get: { channel.forwardSentinel },
                    set: { val in Task { await viewModel.updateChannel(id: channel.id, forwardSentinel: val) } }
                ))
                .font(.caption)
            }

            HStack {
                if let inbound = channel.inboundPath, !inbound.isEmpty {
                    Text(inbound)
                        .font(.system(.caption2, design: .monospaced))
                        .foregroundStyle(.tertiary)
                        .lineLimit(1)
                }
                Spacer()
                Button(tr("Déconnecter", "Disconnect"), role: .destructive) {
                    Task { await viewModel.deleteChannel(id: channel.id) }
                }
                .buttonStyle(.borderless)
                .font(.caption)
            }
        }
        .padding(.vertical, 4)
    }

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

                DisclosureGroup(tr("Utiliser mon propre Client ID Google (avancé)", "Use my own Google Client ID (advanced)"), isExpanded: $showByoGoogle) {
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
