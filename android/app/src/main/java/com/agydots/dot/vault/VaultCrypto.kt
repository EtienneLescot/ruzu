package com.agydots.dot.vault

import com.agydots.dot.data.hubJson
import kotlinx.serialization.encodeToString
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object VaultCrypto {
    private val secureRandom = SecureRandom()

    fun sealForHub(
        hubPublicKeySpkiB64: String,
        approvalId: String,
        approvedDomain: String,
        secret: VaultSecretPayload
    ): VaultFulfillRequest {
        val normalizedDomain = normalizeVaultDomain(approvedDomain)
        val hubPubBytes = Base64.getDecoder().decode(hubPublicKeySpkiB64)
        val keyFactory = KeyFactory.getInstance("EC")
        val hubPublicKey = keyFactory.generatePublic(X509EncodedKeySpec(hubPubBytes))

        val kpg = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        }
        val clientPair = kpg.generateKeyPair()

        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(clientPair.private)
        agreement.doPhase(hubPublicKey, true)
        val sharedSecret = agreement.generateSecret()

        val aesKey = hkdfSha256(
            ikm = sharedSecret,
            salt = approvalId.toByteArray(Charsets.UTF_8),
            info = "dot-vault-v1|$normalizedDomain".toByteArray(Charsets.UTF_8),
            length = 32
        )

        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val aad = "$approvalId|$normalizedDomain".toByteArray(Charsets.UTF_8)
        val plaintext = hubJson.encodeToString(secret).toByteArray(Charsets.UTF_8)

        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            val combinedCipherAndTag = cipher.doFinal(plaintext)

            VaultFulfillRequest(
                clientPublicKeySpkiB64 = Base64.getEncoder().encodeToString(clientPair.public.encoded),
                ivB64 = Base64.getEncoder().encodeToString(iv),
                ciphertextB64 = Base64.getEncoder().encodeToString(combinedCipherAndTag),
                approvedDomain = normalizedDomain
            )
        } finally {
            sharedSecret.fill(0)
            aesKey.fill(0)
            plaintext.fill(0)
        }
    }

    internal fun hkdfSha256(
        ikm: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        length: Int
    ): ByteArray {
        val effectiveSalt = if (salt.isEmpty()) ByteArray(32) else salt
        val prk = hmacSha256(effectiveSalt, ikm)
        val result = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val copyLen = minOf(t.size, length - offset)
            System.arraycopy(t, 0, result, offset, copyLen)
            offset += copyLen
            counter++
        }
        prk.fill(0)
        t.fill(0)
        return result
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }
}
