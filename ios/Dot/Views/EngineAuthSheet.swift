import SafariServices
import SwiftUI
import UIKit

private struct SafariAuthItem: Identifiable {
    let id: String
    let url: URL
}

/// Zero-friction Guided ACP Engine Sign-In sheet supporting Subscription OAuth
/// (natively on this iPhone via `SFSafariViewController` + strict loopback `LoopbackOAuthRelay`,
/// or in Ruzu's VM Secure Browser) and encrypted API Key fallback.
struct EngineAuthSheet: View {
    let engine: AcpEngineInfo
    @Bindable var viewModel: DotViewModel
    var onLaunchLiveBrowser: () -> Void

    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @AppStorage(RuzuAppearanceMode.storageKey) private var appearanceModeRaw = RuzuAppearanceMode.system.rawValue

    @State private var callbackInput = ""
    @State private var apiKeyInput = ""
    @State private var showApiKeySection = false
    @State private var selectionTrigger = 0
    @State private var successTrigger = 0
    @State private var warningTrigger = 0

    private var liveEngine: AcpEngineInfo {
        viewModel.engines.first(where: { $0.id == engine.id }) ?? engine
    }

    private var activeSession: EngineAuthStartResponse? {
        guard let session = viewModel.engineAuthSession,
              session.engineId == engine.id else {
            return nil
        }
        return session
    }

    private var oauthDisplayName: String {
        liveEngine.oauthLabel ?? liveEngine.name
    }

    private var browserAvailable: Bool {
        activeSession?.browserAvailable ?? (viewModel.health?.browserReady ?? true)
    }

    private var safariItemBinding: Binding<SafariAuthItem?> {
        Binding<SafariAuthItem?>(
            get: {
                guard let url = viewModel.safariAuthUrl else { return nil }
                return SafariAuthItem(id: url.absoluteString, url: url)
            },
            set: { next in
                if next == nil {
                    viewModel.handlePhoneOAuthSafariDismissed()
                }
            }
        )
    }

    var body: some View {
        NavigationStack {
            ZStack {
                RuzuAmbientCanvas()

                ScrollView {
                    VStack(alignment: .leading, spacing: 16) {
                        headerCard

                        if let err = viewModel.engineAuthError, !err.isEmpty {
                            errorBanner(err)
                        }

                        if liveEngine.supportsOAuth {
                            oauthSection
                        }

                        if let envKey = liveEngine.envKeyName, !envKey.isEmpty {
                            apiKeySection(envKey: envKey)
                        }

                        if liveEngine.hasCredentials {
                            disconnectSection
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 16)
                }
                .scrollDismissesKeyboard(.interactively)
            }
            .navigationTitle(tr("Connecter \(liveEngine.name)", "Connect \(liveEngine.name)"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(tr("Fermer", "Close")) {
                        viewModel.stopLoopbackRelay()
                        if !viewModel.isEngineAuthInLiveBrowser {
                            viewModel.cancelEngineOAuth(closeLiveBrowser: false)
                        }
                        viewModel.authSheetEngineId = nil
                        dismiss()
                    }
                    .accessibilityIdentifier("ruzu.engineAuth.closeButton")
                }
            }
            .sensoryFeedback(.selection, trigger: selectionTrigger)
            .sensoryFeedback(.success, trigger: successTrigger)
            .sensoryFeedback(.warning, trigger: warningTrigger)
            .sheet(item: safariItemBinding, onDismiss: {
                viewModel.handlePhoneOAuthSafariDismissed()
            }) { item in
                SafariAuthView(url: item.url) {
                    viewModel.handlePhoneOAuthSafariDismissed()
                }
                .ignoresSafeArea()
            }
            .onAppear {
                if !liveEngine.supportsOAuth {
                    showApiKeySection = true
                }
            }
            .onDisappear {
                if !viewModel.isEngineAuthInLiveBrowser {
                    viewModel.stopLoopbackRelay()
                }
            }
            .onChange(of: viewModel.engineAuthSuccessTrigger) { _, _ in
                if liveEngine.hasCredentials && viewModel.authSheetEngineId == nil {
                    successTrigger += 1
                    dismiss()
                }
            }
        }
        .preferredColorScheme(RuzuAppearanceMode(rawValue: appearanceModeRaw)?.colorScheme)
        .ruzuGlassSheet()
    }

    // MARK: - Subviews

    private var headerCard: some View {
        HStack(spacing: 14) {
            RuzuMascot(
                size: 58,
                state: liveEngine.hasCredentials ? .happy : (viewModel.isCompletingEngineAuth ? .thinking : .idle),
                showSealBackground: false
            )
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 8) {
                    Text(liveEngine.name)
                        .font(.headline)
                        .foregroundStyle(RuzuTheme.textHi)
                    if liveEngine.hasCredentials {
                        Text(liveEngine.credentialHint ?? tr("Connecté ✓", "Connected ✓"))
                            .font(.caption2.weight(.semibold))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(RuzuTheme.positiveTint)
                            .foregroundStyle(RuzuTheme.jade)
                            .clipShape(Capsule())
                    } else {
                        Text(tr("Connexion requise", "Sign-in required"))
                            .font(.caption2.weight(.semibold))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(RuzuTheme.accent.opacity(0.14))
                            .foregroundStyle(RuzuTheme.accent)
                            .clipShape(Capsule())
                    }
                }
                Text(tr(
                    "Tes identifiants restent chiffrés uniquement sur ton serveur privé, jamais partagés avec un cloud tiers.",
                    "Your credentials stay encrypted strictly on your private server, never shared with any third-party cloud."
                ))
                .font(.caption)
                .foregroundStyle(RuzuTheme.textMuted)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .ruzuGlassCard(.card, cornerRadius: 18)
    }

    private func errorBanner(_ message: String) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: "exclamationmark.triangle.fill")
                .font(.subheadline)
                .foregroundStyle(RuzuTheme.accent)
                .padding(.top, 1)
            Text(message)
                .font(.footnote)
                .foregroundStyle(RuzuTheme.textHi)
            Spacer(minLength: 0)
        }
        .padding(12)
        .ruzuGlassCard(.sentinelAccent, cornerRadius: 14)
    }

    private var oauthSection: some View {
        let isStartDisabled = viewModel.isStartingEngineAuth || viewModel.isCompletingEngineAuth || viewModel.isBusyEngine
        return VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 8) {
                Image(systemName: "person.badge.shield.checkmark.fill")
                    .font(.subheadline)
                    .foregroundStyle(RuzuTheme.jade)
                Text(tr("Se connecter avec \(oauthDisplayName)", "Sign in with \(oauthDisplayName)"))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(RuzuTheme.textHi)
            }

            Text(tr(
                "Utilise directement ton abonnement existant, sans clé API ni coût supplémentaire au jeton.",
                "Use your existing subscription directly with no API key or extra per-token markup."
            ))
            .font(.caption)
            .foregroundStyle(RuzuTheme.textMuted)

            Button {
                selectionTrigger += 1
                Task {
                    await viewModel.startPhoneOAuth(engineId: liveEngine.id)
                    if liveEngine.hasCredentials && viewModel.authSheetEngineId == nil {
                        successTrigger += 1
                        dismiss()
                    }
                }
            } label: {
                HStack(spacing: 8) {
                    if viewModel.isStartingEngineAuth || viewModel.isCompletingEngineAuth {
                        RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4)
                    } else {
                        Image(systemName: "safari")
                            .font(.subheadline.weight(.semibold))
                        Text(tr("Ouvrir sur cet iPhone", "Open on this iPhone"))
                            .font(.subheadline.weight(.semibold))
                    }
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 6)
                .foregroundStyle(isStartDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
            }
            .buttonStyle(.borderedProminent)
            .tint(RuzuTheme.jade)
            .disabled(isStartDisabled)
            .accessibilityIdentifier("ruzu.engineAuth.safariButton")

            if browserAvailable {
                Button {
                    selectionTrigger += 1
                    viewModel.stopLoopbackRelay()
                    Task {
                        let resp = await viewModel.startEngineOAuth(engineId: liveEngine.id, openInBrowser: true)
                        if let resp, resp.ok, resp.openedInBrowser {
                            onLaunchLiveBrowser()
                        } else if let resp, resp.ok, resp.status == "completed" {
                            successTrigger += 1
                            dismiss()
                        }
                    }
                } label: {
                    HStack(spacing: 8) {
                        Image(systemName: "globe")
                            .font(.subheadline.weight(.medium))
                        Text(tr("Navigateur sécurisé (VM)", "Secure Browser (VM)"))
                            .font(.subheadline.weight(.medium))
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 5)
                }
                .buttonStyle(.bordered)
                .tint(RuzuTheme.jade)
                .disabled(isStartDisabled)
                .accessibilityIdentifier("ruzu.engineAuth.autoBrowserButton")
            }

            if viewModel.isLoopbackRelayActive {
                HStack(spacing: 8) {
                    RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 3.5)
                    Text(tr(
                        "Capture automatique active — retour immédiat après connexion.",
                        "Auto-capture active — you'll return here automatically after sign-in."
                    ))
                    .font(.caption2)
                    .foregroundStyle(RuzuTheme.jade)
                }
            }

            if let session = activeSession, !session.openedInBrowser {
                DisclosureGroup(
                    tr("Saisie manuelle du lien de retour", "Paste callback URL manually"),
                    isExpanded: $viewModel.engineAuthShowManualFallback
                ) {
                    callbackPastePanel(session: session)
                        .padding(.top, 8)
                }
                .font(.caption.weight(.medium))
                .tint(RuzuTheme.textMuted)
            }
        }
        .padding(14)
        .ruzuGlassCard(.card, cornerRadius: 18)
    }

    private func callbackPastePanel(session: EngineAuthStartResponse) -> some View {
        let trimmed = callbackInput.trimmingCharacters(in: .whitespacesAndNewlines)
        let isConfirmDisabled = trimmed.isEmpty || viewModel.isCompletingEngineAuth || viewModel.isStartingEngineAuth

        return VStack(alignment: .leading, spacing: 10) {
            Text(
                session.instructions
                    ?? tr(
                        "Si la redirection automatique ne s'est pas déclenchée, colle l'URL de retour (http://localhost:1455/…) ci-dessous :",
                        "If auto-capture did not trigger, paste the callback URL (http://localhost:1455/…) below:"
                    )
            )
            .font(.caption)
            .foregroundStyle(RuzuTheme.textMuted)

            if let raw = session.authUrl, let url = URL(string: raw) {
                Button {
                    selectionTrigger += 1
                    viewModel.safariAuthUrl = url
                } label: {
                    Label(tr("Rouvrir la page de connexion", "Reopen sign-in page"), systemImage: "arrow.up.right.square")
                        .font(.caption.weight(.medium))
                }
                .tint(RuzuTheme.jade)
            }

            HStack(spacing: 8) {
                TextField(
                    tr("Colle l'URL de retour (http://localhost:1455/…)", "Paste callback URL (http://localhost:1455/…)"),
                    text: $callbackInput
                )
                .keyboardType(.URL)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .font(.footnote)
                .padding(10)
                .background(RuzuTheme.elevated)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                .accessibilityIdentifier("ruzu.engineAuth.callbackField")

                Button {
                    selectionTrigger += 1
                    if let pasted = UIPasteboard.general.string {
                        callbackInput = pasted.trimmingCharacters(in: .whitespacesAndNewlines)
                    }
                } label: {
                    Text(tr("Coller", "Paste"))
                        .font(.caption.weight(.semibold))
                }
                .buttonStyle(.bordered)
                .tint(RuzuTheme.textHi)
            }

            Button {
                selectionTrigger += 1
                Task {
                    let ok = await viewModel.completeEngineOAuth(engineId: liveEngine.id, callbackUrlOrCode: callbackInput)
                    if ok {
                        successTrigger += 1
                        callbackInput = ""
                        dismiss()
                    }
                }
            } label: {
                HStack(spacing: 8) {
                    if viewModel.isCompletingEngineAuth {
                        RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4)
                    } else {
                        Text(tr("Valider et activer", "Confirm & activate"))
                            .font(.subheadline.weight(.semibold))
                    }
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 5)
                .foregroundStyle(isConfirmDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
            }
            .buttonStyle(.borderedProminent)
            .tint(RuzuTheme.jade)
            .disabled(isConfirmDisabled)
            .accessibilityIdentifier("ruzu.engineAuth.confirmCallbackButton")
        }
    }

    private func apiKeySection(envKey: String) -> some View {
        let isExpanded = !liveEngine.supportsOAuth || showApiKeySection
        let trimmed = apiKeyInput.trimmingCharacters(in: .whitespacesAndNewlines)
        let isSaveDisabled = trimmed.isEmpty || viewModel.isBusyEngine || viewModel.isCompletingEngineAuth

        return VStack(alignment: .leading, spacing: 10) {
            if liveEngine.supportsOAuth {
                Button {
                    selectionTrigger += 1
                    withAnimation(RuzuMotion.resolve(RuzuMotion.spatialFast, reduceMotion: reduceMotion)) {
                        showApiKeySection.toggle()
                    }
                } label: {
                    HStack(spacing: 8) {
                        Image(systemName: "key.fill")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(RuzuTheme.textMuted)
                        Text(tr("Ou utiliser une clé API (\(envKey))", "Or use an API key (\(envKey))"))
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(RuzuTheme.textHi)
                        Spacer()
                        Image(systemName: "chevron.down")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(RuzuTheme.textMuted)
                            .rotationEffect(.degrees(isExpanded ? 180 : 0))
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            } else {
                HStack(spacing: 8) {
                    Image(systemName: "key.fill")
                        .font(.subheadline)
                        .foregroundStyle(RuzuTheme.jade)
                    Text(tr("Clé API (\(envKey))", "API Key (\(envKey))"))
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(RuzuTheme.textHi)
                }
            }

            if isExpanded {
                Text(tr("Variable d'environnement : \(envKey)", "Environment variable: \(envKey)"))
                    .font(.system(.caption2, design: .monospaced))
                    .foregroundStyle(RuzuTheme.textMuted)

                SecureField(tr("Colle ta clé \(envKey)", "Paste your \(envKey) key"), text: $apiKeyInput)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .padding(10)
                    .background(RuzuTheme.elevated)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .accessibilityIdentifier("ruzu.engineAuth.apiKeyField")

                Button {
                    let keyToSave = apiKeyInput
                    Task {
                        let ok = await viewModel.saveEngineCredentials(id: liveEngine.id, apiKey: keyToSave, activate: true)
                        if ok {
                            successTrigger += 1
                            apiKeyInput = ""
                            dismiss()
                        }
                    }
                } label: {
                    HStack(spacing: 8) {
                        if viewModel.isBusyEngine {
                            RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4)
                        } else {
                            Text(tr("Enregistrer et activer", "Save & activate"))
                                .font(.subheadline.weight(.semibold))
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 5)
                    .foregroundStyle(isSaveDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
                }
                .buttonStyle(.borderedProminent)
                .tint(RuzuTheme.jade)
                .disabled(isSaveDisabled)
                .accessibilityIdentifier("ruzu.engineAuth.saveApiKeyButton")
            }
        }
        .padding(14)
        .ruzuGlassCard(.card, cornerRadius: 18)
    }

    private var disconnectSection: some View {
        Button(role: .destructive) {
            warningTrigger += 1
            Task {
                await viewModel.deleteEngineCredentials(id: liveEngine.id)
                viewModel.authSheetEngineId = nil
                dismiss()
            }
        } label: {
            Label(tr("Supprimer les identifiants enregistrés", "Remove saved credentials"), systemImage: "trash")
                .font(.footnote.weight(.semibold))
                .frame(maxWidth: .infinity)
                .padding(.vertical, 6)
        }
        .buttonStyle(.bordered)
        .tint(RuzuTheme.accent)
        .disabled(viewModel.isBusyEngine)
    }
}

/// Thin `SFSafariViewController` bridge keeping the app active in foreground so `LoopbackOAuthRelay`
/// captures `http://localhost:<port>/auth/callback` seamlessly with full Apple/Google/Passkey support.
private struct SafariAuthView: UIViewControllerRepresentable {
    let url: URL
    let onDismiss: () -> Void

    func makeCoordinator() -> Coordinator {
        Coordinator(onDismiss: onDismiss)
    }

    func makeUIViewController(context: Context) -> SFSafariViewController {
        let config = SFSafariViewController.Configuration()
        config.entersReaderIfAvailable = false
        config.barCollapsingEnabled = false
        let controller = SFSafariViewController(url: url, configuration: config)
        controller.dismissButtonStyle = .cancel
        controller.delegate = context.coordinator
        return controller
    }

    func updateUIViewController(_ uiViewController: SFSafariViewController, context: Context) {}

    final class Coordinator: NSObject, SFSafariViewControllerDelegate {
        let onDismiss: () -> Void

        init(onDismiss: @escaping () -> Void) {
            self.onDismiss = onDismiss
        }

        func safariViewControllerDidFinish(_ controller: SFSafariViewController) {
            onDismiss()
        }
    }
}
