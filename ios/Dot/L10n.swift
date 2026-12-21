import Foundation

public enum L10n {
    public static var isFr: Bool {
        if let first = Locale.preferredLanguages.first?.lowercased() {
            return first.hasPrefix("fr")
        }
        return Locale.current.identifier.lowercased().hasPrefix("fr")
    }

    public static func tr(_ fr: String, _ en: String) -> String {
        isFr ? fr : en
    }
}

public func tr(_ fr: String, _ en: String) -> String {
    L10n.tr(fr, en)
}
