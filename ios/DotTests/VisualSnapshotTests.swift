import SwiftUI
import UIKit
import XCTest
@testable import Dot

@MainActor
final class VisualSnapshotTests: XCTestCase {
    private static let outputDirectory = URL(fileURLWithPath: "/tmp/ruzu-ios-snapshots", isDirectory: true)

    // MARK: - Static Pixel-Accurate PNG Snapshots (Real UIWindow + Material Blur)

    func testCaptureVisualSnapshots() throws {
        try FileManager.default.createDirectory(at: Self.outputDirectory, withIntermediateDirectories: true)

        // 1 & 2. Onboarding Light (Paper) & Dark (Matsu)
        let onboardingVm = makeOnboardingViewModel()
        try capture(
            view: OnboardingView(viewModel: onboardingVm),
            style: .light,
            filename: "ios_01_onboarding_light.png",
            settleSeconds: 0.45
        )
        try capture(
            view: OnboardingView(viewModel: onboardingVm),
            style: .dark,
            filename: "ios_02_onboarding_dark.png",
            settleSeconds: 0.45
        )

        // 3 & 4. ThreadView Light & Dark (floating glass top bar + Sentinel pill + live streaming + glass composer)
        let threadVm = makePopulatedThreadViewModel(isStreaming: true)
        try capture(
            view: ThreadView(viewModel: threadVm),
            style: .light,
            filename: "ios_03_thread_light.png",
            settleSeconds: 0.55
        )
        try capture(
            view: ThreadView(viewModel: threadVm),
            style: .dark,
            filename: "ios_04_thread_dark.png",
            settleSeconds: 0.55
        )

        // 5. Sentinel VaultApprovalSheet Glass Modal (Dark Matsu — .shield mascot + .sentinelAccent glass card + RuzuSentinelPulse)
        let (vaultVm, vaultApproval) = makeVaultViewModel()
        try capture(
            view: ZStack {
                RuzuAmbientCanvas()
                VaultApprovalSheet(approval: vaultApproval, viewModel: vaultVm)
            },
            style: .dark,
            filename: "ios_05_vault_glass_dark.png",
            settleSeconds: 0.50
        )

        // 6. 8-State Mascot + Branded Loaders + Glass Presets Gallery (Light & Dark split)
        try capture(
            view: MascotAndLoadersGalleryView(),
            style: .light,
            filename: "ios_06_mascot_loaders_gallery.png",
            settleSeconds: 0.55
        )
    }

    // MARK: - Live 60fps Animated Showcase (Recorded via `xcrun simctl io recordVideo`)

    func testRecordAnimatedShowcase() throws {
        try FileManager.default.createDirectory(at: Self.outputDirectory, withIntermediateDirectories: true)

        let window = makeVisibleWindow(style: .dark)
        defer {
            window.isHidden = true
            window.rootViewController = nil
        }

        // Scene 1 (~2.2s): Cold-Start Hanko Seal Launch Reveal (stamp + blink + bloom)
        present(LaunchShowcaseScene(), in: window, style: .dark)
        pumpMainRunLoop(seconds: 2.2)

        // Scene 2 (~3.4s): Onboarding Glass Hero — Paper Light -> Matsu Dark transition
        let onboardingVm = makeOnboardingViewModel()
        present(OnboardingView(viewModel: onboardingVm), in: window, style: .light)
        pumpMainRunLoop(seconds: 1.7)
        present(OnboardingView(viewModel: onboardingVm), in: window, style: .dark)
        pumpMainRunLoop(seconds: 1.7)

        // Scene 3 (~3.0s): ThreadView Paper Light — floating glass bar, live streaming card, glass composer
        let threadVm = makePopulatedThreadViewModel(isStreaming: true)
        present(ThreadView(viewModel: threadVm), in: window, style: .light)
        pumpMainRunLoop(seconds: 3.0)

        // Scene 4 (~3.0s): ThreadView Matsu Dark — live dark glass refraction + live streaming card
        present(ThreadView(viewModel: threadVm), in: window, style: .dark)
        pumpMainRunLoop(seconds: 3.0)

        // Scene 5 (~2.5s): Sentinel Vault Glass Modal Dark — calm .shield mascot + RuzuSentinelPulse radar
        let (vaultVm, vaultApproval) = makeVaultViewModel()
        present(
            ZStack {
                RuzuAmbientCanvas()
                VaultApprovalSheet(approval: vaultApproval, viewModel: vaultVm)
            },
            in: window,
            style: .dark
        )
        pumpMainRunLoop(seconds: 2.5)

        // Scene 6 (~3.8s): Live 8-State Mascot Choreography + All Branded Loaders Gallery
        present(MascotAndLoadersGalleryView(), in: window, style: .dark)
        pumpMainRunLoop(seconds: 3.8)

        XCTAssertTrue(true)
    }

    // MARK: - Window & Capture Helpers

    private func makeVisibleWindow(style: UIUserInterfaceStyle) -> UIWindow {
        let activeScene = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .first(where: { $0.activationState == .foregroundActive })
            ?? UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first

        let window: UIWindow
        if let scene = activeScene {
            window = UIWindow(windowScene: scene)
            window.frame = scene.coordinateSpace.bounds
        } else {
            window = UIWindow(frame: CGRect(x: 0, y: 0, width: 393, height: 852))
        }
        window.windowLevel = .statusBar + 10
        window.overrideUserInterfaceStyle = style
        window.backgroundColor = style == .dark
            ? UIColor(red: 0.063, green: 0.102, blue: 0.071, alpha: 1)
            : UIColor(red: 0.984, green: 0.984, blue: 0.980, alpha: 1)
        return window
    }

    private func present<V: View>(_ view: V, in window: UIWindow, style: UIUserInterfaceStyle) {
        window.overrideUserInterfaceStyle = style
        window.backgroundColor = style == .dark
            ? UIColor(red: 0.063, green: 0.102, blue: 0.071, alpha: 1)
            : UIColor(red: 0.984, green: 0.984, blue: 0.980, alpha: 1)
        let host = UIHostingController(rootView: view)
        host.overrideUserInterfaceStyle = style
        host.view.backgroundColor = .clear
        window.rootViewController = host
        window.makeKeyAndVisible()
        window.layoutIfNeeded()
    }

    private func capture<V: View>(
        view: V,
        style: UIUserInterfaceStyle,
        filename: String,
        settleSeconds: TimeInterval
    ) throws {
        let window = makeVisibleWindow(style: style)
        defer {
            window.isHidden = true
            window.rootViewController = nil
        }

        present(view, in: window, style: style)
        pumpMainRunLoop(seconds: settleSeconds)
        window.layoutIfNeeded()

        let format = UIGraphicsImageRendererFormat()
        format.scale = 2.0
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(bounds: window.bounds, format: format)
        let image = renderer.image { _ in
            window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
        }

        let pngData = try XCTUnwrap(image.pngData(), "Failed to encode PNG for \(filename)")
        let url = Self.outputDirectory.appendingPathComponent(filename)
        try pngData.write(to: url, options: .atomic)
        XCTAssertTrue(FileManager.default.fileExists(atPath: url.path), "Expected snapshot at \(url.path)")
        XCTAssertGreaterThan(pngData.count, 5_000, "Snapshot \(filename) unexpectedly tiny (\(pngData.count) bytes)")
    }

    private func pumpMainRunLoop(seconds: TimeInterval) {
        RunLoop.main.run(until: Date().addingTimeInterval(seconds))
    }

    // MARK: - Seeded ViewModels (Zero Network Calls)

    private func makeOnboardingViewModel() -> DotViewModel {
        let vm = DotViewModel()
        vm.config = HubConfig(serverUrl: "", authToken: "", isConfigured: false, isDemoMode: false)
        vm.isPairing = false
        vm.onboardingStatus = nil
        return vm
    }

    private func makePopulatedThreadViewModel(isStreaming: Bool) -> DotViewModel {
        let vm = DotViewModel()
        vm.config = HubConfig(serverUrl: "https://ruzu-home.local", authToken: "snap", isConfigured: true, isDemoMode: false)
        vm.wsState = .connected
        vm.health = HealthResponse(
            ok: true,
            serverName: "Ruzu",
            acpReady: true,
            browserReady: true,
            authMode: "tailnet",
            sessionId: "snap-ios",
            push: PushStatus(apnsConfigured: true, fcmConfigured: true)
        )
        vm.hasLoadedMessages = true
        vm.hasMoreMessages = false

        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        vm.messages = [
            ChatMessage(
                id: 101,
                threadId: "main",
                role: "user",
                text: "Summarize my urgent emails this morning and draft a reply for Paul.",
                createdAt: nowMs - 120_000
            ),
            ChatMessage(
                id: 102,
                threadId: "main",
                role: "assistant",
                text: "Here is your morning brief:\n• **Paul (Product)** confirmed Thursday's demo at 10:00 and asked for the updated deck.\n• **Air France** sent a check-in reminder for your Paris → Tokyo flight.\n\nI saved a concise draft ready for your Sentinel review.",
                toolEvents: [
                    ToolEventRecord(id: "t1", name: "gmail_list", status: "done", durationMs: 380, summary: "Checked urgent emails"),
                    ToolEventRecord(id: "t2", name: "gcal_events", status: "done", durationMs: 240, summary: "Verified Thursday 10:00 slot")
                ],
                createdAt: nowMs - 95_000,
                artifacts: [
                    ArtifactRecord(
                        id: "art_brief",
                        threadId: "main",
                        title: "Morning Brief.md",
                        filename: "morning-brief.md",
                        mimeType: "text/markdown",
                        sizeBytes: 2480,
                        downloadUrl: "/api/artifacts/art_brief/download",
                        createdAt: nowMs - 95_000
                    )
                ]
            ),
            ChatMessage(
                id: 103,
                threadId: "main",
                role: "user",
                text: "Great! Also check if any direct morning flights dropped in price.",
                deliveryStatus: "steered",
                createdAt: nowMs - 18_000
            )
        ]

        vm.sentinelSessions = [
            SentinelSessionView(
                connectorId: "google_workspace",
                displayName: "Google Workspace",
                expiresAt: nowMs + 840_000,
                remainingSeconds: 840
            )
        ]

        if isStreaming {
            vm.isSending = true
            vm.streamingTools = [
                ToolEventRecord(id: "st1", name: "memory_search", status: "done", durationMs: 180, summary: "Recalled direct-flight preference"),
                ToolEventRecord(id: "st2", name: "web_fetch", status: "running", summary: "Checking direct Paris → Tokyo fares")
            ]
            vm.streamingText = "Comparing morning direct departures from CDG to Haneda…"
        }
        return vm
    }

    private func makeVaultViewModel() -> (DotViewModel, VaultApprovalRequest) {
        let vm = DotViewModel()
        vm.config = HubConfig(serverUrl: "https://ruzu-home.local", authToken: "snap", isConfigured: true, isDemoMode: false)
        vm.approvalStep = "2fa_push"
        vm.approvalPromptHint = "Approve the sign-in request on your iPhone — Ruzu is waiting securely in the background."
        let approval = VaultApprovalRequest(
            id: "snap-vault-1",
            kind: "login",
            domain: "accounts.google.com",
            tabUrl: "https://accounts.google.com/signin",
            title: nil,
            reason: "Secure sign-in requested for Google Workspace sync",
            promptHint: vm.approvalPromptHint,
            matchCode: "42",
            digits: 6,
            choices: nil,
            previewFields: nil,
            secondaryLabel: nil,
            allowCancel: true,
            suggestedEmail: "owner@ruzu.me",
            gpmEnabled: true,
            hubPublicKeySpkiB64: "",
            hubPublicKeyRawB64: "",
            createdAt: 0,
            expiresAt: 0
        )
        return (vm, approval)
    }
}

// MARK: - Showcase SwiftUI Views (Test Target Only)

private struct LaunchShowcaseScene: View {
    var body: some View {
        ZStack {
            RuzuAmbientCanvas()
            VStack(spacing: 18) {
                RuzuMascot(size: 96, state: .launch, showSealBackground: true)
                    .shadow(color: RuzuTheme.seal.opacity(0.28), radius: 22, x: 0, y: 10)
                Text("ruzu")
                    .font(.title.weight(.semibold))
                    .tracking(-0.5)
                    .foregroundStyle(RuzuTheme.textHi)
                Text("Paper by day · Matsu by night")
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(RuzuTheme.textMuted)
            }
        }
    }
}

private struct MascotAndLoadersGalleryView: View {
    var body: some View {
        VStack(spacing: 0) {
            gallerySection(title: "Paper Light · iOS Glass & Mascot Rig", scheme: .light)
            gallerySection(title: "Matsu Dark · iOS Glass & Loaders", scheme: .dark)
        }
        .ignoresSafeArea()
    }

    private func gallerySection(title: String, scheme: ColorScheme) -> some View {
        ZStack {
            RuzuAmbientCanvas()

            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 8) {
                    RuzuSealBadge(size: 24, statusColor: RuzuTheme.jade, isPulsing: true)
                    Text(title)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(RuzuTheme.textHi)
                    Spacer()
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .ruzuGlassCapsule(.floatingBar)

                // 8 Mascot States (2 rows × 4)
                let states: [(String, RuzuMascotState)] = [
                    ("Idle", .idle),
                    ("Launch", .launch),
                    ("Thinking", .thinking),
                    ("Browsing", .browsing),
                    ("Listening", .listening),
                    ("Speaking", .speaking),
                    ("Shield", .shield),
                    ("Happy", .happy)
                ]
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 4), spacing: 8) {
                    ForEach(states, id: \.0) { label, state in
                        VStack(spacing: 5) {
                            RuzuMascot(
                                size: 38,
                                state: state,
                                showSealBackground: state == .launch || state == .shield
                            )
                            Text(label)
                                .font(.system(size: 10, weight: .semibold))
                                .foregroundStyle(RuzuTheme.textMuted)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                        .ruzuGlassCard(state == .shield ? .sentinelAccent : .card, cornerRadius: 14)
                    }
                }

                // Branded Loaders Bar
                HStack(spacing: 12) {
                    loaderChip(title: "Seal") {
                        RuzuSealSpinner(size: 20, tint: RuzuTheme.jade)
                    }
                    loaderChip(title: "Dots") {
                        RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 4.5)
                    }
                    loaderChip(title: "Sentinel") {
                        RuzuSentinelPulse(size: 26, tint: RuzuTheme.accent)
                    }
                    loaderChip(title: "Shimmer") {
                        RuzuShimmerPlaceholder(height: 10, cornerRadius: 5)
                            .frame(width: 44)
                    }
                }
            }
            .padding(.horizontal, 14)
            .padding(.top, scheme == .light ? 58 : 16)
            .padding(.bottom, scheme == .dark ? 34 : 14)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .environment(\.colorScheme, scheme)
    }

    private func loaderChip<Content: View>(title: String, @ViewBuilder content: () -> Content) -> some View {
        VStack(spacing: 5) {
            content()
                .frame(height: 26)
            Text(title)
                .font(.system(size: 9, weight: .semibold))
                .foregroundStyle(RuzuTheme.textMuted)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 7)
        .ruzuGlassCard(.subtlePill, cornerRadius: 12)
    }
}
