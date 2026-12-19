import PhotosUI
import SwiftUI

struct ThreadView: View {
    @Bindable var viewModel: DotViewModel
    @State private var speech = SpeechTranscriber()
    @State private var draft = ""
    @State private var pickerItems: [PhotosPickerItem] = []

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
                            Text("Mode démo · Essaie « Connecte-moi à ElevenLabs »")
                                .font(.caption2)
                                .foregroundStyle(RuzuTheme.textHi)
                                .lineLimit(1)
                            Spacer()
                            Text("Connecter ma VM →")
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

                if viewModel.messages.isEmpty && !viewModel.isSending {
                    welcomeView
                } else {
                    ScrollViewReader { proxy in
                        ScrollView {
                            LazyVStack(spacing: 12) {
                                ForEach(viewModel.messages) { msg in
                                    if msg.role == "user" {
                                        userBubble(msg).id(msg.id)
                                    } else {
                                        assistantCard(msg).id(msg.id)
                                    }
                                }
                                if viewModel.isSending {
                                    streamingCard.id("streaming")
                                }
                            }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 12)
                        }
                        .onChange(of: viewModel.messages.count) { _, _ in
                            scrollToBottom(proxy)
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
                            .frame(width: 10, height: 10)
                        VStack(alignment: .leading, spacing: 1) {
                            Text("Ruzu").font(.headline).foregroundStyle(RuzuTheme.textHi)
                            Text(statusSubtitle)
                                .font(.caption2)
                                .foregroundStyle(RuzuTheme.textMuted)
                        }
                    }
                }
                ToolbarItemGroup(placement: .topBarTrailing) {
                    Button {
                        viewModel.isLiveBrowserOpen = true
                    } label: {
                        Image(systemName: "globe")
                    }
                    Button {
                        viewModel.isExtensionsOpen = true
                    } label: {
                        Image(systemName: "lock.shield")
                    }
                    Button {
                        viewModel.isMemoryActivityOpen = true
                    } label: {
                        Image(systemName: "brain.head.profile")
                    }
                    Button {
                        viewModel.isRoutinesOpen = true
                    } label: {
                        Image(systemName: "clock")
                    }
                    Button {
                        viewModel.isSettingsOpen = true
                    } label: {
                        Image(systemName: "gearshape")
                    }
                }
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
            .alert("Information", isPresented: Binding(
                get: { viewModel.errorMessage != nil },
                set: { if !$0 { viewModel.errorMessage = nil } }
            )) {
                Button("OK", role: .cancel) { viewModel.errorMessage = nil }
            } message: {
                Text(viewModel.errorMessage ?? "")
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
        if viewModel.config.isDemoMode { return "Démo interactive" }
        switch viewModel.wsState {
        case .connecting:
            return "Connexion…"
        case .disconnected:
            return "Hors ligne"
        case .connected:
            return (viewModel.health?.acpReady == true) ? "En ligne" : "Initialisation…"
        }
    }

    private var welcomeView: some View {
        VStack(spacing: 16) {
            Spacer()
            RuzuOrb(size: 64, thinking: false, showSealBackground: false)
            Text("Ruzu est prêt")
                .font(.headline)
                .foregroundStyle(RuzuTheme.textHi)
            Text("Connecte tes services, automatise tes tâches et garde toujours le contrôle.")
                .font(.caption)
                .foregroundStyle(RuzuTheme.textMuted)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 28)

            VStack(spacing: 8) {
                starterButton("Connecte-moi à ElevenLabs")
                starterButton("Résume les actualités tech du jour")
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
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(14)
                .background(surface.ignoresSafeArea(edges: .bottom))
                .clipShape(RoundedRectangle(cornerRadius: 14))
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(Color.white.opacity(0.1), lineWidth: 1))
        }
    }

    private func userBubble(_ msg: ChatMessage) -> some View {
        HStack {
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
            }
        }
    }

    private func assistantCard(_ msg: ChatMessage) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            if msg.role == "routine" {
                Label("Routine automatique", systemImage: "clock.fill")
                    .font(.caption.bold())
                    .foregroundStyle(.green)
            }

            if let attributed = try? AttributedString(markdown: msg.text, options: .init(interpretedSyntax: .inlineOnlyPreservingWhitespace)) {
                Text(attributed)
                    .font(.body)
                    .foregroundStyle(.white)
                    .textSelection(.enabled)
            } else {
                Text(msg.text)
                    .font(.body)
                    .foregroundStyle(.white)
                    .textSelection(.enabled)
            }

            if msg.takeoverRequested {
                VStack(alignment: .leading, spacing: 8) {
                    Label(
                        msg.browserUrl == "live" ? "Action requise sur la page" : (msg.browserUrl ?? "Action requise"),
                        systemImage: "globe"
                    )
                    .font(.caption)
                    .foregroundStyle(.white)
                    .lineLimit(1)

                    Button {
                        viewModel.isLiveBrowserOpen = true
                    } label: {
                        Label("Prendre la main", systemImage: "hand.tap.fill")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(RuzuTheme.onInk)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(RuzuTheme.accent)
                }
                .padding(12)
                .background(surfaceVariant)
                .clipShape(RoundedRectangle(cornerRadius: 14))
                .overlay(
                    RoundedRectangle(cornerRadius: 14)
                        .stroke(Color.orange, lineWidth: 1)
                )
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(surface.ignoresSafeArea(edges: .bottom))
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).stroke(Color.white.opacity(0.08), lineWidth: 1))
    }

    private var streamingCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 10) {
                RuzuOrb(size: 24, thinking: true, showSealBackground: false)
                Text(liveStatusLabel)
                    .font(.subheadline)
                    .foregroundStyle(RuzuTheme.textMuted)
                    .lineLimit(1)
            }
            if !viewModel.streamingText.isEmpty {
                Text(viewModel.streamingText)
                    .font(.body)
                    .foregroundStyle(.white)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(surface.ignoresSafeArea(edges: .bottom))
        .clipShape(RoundedRectangle(cornerRadius: 18))
    }

    private var liveStatusLabel: String {
        guard let tool = viewModel.streamingTools.last else { return "Ruzu réfléchit…" }
        let n = tool.name.lowercased()
        if n.contains("web_fetch") { return "Lecture de la page web…" }
        if n.contains("gmail_send") || n.contains("email_send") { return "Préparation de l'envoi d'email…" }
        if n.contains("gmail_") || n.contains("email_") { return "Consultation de tes emails…" }
        if n.contains("gcal_") { return "Consultation de ton agenda…" }
        if n.contains("gdrive_") || n.contains("gdocs_") || n.contains("gsheets_") { return "Accès à Google Drive…" }
        if n.contains("memory_") { return "Mise à jour de ta mémoire…" }
        if n.contains("routine_") { return "Planification de routine…" }
        if n.contains("browser") || n.contains("playwright") || n.contains("navigate") { return "Navigation sur le web…" }
        return "Ruzu travaille…"
    }

    private var composerBar: some View {
        VStack(spacing: 8) {
            Rectangle()
                .fill(RuzuTheme.line)
                .frame(height: 1)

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
                    speech.toggleRecording { text in
                        draft = text
                    }
                } label: {
                    Image(systemName: speech.isRecording ? "mic.fill" : "mic")
                        .font(.title3)
                        .foregroundStyle(speech.isRecording ? .red : .secondary)
                        .padding(8)
                }

                TextField("Écrire à Ruzu…", text: $draft, axis: .vertical)
                    .lineLimit(1 ... 5)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 9)
                    .background(surfaceVariant)
                    .clipShape(RoundedRectangle(cornerRadius: 20))
                    .foregroundStyle(RuzuTheme.textHi)

                if viewModel.isSending {
                    Button {
                        Task { await viewModel.cancelCurrentRun() }
                    } label: {
                        Image(systemName: "stop.fill")
                            .padding(10)
                            .background(Color.red)
                            .foregroundStyle(.white)
                            .clipShape(Circle())
                    }
                } else {
                    let canSend = !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                        !viewModel.pendingImages.isEmpty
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
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
        }
        .background(surface.ignoresSafeArea(edges: .bottom))
    }

    private func scrollToBottom(_ proxy: ScrollViewProxy) {
        if viewModel.isSending {
            withAnimation { proxy.scrollTo("streaming", anchor: .bottom) }
        } else if let last = viewModel.messages.last {
            withAnimation { proxy.scrollTo(last.id, anchor: .bottom) }
        }
    }
}
