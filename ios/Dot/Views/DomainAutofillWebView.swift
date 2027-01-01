import SwiftUI
import WebKit

/// Embedded WKWebView bound to `https://<domain><path>` via `loadHTMLString(..., baseURL:)`
/// with zero network traffic so iOS AutoFill (iCloud Keychain / Google Password Manager)
/// automatically proposes credentials matching the target website domain.
/// Defaults to the registrable root domain (e.g. `google.com` for `accounts.google.com`)
/// and offers a compact toggle when a subdomain is present.
struct DomainAutofillWebView: View {
    let domain: String
    var loginPath: String = "/login"
    var usernameLabel: String = tr("Identifiant ou email", "Username or email")
    var usernamePlaceholder: String = tr("nom@exemple.com", "name@example.com")
    var passwordLabel: String = tr("Mot de passe", "Password")
    var passwordPlaceholder: String = "••••••••"
    var initialUsername: String = ""
    var clearPasswordSignal: Int = 0
    var isDarkMode: Bool = true
    var onCredentialsChanged: (String, String) -> Void
    var onSubmit: (String, String) -> Void = { _, _ in }

    @Environment(\.colorScheme) private var colorScheme
    @State private var useExactSubdomain = false
    @State private var latestUsername = ""

    private var exactDomain: String { Self.normalizeDomain(domain) }
    private var rootDomain: String { Self.toRegistrableDomain(exactDomain) }
    private var hasSubdomain: Bool { exactDomain != rootDomain }
    private var activeDomain: String { (hasSubdomain && useExactSubdomain) ? exactDomain : rootDomain }
    private var effectivePath: String { activeDomain == exactDomain ? loginPath : "/login" }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if hasSubdomain {
                Picker(tr("Domaine", "Domain"), selection: $useExactSubdomain) {
                    Text(rootDomain).tag(false)
                    Text(exactDomain).tag(true)
                }
                .pickerStyle(.segmented)
            }

            DomainAutofillWebViewRepresentable(
                domain: activeDomain,
                loginPath: effectivePath,
                usernameLabel: usernameLabel,
                usernamePlaceholder: usernamePlaceholder,
                passwordLabel: passwordLabel,
                passwordPlaceholder: passwordPlaceholder,
                initialUsername: latestUsername.isEmpty ? initialUsername : latestUsername,
                clearPasswordSignal: clearPasswordSignal,
                isDarkMode: colorScheme == .dark,
                onCredentialsChanged: { u, p in
                    latestUsername = u
                    onCredentialsChanged(u, p)
                },
                onSubmit: onSubmit
            )
            .frame(height: 152)
        }
    }

    private static let multiPartSuffixes: Set<String> = [
        "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk",
        "co.jp", "ne.jp", "or.jp", "ac.jp", "go.jp",
        "com.au", "net.au", "org.au", "edu.au", "gov.au",
        "com.br", "net.br", "org.br", "gov.br",
        "com.mx", "org.mx", "gob.mx",
        "com.cn", "net.cn", "org.cn", "com.hk", "com.tw", "com.sg",
        "co.in", "net.in", "org.in", "co.nz", "co.za", "co.kr", "co.il",
        "com.tr", "com.ar", "com.pl", "com.ua", "com.es", "com.pt", "com.it",
        "gouv.fr", "asso.fr", "nom.fr",
        "github.io", "gitlab.io", "vercel.app", "netlify.app",
        "pages.dev", "workers.dev", "herokuapp.com", "appspot.com",
        "web.app", "firebaseapp.com", "azurewebsites.net",
        "cloudfront.net", "amazonaws.com", "onrender.com",
        "fly.dev", "railway.app", "ts.net", "ngrok.io", "ngrok-free.app"
    ]

    static func normalizeDomain(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !trimmed.isEmpty else { return "localhost" }
        let withScheme = trimmed.contains("://") ? trimmed : "https://\(trimmed)"
        let host = URL(string: withScheme)?.host?.lowercased()
            ?? trimmed.components(separatedBy: CharacterSet(charactersIn: "/?#:"))[0]
        var cleaned = host.trimmingCharacters(in: CharacterSet(charactersIn: "."))
        if cleaned.hasPrefix("www.") {
            cleaned = String(cleaned.dropFirst(4))
        }
        let allowed = CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyz0123456789.-")
        guard !cleaned.isEmpty,
              cleaned.count <= 253,
              cleaned.unicodeScalars.allSatisfy({ allowed.contains($0) }) else {
            return "localhost"
        }
        return cleaned
    }

    static func toRegistrableDomain(_ raw: String) -> String {
        let host = normalizeDomain(raw)
        if host == "localhost" { return host }
        let parts = host.split(separator: ".").map(String.init)
        if parts.allSatisfy({ $0.allSatisfy(\.isNumber) }) { return host }
        guard parts.count > 2 else { return host }
        let lastTwo = "\(parts[parts.count - 2]).\(parts[parts.count - 1])"
        if multiPartSuffixes.contains(lastTwo) {
            return parts.count >= 3 ? "\(parts[parts.count - 3]).\(lastTwo)" : host
        }
        return lastTwo
    }
}

private struct DomainAutofillWebViewRepresentable: UIViewRepresentable {
    let domain: String
    var loginPath: String = "/login"
    var usernameLabel: String = tr("Identifiant ou email", "Username or email")
    var usernamePlaceholder: String = tr("nom@exemple.com", "name@example.com")
    var passwordLabel: String = tr("Mot de passe", "Password")
    var passwordPlaceholder: String = "••••••••"
    var initialUsername: String = ""
    var clearPasswordSignal: Int = 0
    var isDarkMode: Bool = true
    var onCredentialsChanged: (String, String) -> Void
    var onSubmit: (String, String) -> Void = { _, _ in }

    static func normalizeDomain(_ raw: String) -> String {
        DomainAutofillWebView.normalizeDomain(raw)
    }

    static func escapeHtml(_ s: String) -> String {
        s.replacingOccurrences(of: "&", with: "&amp;")
            .replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;")
            .replacingOccurrences(of: "\"", with: "&quot;")
            .replacingOccurrences(of: "'", with: "&#39;")
    }

    func makeCoordinator() -> Coordinator {
        Coordinator(self)
    }

    func makeUIView(context: Context) -> WKWebView {
        let contentController = WKUserContentController()
        contentController.add(context.coordinator, name: "dotAuth")

        let config = WKWebViewConfiguration()
        config.userContentController = contentController
        config.websiteDataStore = .nonPersistent()

        let webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = context.coordinator
        webView.isOpaque = false
        webView.backgroundColor = .clear
        webView.scrollView.isScrollEnabled = false
        webView.scrollView.backgroundColor = .clear
        webView.overrideUserInterfaceStyle = isDarkMode ? .dark : .light

        loadForm(into: webView, coordinator: context.coordinator)
        return webView
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        context.coordinator.parent = self
        webView.overrideUserInterfaceStyle = isDarkMode ? .dark : .light
        let targetKey = "\(Self.normalizeDomain(domain))\(loginPath)"
        if context.coordinator.lastLoadedKey != targetKey {
            loadForm(into: webView, coordinator: context.coordinator)
        } else if context.coordinator.lastIsDarkMode != isDarkMode {
            context.coordinator.lastIsDarkMode = isDarkMode
            let mode = isDarkMode ? "dark" : "light"
            webView.evaluateJavaScript("document.documentElement.setAttribute('data-theme','\(mode)');")
        }
        if context.coordinator.lastClearSignal != clearPasswordSignal {
            context.coordinator.lastClearSignal = clearPasswordSignal
            webView.evaluateJavaScript("if(window.__dotClearPassword)window.__dotClearPassword();")
        }
    }

    static func dismantleUIView(_ webView: WKWebView, coordinator: Coordinator) {
        webView.evaluateJavaScript("if(window.__dotClearPassword)window.__dotClearPassword();")
        webView.configuration.userContentController.removeScriptMessageHandler(forName: "dotAuth")
        webView.loadHTMLString("", baseURL: nil)
    }

    private func loadForm(into webView: WKWebView, coordinator: Coordinator) {
        let safeHost = Self.normalizeDomain(domain)
        let safePath = loginPath.hasPrefix("/") ? loginPath : "/\(loginPath)"
        let targetUrlStr = "https://\(safeHost)\(safePath)"
        coordinator.lastLoadedKey = "\(safeHost)\(safePath)"
        coordinator.lastClearSignal = clearPasswordSignal
        coordinator.lastIsDarkMode = isDarkMode

        let themeAttr = isDarkMode ? "dark" : "light"
        let html = """
        <!DOCTYPE html>
        <html lang="\(L10n.isFr ? "fr" : "en")" data-theme="\(themeAttr)">
        <head>
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
        <style>
          :root {
            --ruzu-text: #181816;
            --ruzu-muted: #5D5B54;
            --ruzu-input-bg: #F0EFEA;
            --ruzu-border: rgba(27, 26, 24, 0.16);
            --ruzu-focus: #1F7446;
            color-scheme: light dark;
          }
          :root[data-theme="dark"] {
            --ruzu-text: #EEF0E6;
            --ruzu-muted: #ACB5A6;
            --ruzu-input-bg: #202E23;
            --ruzu-border: rgba(236, 240, 228, 0.16);
            --ruzu-focus: #A8C69C;
          }
          * { box-sizing: border-box; }
          html, body {
            margin: 0; padding: 0; background: transparent;
            color: var(--ruzu-text);
            font-family: -apple-system, BlinkMacSystemFont, sans-serif;
            overflow: hidden;
          }
          form { display: flex; flex-direction: column; gap: 10px; padding: 2px 0; }
          .field { display: flex; flex-direction: column; gap: 4px; }
          label { font-size: 12px; font-weight: 500; color: var(--ruzu-muted); }
          input {
            width: 100%; height: 44px; padding: 0 12px;
            border-radius: 10px; border: 1px solid var(--ruzu-border);
            background: var(--ruzu-input-bg); color: var(--ruzu-text); font-size: 16px;
            outline: none;
          }
          input:focus { border-color: var(--ruzu-focus); }
        </style>
        </head>
        <body>
        <form id="dot-auth-form" method="post" action="\(Self.escapeHtml(targetUrlStr))" autocomplete="on" novalidate>
          <div class="field">
            <label for="username">\(Self.escapeHtml(usernameLabel))</label>
            <input id="username" name="username" type="email" autocomplete="username email"
              autocapitalize="none" autocorrect="off" spellcheck="false"
              placeholder="\(Self.escapeHtml(usernamePlaceholder))"
              value="\(Self.escapeHtml(initialUsername))" />
          </div>
          <div class="field">
            <label for="password">\(Self.escapeHtml(passwordLabel))</label>
            <input id="password" name="password" type="password" autocomplete="current-password"
              autocapitalize="none" autocorrect="off" spellcheck="false"
              placeholder="\(Self.escapeHtml(passwordPlaceholder))" />
          </div>
        </form>
        <script>
        (function() {
          const form = document.getElementById('dot-auth-form');
          const u = document.getElementById('username');
          const p = document.getElementById('password');
          let lastU = u.value, lastP = p.value;
          function post(type, force) {
            const cu = u.value || '', cp = p.value || '';
            if (force || cu !== lastU || cp !== lastP) {
              lastU = cu; lastP = cp;
              window.webkit.messageHandlers.dotAuth.postMessage({ type: type, u: cu, p: cp });
            }
          }
          ['input', 'change', 'keyup', 'blur'].forEach(ev => {
            u.addEventListener(ev, () => post('change', false));
            p.addEventListener(ev, () => post('change', false));
          });
          form.addEventListener('submit', e => { e.preventDefault(); post('submit', true); });
          p.addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); post('submit', true); } });
          window.__dotClearPassword = function() { p.value = ''; post('change', true); };
          setInterval(() => post('change', false), 200);
        })();
        </script>
        </body>
        </html>
        """
        webView.loadHTMLString(html, baseURL: URL(string: targetUrlStr))
    }

    final class Coordinator: NSObject, WKNavigationDelegate, WKScriptMessageHandler {
        var parent: DomainAutofillWebViewRepresentable
        var lastLoadedKey: String = ""
        var lastClearSignal: Int = 0
        var lastIsDarkMode: Bool = true

        init(_ parent: DomainAutofillWebViewRepresentable) {
            self.parent = parent
        }

        func webView(
            _ webView: WKWebView,
            decidePolicyFor navigationAction: WKNavigationAction,
            decisionHandler: @escaping (WKNavigationActionPolicy) -> Void
        ) {
            if navigationAction.navigationType == .other {
                decisionHandler(.allow)
            } else {
                decisionHandler(.cancel)
            }
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard let body = message.body as? [String: Any],
                  let type = body["type"] as? String,
                  let u = body["u"] as? String,
                  let p = body["p"] as? String else { return }
            DispatchQueue.main.async {
                if type == "submit" {
                    self.parent.onSubmit(u, p)
                } else {
                    self.parent.onCredentialsChanged(u, p)
                }
            }
        }
    }
}
