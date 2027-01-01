import Foundation
import SwiftUI

@main
struct DotApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @Environment(\.scenePhase) private var scenePhase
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
    @State private var launchDissolving = false
    @State private var contentReady = false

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
            .scaleEffect((!contentReady && !reduceMotion) ? 0.975 : 1.0)
            .opacity((!contentReady && !reduceMotion) ? 0.01 : 1.0)
            .animation(
                RuzuMotion.resolve(RuzuMotion.spatialDefault, reduceMotion: reduceMotion),
                value: isWorkspaceReady
            )

            // Non-blocking 520ms cold-start Hanko seal reveal (never blocks taps or deep links)
            if showLaunchReveal && !reduceMotion {
                ZStack {
                    RuzuTheme.bg
                        .opacity(launchDissolving ? 0.0 : 0.94)
                        .ignoresSafeArea()

                    RuzuMascot(size: 88, state: .launch, showSealBackground: false)
                        .scaleEffect(launchDissolving ? 1.08 : 1.0)
                        .opacity(launchDissolving ? 0.0 : 1.0)
                        .shadow(color: RuzuTheme.seal.opacity(0.20), radius: 22, x: 0, y: 10)
                }
                .allowsHitTesting(false)
            }
        }
        .onAppear {
            startLaunchChoreography()
        }
    }

    @MainActor
    private func startLaunchChoreography() {
        if reduceMotion {
            showLaunchReveal = false
            contentReady = true
            return
        }
        guard showLaunchReveal, !contentReady else { return }
        withAnimation(RuzuMotion.spatialDefault) {
            contentReady = true
        }
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(415))
            withAnimation(.easeOut(duration: 0.20)) {
                launchDissolving = true
            }
            try? await Task.sleep(for: .milliseconds(210))
            showLaunchReveal = false
        }
    }
}
