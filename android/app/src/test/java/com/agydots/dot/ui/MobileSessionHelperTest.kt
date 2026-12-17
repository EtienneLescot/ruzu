package com.agydots.dot.ui

import com.agydots.dot.ui.screens.MobileSessionHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MobileSessionHelperTest {
    @Test
    fun cleansWebViewUserAgentToken() {
        val raw = "Mozilla/5.0 (Linux; Android 16; Pixel 11 Build/BP2A; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/135.0.0.0 Mobile Safari/537.36"
        val cleaned = MobileSessionHelper.cleanMobileUserAgent(raw)
        assertFalse(cleaned.contains("; wv)"))
        assertFalse(cleaned.contains("Version/4.0 "))
        assertTrue(cleaned.contains("Chrome/135.0.0.0 Mobile"))
    }

    @Test
    fun checksSameSiteRegistrableDomain() {
        assertTrue(MobileSessionHelper.isSameSite("https://signin.amazon.fr/ap/mfa", "www.amazon.fr"))
        assertTrue(MobileSessionHelper.isSameSite("https://github.com/sessions/two-factor", "github.com"))
        assertFalse(MobileSessionHelper.isSameSite("https://evil.com/github.com", "github.com"))
        assertFalse(MobileSessionHelper.isSameSite("https://other.github.io/", "myproj.github.io"))
    }

    @Test
    fun parsesHostAndApexCookiesSafely() {
        val header = "__Host-user_session_same_site=abc123; logged_in=yes; _gh_sess=xyz=456"
        val parsed = MobileSessionHelper.parseCookieHeader(header, "https://github.com/", "github.com")
        assertEquals(3, parsed.size)

        val hostCookie = parsed[0]
        assertEquals("__Host-user_session_same_site", hostCookie.name)
        assertEquals("abc123", hostCookie.value)
        assertNull(hostCookie.domain)
        assertEquals(true, hostCookie.secure)
        assertEquals("/", hostCookie.path)

        val apexCookie = parsed[1]
        assertEquals("logged_in", apexCookie.name)
        assertEquals(".github.com", apexCookie.domain)

        val eqValueCookie = parsed[2]
        assertEquals("xyz=456", eqValueCookie.value)
    }

    @Test
    fun parsesWebStorageDumpJson() {
        val raw = """"{\"local\":{\"token\":\"jwt123\"},\"session\":{\"tab\":\"1\"}}""""
        val (local, session) = MobileSessionHelper.parseStorageDump(raw)
        assertEquals("jwt123", local["token"])
        assertEquals("1", session["tab"])
    }
}
