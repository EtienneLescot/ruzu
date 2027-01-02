import Foundation
import SwiftUI

@main
struct DotApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage(RuzuAppearanceMode.storageKey) private var appearanceModeRaw = RuzuAppearanceMode.system.rawValue
    @State private var viewModel: DotViewModel

    @MainActor
    init() {
        if ProcessInfo.processInfo.arguments.contains("--uitesting-reset") {
            KeychainStore().clearToOnboarding()
        }
        _viewModel = State(initialValue: DotViewModel())
    }

    var body: some Scene {
        WindowGroup {
            DotRootView(viewModel: viewModel)
                .tint(RuzuTheme.jade)
                .preferredColorScheme(RuzuAppearanceMode(rawValue: appearanceModeRaw)?.colorScheme)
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

private struct DotRootView: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var showLaunchReveal = true

    private var isWorkspaceReady: Bool {
        viewModel.config.isConfigured || viewModel.config.isDemoMode
    }

    var body: some View {
        ZStack {
            Group {
                if !isWorkspaceReady {
                    OnboardingView(viewModel: viewModel)
                        .transition(
                            reduceMotion
                                ? .opacity
                                : .opacity.combined(with: .scale(scale: 0.98))
                        )
                } else {
                    ThreadView(viewModel: viewModel)
                        .transition(
                            reduceMotion
                                ? .opacity
                                : .opacity.combined(with: .scale(scale: 0.98))
                        )
                }
            }
            .animation(
                RuzuMotion.resolve(RuzuMotion.spatialDefault, reduceMotion: reduceMotion),
                value: isWorkspaceReady
            )

            // Non-blocking 1.35s Cartoon Kawaii Launch Reveal (content loads underneath; tap anywhere skips)
            if showLaunchReveal {
                RuzuLaunchRevealView(mascotSize: 104, showWordmark: false) {
                    showLaunchReveal = false
                }
                .zIndex(10)
            }
        }
    }
}
