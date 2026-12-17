import SwiftUI

struct SettingsSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss

    @State private var serverUrl = ""
    @State private var authToken = ""

    var body: some View {
        NavigationStack {
            Form {
                Section("Appairage rapide") {
                    Button {
                        viewModel.isQrScannerOpen = true
                    } label: {
                        Label("Scanner un QR code d'appairage", systemImage: "qrcode.viewfinder")
                            .fontWeight(.semibold)
                    }
                    .tint(RuzuTheme.jade)
                }

                Section("Ta VM Ruzu") {
                    TextField("URL HTTPS (sslip.io, Tailscale ou domaine)", text: $serverUrl)
                        .keyboardType(.URL)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                    SecureField("Jeton d'accès (optionnel sur Tailscale)", text: $authToken)
                }

                if let health = viewModel.health, let push = health.push {
                    Section("État de la VM") {
                        LabeledContent("Assistant Ruzu", value: health.acpReady ? "Prêt" : "Démarrage")
                        LabeledContent("Navigateur", value: health.browserReady ? "Prêt" : "Hors ligne")
                        LabeledContent("APNs iOS", value: push.apnsConfigured ? "Configuré" : "Local")
                        LabeledContent("FCM Android", value: push.fcmConfigured ? "Configuré" : "Local")
                    }
                }

                if let status = viewModel.settingsTestStatus {
                    Section {
                        Text(status)
                            .font(.footnote)
                            .foregroundStyle(status.hasPrefix("Connexion réussie") ? RuzuTheme.jade : .secondary)
                    }
                }

                Section {
                    Button("Tester la connexion") {
                        Task { await viewModel.testConnection(serverUrl: serverUrl, authToken: authToken) }
                    }
                    Button("Enregistrer") {
                        viewModel.saveSettings(serverUrl: serverUrl, authToken: authToken)
                    }
                    .fontWeight(.semibold)
                }

                Section {
                    Button("Synchronisation Chrome (avancé)") {
                        dismiss()
                        Task { await viewModel.openGoogleSignInInLiveBrowser() }
                    }
                    Button("Changer de VM (écran d'accueil)") {
                        dismiss()
                        viewModel.exitToOnboarding()
                    }
                    Button("Nouveau fil (effacer l'historique)", role: .destructive) {
                        Task { await viewModel.resetThread() }
                    }
                }
            }
            .navigationTitle("Réglages Ruzu")
            .onAppear {
                serverUrl = viewModel.config.serverUrl
                authToken = viewModel.config.authToken
            }
            .sheet(isPresented: $viewModel.isQrScannerOpen) {
                QrScannerSheet { code in
                    Task { await viewModel.pairFromQrPayload(code) }
                }
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Fermer") { dismiss() }
                }
            }
        }
    }
}
