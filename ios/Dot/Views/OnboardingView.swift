import SwiftUI

struct OnboardingView: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var showManualForm = false
    @State private var urlInput = ""
    @State private var tokenInput = ""
    @State private var hasAppeared = false
    @State private var qrTapTrigger = 0
    @State private var secondaryTapTrigger = 0

    var body: some View {
        ZStack {
            RuzuAmbientCanvas()

            ScrollView {
                VStack(spacing: 24) {
                    Spacer(minLength: 32)

                    VStack(spacing: 12) {
                        ZStack {
                            Circle()
                                .fill(RuzuTheme.seal.opacity(0.11))
                                .frame(width: 124, height: 124)
                                .blur(radius: 20)
                            RuzuMascot(
                                size: 88,
                                state: viewModel.isPairing ? .thinking : .idle,
                                showSealBackground: false,
                                interactive: true
                            )
                            .shadow(color: RuzuTheme.seal.opacity(0.20), radius: 16, x: 0, y: 6)
                        }
                        .padding(.bottom, 4)

                        Text("ruzu")
                            .font(.title.weight(.semibold))
                            .tracking(-0.5)
                            .foregroundStyle(RuzuTheme.textHi)

                        Text(tr("Connecte ton Ruzu", "Connect your Ruzu"))
                            .font(.title2.weight(.semibold))
                            .foregroundStyle(RuzuTheme.textHi)
                            .padding(.top, 2)
                            .accessibilityIdentifier("ruzu.onboarding.title")

                        Text(tr(
                            "Ton gardien IA dans ta maison numérique privée.\nScanne le QR code affiché à la fin de ton installation.",
                            "Your AI Keeper in your private digital home.\nScan the QR code shown at the end of your setup."
                        ))
                            .font(.subheadline)
                            .foregroundStyle(RuzuTheme.textMuted)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 16)
                    }
                    .opacity(hasAppeared ? 1 : 0)
                    .offset(y: (hasAppeared || reduceMotion) ? 0 : 12)

                    if let status = viewModel.onboardingStatus, !status.isEmpty {
                        let isErr = status.hasPrefix("Échec")
                            || status.hasPrefix("QR")
                            || status.hasPrefix("URL")
                            || status.hasPrefix("Failed")
                            || status.hasPrefix("Pairing failed")
                            || status.hasPrefix("Unrecognized")
                            || status.hasPrefix("Invalid")
                            || status.hasPrefix("Server URL")
                        HStack(spacing: 10) {
                            Image(systemName: isErr ? "exclamationmark.triangle.fill" : "checkmark.circle.fill")
                                .font(.subheadline)
                                .foregroundStyle(isErr ? RuzuTheme.accent : RuzuTheme.jade)
                            Text(status)
                                .font(.footnote)
                                .foregroundStyle(isErr ? RuzuTheme.accent : RuzuTheme.textHi)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .padding(14)
                        .ruzuGlassCard(isErr ? .sentinelAccent : .card, cornerRadius: 16)
                        .transition(RuzuMotion.insertionTransition(reduceMotion: reduceMotion))
                    }

                    if showManualForm {
                        VStack(alignment: .leading, spacing: 12) {
                            Text(tr("Adresse de ton serveur privé ou lien ruzu://pair", "Your private server URL or ruzu://pair link"))
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(RuzuTheme.textHi)

                            TextField("https://203-0-113-42.sslip.io", text: $urlInput)
                                .keyboardType(.URL)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                                .padding(12)
                                .background(RuzuTheme.elevated.opacity(0.72), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                                        .strokeBorder(RuzuTheme.line, lineWidth: 0.8)
                                )
                                .foregroundStyle(RuzuTheme.textHi)
                                .accessibilityIdentifier("ruzu.onboarding.urlField")

                            if !urlInput.trimmingCharacters(in: .whitespacesAndNewlines).lowercased().hasPrefix("ruzu://")
                                && PairingUriParser.parse(urlInput) == nil {
                                SecureField(tr("Jeton d'accès (optionnel sur Tailscale)", "Access token (optional on Tailscale)"), text: $tokenInput)
                                    .padding(12)
                                    .background(RuzuTheme.elevated.opacity(0.72), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                                            .strokeBorder(RuzuTheme.line, lineWidth: 0.8)
                                    )
                                    .foregroundStyle(RuzuTheme.textHi)
                            }

                            Button {
                                qrTapTrigger += 1
                                Task { await viewModel.connectManualVm(urlOrPairUri: urlInput, authToken: tokenInput) }
                            } label: {
                                HStack(spacing: 10) {
                                    if viewModel.isPairing {
                                        RuzuInlineDots(tint: RuzuTheme.onInk, dotSize: 4.5)
                                    }
                                    Text(tr("Connecter mon serveur privé", "Connect my private server"))
                                        .fontWeight(.semibold)
                                }
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 13)
                                .background(RuzuTheme.textHi, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                                .foregroundStyle(RuzuTheme.onInk)
                            }
                            .buttonStyle(RuzuSpringButtonStyle())
                            .disabled(viewModel.isPairing || urlInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                        }
                        .padding(18)
                        .ruzuGlassCard(.card, cornerRadius: 22)
                        .transition(
                            reduceMotion
                                ? .opacity
                                : .opacity.combined(with: .scale(scale: 0.97, anchor: .top))
                        )
                    }

                    VStack(spacing: 12) {
                        Button {
                            qrTapTrigger += 1
                            viewModel.isQrScannerOpen = true
                        } label: {
                            HStack(spacing: 8) {
                                if viewModel.isPairing {
                                    RuzuInlineDots(tint: RuzuTheme.onInk, dotSize: 4.5)
                                } else {
                                    Image(systemName: "qrcode.viewfinder")
                                        .ruzuBounce(value: qrTapTrigger)
                                }
                                Text(viewModel.isPairing ? tr("Couplage en cours…", "Pairing…") : tr("Scanner le QR code", "Scan QR code"))
                            }
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 15)
                            .background(RuzuTheme.textHi, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                            .foregroundStyle(RuzuTheme.onInk)
                            .shadow(color: Color.black.opacity(0.14), radius: 10, x: 0, y: 4)
                        }
                        .buttonStyle(RuzuSpringButtonStyle())
                        .disabled(viewModel.isPairing)
                        .accessibilityIdentifier("ruzu.onboarding.scanQrButton")

                        Button {
                            secondaryTapTrigger += 1
                            withAnimation(RuzuMotion.resolve(RuzuMotion.spatialDefault, reduceMotion: reduceMotion)) {
                                showManualForm.toggle()
                            }
                        } label: {
                            Text(showManualForm ? tr("Masquer la saisie manuelle", "Hide manual entry") : tr("Entrer l'adresse de mon serveur", "Enter my server URL"))
                                .font(.subheadline.weight(.medium))
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 14)
                                .foregroundStyle(RuzuTheme.textHi)
                                .ruzuGlassCard(.floatingBar, cornerRadius: 16, interactive: true)
                        }
                        .buttonStyle(RuzuSpringButtonStyle())
                        .disabled(viewModel.isPairing)
                        .accessibilityIdentifier("ruzu.onboarding.manualButton")

                        Button {
                            secondaryTapTrigger += 1
                            viewModel.enterDemoMode()
                        } label: {
                            Text(tr("Essayer la démo", "Try the demo"))
                                .font(.footnote.weight(.medium))
                                .foregroundStyle(RuzuTheme.textMuted)
                                .padding(.vertical, 6)
                                .padding(.horizontal, 12)
                        }
                        .buttonStyle(RuzuSpringButtonStyle())
                        .disabled(viewModel.isPairing)
                        .accessibilityIdentifier("ruzu.onboarding.demoButton")
                    }
                    .padding(.top, 8)
                    .opacity(hasAppeared ? 1 : 0)
                    .offset(y: (hasAppeared || reduceMotion) ? 0 : 18)
                }
                .padding(.horizontal, 24)
                .padding(.bottom, 36)
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .sensoryFeedback(.impact(weight: .medium, intensity: 0.7), trigger: qrTapTrigger)
        .sensoryFeedback(.selection, trigger: secondaryTapTrigger)
        .onAppear {
            if urlInput.isEmpty {
                urlInput = viewModel.config.serverUrl
            }
            if !hasAppeared {
                withAnimation(RuzuMotion.resolve(RuzuMotion.spatialDefault, reduceMotion: reduceMotion)) {
                    hasAppeared = true
                }
            }
        }
        .sheet(isPresented: $viewModel.isQrScannerOpen) {
            QrScannerSheet { code in
                Task { await viewModel.pairFromQrPayload(code) }
            }
        }
    }
}
