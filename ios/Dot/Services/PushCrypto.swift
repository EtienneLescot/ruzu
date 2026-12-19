import CryptoKit
import Foundation

public enum PushCryptoError: Error, Equatable, Sendable {
    case invalidKey
    case invalidNonce
    case invalidCiphertext
    case authenticationFailed
    case invalidPayload
}

public struct DecryptedPushPayload: Codable, Equatable, Sendable {
    public let title: String?
    public let body: String?
    public let type: String?
    public let channel: String?
    public let deepLink: String?
    public let threadId: String?
    public let approvalId: String?
    public let routineId: String?

    enum CodingKeys: String, CodingKey {
        case title
        case body
        case type
        case channel
        case deepLink
        case threadId
        case approvalId
        case routineId
        case data
    }

    private struct NestedData: Decodable, Sendable {
        let type: String?
        let channel: String?
        let deepLink: String?
        let threadId: String?
        let approvalId: String?
        let routineId: String?

        enum CodingKeys: String, CodingKey {
            case type
            case channel
            case deepLink
            case threadId
            case approvalId
            case routineId
        }
    }

    public init(
        title: String? = nil,
        body: String? = nil,
        type: String? = nil,
        channel: String? = nil,
        deepLink: String? = nil,
        threadId: String? = nil,
        approvalId: String? = nil,
        routineId: String? = nil
    ) {
        self.title = title
        self.body = body
        self.type = type
        self.channel = channel
        self.deepLink = deepLink
        self.threadId = threadId
        self.approvalId = approvalId
        self.routineId = routineId
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let nested = try? c.decodeIfPresent(NestedData.self, forKey: .data)
        self.title = try c.decodeIfPresent(String.self, forKey: .title)
        self.body = try c.decodeIfPresent(String.self, forKey: .body)
        self.type = try c.decodeIfPresent(String.self, forKey: .type) ?? nested?.type
        self.channel = try c.decodeIfPresent(String.self, forKey: .channel) ?? nested?.channel
        self.deepLink = try c.decodeIfPresent(String.self, forKey: .deepLink) ?? nested?.deepLink
        self.threadId = try c.decodeIfPresent(String.self, forKey: .threadId) ?? nested?.threadId
        self.approvalId = try c.decodeIfPresent(String.self, forKey: .approvalId) ?? nested?.approvalId
        self.routineId = try c.decodeIfPresent(String.self, forKey: .routineId) ?? nested?.routineId
    }

    public func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encodeIfPresent(title, forKey: .title)
        try c.encodeIfPresent(body, forKey: .body)
        try c.encodeIfPresent(type, forKey: .type)
        try c.encodeIfPresent(channel, forKey: .channel)
        try c.encodeIfPresent(deepLink, forKey: .deepLink)
        try c.encodeIfPresent(threadId, forKey: .threadId)
        try c.encodeIfPresent(approvalId, forKey: .approvalId)
        try c.encodeIfPresent(routineId, forKey: .routineId)
    }
}

/// Zero-knowledge AES-256-GCM push notification crypto matching `server/src/push.ts` (`sealPushPayload`).
/// Wire format:
/// - `pushE2eKeyB64`: Base64-encoded 32-byte AES-256 key exchanged during QR pairing.
/// - `ivB64`: Base64-encoded 12-byte GCM nonce.
/// - `ciphertextB64`: Base64-encoded `ciphertext || 16-byte GCM authentication tag` (no AAD).
public enum PushCrypto {
    private static let keyByteCount = 32
    private static let nonceByteCount = 12
    private static let tagByteCount = 16

    public static func decrypt(
        pushE2eKeyB64: String,
        ivB64: String,
        ciphertextB64: String
    ) throws -> DecryptedPushPayload {
        guard let keyData = Data(base64Encoded: pushE2eKeyB64.trimmingCharacters(in: .whitespacesAndNewlines)),
              keyData.count == keyByteCount else {
            throw PushCryptoError.invalidKey
        }
        guard let ivData = Data(base64Encoded: ivB64.trimmingCharacters(in: .whitespacesAndNewlines)),
              ivData.count == nonceByteCount else {
            throw PushCryptoError.invalidNonce
        }
        guard let combined = Data(base64Encoded: ciphertextB64.trimmingCharacters(in: .whitespacesAndNewlines)),
              combined.count >= tagByteCount else {
            throw PushCryptoError.invalidCiphertext
        }

        let ciphertext = combined.prefix(combined.count - tagByteCount)
        let tag = combined.suffix(tagByteCount)
        let key = SymmetricKey(data: keyData)

        let plaintext: Data
        do {
            let nonce = try AES.GCM.Nonce(data: ivData)
            let sealedBox = try AES.GCM.SealedBox(nonce: nonce, ciphertext: ciphertext, tag: tag)
            plaintext = try AES.GCM.open(sealedBox, using: key)
        } catch {
            throw PushCryptoError.authenticationFailed
        }

        do {
            return try JSONDecoder().decode(DecryptedPushPayload.self, from: plaintext)
        } catch {
            throw PushCryptoError.invalidPayload
        }
    }

    public static func encrypt(
        pushE2eKeyB64: String,
        payload: DecryptedPushPayload
    ) throws -> (ivB64: String, ciphertextB64: String) {
        guard let keyData = Data(base64Encoded: pushE2eKeyB64.trimmingCharacters(in: .whitespacesAndNewlines)),
              keyData.count == keyByteCount else {
            throw PushCryptoError.invalidKey
        }
        let key = SymmetricKey(data: keyData)
        let nonce = AES.GCM.Nonce()
        let plaintext = try JSONEncoder().encode(payload)
        let sealed = try AES.GCM.seal(plaintext, using: key, nonce: nonce)

        var combined = Data(sealed.ciphertext)
        combined.append(sealed.tag)

        return (
            ivB64: Data(nonce).base64EncodedString(),
            ciphertextB64: combined.base64EncodedString()
        )
    }
}
