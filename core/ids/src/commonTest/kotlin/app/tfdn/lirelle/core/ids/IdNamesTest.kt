package app.tfdn.lirelle.core.ids

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class IdNamesTest {

    @Test
    fun bookOrbitNumberIsItsOwnName() {
        assertEquals("42", fileNameOf("42"))
        assertEquals("9007199254740993", fileNameOf("9007199254740993"))
    }

    @Test
    fun lettersDigitsDashAndUnderscoreAreKept() {
        assertEquals("0B5Y2s1Z_a-b", fileNameOf("0B5Y2s1Z_a-b"))
    }

    @Test
    fun anyOtherCharacterIsEncodedAsUtf8Bytes() {
        assertEquals("a~2Eb", fileNameOf("a.b"))
        assertEquals("a~2Fb", fileNameOf("a/b"))
        assertEquals("a~3Ab", fileNameOf("a:b"))
        assertEquals("a~5Cb", fileNameOf("a\\b"))
        assertEquals("a~20b", fileNameOf("a b"))
        assertEquals("~C3~A9", fileNameOf("é"))
        assertEquals("~F0~9F~93~9A", fileNameOf("\uD83D\uDCDA"))
    }

    @Test
    fun escapeCharacterItselfIsEncodedSoTwoIdsNeverShareName() {
        assertEquals("~7E2E", fileNameOf("~2E"))
        assertNotEquals(fileNameOf("."), fileNameOf("~2E"))
    }

    @Test
    fun noNameIsEverPathOrWayOutOfFolder() {
        listOf(".", "..", "../..", "/", "a/../../b", "\\", "C:\\x", "./x", "~").forEach { id ->
            val name = fileNameOf(id)

            assertFalse("/" in name)
            assertFalse("\\" in name)
            assertFalse("." in name)
            assertTrue(name.isNotEmpty())
        }
    }

    @Test
    fun emptyIdThrowsIllegalArgument() {
        assertFailsWith<IllegalArgumentException> { fileNameOf("") }
    }

    @Test
    fun eachIdTypeGivesNameOfItsText() {
        assertEquals("a~2Eb", BookId("a.b").fileName)
        assertEquals("1", FileId("1").fileName)
        assertEquals("s~2F", SeriesId("s/").fileName)
        assertEquals("x", AuthorId("x").fileName)
        assertEquals("y", ShelfId("y").fileName)
        assertEquals("z", MarkId("z").fileName)
        assertEquals("r", ReadId("r").fileName)
    }
}
