package app.tfdn.lirelle.source.audiobookshelf.library

import androidx.paging.testing.asSnapshot
import app.tfdn.lirelle.core.library.PageResult
import app.tfdn.lirelle.core.library.model.BookFilters
import app.tfdn.lirelle.core.library.model.BookListRequest
import app.tfdn.lirelle.core.library.model.BookSort
import app.tfdn.lirelle.core.library.model.BookSummary
import app.tfdn.lirelle.core.library.model.CoverShape
import app.tfdn.lirelle.core.library.model.FormatFilter
import app.tfdn.lirelle.core.library.model.ReadState
import app.tfdn.lirelle.core.library.model.SortDirection
import app.tfdn.lirelle.core.library.model.StatusFilter
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.testing.BdId
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.Livres
import app.tfdn.lirelle.source.audiobookshelf.testing.LivresId
import app.tfdn.lirelle.source.audiobookshelf.testing.answerRecordedLibrary
import app.tfdn.lirelle.source.audiobookshelf.testing.bookListOn
import app.tfdn.lirelle.source.audiobookshelf.testing.fixtureBody
import app.tfdn.lirelle.source.audiobookshelf.testing.itemsPath
import app.tfdn.lirelle.source.audiobookshelf.testing.pagedItems
import app.tfdn.lirelle.source.audiobookshelf.testing.refreshedSnapshot
import app.tfdn.lirelle.source.audiobookshelf.testing.with
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * The Books list of one library: paged by the server, in the sort asked, while nothing narrows it; with a status, a
 * format or a text, the library's whole list asked once, kept for the profile, and narrowed and sorted on the
 * device; a pull to refresh asks it again.
 */
class AbsBookListTest {

    private val server = MockWebServer()
    private lateinit var routes: LibraryRoutes
    private lateinit var list: AbsBookList

    @Before
    fun setUp() {
        server.start()
        routes = LibraryRoutes(server)
        answerRecordedLibrary(routes)
        list = bookListOn(server)
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `without a filter the server pages the books, newest first, and says how many there are`() = runBlocking<Unit> {
        val books = list.books(BookListRequest(library = Livres))

        val all = books.items.asSnapshot { appendScrollWhile { true } }

        assertThat(all).hasSize(40)
        assertThat(all.first().title).isEqualTo("Mostly Harmless")
        // An audiobook with an EPUB is not audio only: a book's cover, whatever the library's settings say.
        assertThat(all.first().coverShape).isEqualTo(CoverShape.Portrait)
        assertThat(all.single { it.title.startsWith("Albert Einstein") }.coverShape).isEqualTo(CoverShape.Square)
        assertThat(books.total.value).isEqualTo(40)
        val pages = routes.requests(itemsPath(LivresId))
        assertThat(pages.map { it.url.queryParameter("page") }).containsExactlyElementsIn((0..7).map { "$it" })
        pages.forEach { page ->
            assertThat(page.url.queryParameter("limit")).isEqualTo("5")
            assertThat(page.url.queryParameter("sort")).isEqualTo("addedAt")
            assertThat(page.url.queryParameter("desc")).isEqualTo("1")
            assertThat(page.url.queryParameter("filter")).isNull()
        }
    }

    @Test
    fun `each sort is asked of the server by its field, in the direction asked`() = runBlocking<Unit> {
        val asked = listOf(
            BookSort.Added to SortDirection.Ascending,
            BookSort.Title to SortDirection.Ascending,
            BookSort.Author to SortDirection.Descending,
            BookSort.Published to SortDirection.Descending,
            // Audiobookshelf sorts by series only within one: a list asked so is in the order books were added.
            BookSort.Series to SortDirection.Ascending,
        ).map { (sort, direction) ->
            list.bookPage(BookListRequest(sort, direction, library = Livres), page = 0, size = 5)
            val url = routes.requests(itemsPath(LivresId)).last().url
            "${url.queryParameter("sort")} ${url.queryParameter("desc")}"
        }

        assertThat(asked).containsExactly(
            "addedAt 0",
            "media.metadata.title 0",
            "media.metadata.authorNameLF 1",
            "media.metadata.publishedYear 1",
            "addedAt 0",
        ).inOrder()
    }

    @Test
    fun `a status asks the whole library once and keeps its books on the device`() = runBlocking<Unit> {
        val request = BookListRequest(filters = BookFilters(statuses = setOf(StatusFilter.Read)), library = Livres)
        val books = list.books(request)

        val read = books.items.asSnapshot { appendScrollWhile { true } }

        assertThat(read.map { it.title }).containsExactly("Life, the Universe and Everything", "Le Petit Prince")
            .inOrder()
        assertThat(read.map { it.readState }.distinct()).containsExactly(ReadState.Read)
        assertThat(books.total.value).isEqualTo(2)
        val whole = routes.requests(itemsPath(LivresId)).single()
        assertThat(whole.url.queryParameter("limit")).isEqualTo("0")
        assertThat(whole.url.queryParameter("filter")).isNull()
    }

    @Test
    fun `several statuses, several formats, and a status with a format narrow as on the other servers`() =
        runBlocking<Unit> {
            suspend fun titles(filters: BookFilters) =
                list.books(BookListRequest(BookSort.Title, SortDirection.Ascending, filters, library = Livres))
                    .items.asSnapshot { appendScrollWhile { true } }.map(BookSummary::title)
            val reading = setOf(StatusFilter.Reading)

            assertThat(titles(BookFilters(statuses = reading + StatusFilter.Read))).hasSize(6)
            assertThat(titles(BookFilters(formats = setOf(FormatFilter.Pdf)))).containsExactly(
                "Causeries historiques sur l'île de la Réunion [fr] (1881)",
                "Parlons Espéranto [fr] (1998)",
            ).inOrder()
            assertThat(titles(BookFilters(formats = setOf(FormatFilter.Audio, FormatFilter.Pdf)))).hasSize(21)
            assertThat(titles(BookFilters(formats = setOf(FormatFilter.Pdf), statuses = reading)))
                .containsExactly("Parlons Espéranto [fr] (1998)")
        }

    @Test
    fun `a text narrows the whole library on the device, its spaces left out`() = runBlocking<Unit> {
        val request = BookListRequest(BookSort.Title, SortDirection.Ascending, text = "  jungers ", library = Livres)
        val books = list.books(request)

        val narrated = books.items.asSnapshot { appendScrollWhile { true } }

        assertThat(narrated.map { it.title }).containsExactly(
            "La Maison des mères",
            "Le Bureau des affaires occultes",
            "Le Fantôme du vicaire",
            "Les Hérétiques de Dune",
        ).inOrder()
        assertThat(routes.requests(itemsPath(LivresId)).single().url.queryParameter("limit")).isEqualTo("0")
    }

    @Test
    fun `a status or a format the source does not keep is left out`() = runBlocking<Unit> {
        val unkept = setOf(StatusFilter.WantToRead, StatusFilter.Abandoned)
        val filters = BookFilters(statuses = unkept, readAlongOnly = true)

        list.books(BookListRequest(filters = filters, library = Livres)).items.asSnapshot()

        assertThat(routes.requests(itemsPath(LivresId)).first().url.queryParameter("limit")).isEqualTo("5")
    }

    @Test
    fun `other filters on the same library use the list kept, a pull to refresh asks it again`() = runBlocking<Unit> {
        val read = BookListRequest(filters = BookFilters(statuses = setOf(StatusFilter.Read)), library = Livres)
        val pdf = BookListRequest(filters = BookFilters(formats = setOf(FormatFilter.Pdf)), library = Livres)

        list.books(read).items.asSnapshot()
        list.books(pdf).items.asSnapshot()

        assertThat(routes.requests(itemsPath(LivresId))).hasSize(1)
        assertThat(routes.requests("/api/libraries")).hasSize(1)

        // The screens keep a list's pages while they show it: its pager is collected once, and loads again on a
        // pull to refresh.
        list.books(pdf).items.refreshedSnapshot()

        assertThat(routes.requests(itemsPath(LivresId))).hasSize(2)
        assertThat(routes.requests(itemsPath(LivresId)).last().url.queryParameter("limit")).isEqualTo("0")
    }

    @Test
    fun `a pull to refresh of the list the server pages has the next filter read the whole list again`() =
        runBlocking<Unit> {
            val read = BookListRequest(filters = BookFilters(statuses = setOf(StatusFilter.Read)), library = Livres)
            fun wholeLists() = routes.requests(itemsPath(LivresId)).filter { it.url.queryParameter("limit") == "0" }

            list.books(read).items.asSnapshot()
            assertThat(wholeLists()).hasSize(1)

            // The filter cleared: the server pages the list, which is pulled to refresh.
            list.books(BookListRequest(library = Livres)).items.refreshedSnapshot()
            assertThat(wholeLists()).hasSize(1)

            list.books(read).items.asSnapshot()
            assertThat(wholeLists()).hasSize(2)
        }

    @Test
    fun `a pull to refresh reads the account's progress again, once`() = runBlocking<Unit> {
        val pdf = BookListRequest(filters = BookFilters(formats = setOf(FormatFilter.Pdf)), library = Livres)

        list.books(BookListRequest(library = Livres)).items.asSnapshot { appendScrollWhile { true } }
        assertThat(routes.requests("/api/me")).hasSize(1)

        list.books(BookListRequest(library = Livres)).items.refreshedSnapshot()
        assertThat(routes.requests("/api/me")).hasSize(2)

        list.books(pdf).items.refreshedSnapshot()
        assertThat(routes.requests("/api/me")).hasSize(3)
    }

    @Test
    fun `a page without a filter is the server's page, with one the device's slice`() = runBlocking<Unit> {
        val served = list.bookPage(BookListRequest(library = Livres), page = 2, size = 5) as ApiResult.Success

        assertThat(served.value.items).hasSize(5)
        assertThat(served.value.total).isEqualTo(40)
        val asked = routes.requests(itemsPath(LivresId)).single().url
        assertThat(asked.queryParameter("page")).isEqualTo("2")
        assertThat(asked.queryParameter("limit")).isEqualTo("5")

        val audio = BookListRequest(
            BookSort.Title,
            SortDirection.Ascending,
            BookFilters(formats = setOf(FormatFilter.Audio)),
            library = Livres,
        )
        val sliced = list.bookPage(audio, page = 2, size = 5) as ApiResult.Success<PageResult<BookSummary>>

        assertThat(sliced.value.total).isEqualTo(19)
        assertThat(sliced.value.items.map { it.title }).containsExactly(
            "Life, the Universe and Everything",
            "Mostly Harmless",
            "Prélude à Fondation",
            "Project Hail Mary",
            "Red Mars",
        ).inOrder()
    }

    @Test
    fun `the car's audiobooks are every library's, each once, by title across the libraries`() = runBlocking<Unit> {
        // One comic of BD given a track: an audiobook of the second library, whose title sorts among the first's.
        routes.answer(itemsPath(BdId), pagedItems(bdWithOneTrack("Amazonie 1")))
        val audio = BookListRequest(
            BookSort.Title,
            SortDirection.Ascending,
            BookFilters(formats = setOf(FormatFilter.Audio)),
            library = null,
        )

        // As the car asks it (ListenableBooks): pages of 60, the next one until the total is reached.
        val first = list.bookPage(audio, page = 0, size = 60) as ApiResult.Success<PageResult<BookSummary>>
        val second = list.bookPage(audio, page = 1, size = 60) as ApiResult.Success<PageResult<BookSummary>>
        val small = (0..2).flatMap { page ->
            (list.bookPage(audio, page, size = 8) as ApiResult.Success<PageResult<BookSummary>>).value.items
        }

        val titles = first.value.items.map(BookSummary::title)
        assertThat(first.value.total).isEqualTo(20)
        assertThat(titles).containsNoDuplicates()
        assertThat(titles).isInOrder(readerCollator())
        assertThat(titles.take(3)).containsExactly(
            "Albert Einstein. L'homme le plus surveillé d'Amérique",
            "All Systems Red",
            "Amazonie 1",
        ).inOrder()
        assertThat(titles.last()).isEqualTo("The Restaurant at the End of the Universe")
        assertThat(second.value.items).isEmpty()
        assertThat(small).isEqualTo(first.value.items)
        // Each library's whole list asked once, the next pages sliced from what the profile keeps.
        assertThat(routes.requests(itemsPath(LivresId)).map { it.url.queryParameter("limit") }).containsExactly("0")
        assertThat(routes.requests(itemsPath(BdId)).map { it.url.queryParameter("limit") }).containsExactly("0")
    }

    @Test
    fun `a library the account may not see is not found`() = runBlocking<Unit> {
        routes.fail(itemsPath(LivresId), 403)

        val notFound = ApiResult.Failure(ApiError.NotFound)
        assertThat(list.bookPage(BookListRequest(library = Livres), 0, 5)).isEqualTo(notFound)
        val filtered = BookListRequest(filters = BookFilters(statuses = setOf(StatusFilter.Read)), library = Livres)
        assertThat(list.bookPage(filtered, 0, 5)).isEqualTo(notFound)
    }
}

/** The recorded list of BD, the comic titled [title] given one track: an audiobook as far as a list can tell. */
private fun bdWithOneTrack(title: String): JsonArray {
    val recorded = Json.parseToJsonElement(fixtureBody("items-bd-added")).jsonObject
    return JsonArray(
        recorded.getValue("results").jsonArray.map { element ->
            val item = element.jsonObject
            val media = item.getValue("media").jsonObject
            val named = media.getValue("metadata").jsonObject["title"] == JsonPrimitive(title)
            if (named) item.with("media", media.with("numTracks", JsonPrimitive(1))) else item
        },
    )
}
