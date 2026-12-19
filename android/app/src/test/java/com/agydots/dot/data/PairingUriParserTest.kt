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
    fun parsesHttpsAppLinkPairingUriIdentically() {
        val raw = "https://ruzu.me/pair?u=https%3A%2F%2F203-0-113-42.sslip.io&t=boot_abc123XYZ"
        val parsed = PairingUriParser.parse(raw)
        assertNotNull(parsed)
        assertEquals("https://203-0-113-42.sslip.io", parsed?.serverUrl)
        assertEquals("boot_abc123XYZ", parsed?.bootstrapToken)

        val wwwRaw = "https://www.ruzu.me/pair?url=https%3A%2F%2Fmy-vm.tail12345.ts.net%3A8444&token=tok_777"
        val wwwParsed = PairingUriParser.parse(wwwRaw)
        assertNotNull(wwwParsed)
        assertEquals("https://my-vm.tail12345.ts.net:8444", wwwParsed?.serverUrl)
        assertEquals("tok_777", wwwParsed?.bootstrapToken)
    }

    @Test
    fun parsesTailscaleWithPort() {
        val raw = "ruzu://pair?u=https%3A%2F%2Fmy-vm.tail12345.ts.net%3A8444%2F&t=tok999"
        val parsed = PairingUriParser.parse(raw)
        assertNotNull(parsed)
        assertEquals("https://my-vm.tail12345.ts.net:8444", parsed?.serverUrl)
        assertEquals("tok999", parsed?.bootstrapToken)
    }

    @Test
    fun rejectsMissingTokenUntrustedHostOrUnsafePublicHttp() {
        assertNull(PairingUriParser.parse("ruzu://pair?u=https%3A%2F%2Fruzu.me"))
        assertNull(PairingUriParser.parse("ruzu://pair?u=http%3A%2F%2Fevil.example.com&t=abc"))
        assertNull(PairingUriParser.parse("https://ruzu.me/pair?u=a&t=b"))
        assertNull(PairingUriParser.parse("https://evil.example.com/pair?u=https%3A%2F%2F203-0-113-42.sslip.io&t=boot_1"))
        assertNull(PairingUriParser.parse("http://ruzu.me/pair?u=https%3A%2F%2F203-0-113-42.sslip.io&t=boot_1"))
    }
}
