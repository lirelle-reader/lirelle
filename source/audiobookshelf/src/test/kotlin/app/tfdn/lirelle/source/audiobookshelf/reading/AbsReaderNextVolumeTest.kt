package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.model.NextVolume
import app.tfdn.lirelle.core.library.model.VolumeGroup
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.library.seriesFilter
import app.tfdn.lirelle.source.audiobookshelf.testing.H2g2Id
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.LivresId
import app.tfdn.lirelle.source.audiobookshelf.testing.PhmId
import app.tfdn.lirelle.source.audiobookshelf.testing.ReadingRig
import app.tfdn.lirelle.source.audiobookshelf.testing.fixtureBody
import app.tfdn.lirelle.source.audiobookshelf.testing.itemsPath
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedObject
import app.tfdn.lirelle.source.audiobookshelf.testing.routeAnswer
import app.tfdn.lirelle.source.audiobookshelf.testing.with
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

private const val H2g2SeriesId = "216187c2-625f-4ac7-a128-5b09296826f1"
private const val RestaurantId = "d03534ca-3e4b-4101-a94f-400e5ad91e43"
private const val LifeId = "9d6ddeba-ccc5-49f3-a1cf-ca915681af2e"
private const val LastId = "0e849d0b-1cd9-4fd2-b515-184fceedfc73"

/**
 * The next volume a reader is offered: the series' books in their places (`sort=sequence`), and the first after
 * the book with an ebook the asking reader opens. Every book of the recorded series has an EPUB.
 */
class AbsReaderNextVolumeTest {

    private val server = MockWebServer()
    private lateinit var routes: LibraryRoutes
    private lateinit var rig: ReadingRig

    @Before
    fun setUp() {
        server.start()
        routes = LibraryRoutes(server)
        routes.answer("/api/series/$H2g2SeriesId", fixtureBody("series-h2g2"))
        answerSeriesItems(recordedObject("items-series-h2g2"))
        rig = ReadingRig(server)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun answerSeriesItems(answer: JsonObject) = routes.answer(itemsPath(LivresId)) { request ->
        check(request.url.queryParameter("filter") == seriesFilter(H2g2SeriesId))
        check(request.url.queryParameter("sort") == "sequence")
        routeAnswer(answer.toString())
    }

    /** The recorded series, the ebook of [itemId] made a file of [format]. */
    private fun withEbookOf(itemId: String, format: String): JsonObject {
        val recorded = recordedObject("items-series-h2g2")
        val results = recorded.getValue("results").jsonArray.map { item ->
            val book = item.jsonObject
            if (book.getValue("id") != JsonPrimitive(itemId)) return@map book
            book.with("media", book.getValue("media").jsonObject.with("ebookFormat", JsonPrimitive(format)))
        }
        return recorded.with("results", JsonArray(results))
    }

    private fun next(bookId: String, group: VolumeGroup = VolumeGroup.Epub) =
        runBlocking { rig.reader.nextVolume(SeriesId(H2g2SeriesId), BookId(bookId), group) }

    @Test
    fun `the next book of the series with an ebook the book reader opens, with its place there`() {
        assertThat(next(H2g2Id)).isEqualTo(
            ApiResult.Success(NextVolume(BookId(RestaurantId), "The Restaurant at the End of the Universe", "2")),
        )
    }

    @Test
    fun `a comic in between is skipped`() {
        answerSeriesItems(withEbookOf(RestaurantId, "cbz"))

        assertThat((next(H2g2Id) as ApiResult.Success).value?.bookId).isEqualTo(BookId(LifeId))
    }

    @Test
    fun `at the end of a PDF the next book is the next PDF`() {
        assertThat(next(H2g2Id, VolumeGroup.Comics)).isEqualTo(ApiResult.Success(null))

        answerSeriesItems(withEbookOf(LifeId, "pdf"))

        assertThat((next(H2g2Id, VolumeGroup.Comics) as ApiResult.Success).value?.bookId).isEqualTo(BookId(LifeId))
    }

    @Test
    fun `none after the last book, nor for a book not in the series`() {
        assertThat(next(LastId)).isEqualTo(ApiResult.Success(null))
        assertThat(next(PhmId)).isEqualTo(ApiResult.Success(null))
    }

    @Test
    fun `a series the account may not see is not found`() {
        routes.fail("/api/series/$H2g2SeriesId", 403)

        assertThat((next(H2g2Id) as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
    }
}
