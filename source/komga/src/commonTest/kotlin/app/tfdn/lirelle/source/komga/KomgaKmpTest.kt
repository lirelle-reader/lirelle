package app.tfdn.lirelle.source.komga

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.model.BookFilters
import app.tfdn.lirelle.core.library.model.BookListRequest
import app.tfdn.lirelle.core.library.model.BookSort
import app.tfdn.lirelle.core.library.model.FormatFilter
import app.tfdn.lirelle.core.library.model.PageDirection
import app.tfdn.lirelle.core.library.model.PagedKind
import app.tfdn.lirelle.core.library.model.ReadState
import app.tfdn.lirelle.core.library.model.SortDirection
import app.tfdn.lirelle.core.library.model.StatusFilter
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.komga.comics.needsJpeg
import app.tfdn.lirelle.source.komga.comics.pageAddress
import app.tfdn.lirelle.source.komga.library.EmptyKomgaLibrary
import app.tfdn.lirelle.source.komga.library.KomgaMapper
import app.tfdn.lirelle.source.komga.library.ReadListOrder
import app.tfdn.lirelle.source.komga.library.bookSearch
import app.tfdn.lirelle.source.komga.library.bookSorts
import app.tfdn.lirelle.source.komga.library.readListSorts
import app.tfdn.lirelle.source.komga.network.KomgaCall
import app.tfdn.lirelle.source.komga.network.KomgaErrors
import app.tfdn.lirelle.source.komga.network.KomgaJson
import app.tfdn.lirelle.source.komga.network.bookFileUrl
import app.tfdn.lirelle.source.komga.network.dto.BookDto
import app.tfdn.lirelle.source.komga.network.dto.SeriesDto
import app.tfdn.lirelle.source.komga.network.dto.SeriesMetadataDto
import app.tfdn.lirelle.source.komga.network.dto.UserDto
import app.tfdn.lirelle.source.komga.network.komgaUrl
import app.tfdn.lirelle.source.komga.network.sessionIn
import app.tfdn.lirelle.source.komga.network.toProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive

/** Verifies shared Komga URLs, DTOs, mappers, search, error mapping, and pagination across Android and iOS. */
class KomgaKmpTest {

    @Test
    fun urlsPreserveBasePathAndEncodeSegments() {
        assertEquals(
            "https://komga.example/sub/api/v1/books/0BK1A/pages/3",
            pageAddress("https://komga.example/sub", FileId("0BK1A"), 3),
        )
        assertEquals(
            "https://komga.example/sub/api/v1/books/0BK1A/file",
            bookFileUrl("https://komga.example/sub", FileId("0BK1A")),
        )
        assertEquals(
            "https://komga.example/api/v1/books/a%2Fb/file",
            komgaUrl("https://komga.example", "api", "v1", "books", "a/b", "file"),
        )
    }

    @Test
    fun needsJpegIdentifiesUnsupportedImageFormats() {
        assertFalse(needsJpeg("image/jpeg"))
        assertFalse(needsJpeg("image/webp; charset=utf-8"))
        assertFalse(needsJpeg("image/avif"))
        assertTrue(needsJpeg("image/jxl"))
        assertTrue(needsJpeg("image/tiff"))
    }

    @Test
    fun mapperTranslatesBookAndSeriesDtos() {
        val mapper = KomgaMapper("https://komga.example")
        val dto = KomgaJson.decodeFromString(
            BookDto.serializer(),
            """
            {
              "id": "0BK1A",
              "seriesId": "0SR1A",
              "seriesTitle": "Akira",
              "name": "akira-01.cbz",
              "sizeBytes": 1048576,
              "media": {"pagesCount": 200, "mediaType": "application/zip", "mediaProfile": "DIVINA", "status": "READY"},
              "metadata": {
                "title": "Akira 1",
                "number": "1",
                "releaseDate": "1982-12-06",
                "authors": [{"name": "Katsuhiro Otomo", "role": "writer"}]
              },
              "readProgress": {"page": 50, "completed": false, "readDate": "2026-01-10T12:00:00Z"}
            }
            """.trimIndent(),
        )
        val seriesDto = SeriesDto(
            id = "0SR1A",
            name = "Akira",
            booksCount = 6,
            booksReadCount = 1,
            metadata = SeriesMetadataDto(
                title = "Akira",
                genres = listOf("Sci-Fi"),
                readingDirection = "RIGHT_TO_LEFT",
            ),
        )

        val summary = mapper.summary(dto)
        assertEquals(BookId("0BK1A"), summary.id)
        assertEquals("Akira 1", summary.title)
        assertEquals(listOf("Katsuhiro Otomo"), summary.authors)
        assertEquals(PagedKind.Comic, summary.pagedKind)
        assertEquals(ReadState.Reading, summary.readState)
        assertEquals(25, summary.progressPercent)
        assertEquals("https://komga.example/api/v1/books/0BK1A/thumbnail", summary.coverUrl)

        val detail = mapper.detail(dto, seriesDto)
        assertEquals(SeriesId("0SR1A"), detail.series?.id)
        assertEquals(PageDirection.RightToLeft, detail.pageDirection)
        assertEquals(1982, detail.publishedYear)
        assertEquals(listOf("Sci-Fi"), detail.genres)
        assertEquals("CBZ", detail.files.single().format)
        assertFalse(detail.filesUnavailable)
    }

    @Test
    fun searchEscapesLuceneAndBuildsSorts() {
        val request = BookListRequest(
            text = "A+B AND C",
            filters = BookFilters(
                statuses = setOf(StatusFilter.Reading),
                formats = setOf(FormatFilter.Comics),
            ),
        )
        val json = bookSearch(request)
        assertEquals("""A\+B and C""", json["fullTextSearch"]?.jsonPrimitive?.content)
        assertEquals(listOf(ReadListOrder), readListSorts(request.sort, request.direction))
        assertEquals(
            listOf("series,asc", "metadata.numberSort,asc"),
            bookSorts(BookSort.Series, SortDirection.Ascending),
        )
    }

    @Test
    fun errorsAndSessionHelpersWorkInCommonMain() {
        val errors = KomgaErrors()
        assertEquals(ApiError.InvalidCredentials, errors.status(401, KomgaCall.SignIn))
        assertEquals(ApiError.KeyRefused, errors.status(401, KomgaCall.Key))
        assertEquals(ApiError.NotFound, errors.status(403, KomgaCall.Content))
        assertEquals(ApiError.TooManyAttempts, errors.status(429, KomgaCall.Authenticated))

        assertEquals("abc", sessionIn("OTHER=1; KOMGA-SESSION=abc; PATH=/"))
        assertNull(sessionIn("OTHER=1"))

        val profile = UserDto("u1", "reader@example.com", listOf("USER", "FILE_DOWNLOAD", "PAGE_STREAMING")).toProfile()
        assertTrue(profile.canDownload)
        assertEquals("reader@example.com", profile.username)
    }

    @Test
    fun emptyLibraryReturnsEmptyPage() = runTest {
        val empty = EmptyKomgaLibrary()
        val result = empty.bookPage(BookListRequest(), page = 0, size = 20)
        assertTrue(result is ApiResult.Success)
        assertEquals(0, result.value.total)
        assertTrue(result.value.items.isEmpty())
    }
}
