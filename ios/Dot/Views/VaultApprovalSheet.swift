import SwiftUI

struct VaultApprovalSheet: View {
    let approval: VaultApprovalRequest
    @Bindable var viewModel: DotViewModel

    @State private var username = ""
    @State private var password = ""
    @State private var otpCode = ""

    private var isSignup: Bool { approval.kind == "signup" }
    private var isChoice: Bool { approval.kind == "choice" || step == "choice" }
    private var step: String { viewModel.approvalStep }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text(subtitle)
                        .font(.footnote)
                        .foregroundStyle(.secondary)

                    if let fb = viewModel.approvalFeedbackMessage {
                        Text(fb).font(.footnote).foregroundStyle(.orange)
                    }
                }

                if isChoice {
                    let previewFields = approval.previewFields ?? []
                    let allOptions = approval.choices ?? []
                    let primary = allOptions.filter { !($0.secondary ?? false) }
                    let primaryList = primary.isEmpty ? allOptions : primary
                    let secondaryList = primary.isEmpty ? [] : allOptions.filter { $0.secondary ?? false }

                    if !previewFields.isEmpty {
                        Section {
                            VStack(alignment: .leading, spacing: 8) {
                                Text(tr("Vérification Sentinel", "Sentinel Verification"))
                                    .font(.caption2.weight(.semibold))
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 3)
                                    .background(RuzuTheme.accent.opacity(0.16))
                                    .foregroundStyle(RuzuTheme.accent)
                                    .clipShape(RoundedRectangle(cornerRadius: 6))

                                ForEach(previewFields, id: \.self) { field in
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(field.label.uppercased())
                                            .font(.caption2.weight(.semibold))
                                            .foregroundStyle(.secondary)
                                        Text(field.value)
                                            .font(.subheadline)
                                            .foregroundStyle(RuzuTheme.textHi)
                                            .lineLimit(5)
                                    }
                                }
                            }
                            .padding(.vertical, 4)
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
                        if let match = approval.matchCode, !match.isEmpty {
                            VStack(spacing: 4) {
                                Text(tr("Nombre à sélectionner", "Number to select"))
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                Text(match)
                                    .font(.system(.largeTitle, design: .monospaced).bold())
                                    .foregroundStyle(RuzuTheme.jade)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                        }
                        HStack(spacing: 12) {
                            ProgressView()
                            Text(tr("Valide sur ton iPhone puis appuie sur « C'est validé ».", "Approve on your iPhone, then tap \"Approved\".")).font(.subheadline)
                        }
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
                        Button {
                            Task {
                                do {
                                    try await BiometricAuth.authenticate(reason: tr("Créer un compte sur \(approval.domain)", "Create an account on \(approval.domain)"))
                                    await viewModel.approveVaultWithGpm(approval, email: username)
                                } catch {
                                    viewModel.approvalFeedbackMessage = error.localizedDescription
                                }
                            }
                        } label: {
                            Label(tr("Créer le compte", "Create account"), systemImage: "faceid").frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(.green)
                        .disabled(viewModel.isFulfillingApproval || username.isEmpty)
                    } else if step == "2fa_code" {
                        Button {
                            Task { await viewModel.submit2faCode(approval, code: otpCode) }
                        } label: {
                            Label(tr("Valider", "Verify"), systemImage: "checkmark.shield").frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(.green)
                        .disabled(viewModel.isFulfillingApproval || otpCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    } else if step == "2fa_push" {
                        Button {
                            Task { await viewModel.confirmPushApproval(approval) }
                        } label: {
                            Label(tr("C'est validé", "Approved"), systemImage: "checkmark.circle.fill").frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(.green)
                        .disabled(viewModel.isFulfillingApproval)
                    } else if step == "captcha" {
                        Button(tr("Prendre la main dans le navigateur", "Take control in the browser")) {
                            Task { await viewModel.openBrowserFallbackForApproval(approval) }
                        }
                        .frame(maxWidth: .infinity)
                    } else {
                        Button {
                            Task {
                                do {
                                    try await BiometricAuth.authenticate(reason: tr("Connexion à \(approval.domain)", "Sign in to \(approval.domain)"))
                                    await viewModel.fulfillApprovalWithNativeAuth(approval, username: username, password: password)
                                } catch {
                                    viewModel.approvalFeedbackMessage = error.localizedDescription
                                }
                            }
                        } label: {
                            Label(tr("Se connecter", "Sign in"), systemImage: "faceid")
                                .foregroundStyle(RuzuTheme.onInk)
                                .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(RuzuTheme.jade)
                        .disabled(viewModel.isFulfillingApproval || username.isEmpty || password.isEmpty)
                    }

                    if !isChoice || (approval.allowCancel ?? true) {
                        Button(tr("Annuler", "Cancel"), role: .destructive) {
                            Task { await viewModel.rejectVaultRequest(approval) }
                        }
                        .frame(maxWidth: .infinity)
                    }
                }
            }
            .navigationTitle(title)
            .interactiveDismissDisabled(true)
            .onAppear {
                username = approval.suggestedEmail ?? ""
            }
        }
    }

    private func choiceRow(_ option: VaultChoiceOption, highlighted: Bool) -> some View {
        Button {
            Task { await viewModel.submitChoice(approval, choiceId: option.id) }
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
                            .clipShape(RoundedRectangle(cornerRadius: 6))
                    }
                    Text(option.label)
                        .font(.headline)
                        .foregroundStyle(.primary)
                    if let desc = option.description, !desc.isEmpty {
                        Text(desc)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
                Spacer()
                Image(systemName: "chevron.right")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(highlighted ? RuzuTheme.jade : .secondary)
            }
            .padding(.vertical, 4)
        }
        .listRowBackground(highlighted ? RuzuTheme.jadeTint : nil)
        .disabled(viewModel.isFulfillingApproval)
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
