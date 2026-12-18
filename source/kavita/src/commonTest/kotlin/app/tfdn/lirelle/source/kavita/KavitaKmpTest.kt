package app.tfdn.lirelle.source.kavita

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.source.kavita.library.DefaultChapter
import app.tfdn.lirelle.source.kavita.library.KavitaFileRef
import app.tfdn.lirelle.source.kavita.library.KavitaItem
import app.tfdn.lirelle.source.kavita.library.KavitaMapper
import app.tfdn.lirelle.source.kavita.library.KavitaTitles
import app.tfdn.lirelle.source.kavita.library.SeriesRefInfo
import app.tfdn.lirelle.source.kavita.library.asLibraryId
import app.tfdn.lirelle.source.kavita.library.asSeriesId
import app.tfdn.lirelle.source.kavita.library.asShelfId
import app.tfdn.lirelle.source.kavita.library.books
import app.tfdn.lirelle.source.kavita.library.index
import app.tfdn.lirelle.source.kavita.library.isLoneBook
import app.tfdn.lirelle.source.kavita.library.kavitaFile
import app.tfdn.lirelle.source.kavita.library.kavitaItem
import app.tfdn.lirelle.source.kavita.library.kavitaNumber
import app.tfdn.lirelle.source.kavita.library.kavitaReadId
import app.tfdn.lirelle.source.kavita.library.dto.ChapterDto
import app.tfdn.lirelle.source.kavita.library.dto.SeriesDetailDto
import app.tfdn.lirelle.source.kavita.library.dto.VolumeDto
import app.tfdn.lirelle.source.kavita.network.KavitaJson
import app.tfdn.lirelle.source.kavita.network.canBeKavitaKey
import app.tfdn.lirelle.source.kavita.network.dto.KavitaUserDto
import app.tfdn.lirelle.source.kavita.network.isOlderKavita
import app.tfdn.lirelle.source.kavita.network.sessionIn
import app.tfdn.lirelle.source.kavita.network.tellsKavitaVersion
import app.tfdn.lirelle.source.kavita.network.toProfile
import app.tfdn.lirelle.source.kavita.network.unnamedKeyId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KavitaKmpTest {

    private val titles = object : KavitaTitles {
        override fun volume(number: String): String = "Volume $number"
        override fun chapter(number: String): String = "Chapter $number"
        override fun untitled(): String = "Untitled"
    }

    @Test
    fun kavitaIdsRoundTripAndRejectInvalidValues() {
        assertEquals(42, 42.asSeriesId().kavitaNumber())
        assertEquals(7, 7.asShelfId().kavitaNumber())
        assertEquals("9", 9.asLibraryId().value)
        assertNull(SeriesId("0").kavitaNumber())
        assertNull(SeriesId("-3").kavitaNumber())
        assertNull(SeriesId("abc").kavitaNumber())
        assertEquals(ReadId("c44#2"), BookId("c44").kavitaReadId(2))

        val ref = KavitaFileRef(libraryId = 1, seriesId = 7, volumeId = 8, chapterId = 44, fileId = 99)
        assertEquals(FileId("1-7-8-44-99"), ref.appId)
        assertEquals(ref, ref.appId.kavitaFile())
        assertNull(FileId("1-7-8-44").kavitaFile())
    }

    @Test
    fun kavitaBooksFormatDecimalVolumeIndexesAndOrderBooks() {
        assertEquals("10", VolumeDto(id = 1, number = 10, minNumber = 10f, maxNumber = 10f).index)
        assertEquals("10.5", VolumeDto(id = 2, number = 10, minNumber = 10.5f, maxNumber = 10.5f).index)
        assertEquals("1-3", VolumeDto(id = 3, number = 1, minNumber = 1f, maxNumber = 3f).index)
        assertEquals("1.25-2.5", VolumeDto(id = 4, number = 1, minNumber = 1.25f, maxNumber = 2.5f).index)
        assertNull(VolumeDto(id = 5, number = -100_000, minNumber = -100_000f, maxNumber = -100_000f).index)
        assertNull(VolumeDto(id = 6, number = 100_000, minNumber = 100_000f, maxNumber = 100_000f).index)
        assertNull(VolumeDto(id = 7, number = 0).index)

        assertEquals(KavitaItem.Volume(12), BookId("v12").kavitaItem())
        assertEquals(KavitaItem.Chapter(34), BookId("c34").kavitaItem())
        assertNull(BookId("x1").kavitaItem())

        val detail = SeriesDetailDto(
            volumes = listOf(
                VolumeDto(
                    id = 2,
                    number = 10,
                    minNumber = 10.5f,
                    maxNumber = 10.5f,
                    chapters = listOf(ChapterDto(id = 20, number = DefaultChapter)),
                ),
                VolumeDto(
                    id = 1,
                    number = 1,
                    minNumber = 1f,
                    maxNumber = 3f,
                    chapters = listOf(ChapterDto(id = 10, number = DefaultChapter)),
                ),
            ),
            specials = listOf(ChapterDto(id = 99, number = DefaultChapter, isSpecial = true)),
        )
        val books = detail.books()
        assertEquals(listOf("v1", "v2", "c99"), books.map { it.item.bookId.value })
        assertEquals(listOf("1-3", "10.5", null), books.map { it.index })
        assertFalse(detail.isLoneBook)

        val lone = SeriesDetailDto(specials = listOf(ChapterDto(id = 5, isSpecial = true)))
        assertTrue(lone.isLoneBook)
    }

    @Test
    fun kavitaDtosAndMapperWorkAcrossPlatforms() {
        val user = KavitaJson.decodeFromString<KavitaUserDto>(
            """{"id":42,"username":"alice","email":"alice@example.org",""" +
                """"kavitaVersion":"0.9.1.4","roles":["Download"]}""",
        )
        val profile = user.toProfile()
        assertEquals("42", profile.id)
        assertEquals("alice", profile.username)
        assertTrue(profile.canDownload)

        val detail = KavitaJson.decodeFromString<SeriesDetailDto>(
            """{"volumes":[{"id":11,"number":2,"minNumber":2.0,"maxNumber":2.0,""" +
                """"chapters":[{"id":55,"number":"-100000","titleName":"","pages":120}]}]}""",
        )
        val book = detail.books().single()
        val summary = KavitaMapper("https://kavita.example", titles).summary(book, SeriesRefInfo(7, "Dune"))
        assertEquals(BookId("v11"), summary.id)
        assertEquals("Volume 2", summary.title)
        assertEquals("Dune", summary.series?.name)
        assertEquals("2", summary.series?.index)
    }

    @Test
    fun kavitaVersionAndAuthHelpersWorkAcrossPlatforms() {
        assertTrue(tellsKavitaVersion("0.9.1.4"))
        assertFalse(tellsKavitaVersion("nightly"))
        assertTrue(isOlderKavita("0.8.8.3"))
        assertFalse(isOlderKavita("0.8.9"))
        assertFalse(isOlderKavita("0.9.1.4"))

        assertEquals(
            ".AspNetCore.Cookies=abc; .AspNetCore.CookiesC1=def",
            sessionIn(".AspNetCore.Correlation.oidc=1; .AspNetCore.Cookies=abc; .AspNetCore.CookiesC1=def"),
        )
        assertTrue(canBeKavitaKey("abc-123_XYZ"))
        assertFalse(canBeKavitaKey("bad key"))
        assertTrue(unnamedKeyId("sample-key").startsWith("pasted-"))
        assertEquals(unnamedKeyId("sample-key"), unnamedKeyId("sample-key"))
    }
}
