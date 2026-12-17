import SwiftUI

/// Ruzu Design System — Aligned 1:1 with https://rusuban.dev/site.css
/// "Paper by day, Matsu by night, one vermilion seal on what waits for the owner."
enum RuzuTheme {
    // Matsu Dark (Pine Night)
    static let shell = Color(red: 0.047, green: 0.078, blue: 0.055)       // #0C140E
    static let bg = Color(red: 0.063, green: 0.102, blue: 0.071)          // #101A12
    static let card = Color(red: 0.094, green: 0.141, blue: 0.106)        // #18241B
    static let elevated = Color(red: 0.125, green: 0.180, blue: 0.137)    // #202E23
    static let line = Color(red: 0.925, green: 0.941, blue: 0.894).opacity(0.09)
    static let lineStrong = Color(red: 0.925, green: 0.941, blue: 0.894).opacity(0.16)

    static let seal = Color(red: 0.722, green: 0.227, blue: 0.141)        // #B83A24 (Hanko Vermilion)
    static let accent = Color(red: 0.949, green: 0.431, blue: 0.322)      // #F26E52 (Waiting for owner)
    static let positive = Color(red: 0.659, green: 0.776, blue: 0.612)    // #A8C69C (Calm Sage)

    static let textHi = Color(red: 0.933, green: 0.941, blue: 0.902)      // #EEF0E6 (Warm Paper)
    static let text = Color(red: 0.933, green: 0.941, blue: 0.902)
    static let textMuted = Color(red: 0.675, green: 0.710, blue: 0.651)   // #ACB5A6
    static let mascotPaper = Color(red: 0.961, green: 0.949, blue: 0.914) // #F5F2E9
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

/// Official vectorized Ruzu mascot stamped on its Japanese hanko vermilion seal (#B83A24).
struct RuzuMascot: View {
    var size: CGFloat = 56
    var thinking: Bool = false

    @State private var bob = false

    var body: some View {
        Canvas { ctx, canvasSize in
            let s = min(canvasSize.width, canvasSize.height) / 1000.0
            let sealRect = CGRect(origin: .zero, size: canvasSize)
            ctx.fill(
                Path(roundedRect: sealRect, cornerRadius: 224 * s),
                with: .color(RuzuTheme.seal)
            )

            var body = Path()
            body.move(to: CGPoint(x: 474 * s, y: 250 * s))
            body.addCurve(to: CGPoint(x: 526 * s, y: 250 * s), control1: CGPoint(x: 492 * s, y: 234 * s), control2: CGPoint(x: 508 * s, y: 234 * s))
            body.addCurve(to: CGPoint(x: 742 * s, y: 434 * s), control1: CGPoint(x: 580 * s, y: 292 * s), control2: CGPoint(x: 688 * s, y: 374 * s))
            body.addCurve(to: CGPoint(x: 776 * s, y: 518 * s), control1: CGPoint(x: 765 * s, y: 460 * s), control2: CGPoint(x: 776 * s, y: 485 * s))
            body.addCurve(to: CGPoint(x: 500 * s, y: 738 * s), control1: CGPoint(x: 776 * s, y: 628 * s), control2: CGPoint(x: 672 * s, y: 738 * s))
            body.addCurve(to: CGPoint(x: 224 * s, y: 518 * s), control1: CGPoint(x: 328 * s, y: 738 * s), control2: CGPoint(x: 224 * s, y: 628 * s))
            body.addCurve(to: CGPoint(x: 258 * s, y: 434 * s), control1: CGPoint(x: 224 * s, y: 485 * s), control2: CGPoint(x: 235 * s, y: 460 * s))
            body.addCurve(to: CGPoint(x: 474 * s, y: 250 * s), control1: CGPoint(x: 312 * s, y: 374 * s), control2: CGPoint(x: 420 * s, y: 292 * s))
            body.closeSubpath()
            ctx.fill(body, with: .color(RuzuTheme.mascotPaper))

            // Eyes & highlights
            let leftEye = CGRect(x: (379 - 36) * s, y: (477 - 40) * s, width: 72 * s, height: 80 * s)
            let rightEye = CGRect(x: (621 - 36) * s, y: (477 - 40) * s, width: 72 * s, height: 80 * s)
            ctx.fill(Path(ellipseIn: leftEye), with: .color(RuzuTheme.seal))
            ctx.fill(Path(ellipseIn: rightEye), with: .color(RuzuTheme.seal))

            let leftHl = CGRect(x: (371 - 11.5) * s, y: (458 - 11.5) * s, width: 23 * s, height: 23 * s)
            let rightHl = CGRect(x: (613 - 11.5) * s, y: (458 - 11.5) * s, width: 23 * s, height: 23 * s)
            ctx.fill(Path(ellipseIn: leftHl), with: .color(RuzuTheme.mascotPaper))
            ctx.fill(Path(ellipseIn: rightHl), with: .color(RuzuTheme.mascotPaper))

            // Gentle smile
            var smile = Path()
            smile.move(to: CGPoint(x: 454 * s, y: 522 * s))
            smile.addCurve(to: CGPoint(x: 546 * s, y: 522 * s), control1: CGPoint(x: 472 * s, y: 547 * s), control2: CGPoint(x: 528 * s, y: 547 * s))
            ctx.stroke(smile, with: .color(RuzuTheme.seal), style: StrokeStyle(lineWidth: 20 * s, lineCap: .round))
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

    var body: some View {
        RuzuMascot(size: size, thinking: thinking)
    }
}
