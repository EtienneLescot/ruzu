package com.agydots.dot.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale

class PushCryptoTest {

    private fun randomKeyB64(): String {
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return Base64.getEncoder().encodeToString(key)
    }

    @Test
    fun roundTripsAes256GcmPayloadWithFullMetadata() {
        val keyB64 = randomKeyB64()
        val original = DecryptedPushPayload(
            title = "Ruzu · Validation Sentinel",
            body = "Confirme l'envoi de l'email à alex@exemple.fr",
            type = "approval",
            channel = "sentinel",
            deepLink = "ruzu://approval/appr-99",
            threadId = "goal-1",
            approvalId = "appr-99",
            routineId = "rt-watch-1"
        )

        val (ivB64, ctB64) = PushCrypto.encrypt(keyB64, original)
        val decrypted = PushCrypto.decrypt(keyB64, ivB64, ctB64)

        assertNotNull(decrypted)
        assertEquals(original.title, decrypted?.title)
        assertEquals(original.body, decrypted?.body)
        assertEquals("approval", decrypted?.resolvedType())
        assertEquals("sentinel", decrypted?.resolvedChannel())
        assertEquals("ruzu://approval/appr-99", decrypted?.resolvedDeepLink())
        assertEquals("goal-1", decrypted?.resolvedThreadId())
        assertEquals("appr-99", decrypted?.resolvedApprovalId())
        assertEquals("rt-watch-1", decrypted?.resolvedRoutineId())
    }

    @Test
    fun rejectsTamperedCiphertextTagIvOrWrongKey() {
        val keyB64 = randomKeyB64()
        val wrongKeyB64 = randomKeyB64()
        val payload = DecryptedPushPayload(
            title = "Veille proactive",
            body = "Vol Paris-Tokyo passé à 760€ !",
            type = "watcher",
            channel = "watchers",
            deepLink = "ruzu://thread/demo_goal_japan"
        )

        val (ivB64, ctB64) = PushCrypto.encrypt(keyB64, payload)

        // Wrong key
        assertNull(PushCrypto.decrypt(wrongKeyB64, ivB64, ctB64))

        // Tampered ciphertext byte
        val ctBytes = Base64.getDecoder().decode(ctB64)
        ctBytes[0] = (ctBytes[0].toInt() xor 0xFF).toByte()
        assertNull(PushCrypto.decrypt(keyB64, ivB64, Base64.getEncoder().encodeToString(ctBytes)))

        // Tampered GCM auth tag (last byte)
        val tagTampered = Base64.getDecoder().decode(ctB64)
        tagTampered[tagTampered.lastIndex] = (tagTampered.last().toInt() xor 0x01).toByte()
        assertNull(PushCrypto.decrypt(keyB64, ivB64, Base64.getEncoder().encodeToString(tagTampered)))

        // Tampered IV
        val ivBytes = Base64.getDecoder().decode(ivB64)
        ivBytes[0] = (ivBytes[0].toInt() xor 0x42).toByte()
        assertNull(PushCrypto.decrypt(keyB64, Base64.getEncoder().encodeToString(ivBytes), ctB64))
    }

    @Test
    fun rejectsMalformedLengthsAndNullInputs() {
        val shortKey = Base64.getEncoder().encodeToString(ByteArray(16))
        val validKey = randomKeyB64()
        val shortIv = Base64.getEncoder().encodeToString(ByteArray(8))
        val validIv = Base64.getEncoder().encodeToString(ByteArray(12))
        val shortCt = Base64.getEncoder().encodeToString(ByteArray(16))

        assertNull(PushCrypto.decrypt(null, validIv, shortCt))
        assertNull(PushCrypto.decrypt(validKey, null, shortCt))
        assertNull(PushCrypto.decrypt(validKey, validIv, null))
        assertNull(PushCrypto.decrypt(shortKey, validIv, shortCt))
        assertNull(PushCrypto.decrypt(validKey, shortIv, shortCt))
        assertNull(PushCrypto.decrypt(validKey, validIv, shortCt))
        assertNull(PushCrypto.decrypt("not-base64!!!", validIv, shortCt))
    }

    @Test
    fun resolvesSemanticChannelsAndActionLabels() {
        assertEquals(
            DotNotifications.CHANNEL_SENTINEL,
            DotNotifications.resolveChannelId(channel = "sentinel")
        )
        assertEquals(
            DotNotifications.CHANNEL_WATCHERS,
            DotNotifications.resolveChannelId(channel = "watchers")
        )
        assertEquals(
            DotNotifications.CHANNEL_ROUTINES,
            DotNotifications.resolveChannelId(channel = "routines")
        )
        assertEquals(
            DotNotifications.CHANNEL_SENTINEL,
            DotNotifications.resolveChannelId(deepLink = "ruzu://approval/a1")
        )
        assertEquals(
            "Ouvrir la validation",
            DotNotifications.actionLabelForDeepLink("ruzu://approval/a1", locale = Locale.FRENCH)
        )
        assertEquals(
            "Open approval",
            DotNotifications.actionLabelForDeepLink("ruzu://approval/a1", locale = Locale.ENGLISH)
        )
        assertEquals(
            "Ouvrir le navigateur",
            DotNotifications.actionLabelForDeepLink("ruzu://browser", locale = Locale.FRENCH)
        )
        assertEquals(
            "Open browser",
            DotNotifications.actionLabelForDeepLink("ruzu://browser", locale = Locale.ENGLISH)
        )
        assertEquals(
            "Voir le fil",
            DotNotifications.actionLabelForDeepLink("ruzu://thread/main", locale = Locale.FRENCH)
        )
        assertEquals(
            "View thread",
            DotNotifications.actionLabelForDeepLink("ruzu://thread/main", locale = Locale.ENGLISH)
        )
    }
}
