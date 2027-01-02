import AVFoundation
import PhotosUI
import Speech
import SwiftUI
import UIKit

struct ThreadView: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var colorScheme

    @State private var speech = SpeechTranscriber()
    @State private var speaker = VoiceSpeaker()
    @State private var draft = ""
    @State private var pickerItems: [PhotosPickerItem] = []
    @State private var showVoicePermissionAlert = false
    @State private var voicePermissionMessage = ""
    @State private var isTimelineExpanded = true
    @State private var welcomeRevealed = false
    @State private var headerMascotState: RuzuMascotState = .idle
    @State private var happyTask: Task<Void, Never>?
    @State private var isAtBottom = true
    @State private var pendingAfterSettingsDismiss: (@MainActor () -> Void)?

    // Native iOS 17 .sensoryFeedback triggers
    @State private var sendFeedbackTrigger = 0
    @State private var selectionFeedbackTrigger = 0
    @State private var warningFeedbackTrigger = 0
    @State private var successFeedbackTrigger = 0

    private let surfaceVariant = RuzuTheme.elevated

    var body: some View {
        NavigationStack {
            ZStack {
                RuzuAmbientCanvas()

                mainContent
                    .safeAreaInset(edge: .top, spacing: 0) {
                        floatingTopChrome
                    }
                    .safeAreaInset(edge: .bottom, spacing: 0) {
                        composerDock
                    }
            }
            .toolbar(.hidden, for: .navigationBar)
            .sensoryFeedback(.impact(weight: .medium, intensity: 0.75), trigger: sendFeedbackTrigger)
            .sensoryFeedback(.selection, trigger: selectionFeedbackTrigger)
            .sensoryFeedback(.warning, trigger: warningFeedbackTrigger)
            .sensoryFeedback(.success, trigger: successFeedbackTrigger)
            .sensoryFeedback(.success, trigger: viewModel.engineAuthSuccessTrigger)
            .sensoryFeedback(.impact(flexibility: .soft, intensity: 0.75), trigger: speech.isRecording)
            .sheet(isPresented: $viewModel.isThreadsOpen) {
                ThreadsSheet(viewModel: viewModel)
            }
            .fullScreenCover(isPresented: $viewModel.isLiveBrowserOpen) {
                LiveBrowserSheet(
                    url: HubUrlHelper.buildLiveBrowserUrl(
                        serverUrl: viewModel.config.serverUrl,
                        token: viewModel.config.authToken
                    ),
                    authToken: viewModel.config.authToken,
                    activeTabUrl: viewModel.browserTabs.first?.url,
                    isGoogleSignInFlow: viewModel.isGoogleSignInFlow,
                    engineAuthLabel: viewModel.isEngineAuthInLiveBrowser ? viewModel.activeEngineAuthLabel : nil,
                    onTakeoverDone: {
                        Task {
                            if viewModel.isEngineAuthInLiveBrowser {
                                await viewModel.checkEngineAuthOnceAndCloseLiveBrowser()
                            } else if viewModel.isGoogleSignInFlow {
                                await viewModel.finishGoogleSignIn()
                            } else {
                                await viewModel.notifyTakeoverDone()
                            }
                        }
                    },
                    onClose: {
                        if viewModel.isEngineAuthInLiveBrowser {
                            viewModel.cancelEngineOAuth(closeLiveBrowser: true)
                        } else if viewModel.isGoogleSignInFlow {
                            Task { await viewModel.finishGoogleSignIn() }
                        }
                    }
                )
            }
            .sheet(isPresented: $viewModel.isExtensionsOpen) {
                ExtensionsSheet(viewModel: viewModel)
            }
            .sheet(isPresented: $viewModel.isMemoryActivityOpen) {
                MemoryActivitySheet(viewModel: viewModel)
            }
            .fullScreenCover(item: $viewModel.mobileWebLoginApproval) { approval in
                MobileWebLoginSheet(approval: approval, viewModel: viewModel)
            }
            .sheet(item: $viewModel.activeVaultApproval) { approval in
                VaultApprovalSheet(approval: approval, viewModel: viewModel) {
                    triggerHeaderCelebration()
                }
            }
            .sheet(isPresented: $viewModel.isRoutinesOpen) {
                RoutinesSheet(viewModel: viewModel)
            }
            .sheet(isPresented: $viewModel.isSettingsOpen, onDismiss: {
                if let next = pendingAfterSettingsDismiss {
                    pendingAfterSettingsDismiss = nil
                    next()
                }
            }) {
                SettingsSheet(viewModel: viewModel) { action in
                    pendingAfterSettingsDismiss = action
                }
            }
            .sheet(isPresented: $viewModel.isPermissionsOpen) {
                PermissionsSheet(viewModel: viewModel)
            }
            .alert(tr("Activer les notifications Ruzu ?", "Enable Ruzu notifications?"), isPresented: $viewModel.showNotificationRationale) {
                Button(tr("Activer les notifications", "Enable notifications")) {
                    Task { await viewModel.acceptNotificationRationale() }
                }
                Button(tr("Plus tard", "Later"), role: .cancel) {
                    viewModel.dismissNotificationRationale()
                }
            } message: {
                Text(tr(
                    "Reçois en temps réel les validations Sentinel (2FA, envoi d'emails), tes alertes de veille proactive et les demandes de prise de main du navigateur.",
                    "Receive real-time Sentinel approvals (2FA, sending emails), proactive watcher alerts, and browser handoff requests."
                ))
            }
            .alert(tr("Accès vocal requis", "Voice access required"), isPresented: $showVoicePermissionAlert) {
                Button(tr("Ouvrir les réglages iOS", "Open iOS Settings")) {
                    viewModel.permissions.openSystemSettings()
                }
                Button(tr("Annuler", "Cancel"), role: .cancel) {}
            } message: {
                Text(voicePermissionMessage)
            }
            .alert(tr("Information", "Notice"), isPresented: Binding(
                get: { viewModel.errorMessage != nil },
                set: { if !$0 { viewModel.errorMessage = nil } }
            )) {
                Button("OK", role: .cancel) { viewModel.errorMessage = nil }
            } message: {
                Text(viewModel.errorMessage ?? "")
            }
            .onAppear {
                consumePendingSharedText()
                triggerVoiceDictationIfRequested()
            }
            .onChange(of: viewModel.pendingSharedText) { _, _ in
                consumePendingSharedText()
            }
            .onChange(of: viewModel.shouldStartVoiceDictation) { _, _ in
                triggerVoiceDictationIfRequested()
            }
            .task(id: viewModel.isBrowserToolActive) {
                guard viewModel.isBrowserToolActive else { return }
                while !Task.isCancelled && viewModel.isBrowserToolActive {
                    await viewModel.refreshLiveBrowserPreview()
                    try? await Task.sleep(for: .milliseconds(2500))
                }
            }
            .onChange(of: speech.errorMessage) { _, err in
                guard let err, !err.isEmpty else { return }
                let lower = err.lowercased()
                if lower.contains("refusée") || lower.contains("autorisation") || lower.contains("denied") || lower.contains("permission") {
                    voicePermissionMessage = tr(
                        "\(err) Tu peux la réactiver dans les réglages iOS.",
                        "\(err) You can re-enable it in iOS Settings."
                    )
                    showVoicePermissionAlert = true
                } else {
                    viewModel.errorMessage = err
                }
                warningFeedbackTrigger += 1
                speech.errorMessage = nil
            }
            .onChange(of: viewModel.lastSpokenTriggerMessage?.id) { _, _ in
                guard viewModel.voiceAutoReadEnabled,
                      let latest = viewModel.lastSpokenTriggerMessage,
                      latest.role != "user",
                      !speech.isRecording else {
                    return
                }
                speaker.speak(text: latest.text, messageId: latest.id)
            }
            .onChange(of: viewModel.isSending) { wasSending, isNowSending in
                if wasSending && !isNowSending && viewModel.errorMessage == nil,
                   let last = viewModel.messages.last,
                   last.role != "user" {
                    triggerHeaderCelebration()
                }
            }
            .onDisappear {
                happyTask?.cancel()
                speaker.stop()
            }
        }
    }

    // MARK: - Main Content

    @ViewBuilder
    private var mainContent: some View {
        if viewModel.messages.isEmpty && !viewModel.isSending && !viewModel.hasLoadedMessages {
            VStack(spacing: 14) {
                Spacer()
                RuzuMascot(size: 56, state: .thinking, showSealBackground: false)
                Text(tr("Connexion à ta maison numérique…", "Connecting to your digital home…"))
                    .font(.caption.weight(.medium))
                    .foregroundStyle(RuzuTheme.textMuted)
                Spacer()
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if viewModel.messages.isEmpty && !viewModel.isSending {
            welcomeView
        } else {
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(spacing: 12) {
                        if viewModel.hasMoreMessages {
                            HStack(spacing: 8) {
                                if viewModel.isLoadingOlderMessages {
                                    RuzuSealSpinner(size: 16, tint: RuzuTheme.jade)
                                    Text(tr("Chargement des messages précédents…", "Loading older messages…"))
                                        .font(.caption2)
                                        .foregroundStyle(RuzuTheme.textMuted)
                                } else {
                                    Color.clear.frame(height: 1)
                                }
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                            .id("load-older-sentinel")
                            .onAppear {
                                Task { await viewModel.loadOlderMessages() }
                            }
                        } else if viewModel.messages.count >= 15 {
                            Text(tr("Début de la conversation", "Beginning of conversation"))
                                .font(.caption2)
                                .foregroundStyle(RuzuTheme.textMuted)
                                .padding(.vertical, 6)
                        }

                        ForEach(Array(viewModel.messages.enumerated()), id: \.element.id) { idx, msg in
                            let prevMsg: ChatMessage? = idx > 0 ? viewModel.messages[idx - 1] : nil
                            let showDayHeader = msg.createdAt > 0 && (
                                prevMsg == nil || prevMsg!.createdAt <= 0 || !Self.isSameCalendarDay(prevMsg!.createdAt, msg.createdAt)
                            )
                            VStack(spacing: 10) {
                                if showDayHeader {
                                    Text(Self.formatDayLabel(msg.createdAt))
                                        .font(.caption2.weight(.medium))
                                        .foregroundStyle(RuzuTheme.textMuted)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 4)
                                        .ruzuGlassCapsule(.subtlePill)
                                }
                                if msg.role == "user" {
                                    userBubble(msg)
                                } else {
                                    assistantCard(msg)
                                }
                            }
                            .id(msg.id)
                        }

                        if viewModel.isSending {
                            streamingCard
                                .id("streaming")
                                .transition(RuzuMotion.insertionTransition(reduceMotion: reduceMotion))
                        }

                        Color.clear
                            .frame(height: 1)
                            .id("thread-bottom-anchor")
                            .onAppear { isAtBottom = true }
                            .onDisappear { isAtBottom = false }
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)
                    .animation(
                        RuzuMotion.resolve(RuzuMotion.spatialDefault, reduceMotion: reduceMotion),
                        value: viewModel.isSending
                    )
                }
                .scrollDismissesKeyboard(.interactively)
                .defaultScrollAnchor(.bottom)
                .overlay(alignment: .bottomTrailing) {
                    if !isAtBottom && viewModel.messages.count >= 6 {
                        Button {
                            selectionFeedbackTrigger += 1
                            scrollToBottom(proxy)
                        } label: {
                            Image(systemName: "chevron.down")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(RuzuTheme.textHi)
                                .frame(width: 38, height: 38)
                                .ruzuGlass(.floatingBar, in: Circle(), interactive: true)
                                .contentShape(Circle())
                        }
                        .buttonStyle(RuzuSpringButtonStyle())
                        .contentShape(Circle())
                        .accessibilityLabel(tr("Aller en bas", "Scroll to bottom"))
                        .padding(.trailing, 14)
                        .padding(.bottom, 12)
                        .transition(
                            reduceMotion
                                ? .opacity
                                : .opacity.combined(with: .scale(scale: 0.78))
                        )
                    }
                }
                .animation(
                    RuzuMotion.resolve(RuzuMotion.spatialFast, reduceMotion: reduceMotion),
                    value: isAtBottom
                )
                .onChange(of: viewModel.messages.last?.id) { _, _ in
                    scrollToBottom(proxy)
                }
                .onChange(of: viewModel.isSending) { _, sending in
                    if sending {
                        scrollToBottom(proxy)
                    }
                }
                .onChange(of: viewModel.streamingText) { _, _ in
                    scrollToBottom(proxy)
                }
                .onChange(of: viewModel.activeThreadId) { _, _ in
                    isAtBottom = true
                }
            }
        }
    }

    // MARK: - Floating Glass Top Bar & Banners

    private var floatingTopChrome: some View {
        VStack(spacing: 8) {
            HStack(spacing: 10) {
                Button {
                    selectionFeedbackTrigger += 1
                    viewModel.isThreadsOpen = true
                } label: {
                    HStack(spacing: 9) {
                        RuzuSealBadge(
                            size: 28,
                            state: headerMascotState,
                            statusColor: statusColor,
                            isPulsing: isConnectionPulsing
                        )
                        VStack(alignment: .leading, spacing: 1) {
                            Text("Ruzu")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(RuzuTheme.textHi)
                            if viewModel.wsState != .connected && !viewModel.config.isDemoMode {
                                Text(statusSubtitle)
                                    .font(.caption2)
                                    .foregroundStyle(RuzuTheme.textMuted)
                                    .lineLimit(1)
                            } else if viewModel.activeThreadId != "main" {
                                Text(viewModel.activeThreadTitle)
                                    .font(.caption2)
                                    .foregroundStyle(RuzuTheme.textMuted)
                                    .lineLimit(1)
                            }
                        }
                    }
                    .padding(.leading, 6)
                    .padding(.trailing, 14)
                    .padding(.vertical, 6)
                    .ruzuGlassCapsule(.floatingBar, interactive: true)
                    .contentShape(Capsule())
                }
                .buttonStyle(RuzuSpringButtonStyle())
                .contentShape(Capsule())
                .accessibilityLabel(tr("Fils de discussion Ruzu", "Ruzu threads"))
                .accessibilityIdentifier("ruzu.thread.threadsButton")

                Spacer()

                Button {
                    selectionFeedbackTrigger += 1
                    viewModel.isSettingsOpen = true
                } label: {
                    Image(systemName: "gearshape")
                        .font(.body.weight(.medium))
                        .foregroundStyle(RuzuTheme.textHi)
                        .frame(width: 40, height: 40)
                        .ruzuGlass(.floatingBar, in: Circle(), interactive: true)
                        .contentShape(Circle())
                }
                .buttonStyle(RuzuSpringButtonStyle())
                .contentShape(Circle())
                .accessibilityLabel(tr("Réglages", "Settings"))
                .accessibilityIdentifier("ruzu.thread.settingsButton")
            }
            .padding(.horizontal, 14)
            .padding(.top, 6)

            if viewModel.config.isDemoMode {
                Button {
                    selectionFeedbackTrigger += 1
                    viewModel.exitToOnboarding()
                } label: {
                    HStack(spacing: 8) {
                        Text(tr("Mode démo · Essaie « Connecte-moi à ElevenLabs »", "Demo mode · Try \"Connect me to ElevenLabs\""))
                            .font(.caption2.weight(.medium))
                            .foregroundStyle(RuzuTheme.textHi)
                            .lineLimit(1)
                        Spacer()
                        Text(tr("Connecter mon serveur →", "Connect my server →"))
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(RuzuTheme.jade)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .ruzuGlassCard(.subtlePill, cornerRadius: 14, interactive: true)
                    .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                .buttonStyle(RuzuSpringButtonStyle())
                .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .padding(.horizontal, 14)
                .accessibilityIdentifier("ruzu.thread.demoBanner")
            }

            if !viewModel.sentinelSessions.isEmpty {
                sentinelSessionsBanner
                    .padding(.horizontal, 14)
            }

            if let authAlert = viewModel.engineAuthRequired {
                engineAuthRecoveryBanner(authAlert)
                    .padding(.horizontal, 14)
                    .transition(RuzuMotion.insertionTransition(reduceMotion: reduceMotion))
            }
        }
        .padding(.bottom, 10)
        .background(alignment: .top) {
            LinearGradient(
                stops: [
                    .init(color: RuzuTheme.bg, location: 0.0),
                    .init(color: RuzuTheme.bg.opacity(0.95), location: 0.58),
                    .init(color: RuzuTheme.bg.opacity(0.55), location: 0.86),
                    .init(color: RuzuTheme.bg.opacity(0.0), location: 1.0)
                ],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea(edges: .top)
            .allowsHitTesting(false)
        }
    }

    private var isConnectionPulsing: Bool {
        guard !viewModel.config.isDemoMode else { return false }
        return viewModel.wsState == .connecting
            || (viewModel.wsState == .connected && viewModel.health?.acpReady != true)
    }

    private var statusColor: Color {
        if viewModel.config.isDemoMode { return RuzuTheme.jade }
        if viewModel.wsState == .connected && viewModel.health?.acpReady == true {
            return RuzuTheme.jade
        }
        if viewModel.wsState == .connecting || viewModel.wsState == .connected {
            return RuzuTheme.amber
        }
        return .red
    }

    private var statusSubtitle: String {
        if viewModel.config.isDemoMode { return tr("Démo interactive", "Interactive demo") }
        switch viewModel.wsState {
        case .connecting:
            return tr("Connexion…", "Connecting…")
        case .disconnected:
            return tr("Hors ligne", "Offline")
        case .connected:
            return (viewModel.health?.acpReady == true) ? tr("En ligne", "Online") : tr("Initialisation…", "Starting up…")
        }
    }

    private var welcomeMascotState: RuzuMascotState {
        if speech.isRecording { return .listening }
        if speaker.isSpeaking { return .speaking }
        return .idle
    }

    private var streamingMascotState: RuzuMascotState {
        if viewModel.isLiveBrowserPreviewRedacted || viewModel.activeVaultApproval != nil {
            return .shield
        }
        if viewModel.isBrowserToolActive {
            return .browsing
        }
        if speaker.isSpeaking {
            return .speaking
        }
        return .thinking
    }

    // MARK: - Welcome Empty State

    private var welcomeView: some View {
        GeometryReader { geo in
            ScrollView(.vertical, showsIndicators: false) {
                VStack(spacing: 16) {
                    Spacer(minLength: 24)

                    RuzuMascot(
                        size: 76,
                        state: welcomeMascotState,
                        showSealBackground: false,
                        interactive: true
                    )
                    .padding(.bottom, 2)

                    Text(tr("Ruzu est prêt", "Ruzu is ready"))
                        .font(.title3.weight(.semibold))
                        .foregroundStyle(RuzuTheme.textHi)

                    Text(tr(
                        "Ton gardien IA dans ta maison numérique privée. Connecte tes services, automatise tes tâches et garde toujours le contrôle.",
                        "Your AI Keeper in your private digital home. Connect your services, automate your tasks, and always stay in control."
                    ))
                        .font(.footnote)
                        .foregroundStyle(RuzuTheme.textMuted)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 28)

                    VStack(spacing: 10) {
                        starterButton(tr("Connecte-moi à ElevenLabs", "Connect me to ElevenLabs"), index: 0)
                        starterButton(tr("Résume les actualités tech du jour", "Summarize today's tech news"), index: 1)
                    }
                    .padding(.horizontal, 20)
                    .padding(.top, 6)

                    Spacer(minLength: 24)
                }
                .frame(maxWidth: .infinity, minHeight: geo.size.height)
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .onAppear {
            guard !welcomeRevealed else { return }
            withAnimation(RuzuMotion.resolve(RuzuMotion.spatialDefault, reduceMotion: reduceMotion)) {
                welcomeRevealed = true
            }
        }
    }

    private func starterButton(_ prompt: String, index: Int) -> some View {
        Button {
            selectionFeedbackTrigger += 1
            Task { await viewModel.sendMessage(prompt) }
        } label: {
            HStack(spacing: 10) {
                Text(prompt)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(RuzuTheme.textHi)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Image(systemName: "arrow.up.right")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(RuzuTheme.jade)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
            .ruzuGlassCard(.card, cornerRadius: 16, interactive: true)
        }
        .buttonStyle(RuzuSpringButtonStyle())
        .opacity(welcomeRevealed ? 1 : 0)
        .offset(y: (welcomeRevealed || reduceMotion) ? 0 : CGFloat(10 + index * 6))
        .animation(
            reduceMotion
                ? .easeInOut(duration: 0.16)
                : RuzuMotion.spatialDefault.delay(Double(index) * 0.06),
            value: welcomeRevealed
        )
    }

    // MARK: - User & Assistant Messages

    private func userBubble(_ msg: ChatMessage) -> some View {
        let queueEntry = viewModel.queuedMessages.first { q in
            q.messageId == msg.id ||
                (msg.clientMessageId != nil && !msg.clientMessageId!.isEmpty && q.clientMessageId == msg.clientMessageId)
        }
        let delivery = queueEntry?.status ?? msg.deliveryStatus
        return HStack {
            Spacer(minLength: 56)
            VStack(alignment: .trailing, spacing: 6) {
                if !msg.images.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(Array(msg.images.enumerated()), id: \.offset) { _, att in
                                if let data = Data(base64Encoded: att.data),
                                   let uiImage = UIImage(data: data) {
                                    Image(uiImage: uiImage)
                                        .resizable()
                                        .scaledToFill()
                                        .frame(width: 84, height: 84)
                                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                                .strokeBorder(RuzuTheme.lineStrong, lineWidth: 0.8)
                                        )
                                }
                            }
                        }
                    }
                }
                Text(msg.text)
                    .font(.body)
                    .foregroundStyle(RuzuTheme.textHi)
                    .padding(.horizontal, 15)
                    .padding(.vertical, 10)
                    .background(
                        surfaceVariant.opacity(colorScheme == .dark ? 0.92 : 0.96),
                        in: RoundedRectangle(cornerRadius: 20, style: .continuous)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 20, style: .continuous)
                            .strokeBorder(RuzuTheme.lineStrong, lineWidth: 0.85)
                    )

                if let delivery, ["sending", "steered", "queued", "held_approval", "cancelled"].contains(delivery) {
                    HStack(spacing: 6) {
                        switch delivery {
                        case "sending":
                            HStack(spacing: 5) {
                                RuzuInlineDots(tint: RuzuTheme.textMuted, dotSize: 3.0)
                                Text(tr("Envoi…", "Sending…"))
                                    .font(.caption2)
                                    .foregroundStyle(RuzuTheme.textMuted)
                            }
                        case "steered":
                            Text(tr("⚡ Transmis en direct", "⚡ Sent live"))
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(RuzuTheme.jade)
                        case "queued":
                            Text(tr("En file · au tour suivant", "Queued · next turn"))
                                .font(.caption2.weight(.medium))
                                .foregroundStyle(RuzuTheme.textHi)
                            if let queueEntry {
                                Button {
                                    selectionFeedbackTrigger += 1
                                    Task { await viewModel.prioritizeQueuedMessage(queueEntry.id) }
                                } label: {
                                    Text(tr("Prioriser", "Prioritize"))
                                        .font(.caption2.weight(.semibold))
                                        .padding(.horizontal, 9)
                                        .padding(.vertical, 3)
                                        .foregroundStyle(RuzuTheme.textHi)
                                        .ruzuGlassCapsule(.subtlePill, interactive: true)
                                }
                                .buttonStyle(RuzuSpringButtonStyle())

                                Button {
                                    warningFeedbackTrigger += 1
                                    Task { await viewModel.cancelQueuedMessage(queueEntry.id) }
                                } label: {
                                    Text("×")
                                        .font(.caption2.weight(.semibold))
                                        .padding(.horizontal, 8)
                                        .padding(.vertical, 3)
                                        .foregroundStyle(RuzuTheme.textMuted)
                                        .ruzuGlassCapsule(.subtlePill, interactive: true)
                                }
                                .buttonStyle(RuzuSpringButtonStyle())
                            }
                        case "held_approval":
                            Text(tr("En attente de ta validation Sentinel", "Waiting for Sentinel approval"))
                                .font(.caption2)
                                .foregroundStyle(RuzuTheme.textMuted)
                        case "cancelled":
                            Text(tr("Annulé", "Cancelled"))
                                .font(.caption2)
                                .foregroundStyle(RuzuTheme.textMuted)
                        default:
                            EmptyView()
                        }
                    }
                }
            }
        }
    }

    private func assistantCard(_ msg: ChatMessage) -> some View {
        let isThisSpeaking = speaker.speakingMessageId == msg.id
        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                if msg.role == "routine" {
                    Label(tr("Routine automatique", "Automated routine"), systemImage: "clock.fill")
                        .font(.caption.bold())
                        .foregroundStyle(RuzuTheme.jade)
                } else {
                    Text("Ruzu")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(RuzuTheme.textMuted)
                }
                Spacer()
                Button {
                    selectionFeedbackTrigger += 1
                    speaker.toggleSpeak(text: msg.text, messageId: msg.id)
                } label: {
                    Image(systemName: isThisSpeaking ? "stop.circle.fill" : "speaker.wave.2")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(isThisSpeaking ? RuzuTheme.accent : RuzuTheme.textMuted)
                        .contentTransition(.symbolEffect(.replace))
                        .ruzuVariableColor(isActive: isThisSpeaking)
                        .padding(6)
                        .background(surfaceVariant.opacity(0.72), in: Circle())
                }
                .buttonStyle(RuzuSpringButtonStyle())
                .accessibilityLabel(isThisSpeaking ? tr("Arrêter la lecture vocale", "Stop reading aloud") : tr("Écouter cette réponse", "Listen to this reply"))
            }

            if !msg.toolEvents.isEmpty {
                CompletedToolTimelineView(tools: msg.toolEvents)
            }

            if let attributed = try? AttributedString(markdown: msg.text, options: .init(interpretedSyntax: .inlineOnlyPreservingWhitespace)) {
                Text(attributed)
                    .font(.body)
                    .foregroundStyle(RuzuTheme.textHi)
                    .textSelection(.enabled)
            } else {
                Text(msg.text)
                    .font(.body)
                    .foregroundStyle(RuzuTheme.textHi)
                    .textSelection(.enabled)
            }

            if let attachedArtifacts = msg.artifacts, !attachedArtifacts.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(attachedArtifacts) { art in
                            Button {
                                selectionFeedbackTrigger += 1
                                viewModel.memoryActivityInitialTab = 2
                                viewModel.isMemoryActivityOpen = true
                            } label: {
                                Label(art.title, systemImage: "doc.fill")
                                    .font(.caption.weight(.medium))
                                    .foregroundStyle(RuzuTheme.textHi)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .ruzuGlassCapsule(.subtlePill, interactive: true)
                            }
                            .buttonStyle(RuzuSpringButtonStyle())
                        }
                    }
                }
            }

            if msg.takeoverRequested || (msg.browserUrl?.isEmpty == false) {
                VStack(alignment: .leading, spacing: 8) {
                    Label(
                        msg.browserUrl == "live"
                            ? (msg.takeoverRequested ? tr("Action requise sur la page", "Action needed on page") : tr("Navigateur ouvert par Ruzu", "Browser opened by Ruzu"))
                            : (msg.browserUrl ?? (msg.takeoverRequested ? tr("Action requise", "Action needed") : tr("Navigateur en direct", "Live browser"))),
                        systemImage: "globe"
                    )
                    .font(.caption)
                    .foregroundStyle(RuzuTheme.textHi)
                    .lineLimit(1)

                    Button {
                        selectionFeedbackTrigger += 1
                        viewModel.isLiveBrowserOpen = true
                    } label: {
                        Label(
                            msg.takeoverRequested ? tr("Prendre la main", "Take control") : tr("Ouvrir le navigateur", "Open browser"),
                            systemImage: msg.takeoverRequested ? "hand.tap.fill" : "safari"
                        )
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(RuzuTheme.onInk)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(msg.takeoverRequested ? RuzuTheme.accent : RuzuTheme.jade)
                }
                .padding(12)
                .background(surfaceVariant.opacity(0.68), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .strokeBorder(msg.takeoverRequested ? RuzuTheme.accent.opacity(0.65) : RuzuTheme.lineStrong, lineWidth: 1)
                )
            }
        }
        .padding(15)
        .frame(maxWidth: .infinity, alignment: .leading)
        .ruzuGlassCard(.card, cornerRadius: 20)
    }

    // MARK: - Active Sentinel Sessions Banner

    private var sentinelSessionsBanner: some View {
        TimelineView(.periodic(from: .now, by: 1.0)) { context in
            let nowEpoch = context.date.timeIntervalSince1970
            let activeSessions = viewModel.sentinelSessions.filter { session in
                if session.expiresAt > 0 {
                    return (Double(session.expiresAt) / 1000.0) > nowEpoch
                }
                return session.remainingSeconds > 0
            }
            if !activeSessions.isEmpty {
                VStack(spacing: 6) {
                    ForEach(activeSessions) { session in
                        let remaining: Int = {
                            if session.expiresAt > 0 {
                                return max(0, Int((Double(session.expiresAt) / 1000.0) - nowEpoch))
                            }
                            return max(0, session.remainingSeconds)
                        }()
                        HStack(spacing: 9) {
                            Image(systemName: "lock.shield.fill")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(RuzuTheme.accent)
                                .ruzuBreatheOrPulse(isActive: true)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(tr("Sentinel actif · \(session.displayName)", "Sentinel active · \(session.displayName)"))
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(RuzuTheme.textHi)
                                    .lineLimit(1)
                                Text(tr(
                                    "Autorisation temporaire · \(Self.formatCountdown(remaining)) restantes",
                                    "Temporary approval · \(Self.formatCountdown(remaining)) left"
                                ))
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(RuzuTheme.textMuted)
                                    .contentTransition(.numericText())
                            }
                            Spacer()
                            Button {
                                warningFeedbackTrigger += 1
                                Task { await viewModel.revokeSentinelSession(connectorId: session.connectorId) }
                            } label: {
                                Text(tr("Révoquer", "Revoke"))
                                    .font(.caption2.weight(.semibold))
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 5)
                                    .background(RuzuTheme.seal.opacity(0.20), in: Capsule())
                                    .foregroundStyle(RuzuTheme.accent)
                                    .overlay(Capsule().strokeBorder(RuzuTheme.accent.opacity(0.45), lineWidth: 1))
                            }
                            .buttonStyle(RuzuSpringButtonStyle())
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 9)
                        .ruzuGlassCard(.sentinelAccent, cornerRadius: 16)
                    }
                }
            }
        }
    }

    // MARK: - In-Chat ACP Engine Auth Recovery Banner

    private func engineAuthRecoveryBanner(_ alert: EngineAuthRequiredAlert) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: "exclamationmark.shield.fill")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(RuzuTheme.accent)
                    .padding(.top, 2)
                VStack(alignment: .leading, spacing: 2) {
                    Text(tr("\(alert.engineName) nécessite une connexion", "\(alert.engineName) requires sign-in"))
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(RuzuTheme.textHi)
                    Text(tr(
                        "Connecte ton compte sur ton serveur privé ou reviens sur AGY pour continuer.",
                        "Sign in on your private server or switch back to AGY to keep chatting."
                    ))
                    .font(.caption2)
                    .foregroundStyle(RuzuTheme.textMuted)
                }
                Spacer(minLength: 4)
                Button {
                    selectionFeedbackTrigger += 1
                    viewModel.engineAuthRequired = nil
                } label: {
                    Image(systemName: "xmark")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(RuzuTheme.textMuted)
                        .frame(width: 24, height: 24)
                        .contentShape(Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(tr("Fermer l'alerte", "Dismiss alert"))
            }

            HStack(spacing: 8) {
                Button {
                    selectionFeedbackTrigger += 1
                    viewModel.openEngineSignInFromBanner(alert)
                } label: {
                    Label(
                        tr("Connecter \(alert.engineName)", "Sign in to \(alert.engineName)"),
                        systemImage: "person.badge.key.fill"
                    )
                    .font(.caption2.weight(.semibold))
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(RuzuTheme.jade, in: Capsule())
                    .foregroundStyle(RuzuTheme.onInk)
                    .contentShape(Capsule())
                }
                .buttonStyle(RuzuSpringButtonStyle())
                .accessibilityIdentifier("ruzu.thread.engineAuthConnectButton")

                if alert.engineId != "agy" {
                    Button {
                        selectionFeedbackTrigger += 1
                        Task { await viewModel.switchBackToAgyFromBanner() }
                    } label: {
                        Text(tr("Revenir sur AGY", "Switch to AGY"))
                            .font(.caption2.weight(.semibold))
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(RuzuTheme.elevated, in: Capsule())
                            .foregroundStyle(RuzuTheme.textHi)
                            .overlay(Capsule().strokeBorder(RuzuTheme.lineStrong, lineWidth: 1))
                            .contentShape(Capsule())
                    }
                    .buttonStyle(RuzuSpringButtonStyle())
                    .accessibilityIdentifier("ruzu.thread.engineAuthSwitchAgyButton")
                }

                Spacer(minLength: 0)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .ruzuGlassCard(.sentinelAccent, cornerRadius: 16)
        .accessibilityIdentifier("ruzu.thread.engineAuthBanner")
    }

    // MARK: - Live Streaming Card

    private var streamingCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                RuzuMascot(
                    size: 28,
                    state: streamingMascotState,
                    showSealBackground: false
                )
                Text(liveStatusLabel)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(RuzuTheme.textMuted)
                    .lineLimit(1)
                    .contentTransition(.interpolate)
                Spacer()
                if !viewModel.streamingTools.isEmpty {
                    Button {
                        selectionFeedbackTrigger += 1
                        withAnimation(RuzuMotion.resolve(RuzuMotion.spatialFast, reduceMotion: reduceMotion)) {
                            isTimelineExpanded.toggle()
                        }
                    } label: {
                        HStack(spacing: 4) {
                            Text(tr(
                                "\(viewModel.streamingTools.count) étape\(viewModel.streamingTools.count > 1 ? "s" : "")",
                                "\(viewModel.streamingTools.count) step\(viewModel.streamingTools.count == 1 ? "" : "s")"
                            ))
                                .font(.caption2.weight(.semibold))
                                .contentTransition(.numericText())
                            Image(systemName: "chevron.down")
                                .font(.caption2.weight(.semibold))
                                .rotationEffect(.degrees(isTimelineExpanded ? 180 : 0))
                        }
                        .foregroundStyle(RuzuTheme.jade)
                        .padding(.horizontal, 9)
                        .padding(.vertical, 4)
                        .background(RuzuTheme.positiveTint, in: Capsule())
                    }
                    .buttonStyle(RuzuSpringButtonStyle())
                }
            }

            if isTimelineExpanded && !viewModel.streamingTools.isEmpty {
                VStack(alignment: .leading, spacing: 7) {
                    ForEach(viewModel.streamingTools) { tool in
                        HStack(spacing: 8) {
                            toolStatusIcon(tool.status)
                                .frame(width: 20, height: 16)
                            Text(Self.humanSummary(for: tool))
                                .font(.caption)
                                .foregroundStyle(RuzuTheme.textHi)
                                .lineLimit(2)
                            Spacer()
                            if let ms = tool.durationMs, ms >= 0 {
                                Text(Self.formatDuration(ms))
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(RuzuTheme.textMuted)
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 2)
                                    .background(surfaceVariant.opacity(0.8), in: Capsule())
                            }
                        }
                    }
                }
                .padding(10)
                .background(surfaceVariant.opacity(0.55), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .transition(.opacity.combined(with: .scale(scale: 0.98, anchor: .top)))
            }

            if viewModel.isBrowserToolActive || viewModel.liveBrowserPreviewImage != nil || viewModel.isLiveBrowserPreviewRedacted {
                liveBrowserMiniPreview
            }

            if !viewModel.streamingText.isEmpty {
                Text(viewModel.streamingText)
                    .font(.body)
                    .foregroundStyle(RuzuTheme.textHi)
            }
        }
        .padding(15)
        .frame(maxWidth: .infinity, alignment: .leading)
        .ruzuGlassCard(.card, cornerRadius: 20)
    }

    @ViewBuilder
    private var liveBrowserMiniPreview: some View {
        Button {
            selectionFeedbackTrigger += 1
            viewModel.isLiveBrowserOpen = true
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 6) {
                    Image(systemName: viewModel.isLiveBrowserPreviewRedacted ? "lock.shield.fill" : "globe")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(viewModel.isLiveBrowserPreviewRedacted ? RuzuTheme.accent : RuzuTheme.jade)
                        .ruzuBreatheOrPulse(isActive: viewModel.isBrowserToolActive)
                    Text(viewModel.isLiveBrowserPreviewRedacted
                        ? tr("Aperçu protégé (Confidentialité)", "Protected preview (Privacy mode)")
                        : tr("Navigateur en direct", "Live browser"))
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(RuzuTheme.textHi)
                    Spacer()
                    Text(tr("Ouvrir →", "Open →"))
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(RuzuTheme.jade)
                }

                if viewModel.isLiveBrowserPreviewRedacted {
                    HStack(spacing: 8) {
                        Image(systemName: "eye.slash.fill")
                            .foregroundStyle(RuzuTheme.accent)
                        Text(tr(
                            "Capture masquée automatiquement pendant une validation coffre / mot de passe.",
                            "Preview automatically hidden during a vault or password approval."
                        ))
                            .font(.caption2)
                            .foregroundStyle(RuzuTheme.textMuted)
                            .multilineTextAlignment(.leading)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(10)
                    .background(RuzuTheme.shell.opacity(0.8), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                } else if let previewImg = viewModel.liveBrowserPreviewImage {
                    Image(uiImage: previewImg)
                        .resizable()
                        .scaledToFill()
                        .frame(maxWidth: .infinity)
                        .frame(height: 132)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .strokeBorder(RuzuTheme.lineStrong, lineWidth: 0.85)
                        )
                } else {
                    HStack(spacing: 8) {
                        RuzuSealSpinner(size: 16, tint: RuzuTheme.jade)
                        Text(tr("Capture de la page active en cours…", "Capturing active page…"))
                            .font(.caption2)
                            .foregroundStyle(RuzuTheme.textMuted)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(10)
                    .background(RuzuTheme.shell.opacity(0.8), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
            }
            .padding(10)
            .background(surfaceVariant.opacity(0.62), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(
                        viewModel.isLiveBrowserPreviewRedacted ? RuzuTheme.accent.opacity(0.45) : RuzuTheme.lineStrong,
                        lineWidth: 0.85
                    )
            )
        }
        .buttonStyle(RuzuSpringButtonStyle())
    }

    @ViewBuilder
    private func toolStatusIcon(_ status: String) -> some View {
        switch status.lowercased() {
        case "running", "in_progress", "pending":
            RuzuInlineDots(tint: RuzuTheme.jade, dotSize: 3.5)
        case "waiting_sentinel", "waiting":
            Image(systemName: "lock.shield.fill")
                .font(.caption)
                .foregroundStyle(RuzuTheme.accent)
                .ruzuBreatheOrPulse(isActive: true)
        case "error", "failed":
            Image(systemName: "xmark.circle.fill")
                .font(.caption)
                .foregroundStyle(.red)
        default:
            Image(systemName: "checkmark.circle.fill")
                .font(.caption)
                .foregroundStyle(RuzuTheme.jade)
                .contentTransition(.symbolEffect(.replace))
        }
    }

    private var liveStatusLabel: String {
        guard let tool = viewModel.streamingTools.last else { return tr("Ruzu réfléchit…", "Ruzu is thinking…") }
        if let summary = tool.summary?.trimmingCharacters(in: .whitespacesAndNewlines), !summary.isEmpty {
            return summary
        }
        return Self.humanSummary(for: tool)
    }

    static func humanSummary(for tool: ToolEventRecord) -> String {
        if let summary = tool.summary?.trimmingCharacters(in: .whitespacesAndNewlines), !summary.isEmpty {
            return summary
        }
        let n = tool.name.lowercased()
        if n.contains("web_fetch") { return tr("Lecture de la page web", "Reading web page") }
        if n.contains("gmail_send") || n.contains("email_send") { return tr("Préparation de l'envoi d'email", "Preparing email") }
        if n.contains("gmail_") || n.contains("email_") { return tr("Consultation de tes emails", "Checking your emails") }
        if n.contains("gcal_") { return tr("Consultation de ton agenda", "Checking your calendar") }
        if n.contains("gdrive_") || n.contains("gdocs_") || n.contains("gsheets_") { return tr("Accès à Google Drive", "Accessing Google Drive") }
        if n.contains("memory_") || n.contains("profile_") { return tr("Mise à jour de ta mémoire", "Updating your memory") }
        if n.contains("history_search") { return tr("Recherche dans tes fils passés", "Searching past threads") }
        if n.contains("routine_") || n.contains("watcher_") || n.contains("reminder_") { return tr("Planification de veille", "Scheduling watcher") }
        if n.contains("artifact_") { return tr("Préparation du fichier", "Preparing file") }
        if n.hasPrefix("mcp_") { return tr("Appel d'un service connecté", "Calling connected service") }
        if n.contains("browser") || n.contains("playwright") || n.contains("navigate") { return tr("Navigation sur le web", "Browsing the web") }
        return tr("Action en cours", "Running action")
    }

    static func formatDuration(_ ms: Int64) -> String {
        if ms < 1000 { return "\(ms) ms" }
        let secs = Double(ms) / 1000.0
        return String(format: "%.1f s", secs)
    }

    static func formatCountdown(_ totalSeconds: Int) -> String {
        let clamped = max(0, totalSeconds)
        let mins = clamped / 60
        let secs = clamped % 60
        return String(format: "%02d:%02d", mins, secs)
    }

    static func isSameCalendarDay(_ tsA: Int64, _ tsB: Int64) -> Bool {
        let dateA = Date(timeIntervalSince1970: Double(tsA) / 1000.0)
        let dateB = Date(timeIntervalSince1970: Double(tsB) / 1000.0)
        return Calendar.current.isDate(dateA, inSameDayAs: dateB)
    }

    static func formatDayLabel(_ tsMs: Int64) -> String {
        let date = Date(timeIntervalSince1970: Double(tsMs) / 1000.0)
        let cal = Calendar.current
        if cal.isDateInToday(date) { return tr("Aujourd'hui", "Today") }
        if cal.isDateInYesterday(date) { return tr("Hier", "Yesterday") }
        let df = DateFormatter()
        df.locale = Locale(identifier: L10n.isFr ? "fr_FR" : "en_US")
        let sameYear = cal.component(.year, from: date) == cal.component(.year, from: Date())
        df.dateFormat = sameYear
            ? (L10n.isFr ? "d MMM" : "MMM d")
            : (L10n.isFr ? "d MMM yyyy" : "MMM d, yyyy")
        return df.string(from: date)
    }

    // MARK: - Floating Glass Composer Dock (Continuous Messaging — NO Stop Button)

    private var composerDock: some View {
        VStack(spacing: 8) {
            if viewModel.voiceAutoReadEnabled {
                HStack(spacing: 8) {
                    Image(systemName: speaker.isSpeaking ? "speaker.wave.3.fill" : "waveform")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(RuzuTheme.jade)
                        .contentTransition(.symbolEffect(.replace))
                        .ruzuVariableColor(isActive: speaker.isSpeaking)
                    Text(speaker.isSpeaking
                        ? tr("Lecture vocale en cours…", "Speaking…")
                        : tr("Mode Voix actif · lecture auto des réponses", "Voice Mode active · auto-reading replies"))
                        .font(.caption2.weight(.medium))
                        .foregroundStyle(RuzuTheme.textHi)
                        .lineLimit(1)
                    Spacer()
                    if speaker.isSpeaking {
                        Button(tr("Stop", "Stop")) {
                            selectionFeedbackTrigger += 1
                            speaker.stop()
                        }
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(RuzuTheme.accent)
                    } else {
                        Button(tr("Désactiver", "Turn off")) {
                            selectionFeedbackTrigger += 1
                            viewModel.voiceAutoReadEnabled = false
                            speaker.stop()
                        }
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(RuzuTheme.textMuted)
                    }
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .ruzuGlassCapsule(.subtlePill)
                .padding(.horizontal, 14)
                .transition(RuzuMotion.insertionTransition(reduceMotion: reduceMotion))
            }

            if !viewModel.pendingImages.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(Array(viewModel.pendingImages.enumerated()), id: \.offset) { idx, att in
                            ZStack(alignment: .topTrailing) {
                                if let data = Data(base64Encoded: att.data),
                                   let uiImage = UIImage(data: data) {
                                    Image(uiImage: uiImage)
                                        .resizable()
                                        .scaledToFill()
                                        .frame(width: 56, height: 56)
                                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                                .strokeBorder(RuzuTheme.lineStrong, lineWidth: 0.85)
                                        )
                                }
                                Button {
                                    selectionFeedbackTrigger += 1
                                    viewModel.pendingImages.remove(at: idx)
                                } label: {
                                    Image(systemName: "xmark.circle.fill")
                                        .foregroundStyle(.white, Color.black.opacity(0.75))
                                }
                                .offset(x: 4, y: -4)
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 4)
                }
                .transition(RuzuMotion.insertionTransition(reduceMotion: reduceMotion))
            }

            HStack(alignment: .bottom, spacing: 6) {
                PhotosPicker(selection: $pickerItems, maxSelectionCount: 4, matching: .images) {
                    Image(systemName: "photo.badge.plus")
                        .font(.title3)
                        .foregroundStyle(RuzuTheme.textMuted)
                        .frame(width: 34, height: 36)
                }
                .onChange(of: pickerItems) { _, newItems in
                    Task {
                        await viewModel.loadPickedPhotos(newItems)
                        pickerItems = []
                    }
                }

                Button {
                    handleVoiceDictationTap()
                } label: {
                    Image(systemName: speech.isRecording ? "mic.fill" : "mic")
                        .font(.title3)
                        .foregroundStyle(speech.isRecording ? RuzuTheme.accent : RuzuTheme.textMuted)
                        .contentTransition(.symbolEffect(.replace))
                        .ruzuBreatheOrPulse(isActive: speech.isRecording)
                        .frame(width: 32, height: 36)
                }
                .buttonStyle(RuzuSpringButtonStyle())

                Button {
                    selectionFeedbackTrigger += 1
                    withAnimation(RuzuMotion.resolve(RuzuMotion.spatialFast, reduceMotion: reduceMotion)) {
                        viewModel.voiceAutoReadEnabled.toggle()
                    }
                    if !viewModel.voiceAutoReadEnabled {
                        speaker.stop()
                    }
                } label: {
                    Image(systemName: viewModel.voiceAutoReadEnabled ? "waveform.circle.fill" : "waveform.circle")
                        .font(.title3)
                        .foregroundStyle(viewModel.voiceAutoReadEnabled ? RuzuTheme.jade : RuzuTheme.textMuted)
                        .contentTransition(.symbolEffect(.replace))
                        .ruzuVariableColor(isActive: speaker.isSpeaking)
                        .frame(width: 32, height: 36)
                }
                .buttonStyle(RuzuSpringButtonStyle())
                .accessibilityLabel(
                    viewModel.voiceAutoReadEnabled
                        ? tr("Désactiver la lecture vocale automatique", "Disable automatic voice playback")
                        : tr("Activer la lecture vocale automatique", "Enable automatic voice playback")
                )

                TextField(tr("Écrire à Ruzu…", "Message Ruzu…"), text: $draft, axis: .vertical)
                    .lineLimit(1 ... 5)
                    .font(.body)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 8)
                    .foregroundStyle(RuzuTheme.textHi)
                    .accessibilityIdentifier("ruzu.composer.input")

                let canSend = !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                    !viewModel.pendingImages.isEmpty
                Button {
                    let toSend = draft
                    draft = ""
                    speech.stop()
                    sendFeedbackTrigger += 1
                    Task { await viewModel.sendMessage(toSend) }
                } label: {
                    Image(systemName: "arrow.up")
                        .font(.subheadline.weight(.bold))
                        .ruzuBounceUp(value: sendFeedbackTrigger)
                        .frame(width: 36, height: 36)
                        .background(
                            canSend ? RuzuTheme.textHi : surfaceVariant.opacity(0.75),
                            in: Circle()
                        )
                        .foregroundStyle(canSend ? RuzuTheme.onInk : RuzuTheme.textMuted.opacity(0.75))
                        .scaleEffect((canSend || reduceMotion) ? 1.0 : 0.90)
                        .animation(
                            RuzuMotion.resolve(RuzuMotion.spatialFast, reduceMotion: reduceMotion),
                            value: canSend
                        )
                }
                .buttonStyle(RuzuSpringButtonStyle(pressedScale: 0.90))
                .disabled(!canSend)
                .accessibilityLabel(tr("Envoyer", "Send"))
                .accessibilityIdentifier("ruzu.composer.send")
            }
            .padding(.horizontal, 8)
            .padding(.vertical, 6)
            .ruzuGlassCard(.floatingBar, cornerRadius: 26, interactive: true)
            .padding(.horizontal, 12)
            .padding(.bottom, 8)
        }
        .animation(
            RuzuMotion.resolve(RuzuMotion.spatialDefault, reduceMotion: reduceMotion),
            value: viewModel.voiceAutoReadEnabled
        )
        .animation(
            RuzuMotion.resolve(RuzuMotion.spatialDefault, reduceMotion: reduceMotion),
            value: viewModel.pendingImages.count
        )
    }

    // MARK: - Helpers

    @MainActor
    private func triggerHeaderCelebration() {
        happyTask?.cancel()
        successFeedbackTrigger += 1
        headerMascotState = .happy
        happyTask = Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(680))
            guard !Task.isCancelled else { return }
            headerMascotState = .idle
        }
    }

    private func consumePendingSharedText() {
        guard let shared = viewModel.pendingSharedText?.trimmingCharacters(in: .whitespacesAndNewlines),
              !shared.isEmpty else {
            return
        }
        if draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            draft = shared
        } else {
            draft = "\(draft)\n\(shared)"
        }
        viewModel.pendingSharedText = nil
    }

    private func triggerVoiceDictationIfRequested() {
        guard viewModel.shouldStartVoiceDictation else { return }
        viewModel.shouldStartVoiceDictation = false
        if !speech.isRecording {
            handleVoiceDictationTap()
        }
    }

    private func handleVoiceDictationTap() {
        if speech.isRecording {
            speech.stop()
            return
        }
        if AVAudioApplication.shared.recordPermission == .denied {
            voicePermissionMessage = tr(
                "L'accès au microphone a été refusé. Active-le dans les réglages iOS pour dicter tes messages.",
                "Microphone access was denied. Enable it in iOS Settings to dictate your messages."
            )
            showVoicePermissionAlert = true
            return
        }
        let speechStatus = SFSpeechRecognizer.authorizationStatus()
        if speechStatus == .denied || speechStatus == .restricted {
            voicePermissionMessage = tr(
                "La reconnaissance vocale est désactivée pour Ruzu. Active-la dans les réglages iOS pour dicter tes messages.",
                "Speech recognition is disabled for Ruzu. Enable it in iOS Settings to dictate your messages."
            )
            showVoicePermissionAlert = true
            return
        }
        speaker.stop()
        speech.errorMessage = nil
        speech.toggleRecording { text in
            draft = text
        }
    }

    private func scrollToBottom(_ proxy: ScrollViewProxy) {
        let anim = RuzuMotion.resolve(RuzuMotion.spatialDefault, reduceMotion: reduceMotion)
        if viewModel.isSending {
            withAnimation(anim) { proxy.scrollTo("streaming", anchor: .bottom) }
        } else if !viewModel.messages.isEmpty {
            withAnimation(anim) { proxy.scrollTo("thread-bottom-anchor", anchor: .bottom) }
        }
    }
}

private struct CompletedToolTimelineView: View {
    let tools: [ToolEventRecord]
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var expanded = false

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Button {
                withAnimation(RuzuMotion.resolve(RuzuMotion.spatialFast, reduceMotion: reduceMotion)) {
                    expanded.toggle()
                }
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "list.bullet.rectangle.portrait")
                        .font(.caption2)
                        .foregroundStyle(RuzuTheme.jade)
                    Text(tr(
                        "\(tools.count) étape\(tools.count > 1 ? "s" : "") exécutée\(tools.count > 1 ? "s" : "")",
                        "\(tools.count) step\(tools.count == 1 ? "" : "s") completed"
                    ))
                        .font(.caption2.weight(.medium))
                        .foregroundStyle(RuzuTheme.textMuted)
                    Spacer()
                    Image(systemName: "chevron.down")
                        .font(.caption2)
                        .foregroundStyle(RuzuTheme.textMuted)
                        .rotationEffect(.degrees(expanded ? 180 : 0))
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(RuzuTheme.elevated.opacity(0.62), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
            .buttonStyle(RuzuSpringButtonStyle())

            if expanded {
                VStack(alignment: .leading, spacing: 5) {
                    ForEach(tools) { tool in
                        HStack(spacing: 6) {
                            Image(systemName: tool.status == "error" ? "xmark.circle.fill" : "checkmark.circle.fill")
                                .font(.caption2)
                                .foregroundStyle(tool.status == "error" ? .red : RuzuTheme.jade)
                            Text(ThreadView.humanSummary(for: tool))
                                .font(.caption2)
                                .foregroundStyle(RuzuTheme.textHi)
                                .lineLimit(2)
                            Spacer()
                            if let ms = tool.durationMs, ms >= 0 {
                                Text(ThreadView.formatDuration(ms))
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(RuzuTheme.textMuted)
                            }
                        }
                    }
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 7)
                .background(RuzuTheme.shell.opacity(0.58), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .transition(.opacity.combined(with: .scale(scale: 0.98, anchor: .top)))
            }
        }
    }
}
