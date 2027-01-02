import SwiftUI
import WebKit

struct LiveBrowserSheet: View {
    let url: URL?
    let authToken: String
    let activeTabUrl: String?
    var isGoogleSignInFlow: Bool = false
    var engineAuthLabel: String? = nil
    let onTakeoverDone: () -> Void
    var onClose: () -> Void = {}

    @Environment(\.dismiss) private var dismiss
    @State private var reloadTrigger = 0

    private var isEngineAuthFlow: Bool {
        guard let engineAuthLabel else { return false }
        return !engineAuthLabel.isEmpty
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if let label = engineAuthLabel, !label.isEmpty {
                    HStack(spacing: 8) {
                        RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4)
                        Text(tr(
                            "Connecte-toi à \(label) — Ruzu validera et activera automatiquement ton IA dès la fin de la connexion.",
                            "Sign in to \(label) — Ruzu will automatically detect completion and activate your AI."
                        ))
                            .font(.caption2)
                            .foregroundStyle(Color(white: 0.86))
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color(white: 0.12))
                } else if isGoogleSignInFlow {
                    Text(tr(
                        "Si Google propose une clé d'accès Bluetooth, choisis « Essayer une autre méthode » (notification téléphone ou code).",
                        "If Google suggests a Bluetooth passkey, choose \"Try another way\" (phone notification or code)."
                    ))
                        .font(.caption2)
                        .foregroundStyle(Color(white: 0.86))
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Color(white: 0.12))
                }
                if let url {
                    LiveBrowserWebView(url: url, authToken: authToken, reloadTrigger: reloadTrigger)
                } else {
                    ContentUnavailableView(
                        tr("URL invalide", "Invalid URL"),
                        systemImage: "exclamationmark.triangle",
                        description: Text(tr("Vérifie l'adresse de ton serveur privé dans les Réglages.", "Check your private server URL in Settings."))
                    )
                }
            }
            .background(Color.black.ignoresSafeArea())
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button {
                        onClose()
                        dismiss()
                    } label: {
                        Image(systemName: "xmark")
                    }
                }
                ToolbarItem(placement: .principal) {
                    VStack(spacing: 1) {
                        if let label = engineAuthLabel, !label.isEmpty {
                            Text(tr("Connexion \(label)", "\(label) Sign-In")).font(.subheadline.bold())
                            Text(tr("Validation automatique active", "Auto-detection active"))
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        } else if isGoogleSignInFlow {
                            Text(tr("Connexion Google", "Google Sign-In")).font(.subheadline.bold())
                            Text(tr("Valide la 2FA puis active la synchro", "Complete 2FA then turn on sync")).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                        } else {
                            Text(tr("Navigateur en direct", "Live Browser")).font(.subheadline.bold())
                            if let activeTabUrl, !activeTabUrl.isEmpty {
                                Text(activeTabUrl).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                            }
                        }
                    }
                }
                ToolbarItemGroup(placement: .topBarTrailing) {
                    Button {
                        reloadTrigger += 1
                    } label: {
                        Image(systemName: "arrow.clockwise")
                    }
                    Button((isGoogleSignInFlow || isEngineAuthFlow) ? tr("Terminé", "Done") : tr("C'est bon", "All set")) {
                        onTakeoverDone()
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.green)
                }
            }
        }
        .preferredColorScheme(.dark)
    }
}

private struct LiveBrowserWebView: UIViewRepresentable {
    let url: URL
    let authToken: String
    let reloadTrigger: Int

    func makeCoordinator() -> Coordinator {
        Coordinator()
    }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        let webView = WKWebView(frame: .zero, configuration: config)
        webView.isOpaque = false
        webView.backgroundColor = .black
        load(in: webView)
        context.coordinator.lastReloadTrigger = reloadTrigger
        return webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {
        if context.coordinator.lastReloadTrigger != reloadTrigger {
            context.coordinator.lastReloadTrigger = reloadTrigger
            uiView.reload()
        }
    }

    private func load(in webView: WKWebView) {
        var req = URLRequest(url: url)
        let clean = authToken.trimmingCharacters(in: .whitespacesAndNewlines)
        if !clean.isEmpty {
            req.setValue("Bearer \(clean)", forHTTPHeaderField: "Authorization")
        }
        webView.load(req)
    }

    final class Coordinator {
        var lastReloadTrigger = 0
    }
}
