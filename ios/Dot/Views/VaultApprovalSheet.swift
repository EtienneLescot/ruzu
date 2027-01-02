import SwiftUI

struct VaultApprovalSheet: View {
    let approval: VaultApprovalRequest
    @Bindable var viewModel: DotViewModel
    var onApproved: () -> Void = {}

    @State private var username = ""
    @State private var password = ""
    @State private var otpCode = ""
    @State private var approveFeedbackTrigger = 0
    @State private var rejectFeedbackTrigger = 0
    @State private var submittingChoiceId: String?

    private var isSignup: Bool { approval.kind == "signup" }
    private var isChoice: Bool { approval.kind == "choice" || step == "choice" }
    private var step: String { viewModel.approvalStep }

    var body: some View {
        NavigationStack {
            ZStack {
                RuzuAmbientCanvas()

                Form {
                    Section {
                        HStack(spacing: 16) {
                            RuzuMascot(size: 56, state: .shield, showSealBackground: false)
                                .padding(8)
                            VStack(alignment: .leading, spacing: 3) {
                                Text(tr("Gardien Sentinel", "Sentinel Keeper"))
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(RuzuTheme.accent)
                                Text(subtitle)
                                    .font(.footnote)
                                    .foregroundStyle(RuzuTheme.textMuted)
                            }
                        }
                        .padding(.vertical, 4)

                        if let fb = viewModel.approvalFeedbackMessage {
                            HStack(spacing: 8) {
                                Image(systemName: "exclamationmark.triangle.fill")
                                    .font(.caption)
                                    .foregroundStyle(RuzuTheme.accent)
                                Text(fb)
                                    .font(.footnote)
                                    .foregroundStyle(RuzuTheme.accent)
                            }
                        }
                    }
                    .listRowBackground(RuzuTheme.card.opacity(0.86))

                if isChoice {
                    let previewFields = approval.previewFields ?? []
                    let allOptions = approval.choices ?? []
                    let primary = allOptions.filter { !($0.secondary ?? false) }
                    let primaryList = primary.isEmpty ? allOptions : primary
                    let secondaryList = primary.isEmpty ? [] : allOptions.filter { $0.secondary ?? false }

                    if !previewFields.isEmpty {
                        Section {
                            VStack(alignment: .leading, spacing: 10) {
                                HStack(spacing: 6) {
                                    Image(systemName: "lock.shield.fill")
                                        .font(.caption2.weight(.semibold))
                                        .ruzuBreatheOrPulse(isActive: true)
                                    Text(tr("Vérification Sentinel", "Sentinel Verification"))
                                        .font(.caption2.weight(.semibold))
                                }
                                .padding(.horizontal, 9)
                                .padding(.vertical, 4)
                                .background(RuzuTheme.accent.opacity(0.16), in: Capsule())
                                .foregroundStyle(RuzuTheme.accent)

                                ForEach(previewFields, id: \.self) { field in
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(field.label.uppercased())
                                            .font(.caption2.weight(.semibold))
                                            .foregroundStyle(RuzuTheme.textMuted)
                                        Text(field.value)
                                            .font(.subheadline)
                                            .foregroundStyle(RuzuTheme.textHi)
                                            .lineLimit(5)
                                    }
                                }
                            }
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .ruzuGlassCard(.sentinelAccent, cornerRadius: 14)
                            .listRowInsets(EdgeInsets(top: 6, leading: 6, bottom: 6, trailing: 6))
                            .listRowBackground(Color.clear)
                        }
                    }

                    Section {
                        ForEach(Array(primaryList.enumerated()), id: \.element.id) { idx, option in
                            choiceRow(option, highlighted: idx == 0)
                        }
                    }

                    if !secondaryList.isEmpty {
                        Section {
                            DisclosureGroup(approval.secondaryLabel ?? tr("Autres moyens de se connecter", "Other ways to sign in")) {
                                ForEach(secondaryList) { option in
                                    choiceRow(option, highlighted: false)
                                }
                            }
                        }
                    }
                } else if isSignup {
                    Section {
                        TextField(tr("Adresse email", "Email address"), text: $username)
                            .textContentType(.emailAddress)
                            .autocorrectionDisabled()
                            .textInputAutocapitalization(.never)
                    }
                } else if step == "2fa_code" {
                    Section {
                        TextField(tr("Code à \(approval.digits ?? 6) chiffres", "\(approval.digits ?? 6)-digit code"), text: $otpCode)
                            .textContentType(.oneTimeCode)
                            .keyboardType(.numberPad)
                    }
                } else if step == "2fa_push" {
                    Section {
                        VStack(alignment: .leading, spacing: 12) {
                            HStack(spacing: 6) {
                                Image(systemName: "lock.shield.fill")
                                    .font(.caption2.weight(.semibold))
                                    .ruzuBreatheOrPulse(isActive: true)
                                Text(tr("Vérification Sentinel", "Sentinel Verification"))
                                    .font(.caption2.weight(.semibold))
                            }
                            .padding(.horizontal, 9)
                            .padding(.vertical, 4)
                            .background(RuzuTheme.accent.opacity(0.16), in: Capsule())
                            .foregroundStyle(RuzuTheme.accent)

                            if let match = approval.matchCode, !match.isEmpty {
                                VStack(spacing: 4) {
                                    Text(tr("Nombre à sélectionner", "Number to select"))
                                        .font(.caption)
                                        .foregroundStyle(RuzuTheme.textMuted)
                                    Text(match)
                                        .font(.system(.largeTitle, design: .monospaced).bold())
                                        .foregroundStyle(RuzuTheme.jade)
                                        .contentTransition(.numericText())
                                }
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 4)
                            }

                            HStack(spacing: 14) {
                                RuzuSentinelPulse(size: 38, tint: RuzuTheme.accent)
                                Text(tr("Valide sur ton iPhone puis appuie sur « C'est validé ».", "Approve on your iPhone, then tap \"Approved\"."))
                                    .font(.subheadline)
                                    .foregroundStyle(RuzuTheme.textHi)
                            }
                        }
                        .padding(14)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .ruzuGlassCard(.sentinelAccent, cornerRadius: 16)
                        .listRowInsets(EdgeInsets(top: 6, leading: 6, bottom: 6, trailing: 6))
                        .listRowBackground(Color.clear)
                    }
                } else if step == "captcha" {
                    Section {
                        Button(tr("Ouvrir le navigateur pour débloquer", "Open browser to unblock")) {
                            Task { await viewModel.openBrowserFallbackForApproval(approval) }
                        }
                    }
                } else {
                    Section {
                        DomainAutofillWebView(
                            domain: approval.domain,
                            initialUsername: approval.suggestedEmail ?? "",
                            onCredentialsChanged: { u, p in
                                username = u
                                password = p
                            }
                        )
                    }
                }

                Section {
                    if isChoice {
                        EmptyView()
                    } else if isSignup {
                        let isDisabled = viewModel.isFulfillingApproval || username.isEmpty
                        Button {
                            approveFeedbackTrigger += 1
                            Task {
                                do {
                                    try await BiometricAuth.authenticate(reason: tr("Créer un compte sur \(approval.domain)", "Create an account on \(approval.domain)"))
                                    await viewModel.approveVaultWithGpm(approval, email: username)
                                    notifyIfApproved()
                                } catch {
                                    viewModel.approvalFeedbackMessage = error.localizedDescription
                                }
                            }
                        } label: {
                            HStack(spacing: 8) {
                                if viewModel.isFulfillingApproval {
                                    RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4.5)
                                } else {
                                    Label(tr("Créer le compte", "Create account"), systemImage: "faceid")
                                }
                            }
                            .foregroundStyle(isDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
                            .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(RuzuTheme.jade)
                        .disabled(isDisabled)
                    } else if step == "2fa_code" {
                        let isDisabled = viewModel.isFulfillingApproval || otpCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                        Button {
                            approveFeedbackTrigger += 1
                            Task {
                                await viewModel.submit2faCode(approval, code: otpCode)
                                notifyIfApproved()
                            }
                        } label: {
                            HStack(spacing: 8) {
                                if viewModel.isFulfillingApproval {
                                    RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4.5)
                                } else {
                                    Label(tr("Valider", "Verify"), systemImage: "checkmark.shield")
                                }
                            }
                            .foregroundStyle(isDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
                            .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(RuzuTheme.jade)
                        .disabled(isDisabled)
                    } else if step == "2fa_push" {
                        let isDisabled = viewModel.isFulfillingApproval
                        Button {
                            approveFeedbackTrigger += 1
                            Task {
                                await viewModel.confirmPushApproval(approval)
                                notifyIfApproved()
                            }
                        } label: {
                            HStack(spacing: 8) {
                                if viewModel.isFulfillingApproval {
                                    RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4.5)
                                } else {
                                    Label(tr("C'est validé", "Approved"), systemImage: "checkmark.circle.fill")
                                }
                            }
                            .foregroundStyle(isDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
                            .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(RuzuTheme.jade)
                        .disabled(isDisabled)
                    } else if step == "captcha" {
                        Button(tr("Prendre la main dans le navigateur", "Take control in the browser")) {
                            Task { await viewModel.openBrowserFallbackForApproval(approval) }
                        }
                        .frame(maxWidth: .infinity)
                    } else {
                        let isDisabled = viewModel.isFulfillingApproval || username.isEmpty || password.isEmpty
                        Button {
                            approveFeedbackTrigger += 1
                            Task {
                                do {
                                    try await BiometricAuth.authenticate(reason: tr("Connexion à \(approval.domain)", "Sign in to \(approval.domain)"))
                                    await viewModel.fulfillApprovalWithNativeAuth(approval, username: username, password: password)
                                    notifyIfApproved()
                                } catch {
                                    viewModel.approvalFeedbackMessage = error.localizedDescription
                                }
                            }
                        } label: {
                            HStack(spacing: 8) {
                                if viewModel.isFulfillingApproval {
                                    RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4.5)
                                } else {
                                    Label(tr("Se connecter", "Sign in"), systemImage: "faceid")
                                }
                            }
                            .foregroundStyle(isDisabled ? RuzuTheme.textMuted : RuzuTheme.onInk)
                            .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(RuzuTheme.jade)
                        .disabled(isDisabled)
                    }

                    if !isChoice || (approval.allowCancel ?? true) {
                        Button(tr("Annuler", "Cancel"), role: .destructive) {
                            rejectFeedbackTrigger += 1
                            Task { await viewModel.rejectVaultRequest(approval) }
                        }
                        .frame(maxWidth: .infinity)
                        .accessibilityIdentifier("ruzu.vault.cancelButton")
                    }
                }
                .listRowBackground(RuzuTheme.card.opacity(0.86))
                }
                .scrollContentBackground(.hidden)
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .interactiveDismissDisabled(true)
            .sensoryFeedback(.success, trigger: approveFeedbackTrigger)
            .sensoryFeedback(.warning, trigger: rejectFeedbackTrigger)
            .onAppear {
                username = approval.suggestedEmail ?? ""
            }
        }
        .ruzuGlassSheet()
    }

    private func choiceRow(_ option: VaultChoiceOption, highlighted: Bool) -> some View {
        Button {
            approveFeedbackTrigger += 1
            submittingChoiceId = option.id
            Task {
                await viewModel.submitChoice(approval, choiceId: option.id)
                submittingChoiceId = nil
                notifyIfApproved()
            }
        } label: {
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    if highlighted {
                        Text(tr("Recommandé", "Recommended"))
                            .font(.caption2.weight(.semibold))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 2)
                            .background(RuzuTheme.textHi)
                            .foregroundStyle(RuzuTheme.onInk)
                            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                    }
                    Text(option.label)
                        .font(.headline)
                        .foregroundStyle(RuzuTheme.textHi)
                    if let desc = option.description, !desc.isEmpty {
                        Text(desc)
                            .font(.caption)
                            .foregroundStyle(RuzuTheme.textMuted)
                    }
                }
                Spacer()
                if viewModel.isFulfillingApproval && submittingChoiceId == option.id {
                    RuzuInlineDots(tint: highlighted ? RuzuTheme.jade : RuzuTheme.textMuted, dotSize: 4)
                } else {
                    Image(systemName: "chevron.right")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(highlighted ? RuzuTheme.jade : .secondary)
                }
            }
            .padding(.vertical, 4)
        }
        .listRowBackground(highlighted ? RuzuTheme.jadeTint : RuzuTheme.card.opacity(0.86))
        .disabled(viewModel.isFulfillingApproval)
        .accessibilityIdentifier("ruzu.vault.choice.\(option.id)")
    }

    @MainActor
    private func notifyIfApproved() {
        if viewModel.activeVaultApproval == nil && viewModel.approvalFeedbackMessage == nil {
            onApproved()
        }
    }

    private var title: String {
        if isChoice { return approval.title ?? tr("Fais ton choix", "Make your choice") }
        if isSignup { return tr("Créer · \(approval.domain)", "Create · \(approval.domain)") }
        switch step {
        case "2fa_code": return tr("Code · \(approval.domain)", "Code · \(approval.domain)")
        case "2fa_push": return tr("Validation · \(approval.domain)", "Approval · \(approval.domain)")
        case "captcha": return tr("Vérification · \(approval.domain)", "Verification · \(approval.domain)")
        default: return tr("Connexion · \(approval.domain)", "Sign in · \(approval.domain)")
        }
    }

    private var subtitle: String {
        if isChoice {
            return viewModel.approvalPromptHint ?? approval.reason
        }
        if isSignup {
            return tr("Un mot de passe sécurisé sera créé et enregistré.", "A strong password will be created and saved.")
        }
        switch step {
        case "2fa_code":
            return viewModel.approvalPromptHint ?? tr("Saisis le code reçu par SMS, email ou Authenticator.", "Enter the code received by SMS, email, or Authenticator.")
        case "2fa_push":
            return viewModel.approvalPromptHint ?? tr("Approuve la notification sur ton iPhone — Ruzu attend en arrière-plan.", "Approve the notification on your iPhone — Ruzu is waiting in the background.")
        case "captcha":
            return viewModel.approvalPromptHint ?? tr("Un CAPTCHA requiert une action manuelle.", "A CAPTCHA requires manual action.")
        default:
            return tr("Tes mots de passe restent privés — Ruzu n'y a jamais accès.", "Your passwords stay private — Ruzu never has access to them.")
        }
    }
}
