package com.agydots.dot.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class L10nTest {

    @Test
    fun detectsFrenchLocalesAndDefaultsOthersToEnglish() {
        assertTrue(L10n.isFr(Locale.FRENCH))
        assertTrue(L10n.isFr(Locale.FRANCE))
        assertTrue(L10n.isFr(Locale.CANADA_FRENCH))
        assertTrue(L10n.isFr(Locale.forLanguageTag("fr-BE")))

        assertFalse(L10n.isFr(Locale.ENGLISH))
        assertFalse(L10n.isFr(Locale.US))
        assertFalse(L10n.isFr(Locale.UK))
        assertFalse(L10n.isFr(Locale.GERMAN))
        assertFalse(L10n.isFr(Locale.JAPANESE))
    }

    @Test
    fun selectsLocalizedCopyAndFormattingLocales() {
        assertEquals(
            "Ton gardien IA",
            L10n.tr("Ton gardien IA", "Your AI Keeper", Locale.FRANCE)
        )
        assertEquals(
            "Your AI Keeper",
            L10n.tr("Ton gardien IA", "Your AI Keeper", Locale.US)
        )
        assertEquals(
            "Your AI Keeper",
            L10n.tr("Ton gardien IA", "Your AI Keeper", Locale.GERMANY)
        )
        assertEquals(Locale.FRENCH, L10n.localeFor(Locale.CANADA_FRENCH))
        assertEquals(Locale.ENGLISH, L10n.localeFor(Locale.GERMANY))
        assertEquals(Locale.FRANCE, L10n.numberLocale(Locale.FRENCH))
        assertEquals(Locale.US, L10n.numberLocale(Locale.UK))
    }
}
