import SwiftUI
import UIKit

/// Ruzu Design System — Aligned 1:1 with https://rusuban.dev/site.css
/// "Paper by day, Matsu by night, one vermilion seal on what waits for the owner."
enum RuzuTheme {
    private static func dynamic(light: UIColor, dark: UIColor) -> Color {
        Color(uiColor: UIColor { traits in
            traits.userInterfaceStyle == .dark ? dark : light
        })
    }

    static let shell = dynamic(
        light: UIColor(red: 0.957, green: 0.953, blue: 0.937, alpha: 1),       // #F4F3EF
        dark: UIColor(red: 0.047, green: 0.078, blue: 0.055, alpha: 1)         // #0C140E
    )
    static let bg = dynamic(
        light: UIColor(red: 0.984, green: 0.984, blue: 0.980, alpha: 1),       // #FBFBFA
        dark: UIColor(red: 0.063, green: 0.102, blue: 0.071, alpha: 1)         // #101A12
    )
    static let card = dynamic(
        light: UIColor.white,                                                  // #FFFFFF
        dark: UIColor(red: 0.094, green: 0.141, blue: 0.106, alpha: 1)         // #18241B
    )
    static let elevated = dynamic(
        light: UIColor(red: 0.941, green: 0.937, blue: 0.918, alpha: 1),       // #F0EFEA
        dark: UIColor(red: 0.125, green: 0.180, blue: 0.137, alpha: 1)         // #202E23
    )
    static let line = dynamic(
        light: UIColor(red: 0.106, green: 0.102, blue: 0.094, alpha: 0.09),
        dark: UIColor(red: 0.925, green: 0.941, blue: 0.894, alpha: 0.09)
    )
    static let lineStrong = dynamic(
        light: UIColor(red: 0.106, green: 0.102, blue: 0.094, alpha: 0.16),
        dark: UIColor(red: 0.925, green: 0.941, blue: 0.894, alpha: 0.16)
    )

    static let seal = Color(red: 0.722, green: 0.227, blue: 0.141)             // #B83A24 (Hanko Vermilion)
    static let accent = dynamic(
        light: UIColor(red: 0.761, green: 0.271, blue: 0.169, alpha: 1),       // #C2452B
        dark: UIColor(red: 0.949, green: 0.431, blue: 0.322, alpha: 1)         // #F26E52
    )
    static let positive = dynamic(
        light: UIColor(red: 0.122, green: 0.455, blue: 0.275, alpha: 1),       // #1F7446
        dark: UIColor(red: 0.659, green: 0.776, blue: 0.612, alpha: 1)         // #A8C69C
    )
    static let positiveTint = positive.opacity(0.14)

    static let textHi = dynamic(
        light: UIColor(red: 0.094, green: 0.094, blue: 0.086, alpha: 1),       // #181816
        dark: UIColor(red: 0.933, green: 0.941, blue: 0.902, alpha: 1)         // #EEF0E6
    )
    static let text = dynamic(
        light: UIColor(red: 0.133, green: 0.129, blue: 0.118, alpha: 1),       // #22211E
        dark: UIColor(red: 0.933, green: 0.941, blue: 0.902, alpha: 1)         // #EEF0E6
    )
    static let textMuted = dynamic(
        light: UIColor(red: 0.365, green: 0.357, blue: 0.329, alpha: 1),       // #5D5B54
        dark: UIColor(red: 0.675, green: 0.710, blue: 0.651, alpha: 1)         // #ACB5A6
    )
    static let mascotPaper = Color(red: 0.961, green: 0.949, blue: 0.914)      // #F5F2E9
    static let onInk = bg

    // Semantic aliases preserving view compatibility
    static let jade = positive
    static let celadon = positive
    static let mint = textHi
    static let jadeTint = elevated
    static let jadeBorder = lineStrong
    static let jadeOnBadge = onInk
    static let amber = accent
}

/// Official vectorized Ruzu mascot — stamped on its Japanese hanko vermilion seal (#B83A24),
/// or bare house silhouette when `showSealBackground == false` (e.g. inside chat).
struct RuzuMascot: View {
    var size: CGFloat = 56
    var thinking: Bool = false
    var showSealBackground: Bool = true

    @Environment(\.colorScheme) private var colorScheme
    @State private var bob = false

    var body: some View {
        let isDark = colorScheme == .dark
        let bodyColor = (showSealBackground || isDark) ? RuzuTheme.mascotPaper : RuzuTheme.seal
        let faceColor = (showSealBackground || isDark) ? RuzuTheme.seal : RuzuTheme.mascotPaper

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
            func pt(_ x: Double, _ y: Double) -> CGPoint { CGPoint(x: ox + x * s, y: oy + y * s) }

            var body = Path()
            body.move(to: pt(474, 250))
            body.addCurve(to: pt(526, 250), control1: pt(492, 234), control2: pt(508, 234))
            body.addCurve(to: pt(742, 434), control1: pt(580, 292), control2: pt(688, 374))
            body.addCurve(to: pt(776, 518), control1: pt(765, 460), control2: pt(776, 485))
            body.addCurve(to: pt(500, 738), control1: pt(776, 628), control2: pt(672, 738))
            body.addCurve(to: pt(224, 518), control1: pt(328, 738), control2: pt(224, 628))
            body.addCurve(to: pt(258, 434), control1: pt(224, 485), control2: pt(235, 460))
            body.addCurve(to: pt(474, 250), control1: pt(312, 374), control2: pt(420, 292))
            body.closeSubpath()
            ctx.fill(body, with: .color(bodyColor))

            // Eyes & highlights
            let leftEye = CGRect(x: ox + (379 - 36) * s, y: oy + (477 - 40) * s, width: 72 * s, height: 80 * s)
            let rightEye = CGRect(x: ox + (621 - 36) * s, y: oy + (477 - 40) * s, width: 72 * s, height: 80 * s)
            ctx.fill(Path(ellipseIn: leftEye), with: .color(faceColor))
            ctx.fill(Path(ellipseIn: rightEye), with: .color(faceColor))

            let leftHl = CGRect(x: ox + (371 - 11.5) * s, y: oy + (458 - 11.5) * s, width: 23 * s, height: 23 * s)
            let rightHl = CGRect(x: ox + (613 - 11.5) * s, y: oy + (458 - 11.5) * s, width: 23 * s, height: 23 * s)
            ctx.fill(Path(ellipseIn: leftHl), with: .color(bodyColor))
            ctx.fill(Path(ellipseIn: rightHl), with: .color(bodyColor))

            // Gentle smile
            var smile = Path()
            smile.move(to: pt(454, 522))
            smile.addCurve(to: pt(546, 522), control1: pt(472, 547), control2: pt(528, 547))
            ctx.stroke(smile, with: .color(faceColor), style: StrokeStyle(lineWidth: 20 * s, lineCap: .round))
        }
        .frame(width: size, height: size)
        .offset(y: bob ? (thinking ? -3 : -1.5) : 0)
        .onAppear {
            withAnimation(
                .easeInOut(duration: thinking ? 0.65 : 1.8)
                    .repeatForever(autoreverses: true)
            ) {
                bob = true
            }
        }
    }
}

struct RuzuOrb: View {
    var size: CGFloat = 48
    var thinking: Bool = false
    var showSealBackground: Bool = true

    var body: some View {
        RuzuMascot(size: size, thinking: thinking, showSealBackground: showSealBackground)
    }
}
