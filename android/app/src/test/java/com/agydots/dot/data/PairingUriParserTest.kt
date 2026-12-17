package com.agydots.dot.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PairingUriParserTest {
    @Test
    fun parsesValidSslIpPairingUri() {
        val raw = "ruzu://pair?u=https%3A%2F%2F203-0-113-42.sslip.io&t=boot_abc123XYZ"
        val parsed = PairingUriParser.parse(raw)
        assertNotNull(parsed)
        assertEquals("https://203-0-113-42.sslip.io", parsed?.serverUrl)
        assertEquals("boot_abc123XYZ", parsed?.bootstrapToken)
    }

    @Test
    fun parsesTailscaleWithPort() {
        val raw = "ruzu://pair?u=https%3A%2F%2Fdesktop-p9n59g5.tail7f967f.ts.net%3A8444%2F&t=tok999"
        val parsed = PairingUriParser.parse(raw)
        assertNotNull(parsed)
        assertEquals("https://desktop-p9n59g5.tail7f967f.ts.net:8444", parsed?.serverUrl)
        assertEquals("tok999", parsed?.bootstrapToken)
    }

    @Test
    fun rejectsMissingTokenOrUnsafePublicHttp() {
        assertNull(PairingUriParser.parse("ruzu://pair?u=https%3A%2F%2Fruzu.me"))
        assertNull(PairingUriParser.parse("ruzu://pair?u=http%3A%2F%2Fevil.example.com&t=abc"))
        assertNull(PairingUriParser.parse("https://ruzu.me/pair?u=a&t=b"))
    }
}
