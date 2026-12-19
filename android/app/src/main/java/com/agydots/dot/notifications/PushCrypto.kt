package com.agydots.dot.notifications

import com.agydots.dot.data.hubJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class DecryptedPushPayload(
    val title: String = "Ruzu",
    val body: String = "",
    val type: String? = null,
    val channel: String? = null,
    val deepLink: String? = null,
    val threadId: String? = null,
    val approvalId: String? = null,
    val routineId: String? = null,
    val data: Map<String, JsonElement>? = null
) {
    fun resolvedType(): String? = type?.takeIf { it.isNotBlank() } ?: dataString("type")
    fun resolvedChannel(): String? = channel?.takeIf { it.isNotBlank() } ?: dataString("channel")
    fun resolvedDeepLink(): String? = deepLink?.takeIf { it.isNotBlank() } ?: dataString("deepLink")
    fun resolvedThreadId(): String? = threadId?.takeIf { it.isNotBlank() } ?: dataString("threadId")
    fun resolvedApprovalId(): String? = approvalId?.takeIf { it.isNotBlank() } ?: dataString("approvalId")
    fun resolvedRoutineId(): String? = routineId?.takeIf { it.isNotBlank() } ?: dataString("routineId")

    private fun dataString(key: String): String? {
        val primitive = data?.get(key) as? JsonPrimitive ?: return null
        return primitive.content.takeIf { it.isNotBlank() }
    }
}

object PushCrypto {
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    private const val AES_256_KEY_BYTES = 32
    private const val GCM_TAG_BYTES = 16
    private val secureRandom = SecureRandom()

    /**
     * Decrypts a zero-knowledge E2EE push payload sealed by `server/src/push.ts` `sealPushPayload`:
     * AES-256-GCM with 12-byte IV, ciphertext concatenated with 16-byte GCM auth tag, UTF-8 JSON.
     */
    fun decrypt(
        pushE2eKeyB64: String?,
        ivB64: String?,
        ciphertextB64: String?
    ): DecryptedPushPayload? {
        if (pushE2eKeyB64.isNullOrBlank() || ivB64.isNullOrBlank() || ciphertextB64.isNullOrBlank()) {
            return null
        }
        return runCatching {
            val keyBytes = Base64.getDecoder().decode(pushE2eKeyB64.trim())
            val ivBytes = Base64.getDecoder().decode(ivB64.trim())
            val cipherAndTag = Base64.getDecoder().decode(ciphertextB64.trim())

            if (keyBytes.size != AES_256_KEY_BYTES) return null
            if (ivBytes.size != GCM_IV_BYTES) return null
            if (cipherAndTag.size <= GCM_TAG_BYTES) return null

            val plaintext = try {
                val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(keyBytes, "AES"),
                    GCMParameterSpec(GCM_TAG_BITS, ivBytes)
                )
                cipher.doFinal(cipherAndTag)
            } finally {
                keyBytes.fill(0)
            }

            try {
                val jsonText = String(plaintext, Charsets.UTF_8)
                hubJson.decodeFromString<DecryptedPushPayload>(jsonText)
            } finally {
                plaintext.fill(0)
            }
        }.getOrNull()
    }

    internal fun encrypt(
        pushE2eKeyB64: String,
        payload: DecryptedPushPayload
    ): Pair<String, String> {
        val keyBytes = Base64.getDecoder().decode(pushE2eKeyB64.trim())
        require(keyBytes.size == AES_256_KEY_BYTES) { "pushE2eKey must be 32 bytes" }
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val plaintext = hubJson.encodeToString(payload).toByteArray(Charsets.UTF_8)
        return try {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            val cipherAndTag = cipher.doFinal(plaintext)
            Base64.getEncoder().encodeToString(iv) to Base64.getEncoder().encodeToString(cipherAndTag)
        } finally {
            keyBytes.fill(0)
            plaintext.fill(0)
        }
    }
}
