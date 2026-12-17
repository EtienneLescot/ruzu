package com.agydots.dot.vault

import com.agydots.dot.data.hubJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class VaultUnitTests {

    @Test
    fun sealsAndDecryptsWithEcdhP256HkdfAesGcm() {
        val kpg = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }
        val hubPair = kpg.generateKeyPair()
        val hubPubB64 = Base64.getEncoder().encodeToString(hubPair.public.encoded)
        val approvalId = "appr-gpm-1"
        val domain = "accounts.google.com"

        val sealed = VaultCrypto.sealForHub(
            hubPublicKeySpkiB64 = hubPubB64,
            approvalId = approvalId,
            approvedDomain = "https://accounts.google.com/ServiceLogin",
            secret = VaultSecretPayload("etienne@gmail.com", "UltraSecret!42", null)
        )

        assertEquals("accounts.google.com", sealed.approvedDomain)

        val clientPub = KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(sealed.clientPublicKeySpkiB64)))
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(hubPair.private)
        ka.doPhase(clientPub, true)
        val shared = ka.generateSecret()
        val aesKey = VaultCrypto.hkdfSha256(
            ikm = shared,
            salt = approvalId.toByteArray(Charsets.UTF_8),
            info = "dot-vault-v1|$domain".toByteArray(Charsets.UTF_8),
            length = 32
        )
        val iv = Base64.getDecoder().decode(sealed.ivB64)
        val cipherBytes = Base64.getDecoder().decode(sealed.ciphertextB64)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD("$approvalId|$domain".toByteArray(Charsets.UTF_8))
        val plain = String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        val decoded = hubJson.decodeFromString<VaultSecretPayload>(plain)

        assertEquals("etienne@gmail.com", decoded.username)
        assertEquals("UltraSecret!42", decoded.password)
    }

    @Test
    fun decodesGpmExtensionAndSignupApproval() {
        val raw = """
            {
              "gpm": {
                "enabled": true,
                "googleConnected": true,
                "accountHint": "et***@gmail.com",
                "autoApproveLogins": false,
                "allowAccountCreation": true,
                "updatedAt": 12345
              }
            }
        """.trimIndent()
        val parsed = hubJson.decodeFromString<GpmExtensionResponse>(raw)
        assertTrue(parsed.gpm.enabled)
        assertTrue(parsed.gpm.googleConnected)
        assertEquals("et***@gmail.com", parsed.gpm.accountHint)
        assertEquals("amazon.fr", normalizeVaultDomain("https://www.Amazon.fr/ap/signin"))
        assertEquals("et***@gmail.com", maskVaultUsername("etienne@gmail.com"))
    }
}
