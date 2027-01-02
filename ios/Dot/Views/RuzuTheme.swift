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

/// User-selectable app appearance mode persisted via `@AppStorage`.
enum RuzuAppearanceMode: String, CaseIterable, Identifiable {
    static let storageKey = "ruzu.appearanceMode"

    case system
    case light
    case dark

    var id: String { rawValue }

    var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }

    var label: String {
        switch self {
        case .system: return tr("Auto", "Auto")
        case .light: return tr("Clair", "Light")
        case .dark: return tr("Sombre", "Dark")
        }
    }
}

