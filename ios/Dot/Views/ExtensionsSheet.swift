import SwiftUI
import UIKit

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
            RemoteMcpPreset(id: "notion", name: "Notion", description: "Pages et bases de données.", defaultUrl: "https://mcp.notion.com/mcp", authHint: "Token d'intégration Notion"),
            RemoteMcpPreset(id: "github", name: "GitHub", description: "Dépôts, issues et PR.", defaultUrl: "https://api.githubcopilot.com/mcp/", authHint: "Personal Access Token GitHub"),
            RemoteMcpPreset(id: "linear", name: "Linear", description: "Issues et projets.", defaultUrl: "https://mcp.linear.app/mcp", authHint: "Clé API Linear"),
            RemoteMcpPreset(id: "slack", name: "Slack", description: "Canaux et messages.", defaultUrl: "https://mcp.slack.com/mcp", authHint: "Token Slack"),
            RemoteMcpPreset(id: "zapier", name: "Zapier", description: "Automatisations Zapier MCP.", defaultUrl: "https://mcp.zapier.com/api/mcp/mcp", authHint: "Clé Bearer MCP Zapier"),
            RemoteMcpPreset(id: "custom", name: "Personnalisé", description: "Serveur MCP Streamable HTTP.", defaultUrl: "https://", authHint: "Bearer token optionnel")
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
                    if nativeConnectors.isEmpty {
                        Text("Chargement des connecteurs de ta VM…")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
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
                    Text("Connecteurs natifs (API)")
                } footer: {
                    Text("Partagés avec tous les agents ACP (AGY, Claude, Codex, OpenCode). Les jetons restent chiffrés sur ta VM.")
                }

                // MARK: - Remote MCP Servers
                Section {
                    ForEach(remoteMcpConnectors) { connector in
                        remoteMcpConnectorRow(connector)
                    }

                    DisclosureGroup("+ Connecter un serveur MCP", isExpanded: $showRemoteMcpForm) {
                        VStack(alignment: .leading, spacing: 10) {
                            Picker("Catalogue", selection: $selectedMcpPresetId) {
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

                            TextField("Nom du serveur (ex: Notion)", text: $remoteMcpName)
                            TextField("URL HTTPS du serveur MCP", text: $remoteMcpUrl)
                                .keyboardType(.URL)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                            SecureField(selectedMcpPreset?.authHint ?? "Jeton Bearer (optionnel)", text: $remoteMcpToken)

                            Picker("Autonomie Sentinel", selection: $remoteMcpAutonomy) {
                                Text("Lecture seule").tag("readonly")
                                Text("Valider écriture").tag("ask_before_write")
                                Text("Autonome").tag("autonomous")
                            }
                            .pickerStyle(.segmented)

                            if selectedMcpPreset?.supportsOAuth != false {
                                Button {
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
                                    Text("Connexion OAuth 2.1 (1-clic)")
                                        .fontWeight(.semibold)
                                        .foregroundStyle(RuzuTheme.onInk)
                                        .frame(maxWidth: .infinity)
                                }
                                .buttonStyle(.borderedProminent)
                                .tint(RuzuTheme.textHi)
                                .disabled(
                                    viewModel.isBusyConnector ||
                                    remoteMcpName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                                    !isValidRemoteMcpUrl(remoteMcpUrl)
                                )
                            }

                            Button {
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
                                        remoteMcpToken = ""
                                        showRemoteMcpForm = false
                                    }
                                }
                            } label: {
                                if viewModel.isBusyConnector {
                                    ProgressView().frame(maxWidth: .infinity)
                                } else {
                                    Text("Connecter le serveur MCP")
                                        .fontWeight(.semibold)
                                        .foregroundStyle(RuzuTheme.onInk)
                                        .frame(maxWidth: .infinity)
                                }
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(RuzuTheme.jade)
                            .disabled(
                                viewModel.isBusyConnector ||
                                remoteMcpName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                                !isValidRemoteMcpUrl(remoteMcpUrl)
                            )
                        }
                        .padding(.top, 6)
                    }
                    .font(.subheadline)
                } header: {
                    Text("Serveurs MCP distants")
                } footer: {
                    Text("Notion, Linear, Figma, GitHub, Slack, Canva, Stripe, Vercel, Supabase, Cloudflare ou tout serveur MCP HTTPS — partagés sur tous tes moteurs ACP.")
                }

                if let gateway = viewModel.gatewayOverview {
                    Section {
                        ForEach(gateway.bridgedStdio) { bridged in
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(bridged.name)
                                        .font(.subheadline.weight(.medium))
                                    Text("Source : \(bridged.sourceEngine) · partagé sur tous les agents")
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                Button("Retirer", role: .destructive) {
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
                                    Text(eng.active ? "Actif" : (eng.installed ? "Prêt (Multi-ACP)" : "Config"))
                                        .font(.caption2.weight(.semibold))
                                        .foregroundStyle(eng.active ? RuzuTheme.jade : .secondary)
                                }
                                if !eng.plugins.isEmpty {
                                    Text("Plugins : \(eng.plugins.map(\.name).joined(separator: ", "))")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                                ForEach(eng.mcpServers) { mcp in
                                    HStack {
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(mcp.name)
                                                .font(.caption.weight(.medium))
                                            Text(mcp.transport == "http" ? (mcp.url ?? "HTTP") : "Local (\(mcp.command ?? "stdio"))")
                                                .font(.caption2)
                                                .foregroundStyle(.secondary)
                                                .lineLimit(1)
                                        }
                                        Spacer()
                                        if mcp.alreadyShared {
                                            Text("Partagé ✓")
                                                .font(.caption2.weight(.semibold))
                                                .foregroundStyle(RuzuTheme.jade)
                                        } else {
                                            Button("Partager") {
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
                        Text("Passerelle ACP & Plugins moteurs")
                    } footer: {
                        Text("Partage tes connecteurs entre AGY, Claude, Codex et OpenCode · Routage Multi-ACP actif.")
                    }
                }

                // MARK: - Omnichannel External Channels (Telegram, Webhook / WhatsApp)
                Section {
                    if let signingSecret = viewModel.lastWebhookSigningSecret, !signingSecret.isEmpty {
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Label("Secret HMAC-SHA256 généré", systemImage: "key.fill")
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
                                Text("Endpoint entrant : \(inbound)")
                                    .font(.system(.caption2, design: .monospaced))
                                    .foregroundStyle(.secondary)
                                    .textSelection(.enabled)
                            }
                            Button {
                                UIPasteboard.general.string = signingSecret
                                copiedLabel = "Secret HMAC copié"
                            } label: {
                                Label("Copier le secret HMAC", systemImage: "doc.on.doc")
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
                            ? "Reconfigurer le bot Telegram"
                            : "+ Connecter un bot Telegram",
                        isExpanded: $showTelegramForm
                    ) {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("Crée un bot sur @BotFather puis colle son token. Aucun port ouvert requis (long-polling sortant + code Zero-Trust RUZU-XXXXXX).")
                                .font(.caption2)
                                .foregroundStyle(.secondary)

                            SecureField("Token BotFather (ex: 123456:ABC…)", text: $telegramBotToken)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                            TextField("Nom affiché (optionnel)", text: $telegramDisplayName)

                            Toggle("Relayer la veille proactive", isOn: $telegramForwardWatchers)
                                .font(.caption)
                            Toggle("Relayer les validations Sentinel", isOn: $telegramForwardSentinel)
                                .font(.caption)

                            Button {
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
                                        telegramBotToken = ""
                                        telegramDisplayName = ""
                                        showTelegramForm = false
                                    }
                                }
                            } label: {
                                if viewModel.isBusyChannel {
                                    ProgressView().frame(maxWidth: .infinity)
                                } else {
                                    Text("Connecter Telegram & Générer code")
                                        .fontWeight(.semibold)
                                        .foregroundStyle(RuzuTheme.onInk)
                                        .frame(maxWidth: .infinity)
                                }
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(RuzuTheme.jade)
                            .disabled(
                                viewModel.isBusyChannel ||
                                    telegramBotToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                            )
                        }
                        .padding(.top, 6)
                    }
                    .font(.subheadline)

                    DisclosureGroup("+ Ajouter un Webhook / Bridge WhatsApp", isExpanded: $showWebhookForm) {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("Connecte n8n, Make, Zapier ou un bridge WhatsApp en HTTPS. Signé par HMAC-SHA256 et protégé anti-SSRF.")
                                .font(.caption2)
                                .foregroundStyle(.secondary)

                            TextField("Nom du canal (ex: WhatsApp / n8n)", text: $webhookDisplayName)
                            TextField("URL Webhook HTTPS", text: $webhookUrl)
                                .keyboardType(.URL)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                            SecureField("Secret HMAC (optionnel, généré auto)", text: $webhookSecret)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)

                            Toggle("Relayer la veille proactive", isOn: $webhookForwardWatchers)
                                .font(.caption)
                            Toggle("Relayer les validations Sentinel", isOn: $webhookForwardSentinel)
                                .font(.caption)

                            Button {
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
                                        webhookDisplayName = ""
                                        webhookUrl = "https://"
                                        webhookSecret = ""
                                        showWebhookForm = false
                                    }
                                }
                            } label: {
                                if viewModel.isBusyChannel {
                                    ProgressView().frame(maxWidth: .infinity)
                                } else {
                                    Text("Connecter le Webhook")
                                        .fontWeight(.semibold)
                                        .foregroundStyle(RuzuTheme.onInk)
                                        .frame(maxWidth: .infinity)
                                }
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(RuzuTheme.jade)
                            .disabled(
                                viewModel.isBusyChannel ||
                                    webhookDisplayName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                                    !isValidRemoteMcpUrl(webhookUrl)
                            )
                        }
                        .padding(.top, 6)
                    }
                    .font(.subheadline)
                } header: {
                    Text("Canaux externes (Telegram, Webhook / WhatsApp)")
                } footer: {
                    Text("Pilote Ruzu et reçois tes alertes Sentinel & veille proactive sur Telegram ou ton bridge WhatsApp/Webhook (appairage Zero-Trust + signatures HMAC-SHA256).")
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
                await viewModel.refreshChannels()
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
                            Text(channel.paired ? "Lié" : "À appairer")
                                .font(.caption2.weight(.semibold))
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .background(channel.paired ? RuzuTheme.positiveTint : RuzuTheme.amber.opacity(0.16))
                                .foregroundStyle(channel.paired ? RuzuTheme.jade : RuzuTheme.amber)
                                .clipShape(Capsule())
                        }
                    }

                    if isTelegram {
                        let handle = channel.botUsername.map { $0.hasPrefix("@") ? $0 : "@\($0)" } ?? "Bot Telegram"
                        let ownerInfo: String = {
                            if channel.paired {
                                if let label = channel.pairedChatLabel, !label.isEmpty {
                                    return "Propriétaire : \(label)"
                                }
                                let n = max(1, channel.pairedChatsCount)
                                return "\(n) chat\(n > 1 ? "s" : "") lié\(n > 1 ? "s" : "")"
                            }
                            return "En attente de /pair sur Telegram"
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
                    Text("Code d'appairage Zero-Trust (10 min)")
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
                            copiedLabel = "Commande /pair \(code) copiée"
                        } label: {
                            Label("Copier", systemImage: "doc.on.doc")
                                .font(.caption2.weight(.semibold))
                        }
                        .buttonStyle(.bordered)
                        .tint(RuzuTheme.jade)

                        Button {
                            Task { await viewModel.regenerateTelegramPairingCode() }
                        } label: {
                            Image(systemName: "arrow.clockwise")
                                .font(.caption2.weight(.semibold))
                        }
                        .buttonStyle(.bordered)
                        .disabled(viewModel.isBusyChannel)
                    }
                    Text("Envoie `/pair \(code)` à ton bot sur Telegram. Les autres comptes sont ignorés.")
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
                    Label("Générer un nouveau code d'appairage", systemImage: "key.radiowaves.forward")
                        .font(.caption)
                }
                .buttonStyle(.bordered)
                .disabled(viewModel.isBusyChannel)
            }

            if let err = channel.lastError, !err.isEmpty {
                Text("Dernière erreur : \(err)")
                    .font(.caption2)
                    .foregroundStyle(Color.red)
            }

            VStack(spacing: 6) {
                Toggle("Relayer la veille proactive", isOn: Binding(
                    get: { channel.forwardWatchers },
                    set: { val in Task { await viewModel.updateChannel(id: channel.id, forwardWatchers: val) } }
                ))
                .font(.caption)

                Toggle("Relayer les validations Sentinel", isOn: Binding(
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
                Button("Déconnecter", role: .destructive) {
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
                .buttonStyle(.borderless)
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
                .buttonStyle(.borderless)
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
    private func remoteMcpConnectorRow(_ connector: ConnectorView) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Image(systemName: "network")
                    .foregroundStyle(connector.enabled ? RuzuTheme.jade : RuzuTheme.textMuted)
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text(connector.displayName).font(.headline)
                        Text("\(connector.toolsCount) outil\(connector.toolsCount > 1 ? "s" : "")")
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
                    Task { await viewModel.refreshRemoteMcpConnector(id: connector.id) }
                } label: {
                    Label("Actualiser outils", systemImage: "arrow.clockwise")
                }
                .buttonStyle(.bordered)
                .disabled(viewModel.isBusyConnector)

                Spacer()

                Button("Déconnecter", role: .destructive) {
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
