import AVFoundation
import Foundation
import LocalAuthentication
import Observation
import Speech
import UIKit
import UserNotifications

public enum PermissionState: String, Equatable, Sendable {
    case granted
    case provisional
    case notDetermined
    case denied
    case unavailable

    public var isActive: Bool {
        self == .granted || self == .provisional
    }
}

public enum BiometryKind: String, Equatable, Sendable {
    case faceID
    case touchID
    case opticID
    case passcode
    case unavailable

    public var displayName: String {
        switch self {
        case .faceID: return "Face ID"
        case .touchID: return "Touch ID"
        case .opticID: return "Optic ID"
        case .passcode: return tr("Code de l'appareil", "Device Passcode")
        case .unavailable: return tr("Non configurée", "Not configured")
        }
    }
}

@MainActor
@Observable
public final class PermissionsManager {
    public var notifications: PermissionState = .notDetermined
    public var microphone: PermissionState = .notDetermined
    public var speechRecognition: PermissionState = .notDetermined
    public var camera: PermissionState = .notDetermined
    public var biometry: PermissionState = .unavailable
    public var biometryKind: BiometryKind = .unavailable
    public var isRefreshing = false

    public init() {}

    public var totalCount: Int { 5 }

    public var activeCount: Int {
        [notifications, microphone, speechRecognition, camera, biometry]
            .filter(\.isActive)
            .count
    }

    public var summaryBadge: String {
        tr("\(activeCount)/\(totalCount) actives", "\(activeCount)/\(totalCount) active")
    }

    public func refreshAll() async {
        isRefreshing = true
        defer { isRefreshing = false }

        // 1. Notifications
        let notifSettings = await UNUserNotificationCenter.current().notificationSettings()
        switch notifSettings.authorizationStatus {
        case .authorized:
            notifications = .granted
        case .provisional, .ephemeral:
            notifications = .provisional
        case .notDetermined:
            notifications = .notDetermined
        case .denied:
            notifications = .denied
        @unknown default:
            notifications = .notDetermined
        }

        // 2. Microphone (iOS 17+)
        switch AVAudioApplication.shared.recordPermission {
        case .granted:
            microphone = .granted
        case .denied:
            microphone = .denied
        case .undetermined:
            microphone = .notDetermined
        @unknown default:
            microphone = .notDetermined
        }

        // 3. Speech Recognition
        switch SFSpeechRecognizer.authorizationStatus() {
        case .authorized:
            speechRecognition = .granted
        case .denied:
            speechRecognition = .denied
        case .restricted:
            speechRecognition = .unavailable
        case .notDetermined:
            speechRecognition = .notDetermined
        @unknown default:
            speechRecognition = .notDetermined
        }

        // 4. Camera (QR pairing)
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized:
            camera = .granted
        case .denied:
            camera = .denied
        case .restricted:
            camera = .unavailable
        case .notDetermined:
            camera = .notDetermined
        @unknown default:
            camera = .notDetermined
        }

        // 5. Face ID / Touch ID / Passcode
        let context = LAContext()
        var bioError: NSError?
        let canBiometrics = context.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: &bioError)
        let detectedType = context.biometryType
        var deviceAuthError: NSError?
        let canDeviceAuth = context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &deviceAuthError)

        if canBiometrics {
            biometry = .granted
            switch detectedType {
            case .faceID:
                biometryKind = .faceID
            case .touchID:
                biometryKind = .touchID
            case .opticID:
                biometryKind = .opticID
            case .none:
                biometryKind = .passcode
            @unknown default:
                biometryKind = .passcode
            }
        } else if canDeviceAuth {
            biometry = .granted
            biometryKind = .passcode
        } else {
            biometry = .unavailable
            biometryKind = .unavailable
        }
    }

    @discardableResult
    public func requestNotifications() async -> Bool {
        let granted = (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])) ?? false
        if granted {
            UIApplication.shared.registerForRemoteNotifications()
        }
        await refreshAll()
        return granted
    }

    @discardableResult
    public func requestMicrophone() async -> Bool {
        let granted = await AVAudioApplication.requestRecordPermission()
        await refreshAll()
        return granted
    }

    @discardableResult
    public func requestSpeechRecognition() async -> Bool {
        let granted: Bool = await withCheckedContinuation { continuation in
            SFSpeechRecognizer.requestAuthorization { status in
                continuation.resume(returning: status == .authorized)
            }
        }
        await refreshAll()
        return granted
    }

    @discardableResult
    public func requestCamera() async -> Bool {
        let granted = await AVCaptureDevice.requestAccess(for: .video)
        await refreshAll()
        return granted
    }

    public func openSystemSettings() {
        guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
        UIApplication.shared.open(url, options: [:], completionHandler: nil)
    }
}
