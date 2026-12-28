import AVFoundation
import PhotosUI
import Speech
import SwiftUI
import UIKit

struct ThreadView: View {
    @Bindable var viewModel: DotViewModel
    @State private var speech = SpeechTranscriber()
    @State private var speaker = VoiceSpeaker()
    @State private var draft = ""
    @State private var pickerItems: [PhotosPickerItem] = []
    @State private var showVoicePermissionAlert = false
    @State private var voicePermissionMessage = ""
    @State private var isTimelineExpanded = true

    private let bg = RuzuTheme.bg
    private let surface = RuzuTheme.card
    private let surfaceVariant = RuzuTheme.elevated

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if viewModel.config.isDemoMode {
                    Button {
                        viewModel.exitToOnboarding()
                    } label: {
                        HStack {
                            Text(tr("Mode démo · Essaie « Connecte-moi à ElevenLabs »", "Demo mode · Try \"Connect me to ElevenLabs\""))
                                .font(.caption2)
                                .foregroundStyle(RuzuTheme.textHi)
                                .lineLimit(1)
                            Spacer()
                            Text(tr("Connecter mon serveur →", "Connect my server →"))
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(RuzuTheme.jade)
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(RuzuTheme.jadeTint)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(RuzuTheme.jadeBorder, lineWidth: 1))
                    }
                    .padding(.horizontal, 14)
                    .padding(.top, 8)
                }

                if !viewModel.sentinelSessions.isEmpty {
                    sentinelSessionsBanner
                        .padding(.horizontal, 14)
                        .padding(.top, 8)
                }

                if viewModel.messages.isEmpty && !viewModel.isSending && !viewModel.hasLoadedMessages {
                    VStack {
                        Spacer()
                        RuzuOrb(size: 38, thinking: true, showSealBackground: false)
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
                                            ProgressView()
                                                .controlSize(.small)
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
                                                .font(.caption2)
                                                .foregroundStyle(RuzuTheme.textMuted)
                                                .padding(.horizontal, 10)
                                                .padding(.vertical, 3)
                                                .background(surfaceVariant)
                                                .clipShape(Capsule())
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
                                    streamingCard.id("streaming")
                                }
                            }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 12)
                        }
                        .defaultScrollAnchor(.bottom)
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
                    }
                }

                composerBar
            }
            .background(bg.ignoresSafeArea())
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(surface, for: .navigationBar)
            .toolbarBackground(.visible, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    HStack(spacing: 8) {
                        Circle()
                            .fill(statusColor)
                            .frame(width: 8, height: 8)
                        VStack(alignment: .leading, spacing: 1) {
                            Text("Ruzu")
                                .font(.headline)
                                .foregroundStyle(RuzuTheme.textHi)
                            if viewModel.wsState != .connected && !viewModel.config.isDemoMode {
                                Text(statusSubtitle)
                                    .font(.caption2)
                                    .foregroundStyle(RuzuTheme.textMuted)
                            }
                        }
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        viewModel.isSettingsOpen = true
                    } label: {
                        Image(systemName: "gearshape")
                    }
                }
            }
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
                    onTakeoverDone: {
                        Task {
                            if viewModel.isGoogleSignInFlow {
                                await viewModel.finishGoogleSignIn()
                            } else {
                                await viewModel.notifyTakeoverDone()
                            }
                        }
                    },
                    onClose: {
                        if viewModel.isGoogleSignInFlow {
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
                VaultApprovalSheet(approval: approval, viewModel: viewModel)
            }
            .sheet(isPresented: $viewModel.isRoutinesOpen) {
                RoutinesSheet(viewModel: viewModel)
            }
            .sheet(isPresented: $viewModel.isSettingsOpen) {
                SettingsSheet(viewModel: viewModel)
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
            .onDisappear {
                speaker.stop()
            }
        }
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

    private var welcomeView: some View {
        VStack(spacing: 16) {
            Spacer()
            RuzuOrb(size: 64, thinking: false, showSealBackground: false)
            Text(tr("Ruzu est prêt", "Ruzu is ready"))
                .font(.headline)
                .foregroundStyle(RuzuTheme.textHi)
            Text(tr(
                "Ton gardien IA dans ta maison numérique privée. Connecte tes services, automatise tes tâches et garde toujours le contrôle.",
                "Your AI Keeper in your private digital home. Connect your services, automate your tasks, and always stay in control."
            ))
                .font(.caption)
                .foregroundStyle(RuzuTheme.textMuted)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 28)

            VStack(spacing: 8) {
                starterButton(tr("Connecte-moi à ElevenLabs", "Connect me to ElevenLabs"))
                starterButton(tr("Résume les actualités tech du jour", "Summarize today's tech news"))
            }
            .padding(.horizontal, 20)
            Spacer()
        }
    }

    private func starterButton(_ prompt: String) -> some View {
        Button {
            Task { await viewModel.sendMessage(prompt) }
        } label: {
            Text(prompt)
                .font(.subheadline)
                .foregroundStyle(RuzuTheme.textHi)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(14)
                .background(surface.ignoresSafeArea(edges: .bottom))
                .clipShape(RoundedRectangle(cornerRadius: 14))
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(RuzuTheme.lineStrong, lineWidth: 1))
        }
    }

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
                                        .clipShape(RoundedRectangle(cornerRadius: 10))
                                }
                            }
                        }
                    }
                }
                Text(msg.text)
                    .font(.body)
                    .foregroundStyle(RuzuTheme.textHi)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(surfaceVariant)
                    .clipShape(RoundedRectangle(cornerRadius: 18))
                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(RuzuTheme.lineStrong, lineWidth: 1))

                if let delivery, ["sending", "steered", "queued", "held_approval", "cancelled"].contains(delivery) {
                    HStack(spacing: 6) {
                        switch delivery {
                        case "sending":
                            Text(tr("Envoi…", "Sending…"))
                                .font(.caption2)
                                .foregroundStyle(RuzuTheme.textMuted)
                        case "steered":
                            Text(tr("⚡ Transmis en direct", "⚡ Sent live"))
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(RuzuTheme.jade)
                        case "queued":
                            Text(tr("En file · au tour suivant", "Queued · next turn"))
                                .font(.caption2.weight(.medium))
                                .foregroundStyle(RuzuTheme.textHi)
                            if let queueEntry {
                                Button(tr("Prioriser", "Prioritize")) {
                                    Task { await viewModel.prioritizeQueuedMessage(queueEntry.id) }
                                }
                                .font(.caption2.weight(.semibold))
                                .padding(.horizontal, 8)
                                .padding(.vertical, 3)
                                .background(surfaceVariant)
                                .foregroundStyle(RuzuTheme.textHi)
                                .clipShape(Capsule())
                                .overlay(Capsule().stroke(RuzuTheme.lineStrong, lineWidth: 1))

                                Button("×") {
                                    Task { await viewModel.cancelQueuedMessage(queueEntry.id) }
                                }
                                .font(.caption2.weight(.semibold))
                                .padding(.horizontal, 7)
                                .padding(.vertical, 3)
                                .foregroundStyle(RuzuTheme.textMuted)
                                .clipShape(Capsule())
                                .overlay(Capsule().stroke(RuzuTheme.lineStrong, lineWidth: 1))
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
                    speaker.toggleSpeak(text: msg.text, messageId: msg.id)
                } label: {
                    Image(systemName: isThisSpeaking ? "stop.circle.fill" : "speaker.wave.2")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(isThisSpeaking ? RuzuTheme.accent : RuzuTheme.textMuted)
                        .padding(6)
                        .background(surfaceVariant.opacity(0.85))
                        .clipShape(Circle())
                }
                .buttonStyle(.plain)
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
                                viewModel.memoryActivityInitialTab = 2
                                viewModel.isMemoryActivityOpen = true
                            } label: {
                                Label(art.title, systemImage: "doc.fill")
                                    .font(.caption.weight(.medium))
                                    .foregroundStyle(RuzuTheme.textHi)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(surfaceVariant)
                                    .clipShape(Capsule())
                                    .overlay(Capsule().stroke(RuzuTheme.lineStrong, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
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
                .background(surfaceVariant)
                .clipShape(RoundedRectangle(cornerRadius: 14))
                .overlay(
                    RoundedRectangle(cornerRadius: 14)
                        .stroke(msg.takeoverRequested ? Color.orange : RuzuTheme.lineStrong, lineWidth: 1)
                )
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(surface.ignoresSafeArea(edges: .bottom))
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).stroke(RuzuTheme.line, lineWidth: 1))
    }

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
                        HStack(spacing: 8) {
                            Image(systemName: "lock.shield.fill")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(RuzuTheme.accent)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(tr("Sentinel actif · \(session.displayName)", "Sentinel active · \(session.displayName)"))
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(RuzuTheme.textHi)
                                    .lineLimit(1)
                                Text(tr(
                                    "Autorisation temporaire · \(Self.formatCountdown(remaining)) restantes",
                                    "Temporary approval · \(Self.formatCountdown(remaining)) left"
                                ))
                                    .font(.caption2)
                                    .foregroundStyle(RuzuTheme.textMuted)
                            }
                            Spacer()
                            Button(tr("Révoquer", "Revoke")) {
                                Task { await viewModel.revokeSentinelSession(connectorId: session.connectorId) }
                            }
                            .font(.caption2.weight(.semibold))
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(RuzuTheme.seal.opacity(0.22))
                            .foregroundStyle(RuzuTheme.accent)
                            .clipShape(Capsule())
                            .overlay(Capsule().stroke(RuzuTheme.accent.opacity(0.45), lineWidth: 1))
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(RuzuTheme.card)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(RuzuTheme.accent.opacity(0.35), lineWidth: 1))
                    }
                }
            }
        }
    }

    private var streamingCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                RuzuOrb(size: 24, thinking: true, showSealBackground: false)
                Text(liveStatusLabel)
                    .font(.subheadline)
                    .foregroundStyle(RuzuTheme.textMuted)
                    .lineLimit(1)
                Spacer()
                if !viewModel.streamingTools.isEmpty {
                    Button {
                        withAnimation(.easeInOut(duration: 0.2)) {
                            isTimelineExpanded.toggle()
                        }
                    } label: {
                        HStack(spacing: 4) {
                            Text(tr(
                                "\(viewModel.streamingTools.count) étape\(viewModel.streamingTools.count > 1 ? "s" : "")",
                                "\(viewModel.streamingTools.count) step\(viewModel.streamingTools.count == 1 ? "" : "s")"
                            ))
                                .font(.caption2.weight(.medium))
                            Image(systemName: isTimelineExpanded ? "chevron.up" : "chevron.down")
                                .font(.caption2.weight(.semibold))
                        }
                        .foregroundStyle(RuzuTheme.jade)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(RuzuTheme.positiveTint)
                        .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }

            if isTimelineExpanded && !viewModel.streamingTools.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(viewModel.streamingTools) { tool in
                        HStack(spacing: 8) {
                            toolStatusIcon(tool.status)
                                .frame(width: 16, height: 16)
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
                                    .background(surfaceVariant)
                                    .clipShape(Capsule())
                            }
                        }
                    }
                }
                .padding(10)
                .background(surfaceVariant.opacity(0.7))
                .clipShape(RoundedRectangle(cornerRadius: 12))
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
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(surface.ignoresSafeArea(edges: .bottom))
        .clipShape(RoundedRectangle(cornerRadius: 18))
    }

    @ViewBuilder
    private var liveBrowserMiniPreview: some View {
        Button {
            viewModel.isLiveBrowserOpen = true
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 6) {
                    Image(systemName: viewModel.isLiveBrowserPreviewRedacted ? "lock.shield.fill" : "globe")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(viewModel.isLiveBrowserPreviewRedacted ? RuzuTheme.accent : RuzuTheme.jade)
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
                    .background(RuzuTheme.shell)
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                } else if let previewImg = viewModel.liveBrowserPreviewImage {
                    Image(uiImage: previewImg)
                        .resizable()
                        .scaledToFill()
                        .frame(maxWidth: .infinity)
                        .frame(height: 132)
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(RuzuTheme.lineStrong, lineWidth: 1))
                } else {
                    HStack(spacing: 8) {
                        ProgressView()
                            .controlSize(.small)
                        Text(tr("Capture de la page active en cours…", "Capturing active page…"))
                            .font(.caption2)
                            .foregroundStyle(RuzuTheme.textMuted)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(10)
                    .background(RuzuTheme.shell)
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                }
            }
            .padding(10)
            .background(surfaceVariant)
            .clipShape(RoundedRectangle(cornerRadius: 12))
            .overlay(RoundedRectangle(cornerRadius: 12).stroke(RuzuTheme.lineStrong, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder
    private func toolStatusIcon(_ status: String) -> some View {
        switch status.lowercased() {
        case "running", "in_progress", "pending":
            ProgressView()
                .controlSize(.mini)
        case "waiting_sentinel", "waiting":
            Image(systemName: "lock.shield.fill")
                .font(.caption)
                .foregroundStyle(RuzuTheme.accent)
        case "error", "failed":
            Image(systemName: "xmark.circle.fill")
                .font(.caption)
                .foregroundStyle(.red)
        default:
            Image(systemName: "checkmark.circle.fill")
                .font(.caption)
                .foregroundStyle(RuzuTheme.jade)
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

    private var composerBar: some View {
        VStack(spacing: 8) {
            Rectangle()
                .fill(RuzuTheme.line)
                .frame(height: 1)

            if viewModel.voiceAutoReadEnabled {
                HStack(spacing: 8) {
                    Image(systemName: speaker.isSpeaking ? "speaker.wave.3.fill" : "waveform")
                        .font(.caption)
                        .foregroundStyle(RuzuTheme.jade)
                    Text(speaker.isSpeaking
                        ? tr("Lecture vocale en cours…", "Speaking…")
                        : tr("Mode Voix actif · lecture auto des réponses", "Voice Mode active · auto-reading replies"))
                        .font(.caption2.weight(.medium))
                        .foregroundStyle(RuzuTheme.textHi)
                        .lineLimit(1)
                    Spacer()
                    if speaker.isSpeaking {
                        Button(tr("Stop", "Stop")) {
                            speaker.stop()
                        }
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(RuzuTheme.accent)
                    } else {
                        Button(tr("Désactiver", "Turn off")) {
                            viewModel.voiceAutoReadEnabled = false
                            speaker.stop()
                        }
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(RuzuTheme.textMuted)
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(RuzuTheme.positiveTint)
                .clipShape(RoundedRectangle(cornerRadius: 10))
                .padding(.horizontal, 12)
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
                                        .clipShape(RoundedRectangle(cornerRadius: 10))
                                }
                                Button {
                                    viewModel.pendingImages.remove(at: idx)
                                } label: {
                                    Image(systemName: "xmark.circle.fill")
                                        .foregroundStyle(.white, .black)
                                }
                            }
                        }
                    }
                    .padding(.horizontal, 12)
                }
            }

            HStack(alignment: .bottom, spacing: 8) {
                PhotosPicker(selection: $pickerItems, maxSelectionCount: 4, matching: .images) {
                    Image(systemName: "photo.badge.plus")
                        .font(.title3)
                        .foregroundStyle(.secondary)
                        .padding(8)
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
                        .foregroundStyle(speech.isRecording ? .red : .secondary)
                        .padding(6)
                }

                Button {
                    viewModel.voiceAutoReadEnabled.toggle()
                    if !viewModel.voiceAutoReadEnabled {
                        speaker.stop()
                    }
                } label: {
                    Image(systemName: viewModel.voiceAutoReadEnabled ? "waveform.circle.fill" : "waveform.circle")
                        .font(.title3)
                        .foregroundStyle(viewModel.voiceAutoReadEnabled ? RuzuTheme.jade : .secondary)
                        .padding(6)
                }
                .accessibilityLabel(
                    viewModel.voiceAutoReadEnabled
                        ? tr("Désactiver la lecture vocale automatique", "Disable automatic voice playback")
                        : tr("Activer la lecture vocale automatique", "Enable automatic voice playback")
                )

                TextField(tr("Écrire à Ruzu…", "Message Ruzu…"), text: $draft, axis: .vertical)
                    .lineLimit(1 ... 5)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 9)
                    .background(surfaceVariant)
                    .clipShape(RoundedRectangle(cornerRadius: 20))
                    .foregroundStyle(RuzuTheme.textHi)

                let canSend = !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                    !viewModel.pendingImages.isEmpty
                if viewModel.isSending {
                    Button {
                        Task { await viewModel.cancelCurrentRun() }
                    } label: {
                        Image(systemName: "stop.fill")
                            .font(.caption.weight(.bold))
                            .padding(9)
                            .background(canSend ? Color.red.opacity(0.18) : Color.red)
                            .foregroundStyle(canSend ? Color.red : Color.white)
                            .clipShape(Circle())
                    }
                    .accessibilityLabel(tr("Arrêter", "Stop"))
                }
                if !viewModel.isSending || canSend {
                    Button {
                        let toSend = draft
                        draft = ""
                        speech.stop()
                        Task { await viewModel.sendMessage(toSend) }
                    } label: {
                        Image(systemName: "arrow.up")
                            .fontWeight(.semibold)
                            .padding(10)
                            .background(canSend ? RuzuTheme.textHi : surfaceVariant)
                            .foregroundStyle(canSend ? RuzuTheme.shell : RuzuTheme.textMuted)
                            .clipShape(Circle())
                    }
                    .disabled(!canSend)
                    .accessibilityLabel(tr("Envoyer", "Send"))
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
        }
        .background(surface.ignoresSafeArea(edges: .bottom))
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
        if viewModel.isSending {
            withAnimation { proxy.scrollTo("streaming", anchor: .bottom) }
        } else if let last = viewModel.messages.last {
            withAnimation { proxy.scrollTo(last.id, anchor: .bottom) }
        }
    }
}

private struct CompletedToolTimelineView: View {
    let tools: [ToolEventRecord]
    @State private var expanded = false

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Button {
                withAnimation(.easeInOut(duration: 0.18)) {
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
                    Image(systemName: expanded ? "chevron.up" : "chevron.down")
                        .font(.caption2)
                        .foregroundStyle(RuzuTheme.textMuted)
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(RuzuTheme.elevated.opacity(0.65))
                .clipShape(RoundedRectangle(cornerRadius: 10))
            }
            .buttonStyle(.plain)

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
                .padding(.vertical, 6)
                .background(RuzuTheme.shell.opacity(0.6))
                .clipShape(RoundedRectangle(cornerRadius: 10))
            }
        }
    }
}
