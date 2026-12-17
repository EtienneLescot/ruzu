import CryptoKit
import Foundation

public enum VaultCryptoError: Error {
    case invalidHubKey
    case encryptionFailed
}

public enum VaultCrypto {
    public static func sealForHub(
        hubPublicKeyRawB64: String,
        approvalId: String,
        approvedDomain: String,
        secret: VaultSecretPayload
    ) throws -> VaultFulfillRequest {
        let normalizedDomain = VaultDomainHelper.normalize(approvedDomain)
        guard let rawBytes = Data(base64Encoded: hubPublicKeyRawB64) else {
            throw VaultCryptoError.invalidHubKey
        }
        let hubPublicKey = try P256.KeyAgreement.PublicKey(x963Representation: rawBytes)
        let clientPrivateKey = P256.KeyAgreement.PrivateKey()
        let sharedSecret = try clientPrivateKey.sharedSecretFromKeyAgreement(with: hubPublicKey)

        let aesKey = sharedSecret.hkdfDerivedSymmetricKey(
            using: SHA256.self,
            salt: Data(approvalId.utf8),
            sharedInfo: Data("dot-vault-v1|\(normalizedDomain)".utf8),
            outputByteCount: 32
        )

        let nonce = AES.GCM.Nonce()
        let plaintext = try JSONEncoder().encode(secret)
        let aad = Data("\(approvalId)|\(normalizedDomain)".utf8)
        let sealed = try AES.GCM.seal(plaintext, using: aesKey, nonce: nonce, authenticating: aad)

        var combined = Data(sealed.ciphertext)
        combined.append(sealed.tag)

        return VaultFulfillRequest(
            clientPublicKeyRawB64: clientPrivateKey.publicKey.x963Representation.base64EncodedString(),
            ivB64: Data(nonce).base64EncodedString(),
            ciphertextB64: combined.base64EncodedString(),
            approvedDomain: normalizedDomain
        )
    }
}
