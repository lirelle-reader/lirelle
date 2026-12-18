package app.tfdn.lirelle.core.ids.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlatformHelpersTest {

    @Test
    fun sha256HexMatchesStandardNistVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256Hex("abc"),
        )
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            sha256Hex(""),
        )
    }

    @Test
    fun secureRandomBytesReturnsRequestedLength() {
        val a = secureRandomBytes(32)
        val b = secureRandomBytes(32)
        assertEquals(32, a.size)
        assertFalse(a.contentEquals(b))
    }

    @Test
    fun stripDiacriticsRemovesAccentsWhilePreservingBaseCharacters() {
        assertEquals("Les Reformateurs", stripDiacritics("Les Réformateurs"))
        assertEquals("Saint-Exupery", stripDiacritics("Saint-Exupéry"))
        assertEquals("Cafe naive", stripDiacritics("Café naïve"))
    }

    @Test
    fun formatDecimalFormatsNumbersAccordingToLocaleTag() {
        assertEquals("4", formatDecimal(4.0, maxFractionDigits = 1, localeTag = "fr"))
        assertEquals("3,5", formatDecimal(3.5, maxFractionDigits = 1, localeTag = "fr"))
        assertEquals("3.5", formatDecimal(3.5, maxFractionDigits = 1, localeTag = "en-US"))
    }

    @Test
    fun localeCollatorIgnoresCaseAndDiacritics() {
        val collator = localeCollator()
        assertEquals(0, collator.compare("Été", "ete"))
        assertTrue(collator.compare("alpha", "beta") < 0)
        val tag = defaultLocaleTag()
        assertTrue(tag.isNotBlank())
        assertFalse('@' in tag)
        assertFalse('_' in tag)
    }

    @Test
    fun platformConcurrentMapSupportsStandardOperations() {
        val map = PlatformConcurrentMap<String, Int>()
        assertTrue(map.isEmpty())
        assertNull(map.putIfAbsent("a", 1))
        assertEquals(1, map.putIfAbsent("a", 2))
        assertEquals(2, map.computeIfAbsent("b") { 2 })
        assertTrue(map.replace("a", 1, 10))
        assertEquals(10, map["a"])
        assertFalse(map.remove("a", 99))
        assertTrue(map.remove("a", 10))
        assertFalse("a" in map)
        assertEquals(1, map.size)
    }
}
