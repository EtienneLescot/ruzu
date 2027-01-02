import SwiftUI

/// Semantic glass presets calibrated for Ruzu's Paper Light (#FBFBFA) and Matsu Dark (#101A12).
enum RuzuGlassStyle {
    /// Floating navigation header pills, composer dock, scroll-to-bottom button.
    case floatingBar
    /// Assistant message cards, live streaming card, onboarding pairing & starter cards.
    case card
    /// Day separators, compact status pills, queued action chips, voice mode pill.
    case subtlePill
    /// Active Sentinel countdown banner & Vault verification surface (Hanko vermilion rim).
    case sentinelAccent
}

/// Dual-tier adaptive glassmorphism modifier:
/// - On Swift 6.2+ / iOS 26.0+: progressively enhances with native `.glassEffect(...)`.
/// - On iOS 17–18 (and Xcode 16 CI): renders a calibrated 4-layer Paper/Matsu frosted glass
///   (native Material + brand tint wash + 135° directional specular rim + ambient shadow).
/// - Under Reduce Transparency: falls back to high-contrast opaque Paper/Matsu surfaces.
struct RuzuGlassModifier<S: InsettableShape>: ViewModifier {
    let style: RuzuGlassStyle
    let shape: S
    var interactive: Bool = false

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    func body(content: Content) -> some View {
        if reduceTransparency {
            opaqueFallback(content)
        } else {
            #if compiler(>=6.2)
            if #available(iOS 26.0, *) {
                // Render passive Liquid Glass in a non-hit-testing background layer and never attach
                // `.interactive(true)` inside custom `ButtonStyle` labels (iOS 26's interactive glass
                // gesture recognizer intercepts taps before `Button` actions fire).
                content
                    .background {
                        Color.clear
                            .glassEffect(.regular.tint(ios26Tint), in: shape)
                            .allowsHitTesting(false)
                    }
                    .overlay {
                        if style == .sentinelAccent {
                            shape.strokeBorder(
                                RuzuTheme.accent.opacity(colorScheme == .dark ? 0.50 : 0.42),
                                lineWidth: 1.0
                            )
                            .allowsHitTesting(false)
                        }
                    }
                    .contentShape(shape)
            } else {
                frostedFallback(content)
            }
            #else
            frostedFallback(content)
            #endif
        }
    }

    @ViewBuilder
    private func opaqueFallback(_ content: Content) -> some View {
        content
            .background(opaqueFill, in: shape)
            .overlay {
                shape.strokeBorder(opaqueBorder, lineWidth: 1)
                    .allowsHitTesting(false)
            }
            .contentShape(shape)
            .shadow(color: shadowColor, radius: shadowRadius, x: 0, y: shadowY)
    }

    @ViewBuilder
    private func frostedFallback(_ content: Content) -> some View {
        content
            .background(topSheenGradient, in: shape)
            .background(brandTintWash, in: shape)
            .background(baseMaterial, in: shape)
            .overlay {
                shape
                    .strokeBorder(specularRimGradient, lineWidth: rimWidth)
                    .allowsHitTesting(false)
            }
            .contentShape(shape)
            .shadow(color: shadowColor, radius: shadowRadius, x: 0, y: shadowY)
    }

    private var isDark: Bool { colorScheme == .dark }

    private var baseMaterial: Material {
        switch style {
        case .floatingBar, .subtlePill:
            return .ultraThinMaterial
        case .card, .sentinelAccent:
            return .thinMaterial
        }
    }

    private var brandTintWash: Color {
        if isDark {
            switch style {
            case .floatingBar:
                return RuzuTheme.card.opacity(0.46)
            case .card:
                return RuzuTheme.card.opacity(0.58)
            case .subtlePill:
                return RuzuTheme.elevated.opacity(0.48)
            case .sentinelAccent:
                return RuzuTheme.seal.opacity(0.20)
            }
        } else {
            switch style {
            case .floatingBar:
                return Color.white.opacity(0.46)
            case .card:
                return Color.white.opacity(0.58)
            case .subtlePill:
                return Color(red: 0.961, green: 0.955, blue: 0.937).opacity(0.56)
            case .sentinelAccent:
                return RuzuTheme.accent.opacity(0.09)
            }
        }
    }

    private var ios26Tint: Color {
        switch style {
        case .floatingBar:
            return isDark ? RuzuTheme.card.opacity(0.26) : Color.white.opacity(0.22)
        case .card:
            return isDark ? RuzuTheme.card.opacity(0.34) : Color.white.opacity(0.30)
        case .subtlePill:
            return isDark ? RuzuTheme.elevated.opacity(0.24) : Color(red: 0.961, green: 0.955, blue: 0.937).opacity(0.28)
        case .sentinelAccent:
            return RuzuTheme.seal.opacity(isDark ? 0.24 : 0.14)
        }
    }

    private var topSheenGradient: LinearGradient {
        LinearGradient(
            colors: isDark
                ? [Color(red: 0.933, green: 0.941, blue: 0.902).opacity(0.055), .clear]
                : [Color.white.opacity(0.34), .clear],
            startPoint: .top,
            endPoint: .center
        )
    }

    private var specularRimGradient: LinearGradient {
        if style == .sentinelAccent {
            return LinearGradient(
                colors: isDark
                    ? [RuzuTheme.accent.opacity(0.58), RuzuTheme.accent.opacity(0.24), RuzuTheme.seal.opacity(0.34)]
                    : [RuzuTheme.accent.opacity(0.48), RuzuTheme.accent.opacity(0.18), RuzuTheme.seal.opacity(0.26)],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
        }
        return LinearGradient(
            colors: isDark
                ? [
                    Color(red: 0.933, green: 0.949, blue: 0.902).opacity(0.24),
                    Color(red: 0.925, green: 0.941, blue: 0.894).opacity(0.10),
                    Color.white.opacity(0.05)
                ]
                : [
                    Color.white.opacity(0.90),
                    Color(red: 0.106, green: 0.102, blue: 0.094).opacity(0.08),
                    Color.black.opacity(0.10)
                ],
            startPoint: .topLeading,
            endPoint: .bottomTrailing
        )
    }

    private var rimWidth: CGFloat {
        style == .sentinelAccent ? 1.0 : 0.85
    }

    private var opaqueFill: Color {
        switch style {
        case .floatingBar, .card:
            return RuzuTheme.card
        case .subtlePill:
            return RuzuTheme.elevated
        case .sentinelAccent:
            return isDark
                ? Color(red: 0.145, green: 0.118, blue: 0.106)
                : Color(red: 0.988, green: 0.955, blue: 0.945)
        }
    }

    private var opaqueBorder: Color {
        style == .sentinelAccent ? RuzuTheme.accent.opacity(0.45) : RuzuTheme.lineStrong
    }

    private var shadowColor: Color {
        switch style {
        case .floatingBar:
            return Color.black.opacity(isDark ? 0.30 : 0.07)
        case .card, .sentinelAccent:
            return Color.black.opacity(isDark ? 0.18 : 0.035)
        case .subtlePill:
            return Color.black.opacity(isDark ? 0.14 : 0.025)
        }
    }

    private var shadowRadius: CGFloat {
        switch style {
        case .floatingBar: return isDark ? 12 : 10
        case .card, .sentinelAccent: return 6
        case .subtlePill: return 4
        }
    }

    private var shadowY: CGFloat {
        switch style {
        case .floatingBar: return isDark ? 5 : 4
        case .card, .sentinelAccent: return 2
        case .subtlePill: return 1
        }
    }
}

/// Feather-light Paper/Matsu atmospheric canvas that gives translucent glass real warmth and depth.
struct RuzuAmbientCanvas: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var breathe = false

    var body: some View {
        let isDark = colorScheme == .dark
        GeometryReader { geo in
            let maxDim = max(geo.size.width, geo.size.height)
            ZStack {
                RuzuTheme.bg

                // Top-right calm parchment / pine-moss bloom
                RadialGradient(
                    colors: isDark
                        ? [Color(red: 0.157, green: 0.259, blue: 0.180).opacity(0.32), .clear]
                        : [Color(red: 0.937, green: 0.925, blue: 0.886).opacity(0.55), .clear],
                    center: .center,
                    startRadius: 10,
                    endRadius: maxDim * 0.56
                )
                .frame(width: maxDim * 0.95, height: maxDim * 0.95)
                .position(
                    x: geo.size.width * (breathe ? 0.86 : 0.78),
                    y: geo.size.height * (breathe ? 0.14 : 0.19)
                )

                // Bottom-left subtle forest-jade / Hanko ember warmth
                RadialGradient(
                    colors: isDark
                        ? [RuzuTheme.seal.opacity(0.085), .clear]
                        : [RuzuTheme.positive.opacity(0.055), .clear],
                    center: .center,
                    startRadius: 10,
                    endRadius: maxDim * 0.48
                )
                .frame(width: maxDim * 0.85, height: maxDim * 0.85)
                .position(
                    x: geo.size.width * (breathe ? 0.14 : 0.20),
                    y: geo.size.height * (breathe ? 0.84 : 0.78)
                )

                // Top-left whisper-soft Hanko vermilion halo (Paper Light) or moss sheen (Matsu Dark)
                RadialGradient(
                    colors: isDark
                        ? [RuzuTheme.positive.opacity(0.06), .clear]
                        : [RuzuTheme.accent.opacity(0.038), .clear],
                    center: .center,
                    startRadius: 8,
                    endRadius: maxDim * 0.36
                )
                .frame(width: maxDim * 0.65, height: maxDim * 0.65)
                .position(
                    x: geo.size.width * 0.16,
                    y: geo.size.height * 0.12
                )
            }
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .task(id: reduceMotion) {
            var resetTx = Transaction()
            resetTx.disablesAnimations = true
            withTransaction(resetTx) {
                breathe = false
            }
            guard !reduceMotion else { return }
            try? await Task.sleep(for: .milliseconds(16))
            guard !Task.isCancelled else { return }
            withAnimation(.easeInOut(duration: 14).repeatForever(autoreverses: true)) {
                breathe = true
            }
        }
    }
}

extension View {
    func ruzuGlass<S: InsettableShape>(
        _ style: RuzuGlassStyle = .card,
        in shape: S,
        interactive: Bool = false
    ) -> some View {
        modifier(RuzuGlassModifier(style: style, shape: shape, interactive: interactive))
    }

    func ruzuGlassCard(
        _ style: RuzuGlassStyle = .card,
        cornerRadius: CGFloat = 20,
        interactive: Bool = false
    ) -> some View {
        modifier(
            RuzuGlassModifier(
                style: style,
                shape: RoundedRectangle(cornerRadius: cornerRadius, style: .continuous),
                interactive: interactive
            )
        )
    }

    func ruzuGlassCapsule(
        _ style: RuzuGlassStyle = .floatingBar,
        interactive: Bool = false
    ) -> some View {
        modifier(RuzuGlassModifier(style: style, shape: Capsule(), interactive: interactive))
    }

    /// Unified frosted iOS sheet presentation chrome.
    func ruzuGlassSheet() -> some View {
        self
            .presentationBackground(.ultraThinMaterial)
            .presentationCornerRadius(28)
            .presentationDragIndicator(.visible)
    }
}
