package app.tfdn.lirelle.feature.player.tts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalTtsHelpersTest {

    @Test
    fun tokenizeBlockWordsHandlesFrenchElisionsHyphensAndPunctuation() {
        val text = "« Aujourd’hui, l'asile dit-il ! [1] »"
        val words = tokenizeBlockWords(text)
        assertEquals(listOf("Aujourd’hui", "l'asile", "dit-il", "1"), words.map { it.word })
        assertEquals(listOf(0, 1, 2, 3), words.map { it.index })
    }

    @Test
    fun wordAtCharOffsetMatchesExactOverlapAndFallsBackOnPunctuation() {
        val text = "Bonjour, tout le monde !"
        val words = tokenizeBlockWords(text)

        assertEquals("Bonjour", wordAtCharOffset(words, 0, 7)?.word)
        assertEquals("tout", wordAtCharOffset(words, 9, 13)?.word)
        // Punctuation/space between "Bonjour" (end=7) and "tout" (start=9) picks nearest token.
        assertNotNull(wordAtCharOffset(words, 7, 8))
        assertNull(wordAtCharOffset(emptyList(), 0, 2))
        assertNull(wordAtCharOffset(words, -1, 2))
    }

    @Test
    fun splitForMaxLengthPrefersSentenceBoundariesAndPreservesOffsets() {
        val text = "Première phrase. Deuxième phrase plus longue. Troisième."
        val chunks = splitForMaxLength(text, maxLength = 25)
        assertTrue(chunks.size >= 3)
        chunks.forEach { chunk ->
            assertTrue(chunk.text.length <= 25)
            assertEquals(chunk.text, text.substring(chunk.startOffset, chunk.startOffset + chunk.text.length))
        }
        assertEquals(text, chunks.joinToString("") { it.text })
    }

    @Test
    fun splitForMaxLengthHardSplitsWhenNoWhitespaceExists() {
        val text = "abcdefghijklmnopqrstuvwxyz"
        val chunks = splitForMaxLength(text, maxLength = 10)
        assertEquals(listOf(0, 10, 20), chunks.map { it.startOffset })
        assertEquals(text, chunks.joinToString("") { it.text })
    }

    @Test
    fun localizedPreviewSampleMatchesLanguageSubtag() {
        assertTrue(localizedPreviewSample("fr-FR").startsWith("Bonjour"))
        assertTrue(localizedPreviewSample("en_GB").startsWith("Hello"))
        assertTrue(localizedPreviewSample("es-ES").startsWith("Hola"))
        assertTrue(localizedPreviewSample("ja-JP").startsWith("Hello"))
    }

    @Test
    fun mapIosSpeechRateIsMonotonicAndCenteredAtDefaultRate() {
        val min = 0.0f
        val def = 0.5f
        val max = 1.0f

        val half = mapIosSpeechRate(0.5, min, def, max)
        val one = mapIosSpeechRate(1.0, min, def, max)
        val oneFive = mapIosSpeechRate(1.5, min, def, max)
        val maxSpeed = mapIosSpeechRate(2.5, min, def, max)
        val nan = mapIosSpeechRate(Double.NaN, min, def, max)

        assertEquals(def, one)
        assertEquals(def, nan)
        assertTrue(half < one)
        assertTrue(one < oneFive)
        assertTrue(oneFive < maxSpeed)
        assertTrue(half >= min && maxSpeed <= max)
        assertEquals(half, mapIosSpeechRate(0.1, min, def, max))
        assertEquals(maxSpeed, mapIosSpeechRate(5.0, min, def, max))
    }

    @Test
    fun tokenizeBlockWordsIncludesUnicodeNumbersAndSupplementaryLetters() {
        val fractionWords = tokenizeBlockWords("½ cup 2²")
        assertEquals(listOf("½", "cup", "2²"), fractionWords.map { it.word })
        assertEquals("½", wordAtCharOffset(fractionWords, 0, 1)?.word)

        val deseret = "\uD801\uDC00 B"
        val suppWords = tokenizeBlockWords(deseret)
        assertEquals(listOf("\uD801\uDC00", "B"), suppWords.map { it.word })
        assertEquals(0, suppWords[0].start)
        assertEquals(2, suppWords[0].end)
        assertEquals(3, suppWords[1].start)
    }

    @Test
    fun splitForMaxLengthKeepsSurrogatePairsTogetherAtHardBoundary() {
        val text = "a".repeat(9) + "😀z"
        val chunks = splitForMaxLength(text, maxLength = 10)
        assertEquals(listOf("a".repeat(9), "😀z"), chunks.map { it.text })
        assertEquals(listOf(0, 9), chunks.map { it.startOffset })
    }
}
