package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.library.model.NotebookEntry
import app.tfdn.lirelle.core.library.model.NotebookEntryKind
import app.tfdn.lirelle.core.library.model.NotebookFilter
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.bookorbit.network.AccountApi
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DefaultNotebookRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: DefaultNotebookRepository
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val client = OkHttpClient()
        val baseUrl = server.url("/").toString().trimEnd('/')
        val accountApi = ApiProvider(client, json, AccountApi::class.java)
        val errors = ErrorMapper(json)
        val features = ServerFeatures(accountApi, errors) { baseUrl }
        val notebookApi = ApiProvider(client, json, NotebookApi::class.java)
        repository = DefaultNotebookRepository(
            api = notebookApi,
            errors = errors,
            features = features,
            serverUrl = { baseUrl },
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun enqueueVersion() {
        server.enqueue(MockResponse(body = """{"serverVersion":"3.13.0"}"""))
    }

    @Test
    fun `parses overview, entries, books, review, and on-this-day`() = runTest {
        enqueueVersion()
        server.enqueue(
            MockResponse(
                body = """
                {
                  "total": 4, "highlights": 2, "journal": 1, "bookmarks": 0, "reviews": 1,
                  "starred": 1, "withNotes": 3, "approximate": 0, "books": 2,
                  "colors": [{"color": "#facc15", "count": 2}],
                  "origins": [{"origin": "kobo", "count": 2}]
                }
                """.trimIndent(),
            ),
        )
        val overview = (repository.overview() as ApiResult.Success).value
        assertEquals(4, overview.total)
        assertEquals("#FACC15", overview.colors.single().color)

        server.enqueue(
            MockResponse(
                body = """
                {
                  "items": [
                    {
                      "kind": "highlight", "id": 10, "bookId": 42, "createdAt": "2026-12-14T18:30:00Z",
                      "updatedAt": "2026-12-14T18:30:00Z", "text": "Hello", "color": "#facc15",
                      "style": "highlight", "note": "Note", "chapterTitle": "Ch 1",
                      "origin": "kobo", "starredAt": "2026-12-14T18:31:00Z"
                    },
                    {
                      "kind": "bookmark", "id": 11, "bookId": 42, "clientId": "bm-1",
                      "createdAt": "2026-12-14T18:35:00Z", "updatedAt": "2026-12-14T18:35:00Z",
                      "title": "Chapter 2", "note": null, "positionSeconds": 124.75, "origin": "web"
                    }
                  ],
                  "books": {
                    "42": {"id": 42, "title": "Exit Strategy", "author": "Martha Wells", "hasCover": true}
                  },
                  "nextCursor": "abc123"
                }
                """.trimIndent(),
            ),
        )
        val page = (
            repository.entries(
                NotebookFilter(kinds = setOf(NotebookEntryKind.Highlight), starredOnly = true),
            ) as ApiResult.Success
            ).value
        assertEquals(2, page.items.size)
        val highlight = page.items.first() as NotebookEntry.Highlight
        val bookmark = page.items[1] as NotebookEntry.Bookmark
        assertEquals(124, bookmark.positionSeconds)
        assertEquals("Hello", highlight.text)
        assertEquals("#FACC15", highlight.color)
        assertTrue(highlight.starred)
        assertEquals("Exit Strategy", page.books[highlight.bookId]?.title)
        assertEquals("abc123", page.nextCursor)
    }

    @Test
    fun `reads and saves custom annotation color names`() = runTest {
        enqueueVersion()
        server.enqueue(MockResponse(body = """{"settings":{"names":{"#facc15":"Quotes","#38bdf8":"Ideas"}}}"""))
        val names = (repository.annotationColorNames() as ApiResult.Success).value
        assertEquals(mapOf("#FACC15" to "Quotes", "#38BDF8" to "Ideas"), names)

        server.enqueue(MockResponse(code = 204))
        val save = repository.saveAnnotationColorNames(mapOf("#facc15" to "  Key quotes  ", "#4ade80" to "   "))
        assertTrue(save is ApiResult.Success)
        server.takeRequest() // version
        server.takeRequest() // GET
        val putReq = server.takeRequest()
        assertEquals("PUT", putReq.method)
        val putBody = putReq.body?.utf8().orEmpty()
        assertTrue(putBody.contains(""""settings":{"names":{"#FACC15":"Key quotes"}}"""))
        assertFalse(putBody.contains("#4ADE80"))
    }

    @Test
    fun `silently locks on 403 APP_ATTEST_REQUIRED`() = runTest {
        enqueueVersion()
        server.enqueue(
            MockResponse(
                code = 403,
                body = """{"statusCode":403,"errorCode":"APP_ATTEST_REQUIRED","message":"locked"}""",
            ),
        )
        val res = repository.overview()
        assertTrue(res is ApiResult.Failure && res.error == ApiError.NotFound)

        val colors = (repository.annotationColorNames() as ApiResult.Success).value
        assertTrue(colors.isEmpty())
    }
}
