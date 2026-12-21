package com.agydots.dot.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale

object L10n {
    fun isFr(locale: Locale = Locale.getDefault()): Boolean =
        locale.language.equals("fr", ignoreCase = true)

    fun tr(fr: String, en: String, locale: Locale = Locale.getDefault()): String =
        if (isFr(locale)) fr else en

    fun localeFor(locale: Locale = Locale.getDefault()): Locale =
        if (isFr(locale)) Locale.FRENCH else Locale.ENGLISH

    fun numberLocale(locale: Locale = Locale.getDefault()): Locale =
        if (isFr(locale)) Locale.FRANCE else Locale.US
}

@Composable
fun currentUiLocale(): Locale {
    val locales = LocalConfiguration.current.locales
    return if (!locales.isEmpty) locales[0] else Locale.getDefault()
}

@Composable
fun isFrUi(): Boolean = L10n.isFr(currentUiLocale())

@Composable
fun tr(fr: String, en: String): String = L10n.tr(fr, en, currentUiLocale())
