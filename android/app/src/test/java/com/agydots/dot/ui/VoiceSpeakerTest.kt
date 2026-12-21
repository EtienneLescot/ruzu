package com.agydots.dot.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VoiceSpeakerTest {
    @Test
    fun cleansMarkdownForNaturalSpeech() {
        val raw = """
            ## Résumé matinal
            - **Vol Tokyo** trouvé à `812 €` sur [ANA](https://ana.co.jp).
            ```csv
            a,b
            1,2
            ```
            Consulte https://example.com/details pour plus d'infos.
        """.trimIndent()
        val cleanedFr = VoiceSpeaker.cleanTextForSpeech(raw, locale = Locale.FRENCH)
        assertEquals(
            "Résumé matinal Vol Tokyo trouvé à 812 € sur ANA. bloc de code. Consulte pour plus d'infos.",
            cleanedFr
        )
        val cleanedEn = VoiceSpeaker.cleanTextForSpeech(raw, locale = Locale.ENGLISH)
        assertEquals(
            "Résumé matinal Vol Tokyo trouvé à 812 € sur ANA. code block. Consulte pour plus d'infos.",
            cleanedEn
        )
    }

    @Test
    fun splitsLongTextIntoSafeChunks() {
        val longText = (1..25).joinToString(" ") { "Phrase numéro $it avec du texte français." }
        val chunks = VoiceSpeaker.splitIntoChunks(longText, maxLen = 120)
        assertTrue(chunks.size > 2)
        assertTrue(chunks.all { it.length <= 120 })
    }
}
