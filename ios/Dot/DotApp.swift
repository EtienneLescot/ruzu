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
                routeIncomingUrl(url)
            }
            .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                guard let url = activity.webpageURL else { return }
                routeIncomingUrl(url)
            }
            .onAppear {
                appDelegate.onApnsToken = { token in
                    Task { await viewModel.registerApnsToken(token) }
                }
                appDelegate.onDeepLink = { url in
                    routeIncomingUrl(url)
                }
            }
        }
    }

    @MainActor
    private func routeIncomingUrl(_ url: URL) {
        guard let destination = DeepLinkRouter.parse(url) else { return }
        Task { await viewModel.handleDeepLink(destination) }
    }
}
