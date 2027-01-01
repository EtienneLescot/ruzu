import SwiftUI

/// Tier 2: Calm morphing scalloped-seal loader replacing generic section/preview spinners.
/// Smoothly morphs between a soft squircle and a 6-lobe scalloped clover while rotating gently.
struct RuzuSealSpinner: View {
    var size: CGFloat = 22
    var tint: Color = RuzuTheme.jade

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        if reduceMotion {
            staticSealShape
                .frame(width: size, height: size)
                .accessibilityLabel(tr("Chargement", "Loading"))
        } else {
            TimelineView(.animation(paused: reduceMotion)) { timeline in
                let t = timeline.date.timeIntervalSinceReferenceDate
                Canvas { ctx, canvasSize in
                    let center = CGPoint(x: canvasSize.width / 2, y: canvasSize.height / 2)
                    let baseR = min(canvasSize.width, canvasSize.height) * 0.38
                    let morph = CGFloat(0.5 + 0.5 * sin(t * 2.6))
                    let rotation = t * 2.2
                    let path = scallopedSealPath(
                        center: center,
                        baseRadius: baseR,
                        lobeAmplitude: baseR * (0.08 + 0.16 * morph),
                        lobes: 6,
                        rotation: rotation
                    )
                    ctx.fill(path, with: .color(tint.opacity(0.20)))
                    ctx.stroke(
                        path,
                        with: .color(tint),
                        style: StrokeStyle(lineWidth: max(1.6, size * 0.10), lineCap: .round, lineJoin: .round)
                    )
                }
            }
            .frame(width: size, height: size)
            .accessibilityLabel(tr("Chargement", "Loading"))
        }
    }

    private var staticSealShape: some View {
        Canvas { ctx, canvasSize in
            let center = CGPoint(x: canvasSize.width / 2, y: canvasSize.height / 2)
            let baseR = min(canvasSize.width, canvasSize.height) * 0.38
            let path = scallopedSealPath(
                center: center,
                baseRadius: baseR,
                lobeAmplitude: baseR * 0.14,
                lobes: 6,
                rotation: 0
            )
            ctx.fill(path, with: .color(tint.opacity(0.18)))
            ctx.stroke(
                path,
                with: .color(tint),
                style: StrokeStyle(lineWidth: max(1.6, size * 0.10), lineCap: .round, lineJoin: .round)
            )
        }
    }

    private func scallopedSealPath(
        center: CGPoint,
        baseRadius: CGFloat,
        lobeAmplitude: CGFloat,
        lobes: Int,
        rotation: Double
    ) -> Path {
        let steps = 72
        var path = Path()
        for i in 0...steps {
            let theta = (Double(i) / Double(steps)) * (.pi * 2.0)
            let r = baseRadius + lobeAmplitude * CGFloat(cos(Double(lobes) * theta))
            let a = theta + rotation
            let p = CGPoint(
                x: center.x + CGFloat(cos(a)) * r,
                y: center.y + CGFloat(sin(a)) * r
            )
            if i == 0 {
                path.move(to: p)
            } else {
                path.addLine(to: p)
            }
        }
        path.closeSubpath()
        return path
    }
}

/// Tier 3: Compact 3-dot staggered spring wave for buttons, tool timeline rows, and mini badges.
struct RuzuInlineDots: View {
    var tint: Color = RuzuTheme.jade
    var dotSize: CGFloat = 4.5

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        if reduceMotion {
            HStack(spacing: dotSize * 0.72) {
                Circle().fill(tint.opacity(0.95)).frame(width: dotSize, height: dotSize)
                Circle().fill(tint.opacity(0.65)).frame(width: dotSize, height: dotSize)
                Circle().fill(tint.opacity(0.38)).frame(width: dotSize, height: dotSize)
            }
            .accessibilityLabel(tr("En cours", "In progress"))
        } else {
            TimelineView(.animation(paused: reduceMotion)) { timeline in
                let t = timeline.date.timeIntervalSinceReferenceDate
                HStack(spacing: dotSize * 0.72) {
                    ForEach(0..<3, id: \.self) { idx in
                        let wave = 0.5 + 0.5 * sin(t * 5.6 - Double(idx) * 0.85)
                        Circle()
                            .fill(tint)
                            .frame(width: dotSize, height: dotSize)
                            .scaleEffect(CGFloat(0.72 + 0.36 * wave))
                            .opacity(0.38 + 0.62 * wave)
                    }
                }
            }
            .accessibilityLabel(tr("En cours", "In progress"))
        }
    }
}

/// Tier 4: Calm concentric radar pulse around a grounded shield for Sentinel & 2FA push waiting.
struct RuzuSentinelPulse: View {
    var size: CGFloat = 36
    var tint: Color = RuzuTheme.accent

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ZStack {
            if reduceMotion {
                Circle()
                    .stroke(tint.opacity(0.28), lineWidth: 1.5)
                    .frame(width: size, height: size)
                Circle()
                    .fill(tint.opacity(0.14))
                    .frame(width: size * 0.72, height: size * 0.72)
            } else {
                TimelineView(.animation(paused: reduceMotion)) { timeline in
                    let t = timeline.date.timeIntervalSinceReferenceDate
                    ZStack {
                        ForEach(0..<2, id: \.self) { idx in
                            let phase = (t / 2.6 + Double(idx) * 0.5).truncatingRemainder(dividingBy: 1.0)
                            Circle()
                                .stroke(tint.opacity((1.0 - phase) * 0.55), lineWidth: 1.6)
                                .frame(
                                    width: size * (0.52 + CGFloat(phase) * 0.62),
                                    height: size * (0.52 + CGFloat(phase) * 0.62)
                                )
                        }
                        Circle()
                            .fill(tint.opacity(0.15))
                            .frame(width: size * 0.66, height: size * 0.66)
                    }
                }
            }

            Image(systemName: "lock.shield.fill")
                .font(.system(size: size * 0.38, weight: .semibold))
                .foregroundStyle(tint)
        }
        .frame(width: size, height: size)
        .accessibilityLabel(tr("En attente de validation Sentinel", "Waiting for Sentinel approval"))
    }
}

/// Soft frosted skeleton bar for async loading states in sheets.
struct RuzuShimmerPlaceholder: View {
    var height: CGFloat = 14
    var cornerRadius: CGFloat = 7

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var shimmer = false

    var body: some View {
        RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
            .fill(RuzuTheme.textHi.opacity(colorScheme == .dark ? 0.14 : 0.10))
            .frame(height: height)
            .overlay {
                if !reduceMotion {
                    GeometryReader { geo in
                        LinearGradient(
                            colors: [
                                .clear,
                                RuzuTheme.textHi.opacity(colorScheme == .dark ? 0.22 : 0.16),
                                .clear
                            ],
                            startPoint: .leading,
                            endPoint: .trailing
                        )
                        .frame(width: geo.size.width * 0.55)
                        .offset(x: shimmer ? geo.size.width * 1.15 : -geo.size.width * 0.65)
                    }
                    .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
                }
            }
            .task(id: reduceMotion) {
                var resetTx = Transaction()
                resetTx.disablesAnimations = true
                withTransaction(resetTx) {
                    shimmer = false
                }
                guard !reduceMotion else { return }
                try? await Task.sleep(for: .milliseconds(16))
                guard !Task.isCancelled else { return }
                withAnimation(.easeInOut(duration: 1.35).repeatForever(autoreverses: false)) {
                    shimmer = true
                }
            }
    }
}
