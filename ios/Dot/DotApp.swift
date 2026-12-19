import Foundation
import SwiftUI

@main
struct DotApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @Environment(\.scenePhase) private var scenePhase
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
            .onChange(of: scenePhase) { _, newPhase in
                if newPhase == .active {
                    Task { await viewModel.handleAppDidBecomeActive() }
                }
            }
            .onReceive(NotificationCenter.default.publisher(for: .ruzuIntentTriggered)) { _ in
                Task { await viewModel.handleAppDidBecomeActive() }
            }
            .onAppear {
                appDelegate.onApnsToken = { token in
                    Task { await viewModel.registerApnsToken(token) }
                }
                appDelegate.onDeepLink = { url in
                    routeIncomingUrl(url)
                }
                Task { await viewModel.handleAppDidBecomeActive() }
            }
        }
    }

    @MainActor
    private func routeIncomingUrl(_ url: URL) {
        guard let destination = DeepLinkRouter.parse(url) else { return }
        Task { await viewModel.handleDeepLink(destination) }
    }
}
