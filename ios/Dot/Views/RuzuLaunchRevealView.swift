import SwiftUI

/// Snappy 1.35-second non-blocking Cartoon Kawaii Launch Reveal overlay matching `ruzu_mascot_cute`.
/// - `0.00s–0.22s`: Seamless pickup from `LaunchBackground` -> juicy anticipation squish (`1.16 / 0.85`) + reactive ground shadow.
/// - `0.22s–0.82s`: Elastic high hop (`-26pt`), mid-air stretch (`0.93 / 1.09`), playful `±9°` tilt wiggle,
///   happy `^ ^` eyes + open `D` smile + peach tongue + glowing cheek blushes + 3 popping 4-point `✦` stars + 3 radiating top joy ticks.
/// - `0.82s–1.12s`: Springy jelly wobble landing settling back into glossy double-catchlight eyes + quick happy blink.
/// - `1.12s–1.35s`: Silky dissolve (`opacity 1 -> 0`) into the already-loaded Thread or Onboarding screen underneath.
/// - Tap anywhere skips immediately with a crisp 140ms fade; Reduce Motion plays a calm 180ms fade.
struct RuzuLaunchRevealView: View {
    var mascotSize: CGFloat = 104
    var showWordmark: Bool = false
    var onFinished: () -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var startDate: Date? = nil
    @State private var isSkipping = false
    @State private var skipOpacity: Double = 1.0
    @State private var didComplete = false

    private static let totalDuration: TimeInterval = 1.35

    var body: some View {
        let isDark = colorScheme == .dark
        let bodyColor = isDark ? RuzuTheme.mascotPaper : RuzuMascot.lightCoralBody
        let faceColor = isDark ? RuzuTheme.seal : RuzuMascot.lightForestFace
        let catchlightColor = isDark ? RuzuTheme.mascotPaper : Color.white

        Group {
            if reduceMotion {
                ZStack {
                    RuzuTheme.bg.ignoresSafeArea()
                    RuzuMascotFaceCanvas(
                        bodyColor: bodyColor,
                        faceColor: faceColor,
                        catchlightColor: catchlightColor,
                        isDarkMode: isDark,
                        showSealBackground: false,
                        showKawaiiDetails: true,
                        pose: MascotFacePose(
                            eyeScaleY: 1.0,
                            leftEyeSquint: 1.0,
                            gazeX: 0,
                            gazeY: 0,
                            happyArc: 0,
                            smileCurve: 30,
                            openMouth: 0,
                            oMouth: 0,
                            speakOpen: 0,
                            browMode: 0,
                            cheekBloom: 0.25
                        )
                    )
                    .frame(width: mascotSize, height: mascotSize)
                }
                .opacity(skipOpacity)
            } else {
                TimelineView(.animation(paused: didComplete)) { timeline in
                    let elapsed = startDate.map { max(0, timeline.date.timeIntervalSince($0)) } ?? 0
                    let frame = LaunchPose.evaluate(at: elapsed)

                    ZStack {
                        // Seamless Paper Light / Matsu Dark canvas dissolve
                        RuzuTheme.bg
                            .opacity(frame.backdropOpacity)
                            .ignoresSafeArea()

                        // Soft warm radial aura blooming during the hop
                        Circle()
                            .fill(
                                RadialGradient(
                                    colors: isDark
                                        ? [RuzuTheme.seal.opacity(0.24), RuzuMascot.kawaiiPeachBlush.opacity(0.08), .clear]
                                        : [RuzuMascot.lightCoralBody.opacity(0.18), RuzuMascot.kawaiiPeachBlush.opacity(0.09), .clear],
                                    center: .center,
                                    startRadius: 6,
                                    endRadius: mascotSize * 1.15
                                )
                            )
                            .frame(width: mascotSize * 2.2, height: mascotSize * 2.2)
                            .scaleEffect(frame.haloScale)
                            .opacity(frame.contentOpacity * (0.85 + 0.15 * Double(frame.happyBlend)))
                            .offset(y: frame.offsetY * 0.35)
                            .allowsHitTesting(false)

                        VStack(spacing: 14) {
                            ZStack {
                                // Reactive soft ground shadow beneath Ruzu
                                Ellipse()
                                    .fill(
                                        RadialGradient(
                                            colors: isDark
                                                ? [Color.black.opacity(0.45), .clear]
                                                : [Color(red: 0.57, green: 0.23, blue: 0.16).opacity(0.24), .clear],
                                            center: .center,
                                            startRadius: 2,
                                            endRadius: mascotSize * 0.44
                                        )
                                    )
                                    .frame(width: mascotSize * 0.86, height: mascotSize * 0.15)
                                    .scaleEffect(x: frame.shadowScaleX, y: frame.shadowScaleY)
                                    .opacity(frame.shadowOpacity)
                                    .offset(y: mascotSize * 0.52)

                                // Cartoon pop accents (3 4-point ✦ stars + 3 radiating roof ticks)
                                if frame.accentOpacity > 0.01 {
                                    RuzuKawaiiAccentsLayer(
                                        size: mascotSize,
                                        progress: frame.accentProgress,
                                        burstOpacity: frame.accentOpacity
                                    )
                                    .offset(y: frame.offsetY * 0.65)
                                }

                                // Expressive free-standing Ruzu silhouette
                                RuzuMascotFaceCanvas(
                                    bodyColor: bodyColor,
                                    faceColor: faceColor,
                                    catchlightColor: catchlightColor,
                                    isDarkMode: isDark,
                                    showSealBackground: false,
                                    showKawaiiDetails: true,
                                    pose: MascotFacePose(
                                        eyeScaleY: Double(frame.eyeScaleY),
                                        leftEyeSquint: 1.0,
                                        gazeX: 0,
                                        gazeY: 0,
                                        happyArc: Double(frame.happyBlend),
                                        smileCurve: Double(frame.smileCurve),
                                        openMouth: Double(frame.openMouthBlend),
                                        oMouth: 0,
                                        speakOpen: 0,
                                        browMode: 0,
                                        cheekBloom: Double(frame.cheekBloom)
                                    )
                                )
                                .frame(width: mascotSize, height: mascotSize)
                                .scaleEffect(
                                    x: frame.scaleX,
                                    y: frame.scaleY,
                                    anchor: UnitPoint(x: 0.5, y: 0.78)
                                )
                                .rotationEffect(.degrees(frame.tiltDeg))
                                .offset(y: frame.offsetY)
                            }
                            .frame(width: mascotSize * 1.8, height: mascotSize * 1.45)

                            if showWordmark {
                                VStack(spacing: 4) {
                                    Text("ruzu")
                                        .font(.title.weight(.semibold))
                                        .tracking(-0.5)
                                        .foregroundStyle(RuzuTheme.textHi)
                                    Text("ruzu.me")
                                        .font(.footnote.weight(.medium))
                                        .foregroundStyle(RuzuTheme.textMuted)
                                }
                            }
                        }
                        .scaleEffect(frame.dissolveScale)
                        .opacity(frame.contentOpacity)
                    }
                    .opacity(skipOpacity)
                }
            }
        }
        .contentShape(Rectangle())
        .allowsHitTesting(!didComplete && !isSkipping)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Ruzu")
        .accessibilityIdentifier("ruzu.launch.overlay")
        .onTapGesture {
            skipImmediately()
        }
        .task(id: reduceMotion) {
            guard !didComplete else { return }
            if reduceMotion {
                try? await Task.sleep(for: .milliseconds(24))
                guard !Task.isCancelled else { return }
                withAnimation(.easeOut(duration: 0.18)) {
                    skipOpacity = 0.0
                }
                try? await Task.sleep(for: .milliseconds(190))
                guard !Task.isCancelled else { return }
                finishOnce()
                return
            }

            if startDate == nil {
                startDate = Date()
            }
            let remainingMs = max(0, Int((Self.totalDuration - Date().timeIntervalSince(startDate ?? Date())) * 1000))
            if remainingMs > 0 {
                try? await Task.sleep(for: .milliseconds(remainingMs + 25))
            }
            guard !Task.isCancelled else { return }
            finishOnce()
        }
    }

    @MainActor
    private func skipImmediately() {
        guard !isSkipping, !didComplete else { return }
        isSkipping = true
        withAnimation(.easeOut(duration: 0.14)) {
            skipOpacity = 0.0
        }
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(150))
            finishOnce()
        }
    }

    @MainActor
    private func finishOnce() {
        guard !didComplete else { return }
        didComplete = true
        onFinished()
    }
}

/// Pure mathematical pose evaluator for the 1.35s cartoon kawaii launch sequence.
private struct LaunchPose {
    let offsetY: CGFloat
    let scaleX: CGFloat
    let scaleY: CGFloat
    let tiltDeg: Double
    let eyeScaleY: CGFloat
    let happyBlend: CGFloat
    let openMouthBlend: CGFloat
    let cheekBloom: CGFloat
    let smileCurve: CGFloat
    let shadowScaleX: CGFloat
    let shadowScaleY: CGFloat
    let shadowOpacity: Double
    let haloScale: CGFloat
    let accentProgress: CGFloat
    let accentOpacity: Double
    let backdropOpacity: Double
    let contentOpacity: Double
    let dissolveScale: CGFloat

    private static func clamp01(_ v: Double) -> Double {
        min(max(v, 0.0), 1.0)
    }

    private static func smoothstep(_ e0: Double, _ e1: Double, _ x: Double) -> Double {
        let t = clamp01((x - e0) / (e1 - e0))
        return t * t * (3.0 - 2.0 * t)
    }

    private static func easeOutCubic(_ x: Double) -> Double {
        let c = 1.0 - clamp01(x)
        return 1.0 - c * c * c
    }

    private static func easeInOutCubic(_ x: Double) -> Double {
        let t = clamp01(x)
        return t < 0.5 ? 4.0 * t * t * t : 1.0 - pow(-2.0 * t + 2.0, 3.0) / 2.0
    }

    static func evaluate(at t: TimeInterval) -> LaunchPose {
        var offsetY = 0.0
        var scaleX = 1.0
        var scaleY = 1.0
        var tiltDeg = 0.0
        var eyeScaleY = 1.0
        var happyBlend = 0.0
        var openMouthBlend = 0.0
        var cheekBloom = 0.12
        var smileCurve = 26.0
        var accentProgress = 0.0
        var accentOpacity = 0.0

        if t < 0.22 {
            // 0.00s - 0.22s: Juicy cartoon anticipation squish
            let u = easeInOutCubic(t / 0.22)
            offsetY = 6.5 * u
            scaleX = 1.0 + 0.16 * u
            scaleY = 1.0 - 0.15 * u
            tiltDeg = -2.5 * u
            happyBlend = smoothstep(0.11, 0.21, t)
            cheekBloom = 0.12 + 0.48 * u
            smileCurve = 26.0 + 14.0 * u
        } else if t < 0.82 {
            // 0.22s - 0.82s: C0-continuous takeoff -> elastic -26pt high hop + mid-air stretch + +/-9° wiggle
            let u = (t - 0.22) / 0.60
            let arc = sin(u * .pi)
            let release = 1.0 - easeOutCubic(u * 5.0)
            let activeStretch = 1.0 - release

            offsetY = 6.5 * release - 26.0 * pow(max(0.0, arc), 0.84)

            let launchStretch = exp(-pow((u - 0.14) / 0.13, 2.0)) * 0.09
            let fallStretch = exp(-pow((u - 0.88) / 0.11, 2.0)) * 0.06
            let apexPlump = exp(-pow((u - 0.50) / 0.24, 2.0)) * 0.03
            scaleX = 1.0 + 0.16 * release + (-launchStretch * 0.80 - fallStretch * 0.70 + apexPlump) * activeStretch
            scaleY = 1.0 - 0.15 * release + (launchStretch + fallStretch - apexPlump * 0.5) * activeStretch

            tiltDeg = -2.5 * release + sin(u * .pi * 2.5) * 9.0 * arc * activeStretch
            happyBlend = 1.0
            openMouthBlend = smoothstep(0.02, 0.12, u) * (1.0 - smoothstep(0.84, 0.96, u))
            cheekBloom = 0.60 + 0.40 * activeStretch
            smileCurve = 40.0

            // 3 popping 4-point ✦ stars + 3 radiating top joy burst ticks
            accentProgress = clamp01((t - 0.25) / 0.57)
            accentOpacity = smoothstep(0.24, 0.34, t) * (1.0 - smoothstep(0.68, 0.82, t))
        } else if t < 1.12 {
            // 0.82s - 1.12s: Springy jelly wobble landing + happy settle blink
            let u = (t - 0.82) / 0.30
            let wobble = exp(-u * 4.8) * sin(u * .pi * 3.0)
            offsetY = 5.0 * exp(-u * 5.2) * sin(u * .pi * 1.4)
            scaleX = 1.0 + 0.11 * wobble
            scaleY = 1.0 - 0.10 * wobble
            tiltDeg = -3.8 * exp(-u * 5.0) * sin(u * .pi * 2.2)

            happyBlend = 1.0 - smoothstep(0.84, 0.93, t)
            openMouthBlend = 0.0
            cheekBloom = 0.20 + 0.80 * happyBlend
            smileCurve = 26.0 + 14.0 * happyBlend

            // Quick joyful settle blink around t = 1.00s
            let blinkDist = abs(t - 1.00)
            if blinkDist < 0.068 {
                let bu = blinkDist / 0.068
                eyeScaleY = 0.10 + 0.90 * bu * bu
            }
        } else {
            // 1.12s - 1.35s: Calm resting smile while dissolving smoothly
            cheekBloom = 0.18
            smileCurve = 26.0
        }

        // Reactive ground shadow (stretches wide on squish, shrinks soft when airborne)
        let heightAboveGround = max(-7.0, -offsetY)
        let shadowFactor = clamp01(1.0 - heightAboveGround / 48.0)
        let shadowScaleX = shadowFactor * (0.90 + 0.14 * scaleX)
        let shadowScaleY = 0.82 + 0.18 * shadowFactor
        let shadowOpacity = clamp01(0.92 - heightAboveGround / 42.0)

        // Silky dissolve from 1.12s to 1.35s (full 1.0 opaque before dissolve prevents ghosting)
        let dissolveT = smoothstep(1.12, 1.35, t)
        let backdropOpacity = 1.0 - dissolveT
        let contentOpacity = 1.0 - dissolveT
        let dissolveScale = 1.0 + 0.04 * dissolveT
        let haloScale = 1.0 + 0.09 * happyBlend + 0.05 * dissolveT

        return LaunchPose(
            offsetY: CGFloat(offsetY),
            scaleX: CGFloat(scaleX),
            scaleY: CGFloat(scaleY),
            tiltDeg: tiltDeg,
            eyeScaleY: CGFloat(eyeScaleY),
            happyBlend: CGFloat(happyBlend),
            openMouthBlend: CGFloat(openMouthBlend),
            cheekBloom: CGFloat(cheekBloom),
            smileCurve: CGFloat(smileCurve),
            shadowScaleX: CGFloat(shadowScaleX),
            shadowScaleY: CGFloat(shadowScaleY),
            shadowOpacity: shadowOpacity,
            haloScale: CGFloat(haloScale),
            accentProgress: CGFloat(accentProgress),
            accentOpacity: accentOpacity,
            backdropOpacity: backdropOpacity,
            contentOpacity: contentOpacity,
            dissolveScale: CGFloat(dissolveScale)
        )
    }
}
