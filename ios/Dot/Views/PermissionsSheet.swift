import SwiftUI

struct PermissionsSheet: View {
    @Bindable var viewModel: DotViewModel
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase

    private var permissions: PermissionsManager { viewModel.permissions }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    summaryCard
                    capabilitiesSection
                    pushTestSection
                    universalLinksSection
                    systemSettingsButton
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
            }
            .background(RuzuTheme.bg.ignoresSafeArea())
            .navigationTitle("Autorisations & Liens")
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(RuzuTheme.card, for: .navigationBar)
            .toolbarBackground(.visible, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Fermer") { dismiss() }
                }
            }
            .task {
                await permissions.refreshAll()
            }
            .onChange(of: scenePhase) { _, nextPhase in
                if nextPhase == .active {
                    Task { await permissions.refreshAll() }
                }
            }
        }
    }

    private var summaryCard: some View {
        HStack(spacing: 14) {
            ZStack {
                RoundedRectangle(cornerRadius: 14)
                    .fill(RuzuTheme.positiveTint)
                    .frame(width: 48, height: 48)
                Image(systemName: "checkmark.shield.fill")
                    .font(.title2)
                    .foregroundStyle(RuzuTheme.jade)
            }
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 8) {
                    Text("Contrôle système iOS")
                        .font(.headline)
                        .foregroundStyle(RuzuTheme.textHi)
                    Spacer()
                    Text(permissions.summaryBadge)
                        .font(.caption2.weight(.semibold))
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(RuzuTheme.positiveTint)
                        .foregroundStyle(RuzuTheme.jade)
                        .clipShape(Capsule())
                }
                Text("Ruzu ne demande chaque accès qu'au moment utile. Toutes tes clés restent chiffrées sur ton appareil et ta VM.")
                    .font(.caption)
                    .foregroundStyle(RuzuTheme.textMuted)
            }
        }
        .padding(14)
        .background(RuzuTheme.card)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).stroke(RuzuTheme.lineStrong, lineWidth: 1))
    }

    private var capabilitiesSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("AUTORISATIONS NATIVES")
                .font(.caption2.weight(.semibold))
                .foregroundStyle(RuzuTheme.textMuted)
                .padding(.horizontal, 4)

            VStack(spacing: 10) {
                permissionRow(
                    icon: "bell.badge.fill",
                    title: "Notifications (APNs)",
                    detail: "Validations Sentinel (2FA, emails), veille proactive et prises de main.",
                    state: permissions.notifications,
                    actionTitle: "Activer"
                ) {
                    Task { _ = await permissions.requestNotifications() }
                }

                permissionRow(
                    icon: "mic.fill",
                    title: "Microphone",
                    detail: "Dictée vocale rapide dans tes fils et commandes mains-libres.",
                    state: permissions.microphone,
                    actionTitle: "Autoriser"
                ) {
                    Task { _ = await permissions.requestMicrophone() }
                }

                permissionRow(
                    icon: "waveform",
                    title: "Reconnaissance vocale",
                    detail: "Transcription locale fr-FR de tes messages dictés.",
                    state: permissions.speechRecognition,
                    actionTitle: "Autoriser"
                ) {
                    Task { _ = await permissions.requestSpeechRecognition() }
                }

                permissionRow(
                    icon: "qrcode.viewfinder",
                    title: "Caméra (QR d'appairage)",
                    detail: "Scan unique du QR code d'appairage Zero-Trust de ta VM Ruzu.",
                    state: permissions.camera,
                    actionTitle: "Autoriser"
                ) {
                    Task { _ = await permissions.requestCamera() }
                }

                biometryRow
            }
        }
    }

    private func permissionRow(
        icon: String,
        title: String,
        detail: String,
        state: PermissionState,
        actionTitle: String,
        onRequest: @escaping () -> Void
    ) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: icon)
                    .font(.body.weight(.semibold))
                    .foregroundStyle(state.isActive ? RuzuTheme.jade : RuzuTheme.textMuted)
                    .frame(width: 24, height: 24)
                    .padding(.top, 2)

                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 8) {
                        Text(title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(RuzuTheme.textHi)
                        Spacer()
                        statusPill(for: state)
                    }
                    Text(detail)
                        .font(.caption)
                        .foregroundStyle(RuzuTheme.textMuted)
                }
            }

            if state == .notDetermined {
                Button(action: onRequest) {
                    Text(actionTitle)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(RuzuTheme.onInk)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                }
                .buttonStyle(.borderedProminent)
                .tint(RuzuTheme.jade)
            } else if state == .denied {
                Button {
                    permissions.openSystemSettings()
                } label: {
                    Label("Réactiver dans Réglages iOS", systemImage: "arrow.up.forward.app")
                        .font(.caption.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .buttonStyle(.bordered)
                .tint(RuzuTheme.accent)
            }
        }
        .padding(14)
        .background(RuzuTheme.card)
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(RuzuTheme.line, lineWidth: 1))
    }

    private var biometryRow: some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: permissions.biometryKind == .touchID ? "touchid" : "faceid")
                .font(.body.weight(.semibold))
                .foregroundStyle(permissions.biometry.isActive ? RuzuTheme.jade : RuzuTheme.textMuted)
                .frame(width: 24, height: 24)
                .padding(.top, 2)

            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 8) {
                    Text("\(permissions.biometryKind.displayName) & Coffre-fort")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(RuzuTheme.textHi)
                    Spacer()
                    statusPill(
                        for: permissions.biometry,
                        grantedLabel: permissions.biometryKind.displayName
                    )
                }
                Text("Protège les validations Sentinel et le chiffrement de bout en bout vers ta VM.")
                    .font(.caption)
                    .foregroundStyle(RuzuTheme.textMuted)
            }
        }
        .padding(14)
        .background(RuzuTheme.card)
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(RuzuTheme.line, lineWidth: 1))
    }

    private var pushTestSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("NOTIFICATIONS TEMPS RÉEL")
                .font(.caption2.weight(.semibold))
                .foregroundStyle(RuzuTheme.textMuted)
                .padding(.horizontal, 4)

            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 10) {
                    Image(systemName: "paperplane.circle.fill")
                        .font(.title3)
                        .foregroundStyle(RuzuTheme.jade)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Vérifier la réception push")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(RuzuTheme.textHi)
                        Text("Envoie une notification test chiffrée de bout en bout (APNs, Web Push et canaux actifs).")
                            .font(.caption)
                            .foregroundStyle(RuzuTheme.textMuted)
                    }
                }

                if let status = viewModel.pushTestStatus, !status.isEmpty {
                    let isErr = status.hasPrefix("Échec") || status.hasPrefix("Active d'abord")
                    Text(status)
                        .font(.caption)
                        .foregroundStyle(isErr ? RuzuTheme.accent : RuzuTheme.jade)
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(RuzuTheme.elevated)
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                }

                Button {
                    Task { await viewModel.sendTestPush() }
                } label: {
                    if viewModel.isTestingPush {
                        ProgressView()
                            .tint(RuzuTheme.onInk)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 4)
                    } else {
                        Label("Tester une notification", systemImage: "bell.and.waves.left.and.right")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(RuzuTheme.onInk)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 4)
                    }
                }
                .buttonStyle(.borderedProminent)
                .tint(RuzuTheme.jade)
                .disabled(viewModel.isTestingPush)
            }
            .padding(14)
            .background(RuzuTheme.card)
            .clipShape(RoundedRectangle(cornerRadius: 16))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(RuzuTheme.lineStrong, lineWidth: 1))
        }
    }

    private var universalLinksSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("UNIVERSAL LINKS & DEEP LINKS")
                .font(.caption2.weight(.semibold))
                .foregroundStyle(RuzuTheme.textMuted)
                .padding(.horizontal, 4)

            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 8) {
                    Image(systemName: "link.circle.fill")
                        .foregroundStyle(RuzuTheme.jade)
                    Text("applinks:ruzu.me")
                        .font(.system(.subheadline, design: .monospaced).weight(.semibold))
                        .foregroundStyle(RuzuTheme.textHi)
                    Spacer()
                    Text("Configuré")
                        .font(.caption2.weight(.semibold))
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(RuzuTheme.positiveTint)
                        .foregroundStyle(RuzuTheme.jade)
                        .clipShape(Capsule())
                }

                Text("Les liens https://ruzu.me/pair, /open/*, /oauth-callback, /share ainsi que le schéma ruzu:// s'ouvrent directement dans l'écran cible (fil, validation Sentinel, navigateur live, routines ou connecteurs).")
                    .font(.caption)
                    .foregroundStyle(RuzuTheme.textMuted)
            }
            .padding(14)
            .background(RuzuTheme.card)
            .clipShape(RoundedRectangle(cornerRadius: 16))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(RuzuTheme.line, lineWidth: 1))
        }
    }

    private var systemSettingsButton: some View {
        Button {
            permissions.openSystemSettings()
        } label: {
            Label("Ouvrir les réglages iOS", systemImage: "gearshape.fill")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(RuzuTheme.textHi)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
                .background(RuzuTheme.elevated)
                .clipShape(RoundedRectangle(cornerRadius: 14))
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(RuzuTheme.lineStrong, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .padding(.bottom, 12)
    }

    @ViewBuilder
    private func statusPill(for state: PermissionState, grantedLabel: String = "Actif") -> some View {
        let spec: (label: String, fg: Color, bg: Color) = {
            switch state {
            case .granted:
                return (grantedLabel, RuzuTheme.jade, RuzuTheme.positiveTint)
            case .provisional:
                return ("Provisoire", RuzuTheme.jade, RuzuTheme.positiveTint)
            case .notDetermined:
                return ("À activer", RuzuTheme.amber, RuzuTheme.amber.opacity(0.16))
            case .denied:
                return ("Refusé", Color.red, Color.red.opacity(0.16))
            case .unavailable:
                return ("Indisponible", RuzuTheme.textMuted, RuzuTheme.elevated)
            }
        }()

        Text(spec.label)
            .font(.caption2.weight(.semibold))
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(spec.bg)
            .foregroundStyle(spec.fg)
            .clipShape(Capsule())
    }
}
