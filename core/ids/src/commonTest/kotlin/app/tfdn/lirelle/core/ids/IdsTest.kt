package app.tfdn.lirelle.core.ids

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class IdsTest {

    @Serializable
    private data class Holder(
        val book: BookId,
        val file: FileId,
        val series: SeriesId,
        val author: AuthorId,
        val shelf: ShelfId,
        val mark: MarkId,
        val read: ReadId,
        val library: LibraryId,
    )

    private val holder = Holder(
        book = BookId("12"),
        file = FileId("0B5Y"),
        series = SeriesId("s-3"),
        author = AuthorId("a"),
        shelf = ShelfId("7"),
        mark = MarkId("m"),
        read = ReadId("r"),
        library = LibraryId("l-1"),
    )

    @Test
    fun idIsStoredAsPlainText() {
        val json = Json.encodeToString(Holder.serializer(), holder)

        assertEquals(
            """{"book":"12","file":"0B5Y","series":"s-3","author":"a","shelf":"7","mark":"m","read":"r",""" +
                """"library":"l-1"}""",
            json,
        )
    }

    @Test
    fun idReadsBackFromPlainText() {
        val json = Json.encodeToString(Holder.serializer(), holder)

        assertEquals(holder, Json.decodeFromString(Holder.serializer(), json))
    }

    @Serializable
    private data class Keyed(val byBook: Map<BookId, Int>, val byFile: Map<FileId, String>)

    @Test
    fun mapKeyedByIdsRoundTripsAsPlainTextKeys() {
        val keyed = Keyed(mapOf(BookId("12") to 1, BookId("0B5Y") to 2), mapOf(FileId("f.1") to "a"))

        val json = Json.encodeToString(Keyed.serializer(), keyed)

        assertEquals("""{"byBook":{"12":1,"0B5Y":2},"byFile":{"f.1":"a"}}""", json)
        assertEquals(keyed, Json.decodeFromString(Keyed.serializer(), json))
    }

    @Test
    fun idPrintsAsItsText() {
        assertEquals("12", BookId("12").toString())
        assertEquals("x s a", "${FileId("x")} ${SeriesId("s")} ${AuthorId("a")}")
        assertEquals("h m r l", "${ShelfId("h")} ${MarkId("m")} ${ReadId("r")} ${LibraryId("l")}")
    }

    @Test
    fun twoIdsOfSameTextAreEqual() {
        assertEquals(BookId("12"), BookId("12"))
        assertNotEquals(BookId("12"), BookId("13"))
    }
}
