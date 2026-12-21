import SwiftUI

struct OnboardingView: View {
    @Bindable var viewModel: DotViewModel
    @State private var showManualForm = false
    @State private var urlInput = ""
    @State private var tokenInput = ""

    var body: some View {
        ZStack {
            RuzuTheme.bg.ignoresSafeArea()

            ScrollView {
                VStack(spacing: 24) {
                    Spacer(minLength: 28)

                    VStack(spacing: 12) {
                        RuzuOrb(size: 76, thinking: viewModel.isPairing)

                        Text("ruzu")
                            .font(.title.weight(.semibold))
                            .tracking(-0.5)
                            .foregroundStyle(RuzuTheme.textHi)

                        Text(tr("Connecte ton Ruzu", "Connect your Ruzu"))
                            .font(.title2.weight(.semibold))
                            .foregroundStyle(RuzuTheme.textHi)
                            .padding(.top, 4)

                        Text(tr(
                            "Ton gardien IA dans ta maison numérique privée.\nScanne le QR code affiché à la fin de ton installation.",
                            "Your AI Keeper in your private digital home.\nScan the QR code shown at the end of your setup."
                        ))
                            .font(.subheadline)
                            .foregroundStyle(RuzuTheme.textMuted)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 16)
                    }

                    if let status = viewModel.onboardingStatus, !status.isEmpty {
                        let isErr = status.hasPrefix("Échec")
                            || status.hasPrefix("QR")
                            || status.hasPrefix("URL")
                            || status.hasPrefix("Failed")
                            || status.hasPrefix("Pairing failed")
                            || status.hasPrefix("Unrecognized")
                            || status.hasPrefix("Invalid")
                            || status.hasPrefix("Server URL")
                        Text(status)
                            .font(.footnote)
                            .foregroundStyle(isErr ? Color.red : RuzuTheme.celadon)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(12)
                            .background(RuzuTheme.card)
                            .clipShape(RoundedRectangle(cornerRadius: 14))
                            .overlay(
                                RoundedRectangle(cornerRadius: 14)
                                    .stroke((isErr ? Color.red : RuzuTheme.jade).opacity(0.5), lineWidth: 1)
                            )
                    }

                    if showManualForm {
                        VStack(alignment: .leading, spacing: 10) {
                            Text(tr("Adresse de ton serveur privé ou lien ruzu://pair", "Your private server URL or ruzu://pair link"))
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(RuzuTheme.textHi)

                            TextField("https://203-0-113-42.sslip.io", text: $urlInput)
                                .keyboardType(.URL)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                                .padding(12)
                                .background(RuzuTheme.elevated)
                                .clipShape(RoundedRectangle(cornerRadius: 12))
                                .foregroundStyle(RuzuTheme.textHi)

                            if !urlInput.trimmingCharacters(in: .whitespacesAndNewlines).lowercased().hasPrefix("ruzu://")
                                && PairingUriParser.parse(urlInput) == nil {
                                SecureField(tr("Jeton d'accès (optionnel sur Tailscale)", "Access token (optional on Tailscale)"), text: $tokenInput)
                                    .padding(12)
                                    .background(RuzuTheme.elevated)
                                    .clipShape(RoundedRectangle(cornerRadius: 12))
                                    .foregroundStyle(RuzuTheme.textHi)
                            }

                            Button {
                                Task { await viewModel.connectManualVm(urlOrPairUri: urlInput, authToken: tokenInput) }
                            } label: {
                                HStack {
                                    if viewModel.isPairing { ProgressView().tint(RuzuTheme.shell) }
                                    Text(tr("Connecter mon serveur privé", "Connect my private server")).fontWeight(.semibold)
                                }
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                                .background(RuzuTheme.textHi)
                                .foregroundStyle(RuzuTheme.shell)
                                .clipShape(RoundedRectangle(cornerRadius: 14))
                            }
                            .disabled(viewModel.isPairing || urlInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                        }
                        .padding(16)
                        .background(RuzuTheme.card)
                        .clipShape(RoundedRectangle(cornerRadius: 18))
                        .overlay(RoundedRectangle(cornerRadius: 18).stroke(RuzuTheme.lineStrong, lineWidth: 1))
                    }

                    VStack(spacing: 12) {
                        Button {
                            viewModel.isQrScannerOpen = true
                        } label: {
                            Label(
                                viewModel.isPairing ? tr("Couplage en cours…", "Pairing…") : tr("Scanner le QR code", "Scan QR code"),
                                systemImage: "qrcode.viewfinder"
                            )
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 15)
                            .background(RuzuTheme.textHi)
                            .foregroundStyle(RuzuTheme.onInk)
                            .clipShape(RoundedRectangle(cornerRadius: 16))
                        }
                        .disabled(viewModel.isPairing)

                        Button {
                            withAnimation(.easeInOut(duration: 0.2)) {
                                showManualForm.toggle()
                            }
                        } label: {
                            Text(showManualForm ? tr("Masquer la saisie manuelle", "Hide manual entry") : tr("Entrer l'adresse de mon serveur", "Enter my server URL"))
                                .font(.subheadline.weight(.medium))
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 14)
                                .background(RuzuTheme.card)
                                .foregroundStyle(RuzuTheme.text)
                                .clipShape(RoundedRectangle(cornerRadius: 16))
                                .overlay(RoundedRectangle(cornerRadius: 16).stroke(RuzuTheme.lineStrong, lineWidth: 1))
                        }
                        .disabled(viewModel.isPairing)

                        Button {
                            viewModel.enterDemoMode()
                        } label: {
                            Text(tr("Essayer la démo", "Try the demo"))
                                .font(.footnote)
                                .foregroundStyle(RuzuTheme.textMuted)
                                .padding(.top, 4)
                        }
                        .disabled(viewModel.isPairing)
                    }
                    .padding(.top, 8)
                }
                .padding(.horizontal, 24)
                .padding(.bottom, 32)
            }
        }
        .onAppear {
            if urlInput.isEmpty {
                urlInput = viewModel.config.serverUrl
            }
        }
        .sheet(isPresented: $viewModel.isQrScannerOpen) {
            QrScannerSheet { code in
                Task { await viewModel.pairFromQrPayload(code) }
            }
        }
    }
}
