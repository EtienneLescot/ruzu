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

/// Official vectorized Ruzu mascot (1000×1000 house silhouette, free-standing in-app),
/// upgraded with cartoon kawaii cheek blushes, double specular catchlights, cheerful open `D` smile
/// with peach tongue, 4-point kawaii stars (`✦`), top joy burst ticks, 8 expressive states,
/// organic randomized blinking/glancing, interactive tap-wiggle, and full Reduce Motion support.
struct RuzuMascot: View {
    var size: CGFloat = 56
    var state: RuzuMascotState = .idle
    var showSealBackground: Bool = false
    var interactive: Bool = false

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    // Discrete & organic animated facial channels
    @State private var eyeScaleY: CGFloat = 1.0
    @State private var gazeX: CGFloat = 0.0
    @State private var gazeY: CGFloat = 0.0
    @State private var happyArc: CGFloat = 0.0
    @State private var smileCurve: CGFloat = 25.0
    @State private var openMouth: CGFloat = 0.0
    @State private var cheekBloom: CGFloat = 0.0

    // Body transform & accent channels
    @State private var breathPhase = false
    @State private var tiltDeg: Double = 0.0
    @State private var bodyScaleX: CGFloat = 1.0
    @State private var bodyScaleY: CGFloat = 1.0
    @State private var extraOffsetY: CGFloat = 0.0
    @State private var launchBloomProgress: CGFloat = 0.0
    @State private var joyAccentProgress: CGFloat = 0.0
    @State private var joyAccentOpacity: Double = 0.0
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

    static let lightCoralBody = Color(red: 0xD8 / 255.0, green: 0x4E / 255.0, blue: 0x36 / 255.0)
    static let lightForestFace = Color(red: 0x16 / 255.0, green: 0x44 / 255.0, blue: 0x2A / 255.0)
    static let kawaiiPeachBlush = Color(red: 1.0, green: 0x9F / 255.0, blue: 0x89 / 255.0)

    var body: some View {
        let isDarkOrSeal = showSealBackground || colorScheme == .dark
        let bodyColor = isDarkOrSeal ? RuzuTheme.mascotPaper : Self.lightCoralBody
        let faceColor = isDarkOrSeal ? RuzuTheme.seal : Self.lightForestFace
        let catchlightColor = isDarkOrSeal ? RuzuTheme.mascotPaper : Color.white
        let showKawaiiDetails = size >= 36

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
                            isDarkMode: colorScheme == .dark,
                            showSealBackground: showSealBackground,
                            showKawaiiDetails: showKawaiiDetails,
                            eyeScaleY: eyeScaleY,
                            gazeX: gazeX,
                            gazeY: gazeY,
                            happyArc: happyArc,
                            smileCurve: liveSmile,
                            openMouth: openMouth,
                            cheekBloom: cheekBloom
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
                        isDarkMode: colorScheme == .dark,
                        showSealBackground: showSealBackground,
                        showKawaiiDetails: showKawaiiDetails,
                        eyeScaleY: eyeScaleY,
                        gazeX: gazeX,
                        gazeY: gazeY,
                        happyArc: happyArc,
                        smileCurve: smileCurve,
                        openMouth: openMouth,
                        cheekBloom: cheekBloom
                    )
                    .frame(width: size, height: size)
                    .scaleEffect(x: breathScaleX, y: breathScaleY, anchor: UnitPoint(x: 0.5, y: 0.72))
                    .rotationEffect(.degrees(reduceMotion ? 0 : tiltDeg))
                    .offset(y: reduceMotion ? 0 : (extraOffsetY + idleBreathOffset))

                    if !reduceMotion && size >= 32 {
                        RuzuKawaiiAccentsLayer(
                            size: size,
                            progress: joyAccentProgress,
                            burstOpacity: joyAccentOpacity
                        )
                    }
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
            EmptyView()
        }
    }

    // MARK: - Choreography Engine

    @MainActor
    private func runStateChoreography() async {
        var resetTx = Transaction()
        resetTx.disablesAnimations = true
        withTransaction(resetTx) {
            breathPhase = false
            tiltDeg = 0
            bodyScaleX = 1.0
            bodyScaleY = 1.0
            extraOffsetY = 0
            joyAccentProgress = 0
            joyAccentOpacity = 0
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
                openMouth = 0
                cheekBloom = 0
            }
            try? await Task.sleep(for: .milliseconds(16))
            guard !Task.isCancelled else { return }
            withAnimation(.easeInOut(duration: 2.6).repeatForever(autoreverses: true)) {
                breathPhase = true
            }
            await runOrganicIdleLoop()

        case .launch:
            // Cartoon kawaii launch hop: anticipation squish -> joyful ^ ^ + open D smile + ✦ stars -> jelly landing + blink
            withTransaction(resetTx) {
                eyeScaleY = 1.0
                gazeX = 0
                gazeY = 0
                happyArc = 0
                smileCurve = 24
                openMouth = 0
                cheekBloom = 0.25
                bodyScaleX = 1.15
                bodyScaleY = 0.86
                extraOffsetY = size * 0.07
                tiltDeg = -2.5
                launchBloomProgress = 0.0
                joyAccentProgress = 0.0
                joyAccentOpacity = 0.0
            }
            try? await Task.sleep(for: .milliseconds(16))
            guard !Task.isCancelled else { return }

            // Anticipation hold -> elastic cartoon hop apex
            try? await Task.sleep(for: .milliseconds(140))
            guard !Task.isCancelled else { return }

            withAnimation(RuzuMotion.playfulBounce) {
                bodyScaleX = 0.93
                bodyScaleY = 1.09
                extraOffsetY = -(size * 0.16)
                tiltDeg = 7.5
                happyArc = 1.0
                openMouth = 1.0
                cheekBloom = 1.0
                joyAccentOpacity = 1.0
            }
            withAnimation(.easeOut(duration: 0.62)) {
                launchBloomProgress = 1.0
                joyAccentProgress = 0.85
            }
            try? await Task.sleep(for: .milliseconds(210))
            guard !Task.isCancelled else { return }
            withAnimation(.spring(response: 0.22, dampingFraction: 0.56)) {
                tiltDeg = -6.5
                bodyScaleX = 1.02
                bodyScaleY = 0.99
            }
            try? await Task.sleep(for: .milliseconds(340))
            guard !Task.isCancelled else { return }
            // Springy jelly wobble landing
            withAnimation(.spring(response: 0.22, dampingFraction: 0.52)) {
                bodyScaleX = 1.09
                bodyScaleY = 0.91
                extraOffsetY = size * 0.03
                tiltDeg = 2.0
                joyAccentOpacity = 0.0
            }
            try? await Task.sleep(for: .milliseconds(130))
            guard !Task.isCancelled else { return }
            withAnimation(RuzuMotion.spatialDefault) {
                bodyScaleX = 1.0
                bodyScaleY = 1.0
                extraOffsetY = 0
                tiltDeg = 0
                happyArc = 0.0
                openMouth = 0.0
                cheekBloom = 0.0
                smileCurve = 25
            }
            try? await Task.sleep(for: .milliseconds(110))
            guard !Task.isCancelled else { return }
            await performBlink(doubleBlinkAllowed: false)

        case .thinking:
            withAnimation(RuzuMotion.spatialDefault) {
                eyeScaleY = 1.0
                gazeX = 18
                gazeY = -14
                happyArc = 0
                smileCurve = 10
                openMouth = 0
                cheekBloom = 0
            }
            await runThinkingLoop()

        case .browsing:
            withAnimation(RuzuMotion.spatialFast) {
                eyeScaleY = 1.0
                happyArc = 0
                smileCurve = 18
                openMouth = 0
                cheekBloom = 0.15
            }
            await runBrowsingLoop()

        case .listening:
            withAnimation(RuzuMotion.spatialFast) {
                eyeScaleY = 1.08
                gazeX = 0
                gazeY = -4
                happyArc = 0
                smileCurve = 22
                openMouth = 0
                cheekBloom = 0.20
            }
            await runSlowBlinkLoop(minMs: 3600, maxMs: 5600)

        case .speaking:
            withAnimation(RuzuMotion.spatialFast) {
                eyeScaleY = 0.94
                gazeX = 0
                gazeY = 0
                happyArc = 0
                smileCurve = 24
                openMouth = 0
                cheekBloom = 0.20
            }
            await runSlowBlinkLoop(minMs: 3000, maxMs: 5000)

        case .shield:
            withAnimation(.easeInOut(duration: 0.25)) {
                eyeScaleY = 1.0
                gazeX = 0
                gazeY = 0
                happyArc = 0
                smileCurve = 14
                openMouth = 0
                cheekBloom = 0
            }
            await runSlowBlinkLoop(minMs: 5000, maxMs: 7000)

        case .happy:
            withTransaction(resetTx) {
                joyAccentProgress = 0.0
                joyAccentOpacity = 0.0
            }
            // Juicy anticipation squish
            withAnimation(.easeOut(duration: 0.09)) {
                bodyScaleX = 1.13
                bodyScaleY = 0.88
                extraOffsetY = size * 0.05
                tiltDeg = -2.5
                cheekBloom = 0.65
            }
            try? await Task.sleep(for: .milliseconds(90))
            guard !Task.isCancelled else { return }
            // Joyful elastic cartoon hop + ^ ^ eyes + open D mouth + peach tongue + ✦ stars
            withAnimation(RuzuMotion.playfulBounce) {
                bodyScaleX = 0.94
                bodyScaleY = 1.08
                extraOffsetY = -(size * 0.14)
                tiltDeg = 8.0
                happyArc = 1.0
                openMouth = 1.0
                cheekBloom = 1.0
                smileCurve = 40
                joyAccentOpacity = 1.0
            }
            withAnimation(.easeOut(duration: 0.56)) {
                joyAccentProgress = 0.92
            }
            try? await Task.sleep(for: .milliseconds(210))
            guard !Task.isCancelled else { return }
            withAnimation(.spring(response: 0.22, dampingFraction: 0.56)) {
                tiltDeg = -6.0
                bodyScaleX = 1.02
                bodyScaleY = 0.99
            }
            try? await Task.sleep(for: .milliseconds(280))
            guard !Task.isCancelled else { return }
            // Jelly landing wobble & return to gentle smile
            withAnimation(.spring(response: 0.24, dampingFraction: 0.58)) {
                bodyScaleX = 1.06
                bodyScaleY = 0.94
                extraOffsetY = size * 0.02
                tiltDeg = 0
                joyAccentOpacity = 0.0
            }
            try? await Task.sleep(for: .milliseconds(100))
            guard !Task.isCancelled else { return }
            withAnimation(RuzuMotion.spatialDefault) {
                bodyScaleX = 1.0
                bodyScaleY = 1.0
                extraOffsetY = 0
                happyArc = 0.0
                openMouth = 0.0
                cheekBloom = 0.0
                smileCurve = 25
            }
        }
    }

    @MainActor
    private func applyStaticStatePose() {
        switch state {
        case .idle:
            eyeScaleY = 1.0; gazeX = 0; gazeY = 0; happyArc = 0; smileCurve = 25; openMouth = 0; cheekBloom = 0
        case .launch:
            eyeScaleY = 1.0; gazeX = 0; gazeY = 0; happyArc = 1.0; smileCurve = 32; openMouth = 1.0; cheekBloom = 0.85
        case .thinking:
            eyeScaleY = 1.0; gazeX = 16; gazeY = -12; happyArc = 0; smileCurve = 10; openMouth = 0; cheekBloom = 0
        case .browsing:
            eyeScaleY = 1.0; gazeX = 18; gazeY = -4; happyArc = 0; smileCurve = 18; openMouth = 0; cheekBloom = 0.1
        case .listening:
            eyeScaleY = 1.06; gazeX = 0; gazeY = -4; happyArc = 0; smileCurve = 22; openMouth = 0; cheekBloom = 0.15
        case .speaking:
            eyeScaleY = 0.96; gazeX = 0; gazeY = 0; happyArc = 0; smileCurve = 28; openMouth = 0; cheekBloom = 0.15
        case .shield:
            eyeScaleY = 1.0; gazeX = 0; gazeY = 0; happyArc = 0; smileCurve = 14; openMouth = 0; cheekBloom = 0
        case .happy:
            eyeScaleY = 1.0; gazeX = 0; gazeY = 0; happyArc = 1.0; smileCurve = 40; openMouth = 1.0; cheekBloom = 1.0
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
                    openMouth = 1.0
                    cheekBloom = 1.0
                }
                try? await Task.sleep(for: .milliseconds(400))
                guard !Task.isCancelled else { return }
                withAnimation(.easeInOut(duration: 0.18)) {
                    happyArc = 0.0
                    openMouth = 0.0
                    cheekBloom = 0.0
                    smileCurve = 25
                }
                return
            }

            var resetTx = Transaction()
            resetTx.disablesAnimations = true
            withTransaction(resetTx) {
                joyAccentProgress = 0.0
                joyAccentOpacity = 0.0
            }
            try? await Task.sleep(for: .milliseconds(16))
            guard !Task.isCancelled else { return }

            withAnimation(.spring(response: 0.16, dampingFraction: 0.52)) {
                tiltDeg = -9
                happyArc = 1.0
                openMouth = 1.0
                cheekBloom = 1.0
                bodyScaleX = 1.08
                bodyScaleY = 0.92
                extraOffsetY = -(size * 0.08)
                joyAccentOpacity = 1.0
            }
            withAnimation(.easeOut(duration: 0.45)) {
                joyAccentProgress = 0.95
            }
            try? await Task.sleep(for: .milliseconds(120))
            guard !Task.isCancelled else { return }
            withAnimation(.spring(response: 0.18, dampingFraction: 0.52)) {
                tiltDeg = 8
                bodyScaleX = 0.95
                bodyScaleY = 1.06
                extraOffsetY = -(size * 0.11)
            }
            try? await Task.sleep(for: .milliseconds(130))
            guard !Task.isCancelled else { return }
            withAnimation(.spring(response: 0.22, dampingFraction: 0.58)) {
                tiltDeg = -3.5
                bodyScaleX = 1.05
                bodyScaleY = 0.95
                extraOffsetY = 0
                joyAccentOpacity = 0.0
            }
            try? await Task.sleep(for: .milliseconds(140))
            guard !Task.isCancelled else { return }
            withAnimation(RuzuMotion.spatialDefault) {
                tiltDeg = 0
                bodyScaleX = 1.0
                bodyScaleY = 1.0
                happyArc = 0.0
                openMouth = 0.0
                cheekBloom = 0.0
                smileCurve = 25
            }
        }
    }
}

/// Crisp 4-point kawaii stars (`✦`) + 3 subtle radiating top joy burst ticks for `Launch`, `Happy`, and tap-wiggle.
struct RuzuKawaiiAccentsLayer: View, Animatable {
    let size: CGFloat
    var progress: CGFloat
    var burstOpacity: Double

    var animatableData: AnimatablePair<CGFloat, Double> {
        get { AnimatablePair(progress, burstOpacity) }
        set {
            progress = newValue.first
            burstOpacity = newValue.second
        }
    }

    private struct StarMetrics {
        let radius: CGFloat
        let color: Color
        let x: CGFloat
        let y: CGFloat
        let rotationDeg: Double
        let scale: CGFloat
        let alpha: Double
    }

    private var clampedProgress: Double {
        min(max(Double(progress), 0.0), 1.0)
    }

    private var easeOutProgress: Double {
        let inv = 1.0 - clampedProgress
        return 1.0 - inv * inv * inv
    }

    private var effectiveAlpha: Double {
        let p = clampedProgress
        let fade = p < 0.55 ? 1.0 : max(0.0, 1.0 - (p - 0.55) / 0.45)
        return burstOpacity * fade
    }

    private func starScale(base: Double, gain: Double, speed: Double, taper: Double, p: Double) -> CGFloat {
        let ramp = min(1.0, p * speed)
        let decay = 1.0 - taper * p
        return CGFloat(base + gain * ramp * decay)
    }

    private var leftStar: StarMetrics {
        let p = clampedProgress
        let e = easeOutProgress
        return StarMetrics(
            radius: max(5.5, size * 0.13),
            color: RuzuTheme.jade,
            x: -size * CGFloat(0.42 + 0.26 * e),
            y: -size * CGFloat(0.32 + 0.22 * e),
            rotationDeg: 52.0 * p,
            scale: starScale(base: 0.45, gain: 0.65, speed: 3.0, taper: 0.18, p: p),
            alpha: effectiveAlpha
        )
    }

    private var topRightStar: StarMetrics {
        let p = clampedProgress
        let e = easeOutProgress
        return StarMetrics(
            radius: max(5.0, size * 0.115),
            color: RuzuTheme.accent,
            x: size * CGFloat(0.42 + 0.24 * e),
            y: -size * CGFloat(0.34 + 0.20 * e),
            rotationDeg: -48.0 * p,
            scale: starScale(base: 0.40, gain: 0.68, speed: 2.8, taper: 0.16, p: p),
            alpha: effectiveAlpha
        )
    }

    private var sideRightStar: StarMetrics {
        let p = clampedProgress
        let e = easeOutProgress
        return StarMetrics(
            radius: max(4.2, size * 0.09),
            color: RuzuTheme.jade,
            x: size * CGFloat(0.50 + 0.16 * e),
            y: size * CGFloat(0.02 + 0.06 * e),
            rotationDeg: 38.0 * p,
            scale: starScale(base: 0.38, gain: 0.66, speed: 2.6, taper: 0.18, p: p),
            alpha: effectiveAlpha * 0.92
        )
    }

    var body: some View {
        let alpha = effectiveAlpha
        Group {
            if alpha > 0.005 {
                ZStack {
                    kawaiiStar(leftStar)
                    kawaiiStar(topRightStar)
                    kawaiiStar(sideRightStar)
                    roofTicksCanvas(easeOut: easeOutProgress, alpha: alpha)
                }
            }
        }
        .allowsHitTesting(false)
    }

    private func kawaiiStar(_ spec: StarMetrics) -> some View {
        let diameter = spec.radius * 2.0
        return RuzuFourPointStarShape()
            .fill(spec.color.opacity(spec.alpha))
            .frame(width: diameter, height: diameter)
            .scaleEffect(spec.scale)
            .rotationEffect(.degrees(spec.rotationDeg))
            .offset(x: spec.x, y: spec.y)
    }

    private func roofTicksCanvas(easeOut: Double, alpha: Double) -> some View {
        let canvasSide = size * 1.65
        return Canvas { ctx, canvasSize in
            drawRoofTicks(in: &ctx, canvasSize: canvasSize, easeOut: easeOut, alpha: alpha)
        }
        .frame(width: canvasSide, height: canvasSide)
    }

    private func drawRoofTicks(
        in ctx: inout GraphicsContext,
        canvasSize: CGSize,
        easeOut: Double,
        alpha: Double
    ) {
        let cx = canvasSize.width * 0.5
        let cy = canvasSize.height * 0.5
        let innerR = size * CGFloat(0.54 + 0.07 * easeOut)
        let outerR = size * CGFloat(0.67 + 0.09 * easeOut)
        let lw = max(1.8, size * 0.036)
        let tickAlpha = alpha * 0.85
        let strokeStyle = StrokeStyle(lineWidth: lw, lineCap: .round)

        let ticks: [(Double, Color)] = [
            (-118.0, RuzuTheme.accent),
            (-90.0, RuzuTheme.jade),
            (-62.0, RuzuTheme.accent)
        ]

        for (deg, color) in ticks {
            let rad = deg * Double.pi / 180.0
            let cosVal = CGFloat(cos(rad))
            let sinVal = CGFloat(sin(rad))
            let p0 = CGPoint(x: cx + cosVal * innerR, y: cy + sinVal * innerR)
            let p1 = CGPoint(x: cx + cosVal * outerR, y: cy + sinVal * outerR)
            var tick = Path()
            tick.move(to: p0)
            tick.addLine(to: p1)
            ctx.stroke(tick, with: .color(color.opacity(tickAlpha)), style: strokeStyle)
        }
    }
}

/// Crisp 4-point kawaii sparkle star (`✦`) matching `render-mascot-cute.py`.
private struct RuzuFourPointStarShape: Shape {
    func path(in rect: CGRect) -> Path {
        let cx = rect.midX
        let cy = rect.midY
        let rx = rect.width * 0.5
        let ry = rect.height * 0.5
        let k: CGFloat = 0.12
        var path = Path()
        path.move(to: CGPoint(x: cx, y: cy - ry))
        path.addQuadCurve(to: CGPoint(x: cx + rx, y: cy), control: CGPoint(x: cx + rx * k, y: cy - ry * k))
        path.addQuadCurve(to: CGPoint(x: cx, y: cy + ry), control: CGPoint(x: cx + rx * k, y: cy + ry * k))
        path.addQuadCurve(to: CGPoint(x: cx - rx, y: cy), control: CGPoint(x: cx - rx * k, y: cy + ry * k))
        path.addQuadCurve(to: CGPoint(x: cx, y: cy - ry), control: CGPoint(x: cx - rx * k, y: cy - ry * k))
        path.closeSubpath()
        return path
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

/// Animatable Canvas rendering the canonical 1000×1000 Ruzu silhouette, kawaii cheek blushes,
/// glossy double-catchlight eyes, curved `^ ^` happy eyes, and closed/open `D` smile with peach tongue.
struct RuzuMascotFaceCanvas: View, Animatable {
    let bodyColor: Color
    let faceColor: Color
    let catchlightColor: Color
    let isDarkMode: Bool
    let showSealBackground: Bool
    let showKawaiiDetails: Bool

    var eyeScaleY: CGFloat
    var gazeX: CGFloat
    var gazeY: CGFloat
    var happyArc: CGFloat
    var smileCurve: CGFloat
    var openMouth: CGFloat
    var cheekBloom: CGFloat

    var animatableData: AnimatablePair<
        AnimatablePair<AnimatablePair<CGFloat, CGFloat>, AnimatablePair<CGFloat, CGFloat>>,
        AnimatablePair<CGFloat, AnimatablePair<CGFloat, CGFloat>>
    > {
        get {
            AnimatablePair(
                AnimatablePair(
                    AnimatablePair(eyeScaleY, gazeX),
                    AnimatablePair(gazeY, happyArc)
                ),
                AnimatablePair(
                    smileCurve,
                    AnimatablePair(openMouth, cheekBloom)
                )
            )
        }
        set {
            eyeScaleY = newValue.first.first.first
            gazeX = newValue.first.first.second
            gazeY = newValue.first.second.first
            happyArc = newValue.first.second.second
            smileCurve = newValue.second.first
            openMouth = newValue.second.second.first
            cheekBloom = newValue.second.second.second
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
            let clampedOpen = min(max(openMouth, 0), 1)
            let clampedBloom = min(max(cheekBloom, 0), 1)
            let gx = Double(gazeX)
            let gy = Double(gazeY)

            // Subtle cartoon top-left gloss highlight on dome + soft kawaii peach-rose cheek blushes (size >= 36)
            if showKawaiiDetails && !showSealBackground {
                var gloss = Path()
                gloss.move(to: pt(442, 292))
                gloss.addCurve(to: pt(294, 432), control1: pt(392, 332), control2: pt(336, 382))
                ctx.stroke(
                    gloss,
                    with: .color(Color.white.opacity(isDarkMode ? 0.08 : 0.14)),
                    style: StrokeStyle(lineWidth: 18.0 * s, lineCap: .round)
                )

                let baseBlushAlpha = isDarkMode ? 0.26 : 0.40
                let peakBlushBoost = isDarkMode ? 0.36 : 0.32
                let blushAlpha = baseBlushAlpha + peakBlushBoost * Double(clampedBloom)
                let cheekShiftX = gx * 0.35
                let cheekShiftY = gy * 0.20 - Double(clampedBloom) * 5.0
                let cheekRx = 38.0 + 6.0 * Double(clampedBloom)
                let cheekRy = 20.0
                let leftCheek = CGRect(
                    x: ox + CGFloat(316.0 + cheekShiftX - cheekRx) * s,
                    y: oy + CGFloat(532.0 + cheekShiftY - cheekRy) * s,
                    width: CGFloat(cheekRx * 2.0) * s,
                    height: CGFloat(cheekRy * 2.0) * s
                )
                let rightCheek = CGRect(
                    x: ox + CGFloat(684.0 + cheekShiftX - cheekRx) * s,
                    y: oy + CGFloat(532.0 + cheekShiftY - cheekRy) * s,
                    width: CGFloat(cheekRx * 2.0) * s,
                    height: CGFloat(cheekRy * 2.0) * s
                )
                ctx.fill(Path(ellipseIn: leftCheek), with: .color(RuzuMascot.kawaiiPeachBlush.opacity(blushAlpha)))
                ctx.fill(Path(ellipseIn: rightCheek), with: .color(RuzuMascot.kawaiiPeachBlush.opacity(blushAlpha)))
            }

            // Standard glossy oval eyes + double specular catchlights
            let ovalAlpha = Double(1.0 - clampedHappy)
            if ovalAlpha > 0.01 {
                let eyeW = showKawaiiDetails ? 76.0 : 72.0
                let eyeBaseH = showKawaiiDetails ? 86.0 : 80.0
                let eyeH = max(8.0, eyeBaseH * Double(eyeScaleY))
                let leftEye = CGRect(
                    x: ox + CGFloat(379.0 + gx - eyeW / 2.0) * s,
                    y: oy + CGFloat(477.0 + gy - eyeH / 2.0) * s,
                    width: CGFloat(eyeW) * s,
                    height: CGFloat(eyeH) * s
                )
                let rightEye = CGRect(
                    x: ox + CGFloat(621.0 + gx - eyeW / 2.0) * s,
                    y: oy + CGFloat(477.0 + gy - eyeH / 2.0) * s,
                    width: CGFloat(eyeW) * s,
                    height: CGFloat(eyeH) * s
                )
                ctx.fill(Path(ellipseIn: leftEye), with: .color(faceColor.opacity(ovalAlpha)))
                ctx.fill(Path(ellipseIn: rightEye), with: .color(faceColor.opacity(ovalAlpha)))

                if eyeScaleY > 0.45 {
                    let hlAlpha = ovalAlpha * Double(min(1.0, (eyeScaleY - 0.45) / 0.35))
                    let hlX = gx * 1.18
                    let hlY = gy * 1.18
                    let mainR = showKawaiiDetails ? 13.0 : 11.5
                    let leftHl = CGRect(
                        x: ox + CGFloat(368.0 + hlX - mainR) * s,
                        y: oy + CGFloat(457.0 + hlY - mainR) * s,
                        width: CGFloat(mainR * 2.0) * s,
                        height: CGFloat(mainR * 2.0) * s
                    )
                    let rightHl = CGRect(
                        x: ox + CGFloat(610.0 + hlX - mainR) * s,
                        y: oy + CGFloat(457.0 + hlY - mainR) * s,
                        width: CGFloat(mainR * 2.0) * s,
                        height: CGFloat(mainR * 2.0) * s
                    )
                    ctx.fill(Path(ellipseIn: leftHl), with: .color(catchlightColor.opacity(hlAlpha)))
                    ctx.fill(Path(ellipseIn: rightHl), with: .color(catchlightColor.opacity(hlAlpha)))

                    // Bottom-right twinkling micro-catchlight (when size >= 36, scaled inside closing eye)
                    if showKawaiiDetails && eyeScaleY > 0.68 {
                        let microR = 5.4
                        let microAlpha = hlAlpha * 0.88
                        let microY = 477.0 + 19.0 * Double(eyeScaleY) + gy * 1.05
                        let leftMicro = CGRect(
                            x: ox + CGFloat(395.0 + gx * 1.05 - microR) * s,
                            y: oy + CGFloat(microY - microR) * s,
                            width: CGFloat(microR * 2.0) * s,
                            height: CGFloat(microR * 2.0) * s
                        )
                        let rightMicro = CGRect(
                            x: ox + CGFloat(637.0 + gx * 1.05 - microR) * s,
                            y: oy + CGFloat(microY - microR) * s,
                            width: CGFloat(microR * 2.0) * s,
                            height: CGFloat(microR * 2.0) * s
                        )
                        ctx.fill(Path(ellipseIn: leftMicro), with: .color(catchlightColor.opacity(microAlpha)))
                        ctx.fill(Path(ellipseIn: rightMicro), with: .color(catchlightColor.opacity(microAlpha)))
                    }
                }
            }

            // Super happy ^ ^ curved cartoon eyes
            if clampedHappy > 0.01 {
                let arcStyle = StrokeStyle(lineWidth: (showKawaiiDetails ? 26.0 : 22.0) * s, lineCap: .round)
                var leftArc = Path()
                leftArc.move(to: pt(339 + gx * 0.5, 488 + gy * 0.5))
                leftArc.addCurve(
                    to: pt(419 + gx * 0.5, 488 + gy * 0.5),
                    control1: pt(359 + gx * 0.5, 438 + gy * 0.5),
                    control2: pt(399 + gx * 0.5, 438 + gy * 0.5)
                )
                var rightArc = Path()
                rightArc.move(to: pt(581 + gx * 0.5, 488 + gy * 0.5))
                rightArc.addCurve(
                    to: pt(661 + gx * 0.5, 488 + gy * 0.5),
                    control1: pt(601 + gx * 0.5, 438 + gy * 0.5),
                    control2: pt(641 + gx * 0.5, 438 + gy * 0.5)
                )
                ctx.stroke(leftArc, with: .color(faceColor.opacity(Double(clampedHappy))), style: arcStyle)
                ctx.stroke(rightArc, with: .color(faceColor.opacity(Double(clampedHappy))), style: arcStyle)
            }

            // Closed gentle smile line (crossfades out when open happy D mouth blooms)
            let mouthOffsetX = gx * 0.28
            let mouthOffsetY = gy * 0.20
            let closedAlpha = Double(1.0 - clampedOpen)
            if closedAlpha > 0.01 {
                let curveY = 522.0 + Double(smileCurve)
                var smile = Path()
                smile.move(to: pt(454 + mouthOffsetX, 522 + mouthOffsetY))
                smile.addCurve(
                    to: pt(546 + mouthOffsetX, 522 + mouthOffsetY),
                    control1: pt(472 + mouthOffsetX, curveY + mouthOffsetY),
                    control2: pt(528 + mouthOffsetX, curveY + mouthOffsetY)
                )
                ctx.stroke(
                    smile,
                    with: .color(faceColor.opacity(closedAlpha)),
                    style: StrokeStyle(lineWidth: 21.0 * s, lineCap: .round)
                )
            }

            // Cheerful open cartoon happy D mouth with cute clipped peach tongue crescent
            if clampedOpen > 0.01 {
                let openAlpha = Double(clampedOpen)
                let mScale = 0.70 + 0.30 * Double(clampedOpen)
                func mpt(_ x: Double, _ y: Double) -> CGPoint {
                    let sx = 500.0 + (x - 500.0) * mScale + mouthOffsetX
                    let sy = 536.0 + (y - 536.0) * mScale + mouthOffsetY
                    return pt(sx, sy)
                }

                var dMouth = Path()
                dMouth.move(to: mpt(438, 518))
                dMouth.addQuadCurve(to: mpt(562, 518), control: mpt(500, 526))
                dMouth.addCurve(
                    to: mpt(438, 518),
                    control1: mpt(562, 586),
                    control2: mpt(438, 586)
                )
                dMouth.closeSubpath()

                ctx.fill(dMouth, with: .color(faceColor.opacity(openAlpha)))

                ctx.drawLayer { layerCtx in
                    layerCtx.clip(to: dMouth)
                    let tRx = 44.0 * mScale
                    let tRy = 26.0 * mScale
                    let tCenter = mpt(500, 576)
                    let tongueRect = CGRect(
                        x: tCenter.x - CGFloat(tRx) * s,
                        y: tCenter.y - CGFloat(tRy) * s,
                        width: CGFloat(tRx * 2.0) * s,
                        height: CGFloat(tRy * 2.0) * s
                    )
                    layerCtx.fill(
                        Path(ellipseIn: tongueRect),
                        with: .color(RuzuMascot.kawaiiPeachBlush.opacity(openAlpha))
                    )
                }

                ctx.stroke(
                    dMouth,
                    with: .color(faceColor.opacity(openAlpha)),
                    style: StrokeStyle(lineWidth: 10.0 * s, lineJoin: .round)
                )
            }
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
