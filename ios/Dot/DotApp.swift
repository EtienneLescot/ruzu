import SwiftUI

@main
struct DotApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @State private var viewModel = DotViewModel()

    var body: some Scene {
        WindowGroup {
            Group {
                if !viewModel.config.isConfigured && !viewModel.config.isDemoMode {
                    OnboardingView(viewModel: viewModel)
                } else {
                    ThreadView(viewModel: viewModel)
                }
            }
            .preferredColorScheme(.dark)
            .tint(RuzuTheme.jade)
            .onOpenURL { url in
                if url.scheme?.lowercased() == "ruzu" {
                    if url.host?.lowercased() == "oauth-callback" {
                        Task { await viewModel.handleOAuthCallbackUrl(url) }
                    } else {
                        Task { await viewModel.pairFromQrPayload(url.absoluteString) }
                    }
                }
            }
            .onAppear {
                appDelegate.onApnsToken = { token in
                    Task { await viewModel.registerApnsToken(token) }
                }
                appDelegate.onOpenLiveBrowser = {
                    viewModel.isLiveBrowserOpen = true
                }
            }
        }
    }
}
