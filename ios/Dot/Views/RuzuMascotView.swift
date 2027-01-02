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

/// Smoothly animatable facial rig parameters for `RuzuMascotFaceCanvas`.
/// Uses `VectorArithmetic` directly so all 10 expressive channels interpolate cleanly at 120fps.
struct MascotFacePose: Equatable, VectorArithmetic {
    var eyeScaleY: Double
    var leftEyeSquint: Double
    var gazeX: Double
    var gazeY: Double
    var happyArc: Double
    var smileCurve: Double
    var openMouth: Double
    var oMouth: Double
    var speakOpen: Double
    var browMode: Double // -1.0 = curious raised right brow (.thinking), 0.0 = neutral, +1.0 = determined \ / (.shield)
    var cheekBloom: Double

    static let zero = MascotFacePose(
        eyeScaleY: 0,
        leftEyeSquint: 0,
        gazeX: 0,
        gazeY: 0,
        happyArc: 0,
        smileCurve: 0,
        openMouth: 0,
        oMouth: 0,
        speakOpen: 0,
        browMode: 0,
        cheekBloom: 0
    )

    static let idleDefault = MascotFacePose(
        eyeScaleY: 1.0,
        leftEyeSquint: 1.0,
        gazeX: 0,
        gazeY: 0,
        happyArc: 0,
        smileCurve: 30.0,
        openMouth: 0,
        oMouth: 0,
        speakOpen: 0,
        browMode: 0,
        cheekBloom: 0.18
    )

    static func + (lhs: MascotFacePose, rhs: MascotFacePose) -> MascotFacePose {
        MascotFacePose(
            eyeScaleY: lhs.eyeScaleY + rhs.eyeScaleY,
            leftEyeSquint: lhs.leftEyeSquint + rhs.leftEyeSquint,
            gazeX: lhs.gazeX + rhs.gazeX,
            gazeY: lhs.gazeY + rhs.gazeY,
            happyArc: lhs.happyArc + rhs.happyArc,
            smileCurve: lhs.smileCurve + rhs.smileCurve,
            openMouth: lhs.openMouth + rhs.openMouth,
            oMouth: lhs.oMouth + rhs.oMouth,
            speakOpen: lhs.speakOpen + rhs.speakOpen,
            browMode: lhs.browMode + rhs.browMode,
            cheekBloom: lhs.cheekBloom + rhs.cheekBloom
        )
    }

    static func - (lhs: MascotFacePose, rhs: MascotFacePose) -> MascotFacePose {
        MascotFacePose(
            eyeScaleY: lhs.eyeScaleY - rhs.eyeScaleY,
            leftEyeSquint: lhs.leftEyeSquint - rhs.leftEyeSquint,
            gazeX: lhs.gazeX - rhs.gazeX,
            gazeY: lhs.gazeY - rhs.gazeY,
            happyArc: lhs.happyArc - rhs.happyArc,
            smileCurve: lhs.smileCurve - rhs.smileCurve,
            openMouth: lhs.openMouth - rhs.openMouth,
            oMouth: lhs.oMouth - rhs.oMouth,
            speakOpen: lhs.speakOpen - rhs.speakOpen,
            browMode: lhs.browMode - rhs.browMode,
            cheekBloom: lhs.cheekBloom - rhs.cheekBloom
        )
    }

    mutating func scale(by rhs: Double) {
        eyeScaleY *= rhs
        leftEyeSquint *= rhs
        gazeX *= rhs
        gazeY *= rhs
        happyArc *= rhs
        smileCurve *= rhs
        openMouth *= rhs
        oMouth *= rhs
        speakOpen *= rhs
        browMode *= rhs
        cheekBloom *= rhs
    }

    var magnitudeSquared: Double {
        eyeScaleY * eyeScaleY
            + leftEyeSquint * leftEyeSquint
            + gazeX * gazeX
            + gazeY * gazeY
            + happyArc * happyArc
            + smileCurve * smileCurve
            + openMouth * openMouth
            + oMouth * oMouth
            + speakOpen * speakOpen
            + browMode * browMode
            + cheekBloom * cheekBloom
    }
}

/// Official vectorized Ruzu mascot (1000×1000 house silhouette, free-standing in-app),
/// with generous cartoon kawaii proportions (`rigScale / 560`), large expressive eyes,
/// soft peach-rose cheek blushes, double specular catchlights, 8 instantly distinguishable
/// facial expressions (Idle, Launch, Thinking, Browsing, Listening, Speaking, Shield, Happy),
/// organic blinking/glancing, interactive tap-wiggle, and full Reduce Motion support.
struct RuzuMascot: View {
    var size: CGFloat = 56
    var state: RuzuMascotState = .idle
    var showSealBackground: Bool = false
    var interactive: Bool = false

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    // Smoothly animated facial pose channels
    @State private var facePose: MascotFacePose = .idleDefault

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
        interactive && size >= 44 && state != .shield && state != .launch
    }

    static let lightCoralBody = Color(red: 0xD8 / 255.0, green: 0x4E / 255.0, blue: 0x36 / 255.0)
    static let lightForestFace = Color(red: 0x16 / 255.0, green: 0x44 / 255.0, blue: 0x2A / 255.0)
    static let kawaiiPeachBlush = Color(red: 1.0, green: 0x9F / 255.0, blue: 0x89 / 255.0)

    var body: some View {
        let isDarkOrSeal = showSealBackground || colorScheme == .dark
        let bodyColor = isDarkOrSeal ? RuzuTheme.mascotPaper : Self.lightCoralBody
        let faceColor = isDarkOrSeal ? RuzuTheme.seal : Self.lightForestFace
        let catchlightColor = isDarkOrSeal ? RuzuTheme.mascotPaper : Color.white
        let showKawaiiDetails = size >= 28

        Group {
            if needsActiveTimeline {
                TimelineView(.animation(paused: reduceMotion)) { timeline in
                    let t = timeline.date.timeIntervalSinceReferenceDate
                    let livePose = liveAnimatedPose(at: t)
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
                            pose: livePose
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
                        pose: facePose
                    )
                    .frame(width: size, height: size)
                    .scaleEffect(x: breathScaleX, y: breathScaleY, anchor: UnitPoint(x: 0.5, y: 0.72))
                    .rotationEffect(.degrees(reduceMotion ? 0 : tiltDeg))
                    .offset(y: reduceMotion ? 0 : (extraOffsetY + idleBreathOffset))

                    if !reduceMotion && size >= 28 {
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

    private func liveAnimatedPose(at t: TimeInterval) -> MascotFacePose {
        var pose = facePose
        if state == .speaking {
            // Animated talking oval / D mouth opening and closing rhythmically + lively eyes
            let primaryWave = 0.5 + 0.5 * sin(t * 15.5)
            let secondaryWave = 0.5 + 0.5 * sin(t * 7.2 + 0.9)
            pose.speakOpen = 0.18 + 0.82 * (0.68 * primaryWave + 0.32 * secondaryWave)
            if pose.eyeScaleY > 0.5 {
                pose.eyeScaleY = 1.02 + 0.06 * sin(t * 4.2)
            }
        }
        return pose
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
            return 4.5 + sin(t * (.pi * 2.0 / 3.4)) * 3.8
        case .browsing:
            return sin(t * (.pi * 2.0 / 2.2)) * 3.4
        case .listening:
            return -5.5 + sin(t * (.pi * 2.0 / 2.8)) * 1.2
        case .speaking:
            return sin(t * (.pi * 2.0 / 1.3)) * 2.2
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
            return CGFloat((sin(t * (.pi * 2.0 / 0.50)) - 1.0) * 0.5) * (size * 0.028)
        default:
            return 0
        }
    }

    private func animatedBodyScale(at t: TimeInterval) -> (x: CGFloat, y: CGFloat) {
        switch state {
        case .listening:
            let s = CGFloat(1.0 + 0.022 * (1.0 + sin(t * (.pi * 2.0 / 0.65))))
            return (s, s)
        case .speaking:
            let wave = CGFloat(sin(t * (.pi * 2.0 / 0.50))) * 0.022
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
                    .fill(RuzuTheme.positive.opacity(0.11 + 0.05 * sin(t * 2.4)))
                    .frame(width: size * 1.28, height: size * 1.28)
                    .blur(radius: size * 0.12)

                if size >= 28 {
                    ForEach(0..<3, id: \.self) { idx in
                        let angle = t * 1.9 + Double(idx) * (.pi * 2.0 / 3.0)
                        let orbitR = size * 0.62
                        Circle()
                            .fill(idx == 0 ? RuzuTheme.accent : RuzuTheme.positive)
                            .frame(width: max(4.0, size * 0.092), height: max(4.0, size * 0.092))
                            .opacity(0.62 + 0.32 * sin(t * 3.0 + Double(idx)))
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
                .trim(from: 0.0, to: 0.30)
                .stroke(
                    AngularGradient(
                        colors: [.clear, RuzuTheme.positive.opacity(0.88)],
                        center: .center
                    ),
                    style: StrokeStyle(lineWidth: max(2.0, size * 0.052), lineCap: .round)
                )
                .frame(width: size * 1.24, height: size * 1.24)
                .rotationEffect(.radians(t * 2.6))
                .allowsHitTesting(false)

        case .listening:
            ZStack {
                ForEach(0..<2, id: \.self) { idx in
                    let phase = (t * 0.85 + Double(idx) * 0.5).truncatingRemainder(dividingBy: 1.0)
                    Circle()
                        .stroke(RuzuTheme.positive.opacity((1.0 - phase) * 0.52), lineWidth: max(1.6, size * 0.036))
                        .frame(
                            width: size * (1.02 + CGFloat(phase) * 0.48),
                            height: size * (1.02 + CGFloat(phase) * 0.48)
                        )
                }
            }
            .allowsHitTesting(false)

        case .speaking:
            let pulse = CGFloat(1.18 + 0.09 * sin(t * 7.8))
            Circle()
                .fill(RuzuTheme.positive.opacity(0.16))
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
                .stroke(RuzuTheme.positive.opacity(0.32), lineWidth: 1.4)
                .frame(width: size * 1.18, height: size * 1.18)
                .allowsHitTesting(false)

        case .browsing:
            Circle()
                .stroke(RuzuTheme.positive.opacity(0.42), lineWidth: 1.6)
                .frame(width: size * 1.18, height: size * 1.18)
                .allowsHitTesting(false)

        case .listening:
            Circle()
                .stroke(RuzuTheme.positive.opacity(0.46), lineWidth: 1.6)
                .frame(width: size * 1.20, height: size * 1.20)
                .allowsHitTesting(false)

        case .speaking:
            Circle()
                .fill(RuzuTheme.positive.opacity(0.16))
                .frame(width: size * 1.22, height: size * 1.22)
                .allowsHitTesting(false)

        case .shield:
            let ringDiameter = size * 1.34
            if reduceMotion {
                ZStack {
                    Circle()
                        .fill(RuzuTheme.accent.opacity(0.10))
                        .frame(width: ringDiameter, height: ringDiameter)
                    Circle()
                        .stroke(RuzuTheme.accent.opacity(0.62), lineWidth: max(1.8, size * 0.044))
                        .frame(width: ringDiameter, height: ringDiameter)
                }
                .allowsHitTesting(false)
            } else {
                TimelineView(.animation(paused: reduceMotion)) { timeline in
                    let t = timeline.date.timeIntervalSinceReferenceDate
                    ZStack {
                        Circle()
                            .fill(RuzuTheme.accent.opacity(0.08))
                            .frame(width: ringDiameter, height: ringDiameter)
                        Circle()
                            .stroke(RuzuTheme.accent.opacity(0.28), lineWidth: max(1.5, size * 0.036))
                            .frame(width: ringDiameter, height: ringDiameter)
                        Circle()
                            .trim(from: 0.0, to: 0.34)
                            .stroke(
                                RuzuTheme.accent.opacity(0.86),
                                style: StrokeStyle(lineWidth: max(2.0, size * 0.048), lineCap: .round)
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
                facePose = .idleDefault
            }
            try? await Task.sleep(for: .milliseconds(16))
            guard !Task.isCancelled else { return }
            withAnimation(.easeInOut(duration: 2.6).repeatForever(autoreverses: true)) {
                breathPhase = true
            }
            await runOrganicIdleLoop()

        case .launch:
            withTransaction(resetTx) {
                facePose = MascotFacePose(
                    eyeScaleY: 1.0,
                    leftEyeSquint: 1.0,
                    gazeX: 0,
                    gazeY: 0,
                    happyArc: 0,
                    smileCurve: 26,
                    openMouth: 0,
                    oMouth: 0,
                    speakOpen: 0,
                    browMode: 0,
                    cheekBloom: 0.30
                )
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

            try? await Task.sleep(for: .milliseconds(140))
            guard !Task.isCancelled else { return }

            withAnimation(RuzuMotion.playfulBounce) {
                bodyScaleX = 0.93
                bodyScaleY = 1.09
                extraOffsetY = -(size * 0.16)
                tiltDeg = 7.5
                facePose = MascotFacePose(
                    eyeScaleY: 1.0,
                    leftEyeSquint: 1.0,
                    gazeX: 0,
                    gazeY: 0,
                    happyArc: 1.0,
                    smileCurve: 42,
                    openMouth: 1.0,
                    oMouth: 0,
                    speakOpen: 0,
                    browMode: 0,
                    cheekBloom: 1.0
                )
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
                facePose = .idleDefault
            }
            try? await Task.sleep(for: .milliseconds(110))
            guard !Task.isCancelled else { return }
            await performBlink(doubleBlinkAllowed: false)

        case .thinking:
            withAnimation(RuzuMotion.spatialDefault) {
                facePose = MascotFacePose(
                    eyeScaleY: 1.0,
                    leftEyeSquint: 0.82,
                    gazeX: 36,
                    gazeY: -26,
                    happyArc: 0,
                    smileCurve: 6,
                    openMouth: 0,
                    oMouth: 1.0,
                    speakOpen: 0,
                    browMode: -1.0,
                    cheekBloom: 0.12
                )
            }
            await runThinkingLoop()

        case .browsing:
            withAnimation(RuzuMotion.spatialFast) {
                facePose = MascotFacePose(
                    eyeScaleY: 1.08,
                    leftEyeSquint: 1.0,
                    gazeX: -38,
                    gazeY: -4,
                    happyArc: 0,
                    smileCurve: 16,
                    openMouth: 0,
                    oMouth: 0.85,
                    speakOpen: 0,
                    browMode: 0,
                    cheekBloom: 0.22
                )
            }
            await runBrowsingLoop()

        case .listening:
            withAnimation(RuzuMotion.spatialFast) {
                facePose = MascotFacePose(
                    eyeScaleY: 1.16,
                    leftEyeSquint: 1.0,
                    gazeX: 0,
                    gazeY: -6,
                    happyArc: 0,
                    smileCurve: 34,
                    openMouth: 0.35,
                    oMouth: 0,
                    speakOpen: 0,
                    browMode: 0,
                    cheekBloom: 0.32
                )
            }
            await runSlowBlinkLoop(minMs: 3600, maxMs: 5600)

        case .speaking:
            withAnimation(RuzuMotion.spatialFast) {
                facePose = MascotFacePose(
                    eyeScaleY: 1.02,
                    leftEyeSquint: 1.0,
                    gazeX: 0,
                    gazeY: 0,
                    happyArc: 0,
                    smileCurve: 26,
                    openMouth: 0,
                    oMouth: 0,
                    speakOpen: 0.65,
                    browMode: 0,
                    cheekBloom: 0.28
                )
            }
            await runSlowBlinkLoop(minMs: 3000, maxMs: 5000)

        case .shield:
            withAnimation(.easeInOut(duration: 0.25)) {
                facePose = MascotFacePose(
                    eyeScaleY: 0.96,
                    leftEyeSquint: 1.0,
                    gazeX: 0,
                    gazeY: 0,
                    happyArc: 0,
                    smileCurve: -6,
                    openMouth: 0,
                    oMouth: 0,
                    speakOpen: 0,
                    browMode: 1.0,
                    cheekBloom: 0.0
                )
            }
            await runSlowBlinkLoop(minMs: 5000, maxMs: 7000)

        case .happy:
            withTransaction(resetTx) {
                joyAccentProgress = 0.0
                joyAccentOpacity = 0.0
            }
            withAnimation(.easeOut(duration: 0.09)) {
                bodyScaleX = 1.13
                bodyScaleY = 0.88
                extraOffsetY = size * 0.05
                tiltDeg = -2.5
                facePose.cheekBloom = 0.70
            }
            try? await Task.sleep(for: .milliseconds(90))
            guard !Task.isCancelled else { return }
            withAnimation(RuzuMotion.playfulBounce) {
                bodyScaleX = 0.94
                bodyScaleY = 1.08
                extraOffsetY = -(size * 0.14)
                tiltDeg = 8.0
                facePose = MascotFacePose(
                    eyeScaleY: 1.0,
                    leftEyeSquint: 1.0,
                    gazeX: 0,
                    gazeY: 0,
                    happyArc: 1.0,
                    smileCurve: 42,
                    openMouth: 1.0,
                    oMouth: 0,
                    speakOpen: 0,
                    browMode: 0,
                    cheekBloom: 1.0
                )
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
                facePose = .idleDefault
            }
        }
    }

    @MainActor
    private func applyStaticStatePose() {
        switch state {
        case .idle:
            facePose = .idleDefault
        case .launch:
            facePose = MascotFacePose(
                eyeScaleY: 1.0, leftEyeSquint: 1.0, gazeX: 0, gazeY: 0,
                happyArc: 1.0, smileCurve: 38, openMouth: 1.0, oMouth: 0, speakOpen: 0, browMode: 0, cheekBloom: 0.90
            )
        case .thinking:
            facePose = MascotFacePose(
                eyeScaleY: 1.0, leftEyeSquint: 0.82, gazeX: 36, gazeY: -26,
                happyArc: 0, smileCurve: 6, openMouth: 0, oMouth: 1.0, speakOpen: 0, browMode: -1.0, cheekBloom: 0.12
            )
        case .browsing:
            facePose = MascotFacePose(
                eyeScaleY: 1.08, leftEyeSquint: 1.0, gazeX: 34, gazeY: -4,
                happyArc: 0, smileCurve: 16, openMouth: 0, oMouth: 0.85, speakOpen: 0, browMode: 0, cheekBloom: 0.22
            )
        case .listening:
            facePose = MascotFacePose(
                eyeScaleY: 1.16, leftEyeSquint: 1.0, gazeX: 0, gazeY: -6,
                happyArc: 0, smileCurve: 34, openMouth: 0.35, oMouth: 0, speakOpen: 0, browMode: 0, cheekBloom: 0.32
            )
        case .speaking:
            facePose = MascotFacePose(
                eyeScaleY: 1.04, leftEyeSquint: 1.0, gazeX: 0, gazeY: 0,
                happyArc: 0, smileCurve: 26, openMouth: 0, oMouth: 0, speakOpen: 0.72, browMode: 0, cheekBloom: 0.28
            )
        case .shield:
            facePose = MascotFacePose(
                eyeScaleY: 0.96, leftEyeSquint: 1.0, gazeX: 0, gazeY: 0,
                happyArc: 0, smileCurve: -6, openMouth: 0, oMouth: 0, speakOpen: 0, browMode: 1.0, cheekBloom: 0.0
            )
        case .happy:
            facePose = MascotFacePose(
                eyeScaleY: 1.0, leftEyeSquint: 1.0, gazeX: 0, gazeY: 0,
                happyArc: 1.0, smileCurve: 42, openMouth: 1.0, oMouth: 0, speakOpen: 0, browMode: 0, cheekBloom: 1.0
            )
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

                let gx = Bool.random() ? Double.random(in: 12...19) : Double.random(in: -19 ... -12)
                let gy = Double.random(in: -6...5)
                withAnimation(RuzuMotion.spatialFast) {
                    facePose.gazeX = gx
                    facePose.gazeY = gy
                }
                try? await Task.sleep(for: .milliseconds(Int.random(in: 750...1050)))
                guard !Task.isCancelled else { return }
                withAnimation(RuzuMotion.spatialDefault) {
                    facePose.gazeX = 0
                    facePose.gazeY = 0
                }
            }
        }
    }

    @MainActor
    private func runThinkingLoop() async {
        var driftFar = true
        while !Task.isCancelled {
            let waitMs = Int.random(in: 2200...3600)
            try? await Task.sleep(for: .milliseconds(waitMs))
            guard !Task.isCancelled else { return }

            await performBlink(doubleBlinkAllowed: false)
            driftFar.toggle()
            withAnimation(.easeInOut(duration: 0.7)) {
                facePose.gazeX = driftFar ? 36 : 26
                facePose.gazeY = driftFar ? -26 : -29
            }
        }
    }

    @MainActor
    private func runBrowsingLoop() async {
        while !Task.isCancelled {
            withAnimation(RuzuMotion.spatialFast) {
                facePose.gazeX = -38
                facePose.gazeY = -4
            }
            try? await Task.sleep(for: .milliseconds(520))
            guard !Task.isCancelled else { return }

            withAnimation(RuzuMotion.spatialFast) {
                facePose.gazeX = 38
                facePose.gazeY = -4
            }
            try? await Task.sleep(for: .milliseconds(520))
            guard !Task.isCancelled else { return }

            withAnimation(RuzuMotion.spatialFast) {
                facePose.gazeX = 0
                facePose.gazeY = -2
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
        let baseScale: Double
        switch state {
        case .listening: baseScale = 1.16
        case .browsing: baseScale = 1.08
        case .speaking: baseScale = 1.02
        case .shield: baseScale = 0.96
        default: baseScale = 1.0
        }

        withAnimation(.easeIn(duration: 0.065)) {
            facePose.eyeScaleY = 0.10
        }
        try? await Task.sleep(for: .milliseconds(70))
        guard !Task.isCancelled else { return }
        withAnimation(.easeOut(duration: 0.095)) {
            facePose.eyeScaleY = baseScale
        }
        if doubleBlinkAllowed && Int.random(in: 0..<100) < 15 {
            try? await Task.sleep(for: .milliseconds(115))
            guard !Task.isCancelled else { return }
            withAnimation(.easeIn(duration: 0.06)) {
                facePose.eyeScaleY = 0.10
            }
            try? await Task.sleep(for: .milliseconds(65))
            guard !Task.isCancelled else { return }
            withAnimation(.easeOut(duration: 0.09)) {
                facePose.eyeScaleY = baseScale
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
                    facePose.happyArc = 1.0
                    facePose.openMouth = 1.0
                    facePose.cheekBloom = 1.0
                }
                try? await Task.sleep(for: .milliseconds(400))
                guard !Task.isCancelled else { return }
                withAnimation(.easeInOut(duration: 0.18)) {
                    applyStaticStatePose()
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
                facePose.happyArc = 1.0
                facePose.openMouth = 1.0
                facePose.oMouth = 0.0
                facePose.cheekBloom = 1.0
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
                facePose = .idleDefault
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

/// Crisp 4-point kawaii sparkle star (`✦`).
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

/// Animatable Canvas rendering the canonical 1000×1000 Ruzu silhouette, generous kawaii proportions
/// (`rigScale / 560`), cheeks, double-catchlight eyes, asymmetric thinking squint, curious/Sentinel
/// eyebrows, curved `^ ^` happy eyes, pensive `"o"` mouth, animated speaking mouth, and open `D` smile.
struct RuzuMascotFaceCanvas: View, Animatable {
    let bodyColor: Color
    let faceColor: Color
    let catchlightColor: Color
    let isDarkMode: Bool
    let showSealBackground: Bool
    let showKawaiiDetails: Bool

    var pose: MascotFacePose

    var animatableData: MascotFacePose {
        get { pose }
        set { pose = newValue }
    }

    private struct CanvasTransform {
        let s: CGFloat
        let ox: CGFloat
        let oy: CGFloat

        func pt(_ x: Double, _ y: Double) -> CGPoint {
            CGPoint(x: ox + CGFloat(x) * s, y: oy + CGFloat(y) * s)
        }

        func ellipseRect(cx: Double, cy: Double, rx: Double, ry: Double) -> CGRect {
            CGRect(
                x: ox + CGFloat(cx - rx) * s,
                y: oy + CGFloat(cy - ry) * s,
                width: CGFloat(rx * 2.0) * s,
                height: CGFloat(ry * 2.0) * s
            )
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

            // Tighter 560 divisor for free-standing in-app mascot (+12% fuller, more readable face!)
            let s = showSealBackground ? baseS : min(w, h) / 560.0
            let ox = showSealBackground ? 0.0 : (w - 1000.0 * s) / 2.0
            let oy = showSealBackground ? 0.0 : (h - 976.0 * s) / 2.0
            let xf = CanvasTransform(s: s, ox: ox, oy: oy)

            drawSilhouette(in: &ctx, xf: xf)
            drawKawaiiGlossAndCheeks(in: &ctx, xf: xf)
            drawOvalEyes(in: &ctx, xf: xf)
            drawHappyEyes(in: &ctx, xf: xf)
            drawEyebrows(in: &ctx, xf: xf)
            drawMouth(in: &ctx, xf: xf)
        }
    }

    private func drawSilhouette(in ctx: inout GraphicsContext, xf: CanvasTransform) {
        var silhouette = Path()
        silhouette.move(to: xf.pt(474, 250))
        silhouette.addCurve(to: xf.pt(526, 250), control1: xf.pt(492, 234), control2: xf.pt(508, 234))
        silhouette.addCurve(to: xf.pt(742, 434), control1: xf.pt(580, 292), control2: xf.pt(688, 374))
        silhouette.addCurve(to: xf.pt(776, 518), control1: xf.pt(765, 460), control2: xf.pt(776, 485))
        silhouette.addCurve(to: xf.pt(500, 738), control1: xf.pt(776, 628), control2: xf.pt(672, 738))
        silhouette.addCurve(to: xf.pt(224, 518), control1: xf.pt(328, 738), control2: xf.pt(224, 628))
        silhouette.addCurve(to: xf.pt(258, 434), control1: xf.pt(224, 485), control2: xf.pt(235, 460))
        silhouette.addCurve(to: xf.pt(474, 250), control1: xf.pt(312, 374), control2: xf.pt(420, 292))
        silhouette.closeSubpath()
        ctx.fill(silhouette, with: .color(bodyColor))
    }

    private func drawKawaiiGlossAndCheeks(in ctx: inout GraphicsContext, xf: CanvasTransform) {
        guard showKawaiiDetails && !showSealBackground else { return }

        var gloss = Path()
        gloss.move(to: xf.pt(442, 292))
        gloss.addCurve(to: xf.pt(294, 432), control1: xf.pt(392, 332), control2: xf.pt(336, 382))
        ctx.stroke(
            gloss,
            with: .color(Color.white.opacity(isDarkMode ? 0.08 : 0.14)),
            style: StrokeStyle(lineWidth: 20.0 * xf.s, lineCap: .round)
        )

        let clampedBloom = min(max(pose.cheekBloom, 0.0), 1.0)
        let shieldAttenuation = max(0.0, 1.0 - max(0.0, pose.browMode) * 0.85)
        let baseBlushAlpha = isDarkMode ? 0.28 : 0.44
        let peakBlushBoost = isDarkMode ? 0.36 : 0.30
        let blushAlpha = (baseBlushAlpha + peakBlushBoost * clampedBloom) * shieldAttenuation
        guard blushAlpha > 0.02 else { return }

        let cheekShiftX = pose.gazeX * 0.30
        let cheekShiftY = pose.gazeY * 0.18 - clampedBloom * 5.0
        let cheekRx = 46.0 + 6.0 * clampedBloom
        let cheekRy = 24.0
        let leftCheek = xf.ellipseRect(cx: 312.0 + cheekShiftX, cy: 538.0 + cheekShiftY, rx: cheekRx, ry: cheekRy)
        let rightCheek = xf.ellipseRect(cx: 688.0 + cheekShiftX, cy: 538.0 + cheekShiftY, rx: cheekRx, ry: cheekRy)
        ctx.fill(Path(ellipseIn: leftCheek), with: .color(RuzuMascot.kawaiiPeachBlush.opacity(blushAlpha)))
        ctx.fill(Path(ellipseIn: rightCheek), with: .color(RuzuMascot.kawaiiPeachBlush.opacity(blushAlpha)))
    }

    private func drawOvalEyes(in ctx: inout GraphicsContext, xf: CanvasTransform) {
        let clampedHappy = min(max(pose.happyArc, 0.0), 1.0)
        let ovalAlpha = 1.0 - clampedHappy
        guard ovalAlpha > 0.01 else { return }

        let gx = pose.gazeX
        let gy = pose.gazeY
        let eyeRx = showKawaiiDetails ? 44.0 : 40.0
        let eyeBaseRy = showKawaiiDetails ? 48.0 : 43.0
        let leftScale = max(0.10, pose.eyeScaleY * max(0.5, pose.leftEyeSquint))
        let rightScale = max(0.10, pose.eyeScaleY)
        let leftRy = max(5.0, eyeBaseRy * leftScale)
        let rightRy = max(5.0, eyeBaseRy * rightScale)

        let leftCenterX = 376.0 + gx
        let rightCenterX = 624.0 + gx
        let eyeCenterY = 472.0 + gy

        let leftEye = xf.ellipseRect(cx: leftCenterX, cy: eyeCenterY, rx: eyeRx, ry: leftRy)
        let rightEye = xf.ellipseRect(cx: rightCenterX, cy: eyeCenterY, rx: eyeRx, ry: rightRy)
        ctx.fill(Path(ellipseIn: leftEye), with: .color(faceColor.opacity(ovalAlpha)))
        ctx.fill(Path(ellipseIn: rightEye), with: .color(faceColor.opacity(ovalAlpha)))

        if pose.eyeScaleY > 0.45 {
            let hlAlpha = ovalAlpha * min(1.0, (pose.eyeScaleY - 0.45) / 0.35)
            let hlX = gx * 1.15
            let hlY = gy * 1.15
            let mainR = showKawaiiDetails ? 15.5 : 13.0
            let leftHl = xf.ellipseRect(cx: 363.0 + hlX, cy: 451.0 + hlY, rx: mainR, ry: mainR)
            let rightHl = xf.ellipseRect(cx: 611.0 + hlX, cy: 451.0 + hlY, rx: mainR, ry: mainR)
            ctx.fill(Path(ellipseIn: leftHl), with: .color(catchlightColor.opacity(hlAlpha)))
            ctx.fill(Path(ellipseIn: rightHl), with: .color(catchlightColor.opacity(hlAlpha)))

            if showKawaiiDetails && pose.eyeScaleY > 0.68 {
                let microR = 6.5
                let microAlpha = hlAlpha * 0.90
                let leftMicroY = eyeCenterY + 21.0 * leftScale
                let rightMicroY = eyeCenterY + 21.0 * rightScale
                let leftMicro = xf.ellipseRect(cx: 394.0 + gx * 1.05, cy: leftMicroY, rx: microR, ry: microR)
                let rightMicro = xf.ellipseRect(cx: 642.0 + gx * 1.05, cy: rightMicroY, rx: microR, ry: microR)
                ctx.fill(Path(ellipseIn: leftMicro), with: .color(catchlightColor.opacity(microAlpha)))
                ctx.fill(Path(ellipseIn: rightMicro), with: .color(catchlightColor.opacity(microAlpha)))
            }
        }
    }

    private func drawHappyEyes(in ctx: inout GraphicsContext, xf: CanvasTransform) {
        let clampedHappy = min(max(pose.happyArc, 0.0), 1.0)
        guard clampedHappy > 0.01 else { return }

        let gx = pose.gazeX * 0.5
        let gy = pose.gazeY * 0.5
        let arcStyle = StrokeStyle(lineWidth: (showKawaiiDetails ? 28.0 : 24.0) * xf.s, lineCap: .round)

        var leftArc = Path()
        leftArc.move(to: xf.pt(332 + gx, 488 + gy))
        leftArc.addCurve(
            to: xf.pt(420 + gx, 488 + gy),
            control1: xf.pt(354 + gx, 432 + gy),
            control2: xf.pt(398 + gx, 432 + gy)
        )
        var rightArc = Path()
        rightArc.move(to: xf.pt(580 + gx, 488 + gy))
        rightArc.addCurve(
            to: xf.pt(668 + gx, 488 + gy),
            control1: xf.pt(602 + gx, 432 + gy),
            control2: xf.pt(646 + gx, 432 + gy)
        )
        ctx.stroke(leftArc, with: .color(faceColor.opacity(clampedHappy)), style: arcStyle)
        ctx.stroke(rightArc, with: .color(faceColor.opacity(clampedHappy)), style: arcStyle)
    }

    private func drawEyebrows(in ctx: inout GraphicsContext, xf: CanvasTransform) {
        let clampedHappy = min(max(pose.happyArc, 0.0), 1.0)
        let browVisibility = 1.0 - clampedHappy
        guard browVisibility > 0.05 else { return }

        let gx = pose.gazeX * 0.45
        let gy = pose.gazeY * 0.45

        // Determined angled Sentinel eyebrows (\ /) when browMode > 0
        let shieldStrength = min(max(pose.browMode, 0.0), 1.0) * browVisibility
        if shieldStrength > 0.05 {
            let browStyle = StrokeStyle(lineWidth: 24.0 * xf.s, lineCap: .round)
            var leftBrow = Path()
            leftBrow.move(to: xf.pt(324 + gx, 398 + gy))
            leftBrow.addLine(to: xf.pt(428 + gx, 426 + gy))
            var rightBrow = Path()
            rightBrow.move(to: xf.pt(676 + gx, 398 + gy))
            rightBrow.addLine(to: xf.pt(572 + gx, 426 + gy))
            ctx.stroke(leftBrow, with: .color(faceColor.opacity(shieldStrength)), style: browStyle)
            ctx.stroke(rightBrow, with: .color(faceColor.opacity(shieldStrength)), style: browStyle)
        }

        // Curious raised right eyebrow when browMode < 0 (.thinking)
        let curiousStrength = min(max(-pose.browMode, 0.0), 1.0) * browVisibility
        if curiousStrength > 0.05 {
            let browStyle = StrokeStyle(lineWidth: 20.0 * xf.s, lineCap: .round)
            var rightCurio = Path()
            rightCurio.move(to: xf.pt(586 + gx, 398 + gy))
            rightCurio.addQuadCurve(
                to: xf.pt(668 + gx, 394 + gy),
                control: xf.pt(628 + gx, 372 + gy)
            )
            ctx.stroke(rightCurio, with: .color(faceColor.opacity(curiousStrength)), style: browStyle)
        }
    }

    private func drawMouth(in ctx: inout GraphicsContext, xf: CanvasTransform) {
        let mouthOffsetX = pose.gazeX * 0.26
        let mouthOffsetY = pose.gazeY * 0.18
        let clampedOpen = min(max(pose.openMouth, 0.0), 1.0)
        let clampedO = min(max(pose.oMouth, 0.0), 1.0)
        let clampedSpeak = min(max(pose.speakOpen, 0.0), 1.0)

        // 1. Animated talking mouth (.speaking): dynamic rhythmic oval/D with subtle peach tongue peek
        if clampedSpeak > 0.02 {
            let rx = 38.0 + 18.0 * clampedSpeak
            let ry = 16.0 + 28.0 * clampedSpeak
            let cx = 500.0 + mouthOffsetX
            let cy = 548.0 + mouthOffsetY
            let mouthRect = xf.ellipseRect(cx: cx, cy: cy, rx: rx, ry: ry)
            let mouthPath = Path(ellipseIn: mouthRect)
            ctx.fill(mouthPath, with: .color(faceColor.opacity(clampedSpeak)))

            if clampedSpeak > 0.35 {
                ctx.drawLayer { layerCtx in
                    layerCtx.clip(to: mouthPath)
                    let tongueRect = xf.ellipseRect(cx: cx, cy: cy + ry * 0.72, rx: rx * 0.72, ry: ry * 0.62)
                    layerCtx.fill(
                        Path(ellipseIn: tongueRect),
                        with: .color(RuzuMascot.kawaiiPeachBlush.opacity(clampedSpeak))
                    )
                }
            }
        }

        // 2. Curious / pensive "o" mouth (.thinking & .browsing)
        let oEffective = clampedO * (1.0 - clampedSpeak) * (1.0 - clampedOpen)
        if oEffective > 0.02 {
            let isThinking = pose.browMode < -0.2
            let cx = 500.0 + mouthOffsetX + (isThinking ? 12.0 : 0.0)
            let cy = 550.0 + mouthOffsetY
            let rx = 25.0 + 5.0 * oEffective
            let ry = 23.0 + 5.0 * oEffective
            let oRect = xf.ellipseRect(cx: cx, cy: cy, rx: rx, ry: ry)
            ctx.fill(Path(ellipseIn: oRect), with: .color(faceColor.opacity(oEffective)))
            // Soft inner cavity ring for unmistakable cartoon "o" silhouette
            let innerRect = xf.ellipseRect(cx: cx, cy: cy, rx: rx * 0.44, ry: ry * 0.44)
            ctx.fill(Path(ellipseIn: innerRect), with: .color(bodyColor.opacity(oEffective * 0.88)))
        }

        // 3. Cheerful open cartoon happy D mouth with clipped peach tongue (.happy, .launch, .listening)
        let openEffective = clampedOpen * (1.0 - clampedSpeak)
        if openEffective > 0.02 {
            let mScale = 0.68 + 0.32 * openEffective
            func mpt(_ x: Double, _ y: Double) -> CGPoint {
                let sx = 500.0 + (x - 500.0) * mScale + mouthOffsetX
                let sy = 538.0 + (y - 538.0) * mScale + mouthOffsetY
                return xf.pt(sx, sy)
            }

            var dMouth = Path()
            dMouth.move(to: mpt(432, 518))
            dMouth.addQuadCurve(to: mpt(568, 518), control: mpt(500, 526))
            dMouth.addCurve(
                to: mpt(432, 518),
                control1: mpt(568, 594),
                control2: mpt(432, 594)
            )
            dMouth.closeSubpath()

            ctx.fill(dMouth, with: .color(faceColor.opacity(openEffective)))

            ctx.drawLayer { layerCtx in
                layerCtx.clip(to: dMouth)
                let tRx = 48.0 * mScale
                let tRy = 28.0 * mScale
                let tCenter = mpt(500, 580)
                let tongueRect = CGRect(
                    x: tCenter.x - CGFloat(tRx) * xf.s,
                    y: tCenter.y - CGFloat(tRy) * xf.s,
                    width: CGFloat(tRx * 2.0) * xf.s,
                    height: CGFloat(tRy * 2.0) * xf.s
                )
                layerCtx.fill(
                    Path(ellipseIn: tongueRect),
                    with: .color(RuzuMascot.kawaiiPeachBlush.opacity(openEffective))
                )
            }

            ctx.stroke(
                dMouth,
                with: .color(faceColor.opacity(openEffective)),
                style: StrokeStyle(lineWidth: 11.0 * xf.s, lineJoin: .round)
            )
        }

        // 4. Closed bold smile / calm resolute Sentinel mouth (.idle, .shield)
        let closedAlpha = max(0.0, 1.0 - clampedOpen) * max(0.0, 1.0 - clampedO) * max(0.0, 1.0 - clampedSpeak)
        if closedAlpha > 0.02 {
            let baseY = 532.0 + mouthOffsetY
            let curveY = baseY + pose.smileCurve
            let halfSpan = pose.browMode > 0.4 ? 38.0 : 50.0
            var smile = Path()
            smile.move(to: xf.pt(500.0 - halfSpan + mouthOffsetX, baseY))
            smile.addCurve(
                to: xf.pt(500.0 + halfSpan + mouthOffsetX, baseY),
                control1: xf.pt(500.0 - halfSpan * 0.56 + mouthOffsetX, curveY),
                control2: xf.pt(500.0 + halfSpan * 0.56 + mouthOffsetX, curveY)
            )
            ctx.stroke(
                smile,
                with: .color(faceColor.opacity(closedAlpha)),
                style: StrokeStyle(lineWidth: 26.0 * xf.s, lineCap: .round)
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
    var size: CGFloat = 42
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
                let dotSize = max(8.5, min(11.0, size * 0.26))
                ZStack {
                    if isPulsing && !reduceMotion {
                        TimelineView(.animation(paused: reduceMotion)) { timeline in
                            let phase = (timeline.date.timeIntervalSinceReferenceDate / 1.25)
                                .truncatingRemainder(dividingBy: 1.0)
                            Circle()
                                .fill(statusColor.opacity(0.55 * (1.0 - phase)))
                                .frame(
                                    width: dotSize * CGFloat(1.0 + 0.85 * phase),
                                    height: dotSize * CGFloat(1.0 + 0.85 * phase)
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
                .offset(x: 1, y: 1)
            }
        }
        .frame(width: size, height: size)
    }
}
