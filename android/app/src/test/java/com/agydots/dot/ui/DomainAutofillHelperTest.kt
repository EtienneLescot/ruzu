package com.agydots.dot.ui

import com.agydots.dot.ui.components.DomainAutofillHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainAutofillHelperTest {
    @Test
    fun normalizesDomainsSafely() {
        assertEquals("github.com", DomainAutofillHelper.normalizeDomain("GitHub.com"))
        assertEquals("accounts.google.com", DomainAutofillHelper.normalizeDomain("https://accounts.google.com/ServiceLogin?foo=bar"))
        assertEquals("example.co.uk", DomainAutofillHelper.normalizeDomain("  example.co.uk:8443/path  "))
        assertEquals("localhost", DomainAutofillHelper.normalizeDomain(""))
        assertEquals("localhost", DomainAutofillHelper.normalizeDomain("bad host/<script>"))
    }

    @Test
    fun derivesRegistrableRootDomainsSafely() {
        assertEquals("google.com", DomainAutofillHelper.toRegistrableDomain("accounts.google.com"))
        assertEquals("google.com", DomainAutofillHelper.toRegistrableDomain("mail.accounts.google.com"))
        assertEquals("google.com", DomainAutofillHelper.toRegistrableDomain("google.com"))
        assertEquals("amazon.fr", DomainAutofillHelper.toRegistrableDomain("www.amazon.fr"))
        assertEquals("amazon.com", DomainAutofillHelper.toRegistrableDomain("signin.aws.amazon.com"))
        assertEquals("example.co.uk", DomainAutofillHelper.toRegistrableDomain("login.example.co.uk"))
        assertEquals("impots.gouv.fr", DomainAutofillHelper.toRegistrableDomain("cfspart.impots.gouv.fr"))
        assertEquals("myproj.github.io", DomainAutofillHelper.toRegistrableDomain("docs.myproj.github.io"))
        assertEquals("myapp.vercel.app", DomainAutofillHelper.toRegistrableDomain("myapp.vercel.app"))
        assertEquals("127.0.0.1", DomainAutofillHelper.toRegistrableDomain("127.0.0.1"))
        assertEquals("localhost", DomainAutofillHelper.toRegistrableDomain("localhost"))
    }

    @Test
    fun buildsHttpsSyntheticLoginUrl() {
        assertEquals(
            "https://github.com/login",
            DomainAutofillHelper.buildSyntheticLoginUrl("github.com")
        )
        assertEquals(
            "https://accounts.google.com/ServiceLogin",
            DomainAutofillHelper.buildSyntheticLoginUrl("accounts.google.com", "/ServiceLogin")
        )
    }

    @Test
    fun escapesHtmlInFormBuilder() {
        val html = DomainAutofillHelper.buildFormHtml(
            actionUrl = "https://github.com/login",
            usernameLabel = "Identifiant",
            usernamePlaceholder = "user@example.com",
            passwordLabel = "Mot de passe",
            passwordPlaceholder = "••••",
            initialUsername = "\"'><script>alert(1)</script>",
            isEmail = true,
            isNewPassword = false
        )
        assertTrue(html.contains("action=\"https://github.com/login\""))
        assertTrue(html.contains("autocomplete=\"username email\""))
        assertTrue(html.contains("autocomplete=\"current-password\""))
        assertFalse(html.contains("<script>alert(1)</script>"))
        assertTrue(html.contains("&quot;&#39;&gt;&lt;script&gt;alert(1)&lt;/script&gt;"))
    }
}
