import SwiftUI
import WebKit

struct LiveBrowserSheet: View {
    let url: URL?
    let authToken: String
    let activeTabUrl: String?
    var isGoogleSignInFlow: Bool = false
    let onTakeoverDone: () -> Void
    var onClose: () -> Void = {}

    @Environment(\.dismiss) private var dismiss
    @State private var reloadTrigger = 0

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if isGoogleSignInFlow {
                    Text(tr(
                        "Si Google propose une clé d'accès Bluetooth, choisis « Essayer une autre méthode » (notification téléphone ou code).",
                        "If Google suggests a Bluetooth passkey, choose \"Try another way\" (phone notification or code)."
                    ))
                        .font(.caption2)
                        .foregroundStyle(.secondary)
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
                        Text(isGoogleSignInFlow ? tr("Connexion Google", "Google Sign-In") : tr("Navigateur en direct", "Live Browser")).font(.subheadline.bold())
                        if isGoogleSignInFlow {
                            Text(tr("Valide la 2FA puis active la synchro", "Complete 2FA then turn on sync")).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                        } else if let activeTabUrl, !activeTabUrl.isEmpty {
                            Text(activeTabUrl).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                        }
                    }
                }
                ToolbarItemGroup(placement: .topBarTrailing) {
                    Button {
                        reloadTrigger += 1
                    } label: {
                        Image(systemName: "arrow.clockwise")
                    }
                    Button(isGoogleSignInFlow ? tr("Terminé", "Done") : tr("C'est bon", "All set")) {
                        onTakeoverDone()
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.green)
                }
            }
        }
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
