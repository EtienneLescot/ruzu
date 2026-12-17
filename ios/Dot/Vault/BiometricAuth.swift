import Foundation
import LocalAuthentication

public enum BiometricAuth {
    public static func authenticate(reason: String) async throws {
        let context = LAContext()
        var error: NSError?
        guard context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &error) else {
            throw error ?? NSError(domain: "DotVault", code: -1, userInfo: [NSLocalizedDescriptionKey: "Authentification biométrique ou code requis."])
        }
        try await context.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: reason)
    }
}
