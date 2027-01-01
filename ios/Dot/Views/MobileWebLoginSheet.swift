import SwiftUI
import WebKit

/// Full-screen native WKWebView on iPhone/iPad for 100% on-device login + 2FA/Passkey,
/// using an ephemeral `WKWebsiteDataStore.nonPersistent()` cookie store, sealing the
/// resulting same-site cookies + WebStorage with ECDH-P256 directly into Chrome VM.
struct MobileWebLoginSheet: View {
    let approval: VaultApprovalRequest
    @Bindable var viewModel: DotViewModel

    @State private var currentUrlString: String = ""
    @State private var localWarning: String?
    @State private var isCapturing = false
    @State private var webViewRef: WKWebView?

    private var initialUrl: URL {
        if let u = URL(string: approval.tabUrl), u.scheme == "https" {
            return u
        }
        let host = DomainAutofillWebView.normalizeDomain(approval.domain)
        return URL(string: "https://\(host)/")!
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                HStack(spacing: 8) {
                    Image(systemName: (localWarning != nil || viewModel.approvalFeedbackMessage != nil) ? "exclamationmark.triangle.fill" : "lock.shield.fill")
                        .font(.caption)
                        .foregroundStyle((localWarning != nil || viewModel.approvalFeedbackMessage != nil) ? RuzuTheme.accent : RuzuTheme.jade)
                    Text(localWarning ?? viewModel.approvalFeedbackMessage ?? tr("Connecte-toi et valide la 2FA ici, puis appuie sur « Connecté ».", "Sign in and complete 2FA here, then tap \"Connected\"."))
                        .font(.caption2)
                        .foregroundStyle((localWarning != nil || viewModel.approvalFeedbackMessage != nil) ? RuzuTheme.accent : RuzuTheme.textMuted)
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 9)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(.thinMaterial)
                .overlay(alignment: .bottom) {
                    Rectangle().fill(RuzuTheme.line).frame(height: 0.5)
                }

                MobileLoginWebViewRepresentable(
                    initialUrl: initialUrl,
                    currentUrlString: $currentUrlString,
                    webViewRef: $webViewRef
                )
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button {
                        Task { await viewModel.rejectVaultRequest(approval) }
                    } label: {
                        Image(systemName: "xmark")
                    }
                    .disabled(viewModel.isFulfillingApproval)
                }
                ToolbarItem(placement: .principal) {
                    VStack(spacing: 1) {
                        Text(tr("Connexion · \(approval.domain)", "Sign in · \(approval.domain)")).font(.subheadline.bold())
                        Text(currentUrlString.isEmpty ? initialUrl.absoluteString : currentUrlString)
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    let isBusy = viewModel.isFulfillingApproval || isCapturing
                    Button {
                        Task { await captureAndTransfer() }
                    } label: {
                        if isBusy {
                            RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4.5)
                                .padding(.horizontal, 6)
                        } else {
                            Text(tr("Connecté", "Connected"))
                                .bold()
                                .foregroundStyle(RuzuTheme.onInk)
                        }
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(RuzuTheme.jade)
                    .disabled(isBusy)
                }
            }
            .onAppear {
                currentUrlString = initialUrl.absoluteString
            }
        }
    }

    private func captureAndTransfer() async {
        guard let webView = webViewRef else { return }
        isCapturing = true
        localWarning = nil
        defer { isCapturing = false }

        let targetRoot = DomainAutofillWebView.toRegistrableDomain(approval.domain)
        let allCookies = await webView.configuration.websiteDataStore.httpCookieStore.allCookies()
        let matchingCookies: [SessionCookieEntry] = allCookies.compactMap { cookie in
            let cookieRoot = DomainAutofillWebView.toRegistrableDomain(cookie.domain)
            guard cookieRoot == targetRoot else { return nil }
            let isHostPrefix = cookie.name.hasPrefix("__Host-")
            let host = cookie.domain.trimmingCharacters(in: CharacterSet(charactersIn: "."))
            return SessionCookieEntry(
                name: cookie.name,
                value: cookie.value,
                domain: isHostPrefix ? nil : cookie.domain,
                path: isHostPrefix ? "/" : cookie.path,
                secure: isHostPrefix ? true : cookie.isSecure,
                httpOnly: cookie.isHTTPOnly,
                sameSite: nil,
                url: "https://\(host)\(cookie.path)"
            )
        }

        let js = """
        (function(){
          var local = {}, session = {};
          try { for (var i=0;i<localStorage.length && i<80;i++){ var k=localStorage.key(i); local[k]=localStorage.getItem(k)||''; } } catch(e){}
          try { for (var j=0;j<sessionStorage.length && j<80;j++){ var sk=sessionStorage.key(j); session[sk]=sessionStorage.getItem(sk)||''; } } catch(e){}
          return JSON.stringify({local:local, session:session});
        })()
        """
        var localMap: [String: String] = [:]
        var sessionMap: [String: String] = [:]
        if DomainAutofillWebView.toRegistrableDomain(currentUrlString) == targetRoot,
           let raw = try? await webView.evaluateJavaScript(js) as? String,
           let data = raw.data(using: .utf8),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            localMap = obj["local"] as? [String: String] ?? [:]
            sessionMap = obj["session"] as? [String: String] ?? [:]
        }

        guard !matchingCookies.isEmpty || !localMap.isEmpty || !sessionMap.isEmpty else {
            localWarning = tr(
                "Aucune session active détectée. Termine la connexion (et la 2FA) avant d'appuyer sur Connecté.",
                "No active session detected. Finish signing in (and 2FA) before tapping Connected."
            )
            return
        }

        let finalUrl = DomainAutofillWebView.toRegistrableDomain(currentUrlString) == targetRoot
            ? currentUrlString
            : initialUrl.absoluteString

        do {
            try await BiometricAuth.authenticate(reason: tr("Connexion à \(approval.domain)", "Sign in to \(approval.domain)"))
            let captured = CapturedMobileSession(
                sessionUrl: finalUrl,
                cookies: matchingCookies,
                localStorage: localMap,
                sessionStorage: sessionMap
            )
            await viewModel.fulfillApprovalWithMobileSession(approval, session: captured)
        } catch {
            localWarning = error.localizedDescription
        }
    }
}

private struct MobileLoginWebViewRepresentable: UIViewRepresentable {
    let initialUrl: URL
    @Binding var currentUrlString: String
    @Binding var webViewRef: WKWebView?

    func makeCoordinator() -> Coordinator {
        Coordinator(self)
    }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        let wv = WKWebView(frame: .zero, configuration: config)
        wv.navigationDelegate = context.coordinator
        wv.allowsBackForwardNavigationGestures = true
        wv.load(URLRequest(url: initialUrl))
        DispatchQueue.main.async { webViewRef = wv }
        return wv
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKNavigationDelegate {
        var parent: MobileLoginWebViewRepresentable
        init(_ parent: MobileLoginWebViewRepresentable) { self.parent = parent }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            if let u = webView.url?.absoluteString {
                DispatchQueue.main.async { self.parent.currentUrlString = u }
            }
        }
    }
}
