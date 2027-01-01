import SwiftUI

/// 8-state expressive personality rig for the Ruzu house-keeper mascot.
enum RuzuMascotState: Equatable, Sendable {
    case idle
    case launch
    case thinking
    case browsing
    case listening
    case speaking
    case shield
    case happy
}

/// Official vectorized Ruzu mascot (1000×1000 house silhouette on Hanko vermilion seal or bare),
/// upgraded with an 8-state expressive rig, organic randomized blinking/glancing, tap-wiggle easter egg,
/// and full Reduce Motion accessibility support.
struct RuzuMascot: View {
    var size: CGFloat = 56
    var state: RuzuMascotState = .idle
    var showSealBackground: Bool = false
    var interactive: Bool = false

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    // Discrete & organic animated channels
    @State private var eyeScaleY: CGFloat = 1.0
    @State private var gazeX: CGFloat = 0.0
    @State private var gazeY: CGFloat = 0.0
    @State private var happyArc: CGFloat = 0.0
    @State private var smileCurve: CGFloat = 25.0

    // Body transform channels
    @State private var breathPhase = false
    @State private var tiltDeg: Double = 0.0
    @State private var bodyScaleX: CGFloat = 1.0
    @State private var bodyScaleY: CGFloat = 1.0
    @State private var extraOffsetY: CGFloat = 0.0
    @State private var launchBloomProgress: CGFloat = 0.0
    @State private var sparkleProgress: CGFloat = 0.0
    @State private var tapWiggleTrigger = 0
    @State private var wiggleTask: Task<Void, Never>?

    private struct ChoreographyKey: Equatable {
        let state: RuzuMascotState
        let reduceMotion: Bool
    }

    init(
        size: CGFloat = 56,
        state: RuzuMascotState = .idle,
        showSealBackground: Bool = false,
        interactive: Bool = false
    ) {
        self.size = size
        self.state = state
        self.showSealBackground = showSealBackground
        self.interactive = interactive
    }

    /// Backwards-compatible initializer mapping `thinking` boolean to `.thinking` / `.idle`.
    init(size: CGFloat = 56, thinking: Bool, showSealBackground: Bool = false) {
        self.size = size
        self.state = thinking ? .thinking : .idle
        self.showSealBackground = showSealBackground
        self.interactive = false
    }

    /// Continuous timeline is reserved strictly for active body-motion states (never `.idle` or `.shield`).
    private var needsActiveTimeline: Bool {
        guard !reduceMotion else { return false }
        switch state {
        case .thinking, .browsing, .listening, .speaking:
            return true
        case .idle, .launch, .shield, .happy:
            return false
        }
    }

    private var canTapWiggle: Bool {
        interactive && size >= 48 && state != .shield && state != .launch
    }

    private static let lightCoralBody = Color(red: 0xD8 / 255.0, green: 0x4E / 255.0, blue: 0x36 / 255.0)
    private static let lightForestFace = Color(red: 0x16 / 255.0, green: 0x44 / 255.0, blue: 0x2A / 255.0)

    var body: some View {
        let isDarkOrSeal = showSealBackground || colorScheme == .dark
        let bodyColor = isDarkOrSeal ? RuzuTheme.mascotPaper : Self.lightCoralBody
        let faceColor = isDarkOrSeal ? RuzuTheme.seal : Self.lightForestFace
        let catchlightColor = isDarkOrSeal ? RuzuTheme.mascotPaper : Color.white

        Group {
            if needsActiveTimeline {
                // Single consolidated TimelineView driving both halo and mascot body
                TimelineView(.animation(paused: reduceMotion)) { timeline in
                    let t = timeline.date.timeIntervalSinceReferenceDate
                    let liveSmile = state == .speaking
                        ? 24.0 + 9.0 * CGFloat(sin(t * 24.0))
                        : smileCurve
                    let liveTilt = animatedBodyTilt(at: t)
                    let liveOffsetY = animatedBodyOffsetY(at: t)
                    let liveScale = animatedBodyScale(at: t)

                    ZStack {
                        if size > 22 {
                            activeHaloLayer(at: t)
                        }
                        RuzuMascotFaceCanvas(
                            bodyColor: bodyColor,
                            faceColor: faceColor,
                            catchlightColor: catchlightColor,
                            showSealBackground: showSealBackground,
                            eyeScaleY: eyeScaleY,
                            gazeX: gazeX,
                            gazeY: gazeY,
                            happyArc: happyArc,
                            smileCurve: liveSmile
                        )
                        .frame(width: size, height: size)
                        .scaleEffect(
                            x: bodyScaleX * liveScale.x,
                            y: bodyScaleY * liveScale.y,
                            anchor: UnitPoint(x: 0.5, y: 0.72)
                        )
                        .rotationEffect(.degrees(tiltDeg + liveTilt))
                        .offset(y: extraOffsetY + liveOffsetY)
                    }
                }
            } else {
                ZStack {
                    if size > 22 {
                        staticOrEventHaloLayer
                    }
                    RuzuMascotFaceCanvas(
                        bodyColor: bodyColor,
                        faceColor: faceColor,
                        catchlightColor: catchlightColor,
                        showSealBackground: showSealBackground,
                        eyeScaleY: eyeScaleY,
                        gazeX: gazeX,
                        gazeY: gazeY,
                        happyArc: happyArc,
                        smileCurve: smileCurve
                    )
                    .frame(width: size, height: size)
                    .scaleEffect(x: breathScaleX, y: breathScaleY, anchor: UnitPoint(x: 0.5, y: 0.72))
                    .rotationEffect(.degrees(reduceMotion ? 0 : tiltDeg))
                    .offset(y: reduceMotion ? 0 : (extraOffsetY + idleBreathOffset))
                }
            }
        }
        .frame(width: size, height: size)
        .modifier(RuzuOptionalTapModifier(enabled: canTapWiggle, action: triggerTapWiggle))
        .sensoryFeedback(.impact(weight: .light, intensity: 0.55), trigger: tapWiggleTrigger)
        .task(id: ChoreographyKey(state: state, reduceMotion: reduceMotion)) {
            await runStateChoreography()
        }
        .onDisappear {
            wiggleTask?.cancel()
        }
    }

    private var idleBreathOffset: CGFloat {
        guard !reduceMotion, state == .idle else { return 0 }
        return breathPhase ? -(size * 0.025) : 0
    }

    private var breathScaleX: CGFloat {
        guard !reduceMotion, state == .idle else { return bodyScaleX }
        return bodyScaleX * (breathPhase ? 1.012 : 1.0)
    }

    private var breathScaleY: CGFloat {
        guard !reduceMotion, state == .idle else { return bodyScaleY }
        return bodyScaleY * (breathPhase ? 1.012 : 1.0)
    }

    private func animatedBodyTilt(at t: TimeInterval) -> Double {
        switch state {
        case .thinking:
            return sin(t * (.pi * 2.0 / 3.6)) * 4.2
        case .browsing:
            return sin(t * (.pi * 2.0 / 2.6)) * 2.8
        case .listening:
            return -2.8
        case .speaking:
            return sin(t * (.pi * 2.0 / 1.4)) * 1.4
        default:
            return 0.0
        }
    }

    private func animatedBodyOffsetY(at t: TimeInterval) -> CGFloat {
        switch state {
        case .thinking:
            return CGFloat((sin(t * (.pi * 2.0 / 1.8)) - 1.0) * 0.5) * (size * 0.045)
        case .browsing:
            return CGFloat((sin(t * (.pi * 2.0 / 1.5)) - 1.0) * 0.5) * (size * 0.036)
        case .speaking:
            return CGFloat((sin(t * (.pi * 2.0 / 0.52)) - 1.0) * 0.5) * (size * 0.024)
        default:
            return 0
        }
    }

    private func animatedBodyScale(at t: TimeInterval) -> (x: CGFloat, y: CGFloat) {
        switch state {
        case .listening:
            // Subtle attentive 1.00 <-> 1.04 pulse (650ms period)
            let s = CGFloat(1.0 + 0.02 * (1.0 + sin(t * (.pi * 2.0 / 0.65))))
            return (s, s)
        case .speaking:
            let wave = CGFloat(sin(t * (.pi * 2.0 / 0.52))) * 0.018
            return (1.0 + wave, 1.0 - wave)
        default:
            return (1.0, 1.0)
        }
    }

    // MARK: - Ambient Halo & State Accessories

    /// Active halo rendered inside the single shared TimelineView (zero duplicate timelines).
    @ViewBuilder
    private func activeHaloLayer(at t: TimeInterval) -> some View {
        switch state {
        case .thinking:
            ZStack {
                Circle()
                    .fill(RuzuTheme.positive.opacity(0.10 + 0.05 * sin(t * 2.4)))
                    .frame(width: size * 1.26, height: size * 1.26)
                    .blur(radius: size * 0.12)

                if size >= 32 {
                    ForEach(0..<3, id: \.self) { idx in
                        let angle = t * 1.9 + Double(idx) * (.pi * 2.0 / 3.0)
                        let orbitR = size * 0.62
                        Circle()
                            .fill(idx == 0 ? RuzuTheme.accent : RuzuTheme.positive)
                            .frame(width: max(3.5, size * 0.085), height: max(3.5, size * 0.085))
                            .opacity(0.55 + 0.35 * sin(t * 3.0 + Double(idx)))
                            .offset(
                                x: CGFloat(cos(angle)) * orbitR,
                                y: CGFloat(sin(angle)) * orbitR * 0.72
                            )
                    }
                }
            }
            .allowsHitTesting(false)

        case .browsing:
            Circle()
                .trim(from: 0.0, to: 0.28)
                .stroke(
                    AngularGradient(
                        colors: [.clear, RuzuTheme.positive.opacity(0.75)],
                        center: .center
                    ),
                    style: StrokeStyle(lineWidth: max(1.6, size * 0.045), lineCap: .round)
                )
                .frame(width: size * 1.22, height: size * 1.22)
                .rotationEffect(.radians(t * 2.4))
                .allowsHitTesting(false)

        case .listening:
            ZStack {
                ForEach(0..<2, id: \.self) { idx in
                    let phase = (t * 0.85 + Double(idx) * 0.5).truncatingRemainder(dividingBy: 1.0)
                    Circle()
                        .stroke(RuzuTheme.positive.opacity((1.0 - phase) * 0.45), lineWidth: max(1.4, size * 0.032))
                        .frame(
                            width: size * (1.02 + CGFloat(phase) * 0.46),
                            height: size * (1.02 + CGFloat(phase) * 0.46)
                        )
                }
            }
            .allowsHitTesting(false)

        case .speaking:
            let pulse = CGFloat(1.16 + 0.08 * sin(t * 7.5))
            Circle()
                .fill(RuzuTheme.positive.opacity(0.14))
                .frame(width: size * pulse, height: size * pulse)
                .blur(radius: size * 0.10)
                .allowsHitTesting(false)

        default:
            EmptyView()
        }
    }

    /// Halo layer for non-continuous states (`.idle`, `.launch`, `.shield`, `.happy`) & Reduce Motion fallbacks.
    @ViewBuilder
    private var staticOrEventHaloLayer: some View {
        switch state {
        case .idle:
            Circle()
                .fill(RuzuTheme.positive.opacity(colorScheme == .dark ? 0.08 : 0.05))
                .frame(width: size * 1.24, height: size * 1.24)
                .blur(radius: size * 0.14)
                .allowsHitTesting(false)

        case .launch:
            if !reduceMotion {
                Circle()
                    .stroke(RuzuTheme.seal.opacity(0.32 * Double(1.0 - launchBloomProgress)), lineWidth: max(1.6, size * 0.032))
                    .frame(
                        width: size * (0.96 + 0.44 * launchBloomProgress),
                        height: size * (0.96 + 0.44 * launchBloomProgress)
                    )
                    .allowsHitTesting(false)
            }

        case .thinking:
            Circle()
                .stroke(RuzuTheme.positive.opacity(0.28), lineWidth: 1.2)
                .frame(width: size * 1.18, height: size * 1.18)
                .allowsHitTesting(false)

        case .browsing:
            Circle()
                .stroke(RuzuTheme.positive.opacity(0.38), lineWidth: 1.5)
                .frame(width: size * 1.18, height: size * 1.18)
                .allowsHitTesting(false)

        case .listening:
            Circle()
                .stroke(RuzuTheme.positive.opacity(0.42), lineWidth: 1.5)
                .frame(width: size * 1.20, height: size * 1.20)
                .allowsHitTesting(false)

        case .speaking:
            Circle()
                .fill(RuzuTheme.positive.opacity(0.14))
                .frame(width: size * 1.22, height: size * 1.22)
                .allowsHitTesting(false)

        case .shield:
            let ringDiameter = size * 1.36
            if reduceMotion {
                ZStack {
                    Circle()
                        .fill(RuzuTheme.accent.opacity(0.08))
                        .frame(width: ringDiameter, height: ringDiameter)
                    Circle()
                        .stroke(RuzuTheme.accent.opacity(0.55), lineWidth: max(1.6, size * 0.04))
                        .frame(width: ringDiameter, height: ringDiameter)
                }
                .allowsHitTesting(false)
            } else {
                // Only the slow radar sweep ticks; the free-standing mascot face stays rock-steady
                TimelineView(.animation(paused: reduceMotion)) { timeline in
                    let t = timeline.date.timeIntervalSinceReferenceDate
                    ZStack {
                        Circle()
                            .fill(RuzuTheme.accent.opacity(0.07))
                            .frame(width: ringDiameter, height: ringDiameter)
                        Circle()
                            .stroke(RuzuTheme.accent.opacity(0.24), lineWidth: max(1.4, size * 0.035))
                            .frame(width: ringDiameter, height: ringDiameter)
                        Circle()
                            .trim(from: 0.0, to: 0.32)
                            .stroke(
                                RuzuTheme.accent.opacity(0.80),
                                style: StrokeStyle(lineWidth: max(1.8, size * 0.045), lineCap: .round)
                            )
                            .frame(width: ringDiameter, height: ringDiameter)
                            .rotationEffect(.radians(t * (.pi * 2.0 / 3.6)))
                    }
                    .allowsHitTesting(false)
                }
            }

        case .happy:
            if !reduceMotion && size >= 32 {
                ZStack {
                    ForEach(0..<3, id: \.self) { idx in
                        let angle = (-Double.pi * 0.78) + Double(idx) * (Double.pi * 0.28)
                        let dist = size * (0.48 + 0.36 * sparkleProgress)
                        Image(systemName: "sparkle")
                            .font(.system(size: max(8, size * 0.16), weight: .bold))
                            .foregroundStyle(idx == 1 ? RuzuTheme.accent : RuzuTheme.positive)
                            .opacity(Double(max(0, 1.0 - sparkleProgress)))
                            .scaleEffect(0.6 + 0.5 * sparkleProgress)
                            .offset(x: CGFloat(cos(angle)) * dist, y: CGFloat(sin(angle)) * dist)
                    }
                }
                .allowsHitTesting(false)
            }
        }
    }

    // MARK: - Choreography Engine

    @MainActor
    private func runStateChoreography() async {
        // Reset per-state transforms cleanly without leaking repeating animations
        var resetTx = Transaction()
        resetTx.disablesAnimations = true
        withTransaction(resetTx) {
            breathPhase = false
            tiltDeg = 0
            bodyScaleX = 1.0
            bodyScaleY = 1.0
            extraOffsetY = 0
        }

        if reduceMotion {
            applyStaticStatePose()
            return
        }

        switch state {
        case .idle:
            withAnimation(.easeInOut(duration: 0.22)) {
                eyeScaleY = 1.0
                gazeX = 0
                gazeY = 0
                happyArc = 0
                smileCurve = 25
            }
            // Yield 1 frame so breathPhase reset commits before restarting repeatForever
            try? await Task.sleep(for: .milliseconds(16))
            guard !Task.isCancelled else { return }
            withAnimation(.easeInOut(duration: 2.6).repeatForever(autoreverses: true)) {
                breathPhase = true
            }
            await runOrganicIdleLoop()

        case .launch:
            // Commit starting stamp pose on frame 0 without animation, then yield 1 frame
            withTransaction(resetTx) {
                eyeScaleY = 1.0
                gazeX = 0
                gazeY = 0
                happyArc = 0
                smileCurve = 12
                bodyScaleX = 0.86
                bodyScaleY = 0.86
                extraOffsetY = size * 0.08
                launchBloomProgress = 0.0
            }
            try? await Task.sleep(for: .milliseconds(16))
            guard !Task.isCancelled else { return }

            withAnimation(RuzuMotion.playfulBounce) {
                bodyScaleX = 1.0
                bodyScaleY = 1.0
                extraOffsetY = 0
                smileCurve = 32
            }
            withAnimation(.easeOut(duration: 0.50)) {
                launchBloomProgress = 1.0
            }
            try? await Task.sleep(for: .milliseconds(210))
            guard !Task.isCancelled else { return }
            await performBlink(doubleBlinkAllowed: false)
            withAnimation(.easeInOut(duration: 0.22)) {
                smileCurve = 25
            }

        case .thinking:
            withAnimation(RuzuMotion.spatialDefault) {
                eyeScaleY = 1.0
                gazeX = 18
                gazeY = -14
                happyArc = 0
                smileCurve = 10
            }
            await runThinkingLoop()

        case .browsing:
            withAnimation(RuzuMotion.spatialFast) {
                eyeScaleY = 1.0
                happyArc = 0
                smileCurve = 18
            }
            await runBrowsingLoop()

        case .listening:
            withAnimation(RuzuMotion.spatialFast) {
                eyeScaleY = 1.08
                gazeX = 0
                gazeY = -4
                happyArc = 0
                smileCurve = 22
            }
            await runSlowBlinkLoop(minMs: 3600, maxMs: 5600)

        case .speaking:
            withAnimation(RuzuMotion.spatialFast) {
                eyeScaleY = 0.94
                gazeX = 0
                gazeY = 0
                happyArc = 0
                smileCurve = 24
            }
            await runSlowBlinkLoop(minMs: 3000, maxMs: 5000)

        case .shield:
            // Zero playful bounce or tilt — grounded, steady posture
            withAnimation(.easeInOut(duration: 0.25)) {
                eyeScaleY = 1.0
                gazeX = 0
                gazeY = 0
                happyArc = 0
                smileCurve = 14
            }
            await runSlowBlinkLoop(minMs: 5000, maxMs: 7000)

        case .happy:
            withTransaction(resetTx) {
                sparkleProgress = 0.0
            }
            // Anticipation squash
            withAnimation(.easeOut(duration: 0.09)) {
                bodyScaleX = 1.08
                bodyScaleY = 0.92
                extraOffsetY = size * 0.04
            }
            try? await Task.sleep(for: .milliseconds(90))
            guard !Task.isCancelled else { return }
            // Joyful elastic hop + ^ ^ crescent eyes + sparkles
            withAnimation(RuzuMotion.playfulBounce) {
                bodyScaleX = 0.96
                bodyScaleY = 1.05
                extraOffsetY = -(size * 0.12)
                happyArc = 1.0
                smileCurve = 40
            }
            withAnimation(.easeOut(duration: 0.60)) {
                sparkleProgress = 1.0
            }
            try? await Task.sleep(for: .milliseconds(260))
            guard !Task.isCancelled else { return }
            withAnimation(RuzuMotion.spatialDefault) {
                bodyScaleX = 1.0
                bodyScaleY = 1.0
                extraOffsetY = 0
            }
            try? await Task.sleep(for: .milliseconds(220))
            guard !Task.isCancelled else { return }
            withAnimation(.easeInOut(duration: 0.22)) {
                happyArc = 0.0
                smileCurve = 25
            }
        }
    }

    @MainActor
    private func applyStaticStatePose() {
        switch state {
        case .idle:
            eyeScaleY = 1.0; gazeX = 0; gazeY = 0; happyArc = 0; smileCurve = 25
        case .launch:
            eyeScaleY = 1.0; gazeX = 0; gazeY = 0; happyArc = 0; smileCurve = 30
        case .thinking:
            eyeScaleY = 1.0; gazeX = 16; gazeY = -12; happyArc = 0; smileCurve = 10
        case .browsing:
            eyeScaleY = 1.0; gazeX = 18; gazeY = -4; happyArc = 0; smileCurve = 18
        case .listening:
            eyeScaleY = 1.06; gazeX = 0; gazeY = -4; happyArc = 0; smileCurve = 22
        case .speaking:
            eyeScaleY = 0.96; gazeX = 0; gazeY = 0; happyArc = 0; smileCurve = 28
        case .shield:
            eyeScaleY = 1.0; gazeX = 0; gazeY = 0; happyArc = 0; smileCurve = 14
        case .happy:
            eyeScaleY = 1.0; gazeX = 0; gazeY = 0; happyArc = 1.0; smileCurve = 40
        }
    }

    @MainActor
    private func runOrganicIdleLoop() async {
        var elapsedSinceGlanceMs = 0
        var nextGlanceTargetMs = Int.random(in: 8000...13500)

        while !Task.isCancelled {
            let waitMs = Int.random(in: 3200...5800)
            try? await Task.sleep(for: .milliseconds(waitMs))
            guard !Task.isCancelled else { return }

            await performBlink(doubleBlinkAllowed: true)

            elapsedSinceGlanceMs += waitMs
            if elapsedSinceGlanceMs >= nextGlanceTargetMs {
                elapsedSinceGlanceMs = 0
                nextGlanceTargetMs = Int.random(in: 8000...14000)

                let gx = CGFloat(Bool.random() ? Double.random(in: 9...15) : Double.random(in: -15 ... -9))
                let gy = CGFloat(Double.random(in: -5...4))
                withAnimation(RuzuMotion.spatialFast) {
                    gazeX = gx
                    gazeY = gy
                }
                try? await Task.sleep(for: .milliseconds(Int.random(in: 750...1050)))
                guard !Task.isCancelled else { return }
                withAnimation(RuzuMotion.spatialDefault) {
                    gazeX = 0
                    gazeY = 0
                }
            }
        }
    }

    @MainActor
    private func runThinkingLoop() async {
        var driftRight = true
        while !Task.isCancelled {
            let waitMs = Int.random(in: 2400...4000)
            try? await Task.sleep(for: .milliseconds(waitMs))
            guard !Task.isCancelled else { return }

            await performBlink(doubleBlinkAllowed: false)
            driftRight.toggle()
            withAnimation(.easeInOut(duration: 0.7)) {
                gazeX = driftRight ? 18 : 10
                gazeY = driftRight ? -14 : -17
            }
        }
    }

    @MainActor
    private func runBrowsingLoop() async {
        while !Task.isCancelled {
            withAnimation(RuzuMotion.spatialFast) {
                gazeX = -24
                gazeY = -4
            }
            try? await Task.sleep(for: .milliseconds(550))
            guard !Task.isCancelled else { return }

            withAnimation(RuzuMotion.spatialFast) {
                gazeX = 24
                gazeY = -4
            }
            try? await Task.sleep(for: .milliseconds(550))
            guard !Task.isCancelled else { return }

            withAnimation(RuzuMotion.spatialFast) {
                gazeX = 0
                gazeY = -2
            }
            try? await Task.sleep(for: .milliseconds(260))
            guard !Task.isCancelled else { return }
            await performBlink(doubleBlinkAllowed: false)
        }
    }

    @MainActor
    private func runSlowBlinkLoop(minMs: Int, maxMs: Int) async {
        while !Task.isCancelled {
            try? await Task.sleep(for: .milliseconds(Int.random(in: minMs...maxMs)))
            guard !Task.isCancelled else { return }
            await performBlink(doubleBlinkAllowed: false)
        }
    }

    @MainActor
    private func performBlink(doubleBlinkAllowed: Bool) async {
        let baseScale: CGFloat = (state == .listening) ? 1.08 : (state == .speaking ? 0.94 : 1.0)
        withAnimation(.easeIn(duration: 0.065)) {
            eyeScaleY = 0.10
        }
        try? await Task.sleep(for: .milliseconds(70))
        guard !Task.isCancelled else { return }
        withAnimation(.easeOut(duration: 0.095)) {
            eyeScaleY = baseScale
        }
        if doubleBlinkAllowed && Int.random(in: 0..<100) < 15 {
            try? await Task.sleep(for: .milliseconds(115))
            guard !Task.isCancelled else { return }
            withAnimation(.easeIn(duration: 0.06)) {
                eyeScaleY = 0.10
            }
            try? await Task.sleep(for: .milliseconds(65))
            guard !Task.isCancelled else { return }
            withAnimation(.easeOut(duration: 0.09)) {
                eyeScaleY = baseScale
            }
        }
    }

    @MainActor
    private func triggerTapWiggle() {
        tapWiggleTrigger += 1
        wiggleTask?.cancel()
        wiggleTask = Task { @MainActor in
            if reduceMotion {
                withAnimation(.easeInOut(duration: 0.16)) {
                    happyArc = 1.0
                    smileCurve = 38
                }
                try? await Task.sleep(for: .milliseconds(360))
                guard !Task.isCancelled else { return }
                withAnimation(.easeInOut(duration: 0.18)) {
                    happyArc = 0.0
                    smileCurve = 25
                }
                return
            }

            withAnimation(.spring(response: 0.18, dampingFraction: 0.55)) {
                tiltDeg = -8
                happyArc = 1.0
                smileCurve = 38
                bodyScaleX = 1.04
                bodyScaleY = 0.96
            }
            try? await Task.sleep(for: .milliseconds(110))
            guard !Task.isCancelled else { return }
            withAnimation(.spring(response: 0.18, dampingFraction: 0.55)) {
                tiltDeg = 7
                bodyScaleX = 0.97
                bodyScaleY = 1.04
            }
            try? await Task.sleep(for: .milliseconds(110))
            guard !Task.isCancelled else { return }
            withAnimation(.spring(response: 0.22, dampingFraction: 0.62)) {
                tiltDeg = -3
                bodyScaleX = 1.0
                bodyScaleY = 1.0
            }
            try? await Task.sleep(for: .milliseconds(120))
            guard !Task.isCancelled else { return }
            withAnimation(RuzuMotion.spatialDefault) {
                tiltDeg = 0
                happyArc = 0.0
                smileCurve = 25
            }
        }
    }
}

/// Attaches a tap gesture ONLY when enabled, preventing non-interactive mascots inside Buttons from swallowing taps.
private struct RuzuOptionalTapModifier: ViewModifier {
    let enabled: Bool
    let action: () -> Void

    func body(content: Content) -> some View {
        if enabled {
            content
                .contentShape(Rectangle())
                .onTapGesture(perform: action)
        } else {
            content
        }
    }
}

/// Animatable Canvas rendering the canonical 1000×1000 Ruzu silhouette and expressive eyes/mouth.
private struct RuzuMascotFaceCanvas: View, Animatable {
    let bodyColor: Color
    let faceColor: Color
    let catchlightColor: Color
    let showSealBackground: Bool

    var eyeScaleY: CGFloat
    var gazeX: CGFloat
    var gazeY: CGFloat
    var happyArc: CGFloat
    var smileCurve: CGFloat

    var animatableData: AnimatablePair<
        AnimatablePair<CGFloat, CGFloat>,
        AnimatablePair<CGFloat, AnimatablePair<CGFloat, CGFloat>>
    > {
        get {
            AnimatablePair(
                AnimatablePair(eyeScaleY, gazeX),
                AnimatablePair(gazeY, AnimatablePair(happyArc, smileCurve))
            )
        }
        set {
            eyeScaleY = newValue.first.first
            gazeX = newValue.first.second
            gazeY = newValue.second.first
            happyArc = newValue.second.second.first
            smileCurve = newValue.second.second.second
        }
    }

    var body: some View {
        Canvas { ctx, canvasSize in
            let w = canvasSize.width
            let h = canvasSize.height
            let baseS = min(w, h) / 1000.0

            if showSealBackground {
                let sealRect = CGRect(origin: .zero, size: canvasSize)
                ctx.fill(
                    Path(roundedRect: sealRect, cornerRadius: 224 * baseS),
                    with: .color(RuzuTheme.seal)
                )
            }

            let s = showSealBackground ? baseS : min(w, h) / 620.0
            let ox = showSealBackground ? 0.0 : (w - 1000.0 * s) / 2.0
            let oy = showSealBackground ? 0.0 : (h - 976.0 * s) / 2.0
            func pt(_ x: Double, _ y: Double) -> CGPoint { CGPoint(x: ox + CGFloat(x) * s, y: oy + CGFloat(y) * s) }

            // Canonical peaked-roof cozy house silhouette
            var silhouette = Path()
            silhouette.move(to: pt(474, 250))
            silhouette.addCurve(to: pt(526, 250), control1: pt(492, 234), control2: pt(508, 234))
            silhouette.addCurve(to: pt(742, 434), control1: pt(580, 292), control2: pt(688, 374))
            silhouette.addCurve(to: pt(776, 518), control1: pt(765, 460), control2: pt(776, 485))
            silhouette.addCurve(to: pt(500, 738), control1: pt(776, 628), control2: pt(672, 738))
            silhouette.addCurve(to: pt(224, 518), control1: pt(328, 738), control2: pt(224, 628))
            silhouette.addCurve(to: pt(258, 434), control1: pt(224, 485), control2: pt(235, 460))
            silhouette.addCurve(to: pt(474, 250), control1: pt(312, 374), control2: pt(420, 292))
            silhouette.closeSubpath()
            ctx.fill(silhouette, with: .color(bodyColor))

            let clampedHappy = min(max(happyArc, 0), 1)
            let ovalAlpha = Double(1.0 - clampedHappy)
            let gx = Double(gazeX)
            let gy = Double(gazeY)

            // Standard oval eyes + parallax catchlights
            if ovalAlpha > 0.01 {
                let eyeH = max(8.0, 80.0 * Double(eyeScaleY))
                let leftEye = CGRect(
                    x: ox + CGFloat(379.0 + gx - 36.0) * s,
                    y: oy + CGFloat(477.0 + gy - eyeH / 2.0) * s,
                    width: 72.0 * s,
                    height: CGFloat(eyeH) * s
                )
                let rightEye = CGRect(
                    x: ox + CGFloat(621.0 + gx - 36.0) * s,
                    y: oy + CGFloat(477.0 + gy - eyeH / 2.0) * s,
                    width: 72.0 * s,
                    height: CGFloat(eyeH) * s
                )
                ctx.fill(Path(ellipseIn: leftEye), with: .color(faceColor.opacity(ovalAlpha)))
                ctx.fill(Path(ellipseIn: rightEye), with: .color(faceColor.opacity(ovalAlpha)))

                if eyeScaleY > 0.45 {
                    let hlAlpha = ovalAlpha * Double(min(1.0, (eyeScaleY - 0.45) / 0.35))
                    let hlX = gx * 1.15
                    let hlY = gy * 1.15
                    let leftHl = CGRect(
                        x: ox + CGFloat(371.0 + hlX - 11.5) * s,
                        y: oy + CGFloat(458.0 + hlY - 11.5) * s,
                        width: 23.0 * s,
                        height: 23.0 * s
                    )
                    let rightHl = CGRect(
                        x: ox + CGFloat(613.0 + hlX - 11.5) * s,
                        y: oy + CGFloat(458.0 + hlY - 11.5) * s,
                        width: 23.0 * s,
                        height: 23.0 * s
                    )
                    ctx.fill(Path(ellipseIn: leftHl), with: .color(catchlightColor.opacity(hlAlpha)))
                    ctx.fill(Path(ellipseIn: rightHl), with: .color(catchlightColor.opacity(hlAlpha)))
                }
            }

            // Happy upturned ^ ^ crescent arcs
            if clampedHappy > 0.01 {
                let arcStyle = StrokeStyle(lineWidth: 22.0 * s, lineCap: .round)
                var leftArc = Path()
                leftArc.move(to: pt(345 + gx * 0.5, 484 + gy * 0.5))
                leftArc.addQuadCurve(
                    to: pt(413 + gx * 0.5, 484 + gy * 0.5),
                    control: pt(379 + gx * 0.5, 442 + gy * 0.5)
                )
                var rightArc = Path()
                rightArc.move(to: pt(587 + gx * 0.5, 484 + gy * 0.5))
                rightArc.addQuadCurve(
                    to: pt(655 + gx * 0.5, 484 + gy * 0.5),
                    control: pt(621 + gx * 0.5, 442 + gy * 0.5)
                )
                ctx.stroke(leftArc, with: .color(faceColor.opacity(Double(clampedHappy))), style: arcStyle)
                ctx.stroke(rightArc, with: .color(faceColor.opacity(Double(clampedHappy))), style: arcStyle)
            }

            // Expressive smile curve
            let curveY = 522.0 + Double(smileCurve)
            let mouthOffsetX = gx * 0.25
            let mouthOffsetY = gy * 0.20
            var smile = Path()
            smile.move(to: pt(454 + mouthOffsetX, 522 + mouthOffsetY))
            smile.addCurve(
                to: pt(546 + mouthOffsetX, 522 + mouthOffsetY),
                control1: pt(472 + mouthOffsetX, curveY + mouthOffsetY),
                control2: pt(528 + mouthOffsetX, curveY + mouthOffsetY)
            )
            ctx.stroke(
                smile,
                with: .color(faceColor),
                style: StrokeStyle(lineWidth: 20.0 * s, lineCap: .round)
            )
        }
    }
}

/// Thin compatibility wrapper around `RuzuMascot`.
struct RuzuOrb: View {
    var size: CGFloat = 48
    var state: RuzuMascotState = .idle
    var showSealBackground: Bool = false
    var interactive: Bool = false

    init(size: CGFloat = 48, thinking: Bool = false, showSealBackground: Bool = false) {
        self.size = size
        self.state = thinking ? .thinking : .idle
        self.showSealBackground = showSealBackground
        self.interactive = false
    }

    init(
        size: CGFloat = 48,
        state: RuzuMascotState,
        showSealBackground: Bool = false,
        interactive: Bool = false
    ) {
        self.size = size
        self.state = state
        self.showSealBackground = showSealBackground
        self.interactive = interactive
    }

    var body: some View {
        RuzuMascot(
            size: size,
            state: state,
            showSealBackground: showSealBackground,
            interactive: interactive
        )
    }
}

/// Compact free-standing Ruzu mascot emblem with integrated live connection status dot for floating headers.
struct RuzuSealBadge: View {
    var size: CGFloat = 28
    var state: RuzuMascotState = .idle
    var statusColor: Color? = nil
    var isPulsing: Bool = false

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ZStack(alignment: .bottomTrailing) {
            RuzuMascot(size: size, state: state, showSealBackground: false, interactive: false)
                .shadow(
                    color: RuzuTheme.seal.opacity(colorScheme == .dark ? 0.14 : 0.20),
                    radius: 4,
                    x: 0,
                    y: 1.5
                )

            if let statusColor {
                let dotSize = max(8.0, size * 0.30)
                ZStack {
                    if isPulsing && !reduceMotion {
                        TimelineView(.animation(paused: reduceMotion)) { timeline in
                            let phase = (timeline.date.timeIntervalSinceReferenceDate / 1.25)
                                .truncatingRemainder(dividingBy: 1.0)
                            Circle()
                                .fill(statusColor.opacity(0.55 * (1.0 - phase)))
                                .frame(
                                    width: dotSize * CGFloat(1.0 + 0.90 * phase),
                                    height: dotSize * CGFloat(1.0 + 0.90 * phase)
                                )
                        }
                    }
                    Circle()
                        .fill(statusColor)
                        .frame(width: dotSize, height: dotSize)
                        .overlay(
                            Circle()
                                .stroke(RuzuTheme.bg, lineWidth: 1.75)
                        )
                }
                .offset(x: 2, y: 2)
            }
        }
        .frame(width: size, height: size)
    }
}
